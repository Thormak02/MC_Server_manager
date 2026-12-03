package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

@DisplayName("Termin, Terminwerte und die Zeichen darin")
class TerminTest {

    private static final Instant JETZT = Instant.parse("2026-12-03T18:00:00Z");
    private static final String UMKEHR = "a" + Character.toString(0x202E) + "b";

    private static Termin termin(long nummer, String titel, String text, Instant beginn,
                                 Instant ende, Instant angelegt) {
        return new Termin(nummer, null, titel, text, beginn, ende, null, null, angelegt);
    }

    private static void wirft(Executable tat) {
        assertThrows(IllegalArgumentException.class, tat);
    }

    @Test
    @DisplayName("Ein Termin hat Nummer, Titel und Zeiten und endet nicht vor seinem Beginn")
    void grenzen() {
        assertEquals("Titel", termin(1L, " Titel ", "", JETZT, JETZT, JETZT).titel());

        wirft(() -> termin(0L, "Titel", "", JETZT, JETZT, JETZT));
        wirft(() -> termin(1L, " ", "", JETZT, JETZT, JETZT));
        wirft(() -> termin(1L, "x".repeat(49), "", JETZT, JETZT, JETZT));
        wirft(() -> termin(1L, "Titel", "x".repeat(257), JETZT, JETZT, JETZT));
        wirft(() -> termin(1L, "Titel", null, JETZT, JETZT, JETZT));
        wirft(() -> termin(1L, "Titel", "", JETZT, JETZT.minusMillis(1L), JETZT));
        wirft(() -> termin(1L, "Titel", "", null, JETZT, JETZT));
        wirft(() -> termin(1L, "Titel", "", JETZT, null, JETZT));
        wirft(() -> termin(1L, "Titel", "", JETZT, JETZT, null));
    }

    @Test
    @DisplayName("Der Beginn gehoert zum Termin, das Ende nicht mehr")
    void raender() {
        Termin termin = termin(1L, "Titel", "", JETZT, JETZT.plusSeconds(1L), JETZT);

        assertFalse(termin.begonnen(JETZT.minusMillis(1L)));
        assertTrue(termin.begonnen(JETZT));
        assertFalse(termin.vorbei(JETZT));
        assertTrue(termin.vorbei(JETZT.plusSeconds(1L)));
    }

    @Test
    @DisplayName("Ein unsichtbares Zeichen faellt beim Tippen auf, gespeichert bleibt es lesbar")
    void unsichtbares() {
        for (int zeichen : List.of(0x07, 0x200B, 0x202E, 0x2066, 0x2028, 0x2029, 0xE0001)) {
            assertFalse(Klartext.nurSichtbares("a" + Character.toString(zeichen)),
                    Integer.toHexString(zeichen));
        }
        assertTrue(Klartext.nurSichtbares("Lebkuchen & Gl" + Character.toString(0xFC) + "hwein "
                + Character.toString(0x1F384)));

        assertEquals(UMKEHR, termin(1L, UMKEHR, UMKEHR, JETZT, JETZT, JETZT).titel());
    }

    @Test
    @DisplayName("Ein Preis geht an jemanden und hat mindestens 1 Mark")
    void preis() {
        UUID anna = new UUID(0L, 2L);
        assertEquals(1L, new Terminablage.Preis(anna, 1L).mark());
        wirft(() -> new Terminablage.Preis(null, 1L));
        wirft(() -> new Terminablage.Preis(anna, 0L));
    }

    private static Terminwerte werte(List<Integer> ansage, long dauer, int offen, int zeilen,
                                     long preisgeld) {
        return new Terminwerte(ansage, (int) dauer, offen, zeilen, preisgeld);
    }

    @Test
    @DisplayName("Einstellungen gelten bis genau an ihre Grenzen")
    void werteGrenzen() {
        long hoechstes = Terminwerte.HOECHSTES_PREISGELD;
        long laengste = Duration.ofDays(14).toMinutes();
        werte(List.of(0, 1440), 1L, 1, 1, 0L);
        werte(List.of(), laengste, 500, 50, hoechstes);

        wirft(() -> werte(null, 60L, 50, 10, 0L));
        wirft(() -> werte(List.of(60, -1), 60L, 50, 10, 0L));
        wirft(() -> werte(List.of(1441), 60L, 50, 10, 0L));
        wirft(() -> werte(List.of(), 0L, 50, 10, 0L));
        wirft(() -> werte(List.of(), laengste + 1L, 50, 10, 0L));
        wirft(() -> werte(List.of(), 60L, 0, 10, 0L));
        wirft(() -> werte(List.of(), 60L, 501, 10, 0L));
        wirft(() -> werte(List.of(), 60L, 50, 0, 0L));
        wirft(() -> werte(List.of(), 60L, 50, 51, 0L));
        wirft(() -> werte(List.of(), 60L, 50, 10, -1L));
        wirft(() -> werte(List.of(), 60L, 50, 10, hoechstes + 1L));
    }

    @Test
    @DisplayName("Die Liste der Ansagen aendert sich nicht mehr von aussen")
    void ansagenFest() {
        List<Integer> liste = Arrays.asList(60, 0);
        Terminwerte werte = werte(liste, 60L, 50, 10, 0L);
        liste.set(0, 5);
        assertEquals(List.of(60, 0), werte.ansageMinuten());
    }

    @Test
    @DisplayName("Ab Werk gibt es 10.000 Mark Preisgeld am Tag")
    void abWerk() {
        assertEquals(new Terminwerte(List.of(60, 10, 0), 60, 50, 10, 10_000L), Terminwerte.VORGABE);
    }

    @Test
    @DisplayName("Ein Neuladen nennt jede geaenderte Zeile - und Unveraendertes schweigt")
    void neuladen() {
        Wirtschaftswerte vorher = Wirtschaftswerte.VORGABE.mitKalender(
                new Terminwerte(List.of(60), 1, 2, 3, 4L));
        Wirtschaftsstand stand = new Wirtschaftsstand(vorher);

        assertEquals(List.of(), stand.uebernimm(vorher).geaendert());
        assertEquals(List.of("kalender.ansage-minuten: \"[60]\" -> \"[]\"",
                        "kalender.dauer-minuten: 1 -> 5", "kalender.hoechstens-offen: 2 -> 6",
                        "kalender.zeilen: 3 -> 7", "kalender.preisgeld-je-tag: 4 -> 8"),
                stand.uebernimm(Wirtschaftswerte.VORGABE.mitKalender(
                        new Terminwerte(List.of(), 5, 6, 7, 8L))).geaendert());
    }
}
