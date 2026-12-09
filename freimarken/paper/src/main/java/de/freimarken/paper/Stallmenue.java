package de.freimarken.paper;

import de.freimarken.kern.Pferdestand;
import de.freimarken.kern.Pferdewerte;
import de.freimarken.kern.Stadtname;
import de.freimarken.kern.Stallbuch;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.Supplier;

/**
 * Das Menue des Stallmeisters [09.12.2026, Teil 7 D5, C5, Plan 3.8] - die Ortsseite des
 * Menues {@code gestuet}. Ohne Pferd: Pferd kaufen, Fell, Abzeichen, Bestaetigung. Mit
 * Pferd: Aufwerten (drei Zeilen Tempo/Sprung/Leben mit je fuenf Faechern), Ruestung
 * (virtuell, nur Mark), Name per Eingabefenster [C6], Kosmetik als Hinweis aufs Muenzhaus.
 *
 * <p>Gebucht wird auf der Ja-Seite selbst (wie das Abholen beim Kaemmerer) - es gibt noch
 * keinen /pferd-Befehl. Der Ja-Knopf traegt den gezeigten Preis im Seitennamen; er ist
 * das gemerkte Angebot. Weicht der Preis im Buch ab, kommt NEUES_ANGEBOT und die
 * Bestaetigung neu. Ein Doppelklick bucht nie zweimal: Der Kauf trifft SCHON_PFERD, die
 * Stufe kostet danach das Doppelte (NEUES_ANGEBOT). Jede Ja-Seite prueft zuerst die
 * Reichweite ({@code stall.reichweite}).
 *
 * <p>Die Entscheidung haengt nicht an Bukkit: {@link #seite(UUID, String, String,
 * BooleanSupplier, Sager)} bekommt die Naehe als Frage und den Chat als Sager. Die
 * Bukkit-Naht ist {@link #alsOrtsseite}.
 */
final class Stallmenue {

    static final String START = Figurmenue.START;
    /** Die Fellwahl. */
    static final String KAUFEN = "pk";
    /** Die Abzeichenwahl zu einem Fell: {@code pf:<fell>}. */
    static final String FELL = "pf:";
    /** Die Bestaetigung des Kaufs: {@code pk:<fell>:<abzeichen>}. */
    static final String KAUF = "pk:";
    /** Ja zum Kauf: {@code pkj:<fell>:<abzeichen>:<preis>}. */
    static final String KAUF_JA = "pkj:";
    /** Die Stufentafel. */
    static final String STUFEN = "ps";
    /** Die Bestaetigung einer Stufe: {@code ps:<eigenschaft>}. */
    static final String STUFE = "ps:";
    /** Ja zur Stufe: {@code psj:<eigenschaft>:<preis>}. */
    static final String STUFE_JA = "psj:";
    /** Die Ruestungswahl [Block 3]. */
    static final String RUESTUNGEN = "pr";
    /** Die Bestaetigung einer Ruestung: {@code pr:<art>}. */
    static final String RUESTUNG = "pr:";
    /** Ja zur Ruestung: {@code prj:<art>:<preis>}. */
    static final String RUESTUNG_JA = "prj:";
    /** Der Name [C6]: oeffnet das Eingabefenster (nur ueber die Bukkit-Naht). */
    static final String NAME = "pn";
    /** Die Bestaetigung des gemerkten Namens. */
    static final String NAME_BESTAETIGEN = "pnb";
    /** Ja zum Namen: {@code pnj:<preis>} - der Name selbst steht im Merker, nie im Seitennamen. */
    static final String NAME_JA = "pnj:";
    /**
     * Der Ruf-Knopf [09.12.2026, C12]: ruft ueber DIESELBE Naht wie {@code /pferd rufen}
     * (nur ueber die Bukkit-Naht, sie hat den Spieler). Kein zweiter Rufweg.
     */
    static final String RUFEN = "pc";
    /** Der Tierarzt [C9]: die Bestaetigung - nur bei einem verletzten Pferd. */
    static final String TIERARZT = "pt";
    /** Ja zum Tierarzt: {@code ptj:<preis>}. */
    static final String TIERARZT_JA = "ptj:";
    private static final String ZAHL = "[0-9]{1,18}";

    /** Oeffnet eine Seite des Ortes ohne Klick - {@link Ortsmenues#oeffneSeite}. */
    @FunctionalInterface
    interface Seitenoeffner {
        boolean oeffne(org.bukkit.entity.Player wer, Figurenliste.Figur figur, String seite);
    }

