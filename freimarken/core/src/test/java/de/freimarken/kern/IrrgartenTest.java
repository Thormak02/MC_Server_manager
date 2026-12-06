package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Labyrinth als Lauf ohne Tore und die Wochenbesten der Tafel [06.12.2026]. */
class IrrgartenTest {

    private static final Quader TORBOGEN = new Quader(0, -55, 0, 2, -53, 1);
    private static final Quader MITTE = new Quader(20, -55, 20, 24, -53, 24);

    @Test
    @DisplayName("Ein Lauf ohne Tore geht, wenn das Ziel den Start nicht beruehrt")
    void laufOhneTore() {
        Rennstrecke irrgarten = new Rennstrecke("irrgarten", Rennstrecke.Art.LAUF,
                "Heckenlabyrinth", TORBOGEN, List.of(), List.of(), MITTE, OptionalInt.empty());
        Rennlauf lauf = Rennlauf.zeitfahren(irrgarten);
        assertEquals(0, lauf.abschnitt());
        assertEquals(Rennlauf.Ereignis.NICHTS, lauf.schritt(1, -55, 0.5, 1, -55, 0.9, 0L));
        assertEquals(Rennlauf.Ereignis.GESTARTET, lauf.schritt(1, -55, 1.5, 1, -55, 2.5, 100L));
        assertEquals(Rennlauf.Ereignis.NICHTS, lauf.schritt(5, -55, 5, 6, -55, 6, 500L));
        assertEquals(Rennlauf.Ereignis.ZIEL, lauf.schritt(19.5, -55, 21, 20.5, -55, 21, 9_100L));
        assertEquals(9_000L, lauf.zeit(10_000L));
    }

    @Test
    @DisplayName("Ohne Tore: Ziel im Start oder andere Art wird abgelehnt")
    void ohneToreAbgelehnt() {
        assertThrows(IllegalArgumentException.class, () -> new Rennstrecke("irr",
                Rennstrecke.Art.LAUF, "Irr", TORBOGEN, List.of(), List.of(), TORBOGEN,
                OptionalInt.empty()));
        assertThrows(IllegalArgumentException.class, () -> new Rennstrecke("flug",
                Rennstrecke.Art.FLUG, "Flug", TORBOGEN, List.of(), List.of(), MITTE,
                OptionalInt.empty()));
    }

    @Test
    @DisplayName("Wochenbeste: die Besten der Woche, der Beste zuerst, hoechstens n")
    void wochenbeste() {
        SpeicherRennen ablage = new SpeicherRennen();
        LocalDate woche = LocalDate.of(2026, 11, 30);
        Instant am = Instant.parse("2026-12-06T12:00:00Z");
        UUID a = new UUID(0L, 1L);
        UUID b = new UUID(0L, 2L);
        UUID c = new UUID(0L, 3L);
        ablage.merkeZeit(a, "irrgarten", woche, 5_000L, am);
        ablage.merkeZeit(b, "irrgarten", woche, 3_000L, am);
        ablage.merkeZeit(c, "irrgarten", woche, 4_000L, am);
        ablage.merkeZeit(b, "irrgarten", woche, 3_500L, am);
        List<Rennablage.Zeitzeile> beste = ablage.wochenbeste("irrgarten", woche, 2);
        assertEquals(List.of(b, c), beste.stream().map(Rennablage.Zeitzeile::spieler).toList());
        assertEquals(List.of(), ablage.wochenbeste("irrgarten", woche.minusWeeks(1), 3));
        assertEquals(List.of(), ablage.wochenbeste("irrgarten", woche, 0));
    }
}
