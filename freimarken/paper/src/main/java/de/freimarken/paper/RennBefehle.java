package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Regattabuch;
import de.freimarken.kern.Rennablage;
import de.freimarken.kern.Rennbuch;
import de.freimarken.kern.Rennstrecke;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * {@code /rennen} - die Uebersicht, das Zeitfahren, die Bestzeiten, die Anmeldung zum
 * geplanten Bootsrennen und, fuer das Team, das Zuruecksetzen [05.12.2026].
 *
 * <p><b>Das Zuruecksetzen traegt ein eigenes Recht</b> ({@link #RECHT_VERWALTEN}): Danach
 * zahlt das erste Ziel erneut.
 *
 * <p>Gestartet wird ueber die {@link Rennleitung} - derselbe Weg wie ein Startschild, mit
 * DEMSELBEN Recht.
 */
final class RennBefehle {

    /** {@code /rennen} und alles ausser dem Zuruecksetzen - fuer jeden. */
    static final String RECHT = "freimarken.rennen";

    /** {@code /rennen zuruecksetzen} - fuer das Team. */
    static final String RECHT_VERWALTEN = "freimarken.rennen.verwalten";

    /** Der Name des Befehls - er steht woertlich in den Saetzen der Sprachdatei. */
    static final String ARGUMENT = "rennen";

    static final String START = "start";

    static final String ABBRECHEN = "abbrechen";

    /** Dasselbe wie {@link #ABBRECHEN}, der kurze Name [06.12.2026]. */
    static final String STOP = "stop";

    static final String BESTZEITEN = "bestzeiten";

    static final String ANMELDEN = "anmelden";

    static final String ZURUECKSETZEN = "zuruecksetzen";

    /** Ein Trainingslauf - gratis, zaehlt nicht [07.12.2026, B4]. */
    static final String TRAINING = "training";

    /** Ein Wertungslauf - kostet rennen.startgeld und zaehlt [07.12.2026, B4]. */
    static final String WERTUNG = "wertung";

    /** Nach dem Ziel: dieselbe Strecke noch einmal [06.12.2026]. */
    static final String NOCHMAL = "nochmal";

    /** Nach dem Ziel: zurueck an den Start der Strecke [06.12.2026]. */
    static final String ZURUECK = "zurueck";

    /** So viele Zeilen hat die Bestenliste. */
    static final int PLAETZE_IM_CHAT = 10;

    /**
     * Woher die Kennung zu einem getippten Namen kommt - eine Naht, denn
     * {@code Bukkit.getOfflinePlayer} wirft ohne Server.
     */
    interface Namenssuche {

        /** Die Kennung, oder {@code null}, wenn der Server den Namen nicht kennt. */
        UUID kennungVon(String name);
    }

    private final Rennbuch buch;
    private final Regattabuch regatten;
    private final Rennleitung leitung;
    private final Sprache sprache;
    private final Clock uhr;
    private final Blocktext.Namensgeber namen;
    private final Namenssuche suche;
    private final Logger protokoll;

    RennBefehle(Rennbuch buch, Regattabuch regatten, Rennleitung leitung, Sprache sprache,
                Clock uhr, Blocktext.Namensgeber namen, Namenssuche suche, Logger protokoll) {
        if (buch == null || regatten == null || leitung == null || sprache == null
                || uhr == null || namen == null || suche == null || protokoll == null) {
            throw new IllegalArgumentException("/rennen braucht Buch, Regatten, Leitung,"
                    + " Sprache, Uhr, Namen, Namenssuche und Protokoll");
        }
        this.buch = buch;
        this.regatten = regatten;
        this.leitung = leitung;
        this.sprache = sprache;
        this.uhr = uhr;
        this.namen = namen;
        this.suche = suche;
        this.protokoll = protokoll;
    }

    /** Der Baum. */
    LiteralCommandNode<CommandSourceStack> rennen() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                // Gelesen wird der Stand des AUSFUEHRENDEN, gesendet an den, der getippt hat.
                .executes(z -> antworte(z, () -> uebersicht(z.getSource().getExecutor())))
                .then(Commands.literal(START)
                        // Ein eigenes executes AUF DEM LITERAL: Sonst endet der Zweig ohne
                        // Namen in Brigadiers englischem "Unknown or incomplete command".
                        .executes(z -> antworte(z, () -> satz(RennSatz.START_WER,
                                Einsatz.keine())))
                        .then(streckenargument()
                                .executes(z -> antworte(z, () -> starte(
                                        z.getSource().getExecutor(), strecke(z))))))
                // Training oder Wertungslauf [07.12.2026, B4] - die Klicktexte am Start rufen
                // diese zwei Zweige. Eigenes executes am Literal, wie bei start.
                .then(Commands.literal(TRAINING)
                        .executes(z -> antworte(z, () -> satz(RennSatz.START_WER,
                                Einsatz.keine())))
                        .then(streckenargument()
                                .executes(z -> antworte(z, () -> starte(
                                        z.getSource().getExecutor(), strecke(z), false)))))
                .then(Commands.literal(WERTUNG)
                        .executes(z -> antworte(z, () -> satz(RennSatz.START_WER,
                                Einsatz.keine())))
                        .then(streckenargument()
                                .executes(z -> antworte(z, () -> starte(
                                        z.getSource().getExecutor(), strecke(z), true)))))
                .then(Commands.literal(ABBRECHEN)
                        .executes(z -> antworte(z, () -> brecheAb(
                                z.getSource().getExecutor()))))
                // Derselbe Abbruch, der kurze Name - kein zweiter Weg, nur ein zweites Wort.
                .then(Commands.literal(STOP)
                        .executes(z -> antworte(z, () -> brecheAb(
                                z.getSource().getExecutor()))))
                .then(Commands.literal(BESTZEITEN)
                        .executes(z -> antworte(z, () -> satz(RennSatz.BESTZEITEN_WER,
                                Einsatz.keine())))
                        .then(streckenargument()
                                .executes(z -> antworte(z, () -> bestzeiten(
                                        z.getSource().getExecutor(), strecke(z))))))
                .then(Commands.literal(NOCHMAL)
                        .executes(z -> antworte(z, () -> rueckweg(
                                z.getSource().getExecutor(), true))))
                .then(Commands.literal(ZURUECK)
                        .executes(z -> antworte(z, () -> rueckweg(
                                z.getSource().getExecutor(), false))))
                .then(Commands.literal(ANMELDEN)
                        .executes(z -> antworte(z, () -> meldeAn(
                                z.getSource().getExecutor()))))
                .then(Commands.literal(ZURUECKSETZEN)
                        .requires(quelle -> quelle.getSender().hasPermission(RECHT_VERWALTEN))
                        .executes(z -> antworte(z, () -> satz(RennSatz.ZURUECKSETZEN_WER,
                                Einsatz.keine())))
                        .then(Commands.argument("spieler", StringArgumentType.word())
                                .executes(z -> antworte(z, () -> setzeZurueck(
                                        z.getSource().getSender(),
                                        StringArgumentType.getString(z, "spieler"), null)))
                                .then(streckenargument()
                                        .executes(z -> antworte(z, () -> setzeZurueck(
                                                z.getSource().getSender(),
                                                StringArgumentType.getString(z, "spieler"),
                                                strecke(z)))))))
                .build();
    }

    /** Das Argument "strecke" - mit den Namen der Strecken als Vorschlag. */
    private RequiredArgumentBuilder<CommandSourceStack, String> streckenargument() {
        return Commands.argument("strecke", StringArgumentType.word())
                .suggests((zusammenhang, bauer) -> {
                    String getippt = bauer.getRemaining().toLowerCase(Locale.ROOT);
                    for (Rennstrecke strecke : buch.verzeichnis().alle()) {
                        if (strecke.schluessel().startsWith(getippt)) {
                            bauer.suggest(strecke.schluessel());
                        }
                    }
                    return bauer.buildFuture();
                });
    }

    /**
     * Was der Rennleiter seiner Strecke zeigt [07.12.2026, O2] - null, wenn es die Strecke
     * nicht gibt (die Figur sagt dann "kommt bald").
     */
    Figurmenue.Rennlage lage(Player wer, String figur, String name) {
        Rennstrecke strecke = buch.verzeichnis().mitNamen(name);
        if (strecke == null) {
            return null;
        }
        // Die Zeiten mit "(Stufe N)" [C11] - ueber Rennaushang.zeit, DIE eine Stelle.
        List<Figurmenue.Platz> beste = new ArrayList<>();
        for (Rennablage.Zeitzeile z : buch.bestzeiten(strecke, 5)) {
            beste.add(platz(sprache, namen.von(z.spieler()), z));
        }
        Figurmenue.Platz woche = buch.wochenbester(strecke, uhr.instant())
                .map(z -> platz(sprache, namen.von(z.spieler()), z)).orElse(null);
        String eigene = buch.bestzeit(wer.getUniqueId(), strecke)
                .map(z -> Rennaushang.zeit(sprache, z)).orElse(null);
        return new Figurmenue.Rennlage(figur, strecke.schluessel(), strecke.titel(),
                sprache.betrag(buch.startgeld(strecke)), eigene, beste, woche,
                leitung.faehrt(wer.getUniqueId()));
    }

    /** Ein Platz im Renn-Menue: Name und Zeit, mit Stufe, wo eine gefahren wurde [C11]. */
    static Figurmenue.Platz platz(Sprache sprache, String name, Rennablage.Zeitzeile zeile) {
        return new Figurmenue.Platz(name, Rennaushang.zeit(sprache, zeile));
    }

    /** Der Rennleiter stellt an den Start seiner Strecke - leer heisst "steht". */
    List<Component> anDenStart(Player wer, String name) {
        return leitung.anDenStart(wer, name);
    }

    private static String strecke(CommandContext<CommandSourceStack> zusammenhang) {
        return StringArgumentType.getString(zusammenhang, "strecke");
    }

    /** {@code /rennen} - jede Strecke mit der eigenen Bestzeit und das naechste Bootsrennen. */
    List<Component> uebersicht(Entity wer) {
        if (buch.verzeichnis().leer()) {
            return satz(RennSatz.KEINE, Einsatz.keine());
        }
        List<Component> zeilen = new ArrayList<>(satz(RennSatz.UEBERSICHT_KOPF,
                Einsatz.keine()));
        for (Rennstrecke strecke : buch.verzeichnis().alle()) {
            Einsatz werte = Einsatz.von("titel", strecke.titel())
                    .mit("name", strecke.schluessel()).mit("art", artwort(strecke));
            Optional<Rennablage.Zeitzeile> eigene = Optional.empty();
            if (wer instanceof Player spieler) {
                try {
                    eigene = buch.bestzeit(spieler.getUniqueId(), strecke);
                } catch (RuntimeException fehler) {
                    protokoll.log(Level.WARNING, "Bestzeit nicht lesbar fuer "
                            + spieler.getName() + ": " + fehler.getClass().getSimpleName(),
                            fehler);
                    return satz(RennSatz.NICHT_LESBAR, Einsatz.keine());
                }
            }
            zeilen.addAll(eigene.isPresent()
                    ? satz(RennSatz.UEBERSICHT_ZEILE, werte.mit("zeit",
                            Rennzeit.text(eigene.get().zeitMs())))
                    : satz(RennSatz.UEBERSICHT_ZEILE_OHNE, werte));
        }
        regatten.naechste(uhr.instant()).ifPresent(regatta -> zeilen.addAll(satz(
                RennSatz.UEBERSICHT_REGATTA, Einsatz.von("titel", regattatitel())
                        .mit("wann", wann(regatta.beginn()))
                        .mit("ab", wann(regatta.anmeldungAb()))
                        .mit("startgeld", sprache.betrag(regatten.plan().startgeld())))));
        zeilen.addAll(satz(RennSatz.UEBERSICHT_FUSS, Einsatz.keine()));
        return zeilen;
    }

    private List<Component> starte(Entity wer, String name) {
        if (!(wer instanceof Player spieler)) {
            return satz(RennSatz.NUR_SPIELER, Einsatz.keine());
        }
        return leitung.starte(spieler, name);
    }

    private List<Component> starte(Entity wer, String name, boolean wertung) {
        if (!(wer instanceof Player spieler)) {
            return satz(RennSatz.NUR_SPIELER, Einsatz.keine());
        }
        return leitung.starte(spieler, name, wertung);
    }

    /** {@code /rennen nochmal} oder {@code /rennen zurueck} - die Grenzen prueft die Leitung. */
    List<Component> rueckweg(Entity wer, boolean nochmal) {
        if (!(wer instanceof Player spieler)) {
            return satz(RennSatz.NUR_SPIELER, Einsatz.keine());
        }
        return nochmal ? leitung.nochmal(spieler) : leitung.zumStart(spieler);
    }

    private List<Component> brecheAb(Entity wer) {
        if (!(wer instanceof Player spieler)) {
            return satz(RennSatz.NUR_SPIELER, Einsatz.keine());
        }
        return leitung.brecheAb(spieler);
    }

    /** {@code /rennen bestzeiten <strecke>} - die zehn Besten, der eigene Platz, die Woche. */
    List<Component> bestzeiten(Entity wer, String name) {
        Rennstrecke strecke = buch.verzeichnis().mitNamen(name);
        if (strecke == null) {
            return satz(RennSatz.UNBEKANNT, Einsatz.von("name", name));
        }
        List<Component> zeilen = new ArrayList<>(satz(RennSatz.BESTZEITEN_KOPF,
                Einsatz.von("titel", strecke.titel())));
        try {
            List<Rennablage.Zeitzeile> liste = buch.bestzeiten(strecke, PLAETZE_IM_CHAT);
            if (liste.isEmpty()) {
                zeilen.addAll(satz(RennSatz.BESTZEITEN_LEER, Einsatz.keine()));
            }
            for (int platz = 0; platz < liste.size(); platz++) {
                Rennablage.Zeitzeile zeile = liste.get(platz);
                zeilen.addAll(satz(RennSatz.BESTZEITEN_ZEILE, Einsatz.von("platz", platz + 1)
                        .mit("name", namen.von(zeile.spieler()))
                        .mit("zeit", Rennaushang.zeit(sprache, zeile))));
            }
            Optional<Rennablage.Zeitzeile> woche = buch.wochenbester(strecke, uhr.instant());
            woche.ifPresent(bester -> zeilen.addAll(satz(RennSatz.BESTZEITEN_WOCHE,
                    Einsatz.von("name", namen.von(bester.spieler()))
                            .mit("zeit", Rennaushang.zeit(sprache, bester)))));
            if (wer instanceof Player spieler) {
                Optional<Rennablage.Zeitzeile> eigene = buch.bestzeit(spieler.getUniqueId(),
                        strecke);
                zeilen.addAll(eigene.isPresent()
                        ? satz(RennSatz.BESTZEITEN_EIGENE, Einsatz.von("platz",
                                buch.platz(spieler.getUniqueId(), strecke))
                                .mit("fahrer", buch.fahrer(strecke))
                                .mit("zeit", Rennzeit.text(eigene.get().zeitMs())))
                        : satz(RennSatz.BESTZEITEN_KEINE_EIGENE, Einsatz.keine()));
            }
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Bestzeiten nicht lesbar: "
                    + fehler.getClass().getSimpleName(), fehler);
            return satz(RennSatz.NICHT_LESBAR, Einsatz.keine());
        }
        return zeilen;
    }

    /** {@code /rennen anmelden} - zum Bootsrennen, dessen Anmeldung gerade offen ist. */
    List<Component> meldeAn(Entity wer) {
        if (!(wer instanceof Player spieler)) {
            return satz(RennSatz.NUR_SPIELER, Einsatz.keine());
        }
        Regattabuch.Entscheid entscheid = regatten.meldeAn(spieler.getUniqueId());
        return switch (entscheid.bescheid()) {
            case ANGEMELDET -> satz(RennSatz.ANMELDEN_OK, Einsatz.von("startgeld",
                            sprache.betrag(entscheid.startgeld()))
                    .mit("topf", sprache.betrag(entscheid.topf()))
                    .mit("wann", entscheid.regatta().map(r -> wann(r.beginn())).orElse("")));
            case SCHON_DABEI -> satz(RennSatz.ANMELDEN_SCHON, Einsatz.von("wann",
                    entscheid.regatta().map(r -> wann(r.beginn())).orElse("")));
            case GESCHLOSSEN -> entscheid.regatta().isPresent()
                    ? satz(RennSatz.ANMELDEN_GESCHLOSSEN, Einsatz.von("wann",
                            wann(entscheid.regatta().get().beginn()))
                            .mit("ab", wann(entscheid.regatta().get().anmeldungAb())))
                    : satz(RennSatz.ANMELDEN_KEINES, Einsatz.keine());
            case VOLL -> satz(RennSatz.ANMELDEN_VOLL, Einsatz.von("plaetze",
                    regatten.plaetze()));
            case ZU_WENIG_MARK -> satz(RennSatz.ANMELDEN_ZU_WENIG, Einsatz.von("startgeld",
                    sprache.betrag(entscheid.startgeld()))
                    .mit("guthaben", sprache.betrag(entscheid.guthaben())));
            case AUS -> satz(RennSatz.ANMELDEN_KEINES, Einsatz.keine());
            case UNGEWISS -> sprache.bau(MarkSatz.UNGEWISS, 1L, Einsatz.keine());
            // Diese kommen von der Abrechnung und nie von einer Anmeldung. Ohne default,
            // damit ein neuer Bescheid hier gefragt wird.
            case GESTOERT, ABGERECHNET, ERSTATTET, SCHON_ABGERECHNET, NIEMAND_DABEI ->
                    satz(RennSatz.ANMELDEN_GESTOERT, Einsatz.keine());
        };
    }

    /** {@code /rennen zuruecksetzen <spieler> [strecke]} - danach zahlt das erste Ziel erneut. */
    List<Component> setzeZurueck(CommandSender wer, String name, String streckenname) {
        Rennstrecke strecke = null;
        if (streckenname != null) {
            strecke = buch.verzeichnis().mitNamen(streckenname);
            if (strecke == null) {
                return satz(RennSatz.UNBEKANNT, Einsatz.von("name", streckenname));
            }
        }
        UUID kennung = suche.kennungVon(name);
        if (kennung == null) {
            return satz(RennSatz.ZURUECKSETZEN_UNBEKANNT, Einsatz.von("spieler", name));
        }
        int geloescht;
        try {
            geloescht = buch.setzeZurueck(kennung, strecke);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Rennzeiten von " + name + " nicht zurueckgesetzt: "
                    + fehler.getClass().getSimpleName(), fehler);
            return satz(RennSatz.NICHT_LESBAR, Einsatz.keine());
        }
        if (geloescht == 0) {
            return satz(RennSatz.ZURUECKSETZEN_NICHTS, Einsatz.von("spieler", name));
        }
        String welche = strecke == null ? sprache.wort(RennSatz.ALLE_STRECKEN, Einsatz.keine())
                : strecke.titel();
        protokoll.info(wer.getName() + " hat die Rennzeiten von " + name + " (" + kennung
                + ") zurueckgesetzt (" + (strecke == null ? "alle Strecken"
                : strecke.schluessel()) + ") - " + geloescht + " Zeilen. Das erste Ziel zahlt"
                + " erneut.");
        return satz(RennSatz.ZURUECKGESETZT, Einsatz.von("spieler", name)
                .mit("anzahl", geloescht).mit("strecke", welche));
    }

    private String artwort(Rennstrecke strecke) {
        return sprache.wort(switch (strecke.art()) {
            case BOOT -> RennSatz.ART_BOOT;
            case LAUF -> RennSatz.ART_LAUF;
            case PFERD -> RennSatz.ART_PFERD;
            case FLUG -> RennSatz.ART_FLUG;
            case SCHIESSEN -> RennSatz.ART_SCHIESSEN;
        }, Einsatz.keine());
    }

    private String regattatitel() {
        return regatten.strecke().map(Rennstrecke::titel).orElse("");
    }

    private String wann(Instant wann) {
        return sprache.muster(RennSatz.WANN_MUSTER).format(wann.atZone(regatten.zone()));
    }

    private List<Component> satz(RennSatz satz, Einsatz werte) {
        return sprache.bau(satz, 1L, werte);
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static int antworte(CommandContext<CommandSourceStack> z,
                                Supplier<List<Component>> was) {
        was.get().forEach(z.getSource().getSender()::sendMessage);
        return Command.SINGLE_SUCCESS;
    }
}