    /** Ein Satz in den Chat des Spielers. */
    @FunctionalInterface
    interface Sager {
        void sag(Satz satz, Einsatz werte);
    }

    /** Was die Seiten zeichnen: der Name der Figur, der Stand, die Werte. */
    record Lage(String figur, Optional<Pferdestand> stand, Pferdewerte werte) {
    }

    private final Stallbuch buch;
    private final Supplier<Pferdewerte> werte;
    private final LongFunction<String> preis;
    private final Function<Pferdestand.Eigenschaft, String> wort;
    private final Supplier<Instant> uhr;
    /**
     * Der eingetippte Name je Spieler [C6] - bis zur Ja-Seite. Er faellt erst, wenn der Name
     * gebucht ist; ein Fehlversuch (fern, neues Angebot) laesst ihn stehen.
     */
    private final java.util.Map<UUID, String> namen =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** Beim Gehen [C11, last-4]: der eingetippte Name faellt - er galt nur dieser Sitzung. */
    void vergiss(UUID wer) {
        if (wer != null) {
            namen.remove(wer);
        }
    }

    /** Ob fuer diesen Spieler ein Name gemerkt ist - fuer die Probe [C11]. */
    boolean merktNamen(UUID wer) {
        return wer != null && namen.containsKey(wer);
    }

    Stallmenue(Stallbuch buch, Supplier<Pferdewerte> werte, LongFunction<String> preis,
               Function<Pferdestand.Eigenschaft, String> wort, Supplier<Instant> uhr) {
        this.buch = java.util.Objects.requireNonNull(buch, "buch");
        this.werte = java.util.Objects.requireNonNull(werte, "werte");
        this.preis = preis;
        this.wort = wort;
        this.uhr = uhr;
    }

    /**
     * Die Bukkit-Naht: Spieler, Figur und Welt zu Naehe und Chat. Der Knopf [Name] schliesst
     * das Inventar und fragt im naechsten Tick per Fenster; die Antwort kommt in den Merker,
     * dann oeffnet {@code oeffner} die Bestaetigung (Abbrechen: die Startseite).
     */
    Ortsmenues.Ortsseite alsOrtsseite(Function<String, org.bukkit.World> weltVon,
                                      Sprache sprache, Dialogeingabe fenster,
                                      Spaeter spaeter, Seitenoeffner oeffner, Rufer rufer) {
        java.util.Objects.requireNonNull(rufer, "rufer");
        return (wer, figur, seite) -> {
            UUID kennung = wer.getUniqueId();
            if (RUFEN.equals(seite)) {
                return rufe(wer, rufer, spaeter);
            }
            if (NAME.equals(seite) && werte.get().an() && buch.stand(kennung).isPresent()) {
                // Die Texteingabe ist ein Fenster und kein Inventar: erst zu, dann fragen.
                wer.closeInventory();
                spaeter.in(1L, () -> {
                    if (wer.isOnline()) {
                        fenster.frage(wer, namenseingabe(), List.of(), text -> {
                            if (merkeName(kennung, text)) {
                                oeffner.oeffne(wer, figur, NAME_BESTAETIGEN);
                            }
                        }, p -> oeffner.oeffne(p, figur, START));
                    }
                });
                return null;
            }
            return seite(kennung, figur.name(), seite,
                    () -> nahGenug(wer.getLocation(), weltVon.apply(figur.welt()), figur.x(),
                            figur.y(), figur.z(), werte.get().reichweite()),
                    (satz, einsatz) -> sprache.bau(satz, 1L, einsatz)
                            .forEach(wer::sendMessage));
        };
    }

    /**
     * Der Ruf ueber den Knopf [C12]: Inventar zu (das Pferd setzt ihn gleich auf), dann
     * DIESELBE Methode wie {@code /pferd rufen} - Preis, Abklingzeit, Welt und "verletzt"
     * entscheidet allein die Naht. Die Antwort geht in den Chat; nichts wird gezeichnet.
     * Gerufen wird einen Tick spaeter (wie der Namenszweig): Der Klick laeuft noch im
     * Inventar-Ereignis, und Aufsitzen gehoert nicht dorthin.
     */
    static Menuetafel rufe(org.bukkit.entity.Player wer, Rufer rufer, Spaeter spaeter) {
        wer.closeInventory();
        spaeter.in(1L, () -> {
            if (wer.isOnline()) {
                rufer.rufe(wer).forEach(wer::sendMessage);
            }
        });
        return null;
    }

    /** {@link PferdBefehle#rufe} - im Plugin hereingereicht, damit es EINEN Rufweg gibt. */
    @FunctionalInterface
    interface Rufer {
        List<net.kyori.adventure.text.Component> rufe(org.bukkit.entity.Player wer);
    }

