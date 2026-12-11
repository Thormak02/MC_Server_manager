package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Heimatablage;
import de.freimarken.kern.Heimatbuch;
import de.freimarken.kern.Heimatwerte;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Reisekostenwerte;
import de.freimarken.kern.Wolkenbuch;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * {@code /zuhause} (Heimatpunkte) und die eigenen Warps unter {@code /warp} [07.12.2026, E1].
 *
 * <p>Die Regel steht im {@link Heimatbuch} im Kern; hier stehen der Befehl, die Grenze je
 * Spieler und der Freistadt-Riegel. Beide Befehle teilen sich die Saetze
 * ({@code heim.*}) - {@link WarpBefehle} haengt die Zweige dieser Klasse in seinen Baum.
 *
 * <p><b>Fremde Warps heissen {@code /warp spieler <spieler> <warp>}</b> und nicht
 * {@code /warp <spieler> <warp>}: Ein Spielername darf 3 bis 16 Zeichen aus a-z, 0-9 und _
 * haben - {@code liste}, {@code kaufen} und {@code setzen} sind gueltige Namen. Neben den
 * Literalen verdeckte Brigadier diese Spieler ganz (das Literal gewinnt, siehe
 * {@link WarpBefehle#warp}). Mit dem einen Literal {@code spieler} davor steht der
 * Spielername nie neben einem Literal.
 *
 * <p><b>Setzen ist ueberall erlaubt, wo der Spieler steht</b>: Er steht ja dort. Ob er
 * SPAETER dorthin darf (Vogtei nach Ablauf der Mitgliedschaft, eine Freistadt ohne
 * Teleporter), fragt die Reise beim Anreisen - die Zutrittsregel in {@link Reise} und
 * {@link #freistadtAbsage} und {@link #wolkenAbsage} hier. Ein Riegel beim Setzen waere
 * der falsche Zeitpunkt: Der
 * Zustand aendert sich danach, und gefragt werden muss der REISENDE (bei einem Warp nicht
 * der Besitzer).
 */
final class HeimatBefehle {

    /** Wer /zuhause benutzen darf. Vorgabe: jeder. */
    static final String RECHT = "freimarken.zuhause";

    private final Heimatbuch buch;
    private final Supplier<Heimatwerte> werte;
    private final Reise reise;
    private final Sprache sprache;
    private final Freistadtbuch freistadtbuch;
    private final String freistadtwelt;
    private final Wolkenbuch wolkenbuch;
    private final String wolkenwelt;

    /** Der zuletzt genannte Preis je Spieler und Art - erst er macht "bestaetigen" gueltig. */
    private final Map<String, Long> angebote = new ConcurrentHashMap<>();

    /**
     * Die Namen je Spieler und Art fuer die Tab-Ergaenzung - NICHT aus der Ablage: Ein
     * Vorschlagsgeber laeuft bei jedem Tastendruck, und die Ablage ist die Datenbank.
     * Gefuellt, wenn ein Zweig die Punkte ohnehin liest oder aendert; vor dem ersten
     * Aufruf nach dem Start bleibt das Fenster darum leer.
     */
    private final Map<String, List<String>> namen = new ConcurrentHashMap<>();

    /**
     * @param freistadtwelt der Weltschluessel der Freistaedte, {@code null} ohne sie
     * @param wolkenwelt    der Weltschluessel von Wolkenwerder, {@code null} ohne sie
     */
    HeimatBefehle(Heimatbuch buch, Supplier<Heimatwerte> werte, Reise reise, Sprache sprache,
                  Freistadtbuch freistadtbuch, String freistadtwelt, Wolkenbuch wolkenbuch,
                  String wolkenwelt) {
        this.buch = buch;
        this.werte = werte;
        this.reise = reise;
        this.sprache = sprache;
        this.freistadtbuch = freistadtbuch;
        this.freistadtwelt = freistadtwelt;
        this.wolkenbuch = wolkenbuch;
        this.wolkenwelt = wolkenwelt;
    }

    /**
     * Wie viele Plaetze dieser Spieler hoechstens KAUFEN darf - die EINE Stelle dafuer.
     *
     * <p>Raenge schenken keine Plaetze, sie heben das Maximum (Nutzer 07.12.2026): die
     * Stufe ueber {@code freimarken.heimatpunkte.<n>} bzw. {@code freimarken.warps.<n>},
     * die Mitgliedschaft legt {@code freimarken.extra.*} obendrauf. Steht in der Datei 0
     * (unbegrenzt), wird nichts gelesen - eine Rangzahl machte sonst aus "unbegrenzt"
     * eine Grenze.
     */
    static int grenze(Player spieler, Heimatwerte werte, Heimatwerte.Art art) {
        int datei = werte.hoechstens(art);
        if (datei == 0) {
            return 0;
        }
        return art == Heimatwerte.Art.HEIM
                ? Rangzahl.ausRecht(spieler, "freimarken.heimatpunkte.",
                        "freimarken.extra.heimatpunkte.", datei)
                : Rangzahl.ausRecht(spieler, "freimarken.warps.",
                        "freimarken.extra.warps.", datei);
    }

    /**
     * Die Grenze eines Besitzers, der vielleicht nicht online ist [07.12.2026]: Online gilt
     * seine Rangzahl; offline sind seine Rechte nicht lesbar, dann ruht nichts (0) - ein
     * oeffentlicher Warp verschwaende sonst, sobald sein Besitzer geht.
     */
    private int grenzeVon(UUID besitzer, Heimatwerte.Art art) {
        Player online = Bukkit.getPlayer(besitzer);
        return online == null ? 0 : grenze(online, werte.get(), art);
    }

    LiteralCommandNode<CommandSourceStack> zuhause() {
        LiteralArgumentBuilder<CommandSourceStack> wurzel = Commands.literal("zuhause")
                .requires(quelle -> quelle.getExecutor() instanceof Player
                        && quelle.getSender().hasPermission(RECHT))
                .executes(z -> {
                    zeigeListe(z.getSource().getExecutor(), Heimatwerte.Art.HEIM);
                    return Command.SINGLE_SUCCESS;
                });
        // Jedes Literal mit eigenem .executes - sonst endete "/zuhause setzen" ohne Namen
        // in Brigadiers englischer Absage (Literal verdeckt sein Argument).
        haengeEigeneAn(wurzel, Heimatwerte.Art.HEIM);
        return wurzel
                .then(Commands.argument("name", StringArgumentType.word())
                        .suggests((zusammenhang, bauer) -> {
                            if (zusammenhang.getSource().getExecutor() instanceof Player p) {
                                eigeneNamen(p.getUniqueId(), Heimatwerte.Art.HEIM,
                                        bauer.getRemainingLowerCase()).forEach(bauer::suggest);
                            }
                            return bauer.buildFuture();
                        })
                        .executes(z -> {
                            reiseHeim(z.getSource().getExecutor(),
                                    StringArgumentType.getString(z, "name"));
                            return Command.SINGLE_SUCCESS;
                        }))
                .build();
    }

    /**
     * Die vier Zweige setzen, entfernen, liste, kaufen - fuer /zuhause UND /warp.
     *
     * <p>Bei /warp haengt {@code liste} zusaetzlich das Argument {@code spieler} an; das
     * macht {@link WarpBefehle} selbst ({@link #listeFuerWarp}).
     */
    void haengeEigeneAn(LiteralArgumentBuilder<CommandSourceStack> wurzel,
                        Heimatwerte.Art art) {
        wurzel.then(Commands.literal("setzen")
                        .executes(z -> {
                            zeigeListe(z.getSource().getExecutor(), art);
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.argument("name", StringArgumentType.word())
                                .executes(z -> {
                                    setze(z.getSource().getExecutor(), art,
                                            StringArgumentType.getString(z, "name"));
                                    return Command.SINGLE_SUCCESS;
                                })))
                .then(Commands.literal("entfernen")
                        .executes(z -> {
                            zeigeListe(z.getSource().getExecutor(), art);
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests((zusammenhang, bauer) -> {
                                    if (zusammenhang.getSource().getExecutor()
                                            instanceof Player p) {
                                        eigeneNamen(p.getUniqueId(), art,
                                                bauer.getRemainingLowerCase())
                                                .forEach(bauer::suggest);
                                    }
                                    return bauer.buildFuture();
                                })
                                .executes(z -> {
                                    entferne(z.getSource().getExecutor(), art,
                                            StringArgumentType.getString(z, "name"));
                                    return Command.SINGLE_SUCCESS;
                                })))
                .then(art == Heimatwerte.Art.WARP ? listeFuerWarp()
                        : Commands.literal("liste").executes(z -> {
                            zeigeListe(z.getSource().getExecutor(), art);
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("kaufen")
                        .executes(z -> {
                            biete(z.getSource().getExecutor(), art);
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.literal("bestaetigen")
                                .executes(z -> {
                                    kaufe(z.getSource().getExecutor(), art);
                                    return Command.SINGLE_SUCCESS;
                                })));
    }

    /** {@code /warp liste [spieler]}. */
    private LiteralArgumentBuilder<CommandSourceStack> listeFuerWarp() {
        return Commands.literal("liste")
                .executes(z -> {
                    zeigeListe(z.getSource().getExecutor(), Heimatwerte.Art.WARP);
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .suggests(HeimatBefehle::schlageSpielerVor)
                        .executes(z -> {
                            zeigeFremdeWarps(z.getSource().getExecutor(),
                                    StringArgumentType.getString(z, "spieler"));
                            return Command.SINGLE_SUCCESS;
                        }));
    }

    /** {@code /warp spieler <spieler> <warp>}. */
    LiteralArgumentBuilder<CommandSourceStack> spielerZweig() {
        return Commands.literal("spieler")
                .executes(z -> {
                    zeigeListe(z.getSource().getExecutor(), Heimatwerte.Art.WARP);
                    return Command.SINGLE_SUCCESS;
                })
                .then(Commands.argument("spieler", StringArgumentType.word())
                        .suggests(HeimatBefehle::schlageSpielerVor)
                        .executes(z -> {
                            zeigeFremdeWarps(z.getSource().getExecutor(),
                                    StringArgumentType.getString(z, "spieler"));
                            return Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.argument("warp", StringArgumentType.word())
                                .executes(z -> {
                                    reiseZuWarp(z.getSource().getExecutor(),
                                            StringArgumentType.getString(z, "spieler"),
                                            StringArgumentType.getString(z, "warp"));
                                    return Command.SINGLE_SUCCESS;
                                })));
    }

    private static java.util.concurrent.CompletableFuture<
            com.mojang.brigadier.suggestion.Suggestions> schlageSpielerVor(
            com.mojang.brigadier.context.CommandContext<CommandSourceStack> zusammenhang,
            com.mojang.brigadier.suggestion.SuggestionsBuilder bauer) {
        String anfang = bauer.getRemainingLowerCase();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getName().toLowerCase(java.util.Locale.ROOT).startsWith(anfang)) {
                bauer.suggest(p.getName());
            }
        }
        return bauer.buildFuture();
    }

    private List<String> eigeneNamen(UUID spieler, Heimatwerte.Art art, String anfang) {
        List<String> treffer = new ArrayList<>();
        for (String name : namen.getOrDefault(schluessel(spieler, art), List.of())) {
            if (name.startsWith(anfang)) {
                treffer.add(name);
            }
        }
        return treffer;
    }

    /** Liest die Punkte und merkt die Namen fuer die Tab-Ergaenzung. */
    private List<Heimatablage.Punkt> punkte(UUID spieler, Heimatwerte.Art art) {
        List<Heimatablage.Punkt> punkte = buch.punkte(spieler, art);
        namen.put(schluessel(spieler, art),
                punkte.stream().map(Heimatablage.Punkt::name).toList());
        return punkte;
    }

    private String artWort(Heimatwerte.Art art) {
        return sprache.wort(art == Heimatwerte.Art.HEIM ? ReiseSatz.HEIM_ART_HEIM
                : ReiseSatz.HEIM_ART_WARP, Einsatz.keine());
    }

    private static String befehl(Heimatwerte.Art art) {
        return art == Heimatwerte.Art.HEIM ? "/zuhause" : "/warp";
    }

    private void sende(Player spieler, ReiseSatz satz, Einsatz einsatz) {
        sprache.bau(satz, 1L, einsatz).forEach(spieler::sendMessage);
    }

    // --- Zweige -----------------------------------------------------------------

    void zeigeListe(Object empfaenger, Heimatwerte.Art art) {
        if (!(empfaenger instanceof Player spieler)) {
            return;
        }
        UUID wer = spieler.getUniqueId();
        List<Heimatablage.Punkt> punkte = punkte(wer, art);
        int grenze = grenze(spieler, werte.get(), art);
        int plaetze = buch.plaetze(wer, art, grenze);
        if (punkte.isEmpty()) {
            sende(spieler, ReiseSatz.HEIM_LISTE_LEER, Einsatz.von("art", artWort(art))
                    .mit("plaetze", plaetze).mit("befehl", befehl(art)));
            return;
        }
        List<String> namen = new ArrayList<>();
        for (int i = 0; i < punkte.size(); i++) {
            String name = punkte.get(i).name();
            namen.add(buch.aktiv(wer, art, i, grenze) ? name
                    : sprache.wort(ReiseSatz.HEIM_LISTE_RUHT, Einsatz.von("name", name)));
        }
        sende(spieler, ReiseSatz.HEIM_LISTE, Einsatz.von("art", artWort(art))
                .mit("liste", String.join(sprache.wort(ReiseSatz.HEIM_LISTE_TRENNER,
                        Einsatz.keine()), namen))
                .mit("belegt", punkte.size()).mit("plaetze", plaetze)
                .mit("befehl", befehl(art)));
    }

    void setze(Object empfaenger, Heimatwerte.Art art, String name) {
        if (!(empfaenger instanceof Player spieler)) {
            return;
        }
        Location ort = spieler.getLocation();
        int grenze = grenze(spieler, werte.get(), art);
        Heimatbuch.Setzbescheid bescheid = buch.setze(spieler.getUniqueId(), art, name,
                ort.getWorld().key().asString(), ort.getX(), ort.getY(), ort.getZ(),
                ort.getYaw(), ort.getPitch(), Instant.now(), grenze);
        punkte(spieler.getUniqueId(), art);
        String norm = Heimatbuch.norm(name);
        Einsatz e = Einsatz.von("art", artWort(art)).mit("name", norm);
        switch (bescheid) {
            case GESETZT -> sende(spieler, ReiseSatz.HEIM_GESETZT, e);
            case ERSETZT -> sende(spieler, ReiseSatz.HEIM_ERSETZT, e);
            case KEIN_PLATZ -> sende(spieler, ReiseSatz.HEIM_KEIN_PLATZ,
                    Einsatz.von("art", artWort(art))
                            .mit("plaetze", buch.plaetze(spieler.getUniqueId(), art, grenze))
                            .mit("befehl", befehl(art)));
            case NAME_UNGUELTIG -> sende(spieler, ReiseSatz.HEIM_NAME_UNGUELTIG,
                    Einsatz.von("name", name));
            case NAME_RESERVIERT -> sende(spieler, ReiseSatz.HEIM_NAME_RESERVIERT,
                    Einsatz.von("name", norm));
            case INAKTIV -> sende(spieler, ReiseSatz.HEIM_INAKTIV,
                    e.mit("befehl", befehl(art)));
        }
    }

    void entferne(Object empfaenger, Heimatwerte.Art art, String name) {
        if (!(empfaenger instanceof Player spieler)) {
            return;
        }
        Einsatz e = Einsatz.von("art", artWort(art)).mit("name", Heimatbuch.norm(name));
        boolean weg = buch.entferne(spieler.getUniqueId(), art, name);
        punkte(spieler.getUniqueId(), art);
        if (weg) {
            sende(spieler, ReiseSatz.HEIM_ENTFERNT, e);
        } else {
            sende(spieler, ReiseSatz.HEIM_UNBEKANNT, e.mit("befehl", befehl(art)));
        }
    }

    private static String schluessel(UUID spieler, Heimatwerte.Art art) {
        return spieler + "/" + art;
    }

    /** Der Satz aller Bundkaeufe bei Steuerschuld - beim Angebot und beim Kaufen. */
    private void steuerAbsage(Player spieler) {
        Steuerwache.kaufZeilen(sprache).forEach(spieler::sendMessage);
    }

    /** {@code kaufen} - nennt den Preis und merkt ihn fuer {@code kaufen bestaetigen}. */
    void biete(Object empfaenger, Heimatwerte.Art art) {
        if (!(empfaenger instanceof Player spieler)) {
            return;
        }
        long preis = buch.naechsterPreis(spieler.getUniqueId(), art,
                grenze(spieler, werte.get(), art));
        if (preis < 0L) {
            angebote.remove(schluessel(spieler.getUniqueId(), art));
            sende(spieler, ReiseSatz.HEIM_OBERGRENZE, Einsatz.von("art", artWort(art)));
            return;
        }
        // Schon beim Fragen [08.12.2026, F3] - das Bestaetigen fragt im Buch noch einmal.
        if (buch.bundkaufGesperrt(spieler.getUniqueId())) {
            angebote.remove(schluessel(spieler.getUniqueId(), art));
            steuerAbsage(spieler);
            return;
        }
        angebote.put(schluessel(spieler.getUniqueId(), art), preis);
        sende(spieler, ReiseSatz.HEIM_ANGEBOT, Einsatz.von("art", artWort(art))
                .mit("preis", sprache.betrag(preis)).mit("befehl", befehl(art)));
    }

    /**
     * {@code kaufen bestaetigen} - kauft zum GENANNTEN Preis. Ohne vorheriges Angebot wird
     * erst eines genannt: Zweimal bestaetigt kauft so nie den naechsten, doppelt so
     * teuren Platz ungesehen ({@link Heimatbuch.Kaufbescheid#PREIS_GEAENDERT}).
     */
    void kaufe(Object empfaenger, Heimatwerte.Art art) {
        if (!(empfaenger instanceof Player spieler)) {
            return;
        }
        Long erwartet = angebote.remove(schluessel(spieler.getUniqueId(), art));
        if (erwartet == null) {
            biete(spieler, art);
            return;
        }
        Heimatbuch.Kauf kauf = buch.kaufe(spieler.getUniqueId(), art,
                grenze(spieler, werte.get(), art), erwartet);
        Einsatz e = Einsatz.von("art", artWort(art));
        switch (kauf.bescheid()) {
            case GEKAUFT -> sende(spieler, ReiseSatz.HEIM_GEKAUFT,
                    e.mit("preis", sprache.betrag(kauf.preis()))
                            .mit("plaetze", kauf.plaetze()));
            case OBERGRENZE -> sende(spieler, ReiseSatz.HEIM_OBERGRENZE, e);
            case STEUERSCHULD -> steuerAbsage(spieler);
            case UNGEWISS -> sprache.bau(MarkSatz.UNGEWISS, 1L, Einsatz.keine())
                    .forEach(spieler::sendMessage);
            case ZU_WENIG_GELD -> sende(spieler, ReiseSatz.HEIM_ZU_WENIG,
                    e.mit("preis", sprache.betrag(kauf.preis())));
            case PREIS_GEAENDERT -> sende(spieler, ReiseSatz.HEIM_PREIS_GEAENDERT,
                    Einsatz.von("preis", sprache.betrag(kauf.preis()))
                            .mit("befehl", befehl(art)));
        }
    }

    /** {@code /zuhause <name>}. */
    void reiseHeim(Object empfaenger, String name) {
        if (!(empfaenger instanceof Player spieler)) {
            return;
        }
        punkte(spieler.getUniqueId(), Heimatwerte.Art.HEIM);
        Heimatbuch.Ziel ziel = buch.ziel(spieler.getUniqueId(), Heimatwerte.Art.HEIM, name,
                grenze(spieler, werte.get(), Heimatwerte.Art.HEIM));
        if (!meldeZiel(spieler, ziel, Heimatwerte.Art.HEIM, name)) {
            return;
        }
        Heimatablage.Punkt punkt = ziel.punkt().orElseThrow();
        fahre(spieler, punkt, sprache.wort(ReiseSatz.HEIM_AUFSCHRIFT,
                Einsatz.von("name", punkt.name())), Reisekostenwerte.Weg.HEIM);
    }

    /** {@code /warp spieler <spieler> <warp>} - auch zum eigenen. */
    void reiseZuWarp(Object empfaenger, String spielername, String name) {
        if (!(empfaenger instanceof Player spieler)) {
            return;
        }
        Optional<OfflinePlayer> besitzer = finde(spielername);
        if (besitzer.isEmpty()) {
            sende(spieler, ReiseSatz.HEIM_SPIELER_UNBEKANNT,
                    Einsatz.von("spieler", spielername));
            return;
        }
        Heimatbuch.Ziel ziel = buch.ziel(besitzer.get().getUniqueId(),
                Heimatwerte.Art.WARP, name, grenzeVon(besitzer.get().getUniqueId(),
                        Heimatwerte.Art.WARP));
        if (!meldeZiel(spieler, ziel, Heimatwerte.Art.WARP, name)) {
            return;
        }
        Heimatablage.Punkt punkt = ziel.punkt().orElseThrow();
        String anzeige = besitzer.get().getName() == null ? spielername
                : besitzer.get().getName();
        fahre(spieler, punkt, sprache.wort(ReiseSatz.HEIM_WARP_AUFSCHRIFT,
                        Einsatz.von("spieler", anzeige).mit("name", punkt.name())),
                Reisekostenwerte.Weg.SPIELERWARP);
    }

    /** {@code /warp liste <spieler>} - nur die anreisbaren Warps. */
    void zeigeFremdeWarps(Object empfaenger, String spielername) {
        if (!(empfaenger instanceof Player spieler)) {
            return;
        }
        Optional<OfflinePlayer> besitzer = finde(spielername);
        if (besitzer.isEmpty()) {
            sende(spieler, ReiseSatz.HEIM_SPIELER_UNBEKANNT,
                    Einsatz.von("spieler", spielername));
            return;
        }
        UUID wer = besitzer.get().getUniqueId();
        List<Heimatablage.Punkt> punkte = buch.punkte(wer, Heimatwerte.Art.WARP);
        int grenze = grenzeVon(wer, Heimatwerte.Art.WARP);
        List<String> namen = new ArrayList<>();
        for (int i = 0; i < punkte.size(); i++) {
            if (buch.aktiv(wer, Heimatwerte.Art.WARP, i, grenze)) {
                namen.add(punkte.get(i).name());
            }
        }
        String anzeige = besitzer.get().getName() == null ? spielername
                : besitzer.get().getName();
        if (namen.isEmpty()) {
            sende(spieler, ReiseSatz.HEIM_FREMDE_LISTE_LEER,
                    Einsatz.von("spieler", anzeige));
            return;
        }
        sende(spieler, ReiseSatz.HEIM_FREMDE_LISTE, Einsatz.von("spieler", anzeige)
                .mit("liste", String.join(sprache.wort(ReiseSatz.HEIM_LISTE_TRENNER,
                        Einsatz.keine()), namen)));
    }

    private static Optional<OfflinePlayer> finde(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return Optional.of(online);
        }
        return Optional.ofNullable(Bukkit.getOfflinePlayerIfCached(name));
    }

    /** Die zwei Absagen eines Ziels - {@code true}, wenn es anreisbar ist. */
    private boolean meldeZiel(Player spieler, Heimatbuch.Ziel ziel, Heimatwerte.Art art,
                              String name) {
        Einsatz e = Einsatz.von("art", artWort(art)).mit("name", Heimatbuch.norm(name))
                .mit("befehl", befehl(art));
        switch (ziel.bescheid()) {
            case UNBEKANNT -> {
                sende(spieler, ReiseSatz.HEIM_UNBEKANNT, e);
                return false;
            }
            case INAKTIV -> {
                sende(spieler, ReiseSatz.HEIM_INAKTIV, e);
                return false;
            }
            default -> {
                return true;
            }
        }
    }

    /**
     * Der Freistadt-Riegel [Offen 4]: Ein Punkt in einer Freistadt ist nur anreisbar, wenn
     * der REISENDE auch ueber {@code /warp freistadt} hineinduerfte. Sonst umginge ein
     * Heimatpunkt oder Warp die Auflage des Stadtbesitzers. Dieselbe Frage
     * ({@link Freistadtbuch#darfReisen}) und dieselbe Absage wie dort.
     *
     * @return die Absage, oder leer, wenn die Reise erlaubt ist
     */
    List<Component> freistadtAbsage(UUID reisender, String welt, double x, double z) {
        if (freistadtbuch == null || freistadtwelt == null || !freistadtwelt.equals(welt)) {
            return List.of();
        }
        Optional<Parzelle> stadt = freistadtbuch.stadtAn(welt, (int) Math.floor(x),
                (int) Math.floor(z));
        if (stadt.isEmpty()) {
            return List.of();
        }
        Freistadtbuch.Auflage auflage = freistadtbuch.darfReisen(stadt.get(), reisender);
        return auflage.erfuellt() ? List.of()
                : WarpBefehle.ohneAuflageZeilen(sprache, stadt.get().name(), auflage);
    }

    /**
     * Der Wolken-Riegel [Gutachten W1, 07.12.2026]: Ein Punkt auf einer vergebenen
     * Wolkeninsel ist nur anreisbar, wenn der REISENDE dort Eigentuemer oder Mitbauer ist
     * - oder wenn der Punkt dem heutigen EIGENTUEMER gehoert (sein oeffentlicher Warp auf
     * die eigene Insel bleibt so ein Angebot an alle).
     *
     * <p>Eine fremde Insel erreicht man sonst nur als Mitbauer oder mit Zustimmung
     * ({@code /tpa}). Ohne diesen Riegel wuerde ein dort gesetzter Punkt zur dauerhaften
     * Tuer: nach dem Austragen als Mitbauer, nach der Neuvergabe des Feldes und als
     * Spielerwarp fuer jeden. Gefragt wird beim Anreisen und nicht beim Setzen - der
     * Besitz aendert sich danach. Leere und Ankunftsfeld gehoeren niemandem und bleiben
     * frei.
     *
     * @param setzer wem der Punkt gehoert
     * @return die Absage, oder leer, wenn die Reise erlaubt ist
     */
    List<Component> wolkenAbsage(UUID reisender, UUID setzer, String welt, double x,
                                 double z, String name) {
        if (wolkenbuch == null || wolkenwelt == null || !wolkenwelt.equals(welt)) {
            return List.of();
        }
        Optional<Parzelle> insel = wolkenbuch.inselAn(welt, (int) Math.floor(x),
                (int) Math.floor(z));
        if (insel.isEmpty()) {
            return List.of();
        }
        // Eigentum und Mitbau, NICHT darfBauen: Jenes haengt am Zustand der Zeile und
        // sperrte den Eigentuemer einer ruhenden Insel von seiner eigenen aus.
        Parzelle hier = insel.get();
        boolean darf = reisender != null && (hier.gehoert(reisender)
                || hier.mitbauer().contains(reisender));
        if (darf || (setzer != null && hier.gehoert(setzer))) {
            return List.of();
        }
        return sprache.bau(ReiseSatz.HEIM_FREMDE_WOLKE, 1L, Einsatz.von("name", name));
    }

    /**
     * Die Reise zum gemeinsamen Heimatpunkt einer Ehe [11.12.2026, B39] - derselbe Weg wie
     * {@code /zuhause}: Preis {@code reisekosten.heim}, dieselben Riegel (Freistadt, Wolke;
     * gefragt wird der Setzer als Besitzer).
     */
    void fahreGemeinsam(Player spieler, Heimatablage.Punkt punkt, String aufschrift) {
        fahre(spieler, punkt, aufschrift, Reisekostenwerte.Weg.HEIM);
    }

    private void fahre(Player spieler, Heimatablage.Punkt punkt, String aufschrift,
                       Reisekostenwerte.Weg weg) {
        // Die Riegel VOR der Reise: Dahinter waeren sie ohne Server unerreichbar. Beide
        // Absagen gehen ueber DIESELBE Sendestelle.
        List<Component> absage = freistadtAbsage(spieler.getUniqueId(), punkt.welt(),
                punkt.x(), punkt.z());
        if (absage.isEmpty()) {
            absage = wolkenAbsage(spieler.getUniqueId(), punkt.besitzer(), punkt.welt(),
                    punkt.x(), punkt.z(), punkt.name());
        }
        if (!absage.isEmpty()) {
            absage.forEach(spieler::sendMessage);
            return;
        }
        NamespacedKey schluessel = NamespacedKey.fromString(punkt.welt());
        World welt = schluessel == null ? null : Bukkit.getWorld(schluessel);
        if (welt == null) {
            sende(spieler, ReiseSatz.HEIM_WELT_FEHLT, Einsatz.von("name", punkt.name()));
            return;
        }
        reise.fuehre(spieler, new Location(welt, punkt.x(), punkt.y(), punkt.z(),
                        punkt.yaw(), punkt.pitch()), aufschrift, null,
                List.of(new Reise.Zahler(spieler, weg)));
    }
}
