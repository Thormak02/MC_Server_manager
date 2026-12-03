package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.freimarken.kern.Terminangabe.Ergebnis;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Tag, Uhrzeit und Titel aus einem Text")
class TerminangabeTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    /** @param jetzt Ortszeit ohne Sekunden, etwa {@code 2026-12-03T18:30} */
    private static Terminangabe lies(String jetzt, String text) {
        return Terminangabe.lies(text,
                LocalDateTime.parse(jetzt).atZone(BERLIN).toInstant(), BERLIN);
    }

    private static void ergibt(String jetzt, String text, String utc) {
        assertEquals(new Terminangabe(Ergebnis.OK, Instant.parse(utc), "Titel"),
                lies(jetzt, text + " Titel"), text);
    }

    private static void scheitert(Ergebnis ergebnis, String jetzt, String... texte) {
        for (String text : texte) {
            assertEquals(new Terminangabe(ergebnis, null, ""), lies(jetzt, text), text);
        }
    }

    @Test
    @DisplayName("Heute, morgen und jedes Datum, in der eingestellten Zone")
    void tage() {
        String jetzt = "2026-12-03T18:30";
        ergibt(jetzt, "heute 19:00", "2026-12-03T18:00:00Z");
        ergibt(jetzt, "Morgen 7:05", "2026-12-04T06:05:00Z");
        ergibt(jetzt, "24.12. 19:00", "2026-12-24T18:00:00Z");
        ergibt(jetzt, "1.7.2027 00:00", "2027-06-30T22:00:00Z");
        ergibt(jetzt, "  24.12.   19:00  ", "2026-12-24T18:00:00Z");
        // In UTC ist es noch der 3., in Berlin schon der 4.
        ergibt("2026-12-04T00:30", "heute 1:00", "2026-12-04T00:00:00Z");
    }

    @Test
    @DisplayName("Der Titel ist alles, was folgt")
    void titel() {
        assertEquals("Bauen  am 24.12. 19:00",
                lies("2026-12-03T18:30", "heute 19:00 Bauen  am 24.12. 19:00 ").titel());
    }

    @Test
    @DisplayName("Ohne Jahr: mehr als 180 Tage zurueck meint das naechste")
    void ohneJahr() {
        ergibt("2026-12-03T18:30", "3.1. 12:00", "2027-01-03T11:00:00Z");
        // Der 6.6. liegt am 3.12. genau 180 Tage zurueck, der 5.6. einen mehr.
        scheitert(Ergebnis.VERGANGEN, "2026-12-03T18:30", "6.6. 12:00 x");
        ergibt("2026-12-03T18:30", "5.6. 12:00", "2027-06-05T10:00:00Z");
    }

    @Test
    @DisplayName("Den 29.2. gibt es nur im Schaltjahr - er wird nicht zum 28.")
    void schalttag() {
        ergibt("2027-12-03T18:30", "29.2. 12:00", "2028-02-29T11:00:00Z");
        scheitert(Ergebnis.TAG, "2026-12-03T18:30", "29.2. 12:00 x", "29.2.2027 12:00 x");
    }

    @Test
    @DisplayName("Die Luecke im Fruehjahr rueckt nach vorn, im Herbst gilt die erste Stunde")
    void umstellung() {
        ergibt("2026-03-01T12:00", "29.3. 2:30", "2026-03-29T01:30:00Z");
        ergibt("2026-10-01T12:00", "25.10. 2:30", "2026-10-25T00:30:00Z");
    }

    @Test
    @DisplayName("Was kein Tag und keine Uhrzeit ist, wird nicht geraten")
    void unsinn() {
        String jetzt = "2026-12-03T18:30";
        scheitert(Ergebnis.TAG, jetzt, "", " ", "uebermorgen 19:00 x", "24.12 19:00 x",
                "31.11. 19:00 x", "0.12. 19:00 x", "24.13. 19:00 x", "24.12.26 19:00 x",
                "+4.12. 19:00 x", "19:00 24.12. x");
        scheitert(Ergebnis.UHRZEIT, jetzt, "24.12.", "heute abends x", "heute 24:00 x",
                "heute 19:60 x", "heute 19 x", "heute 19:5 x", "heute -9:00 x");
    }

    @Test
    @DisplayName("Ein Termin liegt in der Zukunft, aber hoechstens 366 Tage weit")
    void spanne() {
        String jetzt = "2026-12-03T18:30";
        scheitert(Ergebnis.VERGANGEN, jetzt, "heute 18:30 x", "3.12.2025 19:00 x");
        ergibt(jetzt, "heute 18:31", "2026-12-03T17:31:00Z");
        ergibt(jetzt, "4.12.2027 23:59", "2027-12-04T22:59:00Z");
        scheitert(Ergebnis.ZU_WEIT, jetzt, "5.12.2027 00:00 x");
    }

    @Test
    @DisplayName("Einen Beginn gibt es genau dann, wenn er gelesen ist")
    void beginnGenauDann() {
        assertThrows(IllegalArgumentException.class,
                () -> new Terminangabe(Ergebnis.OHNE_TITEL, null, ""));
        assertThrows(IllegalArgumentException.class,
                () -> new Terminangabe(Ergebnis.TAG, Instant.EPOCH, ""));
    }

    @Test
    @DisplayName("Ohne Titel steht der Beginn trotzdem da - zum Verschieben reicht er")
    void ohneTitel() {
        for (String text : List.of("heute 19:00", "heute 19:00  ")) {
            assertEquals(new Terminangabe(Ergebnis.OHNE_TITEL,
                    Instant.parse("2026-12-03T18:00:00Z"), ""), lies("2026-12-03T18:30", text));
        }
    }
}
