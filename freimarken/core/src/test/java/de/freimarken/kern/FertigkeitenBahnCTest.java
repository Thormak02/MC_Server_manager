package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Fertigkeiten im Kern [11.12.2026, C39]: Kurve, Chance, Erfahrungsberuf, Buch. */
@DisplayName("Fertigkeiten im Kern (Bahn C, C39)")
class FertigkeitenBahnCTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000003911");

    /** Eigene Zahlen - die Probe haengt nicht an der Vorgabe. */
    private static Fertigkeitswerte werte(boolean an, Fertigkeitswerte.Faehigkeit... f) {
        return new Fertigkeitswerte(an, Map.of(Taetigkeit.ABBAUEN, 2, Taetigkeit.FISCHEN, 7),
                10, 5, 20, Map.of("holzfaeller", List.of(f), "bauer", List.of()));
    }

    private static Fertigkeitswerte.Faehigkeit doppelt(boolean an, int ab, String... m) {
        return new Fertigkeitswerte.Faehigkeit(Fertigkeitsart.DOPPELTER_ERTRAG, an, ab, 100,
                50, 400, List.of(m));
    }

    @Test
    @DisplayName("39c-1 Kurve: Stufe 1 kostet basis, jede weitere zuwachs mehr; Deckel"
            + " hoechststufe")
    void kurve() {
        Fertigkeitswerte w = werte(true);
        assertEquals(0L, w.erfahrungBis(0));
        assertEquals(10L, w.erfahrungBis(1));
        assertEquals(25L, w.erfahrungBis(2));
        assertEquals(45L, w.erfahrungBis(3));
        assertEquals(0, w.stufe(9));
        assertEquals(1, w.stufe(10));
        assertEquals(1, w.stufe(24));
        assertEquals(2, w.stufe(25));
        assertEquals(20, w.stufe(Long.MAX_VALUE / 4));
    }

    @Test
    @DisplayName("39c-2 Erfahrung je Taetigkeit aus der Datei, eine fehlende gibt 0")
    void erfahrungJeTaetigkeit() {
        Fertigkeitswerte w = werte(true);
        assertEquals(2, w.erfahrungFuer(Taetigkeit.ABBAUEN));
        assertEquals(7, w.erfahrungFuer(Taetigkeit.FISCHEN));
        assertEquals(0, w.erfahrungFuer(Taetigkeit.SETZEN));
    }

    @Test
    @DisplayName("39c-3 Chance: 0 unter der Freischaltung, waechst je Stufe, Deckel hoechst")
    void chance() {
        Fertigkeitswerte.Faehigkeit f = doppelt(true, 3, "oak_log");
        assertEquals(0, f.chance(2));
        assertEquals(100, f.chance(3));
        assertEquals(150, f.chance(4));
        assertEquals(400, f.chance(9));
        assertEquals(400, f.chance(20));
    }

    @Test
    @DisplayName("39c-4 Wirkende Faehigkeit: nur eigener Beruf, Material, Taetigkeit, Stufe,"
            + " Abschalter je Faehigkeit und Hauptschalter")
    void wirkende() {
        Fertigkeitswerte w = werte(true, doppelt(true, 3, "oak_log"));
        assertTrue(w.wirkende("holzfaeller", 3, Taetigkeit.ABBAUEN, "oak_log").isPresent());
        assertTrue(w.wirkende("holzfaeller", 2, Taetigkeit.ABBAUEN, "oak_log").isEmpty());
        assertTrue(w.wirkende("bauer", 20, Taetigkeit.ABBAUEN, "oak_log").isEmpty());
        assertTrue(w.wirkende("holzfaeller", 3, Taetigkeit.ABBAUEN, "stone").isEmpty());
        assertTrue(w.wirkende("holzfaeller", 3, Taetigkeit.TOETEN, "oak_log").isEmpty());
        assertTrue(werte(true, doppelt(false, 3, "oak_log"))
                .wirkende("holzfaeller", 3, Taetigkeit.ABBAUEN, "oak_log").isEmpty());
        assertTrue(werte(false, doppelt(true, 3, "oak_log"))
                .wirkende("holzfaeller", 3, Taetigkeit.ABBAUEN, "oak_log").isEmpty());
    }

    @Test
    @DisplayName("39c-5 Naechste Freischaltung: die kleinste Stufe darueber, abgeschaltete"
            + " zaehlen nicht")
    void naechste() {
        Fertigkeitswerte w = werte(true, doppelt(true, 8, "a"), doppelt(true, 4, "b"),
                doppelt(false, 2, "c"));
        assertEquals(4, w.naechste("holzfaeller", 1).orElseThrow().abStufe());
        assertEquals(8, w.naechste("holzfaeller", 4).orElseThrow().abStufe());
        assertTrue(w.naechste("holzfaeller", 8).isEmpty());
        assertTrue(w.naechste("fremd", 0).isEmpty());
    }

    @Test
    @DisplayName("39c-6 Erfahrungsberuf: der hoechste Satz, Spezialisierung zum Grundberuf,"
            + " Gleichstand alphabetisch, ohne Satz keiner")
    void erfahrungsberuf() {
        Lohntafel t = Lohntafel.ausLoehnen(List.of(
                new Lohntafel.Lohn("bergmann", Taetigkeit.ABBAUEN, "stone", 40),
                new Lohntafel.Lohn("steinmetz", Taetigkeit.ABBAUEN, "stone", 60),
                new Lohntafel.Lohn("holzfaeller", Taetigkeit.ABBAUEN, "oak_log", 50),
                new Lohntafel.Lohn("zimmermann", Taetigkeit.ABBAUEN, "oak_log", 50)));
        java.util.function.Function<String, String> grund =
                b -> Map.of("steinmetz", "bergmann", "zimmermann", "holzfaeller")
                        .getOrDefault(b, b);
        assertEquals("bergmann", Fertigkeitsregel.erfahrungsberuf(t,
                Set.of("bergmann", "steinmetz", "holzfaeller"), Taetigkeit.ABBAUEN, "stone",
                grund));
        assertEquals("holzfaeller", Fertigkeitsregel.erfahrungsberuf(t,
                Set.of("zimmermann", "holzfaeller"), Taetigkeit.ABBAUEN, "oak_log", b -> b));
        assertNull(Fertigkeitsregel.erfahrungsberuf(t, Set.of("bauer"), Taetigkeit.ABBAUEN,
                "stone", grund));
        assertNull(Fertigkeitsregel.erfahrungsberuf(t, Set.of("bergmann"), Taetigkeit.ERNTEN,
                "stone", grund));
    }

    @Test
    @DisplayName("39c-7 Wurf: 0 nie, 1000 immer, sonst Zufall unter der Chance")
    void wurf() {
        assertFalse(Fertigkeitsregel.trifft(0, n -> 0));
        assertTrue(Fertigkeitsregel.trifft(1000, n -> 999));
        assertTrue(Fertigkeitsregel.trifft(300, n -> 299));
        assertFalse(Fertigkeitsregel.trifft(300, n -> 300));
    }

    @Test
    @DisplayName("39c-8 Verdoppeln: doppelte Menge, gedeckelt auf die Stapelgroesse")
    void verdoppeln() {
        assertEquals(2, Fertigkeitsregel.verdoppelt(1, 64));
        assertEquals(6, Fertigkeitsregel.verdoppelt(3, 64));
        assertEquals(64, Fertigkeitsregel.verdoppelt(40, 64));
        assertEquals(16, Fertigkeitsregel.verdoppelt(16, 16));
        assertEquals(1, Fertigkeitsregel.verdoppelt(1, 1));
    }

    /** Eine Ablage, die auf Wunsch wirft und ihre Schreibzuege zaehlt. */
    private static final class Probeablage implements Fertigkeitsablage {
        final SpeicherFertigkeiten innen = new SpeicherFertigkeiten();
        final AtomicBoolean lesenWirft = new AtomicBoolean();
        final AtomicBoolean schreibenWirft = new AtomicBoolean();
        int gelesen;
        int geschrieben;

        @Override
        public Map<String, Long> lies(UUID wer) {
            gelesen++;
            if (lesenWirft.get()) {
                throw new IllegalStateException("Probe");
            }
            return innen.lies(wer);
        }

        @Override
        public void addiere(UUID wer, String beruf, long erfahrung) {
            geschrieben++;
            if (schreibenWirft.get()) {
                throw new IllegalStateException("Probe");
            }
            innen.addiere(wer, beruf, erfahrung);
        }

        @Override
        public java.util.Optional<Kurve> liesKurve() {
            return innen.liesKurve();
        }

        @Override
        public void schreibeKurve(Kurve kurve) {
            innen.schreibeKurve(kurve);
        }
    }

    @Test
    @DisplayName("39c-9 Buch: Zuwachs nur im Speicher, ein Lesezug, Aufstieg beim Ueberschreiten,"
            + " Schreiben zaehlt hinzu und nie doppelt")
    void buch() {
        Probeablage a = new Probeablage();
        a.innen.addiere(ANNA, "holzfaeller", 8L);
        Fertigkeitsbuch b = new Fertigkeitsbuch(a, () -> werte(true), () -> 0L);
        assertEquals(Optional.empty(), b.erfahre(ANNA, "holzfaeller", 1L));
        assertEquals(Optional.of(new Fertigkeitsbuch.Aufstieg("holzfaeller", 0, 1)),
                b.erfahre(ANNA, "holzfaeller", 1L));
        assertEquals(0, a.geschrieben);
        assertEquals(1, a.gelesen);
        assertEquals(10L, b.erfahrung(ANNA, "holzfaeller"));
        assertEquals(1, b.stufe(ANNA, "holzfaeller"));
        assertEquals(0, b.schreibe());
        assertEquals(Map.of("holzfaeller", 10L), a.innen.lies(ANNA));
        assertEquals(0, b.schreibe());
        assertEquals(Map.of("holzfaeller", 10L), a.innen.lies(ANNA));
        assertEquals(10L, b.erfahrung(ANNA, "holzfaeller"));
        assertEquals(1, a.gelesen);
    }

    @Test
    @DisplayName("39c-10 Buch: ein Schreibfehler laesst den Zuwachs offen, der naechste Takt"
            + " schreibt ihn")
    void schreibfehler() {
        Probeablage a = new Probeablage();
        Fertigkeitsbuch b = new Fertigkeitsbuch(a, () -> werte(true), () -> 0L);
        b.erfahre(ANNA, "bauer", 4L);
        a.schreibenWirft.set(true);
        assertEquals(1, b.schreibe());
        assertEquals(4L, b.erfahrung(ANNA, "bauer"));
        a.schreibenWirft.set(false);
        assertEquals(0, b.abgang(ANNA));
        assertEquals(Map.of("bauer", 4L), a.innen.lies(ANNA));
        assertEquals(4L, b.erfahrung(ANNA, "bauer"));
    }

    @Test
    @DisplayName("39c-11 Buch: liest die Ablage nicht, ist der Stand unbekannt - Zuwachs bleibt,"
            + " kein Aufstieg, neuer Versuch erst nach der Lesepause")
    void lesefehler() {
        Probeablage a = new Probeablage();
        a.lesenWirft.set(true);
        AtomicLong uhr = new AtomicLong();
        Fertigkeitsbuch b = new Fertigkeitsbuch(a, () -> werte(true), uhr::get);
        assertEquals(Optional.empty(), b.erfahre(ANNA, "holzfaeller", 50L));
        assertEquals(-1, b.stufe(ANNA, "holzfaeller"));
        assertEquals(1, a.gelesen);
        a.lesenWirft.set(false);
        assertEquals(-1, b.stufe(ANNA, "holzfaeller"));
        uhr.set(Fertigkeitsbuch.LESEPAUSE_MS);
        assertEquals(50L, b.erfahrung(ANNA, "holzfaeller"));
        assertEquals(2, a.gelesen);
    }

    @Test
    @DisplayName("39c-12 Unbrauchbare Werte werden abgewiesen")
    void abgewiesen() {
        assertThrows(IllegalArgumentException.class, () -> new Fertigkeitswerte(true,
                Map.of(), 0, 1, 10, Map.of()));
        assertThrows(IllegalArgumentException.class, () -> new Fertigkeitswerte(true,
                Map.of(Taetigkeit.ABBAUEN, -1), 1, 1, 10, Map.of()));
        assertThrows(IllegalArgumentException.class, () -> new Fertigkeitswerte.Faehigkeit(
                Fertigkeitsart.DOPPELTER_ERTRAG, true, 1, 1001, 0, 0, List.of()));
        assertEquals(Optional.of(Fertigkeitsart.DOPPELTER_ERTRAG),
                Fertigkeitsart.von(" Doppelter-Ertrag"));
    }
}
