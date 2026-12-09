package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Bankfachbuch [07.12.2026, C3]: Miete, Sperre, Raeumung, Kuendigen. */
class BankfachbuchTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final LocalDate TAG0 = LocalDate.of(2026, 12, 7);

    private final SpeicherBankfaecher ablage = new SpeicherBankfaecher();
    private final SpeicherAbholfach abholfach = new SpeicherAbholfach();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final AtomicReference<Instant> jetzt = new AtomicReference<>(mittag(TAG0));
    private Bankfachwerte werte = new Bankfachwerte(true, Map.of(
            "klein", new Bankfachwerte.Groesse(3, 1_500L),
            "gross", new Bankfachwerte.Groesse(6, 4_000L)), 0, 3, 0);

    private static Instant mittag(LocalDate tag) {
        return tag.atTime(12, 0).atZone(ZONE).toInstant();
    }

    private Bankfachbuch buch(Zug zug) {
        return new Bankfachbuch(ablage, abholfach, kasse, zug, () -> werte, jetzt::get,
                () -> ZONE);
    }

    private Bankfachbuch buch() {
        return buch(new Speicherzug());
    }

    private void geld(long betrag) {
        kasse.gutschreiben(ANNA, betrag, Buchungsgrund.TAGESBONUS);
    }

    /** Die Mietbuchungen - als Betraege, in der Reihenfolge des Buchs. */
    private List<Long> mieten() {
        return kasse.verlauf(ANNA, 100).stream()
                .filter(b -> b.grund() == Buchungsgrund.BANKFACH_MIETE)
                .sorted(java.util.Comparator.comparingLong(Buchung::id))
                .map(Buchung::betrag).toList();
    }

    private Bankfach fach(int nr) {
        return ablage.vonSpieler(ANNA).stream().filter(f -> f.nr() == nr).findFirst()
                .orElseThrow();
    }

    private void tag(LocalDate t) {
        jetzt.set(mittag(t));
    }

    private Bankfach gemietet(Bankfachbuch b, String groesse, long preis) {
        Bankfachbuch.Ergebnis e = b.miete(ANNA, groesse, preis);
        assertEquals(Bankfachbuch.Bescheid.GUT, e.bescheid(), e.toString());
        return e.fach();
    }

    @Test
    @DisplayName("1 - Mieten bucht die erste Woche sofort, Nummer 1 und 2, bezahlt bis Tag+6")
    void mietenBuchtErsteWoche() {
        geld(10_000L);
        Bankfachbuch b = buch();
        Bankfach k = gemietet(b, "klein", 1_500L);
        Bankfach g = gemietet(b, "gross", 4_000L);
        assertEquals(1, k.nr());
        assertEquals(2, g.nr());
        assertEquals(27, k.plaetze());
        assertEquals(54, g.plaetze());
        assertEquals(TAG0.plusDays(6), k.bezahltBis());
        assertEquals(List.of(-1_500L, -4_000L), mieten());
        assertEquals(4_500L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("2 - Zu wenig Geld beim Mieten: kein Fach, keine Buchung")
    void zuWenigBeimMieten() {
        geld(1_499L);
        Bankfachbuch.Ergebnis e = buch().miete(ANNA, "klein", 1_500L);
        assertEquals(Bankfachbuch.Bescheid.ZU_WENIG_GELD, e.bescheid());
        assertTrue(ablage.vonSpieler(ANNA).isEmpty());
        assertEquals(List.of(), mieten());
        assertEquals(1_499L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("3 - Geaenderter Preis: neues Angebot statt Buchung; Bestandsschutz der Miete")
    void neuesAngebotUndBestandsschutz() {
        geld(20_000L);
        Bankfachbuch b = buch();
        gemietet(b, "klein", 1_500L);
        werte = new Bankfachwerte(true, Map.of("klein", new Bankfachwerte.Groesse(3, 2_000L)),
                0, 3);
        Bankfachbuch.Ergebnis e = b.miete(ANNA, "klein", 1_500L);
        assertEquals(Bankfachbuch.Bescheid.NEUES_ANGEBOT, e.bescheid());
        assertEquals(2_000L, e.betrag());
        assertEquals(1, ablage.vonSpieler(ANNA).size());
        tag(TAG0.plusDays(7));
        b.laufe(TAG0.plusDays(7));
        assertEquals(List.of(-1_500L, -1_500L), mieten(), "das Fach traegt seine Miete");
    }

    @Test
    @DisplayName("4 - Hoechstzahl je Spieler; 0 heisst kein Deckel")
    void hoechstzahl() {
        geld(100_000L);
        werte = new Bankfachwerte(true, werte.groessen(), 1, 3);
        Bankfachbuch b = buch();
        gemietet(b, "klein", 1_500L);
        assertEquals(Bankfachbuch.Bescheid.HOECHSTZAHL, b.miete(ANNA, "klein", 1_500L)
                .bescheid());
        assertEquals(1, ablage.vonSpieler(ANNA).size());
        werte = new Bankfachwerte(true, werte.groessen(), 0, 3);
        gemietet(b, "klein", 1_500L);
        gemietet(b, "gross", 4_000L);
        assertEquals(3, b.faecher(ANNA).size());
        werte = new Bankfachwerte(false, werte.groessen(), 0, 3);
        assertEquals(Bankfachbuch.Bescheid.AUS, b.miete(ANNA, "klein", 1_500L).bescheid());
        werte = new Bankfachwerte(true, werte.groessen(), 0, 3);
        assertEquals(Bankfachbuch.Bescheid.UNBEKANNTE_GROESSE,
                buch().bieteMieten(ANNA, "riesig").bescheid());
    }

    @Test
    @DisplayName("5 - Miete genau einmal je Woche: Tage davor nichts, zweiter Lauf und Neustart nichts")
    void genauEinmalJeWoche() {
        geld(10_000L);
        Bankfachbuch b = buch();
        gemietet(b, "klein", 1_500L);
        for (int t = 1; t <= 6; t++) {
            tag(TAG0.plusDays(t));
            assertTrue(b.imTakt().isEmpty(), "Tag " + t);
        }
        tag(TAG0.plusDays(7));
        List<Bankfachbuch.Posten> p = b.imTakt();
        assertEquals(1, p.size());
        assertEquals(Bankfachbuch.Ausgang.BEZAHLT, p.get(0).ausgang());
        assertTrue(b.imTakt().isEmpty(), "zweiter Takt am selben Tag");
        assertTrue(buch().imTakt().isEmpty(), "Neustart: neues Buch, derselbe Tag");
        assertTrue(buch().laufe(TAG0.plusDays(7)).isEmpty(), "Lauf ohne Merker");
        assertEquals(List.of(-1_500L, -1_500L), mieten());
        assertEquals(TAG0.plusDays(13), fach(1).bezahltBis());
    }

    @Test
    @DisplayName("6 - Drei Wochen aus: EINE Buchung beim Nachholen, die neue Woche ab heute")
    void nachholenOhneNachforderung() {
        geld(10_000L);
        Bankfachbuch b = buch();
        gemietet(b, "klein", 1_500L);
        LocalDate spaet = TAG0.plusDays(25);
        tag(spaet);
        b.imTakt();
        b.imTakt();
        assertTrue(buch().imTakt().isEmpty());
        assertEquals(List.of(-1_500L, -1_500L), mieten());
        assertEquals(spaet.plusDays(6), fach(1).bezahltBis());
        assertFalse(fach(1).gesperrt());
    }

    @Test
    @DisplayName("7 - Zu wenig Geld im Lauf: sofort gesperrt, Schuld; kein Mieten, kein Kuendigen")
    void sperre() {
        geld(1_500L);
        Bankfachbuch b = buch();
        gemietet(b, "klein", 1_500L);
        geld(1_000L);
        tag(TAG0.plusDays(7));
        List<Bankfachbuch.Posten> p = b.imTakt();
        assertEquals(Bankfachbuch.Ausgang.GESPERRT, p.get(0).ausgang());
        Bankfach f = fach(1);
        assertTrue(f.gesperrt());
        assertEquals(1_500L, f.schuld());
        assertEquals(1_500L, b.schuld(ANNA));
        assertEquals(List.of(-1_500L), mieten(), "nichts gebucht");
        assertEquals(1_000L, kasse.guthaben(ANNA));
        geld(100_000L);
        assertEquals(Bankfachbuch.Bescheid.GESPERRT, b.miete(ANNA, "klein", 1_500L)
                .bescheid());
        assertEquals(Bankfachbuch.Bescheid.GESPERRT, b.kuendige(ANNA, 1, fach(1).id())
                .bescheid());
        assertTrue(fach(1).aktiv());
    }

    @Test
    @DisplayName("8 - Nachzahlen entsperrt und setzt die Ausfaelle auf 0; zu wenig: nichts")
    void nachzahlen() {
        geld(1_500L);
        Bankfachbuch b = buch();
        gemietet(b, "klein", 1_500L);
        assertEquals(Bankfachbuch.Bescheid.NICHTS_OFFEN, b.zahle(ANNA).bescheid());
        tag(TAG0.plusDays(7));
        b.imTakt();
        geld(1_499L);
        Bankfachbuch.Ergebnis knapp = b.zahle(ANNA);
        assertEquals(Bankfachbuch.Bescheid.ZU_WENIG_GELD, knapp.bescheid());
        assertEquals(1_500L, knapp.rest());
        assertTrue(fach(1).gesperrt());
        geld(1L);
        Bankfachbuch.Ergebnis e = b.zahle(ANNA);
        assertEquals(Bankfachbuch.Bescheid.GUT, e.bescheid());
        assertEquals(1_500L, e.betrag());
        assertFalse(fach(1).gesperrt());
        assertEquals(0, fach(1).ausfaelle());
        assertEquals(TAG0.plusDays(13), fach(1).bezahltBis(), "die gezahlte Woche bleibt");
        assertEquals(List.of(-1_500L, -1_500L), mieten());
        assertEquals(0L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("8b - Steuerschuld sperrt Mieten UND den Lauf (wie Zahlungsausfall), NICHT das Nachzahlen [E3, F4]")
    void steuerschuldSperrtMietenUndLauf() {
        geld(1_500L);
        Bankfachbuch b = buch();
        gemietet(b, "klein", 1_500L);
        b.gibSteuersperre(new NurBundkaufGesperrt(ANNA));
        geld(10_000L);
        assertEquals(Bankfachbuch.Bescheid.STEUERSCHULD, b.bieteMieten(ANNA, "klein").bescheid());
        assertEquals(Bankfachbuch.Bescheid.STEUERSCHULD, b.miete(ANNA, "klein", 1_500L).bescheid());
        assertEquals(1, ablage.vonSpieler(ANNA).size(), "kein zweites Fach");
        tag(TAG0.plusDays(7));
        List<Bankfachbuch.Posten> lauf = b.imTakt();
        assertEquals(Bankfachbuch.Ausgang.GESPERRT, lauf.get(0).ausgang(), "Geld reicht, gesperrt");
        assertEquals(Bankfachbuch.GRUND_STEUERSCHULD, lauf.get(0).grund());
        assertEquals(List.of(-1_500L), mieten(), "der Lauf bucht NICHT");
        assertTrue(fach(1).gesperrt());
        assertEquals(1_500L, fach(1).schuld());
        // Nachzahlen der aufgelaufenen Schuld bleibt erlaubt - auch unter der Sperre.
        assertEquals(Bankfachbuch.Bescheid.GUT, b.zahle(ANNA).bescheid());
        assertEquals(List.of(-1_500L, -1_500L), mieten());
        assertFalse(fach(1).gesperrt());
    }

    @Test
    @DisplayName("8b2 - Steuerschuld im Lauf: Raeumung nach der Frist wie bei fehlendem Geld [F4]")
    void steuerschuldRaeumtNachFrist() {
        geld(10_000L);
        Bankfachbuch b = buch();
        gemietet(b, "klein", 1_500L);
        b.gibSteuersperre(new NurBundkaufGesperrt(ANNA));
        LocalDate x = TAG0.plusDays(7);
        for (int w = 0; w < 3; w++) {
            tag(x.plusDays(7L * w));
            assertEquals(Bankfachbuch.Ausgang.GESPERRT, b.imTakt().get(0).ausgang());
        }
        tag(x.plusDays(21));
        assertEquals(Bankfachbuch.Ausgang.GERAEUMT, b.imTakt().get(0).ausgang());
        assertEquals(List.of(-1_500L), mieten(), "nur die erste Woche beim Mieten");
        assertEquals(4_500L, b.schuld(ANNA), "die Schuld bleibt als Restschuld");
    }

    @Test
    @DisplayName("8c - Mindestlaufzeit: 7 Tage minus 1 Sekunde abgesagt, genau 7 Tage kuendbar [E1]")
    void mindestlaufzeit() {
        werte = new Bankfachwerte(true, werte.groessen(), 0, 3, 7);
        geld(1_500L);
        Bankfachbuch b = buch();
        Bankfach f = gemietet(b, "klein", 1_500L);
        Instant ab = f.gemietetAm().plus(java.time.Duration.ofDays(7));
        jetzt.set(ab.minusSeconds(1));
        Bankfachbuch.Ergebnis frueh = b.kuendige(ANNA, 1, f.id());
        assertEquals(Bankfachbuch.Bescheid.ZU_FRUEH, frueh.bescheid());
        assertEquals(1L, frueh.rest(), "eine Sekunde ist ein angefangener Tag");
        assertEquals(1, ablage.vonSpieler(ANNA).size());
        jetzt.set(f.gemietetAm());
        assertEquals(7L, b.bieteKuendigen(ANNA, 1).rest());
        jetzt.set(ab);
        assertEquals(Bankfachbuch.Bescheid.GUT, b.kuendige(ANNA, 1, f.id()).bescheid());
    }

    @Test
    @DisplayName("8d - Bankfach-Ware ist am Herkunftswort erkennbar - Kuendigen und Raeumen [E1]")
    void ausBankfach() {
        Abholgut gut = new Abholgut("1x Stein", "x");
        assertTrue(Bankfachbuch.ausBankfach(new Abholstueck(1L, ANNA, "Bankfach 2", Instant.EPOCH,
                gut)));
        assertFalse(Bankfachbuch.ausBankfach(new Abholstueck(1L, ANNA, "Laden halle-1",
                Instant.EPOCH, gut)));
        assertFalse(Bankfachbuch.ausBankfach(new Abholstueck(1L, ANNA, "Bankfaecher", Instant.EPOCH,
                gut)));
    }

    @Test
    @DisplayName("9 - Raeumung nach 3 Wochen Sperre (X+21, nicht X+14), genau einmal, nichts verloren")
    void raeumung() {
        geld(1_500L);
        Bankfachbuch b = buch();
        Bankfach f = gemietet(b, "klein", 1_500L);
        ablage.setzeInhalt(f.id(), Bankfachinhalt.text(Map.of(
                0, new Abholgut("64x Eichenholz: fein", "AAA"),
                26, new Abholgut("1x Diamantschwert", "BBB"))));
        LocalDate x = TAG0.plusDays(7);
        tag(x);
        assertEquals(Bankfachbuch.Ausgang.GESPERRT, b.imTakt().get(0).ausgang());
        tag(x.plusDays(7));
        assertEquals(Bankfachbuch.Ausgang.GESPERRT, b.imTakt().get(0).ausgang());
        tag(x.plusDays(14));
        assertEquals(Bankfachbuch.Ausgang.GESPERRT, b.imTakt().get(0).ausgang());
        assertEquals(3, fach(1).ausfaelle());
        assertEquals(4_500L, fach(1).schuld());
        assertTrue(abholfach.fuerSpieler(ANNA).isEmpty(), "an X+14 noch nicht");
        tag(x.plusDays(21));
        List<Bankfachbuch.Posten> p = b.imTakt();
        assertEquals(Bankfachbuch.Ausgang.GERAEUMT, p.get(0).ausgang());
        List<Abholstueck> im = abholfach.fuerSpieler(ANNA);
        assertEquals(2, im.size());
        assertEquals("64x Eichenholz: fein", im.get(0).beschriftung());
        assertEquals("AAA", im.get(0).inhalt());
        assertEquals("BBB", im.get(1).inhalt());
        assertEquals("Bankfach 1", im.get(0).herkunft());
        assertTrue(b.faecher(ANNA).isEmpty());
        assertEquals(1, b.geraeumte(ANNA).size());
        // Genau einmal: weitere Laeufe, auch nach Neustart, legen nichts nach.
        tag(x.plusDays(28));
        assertTrue(b.imTakt().isEmpty());
        assertTrue(buch().laufe(x.plusDays(40)).isEmpty());
        assertEquals(2, abholfach.fuerSpieler(ANNA).size());
        assertEquals(List.of(-1_500L), mieten(), "die Schuld wird nicht gebucht");
        // Die Schuld BLEIBT (Nachentscheidung 07.12.2026) - genau einmal, auch nach den
        // weiteren Laeufen oben - und sperrt das Mieten, bis sie bezahlt ist.
        assertEquals(4_500L, ablage.restschuld(ANNA));
        assertEquals(4_500L, b.schuld(ANNA));
        geld(1_500L);
        Bankfachbuch.Ergebnis sperre = b.miete(ANNA, "klein", 1_500L);
        assertEquals(Bankfachbuch.Bescheid.GESPERRT, sperre.bescheid());
        assertEquals(4_500L, sperre.betrag());
        assertEquals(Bankfachbuch.Bescheid.ZU_WENIG_GELD, b.zahle(ANNA).bescheid());
        assertEquals(4_500L, ablage.restschuld(ANNA), "zu wenig Geld: die Schuld bleibt");
        geld(4_500L);
        Bankfachbuch.Ergebnis bezahlt = b.zahle(ANNA);
        assertEquals(Bankfachbuch.Bescheid.GUT, bezahlt.bescheid());
        assertEquals(4_500L, bezahlt.betrag());
        assertEquals(0L, ablage.restschuld(ANNA));
        assertEquals(Bankfachbuch.Bescheid.NICHTS_OFFEN, b.zahle(ANNA).bescheid());
        assertEquals(List.of(-1_500L, -4_500L), mieten());
        // Die Nummer bleibt belegt, bis die Nachricht da war.
        assertEquals(2, gemietet(b, "klein", 1_500L).nr());
        assertTrue(b.vergiss(b.geraeumte(ANNA).get(0)));
        assertTrue(b.geraeumte(ANNA).isEmpty());
    }

    @Test
    @DisplayName("10 - raeumung-nach-wochen 0: nie raeumen, nur sperren")
    void nieRaeumen() {
        werte = new Bankfachwerte(true, werte.groessen(), 0, 0);
        geld(1_500L);
        Bankfachbuch b = buch();
        gemietet(b, "klein", 1_500L);
        for (int w = 1; w <= 10; w++) {
            tag(TAG0.plusDays(7L * w));
            assertEquals(Bankfachbuch.Ausgang.GESPERRT, b.imTakt().get(0).ausgang());
        }
        assertEquals(10, fach(1).ausfaelle());
        assertTrue(fach(1).aktiv());
    }

    @Test
    @DisplayName("11 - Unlesbarer Inhalt: keine Raeumung, eigener Ausgang, nichts verworfen, eine Klage je Tag")
    void unlesbar() {
        geld(1_500L);
        Bankfachbuch b = buch();
        Bankfach f = gemietet(b, "klein", 1_500L);
        ablage.setzeInhalt(f.id(), "kaputt");
        for (int w = 1; w <= 3; w++) {
            tag(TAG0.plusDays(7L * w));
            b.imTakt();
        }
        tag(TAG0.plusDays(28));
        assertEquals(Bankfachbuch.Ausgang.UNLESBAR, b.imTakt().get(0).ausgang());
        assertTrue(fach(1).aktiv());
        assertEquals("kaputt", fach(1).inhalt());
        assertTrue(abholfach.fuerSpieler(ANNA).isEmpty());
        // Der Tag gilt als gelaufen: kein zweiter Lauf in derselben Minute oder Stunde ...
        jetzt.set(mittag(TAG0.plusDays(28)).plusSeconds(60));
        assertTrue(b.imTakt().isEmpty(), "einmal je Tag, nicht je Takt");
        // ... und am naechsten Tag dieselbe Klage wieder, das Fach steht weiter.
        tag(TAG0.plusDays(29));
        assertEquals(Bankfachbuch.Ausgang.UNLESBAR, b.imTakt().get(0).ausgang());
        assertTrue(fach(1).aktiv());
        assertTrue(abholfach.fuerSpieler(ANNA).isEmpty());
    }

    @Test
    @DisplayName("11b - Gestoert (Ablage wirft) haelt den Tagesmerker weiter offen")
    void gestoertBleibtOffen() {
        geld(1_500L);
        gemietet(buch(), "klein", 1_500L);
        Bankfachablage wirft = new Bankfachablage() {
            @Override public List<Bankfach> aktive() { throw new IllegalStateException("weg"); }
            @Override public List<Bankfach> vonSpieler(UUID s) { return ablage.vonSpieler(s); }
            @Override public java.util.Optional<Bankfach> lege(Bankfach f) { return ablage.lege(f); }
            @Override public boolean setzeMiete(Bankfach a, LocalDate t, int n) { return ablage.setzeMiete(a, t, n); }
            @Override public boolean raeume(Bankfach a, Instant am) { return ablage.raeume(a, am); }
            @Override public boolean loesche(Bankfach a) { return ablage.loesche(a); }
            @Override public boolean vergiss(Bankfach a) { return ablage.vergiss(a); }
            @Override public java.util.Optional<Bankfach> schreibeInhalt(Bankfach a, String i) { return ablage.schreibeInhalt(a, i); }
            @Override public long restschuld(UUID s) { return ablage.restschuld(s); }
            @Override public void mehreRestschuld(UUID s, long b) { ablage.mehreRestschuld(s, b); }
            @Override public boolean tilgeRestschuld(UUID s, long b) { return ablage.tilgeRestschuld(s, b); }
        };
        Bankfachbuch b = new Bankfachbuch(wirft, abholfach, kasse, new Speicherzug(),
                () -> werte, jetzt::get, () -> ZONE);
        tag(TAG0.plusDays(7));
        assertEquals(Bankfachbuch.Ausgang.GESTOERT, b.imTakt().get(0).ausgang());
        assertFalse(b.imTakt().isEmpty(), "nach einer echten Stoerung fragt der naechste Takt");
    }

    @Test
    @DisplayName("12b - Kuendigen bestaetigt nur das gefragte Fach: neue Nummer 1 -> neue Frage, nichts gekuendigt")
    void kuendigenNurGefragtesFach() {
        geld(3_000L);
        Bankfachbuch b = buch();
        Bankfach alt = gemietet(b, "klein", 1_500L);
        assertEquals(Bankfachbuch.Bescheid.GUT, b.kuendige(ANNA, 1, alt.id()).bescheid());
        Bankfach neu = gemietet(b, "klein", 1_500L);
        assertEquals(1, neu.nr());
        Bankfachbuch.Ergebnis e = b.kuendige(ANNA, 1, alt.id());
        assertEquals(Bankfachbuch.Bescheid.NEUES_ANGEBOT, e.bescheid());
        assertEquals(neu.id(), e.fach().id(), "die neue Frage nennt das neue Fach");
        assertTrue(fach(1).aktiv(), "das neue Fach laeuft weiter");
        assertEquals(List.of(-1_500L, -1_500L), mieten(), "keine Erstattung, nichts doppelt");
        assertEquals(Bankfachbuch.Bescheid.GUT, b.kuendige(ANNA, 1, neu.id()).bescheid());
        assertTrue(b.faecher(ANNA).isEmpty());
    }

    @Test
    @DisplayName("12 - Kuendigen: Inhalt ins Abholfach, Fach weg, keine Erstattung, Nummer frei")
    void kuendigen() {
        geld(3_000L);
        Bankfachbuch b = buch();
        Bankfach f = gemietet(b, "klein", 1_500L);
        ablage.setzeInhalt(f.id(), Bankfachinhalt.text(Map.of(
                4, new Abholgut("16x Brot", "CCC"))));
        assertEquals(Bankfachbuch.Bescheid.KEIN_FACH, b.kuendige(ANNA, 2, f.id()).bescheid());
        Bankfachbuch.Ergebnis e = b.kuendige(ANNA, 1, f.id());
        assertEquals(Bankfachbuch.Bescheid.GUT, e.bescheid());
        assertEquals(1, e.stapel());
        assertEquals("CCC", abholfach.fuerSpieler(ANNA).get(0).inhalt());
        assertTrue(ablage.vonSpieler(ANNA).isEmpty());
        assertEquals(1_500L, kasse.guthaben(ANNA), "keine Erstattung");
        assertEquals(1, gemietet(b, "klein", 1_500L).nr());
    }

    @Test
    @DisplayName("13 - Ungewiss, angekommen: der naechste Lauf bucht nicht noch einmal")
    void ungewissAngekommen() {
        geld(10_000L);
        gemietet(buch(), "klein", 1_500L);
        Speicherzug echt = new Speicherzug();
        Zug ankommend = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                echt.fuehreAus(tat);
                throw new Zug.Ungewiss(new IllegalStateException("Probe"));
            }
        };
        tag(TAG0.plusDays(7));
        Bankfachbuch b = buch(ankommend);
        assertEquals(Bankfachbuch.Ausgang.UNGEWISS, b.imTakt().get(0).ausgang());
        assertTrue(buch().imTakt().isEmpty(), "die Zeile sagt: bezahlt");
        assertEquals(List.of(-1_500L, -1_500L), mieten());
    }

    @Test
    @DisplayName("14 - Ungewiss, nicht angekommen: der naechste Lauf bucht genau einmal")
    void ungewissNichtAngekommen() {
        geld(10_000L);
        gemietet(buch(), "klein", 1_500L);
        Zug verloren = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                throw new Zug.Ungewiss(new IllegalStateException("Probe"));
            }
        };
        tag(TAG0.plusDays(7));
        Bankfachbuch b = buch(verloren);
        assertEquals(Bankfachbuch.Ausgang.UNGEWISS, b.imTakt().get(0).ausgang());
        assertEquals(List.of(-1_500L), mieten());
        Bankfachbuch neu = buch();
        assertEquals(Bankfachbuch.Ausgang.BEZAHLT, neu.imTakt().get(0).ausgang());
        assertTrue(neu.imTakt().isEmpty());
        assertEquals(List.of(-1_500L, -1_500L), mieten());
        assertEquals(Bankfachbuch.Bescheid.UNGEWISS, buch(verloren).miete(ANNA, "klein",
                1_500L).bescheid());
    }

    @Test
    @DisplayName("15 - Gesperrt und wieder Geld: der naechste faellige Lauf bucht Schuld und Woche")
    void laufBuchtSchuldMit() {
        geld(1_500L);
        Bankfachbuch b = buch();
        gemietet(b, "klein", 1_500L);
        tag(TAG0.plusDays(7));
        b.imTakt();
        geld(3_000L);
        tag(TAG0.plusDays(14));
        Bankfachbuch.Posten p = b.imTakt().get(0);
        assertEquals(Bankfachbuch.Ausgang.BEZAHLT, p.ausgang());
        assertEquals(3_000L, p.betrag());
        assertFalse(fach(1).gesperrt());
        assertEquals(List.of(-1_500L, -3_000L), mieten());
    }

    @Test
    @DisplayName("16 - Inhalt als Text: hin und zurueck, Doppelpunkt in der Beschriftung, Vorzeichen")
    void inhaltText() {
        Map<Integer, Abholgut> p = Map.of(3, new Abholgut("a:b:c", "x:y"),
                0, new Abholgut("Oel", "z"));
        String t = Bankfachinhalt.text(p);
        assertEquals(p, Bankfachinhalt.lies(t));
        assertTrue(Bankfachinhalt.lies("").isEmpty());
        assertThrows(IllegalArgumentException.class, () -> Bankfachinhalt.lies("+1:T2w=:z"));
        assertThrows(IllegalArgumentException.class, () -> Bankfachinhalt.lies("1:T2w="));
        assertThrows(IllegalArgumentException.class,
                () -> Bankfachinhalt.lies("1:T2w=:z\n1:T2w=:z"));
        assertThrows(IllegalArgumentException.class, () -> Bankfachinhalt.text(
                Map.of(1, new Abholgut("x", "a\nb"))));
    }

    // --- Das Fenster [J5] ----------------------------------------------------------------

    /**
     * Ein offenes Fenster, das beim Schliessen B dazulegt - wie ein Spieler, der eben noch
     * etwas hineingelegt hat. Die Mitschrift steht VOR dem Schreiben.
     */
    private Bankfachbuch.Fachriegel fensterLegtNach(List<String> mitschrift, Abholgut b) {
        return fach -> {
            mitschrift.add("schliesse " + fach.nr());
            Bankfach jetzt = fach(fach.nr());
            java.util.Map<Integer, Abholgut> inhalt = new java.util.TreeMap<>(
                    Bankfachinhalt.lies(jetzt.inhalt()));
            inhalt.put(5, b);
            ablage.schreibeInhalt(jetzt, Bankfachinhalt.text(inhalt)).orElseThrow();
            return Bankfachbuch.Fachriegel.Antwort.GESCHLOSSEN;
        };
    }

    @Test
    @DisplayName("17 - Kuendigen bei offenem Fenster: erst schliessen, dann der FRISCHE Inhalt ins Abholfach")
    void kuendigenSchliesstFenster() {
        geld(1_500L);
        Bankfachbuch b = buch();
        Bankfach f = gemietet(b, "klein", 1_500L);
        ablage.setzeInhalt(f.id(), Bankfachinhalt.text(Map.of(0, new Abholgut("A", "AAA"))));
        List<String> mitschrift = new java.util.ArrayList<>();
        b.setzeRiegel(fensterLegtNach(mitschrift, new Abholgut("B", "BBB")));
        Bankfachbuch.Ergebnis e = b.kuendige(ANNA, 1, f.id());
        assertEquals(Bankfachbuch.Bescheid.GUT, e.bescheid(), "nicht VERALTET");
        assertEquals(List.of("schliesse 1"), mitschrift);
        assertEquals(List.of("AAA", "BBB"), abholfach.fuerSpieler(ANNA).stream()
                .map(Abholstueck::inhalt).toList());
        assertTrue(b.faecher(ANNA).isEmpty());
    }

    @Test
    @DisplayName("18 - Raeumung bei offenem Fenster: erst schliessen, frischer Inhalt, Schuld genau einmal")
    void raeumungSchliesstFenster() {
        geld(1_500L);
        Bankfachbuch b = buch();
        Bankfach f = gemietet(b, "klein", 1_500L);
        ablage.setzeInhalt(f.id(), Bankfachinhalt.text(Map.of(0, new Abholgut("A", "AAA"))));
        LocalDate x = TAG0.plusDays(7);
        for (int w = 0; w < 3; w++) {
            tag(x.plusDays(7L * w));
            assertEquals(Bankfachbuch.Ausgang.GESPERRT, b.imTakt().get(0).ausgang());
        }
        List<String> mitschrift = new java.util.ArrayList<>();
        b.setzeRiegel(fensterLegtNach(mitschrift, new Abholgut("B", "BBB")));
        tag(x.plusDays(21));
        assertEquals(Bankfachbuch.Ausgang.GERAEUMT, b.imTakt().get(0).ausgang());
        assertEquals(List.of("schliesse 1"), mitschrift);
        assertEquals(List.of("AAA", "BBB"), abholfach.fuerSpieler(ANNA).stream()
                .map(Abholstueck::inhalt).toList());
        assertEquals(4_500L, ablage.restschuld(ANNA));
    }

    @Test
    @DisplayName("19 - Sperre schliesst das Fenster vorher; Bezahlen laesst es offen")
    void sperreSchliesstFenster() {
        geld(3_000L);
        Bankfachbuch b = buch();
        gemietet(b, "klein", 1_500L);
        List<String> mitschrift = new java.util.ArrayList<>();
        b.setzeRiegel(fach -> {
            mitschrift.add("schliesse " + fach.nr());
            return Bankfachbuch.Fachriegel.Antwort.GESCHLOSSEN;
        });
        tag(TAG0.plusDays(7));
        assertEquals(Bankfachbuch.Ausgang.BEZAHLT, b.imTakt().get(0).ausgang());
        assertEquals(List.of(), mitschrift);
        tag(TAG0.plusDays(14));
        assertEquals(Bankfachbuch.Ausgang.GESPERRT, b.imTakt().get(0).ausgang());
        assertEquals(List.of("schliesse 1"), mitschrift);
    }

    /**
     * Gutachten J5: Ein Fenster, dessen Zurueckschreiben scheiterte, hinterlaesst eine
     * unsichere Zeile (Herausgenommenes kann noch drinstehen). Die Probe legt darum A in die
     * Zeile, das der Spieler "schon herausgenommen" hat - am alten Code landet A im
     * Abholfach, also doppelt.
     */
    @Test
    @DisplayName("19b - Riegel GESCHEITERT: Kuendigen UNGEWISS, Raeumung GESTOERT, nichts ins Abholfach")
    void riegelGescheitert() {
        geld(1_500L);
        Bankfachbuch b = buch();
        Bankfach f = gemietet(b, "klein", 1_500L);
        ablage.setzeInhalt(f.id(), Bankfachinhalt.text(Map.of(0, new Abholgut("A", "AAA"))));
        List<String> mitschrift = new java.util.ArrayList<>();
        b.setzeRiegel(fach -> {
            mitschrift.add("schliesse " + fach.nr());
            return Bankfachbuch.Fachriegel.Antwort.GESCHEITERT;
        });
        assertEquals(Bankfachbuch.Bescheid.UNGEWISS, b.kuendige(ANNA, 1, f.id()).bescheid());
        assertEquals(List.of("schliesse 1"), mitschrift);
        assertTrue(abholfach.fuerSpieler(ANNA).isEmpty());
        assertEquals(1, b.faecher(ANNA).size(), "das Fach steht noch");
        // Raeumung: drei Wochen gesperrt, dann scheitert der Riegel - zweimal am selben Tag.
        b.setzeRiegel(Bankfachbuch.Fachriegel.KEINER);
        LocalDate x = TAG0.plusDays(7);
        for (int w = 0; w < 3; w++) {
            tag(x.plusDays(7L * w));
            assertEquals(Bankfachbuch.Ausgang.GESPERRT, b.imTakt().get(0).ausgang());
        }
        b.setzeRiegel(fach -> {
            mitschrift.add("lauf " + fach.nr());
            return Bankfachbuch.Fachriegel.Antwort.GESCHEITERT;
        });
        tag(x.plusDays(21));
        assertEquals(Bankfachbuch.Ausgang.GESTOERT, b.imTakt().get(0).ausgang());
        assertEquals(Bankfachbuch.Ausgang.GESTOERT, b.imTakt().get(0).ausgang(),
                "derselbe Tag laeuft erneut");
        assertEquals(List.of("schliesse 1", "lauf 1", "lauf 1"), mitschrift);
        assertTrue(abholfach.fuerSpieler(ANNA).isEmpty());
        assertEquals(1, b.faecher(ANNA).size());
        // Sobald das Fenster zu ist, raeumt der naechste Lauf.
        b.setzeRiegel(fach -> Bankfachbuch.Fachriegel.Antwort.GESCHLOSSEN);
        assertEquals(Bankfachbuch.Ausgang.GERAEUMT, b.imTakt().get(0).ausgang());
        assertEquals(List.of("AAA"), abholfach.fuerSpieler(ANNA).stream()
                .map(Abholstueck::inhalt).toList());
    }

    @Test
    @DisplayName("20 - Oeffnen: nur eigenes, laufendes, offenes Fach mit lesbarem Inhalt")
    void zumOeffnen() {
        geld(1_500L);
        Bankfachbuch b = buch();
        Bankfach f = gemietet(b, "klein", 1_500L);
        assertEquals(Bankfachbuch.Bescheid.GUT, b.zumOeffnen(ANNA, 1).bescheid());
        assertEquals(Bankfachbuch.Bescheid.KEIN_FACH, b.zumOeffnen(ANNA, 2).bescheid());
        assertEquals(Bankfachbuch.Bescheid.KEIN_FACH, b.zumOeffnen(
                UUID.fromString("00000000-0000-0000-0000-00000000000b"), 1).bescheid());
        ablage.setzeInhalt(f.id(), Bankfachinhalt.text(Map.of(27, new Abholgut("x", "X"))));
        assertEquals(Bankfachbuch.Bescheid.UNLESBAR, b.zumOeffnen(ANNA, 1).bescheid(),
                "Platz hinter dem Fach");
        ablage.setzeInhalt(f.id(), "kaputt");
        assertEquals(Bankfachbuch.Bescheid.UNLESBAR, b.zumOeffnen(ANNA, 1).bescheid());
        ablage.setzeInhalt(f.id(), "");
        tag(TAG0.plusDays(7));
        b.imTakt();
        assertEquals(Bankfachbuch.Bescheid.GESPERRT, b.zumOeffnen(ANNA, 1).bescheid());
    }
}
