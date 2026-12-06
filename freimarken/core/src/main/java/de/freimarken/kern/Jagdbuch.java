package de.freimarken.kern;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Random;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Die Schnitzeljagd in Altfurt - die EINE Stelle, die zieht, stempelt und belohnt
 * [06.12.2026].
 *
 * <p><b>Die Woche</b>: Montag bis Sonntag in der eingestellten Zone, wie bei den Rennen
 * ({@link Rennbuch#wocheVon}). Jede Woche hat EINE gespeicherte, zufaellige Ziehung. Ein Lauf
 * gehoert zu der Woche, in der er begann, und gilt nur in ihr: Am Montag ist die Ziehung eine
 * andere, und der Lauf der Vorwoche zaehlt nicht mehr.
 *
 * <p><b>Ein Lauf je Woche</b>: Wer fertig ist, ist fertig - sonst lernte man die Stationen
 * und liefe dann auf Bestzeit. Nur ein ABGELAUFENER Lauf (mit Zeitlimit) beginnt von vorn,
 * und ein Teamler kann einen Lauf zuruecksetzen. Hatte der verworfene Lauf schon einen
 * Stempel ({@link #machtZweitlauf}), ist der naechste ein ZWEITLAUF
 * ({@link Jagdablage#ZWEITLAUF}): Er zahlt "geschafft", wenn das noch offen ist, zaehlt aber
 * nicht fuer den Wochenbesten - wer die Stationen kennt, laeuft nicht auf Bestzeit. Ohne
 * Stempel kannte er keine Station, und der neue Lauf zaehlt [06.12.2026, Entscheidung des
 * Nutzers]. Das Spiel sagt es dem Spieler beim Start und in {@code /jagd}
 * ({@link Antwort#zweitlauf()}).
 *
 * <p><b>Der letzte Stempel ist ein {@link Zug}</b>: Stempel, Zeit, Marke "geschafft" und
 * Geld gehen zusammen durch oder gar nicht. Gezahlt wird nur, wenn die Marke NEU ist - so
 * zahlt "geschafft" einmal je Woche, auch nach {@code /jagd neu} oder einem Zuruecksetzen.
 *
 * <p><b>Der Wochenbeste</b> wird beim ersten Takt der neuen Woche bezahlt, mit einer eigenen
 * Marke je Woche - war der Server am Montag aus, bis zu {@link #NACHHOLWOCHEN} zurueck.
 */
public final class Jagdbuch {

    /** So viele Wochen holt der Wochenabschluss hoechstens nach. */
    public static final int NACHHOLWOCHEN = 4;

    /** Die Marke des Wochenbesten - mit Stern, also nie eine Spielermarke. */
    public static final String MARKE_WOCHENBESTER = "*wochenbester";

    /** Die Marke "geschafft" eines Spielers. */
    public static String markeGeschafft(UUID spieler) {
        return "geschafft:" + spieler;
    }

    /** Was aus einer Frage an die Jagd wurde. */
    public enum Bescheid {
        /** Die Jagd ist aus oder hat keine Station. */
        KEINE_JAGD,
        /** Der Lauf hat eben begonnen - das erste Raetsel. */
        GESTARTET,
        /** Der abgelaufene Lauf beginnt von vorn. */
        NEU_BEGONNEN,
        /** Der Lauf laeuft - das aktuelle Raetsel. */
        LAEUFT,
        /** Diese Woche schon geschafft. */
        SCHON_FERTIG,
        /** Diese Woche nicht begonnen. */
        KEIN_LAUF,
        /** Das Zeitlimit ist um - der Startknopf beginnt von vorn. */
        ABGELAUFEN,
        /** Ein Klick, der nichts bedeutet - die Wache schweigt. */
        STILL,
        /** Gestempelt - das naechste Raetsel. */
        GESTEMPELT,
        /** Die letzte Station - geschafft. */
        GESCHAFFT,
        /** Der Tipp zur aktuellen Station. */
        TIPP,
        /** Der Tipp kommt erst nach einigen Minuten. */
        TIPP_NOCH_NICHT,
        /** Die Ablage, die Kasse oder die Kosmetik hat geworfen. */
        GESTOERT
    }

    /**
     * Die Antwort.
     *
     * @param bescheid      siehe {@link Bescheid}
     * @param stempel       wie viele gestempelt sind
     * @param von           wie viele Stationen die Woche hat
     * @param gestempelt    die eben gestempelte Station
     * @param naechste      die Station, deren Raetsel jetzt gilt
     * @param zeitMs        die Zeit - beim Geschafft und Schon-fertig
     * @param mark          was "geschafft" gebracht hat
     * @param kosmetik      welche Kosmetik NEU freigeschaltet ist
     * @param minuten       beim Tipp: wie lange noch
     * @param nichtVergeben Kosmetik, die nicht vergeben werden konnte
     * @param stoerung      was geworfen hat
     * @param zweitlauf     beim Start und bei laufender Jagd: leer, wenn der Lauf fuer den
     *                      Wochenbesten zaehlt; sonst ein Zweitlauf, und darin die Mark, die
     *                      "geschafft" noch bringt (0, wenn schon bezahlt oder ohne Mark)
     */
    public record Antwort(Bescheid bescheid, int stempel, int von,
                          Optional<Jagdstation> gestempelt, Optional<Jagdstation> naechste,
                          long zeitMs, long mark, Optional<String> kosmetik, int minuten,
                          List<String> nichtVergeben, Optional<RuntimeException> stoerung,
                          OptionalLong zweitlauf) {

        public Antwort {
            nichtVergeben = List.copyOf(nichtVergeben);
        }

        /** Ohne Zweitlauf-Hinweis. */
        public Antwort(Bescheid bescheid, int stempel, int von,
                       Optional<Jagdstation> gestempelt, Optional<Jagdstation> naechste,
                       long zeitMs, long mark, Optional<String> kosmetik, int minuten,
                       List<String> nichtVergeben, Optional<RuntimeException> stoerung) {
            this(bescheid, stempel, von, gestempelt, naechste, zeitMs, mark, kosmetik, minuten,
                    nichtVergeben, stoerung, OptionalLong.empty());
        }

        /** Dieselbe Antwort mit dem Zweitlauf-Hinweis. */
        Antwort mitZweitlauf(OptionalLong hinweis) {
            return new Antwort(bescheid, stempel, von, gestempelt, naechste, zeitMs, mark,
                    kosmetik, minuten, nichtVergeben, stoerung, hinweis);
        }

        static Antwort nur(Bescheid bescheid, int stempel, int von) {
            return new Antwort(bescheid, stempel, von, Optional.empty(), Optional.empty(),
                    0L, 0L, Optional.empty(), 0, List.of(), Optional.empty());
        }

        static Antwort gestoert(RuntimeException fehler) {
            return new Antwort(Bescheid.GESTOERT, 0, 0, Optional.empty(), Optional.empty(),
                    0L, 0L, Optional.empty(), 0, List.of(), Optional.of(fehler));
        }

        /** STILL - mit dem Wurf, damit die Wache ihn protokolliert, ohne etwas zu zeigen. */
        static Antwort stillGestoert(RuntimeException fehler) {
            return new Antwort(Bescheid.STILL, 0, 0, Optional.empty(), Optional.empty(),
                    0L, 0L, Optional.empty(), 0, List.of(), Optional.of(fehler));
        }

        static Antwort mit(Bescheid bescheid, int stempel, int von, Jagdstation naechste) {
            return new Antwort(bescheid, stempel, von, Optional.empty(),
                    Optional.ofNullable(naechste), 0L, 0L, Optional.empty(), 0, List.of(),
                    Optional.empty());
        }
    }

    /**
     * Ein ausgezahlter Wochenpreis.
     *
     * @param woche   der Montag
     * @param spieler der Schnellste
     * @param zeitMs  seine Zeit
     * @param mark    was er bekam
     * @param kosmetik welche Kosmetik NEU freigeschaltet ist
     * @param nichtVergeben Kosmetik, die nicht vergeben werden konnte
     */
    public record Wochenpreis(LocalDate woche, UUID spieler, long zeitMs, long mark,
                              Optional<String> kosmetik, List<String> nichtVergeben) {

        public Wochenpreis {
            nichtVergeben = List.copyOf(nichtVergeben);
        }
    }

    /** Was ein Wochenabschluss ergab. */
    public record Wochenabschluss(List<Wochenpreis> preise, List<RuntimeException> stoerungen) {

        public Wochenabschluss {
            preise = List.copyOf(preise);
            stoerungen = List.copyOf(stoerungen);
        }
    }

    /** Was {@code /jagd neu} ergab. */
    public record Neuziehung(int verfallen, List<Jagdstation> stationen) {

        public Neuziehung {
            stationen = List.copyOf(stationen);
        }
    }

    /**
     * Was {@code /jagd zuruecksetzen} ergab.
     *
     * @param weg       wie viele Laeufe herausgenommen sind - 0, wenn er nicht jagte
     * @param zweitlauf ob sein naechster Lauf ein Zweitlauf ist
     */
    public record Ruecksetzung(int weg, boolean zweitlauf) {
    }

    private final Jagdablage ablage;
    private final Jagdplan plan;
    private final Jagdwerte werte;
    private final Kasse kasse;
    private final Kosmetikablage kosmetik;
    private final Supplier<Kosmetikwerte> kosmetikwerte;
    private final Zug zug;
    private final Supplier<ZoneId> zone;
    private final Clock uhr;
    private final Random zufall;

    /**
     * @param zufall der Zufall der Ziehung - im Betrieb ein sicherer, in der Probe ein fester
     */
    public Jagdbuch(Jagdablage ablage, Jagdplan plan, Jagdwerte werte, Kasse kasse,
                    Kosmetikablage kosmetik, Supplier<Kosmetikwerte> kosmetikwerte, Zug zug,
                    Supplier<ZoneId> zone, Clock uhr, Random zufall) {
        if (ablage == null || plan == null || werte == null || kasse == null
                || kosmetik == null || kosmetikwerte == null || zug == null || zone == null
                || uhr == null || zufall == null) {
            throw new IllegalArgumentException("Das Jagdbuch braucht Ablage, Plan, Werte,"
                    + " Kasse, Kosmetik, Zug, Zone, Uhr und Zufall");
        }
        this.ablage = ablage;
        this.plan = plan;
        this.werte = werte;
        this.kasse = kasse;
        this.kosmetik = kosmetik;
        this.kosmetikwerte = kosmetikwerte;
        this.zug = zug;
        this.zone = zone;
        this.uhr = uhr;
        this.zufall = zufall;
    }

    public Jagdplan plan() {
        return plan;
    }

    public Jagdwerte werte() {
        return werte;
    }

    /** Ob gejagt wird - an und mit Stationen. */
    public boolean aktiv() {
        return werte.an() && !plan.leer();
    }

    /** Der Montag der Woche, zu der dieser Augenblick gehoert. */
    public LocalDate wocheVon(Instant jetzt) {
        return Tagesgrenze.tagVon(jetzt, zone.get())
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /**
     * Die Stationen dieser Woche in ihrer Reihenfolge - gezogen beim ersten Bedarf.
     * Wirft, wenn die Ablage wirft.
     */
    public List<Jagdstation> dieseWoche() {
        Instant jetzt = uhr.instant();
        return stationen(wocheVon(jetzt), jetzt);
    }

    private List<Jagdstation> stationen(LocalDate woche, Instant jetzt) {
        if (!aktiv()) {
            return List.of();
        }
        Optional<List<String>> gespeichert = ablage.ziehung(woche);
        if (gespeichert.isEmpty()) {
            List<Jagdstation> gezogen = Jagdplan.ziehe(plan.alle(), werte.stationenJeWoche(),
                    werte.umlandMindestens(), zufall);
            if (gezogen.isEmpty()) {
                return List.of();
            }
            List<String> namen = new ArrayList<>();
            gezogen.forEach(station -> namen.add(station.schluessel()));
            ablage.merkeZiehung(woche, namen, jetzt);
            // Die GESPEICHERTE gewinnt - hat ein zweiter Weg gleichzeitig gezogen, gilt seine.
            gespeichert = ablage.ziehung(woche);
        }
        List<Jagdstation> stationen = new ArrayList<>();
        for (String name : gespeichert.orElse(List.of())) {
            Jagdstation station = plan.mitNamen(name);
            if (station != null) {
                stationen.add(station);
            }
        }
        return List.copyOf(stationen);
    }

    private boolean abgelaufen(Jagdablage.Lauf lauf, Instant jetzt) {
        return werte.zeitlimitMinuten() > 0 && !lauf.fertig()
                && Duration.between(lauf.begonnen(), jetzt).toMillis()
                > werte.zeitlimitMinuten() * 60_000L;
    }

    /** Der Druck auf den Startknopf. Wirft nie: eine Stoerung ist {@link Bescheid#GESTOERT}. */
    public Antwort starte(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es keine Jagd");
        }
        Instant jetzt = uhr.instant();
        try {
            LocalDate woche = wocheVon(jetzt);
            List<Jagdstation> stationen = stationen(woche, jetzt);
            if (stationen.isEmpty()) {
                return Antwort.nur(Bescheid.KEINE_JAGD, 0, 0);
            }
            int von = stationen.size();
            Optional<Jagdablage.Lauf> lauf = ablage.lauf(woche, spieler);
            if (lauf.isPresent() && lauf.get().fertig()) {
                return fertig(lauf.get(), von);
            }
            // Alles fuer den Hinweis wird VOR dem Schreiben gelesen: Wuerfe eine Lesung nach
            // dem Start, laese der Spieler "gestoert", und seine Uhr liefe doch schon.
            boolean markeSteht = zweitlaufMarkeSteht(woche, spieler);
            if (lauf.isEmpty()) {
                OptionalLong hinweis = zweitlaufHinweis(woche, spieler, markeSteht);
                if (ablage.beginne(woche, spieler, jetzt)) {
                    return Antwort.mit(Bescheid.GESTARTET, 0, von, stationen.get(0))
                            .mitZweitlauf(hinweis);
                }
                lauf = ablage.lauf(woche, spieler);
                if (lauf.isEmpty()) {
                    return Antwort.nur(Bescheid.KEIN_LAUF, 0, von);
                }
            }
            Jagdablage.Lauf da = lauf.get();
            if (da.fertig()) {
                return fertig(da, von);
            }
            if (abgelaufen(da, jetzt)) {
                OptionalLong hinweis = zweitlaufHinweis(woche, spieler,
                        markeSteht || machtZweitlauf(da));
                if (zug.fuehreAus(() -> beginneNachAblauf(woche, spieler, da, jetzt))) {
                    return Antwort.mit(Bescheid.NEU_BEGONNEN, 0, von, stationen.get(0))
                            .mitZweitlauf(hinweis);
                }
            }
            return Antwort.mit(Bescheid.LAEUFT, da.stempel(), von,
                    stationen.get(Math.min(da.stempel(), von - 1)))
                    .mitZweitlauf(zweitlaufHinweis(woche, spieler, markeSteht));
        } catch (RuntimeException fehler) {
            return Antwort.gestoert(fehler);
        }
    }

    /**
     * Neu beginnen und, nach der Regel, die Zweitlauf-Marke setzen - im Zug, also beides oder
     * keins.
     */
    private boolean beginneNachAblauf(LocalDate woche, UUID spieler, Jagdablage.Lauf alt,
                                      Instant jetzt) {
        if (!ablage.beginneNeu(woche, spieler, jetzt)) {
            return false;
        }
        merkeZweitlauf(woche, spieler, alt, jetzt);
        return true;
    }

    /**
     * Die EINE Regel [06.12.2026, Entscheidung des Nutzers]: Ein verworfener Lauf - abgelaufen
     * oder zurueckgesetzt - macht den naechsten erst dann zum Zweitlauf, wenn er schon
     * mindestens einen Stempel hatte. Vorher kannte der Spieler keine Station.
     */
    static boolean machtZweitlauf(Jagdablage.Lauf verworfen) {
        return verworfen.stempel() >= 1;
    }

    /**
     * Die EINE Stelle, die einen Zweitlauf markiert - nur nach {@link #machtZweitlauf}; steht
     * die Marke schon, bleibt sie.
     */
    private void merkeZweitlauf(LocalDate woche, UUID spieler, Jagdablage.Lauf verworfen,
                                Instant jetzt) {
        if (machtZweitlauf(verworfen)) {
            ablage.merkeZahlung(woche, Jagdablage.markeZweitlauf(spieler), spieler, 0L, 0L,
                    jetzt);
        }
    }

    private boolean zweitlaufMarkeSteht(LocalDate woche, UUID spieler) {
        return ablage.zahlungVergeben(woche, Jagdablage.markeZweitlauf(spieler));
    }

    /**
     * Der Hinweis fuer {@link Antwort#zweitlauf()}: leer ohne Zweitlauf, sonst die Mark, die
     * "geschafft" noch bringt - 0, wenn sie diese Woche schon bezahlt ist.
     */
    private OptionalLong zweitlaufHinweis(LocalDate woche, UUID spieler, boolean zweitlauf) {
        if (!zweitlauf) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(ablage.zahlungVergeben(woche, markeGeschafft(spieler))
                ? 0L : Math.max(0L, werte.geschafft().mark()));
    }

    private static Antwort fertig(Jagdablage.Lauf lauf, int von) {
        return new Antwort(Bescheid.SCHON_FERTIG, lauf.stempel(), von, Optional.empty(),
                Optional.empty(), lauf.zeitMs().orElse(0L), 0L, Optional.empty(), 0,
                List.of(), Optional.empty());
    }

    /** Der eigene Stand fuer {@code /jagd}. Wirft nie. */
    public Antwort stand(UUID spieler) {
        Instant jetzt = uhr.instant();
        try {
            LocalDate woche = wocheVon(jetzt);
            List<Jagdstation> stationen = stationen(woche, jetzt);
            if (stationen.isEmpty()) {
                return Antwort.nur(Bescheid.KEINE_JAGD, 0, 0);
            }
            int von = stationen.size();
            Optional<Jagdablage.Lauf> lauf = ablage.lauf(woche, spieler);
            if (lauf.isEmpty()) {
                return Antwort.nur(Bescheid.KEIN_LAUF, 0, von);
            }
            if (lauf.get().fertig()) {
                return fertig(lauf.get(), von);
            }
            if (abgelaufen(lauf.get(), jetzt)) {
                return Antwort.nur(Bescheid.ABGELAUFEN, lauf.get().stempel(), von);
            }
            return Antwort.mit(Bescheid.LAEUFT, lauf.get().stempel(), von,
                    stationen.get(Math.min(lauf.get().stempel(), von - 1)))
                    .mitZweitlauf(zweitlaufHinweis(woche, spieler,
                            zweitlaufMarkeSteht(woche, spieler)));
        } catch (RuntimeException fehler) {
            return Antwort.gestoert(fehler);
        }
    }

    /**
     * Ein Rechtsklick auf einen Block - {@code null}, wenn dort keine Station liegt.
     *
     * <p>{@link Bescheid#STILL} fuer jede Station, die nicht die AKTUELLE des Spielers ist:
     * Die Wache verraet nichts. Wirft nie.
     *
     * <p>Wirft die Ablage, BEVOR feststeht, dass dies die aktuelle Station ist, gibt es STILL
     * mit der {@link Antwort#stoerung()} fuer das Protokoll: Eine Stoerungsmeldung kaeme sonst
     * genau an den Bloecken des Vorrats, und ein Aussetzer der Datenbank verriete sie alle.
     * {@link Bescheid#GESTOERT} gibt es erst, wenn der Stempel selbst scheitert.
     */
    public Antwort klick(UUID spieler, int x, int y, int z) {
        Jagdstation station = plan.klickAm(x, y, z);
        if (station == null || spieler == null || !werte.an()) {
            return null;
        }
        Instant jetzt = uhr.instant();
        LocalDate woche;
        Jagdablage.Lauf da;
        List<Jagdstation> stationen;
        try {
            woche = wocheVon(jetzt);
            Optional<Jagdablage.Lauf> lauf = ablage.lauf(woche, spieler);
            if (lauf.isEmpty() || lauf.get().fertig()) {
                return Antwort.nur(Bescheid.STILL, 0, 0);
            }
            da = lauf.get();
            stationen = stationen(woche, jetzt);
        } catch (RuntimeException fehler) {
            return Antwort.stillGestoert(fehler);
        }
        if (da.stempel() >= stationen.size()
                || !stationen.get(da.stempel()).equals(station)) {
            return Antwort.nur(Bescheid.STILL, da.stempel(), stationen.size());
        }
        if (abgelaufen(da, jetzt)) {
            return Antwort.nur(Bescheid.ABGELAUFEN, da.stempel(), stationen.size());
        }
        try {
            return zug.fuehreAus(() -> stemple(spieler, woche, da, stationen, station, jetzt));
        } catch (RuntimeException fehler) {
            return Antwort.gestoert(fehler);
        }
    }

    /** Der Inhalt des Zuges - ERST Stempel, Zeit und Marke, dann das Geld. */
    private Antwort stemple(UUID spieler, LocalDate woche, Jagdablage.Lauf lauf,
                            List<Jagdstation> stationen, Jagdstation station, Instant jetzt) {
        int von = stationen.size();
        if (!ablage.stemple(woche, spieler, lauf.stempel(), jetzt)) {
            return Antwort.nur(Bescheid.STILL, lauf.stempel(), von);
        }
        int jetztGestempelt = lauf.stempel() + 1;
        if (jetztGestempelt < von) {
            return new Antwort(Bescheid.GESTEMPELT, jetztGestempelt, von,
                    Optional.of(station), Optional.of(stationen.get(jetztGestempelt)), 0L, 0L,
                    Optional.empty(), 0, List.of(), Optional.empty());
        }
        long zeitMs = Math.max(0L, Duration.between(lauf.begonnen(), jetzt).toMillis());
        ablage.beende(woche, spieler, zeitMs, jetzt);
        long mark = 0L;
        Optional<String> frei = Optional.empty();
        List<String> nichtVergeben = new ArrayList<>();
        Fundwerte.Belohnung belohnung = werte.geschafft();
        if (ablage.merkeZahlung(woche, markeGeschafft(spieler), spieler, belohnung.mark(),
                zeitMs, jetzt)) {
            mark = belohnung.mark();
            if (mark > 0L) {
                kasse.gutschreiben(spieler, mark, Buchungsgrund.JAGD_BELOHNUNG);
            }
            frei = schalteFrei(spieler, belohnung.kosmetik(), jetzt, nichtVergeben);
        }
        return new Antwort(Bescheid.GESCHAFFT, jetztGestempelt, von, Optional.of(station),
                Optional.empty(), zeitMs, mark, frei, 0, nichtVergeben, Optional.empty());
    }

    /** {@code /jagd tipp} - erst nach {@code tipp-nach-minuten}. Wirft nie. */
    public Antwort tipp(UUID spieler) {
        Instant jetzt = uhr.instant();
        try {
            Antwort stand = stand(spieler);
            if (stand.bescheid() != Bescheid.LAEUFT) {
                return stand;
            }
            Jagdablage.Lauf lauf = ablage.lauf(wocheVon(jetzt), spieler).orElseThrow();
            long warte = werte.tippNachMinuten() * 60_000L
                    - Duration.between(lauf.gestempelt(), jetzt).toMillis();
            if (warte > 0L) {
                int minuten = (int) ((warte + 59_999L) / 60_000L);
                return new Antwort(Bescheid.TIPP_NOCH_NICHT, stand.stempel(), stand.von(),
                        Optional.empty(), Optional.empty(), 0L, 0L, Optional.empty(),
                        minuten, List.of(), Optional.empty());
            }
            return Antwort.mit(Bescheid.TIPP, stand.stempel(), stand.von(),
                    stand.naechste().orElse(null));
        } catch (RuntimeException fehler) {
            return Antwort.gestoert(fehler);
        }
    }

    /** Wie viele diese Woche fertig sind - wirft, wenn die Ablage wirft. */
    public int fertige() {
        return ablage.fertige(wocheVon(uhr.instant()));
    }

    /** Der bisher Schnellste dieser Woche - wirft, wenn die Ablage wirft. */
    public Optional<Jagdablage.Zeitzeile> wochenbester() {
        List<Jagdablage.Zeitzeile> beste = ablage.wochenbeste(wocheVon(uhr.instant()), 1);
        return beste.isEmpty() ? Optional.empty() : Optional.of(beste.get(0));
    }

    /**
     * {@code /jagd neu}: Die Ziehung dieser Woche verfaellt samt allen Laeufen, und eine
     * neue wird gezogen. Zahlungsmarken bleiben - wer diese Woche schon bezahlt wurde, wird
     * es nicht noch einmal. Wirft, wenn die Ablage wirft.
     */
    public Neuziehung neu() {
        Instant jetzt = uhr.instant();
        LocalDate woche = wocheVon(jetzt);
        int verfallen = zug.fuehreAus(() -> ablage.verwirfWoche(woche));
        return new Neuziehung(verfallen, stationen(woche, jetzt));
    }

    /**
     * Setzt den Lauf eines Spielers in dieser Woche zurueck. Die Marke "geschafft" bleibt:
     * Wer schon bezahlt ist, wird diese Woche nicht noch einmal bezahlt. Hatte der Lauf schon
     * einen Stempel ({@link #machtZweitlauf}), ist der naechste ein Zweitlauf und zaehlt nicht
     * fuer den Wochenbesten. Wirft mit der Ablage.
     */
    public Ruecksetzung setzeZurueck(UUID spieler) {
        Instant jetzt = uhr.instant();
        LocalDate woche = wocheVon(jetzt);
        return zug.fuehreAus(() -> {
            Optional<Jagdablage.Lauf> alt = ablage.lauf(woche, spieler);
            int weg = ablage.vergiss(woche, spieler);
            if (weg > 0 && alt.isPresent()) {
                merkeZweitlauf(woche, spieler, alt.get(), jetzt);
            }
            return new Ruecksetzung(weg, zweitlaufMarkeSteht(woche, spieler));
        });
    }

    /** Zahlt die Wochenbesten der vergangenen Wochen aus - jede Woche einmal. */
    public Wochenabschluss schliesseWochen(Instant jetzt) {
        if (jetzt == null) {
            throw new IllegalArgumentException("Ohne Zeitpunkt gibt es keine Woche");
        }
        List<Wochenpreis> preise = new ArrayList<>();
        List<RuntimeException> stoerungen = new ArrayList<>();
        LocalDate diese = wocheVon(jetzt);
        for (int zurueck = NACHHOLWOCHEN; zurueck >= 1; zurueck--) {
            LocalDate woche = diese.minusWeeks(zurueck);
            try {
                zahleWoche(woche, jetzt).ifPresent(preise::add);
            } catch (RuntimeException fehler) {
                stoerungen.add(fehler);
            }
        }
        if (stoerungen.isEmpty()) {
            try {
                ablage.raeumeWochen(diese.minusWeeks(NACHHOLWOCHEN));
            } catch (RuntimeException fehler) {
                stoerungen.add(fehler);
            }
        }
        return new Wochenabschluss(preise, stoerungen);
    }

    private Optional<Wochenpreis> zahleWoche(LocalDate woche, Instant jetzt) {
        if (ablage.zahlungVergeben(woche, MARKE_WOCHENBESTER)) {
            return Optional.empty();
        }
        List<Jagdablage.Zeitzeile> beste = ablage.wochenbeste(woche, 1);
        if (beste.isEmpty()) {
            return Optional.empty();
        }
        Jagdablage.Zeitzeile zeile = beste.get(0);
        Fundwerte.Belohnung belohnung = werte.wochenbester();
        return Optional.ofNullable(zug.fuehreAus(() -> {
            if (!ablage.merkeZahlung(woche, MARKE_WOCHENBESTER, zeile.spieler(),
                    belohnung.mark(), zeile.zeitMs(), jetzt)) {
                return null;
            }
            if (belohnung.mark() > 0L) {
                kasse.gutschreiben(zeile.spieler(), belohnung.mark(),
                        Buchungsgrund.JAGD_BELOHNUNG);
            }
            List<String> nichtVergeben = new ArrayList<>();
            Optional<String> frei = schalteFrei(zeile.spieler(), belohnung.kosmetik(), jetzt,
                    nichtVergeben);
            return new Wochenpreis(woche, zeile.spieler(), zeile.zeitMs(), belohnung.mark(),
                    frei, nichtVergeben);
        }));
    }

    /** Dieselbe Regel wie im {@link Fundbuch}: nur Spielerkosmetik, nur freischalten. */
    private Optional<String> schalteFrei(UUID spieler, Optional<String> schluessel,
                                         Instant jetzt, List<String> nichtVergeben) {
        if (schluessel.isEmpty()) {
            return Optional.empty();
        }
        Optional<Kosmetikposten> posten = kosmetikwerte.get().posten(schluessel.get());
        if (posten.isEmpty()
                || posten.get().art().traeger() != Kosmetikart.Traeger.SPIELER) {
            nichtVergeben.add(schluessel.get());
            return Optional.empty();
        }
        Kosmetikposten ware = posten.get();
        boolean neu = kosmetik.erwirb(new Kosmetikstueck(spieler, ware.art(),
                ware.schluessel(), spieler, 0L, jetzt));
        return neu ? Optional.of(ware.schluessel()) : Optional.empty();
    }
}
