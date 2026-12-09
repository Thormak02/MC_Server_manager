package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Hausbuch [08.12.2026, D1]: Mieten, Sperre, Raeumung, Kuendigen, Hausschuld. */
class HausbuchTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final LocalDate TAG0 = LocalDate.of(2026, 12, 7);

    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final AtomicReference<Instant> jetzt = new AtomicReference<>(mittag(TAG0));
    private Hauswerte werte = werte(1, 1, 3);
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            haus("anker", "patrizier", 0), haus("kate", "hof", 100)),
            List.of("patrizier", "hof"), List.of()).verzeichnis();
    private Set<UUID> steuerschuldner = Set.of();

    private static Hauswerte werte(int kautionWochen, int hoechstens, int raeumung) {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        stufen.put("hof", 300L);
        return new Hauswerte(true, raeumung, kautionWochen, hoechstens, 8, stufen);
    }

    private static Haus haus(String schluessel, String stufe, int x) {
        return new Haus(schluessel, stufe, schluessel, "altfurt", List.of(),
                List.of(new Quader(x, 0, 0, x + 5, 5, 5)), null, null, 0);
    }

    private static Instant mittag(LocalDate tag) {
        return tag.atTime(12, 0).atZone(ZONE).toInstant();
    }

    private Hausbuch buch() {
        Hausbuch b = new Hausbuch(ablage, kasse, new Speicherzug(), () -> werte,
                () -> verzeichnis, jetzt::get, () -> ZONE);
        b.gibSteuersperre(new Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return steuerschuldner.contains(spieler);
            }

            @Override
            public boolean stadtGesperrt(Parzelle stadt) {
                return false;
            }
        });
        return b;
    }

    private void geld(UUID wer, long betrag) {
        kasse.gutschreiben(wer, betrag, Buchungsgrund.TAGESBONUS);
    }

    private long summe(UUID wer, Buchungsgrund grund) {
        return kasse.verlauf(wer, 100).stream().filter(b -> b.grund() == grund)
                .mapToLong(Buchung::betrag).sum();
    }

    private void tag(LocalDate t) {
        jetzt.set(mittag(t));
    }

    @Test
    @DisplayName("1 - Mieten bucht erste Woche und Kaution sofort, bezahlt bis Tag+6")
    void mietenBuchtWocheUndKaution() {
        geld(ANNA, 5_000L);
        Hausbuch b = buch();
        Hausbuch.Ergebnis angebot = b.bieteMieten(ANNA, "anker");
        assertEquals(Hausbuch.Bescheid.GUT, angebot.bescheid());
        assertEquals(2_000L, angebot.betrag());
        assertEquals(1_000L, angebot.kaution());
        Hausbuch.Ergebnis e = b.miete(ANNA, "anker", 2_000L);
        assertEquals(Hausbuch.Bescheid.GUT, e.bescheid(), e.toString());
        assertEquals(3_000L, kasse.guthaben(ANNA));
        assertEquals(-1_000L, summe(ANNA, Buchungsgrund.HAUS_MIETE));
        assertEquals(-1_000L, summe(ANNA, Buchungsgrund.HAUS_KAUTION));
        assertEquals(TAG0.plusDays(6), b.vertrag("anker").bezahltBis());
    }

    @Test
    @DisplayName("2 - Deckel 1 weist ein zweites Haus ab, Deckel 0 erlaubt es; belegt ist belegt")
    void deckelUndBelegt() {
        geld(ANNA, 10_000L);
        geld(BERT, 10_000L);
        Hausbuch b = buch();
        assertEquals(Hausbuch.Bescheid.GUT, b.miete(ANNA, "anker", 2_000L).bescheid());
        assertEquals(Hausbuch.Bescheid.HOECHSTZAHL, b.bieteMieten(ANNA, "kate").bescheid());
        assertEquals(Hausbuch.Bescheid.BELEGT, b.bieteMieten(BERT, "anker").bescheid());
        werte = werte(1, 0, 3);
        assertEquals(Hausbuch.Bescheid.GUT, b.miete(ANNA, "kate", 600L).bescheid());
        assertEquals(2, b.vertraege(ANNA).size());
    }

    @Test
    @DisplayName("3 - Ausfall sperrt, Zahlung entsperrt; der naechste Lauf bucht wieder")
    void ausfallUndZahlung() {
        geld(ANNA, 2_000L);
        Hausbuch b = buch();
        b.miete(ANNA, "anker", 2_000L);
        List<Hausbuch.Posten> p = b.laufe(TAG0.plusDays(7));
        assertEquals(Hausbuch.Ausgang.GESPERRT, p.get(0).ausgang());
        assertTrue(b.vertrag("anker").gesperrt());
        assertEquals(1_000L, b.schuld(ANNA));
        geld(ANNA, 1_000L);
        Hausbuch.Ergebnis z = b.zahle(ANNA);
        assertEquals(Hausbuch.Bescheid.GUT, z.bescheid());
        assertFalse(b.vertrag("anker").gesperrt());
        assertEquals(0L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("4 - Nach 3 Wochen Sperre geraeumt: Kaution verrechnet, Rest wird Hausschuld")
    void raeumungVerrechnetKaution() {
        geld(ANNA, 2_000L);
        Hausbuch b = buch();
        b.miete(ANNA, "anker", 2_000L);
        b.laufe(TAG0.plusDays(7));
        b.laufe(TAG0.plusDays(14));
        b.laufe(TAG0.plusDays(21));
        assertEquals(3, b.vertrag("anker").ausfaelle());
        List<Hausbuch.Posten> p = b.laufe(TAG0.plusDays(28));
        assertEquals(Hausbuch.Ausgang.GERAEUMT, p.get(0).ausgang());
        assertNull(b.vertrag("anker"));
        // Schuld 3 000, Kaution 1 000 - bleiben 2 000 als Hausschuld.
        assertEquals(2_000L, ablage.hausschuld(ANNA));
        assertEquals(0L, summe(ANNA, Buchungsgrund.HAUS_KAUTION_ZURUECK));
    }

    @Test
    @DisplayName("5 - Raeumung mit grosser Kaution: der Ueberschuss geht zurueck, keine Schuld")
    void raeumungUeberschuss() {
        werte = werte(3, 1, 1);
        geld(ANNA, 4_000L);
        Hausbuch b = buch();
        b.miete(ANNA, "anker", 4_000L);
        b.laufe(TAG0.plusDays(7));
        assertEquals(Hausbuch.Ausgang.GERAEUMT, b.laufe(TAG0.plusDays(14)).get(0).ausgang());
        assertEquals(0L, ablage.hausschuld(ANNA));
        assertEquals(2_000L, summe(ANNA, Buchungsgrund.HAUS_KAUTION_ZURUECK));
    }

    @Test
    @DisplayName("6 - Schranke 0 heisst nie raeumen: der Lauf sperrt nur weiter und wirft nicht")
    void schrankeNullRaeumtNie() {
        werte = werte(1, 1, 0);
        geld(ANNA, 2_000L);
        Hausbuch b = buch();
        b.miete(ANNA, "anker", 2_000L);
        for (int w = 1; w <= 5; w++) {
            assertEquals(Hausbuch.Ausgang.GESPERRT,
                    b.laufe(TAG0.plusDays(7L * w)).get(0).ausgang());
        }
        assertEquals(5, b.vertrag("anker").ausfaelle());
    }

    @Test
    @DisplayName("7 - Hausschuld sperrt jede Neumiete, die Nachzahlung hebt die Sperre auf")
    void hausschuldSperrt() {
        ablage.mehreHausschuld(ANNA, 500L, jetzt.get());
        geld(ANNA, 3_000L);
        Hausbuch b = buch();
        assertEquals(Hausbuch.Bescheid.GESPERRT, b.bieteMieten(ANNA, "kate").bescheid());
        assertEquals(Hausbuch.Bescheid.GUT, b.zahle(ANNA).bescheid());
        assertEquals(-500L, summe(ANNA, Buchungsgrund.HAUS_MIETE));
        assertEquals(Hausbuch.Bescheid.GUT, b.bieteMieten(ANNA, "kate").bescheid());
    }

    @Test
    @DisplayName("8 - Kuendigen endet mit der bezahlten Woche, dann kommt die Kaution zurueck")
    void kuendigen() {
        geld(ANNA, 2_000L);
        Hausbuch b = buch();
        Hausvertrag v = b.miete(ANNA, "anker", 2_000L).vertrag();
        assertEquals(Hausbuch.Bescheid.GUT, b.bieteKuendigen(ANNA, "anker").bescheid());
        assertEquals(Hausbuch.Bescheid.NEUES_ANGEBOT,
                b.kuendige(ANNA, "anker", v.gemietetAm().plusSeconds(1)).bescheid());
        assertEquals(Hausbuch.Bescheid.GUT,
                b.kuendige(ANNA, "anker", v.gemietetAm()).bescheid());
        assertTrue(b.laufe(TAG0.plusDays(6)).isEmpty(), "die bezahlte Woche laeuft noch");
        assertTrue(b.vertrag("anker").gekuendigt());
        assertEquals(Hausbuch.Ausgang.BEENDET, b.laufe(TAG0.plusDays(7)).get(0).ausgang());
        assertNull(b.vertrag("anker"));
        assertEquals(1_000L, summe(ANNA, Buchungsgrund.HAUS_KAUTION_ZURUECK));
        assertEquals(-1_000L, summe(ANNA, Buchungsgrund.HAUS_MIETE), "keine zweite Woche");
    }

    @Test
    @DisplayName("9 - Gesperrtes Haus kuendigt nicht; Team-Raeumung: Kaution verfaellt")
    void teamRaeumung() {
        geld(ANNA, 2_000L);
        Hausbuch b = buch();
        b.miete(ANNA, "anker", 2_000L);
        b.laufe(TAG0.plusDays(7));
        assertEquals(Hausbuch.Bescheid.GESPERRT, b.bieteKuendigen(ANNA, "anker").bescheid());
        assertEquals(Hausbuch.Bescheid.GUT, b.raeume("anker", "Regelverstoss").bescheid());
        assertNull(b.vertrag("anker"));
        assertEquals(0L, summe(ANNA, Buchungsgrund.HAUS_KAUTION_ZURUECK));
        assertEquals(1_000L, ablage.hausschuld(ANNA), "offene Miete bleibt");
        assertEquals(Hausbuch.Bescheid.KEIN_VERTRAG, b.raeume("anker", "x").bescheid());
    }

    @Test
    @DisplayName("10 - Bestandsschutz: eine neue Miete trifft nur neue Vertraege")
    void bestandsschutz() {
        geld(ANNA, 10_000L);
        Hausbuch b = buch();
        b.miete(ANNA, "anker", 2_000L);
        Map<String, Long> teurer = new LinkedHashMap<>();
        teurer.put("patrizier", 4_000L);
        teurer.put("hof", 300L);
        werte = new Hauswerte(true, 3, 1, 1, 8, teurer);
        assertEquals(Hausbuch.Ausgang.BEZAHLT, b.laufe(TAG0.plusDays(7)).get(0).ausgang());
        assertEquals(-2_000L, summe(ANNA, Buchungsgrund.HAUS_MIETE));
        assertEquals(1_000L, b.vertrag("anker").miete());
    }

    @Test
    @DisplayName("11 - Steuerschuld sperrt das Mieten, nicht das Zahlen")
    void steuerschuld() {
        geld(ANNA, 2_000L);
        Hausbuch b = buch();
        b.miete(ANNA, "anker", 2_000L);
        b.laufe(TAG0.plusDays(7));
        steuerschuldner = Set.of(ANNA);
        werte = werte(1, 0, 3);
        assertEquals(Hausbuch.Bescheid.STEUERSCHULD, b.bieteMieten(ANNA, "kate").bescheid());
        geld(ANNA, 1_000L);
        assertEquals(Hausbuch.Bescheid.GUT, b.zahle(ANNA).bescheid());
    }

    @Test
    @DisplayName("12 - Bestaetigen mit geaenderter Miete oder Kaution: neues Angebot, nichts gebucht")
    void neuesAngebot() {
        geld(ANNA, 10_000L);
        Hausbuch b = buch();
        long alt = b.bieteMieten(ANNA, "anker").betrag();
        werte = werte(2, 1, 3);
        Hausbuch.Ergebnis e = b.miete(ANNA, "anker", alt);
        assertEquals(Hausbuch.Bescheid.NEUES_ANGEBOT, e.bescheid());
        assertEquals(3_000L, e.betrag());
        assertEquals(10_000L, kasse.guthaben(ANNA));
        assertNull(b.vertrag("anker"));
    }

    @Test
    @DisplayName("13 - Verzeichnis: unbekannte Stufe, Ueberlapp mit Haus oder Laden verwirft")
    void verzeichnis() {
        Hausverzeichnis.Ergebnis e = Hausverzeichnis.pruefe(List.of(
                haus("a", "patrizier", 0), haus("b", "hof", 3), haus("c", "fremd", 50),
                haus("d", "hof", 100), haus("e", "hof", 200)),
                List.of("patrizier", "hof"),
                List.of(new Ladeneinheit("laden", new Quader(202, 0, 0, 210, 3, 3), 205, 1, 1)));
        assertEquals(List.of("d"), e.verzeichnis().alle().stream().map(Haus::schluessel)
                .toList());
        assertEquals(3, e.klagen().size(), e.klagen().toString());
        assertTrue(e.klagen().get(0).contains("fremd"));
    }

    @Test
    @DisplayName("14 - Ohne Kaution (0 Wochen) kostet Mieten nur die erste Woche")
    void ohneKaution() {
        werte = werte(0, 1, 3);
        geld(ANNA, 1_000L);
        Hausbuch b = buch();
        assertEquals(Hausbuch.Bescheid.GUT, b.miete(ANNA, "anker", 1_000L).bescheid());
        assertEquals(0L, summe(ANNA, Buchungsgrund.HAUS_KAUTION));
    }

    private static final UUID CARL = UUID.fromString("00000000-0000-0000-0000-00000000000c");
    private static final UUID DORA = UUID.fromString("00000000-0000-0000-0000-00000000000d");

    private Hauswerte mitGaesten(int deckel) {
        return new Hauswerte(true, 3, 1, 1, deckel, werte.stufen());
    }

    @Test
    @DisplayName("15 - Gaeste [B2]: nur der Mieter, Deckel, doppelt, selbst, entfernen")
    void gaeste() {
        geld(ANNA, 10_000L);
        Hausbuch b = buch();
        assertEquals(Hausbuch.Bescheid.KEIN_VERTRAG, b.ladeEin(ANNA, "anker", BERT).bescheid());
        assertEquals(Hausbuch.Bescheid.GUT, b.miete(ANNA, "anker", 2_000L).bescheid());
        werte = mitGaesten(2);
        assertEquals(Hausbuch.Bescheid.KEIN_VERTRAG, b.ladeEin(BERT, "anker", CARL).bescheid());
        assertEquals(Hausbuch.Bescheid.SELBST, b.ladeEin(ANNA, "anker", ANNA).bescheid());
        assertEquals(Hausbuch.Bescheid.GUT, b.ladeEin(ANNA, "anker", BERT).bescheid());
        assertEquals(Hausbuch.Bescheid.SCHON_GAST, b.ladeEin(ANNA, "anker", BERT).bescheid());
        assertEquals(Hausbuch.Bescheid.GUT, b.ladeEin(ANNA, "anker", CARL).bescheid());
        Hausbuch.Ergebnis voll = b.ladeEin(ANNA, "anker", DORA);
        assertEquals(Hausbuch.Bescheid.HOECHSTZAHL, voll.bescheid());
        assertEquals(2L, voll.betrag());
        assertEquals(List.of(BERT, CARL), b.gaeste("anker"));
        assertEquals(Hausbuch.Bescheid.KEIN_GAST, b.entferneGast(ANNA, "anker", DORA).bescheid());
        assertEquals(Hausbuch.Bescheid.KEIN_VERTRAG,
                b.entferneGast(BERT, "anker", CARL).bescheid());
        assertEquals(Hausbuch.Bescheid.GUT, b.entferneGast(ANNA, "anker", CARL).bescheid());
        assertEquals(List.of(BERT), b.gaeste("anker"));
    }

    @Test
    @DisplayName("16 - Gaeste [B2]: Deckel 0 = keiner; gesperrt nimmt keinen auf; Vertragsende nimmt sie mit")
    void gaesteDeckelNullSperreEnde() {
        geld(ANNA, 2_000L);
        Hausbuch b = buch();
        assertEquals(Hausbuch.Bescheid.GUT, b.miete(ANNA, "anker", 2_000L).bescheid());
        werte = mitGaesten(1);
        assertEquals(Hausbuch.Bescheid.GUT, b.ladeEin(ANNA, "anker", BERT).bescheid());
        assertEquals(Hausbuch.Bescheid.HOECHSTZAHL, b.ladeEin(ANNA, "anker", CARL).bescheid());
        werte = mitGaesten(0);
        assertEquals(Hausbuch.Bescheid.GUT, b.ladeEin(ANNA, "anker", CARL).bescheid());
        tag(TAG0.plusDays(7));
        b.laufe(TAG0.plusDays(7));
        assertTrue(b.vertrag("anker").gesperrt());
        assertEquals(Hausbuch.Bescheid.GESPERRT, b.ladeEin(ANNA, "anker", DORA).bescheid());
        assertEquals(Hausbuch.Bescheid.GUT, b.raeume("anker", "Probe").bescheid());
        assertEquals(List.of(), b.gaeste("anker"));
    }

    @Test
    @DisplayName("17 - Steuerschuld sperrt das Weiterzahlen im Wochenlauf wie ein Ausfall; Nachzahlen bleibt [Merge 3]")
    void steuerschuldSperrtWeiterzahlen() {
        geld(ANNA, 5_000L);
        geld(BERT, 5_000L);
        werte = werte(1, 0, 3);
        Hausbuch b = buch();
        assertEquals(Hausbuch.Bescheid.GUT, b.miete(ANNA, "anker", 2_000L).bescheid());
        assertEquals(Hausbuch.Bescheid.GUT, b.miete(BERT, "kate", 600L).bescheid());
        // Nur bundkaufGesperrt ist wahr - ein Buch, das gesperrt() fragte, fiele hier auf.
        b.gibSteuersperre(new NurBundkaufGesperrt(ANNA));
        List<Hausbuch.Posten> p = b.laufe(TAG0.plusDays(7));
        assertEquals(2, p.size(), p.toString());
        Hausbuch.Posten anna = p.stream().filter(x -> x.vertrag().mieter().equals(ANNA))
                .findFirst().orElseThrow();
        Hausbuch.Posten bert = p.stream().filter(x -> x.vertrag().mieter().equals(BERT))
                .findFirst().orElseThrow();
        assertEquals(Hausbuch.Ausgang.GESPERRT, anna.ausgang());
        assertEquals(Hausbuch.GRUND_STEUERSCHULD, anna.grund());
        assertEquals(3_000L, kasse.guthaben(ANNA), "trotz Guthaben nichts abgebucht");
        assertEquals(-1_000L, summe(ANNA, Buchungsgrund.HAUS_MIETE));
        assertTrue(b.vertrag("anker").gesperrt());
        assertEquals(1, b.vertrag("anker").ausfaelle());
        // Zwilling ohne Sperre im selben Lauf: zahlt weiter.
        assertEquals(Hausbuch.Ausgang.BEZAHLT, bert.ausgang());
        assertEquals("", bert.grund());
        assertEquals(-600L, summe(BERT, Buchungsgrund.HAUS_MIETE));
        // Nachzahlen fragt die Sperre nicht.
        assertEquals(Hausbuch.Bescheid.GUT, b.zahle(ANNA).bescheid());
        assertFalse(b.vertrag("anker").gesperrt());
        assertEquals(2_000L, kasse.guthaben(ANNA));
    }
}