    /**
     * Das Eingabefenster fuer den Namen: Hoechstlaenge die Spaltenbreite, Zeichenregel die
     * des Stallbuchs (keine zweite Logik). Leer ist Abbrechen, zu lang fragt neu.
     */
    static Texteingabe namenseingabe() {
        return new Texteingabe(StallSatz.NAME_EINGABE_TITEL, StallSatz.NAME_EINGABE_FELD,
                Einsatz.von("min", Stadtname.MINDESTENS_ZEICHEN)
                        .mit("max", Stadtname.HOECHSTENS_ZEICHEN),
                Stadtname.HOECHSTENS_ZEICHEN, Stallbuch::nameBrauchbar, "");
    }

    /**
     * Merkt den eingetippten Namen (genormt) bis zur Ja-Seite - nur einen brauchbaren.
     *
     * @return ob gemerkt wurde
     */
    boolean merkeName(UUID wer, String text) {
        if (!Stallbuch.nameBrauchbar(text)) {
            return false;
        }
        namen.put(wer, Stadtname.genormt(text));
        return true;
    }

    /** Steht der Spieler in derselben Welt hoechstens {@code reichweite} von der Figur? */
    static boolean nahGenug(org.bukkit.Location wo, org.bukkit.World figurwelt, int x, int y,
                            int z, int reichweite) {
        if (wo == null || figurwelt == null || !figurwelt.equals(wo.getWorld())) {
            return false;
        }
        return nahGenug(wo.getX() - (x + 0.5), wo.getY() - y, wo.getZ() - (z + 0.5),
                reichweite);
    }

    /** Die Rechnung allein: Abstand hoechstens {@code reichweite} Bloecke. */
    static boolean nahGenug(double dx, double dy, double dz, int reichweite) {
        double r = reichweite;
        return dx * dx + dy * dy + dz * dz <= r * r;
    }

