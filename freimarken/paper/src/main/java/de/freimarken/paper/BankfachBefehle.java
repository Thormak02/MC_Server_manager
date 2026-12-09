package de.freimarken.paper;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import de.freimarken.kern.Bankfach;
import de.freimarken.kern.Bankfachbuch;
import de.freimarken.kern.Bankfachwerte;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * {@code /bankfach} - die Bankfaecher im Muenzhaus [07.12.2026, C3], und die Wache beim
 * Beitritt. Der Hauptweg ist der Kaemmerer (Ortsmenue {@code bankfach}); der Befehl ist der
 * Rueckfall und derselbe Weg, den die Knoepfe tippen.
 *
 * <p>{@code /bankfach [liste]} zeigt Faecher und Preise, {@code mieten <groesse>} nennt den
 * Preis und merkt ihn, {@code mieten <groesse> bestaetigen} bucht GENAU den gemerkten Preis
 * (sonst ein neues Angebot), {@code zahlen} begleicht die offene Miete, {@code kuendigen
 * <nr> [bestaetigen]} legt den Inhalt ins Abholfach (Bereich Bankfach; heraus gibt ihn nur der
 * Kaemmerer). Gerechnet wird im {@link Bankfachbuch}.
 *
 * <p>Die Wache beim Beitritt liefert die Raeumung als ZUSTAND aus (die geraeumte Zeile wird
 * erst nach dem Senden geloescht) und erinnert an eine offene Miete. EIN Recht fuer alles:
 * Jeder Zweig betrifft nur den, der tippt.
 */
final class BankfachBefehle implements Listener {

    /** {@code /bankfach} - fuer jeden. */
    static final String RECHT = "freimarken.bankfach";
    static final String ARGUMENT = "bankfach";
    static final String LISTE = "liste";
    static final String MIETEN = "mieten";
    static final String ZAHLEN = "zahlen";
    static final String KUENDIGEN = "kuendigen";
    static final String BESTAETIGEN = "bestaetigen";

    private final Bankfachbuch buch;
    private final Sprache sprache;
    private final Logger protokoll;
    /** Das gemerkte Angebot je Spieler: {@code groesse:preis}. */
    private final Map<UUID, String> angebote = new ConcurrentHashMap<>();
    /** Die gestellte Kuendigungsfrage je Spieler als "nr:id" - gilt fuer EINE Bestaetigung. */
    private final Map<UUID, String> kuendigungen = new ConcurrentHashMap<>();

    BankfachBefehle(Bankfachbuch buch, Sprache sprache, Logger protokoll) {
        if (buch == null || sprache == null || protokoll == null) {
            throw new IllegalArgumentException("/bankfach braucht Buch, Sprache und Protokoll");
        }
        this.buch = buch;
        this.sprache = sprache;
        this.protokoll = protokoll;
    }

    Bankfachbuch buch() {
        return buch;
    }

    /** Der Bankfach-Abholbereich [08.12.2026, E1] - einmal beim Start. */
    private volatile Abholbuch abholbuch;

    void gibAbholbuch(Abholbuch abholbuch) {
        this.abholbuch = abholbuch;
    }

    /**
     * Wer im selben Tagestakt mitlaeuft [08.12.2026, D1]: der Wochenlauf der Hausmiete -
     * kein zweiter Zeitgeber. Ab Werk niemand; dass das Plugin ihn setzt, haelt
     * GrenzeBahnBTest.
     */
    private volatile Runnable mitlaeufer = () -> { };

    void gibMitlaeufer(Runnable laeufer) {
        this.mitlaeufer = laeufer == null ? () -> { } : laeufer;
    }

    /**
     * Gibt Bankfach-Ware heraus (Kuendigen, Raeumen) - NUR hier beim Kaemmerer, die Figur
     * ist die Reichweite. {@code /laden abholfach} sieht diesen Bereich nicht.
     */
    List<Component> holeAb(Player wer) {
        if (abholbuch == null) {
            return sprache.bau(MarkSatz.BANKFACH_STOERUNG, 1L, Einsatz.keine());
        }
        return Miettext.abholZeilen(sprache, abholbuch.hole(wer.getUniqueId(),
                Ladenware.fuer(wer), Ladenware.freiePlaetze(wer), Abholbuch.BANKFACH));
    }

