package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SortedMap;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Die Bankfaecher im Muenzhaus [07.12.2026, C3]: mieten, nachzahlen, kuendigen und der
 * Wochenlauf der Miete. Kein Bukkit.
 *
 * <p><b>Die Wahrheit ueber "bezahlt" ist die Zeile</b> ({@code bezahlt_bis}). Jede Buchung
 * steht in EINEM Zug HINTER einer bedingten Aenderung der Zeile ({@link
 * Bankfachablage#setzeMiete}): Wer zu spaet kommt - ein zweiter Lauf, ein Neustart, ein
 * gleichzeitiges Nachzahlen -, aendert nichts und bucht darum nichts. Vor dem Zug steht
 * die Frage nach dem Guthaben, und sie ist tragend: Der Speicherzug rollt nichts zurueck.
 *
 * <p><b>Nie nachgefordert:</b> Wird ein Fach faellig, gilt die neue Woche ab HEUTE
 * ({@code bezahlt_bis = heute + 6}). Beim puenktlichen Lauf ist das dasselbe wie
 * "eine Woche weiter"; war der Server drei Wochen aus, wird EINE Woche gebucht und nicht
 * drei - in der Zeit konnte niemand an sein Fach.
 *
 * <p><b>Nichtzahlung</b> (Nutzer 07.12.2026): Reicht das Guthaben nicht, ist das Fach
 * sofort GESPERRT, die Woche zaehlt als Schuld ({@code ausfaelle + 1}). Nach
 * {@code raeumung-nach-wochen} Wochen Sperre (gesperrt am Tag X, geraeumt am Tag X + 21
 * bei 3) wandert der Inhalt in EINEM Zug ins Abholfach (Bereich Bankfach, heraus nur beim
 * Kaemmerer) - nie verloren - und das Fach endet. Die offene Schuld BLEIBT als Restschuld
 * stehen (Nachentscheidung 07.12.2026), im selben Zug geschrieben; bis sie bezahlt ist,
 * mietet der Spieler kein neues Fach. Er erfaehrt es beim Beitritt.
 *
 * <p><b>Das Fenster</b> [J5]: Bevor eine Sperre, eine Raeumung oder eine Kuendigung die
 * Zeile aendert, schliesst der {@link Fachriegel} ein offenes Fenster dieses Fachs (es
 * schreibt dabei zurueck), und die Zeile wird NEU gelesen. Sonst laege, was ein Spieler
 * nach der Raeumung noch herausnimmt, im Abholfach UND im Inventar.
 *
 * <p>Gemietet wird nur mit Bankfach-Recht, und Bezahlvorteile gibt es keine: Mark, ohne
 * Rabatt und ohne Rangvorteil (Mojang-Regel).
 */
public final class Bankfachbuch {

    /** Der Ausgang eines Wunsches. */
    public enum Bescheid {
        GUT, AUS, UNBEKANNTE_GROESSE, HOECHSTZAHL, GESPERRT, ZU_WENIG_GELD, NEUES_ANGEBOT,
        KEIN_FACH, NICHTS_OFFEN, TEILWEISE, VERALTET, UNLESBAR, UNGEWISS,
        /** Grundsteuerschuld - Mieten ist ein Kauf beim Bund [08.12.2026, E3]. */
        STEUERSCHULD,
        /** Kuendigen erst nach der Mindestlaufzeit; {@code rest} = Tage bis dahin [E1]. */
        ZU_FRUEH
    }

    /**
     * Was aus einem Wunsch geworden ist.
     *
     * @param betrag gebucht oder verlangt (Mieten: der Preis, Zahlen: das Gezahlte)
     * @param rest   was offen bleibt (Zahlen), sonst 0
     * @param stapel wie viele Stapel ins Abholfach gingen (Kuendigen)
     * @param fach   das betroffene Fach, wenn es eines gibt
     */
    public record Ergebnis(Bescheid bescheid, long betrag, long rest, int stapel, Bankfach fach) {
        static Ergebnis nur(Bescheid b) {
            return new Ergebnis(b, 0L, 0L, 0, null);
        }
    }

    /**
     * Der Grund an einem {@link Ausgang#GESPERRT}-Posten, wenn nicht das Geld fehlte, sondern
     * die Steuerschuld das Weiterzahlen sperrte [08.12.2026, F4] - der Takt sagt es dann dem
     * Spieler, ohne die Sperre ein zweites Mal zu fragen.
     */
    public static final String GRUND_STEUERSCHULD = "STEUERSCHULD";

    /** Was der Wochenlauf mit einem Fach gemacht hat. */
    public enum Ausgang {
        /** Die Miete (samt offener Schuld) ist gebucht, das Fach offen. */
        BEZAHLT,
        /** Das Geld reichte nicht - gesperrt, eine Woche mehr Schuld. */
        GESPERRT,
        /** Nach den Wochen Sperre: Inhalt im Abholfach, Fach beendet. */
        GERAEUMT,
        /** Die Zeile hatte sich inzwischen geaendert - nichts getan. */
        VERALTET,
        /** Lesen oder Schreiben scheiterte - der naechste Lauf versucht es wieder. */
        GESTOERT,
        /**
         * Faellig zur Raeumung, aber der Inhalt ist nicht lesbar [07.12.2026]: nichts geraeumt,
         * nichts verworfen, das Fach bleibt gesperrt. Der Lauf gilt trotzdem als gelaufen -
         * erst der naechste Tag fragt wieder, also EINE Klage je Tag statt einer je Minute.
         */
        UNLESBAR,
        /** Ob das Festschreiben ankam, ist offen - der naechste Lauf sieht es an der Zeile. */
        UNGEWISS
    }

    /**
     * Eine Zeile des Laufs.
     *
     * @param betrag gebucht (BEZAHLT), die Schuld danach (GESPERRT), die Stapel (GERAEUMT)
     */
    public record Posten(Ausgang ausgang, Bankfach fach, long betrag, String grund) {
    }

    private final Bankfachablage ablage;
    private final Abholablage abholfach;
    private final Kasse kasse;
    private final Zug zug;
    private final Supplier<Bankfachwerte> werte;
    private final Supplier<Instant> uhr;
    private final Supplier<ZoneId> zone;
    private volatile Fachriegel riegel = Fachriegel.KEINER;

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt, siehe {@link Steuersperre}. */
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    /** Die echte Sperre hereingeben - einmal beim Start [08.12.2026, Gesamtgutachten E3]. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    /**
     * Schliesst ein offenes Fenster, bevor die Zeile sich aendert [J5]. Laeuft auf dem
     * Hauptfaden, wie der Lauf und die Befehle.
     */
    public interface Fachriegel {
        Fachriegel KEINER = fach -> Antwort.KEIN_FENSTER;

        /** Was der Riegel getan hat [07.12.2026, Gutachten J5]. */
        enum Antwort {
            /** Kein Fenster offen - die gelesene Zeile gilt. */
            KEIN_FENSTER,
            /** Geschlossen und zurueckgeschrieben - die Zeile wird neu gelesen. */
            GESCHLOSSEN,
            /**
             * Geschlossen, aber das Zurueckschreiben scheiterte: Was die Zeile traegt, ist
             * unsicher (Herausgenommenes kann noch drinstehen). Nichts darf sie jetzt ins
             * Abholfach legen - der Aufrufer bricht ab und versucht es spaeter.
             */
            GESCHEITERT
        }

        /** Schliesst das Fenster dieses Fachs, wenn eines offen ist, und schreibt es zurueck. */
        Antwort schliesse(Bankfach fach);
    }

    /** Der Riegel meldete GESCHEITERT - der Aufrufer bricht ab [Gutachten J5]. */
    private static final class Ungeschrieben extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Ungeschrieben() {
            super("Fenster nicht zurueckgeschrieben", null, false, false);
        }
    }

    /** Setzt den Riegel des Fensters - der Start baut das Fenster nach dem Buch. */
    public void setzeRiegel(Fachriegel neu) {
        this.riegel = neu == null ? Fachriegel.KEINER : neu;
    }

    /**
     * Schliesst ein offenes Fenster und liest die Zeile neu - null, wenn sie weg ist.
     *
     * @throws Ungeschrieben wenn das Fenster nicht zurueckgeschrieben werden konnte
     */
    private Bankfach frisch(Bankfach f) {
        Fachriegel.Antwort antwort = riegel.schliesse(f);
        if (antwort == Fachriegel.Antwort.GESCHEITERT) {
            throw new Ungeschrieben();
        }
        if (antwort != Fachriegel.Antwort.GESCHLOSSEN) {
            return f;
        }
        for (Bankfach neu : ablage.vonSpieler(f.spieler())) {
            if (neu.id() == f.id() && neu.aktiv()) {
                return neu;
            }
        }
        return null;
    }
    /** Der Tag des letzten STOERUNGSFREIEN Laufs - nur im Speicher, s. Mietlauf. */
    private LocalDate zuletzt;

    public Bankfachbuch(Bankfachablage ablage, Abholablage abholfach, Kasse kasse, Zug zug,
                        Supplier<Bankfachwerte> werte, Supplier<Instant> uhr,
                        Supplier<ZoneId> zone) {
        if (ablage == null || abholfach == null || kasse == null || zug == null
                || werte == null || uhr == null || zone == null) {
            throw new IllegalArgumentException("Das Bankfachbuch braucht Ablage, Abholfach,"
                    + " Kasse, Zug, Werte, Uhr und Zone");
        }
        this.ablage = ablage;
        this.abholfach = abholfach;
        this.kasse = kasse;
        this.zug = zug;
        this.werte = werte;
        this.uhr = uhr;
        this.zone = zone;
    }

    public Bankfachwerte werte() {
        return werte.get();
    }

    /** Der heutige Tag in der Zone des Servers. */
    public LocalDate heute() {
        return Tagesgrenze.tagVon(uhr.get(), zone.get());
    }

    /** Die laufenden Faecher des Spielers, nach Nummer. */
    public List<Bankfach> faecher(UUID spieler) {
        List<Bankfach> l = new ArrayList<>();
        for (Bankfach f : ablage.vonSpieler(spieler)) {
            if (f.aktiv()) {
                l.add(f);
            }
        }
        return List.copyOf(l);
    }

    /** Die geraeumten Faecher, deren Nachricht noch aussteht. */
    public List<Bankfach> geraeumte(UUID spieler) {
        List<Bankfach> l = new ArrayList<>();
        for (Bankfach f : ablage.vonSpieler(spieler)) {
            if (!f.aktiv()) {
                l.add(f);
            }
        }
        return List.copyOf(l);
    }

    /** Nach der Nachricht beim Beitritt: die geraeumte Zeile loeschen. */
    public boolean vergiss(Bankfach geraeumt) {
        return ablage.vergiss(geraeumt);
    }

    /** Die ganze offene Miete des Spielers - gesperrte Faecher UND Restschuld. */
    public long schuld(UUID spieler) {
        long s = ablage.restschuld(spieler);
        for (Bankfach f : faecher(spieler)) {
            s = Math.addExact(s, f.schuld());
        }
        return s;
    }

    // --- Mieten --------------------------------------------------------------------------

    /** Nennt den Preis der ersten Woche - ohne zu buchen. */
    public Ergebnis bieteMieten(UUID spieler, String groesse) {
        Bankfachwerte w = werte.get();
        if (!w.an()) {
            return Ergebnis.nur(Bescheid.AUS);
        }
        Bankfachwerte.Groesse g = groesse == null ? null : w.groessen().get(groesse);
        if (g == null) {
            return Ergebnis.nur(Bescheid.UNBEKANNTE_GROESSE);
        }
        if (steuersperre.bundkaufGesperrt(spieler)) {
            return Ergebnis.nur(Bescheid.STEUERSCHULD);
        }
        // Mietsperre nach einer Raeumung - VOR der Hoechstzahl, denn sie ist der Grund.
        if (ablage.restschuld(spieler) > 0L) {
            return new Ergebnis(Bescheid.GESPERRT, schuld(spieler), 0L, 0, null);
        }
        List<Bankfach> eigene = faecher(spieler);
        if (w.hoechstensJeSpieler() > 0 && eigene.size() >= w.hoechstensJeSpieler()) {
            return new Ergebnis(Bescheid.HOECHSTZAHL, w.hoechstensJeSpieler(), 0L, 0, null);
        }
        for (Bankfach f : eigene) {
            if (f.gesperrt()) {
                return new Ergebnis(Bescheid.GESPERRT, schuld(spieler), 0L, 0, f);
            }
        }
        return new Ergebnis(Bescheid.GUT, g.mieteJeWoche(), 0L, 0, null);
    }

    /** Mietet zum GENANNTEN Preis - die erste Woche wird sofort gebucht. */
    public Ergebnis miete(UUID spieler, String groesse, long angebot) {
        Ergebnis neu = bieteMieten(spieler, groesse);
        if (neu.bescheid() != Bescheid.GUT) {
            return neu;
        }
        if (neu.betrag() != angebot) {
            return new Ergebnis(Bescheid.NEUES_ANGEBOT, neu.betrag(), 0L, 0, null);
        }
        long preis = neu.betrag();
        // Die tragende Zeile: Speicherzug rollt nichts zurueck.
        if (kasse.guthaben(spieler) < preis) {
            return new Ergebnis(Bescheid.ZU_WENIG_GELD, preis, 0L, 0, null);
        }
        Bankfachwerte.Groesse g = werte.get().groessen().get(groesse);
        Instant jetzt = uhr.get();
        Bankfach entwurf = new Bankfach(0L, spieler, freieNummer(spieler), groesse,
                g.plaetze(), preis, heute().plusDays(6), 0, "", 0L, jetzt, null);
        try {
            return zug.fuehreAus(() -> {
                Bankfach angelegt = ablage.lege(entwurf).orElse(null);
                if (angelegt == null) {
                    return Ergebnis.nur(Bescheid.VERALTET);
                }
                if (preis > 0L && !kasse.abbuchen(spieler, preis, Buchungsgrund.BANKFACH_MIETE)) {
                    throw new IllegalStateException("Bankfach nicht gedeckt trotz Pruefung: "
                            + spieler);
                }
                return new Ergebnis(Bescheid.GUT, preis, 0L, 0, angelegt);
            });
        } catch (Zug.Ungewiss ungewiss) {
            return new Ergebnis(Bescheid.UNGEWISS, preis, 0L, 0, null);
        }
    }

    /** Die kleinste freie Nummer - auch eine geraeumte, noch nicht gemeldete Zeile zaehlt. */
    private int freieNummer(UUID spieler) {
        Set<Integer> belegt = new HashSet<>();
        for (Bankfach f : ablage.vonSpieler(spieler)) {
            belegt.add(f.nr());
        }
        int nr = 1;
        while (belegt.contains(nr)) {
            nr++;
        }
        return nr;
    }

    // --- Nachzahlen ----------------------------------------------------------------------

    /**
     * Zahlt die offene Miete - je Fach ganz, nach Nummer, so weit das Guthaben reicht. Ein
     * bezahltes Fach ist sofort wieder offen.
     */
    public Ergebnis zahle(UUID spieler) {
        long gezahlt = 0L;
        long rest = 0L;
        boolean ungewiss = false;
        // Zuerst die Restschuld geraeumter Faecher - sie sperrt das Mieten.
        long alt = ablage.restschuld(spieler);
        if (alt > 0L) {
            if (kasse.guthaben(spieler) < alt) {
                rest += alt;
            } else {
                try {
                    boolean ok = zug.fuehreAus(() -> {
                        if (!ablage.tilgeRestschuld(spieler, alt)) {
                            return false;
                        }
                        if (!kasse.abbuchen(spieler, alt, Buchungsgrund.BANKFACH_MIETE)) {
                            throw new IllegalStateException("Bankfach-Restschuld nicht"
                                    + " gedeckt trotz Pruefung: " + spieler);
                        }
                        return true;
                    });
                    if (ok) {
                        gezahlt += alt;
                    } else {
                        rest += alt;
                    }
                } catch (Zug.Ungewiss u) {
                    ungewiss = true;
                }
            }
        }
        for (Bankfach f : faecher(spieler)) {
            if (!f.gesperrt()) {
                continue;
            }
            long schuld = f.schuld();
            if (kasse.guthaben(spieler) < schuld) {
                rest += schuld;
                continue;
            }
            try {
                boolean ok = zug.fuehreAus(() -> {
                    if (!ablage.setzeMiete(f, f.bezahltBis(), 0)) {
                        return false;
                    }
                    if (!kasse.abbuchen(spieler, schuld, Buchungsgrund.BANKFACH_MIETE)) {
                        throw new IllegalStateException("Bankfachschuld nicht gedeckt trotz"
                                + " Pruefung: " + spieler);
                    }
                    return true;
                });
                if (ok) {
                    gezahlt += schuld;
                } else {
                    rest += schuld;
                }
            } catch (Zug.Ungewiss u) {
                ungewiss = true;
            }
        }
        if (ungewiss) {
            return new Ergebnis(Bescheid.UNGEWISS, gezahlt, rest, 0, null);
        }
        if (gezahlt == 0L && rest == 0L) {
            return Ergebnis.nur(Bescheid.NICHTS_OFFEN);
        }
        if (gezahlt == 0L) {
            return new Ergebnis(Bescheid.ZU_WENIG_GELD, 0L, rest, 0, null);
        }
        return new Ergebnis(rest == 0L ? Bescheid.GUT : Bescheid.TEILWEISE, gezahlt, rest, 0,
                null);
    }

    // --- Kuendigen -----------------------------------------------------------------------

    /** Ob das Fach {@code nr} gekuendigt werden kann - ohne etwas zu tun. */
    public Ergebnis bieteKuendigen(UUID spieler, int nr) {
        for (Bankfach f : faecher(spieler)) {
            if (f.nr() == nr) {
                if (f.gesperrt()) {
                    return new Ergebnis(Bescheid.GESPERRT, f.schuld(), 0L, 0, f);
                }
                long tage = tageBisKuendbar(f, werte.get().mindestTage(), uhr.get());
                if (tage > 0L) {
                    return new Ergebnis(Bescheid.ZU_FRUEH, 0L, tage, 0, f);
                }
                return new Ergebnis(Bescheid.GUT, 0L, 0L, 0, f);
            }
        }
        return Ergebnis.nur(Bescheid.KEIN_FACH);
    }

    /**
     * Kuendigt: Inhalt ins Abholfach (Bereich Bankfach, heraus nur beim Kaemmerer), Fach weg
     * - ein Zug. Keine Erstattung der laufenden
     * Woche. Ein gesperrtes Fach wird erst bezahlt, sonst waere Kuendigen der Weg an der
     * Sperre vorbei.
     *
     * <p>{@code gefragt} ist die Kennung des Fachs, nach dem gefragt wurde [07.12.2026]. Die
     * Nummer wird nach einer Kuendigung wieder vergeben; traegt sie inzwischen ein ANDERES
     * Fach, kommt {@link Bescheid#NEUES_ANGEBOT} zurueck und nichts geschieht - eine alte
     * Bestaetigung kuendigt nie das neue Fach.
     */
    public Ergebnis kuendige(UUID spieler, int nr, long gefragt) {
        Ergebnis frage = bieteKuendigen(spieler, nr);
        if (frage.bescheid() != Bescheid.GUT) {
            return frage;
        }
        if (frage.fach().id() != gefragt) {
            return new Ergebnis(Bescheid.NEUES_ANGEBOT, 0L, 0L, 0, frage.fach());
        }
        Bankfach f;
        try {
            f = frisch(frage.fach());
        } catch (Ungeschrieben u) {
            return new Ergebnis(Bescheid.UNGEWISS, 0L, 0L, 0, frage.fach());
        }
        if (f == null) {
            return Ergebnis.nur(Bescheid.KEIN_FACH);
        }
        List<Abholgut> gueter;
        try {
            gueter = List.copyOf(Bankfachinhalt.lies(f.inhalt()).values());
        } catch (IllegalArgumentException unlesbar) {
            return new Ergebnis(Bescheid.UNLESBAR, 0L, 0L, 0, f);
        }
        try {
            boolean ok = zug.fuehreAus(() -> {
                if (!ablage.loesche(f)) {
                    return false;
                }
                abholfach.lege(spieler, herkunft(f), uhr.get(), gueter);
                return true;
            });
            return ok ? new Ergebnis(Bescheid.GUT, 0L, 0L, gueter.size(), f)
                    : new Ergebnis(Bescheid.VERALTET, 0L, 0L, 0, f);
        } catch (Zug.Ungewiss u) {
            return new Ergebnis(Bescheid.UNGEWISS, 0L, 0L, gueter.size(), f);
        }
    }

    // --- Das Fenster [J5] -----------------------------------------------------------------

    /**
     * Das Fach zum Oeffnen - frisch gelesen. GUT nur fuer ein laufendes, nicht gesperrtes
     * Fach mit lesbarem Inhalt; ein unlesbarer Inhalt oeffnet NIE (das Zurueckschreiben
     * liesse den Platz sonst still verschwinden).
     */
    public Ergebnis zumOeffnen(UUID spieler, int nr) {
        for (Bankfach f : faecher(spieler)) {
            if (f.nr() != nr) {
                continue;
            }
            if (f.gesperrt()) {
                return new Ergebnis(Bescheid.GESPERRT, f.schuld(), 0L, 0, f);
            }
            try {
                SortedMap<Integer, Abholgut> plaetze = Bankfachinhalt.lies(f.inhalt());
                if (!plaetze.isEmpty() && plaetze.lastKey() >= f.plaetze()) {
                    return new Ergebnis(Bescheid.UNLESBAR, 0L, 0L, 0, f);
                }
            } catch (IllegalArgumentException unlesbar) {
                return new Ergebnis(Bescheid.UNLESBAR, 0L, 0L, 0, f);
            }
            return new Ergebnis(Bescheid.GUT, 0L, 0L, 0, f);
        }
        return Ergebnis.nur(Bescheid.KEIN_FACH);
    }

    /** Die Ablage - fuer das Fenster, das bedingt zurueckschreibt. */
    public Bankfachablage ablage() {
        return ablage;
    }

    /**
     * Die Mindestlaufzeit [08.12.2026, Gesamtgutachten E1]: wie viele angefangene Tage bis
     * zum Kuendigen fehlen - 0 heisst kuendbar. Gerechnet ab dem Mietbeginn, auf die
     * Sekunde (nie ueber abgeschnittene Tage).
     */
    public static long tageBisKuendbar(Bankfach f, int mindestTage, Instant jetzt) {
        Instant ab = f.gemietetAm().plus(java.time.Duration.ofDays(mindestTage));
        if (!jetzt.isBefore(ab)) {
            return 0L;
        }
        long sekunden = java.time.Duration.between(jetzt, ab).getSeconds();
        return Math.max(1L, (sekunden + 86_399L) / 86_400L);
    }

    /** Das Wort, mit dem jede Herkunft aus einem Bankfach beginnt. */
    static final String HERKUNFT_WORT = "Bankfach ";

    /** Die Herkunft im Abholfach. */
    public static String herkunft(Bankfach f) {
        return HERKUNFT_WORT + f.nr();
    }

    /**
     * Ob ein Abholstueck aus einem Bankfach stammt (Kuendigen oder Raeumen) [08.12.2026, E1].
     * Solche Ware liegt in einem EIGENEN Bereich: nur der Kaemmerer gibt sie heraus, nicht
     * {@code /laden abholfach}. Die eine Stelle fuer diese Frage.
     */
    public static boolean ausBankfach(Abholstueck stueck) {
        // Der Hausrat aus dem Rueckbau [B9] liegt im selben Bereich: nur beim Kaemmerer.
        return stueck != null && (stueck.herkunft().startsWith(HERKUNFT_WORT)
                || stueck.herkunft().startsWith(HAUSRAT_WORT));
    }

    /** Das Wort, mit dem jede Herkunft aus dem Rueckbau eines Hauses beginnt [B9]. */
    static final String HAUSRAT_WORT = "Hausrat ";

    /** Die Herkunft des Hausrats im Abholfach [B9] - Kaemmerer-Ware wie das Bankfach. */
    public static String herkunftHausrat(String haus) {
        return HAUSRAT_WORT + haus;
    }

    // --- Der Wochenlauf ------------------------------------------------------------------

    /**
     * Der Taktschlag: laeuft, wenn der Tag gewechselt hat - sonst eine leere Liste. Der
     * Merker gilt nur nach einem Lauf ohne Stoerung; die Schranke gegen eine zweite Buchung
     * ist die Zeile, nicht er.
     */
    public synchronized List<Posten> imTakt() {
        LocalDate heute = heute();
        if (heute.equals(zuletzt)) {
            return List.of();
        }
        List<Posten> posten = laufe(heute);
        boolean sauber = true;
        for (Posten p : posten) {
            // VERALTET ebenso [08.12.2026, Gutachten last]: Das Fach aenderte sich mitten im
            // Lauf - der naechste Takt (eine Minute) sieht es neu, nicht erst morgen.
            if (p.ausgang() == Ausgang.GESTOERT || p.ausgang() == Ausgang.UNGEWISS
                    || p.ausgang() == Ausgang.VERALTET) {
                sauber = false;
            }
        }
        if (sauber) {
            zuletzt = heute;
        }
        return posten;
    }

    /** Ein Lauf ueber alle faelligen Faecher - fuer den Takt und die Probe. */
    public List<Posten> laufe(LocalDate heute) {
        List<Bankfach> alle;
        try {
            alle = ablage.aktive();
        } catch (RuntimeException fehler) {
            return List.of(new Posten(Ausgang.GESTOERT, null, 0L,
                    fehler.getClass().getSimpleName()));
        }
        List<Posten> posten = new ArrayList<>();
        for (Bankfach f : alle) {
            if (!f.bezahltBis().isBefore(heute)) {
                continue;
            }
            try {
                posten.add(einFach(f, heute));
            } catch (Zug.Ungewiss u) {
                posten.add(new Posten(Ausgang.UNGEWISS, f, 0L, "Zug ungewiss"));
            } catch (RuntimeException fehler) {
                posten.add(new Posten(Ausgang.GESTOERT, f, 0L,
                        fehler.getClass().getSimpleName()));
            }
        }
        return posten;
    }

    private Posten einFach(Bankfach gelesen, LocalDate heute) {
        LocalDate neuBis = heute.plusDays(6);
        long offen = Math.addExact(gelesen.schuld(), gelesen.miete());
        // Steuerschuld sperrt das Weiterzahlen [08.12.2026, F4, Nutzer]: dann wie ein
        // Zahlungsausfall - derselbe Weg wie fehlendes Geld (Fenster zu, Sperre, Raeumung).
        boolean steuer = steuersperre.bundkaufGesperrt(gelesen.spieler());
        if (!steuer && kasse.guthaben(gelesen.spieler()) >= offen) {
            Bankfach f = gelesen;
            boolean ok = zug.fuehreAus(() -> {
                if (!ablage.setzeMiete(f, neuBis, 0)) {
                    return false;
                }
                if (offen > 0L && !kasse.abbuchen(f.spieler(), offen,
                        Buchungsgrund.BANKFACH_MIETE)) {
                    throw new IllegalStateException("Bankfachmiete nicht gedeckt trotz"
                            + " Pruefung: " + f.spieler());
                }
                return true;
            });
            return ok ? new Posten(Ausgang.BEZAHLT, f, offen, "")
                    : new Posten(Ausgang.VERALTET, f, 0L, "");
        }
        // Sperre oder Raeumung: ein offenes Fenster schliesst VORHER [J5]. Scheiterte sein
        // Zurueckschreiben, bricht der Lauf hier ab (GESTOERT haelt den Tagesmerker offen).
        Bankfach f;
        try {
            f = frisch(gelesen);
        } catch (Ungeschrieben u) {
            return new Posten(Ausgang.GESTOERT, gelesen, 0L, u.getMessage());
        }
        if (f == null) {
            return new Posten(Ausgang.VERALTET, gelesen, 0L, "");
        }
        int wochen = werte.get().raeumungNachWochen();
        if (wochen > 0 && f.ausfaelle() >= wochen) {
            return raeume(f);
        }
        boolean ok = ablage.setzeMiete(f, neuBis, f.ausfaelle() + 1);
        return ok ? new Posten(Ausgang.GESPERRT, f, f.schuld() + f.miete(),
                        steuer ? GRUND_STEUERSCHULD : "")
                : new Posten(Ausgang.VERALTET, f, 0L, "");
    }

    /** Inhalt ins Abholfach und Fach beenden - EIN Zug, bedingt auf die Version. */
    private Posten raeume(Bankfach f) {
        List<Abholgut> gueter;
        try {
            gueter = List.copyOf(Bankfachinhalt.lies(f.inhalt()).values());
        } catch (IllegalArgumentException unlesbar) {
            // Nie still verwerfen: Das Fach bleibt gesperrt stehen, der Lauf klagt - einmal
            // am Tag, denn UNLESBAR haelt den Tagesmerker nicht offen.
            return new Posten(Ausgang.UNLESBAR, f, 0L, unlesbar.getMessage());
        }
        Instant jetzt = uhr.get();
        boolean ok = zug.fuehreAus(() -> {
            if (!ablage.raeume(f, jetzt)) {
                return false;
            }
            // Die Schuld bleibt - im selben Zug, sonst verloere ein Abbruch sie.
            ablage.mehreRestschuld(f.spieler(), f.schuld());
            abholfach.lege(f.spieler(), herkunft(f), jetzt, gueter);
            return true;
        });
        return ok ? new Posten(Ausgang.GERAEUMT, f, gueter.size(), "")
                : new Posten(Ausgang.VERALTET, f, 0L, "");
    }
}