    /**
     * Eine Seite fuer diesen Spieler - oder {@code null}, wenn eine Absage im Chat steht.
     * Ein unbekannter Seitenname zeichnet die Startseite.
     */
    Menuetafel seite(UUID wer, String figur, String seite, BooleanSupplier nah, Sager sag) {
        Lage lage = new Lage(figur, buch.stand(wer), werte.get());
        String s = seite == null ? START : seite;
        if (s.equals(KAUFEN)) {
            return lage.stand().isPresent() ? start(lage) : felle(lage);
        }
        if (s.startsWith(FELL)) {
            return abzeichen(lage, s.substring(FELL.length()));
        }
        if (s.startsWith(KAUF)) {
            String[] t = s.substring(KAUF.length()).split(":", -1);
            if (t.length != 2 || !kaufWahl(lage.werte(), t[0], t[1])) {
                return start(lage);
            }
            Stallbuch.Antwort a = buch.bieteKauf(wer, t[0], t[1]);
            if (a.bescheid() != Stallbuch.Bescheid.ANGEBOT) {
                return absage(sag, a, lage);
            }
            return kaufJa(lage, t[0], t[1], a.preis());
        }
        if (s.startsWith(KAUF_JA)) {
            String[] t = s.substring(KAUF_JA.length()).split(":", -1);
            if (t.length != 3 || !kaufWahl(lage.werte(), t[0], t[1]) || !t[2].matches(ZAHL)) {
                return start(lage);
            }
            if (!nah.getAsBoolean()) {
                return fern(sag, lage);
            }
            Stallbuch.Antwort a = buch.kaufe(wer, t[0], t[1], Long.parseLong(t[2]),
                    uhr.get());
            if (a.bescheid() == Stallbuch.Bescheid.ERLEDIGT) {
                sag.sag(StallSatz.GEKAUFT, Einsatz.von("preis", preis.apply(a.preis())));
                return start(new Lage(figur, buch.stand(wer), werte.get()));
            }
            if (a.bescheid() == Stallbuch.Bescheid.NEUES_ANGEBOT) {
                absage(sag, a, lage);
                return kaufJa(lage, t[0], t[1], a.preis());
            }
            return absage(sag, a, lage);
        }
        if (s.equals(TIERARZT)) {
            Stallbuch.Antwort a = buch.bieteTierarzt(wer);
            if (a.bescheid() != Stallbuch.Bescheid.ANGEBOT) {
                return absage(sag, a, lage);
            }
            return tierarztJa(lage, a.preis());
        }
        if (s.startsWith(TIERARZT_JA)) {
            String zahl = s.substring(TIERARZT_JA.length());
            if (!zahl.matches(ZAHL)) {
                return start(lage);
            }
            if (!nah.getAsBoolean()) {
                return fern(sag, lage);
            }
            Stallbuch.Antwort a = buch.tierarzt(wer, Long.parseLong(zahl), uhr.get());
            if (a.bescheid() == Stallbuch.Bescheid.ERLEDIGT) {
                if (a.preis() > 0L) {
                    sag.sag(StallSatz.GEHEILT, Einsatz.von("preis", preis.apply(a.preis())));
                } else {
                    sag.sag(StallSatz.GEHEILT_FREI, Einsatz.keine());
                }
                return start(new Lage(figur, buch.stand(wer), werte.get()));
            }
            if (a.bescheid() == Stallbuch.Bescheid.NEUES_ANGEBOT) {
                absage(sag, a, lage);
                return tierarztJa(lage, a.preis());
            }
            if (a.bescheid() == Stallbuch.Bescheid.UNGEWISS) {
                // Vielleicht gebucht - der frisch gelesene Stand zeigt, ob es gesund ist.
                sag.sag(StallSatz.TIERARZT_UNGEWISS, Einsatz.keine());
                return a.stand().isPresent()
                        ? start(new Lage(figur, a.stand(), werte.get())) : null;
            }
            return absage(sag, a, lage);
        }
        if (s.equals(STUFEN)) {
            return lage.stand().isPresent() ? stufen(lage) : start(lage);
        }
        if (s.startsWith(STUFE)) {
            Optional<Pferdestand.Eigenschaft> e = Pferdestand.Eigenschaft.aus(
                    s.substring(STUFE.length()));
            if (e.isEmpty() || lage.stand().isEmpty()) {
                return start(lage);
            }
            Stallbuch.Antwort a = buch.bieteStufe(wer, e.get());
            if (a.bescheid() != Stallbuch.Bescheid.ANGEBOT) {
                return absage(sag, a, lage);
            }
            return stufeJa(lage, e.get(), a.preis());
        }
        if (s.startsWith(STUFE_JA)) {
            String[] t = s.substring(STUFE_JA.length()).split(":", -1);
            Optional<Pferdestand.Eigenschaft> e = t.length == 2
                    ? Pferdestand.Eigenschaft.aus(t[0]) : Optional.empty();
            if (e.isEmpty() || !t[1].matches(ZAHL)) {
                return start(lage);
            }
            if (!nah.getAsBoolean()) {
                return fern(sag, lage);
            }
            Stallbuch.Antwort a = buch.stufe(wer, e.get(), Long.parseLong(t[1]), uhr.get());
            if (a.bescheid() == Stallbuch.Bescheid.ERLEDIGT) {
                Pferdestand neu = a.stand().orElseThrow();
                sag.sag(StallSatz.AUFGEWERTET, Einsatz.von("eigenschaft", wort.apply(e.get()))
                        .mit("stufe", neu.stufe(e.get()))
                        .mit("preis", preis.apply(a.preis())));
                return stufen(new Lage(figur, buch.stand(wer), werte.get()));
            }
            if (a.bescheid() == Stallbuch.Bescheid.NEUES_ANGEBOT) {
                absage(sag, a, lage);
                return stufeJa(lage, e.get(), a.preis());
            }
            return absage(sag, a, lage);
        }
        if (s.equals(RUESTUNGEN)) {
            return lage.stand().isPresent() ? ruestungen(lage) : start(lage);
        }
        if (s.startsWith(RUESTUNG)) {
            String art = s.substring(RUESTUNG.length());
            if (lage.werte().ruestungspreis(art) < 0L || lage.stand().isEmpty()) {
                return start(lage);
            }
            Stallbuch.Antwort a = buch.bieteRuestung(wer, art);
            if (a.bescheid() != Stallbuch.Bescheid.ANGEBOT) {
                return absage(sag, a, lage);
            }
            return ruestungJa(lage, art, a.preis());
        }
        if (s.startsWith(RUESTUNG_JA)) {
            String[] t = s.substring(RUESTUNG_JA.length()).split(":", -1);
            if (t.length != 2 || lage.werte().ruestungspreis(t[0]) < 0L
                    || !t[1].matches(ZAHL)) {
                return start(lage);
            }
            if (!nah.getAsBoolean()) {
                return fern(sag, lage);
            }
            Stallbuch.Antwort a = buch.ruestung(wer, t[0], Long.parseLong(t[1]), uhr.get());
            if (a.bescheid() == Stallbuch.Bescheid.ERLEDIGT) {
                sag.sag(StallSatz.GERUESTET, Einsatz.von("art", t[0])
                        .mit("preis", preis.apply(a.preis())));
                return start(new Lage(figur, buch.stand(wer), werte.get()));
            }
            if (a.bescheid() == Stallbuch.Bescheid.NEUES_ANGEBOT) {
                absage(sag, a, lage);
                return ruestungJa(lage, t[0], a.preis());
            }
            return absage(sag, a, lage);
        }
        if (s.equals(NAME_BESTAETIGEN)) {
            String name = namen.get(wer);
            if (name == null || lage.stand().isEmpty()) {
                return start(lage);
            }
            Stallbuch.Antwort a = buch.bieteName(wer, name);
            if (a.bescheid() != Stallbuch.Bescheid.ANGEBOT) {
                return absage(sag, a, lage);
            }
            return nameJa(lage, name, a.preis());
        }
        if (s.startsWith(NAME_JA)) {
            String t = s.substring(NAME_JA.length());
            if (!t.matches(ZAHL) || lage.stand().isEmpty()) {
                return start(lage);
            }
            if (!nah.getAsBoolean()) {
                return fern(sag, lage);
            }
            // Ohne gemerkten Namen (Doppelklick nach dem Buchen) bucht nichts.
            String name = namen.get(wer);
            if (name == null) {
                return start(lage);
            }
            Stallbuch.Antwort a = buch.benenne(wer, name, Long.parseLong(t), uhr.get());
            if (a.bescheid() == Stallbuch.Bescheid.ERLEDIGT) {
                namen.remove(wer, name);
                if (a.preis() == 0L) {
                    sag.sag(StallSatz.BENANNT_FREI, Einsatz.von("name", name));
                } else {
                    sag.sag(StallSatz.BENANNT, Einsatz.von("name", name)
                            .mit("preis", preis.apply(a.preis())));
                }
                return start(new Lage(figur, buch.stand(wer), werte.get()));
            }
            if (a.bescheid() == Stallbuch.Bescheid.NEUES_ANGEBOT) {
                absage(sag, a, lage);
                return nameJa(lage, name, a.preis());
            }
            return absage(sag, a, lage);
        }
        return start(lage);
    }