    /** Der Baum - jedes Literal mit eigenem executes. */
    LiteralCommandNode<CommandSourceStack> bankfach() {
        return Commands.literal(ARGUMENT)
                .requires(quelle -> quelle.getSender().hasPermission(RECHT))
                .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor())))
                .then(Commands.literal(LISTE)
                        .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor()))))
                .then(Commands.literal(MIETEN)
                        .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor())))
                        .then(Commands.argument("groesse", StringArgumentType.word())
                                .suggests(this::groessenVorschlag)
                                .executes(z -> antworte(z, () -> mieten(
                                        z.getSource().getExecutor(),
                                        StringArgumentType.getString(z, "groesse"), false)))
                                .then(Commands.literal(BESTAETIGEN)
                                        .executes(z -> antworte(z, () -> mieten(
                                                z.getSource().getExecutor(),
                                                StringArgumentType.getString(z, "groesse"),
                                                true))))))
                .then(Commands.literal(ZAHLEN)
                        .executes(z -> antworte(z, () -> zahlen(z.getSource().getExecutor()))))
                .then(Commands.literal(KUENDIGEN)
                        .executes(z -> antworte(z, () -> liste(z.getSource().getExecutor())))
                        .then(Commands.argument("nr", IntegerArgumentType.integer(1))
                                .executes(z -> antworte(z, () -> kuendigen(
                                        z.getSource().getExecutor(),
                                        IntegerArgumentType.getInteger(z, "nr"), false)))
                                .then(Commands.literal(BESTAETIGEN)
                                        .executes(z -> antworte(z, () -> kuendigen(
                                                z.getSource().getExecutor(),
                                                IntegerArgumentType.getInteger(z, "nr"),
                                                true))))))
                .build();
    }

    private CompletableFuture<Suggestions> groessenVorschlag(
            CommandContext<CommandSourceStack> z, SuggestionsBuilder bauer) {
        String anfang = bauer.getRemainingLowerCase();
        buch.werte().groessen().keySet().stream().filter(s -> s.startsWith(anfang))
                .forEach(bauer::suggest);
        return bauer.buildFuture();
    }

    // --- Die Zweige ----------------------------------------------------------------------

    /** {@code /bankfach}: eigene Faecher und Preise. */
    List<Component> liste(Entity wer) {
        if (!(wer instanceof Player spieler)) {
            return sprache.bau(MarkSatz.BANKFACH_KONSOLE, 1L, Einsatz.keine());
        }
        try {
            return listeZeilen(sprache, buch.faecher(spieler.getUniqueId()), buch.werte());
        } catch (RuntimeException fehler) {
            return stoerung("Liste", fehler);
        }
    }

    /** {@code /bankfach mieten <groesse> [bestaetigen]}. */
    List<Component> mieten(Entity wer, String groesse, boolean bestaetigt) {
        if (!(wer instanceof Player spieler)) {
            return sprache.bau(MarkSatz.BANKFACH_KONSOLE, 1L, Einsatz.keine());
        }
        UUID id = spieler.getUniqueId();
        try {
            String name = groesse.toLowerCase(java.util.Locale.ROOT);
            if (!bestaetigt) {
                return merke(spieler, name);
            }
            String gemerkt = angebote.get(id);
            long preis = -1L;
            if (gemerkt != null && gemerkt.startsWith(name + ":")) {
                preis = Long.parseLong(gemerkt.substring(name.length() + 1));
            }
            if (preis < 0L) {
                return merke(spieler, name);
            }
            Bankfachbuch.Ergebnis e = buch.miete(id, name, preis);
            // Das Angebot geht erst NACH den Riegeln weg [B3, wie /haus mieten]: Gebucht
            // (oder vielleicht gebucht) verbraucht es, ein neuer Preis ersetzt es, eine
            // Absage (zu wenig Geld ...) laesst es stehen.
            switch (e.bescheid()) {
                case GUT, UNGEWISS -> angebote.remove(id, gemerkt);
                case NEUES_ANGEBOT -> angebote.put(id, name + ":" + e.betrag());
                default -> { }
            }
            return mietZeilen(sprache, e, name, buch.werte());
        } catch (RuntimeException fehler) {
            return stoerung("Mieten", fehler);
        }
    }

    /**
     * Nennt den Preis und merkt ihn - auch fuer die Bestaetigungsseite des Kaemmerers.
     *
     * @return die Zeilen; bei einer Absage ohne Angebot
     */
    List<Component> merke(Player wer, String groesse) {
        Bankfachbuch.Ergebnis e = buch.bieteMieten(wer.getUniqueId(), groesse);
        if (e.bescheid() != Bankfachbuch.Bescheid.GUT) {
            angebote.remove(wer.getUniqueId());
            return mietZeilen(sprache, e, groesse, buch.werte());
        }
        angebote.put(wer.getUniqueId(), groesse + ":" + e.betrag());
        Bankfachwerte.Groesse g = buch.werte().groessen().get(groesse);
        return sprache.bau(MarkSatz.BANKFACH_ANGEBOT, 1L, Einsatz.von("groesse", groesse)
                .mit("plaetze", g.plaetze()).mit("miete", sprache.betrag(e.betrag())));
    }

    /** {@code /bankfach zahlen}. */
    List<Component> zahlen(Entity wer) {
        if (!(wer instanceof Player spieler)) {
            return sprache.bau(MarkSatz.BANKFACH_KONSOLE, 1L, Einsatz.keine());
        }
        try {
            return zahlZeilen(sprache, buch.zahle(spieler.getUniqueId()));
        } catch (RuntimeException fehler) {
            return stoerung("Zahlen", fehler);
        }
    }

    /** {@code /bankfach kuendigen <nr> [bestaetigen]}. */
    List<Component> kuendigen(Entity wer, int nr, boolean bestaetigt) {
        if (!(wer instanceof Player spieler)) {
            return sprache.bau(MarkSatz.BANKFACH_KONSOLE, 1L, Einsatz.keine());
        }
        try {
            UUID id = spieler.getUniqueId();
            // Bestaetigt wird nur die GESTELLTE Frage: Nummer und Kennung des Fachs. Ohne
            // Merker, mit anderer Nummer oder unter derselben Nummer ein neues Fach: neu fragen.
            String gemerkt = bestaetigt ? kuendigungen.remove(id) : null;
            long gefragt = -1L;
            if (gemerkt != null && gemerkt.startsWith(nr + ":")) {
                gefragt = Long.parseLong(gemerkt.substring(gemerkt.indexOf(':') + 1));
            }
            Bankfachbuch.Ergebnis e;
            boolean vollzogen = false;
            if (gefragt >= 0L) {
                e = buch.kuendige(id, nr, gefragt);
                vollzogen = e.bescheid() != Bankfachbuch.Bescheid.NEUES_ANGEBOT;
                if (!vollzogen) {
                    e = buch.bieteKuendigen(id, nr);
                }
            } else {
                e = buch.bieteKuendigen(id, nr);
            }
            if (!vollzogen && e.bescheid() == Bankfachbuch.Bescheid.GUT) {
                kuendigungen.put(id, nr + ":" + e.fach().id());
            }
            if (e.bescheid() == Bankfachbuch.Bescheid.UNLESBAR) {
                protokoll.severe("Bankfach " + nr + " von " + id + ": Inhalt nicht lesbar -"
                        + " nicht gekuendigt, nichts veraendert.");
            }
            return kuendigZeilen(sprache, e, nr, vollzogen);
        } catch (RuntimeException fehler) {
            return stoerung("Kuendigen", fehler);
        }
    }

    private List<Component> stoerung(String was, RuntimeException fehler) {
        protokoll.log(Level.WARNING, "Bankfach: " + was + " gescheitert ("
                + fehler.getClass().getSimpleName() + ")", fehler);
        return sprache.bau(MarkSatz.BANKFACH_STOERUNG, 1L, Einsatz.keine());
    }

    // --- Die Wache beim Beitritt ---------------------------------------------------------

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        meldeAn(ereignis.getPlayer());
    }

    /** Liefert Raeumungen aus (lesen, senden, dann loeschen) und erinnert an offene Miete. */
    void meldeAn(Player spieler) {
        try {
            UUID id = spieler.getUniqueId();
            for (Bankfach f : buch.geraeumte(id)) {
                sende(spieler, sprache.bau(MarkSatz.BANKFACH_GERAEUMT_BEITRITT, 1L,
                        Einsatz.von("nr", f.nr()).mit("wochen", f.ausfaelle())));
                buch.vergiss(f);
            }
            long schuld = buch.schuld(id);
            if (schuld > 0L) {
                sende(spieler, sprache.bau(MarkSatz.BANKFACH_GESPERRT_BEITRITT, 1L,
                        Einsatz.von("schuld", sprache.betrag(schuld))));
            }
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Bankfach: Nachricht beim Beitritt nicht moeglich ("
                    + fehler.getClass().getSimpleName() + ")", fehler);
        }
    }

    // --- Der Wochenlauf ------------------------------------------------------------------

    /**
     * Ein Schlag des Takts - laeuft einmal am Tag ueber die faelligen Faecher. Eine
     * Stoerung landet im Protokoll, nie im Takt.
     *
     * @param online wer gerade da ist (Raeumung sofort melden) - null heisst niemand
     */
    void takt(java.util.function.Function<UUID, Player> online) {
        try {
            for (Bankfachbuch.Posten p : buch.imTakt()) {
                Bankfach f = p.fach();
                String wer = f == null ? "-" : f.spieler() + " Fach " + f.nr();
                switch (p.ausgang()) {
                    case BEZAHLT -> protokoll.info("Bankfach " + wer + ": " + p.betrag()
                            + " Mark Miete gebucht.");
                    case GESPERRT -> {
                        boolean steuer = Bankfachbuch.GRUND_STEUERSCHULD.equals(p.grund());
                        protokoll.info("Bankfach " + wer + ": Miete "
                                + (steuer ? "wegen Steuerschuld nicht weitergezahlt"
                                        : "fehlt") + " - gesperrt, offen " + p.betrag()
                                + " Mark.");
                        // Steuerschuld [F4]: der Grund steht im Posten - wer da ist, liest
                        // ihn sofort; sonst sagt es der Beitritt (Bankfach- und Steuerzeile).
                        Player da = !steuer || online == null ? null
                                : online.apply(f.spieler());
                        if (da != null && da.isOnline()) {
                            sende(da, Steuerwache.mieteZeilen(sprache));
                        }
                    }
                    case GERAEUMT -> {
                        protokoll.info("Bankfach " + wer + ": nach " + f.ausfaelle()
                                + " Wochen Sperre geraeumt, " + p.betrag()
                                + " Stapel im Abholfach (beim Kaemmerer).");
                        Player da = online == null ? null : online.apply(f.spieler());
                        if (da != null && da.isOnline()) {
                            meldeAn(da);
                        }
                    }
                    case VERALTET -> protokoll.info("Bankfach " + wer + ": inzwischen"
                            + " geaendert - der naechste Lauf sieht es neu.");
                    case UNLESBAR -> protokoll.severe("Bankfach " + wer + ": Inhalt nicht"
                            + " lesbar (" + p.grund() + ") - nicht geraeumt, nichts verworfen,"
                            + " das Fach bleibt gesperrt. Die Zeile braucht das Team; die"
                            + " Klage kommt einmal am Tag.");
                    default -> protokoll.severe("Bankfach " + wer + ": " + p.ausgang()
                            + " (" + p.grund() + ") - der naechste Takt versucht es wieder,"
                            + " nichts ist verloren.");
                }
            }
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Bankfach: Wochenlauf gescheitert ("
                    + fehler.getClass().getSimpleName() + ")", fehler);
        }
        // Der Mitlaeufer [D1] in eigenem Fang: seine Stoerung haelt die Bankfaecher nicht auf.
        try {
            mitlaeufer.run();
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Hausmiete: Wochenlauf gescheitert ("
                    + fehler.getClass().getSimpleName() + ")", fehler);
        }
    }

    // --- Das Menue des Kaemmerers --------------------------------------------------------

    /** Die Lage fuer die Seiten des Kaemmerers. */
    Figurmenue.Kammerlage lage(Player wer, String figur) {
        UUID id = wer.getUniqueId();
        Bankfachwerte w = buch.werte();
        DateTimeFormatter tag = sprache.muster(MarkSatz.BANKFACH_TAG_MUSTER);
        List<Figurmenue.Fachzeile> faecher = new ArrayList<>();
        for (Bankfach f : buch.faecher(id)) {
            faecher.add(new Figurmenue.Fachzeile(f.nr(), f.groesse(), f.plaetze(),
                    sprache.betrag(f.miete()), tag.format(f.bezahltBis()),
                    f.gesperrt() ? sprache.betrag(f.schuld()) : null));
        }
        List<Figurmenue.Mietgroesse> groessen = new ArrayList<>();
        if (w.an()) {
            w.groessen().forEach((name, g) -> groessen.add(new Figurmenue.Mietgroesse(name,
                    g.plaetze(), sprache.betrag(g.mieteJeWoche()))));
        }
        long schuld = buch.schuld(id);
        return new Figurmenue.Kammerlage(figur, faecher, groessen,
                schuld > 0L ? sprache.betrag(schuld) : null, w.raeumungNachWochen());
    }

    /** Fuer die Bestaetigungsseite des Kuendigens: leer heisst erlaubt. */
    List<Component> frageKuendigen(Player wer, int nr) {
        Bankfachbuch.Ergebnis e = buch.bieteKuendigen(wer.getUniqueId(), nr);
        if (e.bescheid() != Bankfachbuch.Bescheid.GUT) {
            return kuendigZeilen(sprache, e, nr, false);
        }
        kuendigungen.put(wer.getUniqueId(), nr + ":" + e.fach().id());
        return List.of();
    }

    /** Fuer die Bestaetigungsseite des Mietens: leer heisst gemerkt und erlaubt. */
    List<Component> frageMieten(Player wer, String groesse) {
        Bankfachbuch.Ergebnis e = buch.bieteMieten(wer.getUniqueId(), groesse);
        if (e.bescheid() != Bankfachbuch.Bescheid.GUT) {
            return mietZeilen(sprache, e, groesse, buch.werte());
        }
        angebote.put(wer.getUniqueId(), groesse + ":" + e.betrag());
        return List.of();
    }

    // --- Die Naht: Zeilen ohne Player und ohne Bukkit ----------------------------------

    static List<Component> listeZeilen(Sprache sprache, List<Bankfach> faecher,
                                       Bankfachwerte werte) {
        List<Component> zeilen = new ArrayList<>(
                sprache.bau(MarkSatz.BANKFACH_KOPF, 1L, Einsatz.keine()));
        DateTimeFormatter tag = sprache.muster(MarkSatz.BANKFACH_TAG_MUSTER);
        if (faecher.isEmpty()) {
            zeilen.addAll(sprache.bau(MarkSatz.BANKFACH_LEER, 1L, Einsatz.keine()));
        }
        for (Bankfach f : faecher) {
            if (f.gesperrt()) {
                zeilen.addAll(sprache.bau(MarkSatz.BANKFACH_FACH_GESPERRT, 1L,
                        Einsatz.von("nr", f.nr()).mit("groesse", f.groesse())
                                .mit("schuld", sprache.betrag(f.schuld()))));
            } else {
                zeilen.addAll(sprache.bau(MarkSatz.BANKFACH_FACH, 1L, Einsatz.von("nr", f.nr())
                        .mit("groesse", f.groesse()).mit("plaetze", f.plaetze())
                        .mit("miete", sprache.betrag(f.miete()))
                        .mit("tag", tag.format(f.bezahltBis()))));
            }
        }
        if (!werte.an()) {
            zeilen.addAll(sprache.bau(MarkSatz.BANKFACH_AUS, 1L, Einsatz.keine()));
            return zeilen;
        }
        zeilen.addAll(sprache.bau(MarkSatz.BANKFACH_PREISE_KOPF, 1L, Einsatz.keine()));
        werte.groessen().forEach((name, g) -> zeilen.addAll(sprache.bau(MarkSatz.BANKFACH_PREIS,
                1L, Einsatz.von("groesse", name).mit("plaetze", g.plaetze())
                        .mit("miete", sprache.betrag(g.mieteJeWoche())))));
        return zeilen;
    }

    static List<Component> mietZeilen(Sprache sprache, Bankfachbuch.Ergebnis e, String groesse,
                                      Bankfachwerte werte) {
        return switch (e.bescheid()) {
            case GUT -> sprache.bau(MarkSatz.BANKFACH_GEMIETET, 1L, Einsatz.von("nr",
                            e.fach().nr()).mit("groesse", groesse)
                    .mit("miete", sprache.betrag(e.betrag()))
                    .mit("tag", sprache.muster(MarkSatz.BANKFACH_TAG_MUSTER)
                            .format(e.fach().bezahltBis())));
            case AUS -> sprache.bau(MarkSatz.BANKFACH_AUS, 1L, Einsatz.keine());
            case UNBEKANNTE_GROESSE -> sprache.bau(MarkSatz.BANKFACH_UNBEKANNT, 1L,
                    Einsatz.von("liste", String.join(", ", werte.groessen().keySet())));
            case STEUERSCHULD -> Steuerwache.kaufZeilen(sprache);
            case HOECHSTZAHL -> sprache.bau(MarkSatz.BANKFACH_HOECHSTZAHL, 1L,
                    Einsatz.von("anzahl", werte.hoechstensJeSpieler()));
            case GESPERRT -> sprache.bau(MarkSatz.BANKFACH_GESPERRT_MIETEN, 1L,
                    Einsatz.von("schuld", sprache.betrag(e.betrag())));
            case ZU_WENIG_GELD -> sprache.bau(MarkSatz.BANKFACH_ZU_WENIG, 1L,
                    Einsatz.von("betrag", sprache.betrag(e.betrag())));
            case NEUES_ANGEBOT -> sprache.bau(MarkSatz.BANKFACH_NEUES_ANGEBOT, 1L,
                    Einsatz.von("betrag", sprache.betrag(e.betrag())));
            case UNGEWISS -> sprache.bau(MarkSatz.BANKFACH_UNGEWISS, 1L, Einsatz.keine());
            default -> sprache.bau(MarkSatz.BANKFACH_VERALTET, 1L, Einsatz.keine());
        };
    }

    static List<Component> zahlZeilen(Sprache sprache, Bankfachbuch.Ergebnis e) {
        return switch (e.bescheid()) {
            case NICHTS_OFFEN -> sprache.bau(MarkSatz.BANKFACH_ZAHLEN_NICHTS, 1L,
                    Einsatz.keine());
            case GUT -> sprache.bau(MarkSatz.BANKFACH_ZAHLEN_BEZAHLT, 1L,
                    Einsatz.von("betrag", sprache.betrag(e.betrag())));
            case TEILWEISE -> sprache.bau(MarkSatz.BANKFACH_ZAHLEN_REST, 1L,
                    Einsatz.von("betrag", sprache.betrag(e.betrag()))
                            .mit("rest", sprache.betrag(e.rest())));
            case ZU_WENIG_GELD -> sprache.bau(MarkSatz.BANKFACH_ZAHLEN_LEER, 1L,
                    Einsatz.von("rest", sprache.betrag(e.rest())));
            default -> sprache.bau(MarkSatz.BANKFACH_UNGEWISS, 1L, Einsatz.keine());
        };
    }

    static List<Component> kuendigZeilen(Sprache sprache, Bankfachbuch.Ergebnis e, int nr,
                                         boolean bestaetigt) {
        return switch (e.bescheid()) {
            case GUT -> bestaetigt
                    ? sprache.bau(MarkSatz.BANKFACH_GEKUENDIGT, 1L, Einsatz.von("nr", nr)
                            .mit("stapel", e.stapel()))
                    : sprache.bau(MarkSatz.BANKFACH_KUENDIGEN_FRAGE, 1L, Einsatz.von("nr", nr));
            case KEIN_FACH -> sprache.bau(MarkSatz.BANKFACH_KEIN_FACH, 1L,
                    Einsatz.von("nr", nr));
            case GESPERRT -> sprache.bau(MarkSatz.BANKFACH_KUENDIGEN_GESPERRT, 1L,
                    Einsatz.von("nr", nr).mit("schuld", sprache.betrag(e.betrag())));
            case UNLESBAR -> sprache.bau(MarkSatz.BANKFACH_UNLESBAR, 1L, Einsatz.von("nr", nr));
            case UNGEWISS -> sprache.bau(MarkSatz.BANKFACH_UNGEWISS, 1L, Einsatz.keine());
            case ZU_FRUEH -> sprache.bau(MarkSatz.BANKFACH_ZU_FRUEH, 1L,
                    Einsatz.von("nr", nr).mit("tage", e.rest()));
            default -> sprache.bau(MarkSatz.BANKFACH_VERALTET, 1L, Einsatz.keine());
        };
    }

    /** Die Sendestelle der Wache. */
    private static void sende(Player an, List<Component> zeilen) {
        zeilen.forEach(an::sendMessage);
    }

    /** Die Sendestelle der Befehle. */
    private static int antworte(CommandContext<CommandSourceStack> z,
                                Supplier<List<Component>> was) {
        was.get().forEach(z.getSource().getSender()::sendMessage);
        return Command.SINGLE_SUCCESS;
    }
}
