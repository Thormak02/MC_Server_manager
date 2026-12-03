package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BerichtswerteTest {

    private static void abgelehnt(int konten, Map<String, String> warenkorb, String nennt) {
        String klage = assertThrows(IllegalArgumentException.class,
                () -> new Berichtswerte(konten, warenkorb)).getMessage();
        assertTrue(klage.contains(nennt), klage);
    }

    @Test
    @DisplayName("Unter drei Konten geht es nicht")
    void mindestensDrei() {
        assertEquals(3, new Berichtswerte(3, Map.of()).mindestensKonten());
        abgelehnt(2, Map.of(), Berichtswerte.PFAD_MINDESTENS_KONTEN);
    }

    @Test
    @DisplayName("Der Warenkorb behaelt die Reihenfolge der Datei und haengt nicht an ihr")
    void reihenfolge() {
        Map<String, String> datei = new LinkedHashMap<>();
        for (String name : List.of("wheat", "stone", "diamond", "apple", "cod")) {
            datei.put(name, " Ware " + name + " ");
        }
        Berichtswerte werte = new Berichtswerte(3, datei);
        datei.clear();

        assertEquals(List.of("wheat", "stone", "diamond", "apple", "cod"),
                List.copyOf(werte.warenkorb().keySet()));
        assertEquals("Ware cod", werte.warenkorb().get("cod"));
        assertThrows(UnsupportedOperationException.class, () -> werte.warenkorb().clear());
    }

    @Test
    @DisplayName("Ein Gegenstand, den es so nie gibt, und ein unbrauchbarer Name fallen auf")
    void unbrauchbares() {
        abgelehnt(3, null, Berichtswerte.PFAD_WARENKORB);
        abgelehnt(3, Map.of("minecraft:stone", "Stein"), "minecraft:stone");
        abgelehnt(3, Map.of("STONE", "Stein"), "STONE");
        abgelehnt(3, Map.of("stone", " "), "stone");
        abgelehnt(3, Map.of("stone", "x".repeat(49)), "stone");
        assertEquals(48, new Berichtswerte(3, Map.of("stone", "x".repeat(48))).warenkorb()
                .get("stone").length());
        abgelehnt(3, Map.of("stone", "Stein", "granite", "stein "), "zweimal");
    }

    @Test
    @DisplayName("Ein Zeitraum ohne Tage und eine negative Zahl sind keine Woche")
    void woche() {
        LocalDate tag = LocalDate.of(2026, 12, 13);
        assertEquals(tag, new Wirtschaftswoche(tag, tag, -5L, 0, 0L).bis());
        assertThrows(IllegalArgumentException.class,
                () -> new Wirtschaftswoche(tag.plusDays(1), tag, 0L, 0, 0L));
        assertThrows(IllegalArgumentException.class,
                () -> new Wirtschaftswoche(tag, tag, 0L, -1, 0L));
        assertThrows(IllegalArgumentException.class,
                () -> new Wirtschaftswoche(tag, tag, 0L, 0, -1L));
    }

    @Test
    @DisplayName("Eine Buchung braucht Spieler, Zeitpunkt und Grund")
    void zeile() {
        UUID anna = new UUID(0L, 1L);
        assertThrows(IllegalArgumentException.class,
                () -> new Berichtsablage.Zeile(1L, null, Instant.EPOCH, "bestand", 1L));
        assertThrows(IllegalArgumentException.class,
                () -> new Berichtsablage.Zeile(1L, anna, null, "bestand", 1L));
        assertThrows(IllegalArgumentException.class,
                () -> new Berichtsablage.Zeile(1L, anna, Instant.EPOCH, null, 1L));
    }

    @Test
    @DisplayName("Ein Neuladen nennt jede geaenderte Zeile - und Unveraendertes schweigt")
    void neuladen() {
        Wirtschaftsstand stand = new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitBericht(
                new Berichtswerte(3, Map.of("stone", "Stein"))));

        assertEquals(List.of(), stand.uebernimm(stand.werte()).geaendert());
        assertEquals(List.of("bericht.mindestens-konten: 3 -> 4",
                        "bericht.warenkorb: \"{stone=Stein}\" -> \"{stone=Glatter Stein}\""),
                stand.uebernimm(Wirtschaftswerte.VORGABE.mitBericht(
                        new Berichtswerte(4, Map.of("stone", "Glatter Stein")))).geaendert());
    }
}