    /** Das Wort einer Eigenschaft. */
    static StallSatz wortsatz(Pferdestand.Eigenschaft e) {
        return switch (e) {
            case TEMPO -> StallSatz.WORT_TEMPO;
            case SPRUNG -> StallSatz.WORT_SPRUNG;
            case LEBEN -> StallSatz.WORT_LEBEN;
        };
    }

    /**
     * Der Satz zu einer Absage des Stallbuchs - fuer JEDEN Bescheid ausser ANGEBOT und
     * ERLEDIGT (die sagt die Tat selbst). Die Steuerschuld sagt der vorhandene
     * Steuersatz.
     */
    static Satz absage(Stallbuch.Bescheid b) {
        return switch (b) {
            case AUS -> StallSatz.AUS;
            case UNGUELTIG -> StallSatz.UNGUELTIG;
            case GLEICH -> StallSatz.GLEICH;
            case STEUERSCHULD -> MarkSatz.STEUERSCHULD_KAUF;
            case SCHON_PFERD -> StallSatz.SCHON_PFERD;
            case KEIN_PFERD -> StallSatz.KEIN_PFERD;
            case STUFE_MAX -> StallSatz.STUFE_MAX;
            case NICHT_VERLETZT -> StallSatz.NICHT_VERLETZT;
            case NEUES_ANGEBOT -> StallSatz.NEUES_ANGEBOT;
            case ZU_WENIG_GELD -> StallSatz.ZU_WENIG_GELD;
            case UNGEWISS -> StallSatz.UNGEWISS;
            case ANGEBOT, ERLEDIGT -> throw new IllegalArgumentException(b
                    + " ist keine Absage");
        };
    }

    private static boolean kaufWahl(Pferdewerte w, String fell, String abzeichen) {
        return w.felle().contains(fell) && w.abzeichen().contains(abzeichen);
    }

    private Menuetafel fern(Sager sag, Lage lage) {
        sag.sag(StallSatz.FERN, Einsatz.von("reichweite", lage.werte().reichweite()));
        return null;
    }

    /** Eine Absage des Buchs in den Chat; nichts gezeichnet. */
    private Menuetafel absage(Sager sag, Stallbuch.Antwort a, Lage lage) {
        Satz satz = absage(a.bescheid());
        sag.sag(satz, satz.platzhalter().contains("preis")
                ? Einsatz.von("preis", preis.apply(a.preis())) : Einsatz.keine());
        return null;
    }

    // --- Die Seiten -----------------------------------------------------------------------

    private static Menuetafel.Eintrag e(int fach, Satz name, Satz erklaerung, String ding,
                                        Menuetafel.Ziel ziel, Einsatz werte) {
        return new Menuetafel.Eintrag(fach, name, erklaerung, ding, ziel, werte);
    }

    private static Menuetafel.Eintrag schliessen(int fach) {
        return e(fach, MenueSatz.ORT_SCHLIESSEN_NAME, MenueSatz.ORT_SCHLIESSEN_ERKLAERUNG,
                "barrier", new Menuetafel.Ziel.Schliessen(), Einsatz.keine());
    }

    private static Menuetafel.Eintrag zurueck(int fach, String seite) {
        return e(fach, MenueSatz.FG_ZURUECK_NAME, MenueSatz.FG_ZURUECK_ERKLAERUNG, "arrow",
                new Menuetafel.Ziel.Seite(seite), Einsatz.keine());
    }

    private static Menuetafel tafel(String figur, int zeilen, List<Menuetafel.Eintrag> e) {
        return new Menuetafel(MenueSatz.FG_TITEL, zeilen, e, Einsatz.von("name", figur));
    }

    private static Menuetafel.Ziel nichts() {
        return new Menuetafel.Ziel.Nichts();
    }

    /** Die Startseite: ohne Pferd der Kauf, mit Pferd das Pferd, Aufwerten, Kosmetik. */
    Menuetafel start(Lage lage) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        if (lage.stand().isEmpty()) {
            if (lage.werte().an()) {
                e.add(e(13, StallSatz.KAUFEN_NAME, StallSatz.KAUFEN_ERKLAERUNG, "saddle",
                        new Menuetafel.Ziel.Seite(KAUFEN), Einsatz.von("preis",
                                preis.apply(lage.werte().kaufpreis()))));
            }
        } else {
            Pferdestand p = lage.stand().get();
            e.add(e(4, StallSatz.PFERD_NAME, p.istVerletzt()
                            ? StallSatz.PFERD_ERKLAERUNG_VERLETZT : StallSatz.PFERD_ERKLAERUNG,
                    "horse_spawn_egg", nichts(), Einsatz.von("name",
                            p.name() == null ? "" : p.name())
                            .mit("fell", p.fell()).mit("abzeichen", p.abzeichen())
                            .mit("tempo", p.tempo()).mit("sprung", p.sprung())
                            .mit("leben", p.leben())));
            if (lage.werte().an()) {
                e.add(e(10, StallSatz.AUFWERTEN_NAME, StallSatz.AUFWERTEN_ERKLAERUNG,
                        "golden_carrot", new Menuetafel.Ziel.Seite(STUFEN), Einsatz.keine()));
            }
            if (lage.werte().an() && !lage.werte().ruestung().isEmpty()) {
                e.add(e(12, StallSatz.RUESTUNG_NAME, StallSatz.RUESTUNG_ERKLAERUNG,
                        "iron_horse_armor", new Menuetafel.Ziel.Seite(RUESTUNGEN),
                        Einsatz.von("art", p.ruestung() == null ? "-" : p.ruestung())));
            }
            if (lage.werte().an()) {
                long namenspreis = lage.werte().namenspreis(p);
                e.add(e(14, StallSatz.NAME_KNOPF, namenspreis == 0L
                                ? StallSatz.NAME_KNOPF_FREI : StallSatz.NAME_KNOPF_ERKLAERUNG,
                        "oak_sign", new Menuetafel.Ziel.Seite(NAME), Einsatz.von("name",
                                p.name() == null ? "-" : p.name())
                                .mit("preis", preis.apply(namenspreis))));
            }
            e.add(e(16, StallSatz.KOSMETIK_NAME, StallSatz.KOSMETIK_ERKLAERUNG, "name_tag",
                    nichts(), Einsatz.keine()));
            // Der Ruf-Knopf [C12]: immer mit Pferd - auch verletzt; die Absage (mit dem
            // Tierarzt-Hinweis) sagt die Naht selbst.
            e.add(e(24, StallSatz.RUFEN_NAME, StallSatz.RUFEN_ERKLAERUNG, "lead",
                    new Menuetafel.Ziel.Seite(RUFEN), Einsatz.keine()));
            // Der Tierarzt [C9]: NUR bei einem verletzten Pferd - auch bei Steuerschuld.
            if (p.istVerletzt()) {
                e.add(e(20, StallSatz.TIERARZT_NAME, StallSatz.TIERARZT_ERKLAERUNG,
                        "golden_apple", new Menuetafel.Ziel.Seite(TIERARZT),
                        Einsatz.von("preis", preis.apply(lage.werte().tierarzt(p)))));
            }
        }
        e.add(schliessen(22));
        return tafel(lage.figur(), 3, e);
    }

    /** Die Fellwahl - je Fell ein Knopf in der Mitte. */
    Menuetafel felle(Lage lage) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        List<String> felle = lage.werte().felle();
        for (int i = 0; i < felle.size() && i < 7; i++) {
            e.add(e(10 + i, StallSatz.FELL_NAME, StallSatz.FELL_ERKLAERUNG, "leather",
                    new Menuetafel.Ziel.Seite(FELL + felle.get(i)),
                    Einsatz.von("fell", felle.get(i))));
        }
        e.add(zurueck(18, START));
        e.add(schliessen(22));
        return tafel(lage.figur(), 3, e);
    }

    /** Die Abzeichenwahl zu einem Fell; ein unbekanntes Fell zeichnet die Startseite. */
    Menuetafel abzeichen(Lage lage, String fell) {
        if (!lage.werte().felle().contains(fell) || lage.stand().isPresent()) {
            return start(lage);
        }
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        List<String> abzeichen = lage.werte().abzeichen();
        for (int i = 0; i < abzeichen.size() && i < 7; i++) {
            e.add(e(10 + i, StallSatz.ABZEICHEN_NAME, StallSatz.ABZEICHEN_ERKLAERUNG, "paper",
                    new Menuetafel.Ziel.Seite(KAUF + fell + ":" + abzeichen.get(i)),
                    Einsatz.von("abzeichen", abzeichen.get(i)).mit("fell", fell)));
        }
        e.add(zurueck(18, KAUFEN));
        e.add(schliessen(22));
        return tafel(lage.figur(), 3, e);
    }

    /** Die Bestaetigung des Kaufs: Vorschau als Spawn-Ei, Ja mit dem Preis im Namen. */
    Menuetafel kaufJa(Lage lage, String fell, String abzeichen, long betrag) {
        return ja(lage, e(4, StallSatz.VORSCHAU_NAME, StallSatz.VORSCHAU_ERKLAERUNG,
                        "horse_spawn_egg", nichts(), Einsatz.von("fell", fell)
                                .mit("abzeichen", abzeichen).mit("preis", preis.apply(betrag))),
                betrag, KAUF_JA + fell + ":" + abzeichen + ":" + betrag, FELL + fell);
    }

    /**
     * Die Stufentafel: je Eigenschaft eine Zeile mit fuenf Faechern - erreicht gruen, die
     * naechste mit Preis als Knopf, der Rest grau. Auf der hoechsten Stufe kein Knopf.
     */
    Menuetafel stufen(Lage lage) {
        if (lage.stand().isEmpty()) {
            return start(lage);
        }
        Pferdestand p = lage.stand().get();
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        Pferdestand.Eigenschaft[] alle = Pferdestand.Eigenschaft.values();
        for (int zeile = 0; zeile < alle.length; zeile++) {
            Pferdestand.Eigenschaft eig = alle[zeile];
            int stufe = p.stufe(eig);
            for (int k = 1; k <= Pferdestand.HOECHSTE_STUFE; k++) {
                int fach = zeile * Menuetafel.BREITE + 1 + k;
                Einsatz werte = Einsatz.von("eigenschaft", wort.apply(eig)).mit("stufe", k);
                long betrag = lage.werte().stufenpreis(eig, k);
                if (k <= stufe) {
                    e.add(e(fach, StallSatz.STUFE_ERREICHT, StallSatz.STUFE_ERKLAERUNG,
                            "lime_stained_glass_pane", nichts(), werte));
                } else if (k == stufe + 1 && betrag >= 0L && lage.werte().an()) {
                    e.add(e(fach, StallSatz.STUFE_NAECHSTE, StallSatz.STUFE_ERKLAERUNG,
                            "experience_bottle", new Menuetafel.Ziel.Seite(STUFE
                                    + eig.schluessel()), werte.mit("preis",
                                    preis.apply(betrag))));
                } else {
                    e.add(e(fach, StallSatz.STUFE_OFFEN, StallSatz.STUFE_ERKLAERUNG,
                            "gray_stained_glass_pane", nichts(), werte));
                }
            }
        }
        e.add(zurueck(27, START));
        e.add(schliessen(31));
        return tafel(lage.figur(), 4, e);
    }

    /** Die Ruestungswahl: je Ruestung aus stall.ruestung ein Knopf mit Preis. */
    Menuetafel ruestungen(Lage lage) {
        if (lage.stand().isEmpty()) {
            return start(lage);
        }
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        List<String> arten = new ArrayList<>(lage.werte().ruestung().keySet());
        for (int i = 0; i < arten.size() && i < 7; i++) {
            String art = arten.get(i);
            e.add(e(10 + i, StallSatz.RUESTUNG_ART_NAME, StallSatz.RUESTUNG_ART_ERKLAERUNG, art,
                    new Menuetafel.Ziel.Seite(RUESTUNG + art), Einsatz.von("art", art)
                            .mit("preis", preis.apply(lage.werte().ruestungspreis(art)))));
        }
        e.add(zurueck(18, START));
        e.add(schliessen(22));
        return tafel(lage.figur(), 3, e);
    }

    /** Die Bestaetigung einer Ruestung. */
    Menuetafel ruestungJa(Lage lage, String art, long betrag) {
        return ja(lage, e(4, StallSatz.RUESTUNG_ART_NAME, StallSatz.RUESTUNG_ART_ERKLAERUNG,
                        art, nichts(), Einsatz.von("art", art).mit("preis",
                                preis.apply(betrag))),
                betrag, RUESTUNG_JA + art + ":" + betrag, RUESTUNGEN);
    }

    /** Die Bestaetigung des Tierarztes [C9]: Ja mit dem Preis im Seitennamen. */
    Menuetafel tierarztJa(Lage lage, long betrag) {
        return ja(lage, e(4, StallSatz.TIERARZT_NAME, StallSatz.TIERARZT_ERKLAERUNG,
                        "golden_apple", nichts(), Einsatz.von("preis", preis.apply(betrag))),
                betrag, TIERARZT_JA + betrag, START);
    }

    /** Die Bestaetigung einer Stufe. */
    Menuetafel stufeJa(Lage lage, Pferdestand.Eigenschaft eig, long betrag) {
        int k = lage.stand().map(p -> p.stufe(eig) + 1).orElse(1);
        return ja(lage, e(4, StallSatz.STUFE_NAECHSTE, StallSatz.STUFE_ERKLAERUNG,
                        "experience_bottle", nichts(), Einsatz.von("eigenschaft",
                                wort.apply(eig)).mit("stufe", k).mit("preis",
                                preis.apply(betrag))),
                betrag, STUFE_JA + eig.schluessel() + ":" + betrag, STUFEN);
    }

    /**
     * Die Bestaetigung des Namens [C6]: der Name auf dem Schild, Ja mit dem Preis im
     * Seitennamen. Der erste Name ist frei - dann sagt die Erklaerung das ausdruecklich.
     */
    Menuetafel nameJa(Lage lage, String name, long betrag) {
        Menuetafel.Eintrag sache = e(4, StallSatz.NAME_VORSCHAU, betrag == 0L
                        ? StallSatz.NAME_JA_FREI : StallSatz.JA_ERKLAERUNG, "oak_sign", nichts(),
                Einsatz.von("name", name).mit("preis", preis.apply(betrag)));
        if (betrag != 0L) {
            return ja(lage, sache, betrag, NAME_JA + betrag, START);
        }
        return tafel(lage.figur(), 3, List.of(sache,
                e(Schmiedmenue.FACH_JA, MenueSatz.ORT_JA_NAME, StallSatz.NAME_JA_FREI,
                        "lime_concrete", new Menuetafel.Ziel.Seite(NAME_JA + 0L),
                        Einsatz.keine()),
                e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME, MenueSatz.ORT_NEIN_ERKLAERUNG,
                        "red_concrete", new Menuetafel.Ziel.Seite(START), Einsatz.keine())));
    }

    private Menuetafel ja(Lage lage, Menuetafel.Eintrag sache, long betrag, String jaSeite,
                          String zurueck) {
        Einsatz werte = Einsatz.von("preis", preis.apply(betrag));
        return tafel(lage.figur(), 3, List.of(sache,
                e(Schmiedmenue.FACH_JA, MenueSatz.ORT_JA_NAME, StallSatz.JA_ERKLAERUNG,
                        "lime_concrete", new Menuetafel.Ziel.Seite(jaSeite), werte),
                e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME, MenueSatz.ORT_NEIN_ERKLAERUNG,
                        "red_concrete", new Menuetafel.Ziel.Seite(zurueck), Einsatz.keine())));
    }
}
