package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das Namensschild im Kern [09.12.2026, B7 Block 1]: EINE Zeichenregel, bedingtes Schreiben
 * auf die Version und genau ein Nachzug nach dem Erfolg.
 */
class HausBahnBNamensschildTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final LocalDate TAG0 = LocalDate.of(2026, 12, 7);

    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "hof", "Anker", "altfurt", List.of(),
                    List.of(new Quader(0, 0, 0, 5, 5, 5)), null, null, 0)),
            List.of("hof"), List.of()).verzeichnis();
    private final List<String> gerufen = new ArrayList<>();
    private Hauswerte werte = werte(10);
    private final Hausbuch buch = new Hausbuch(ablage, kasse, new Speicherzug(), () -> werte,
            () -> verzeichnis, () -> TAG0.atTime(12, 0).atZone(ZONE).toInstant(), () -> ZONE);

    private static Hauswerte werte(int laenge) {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("hof", 1_000L);
        return new Hauswerte(true, 3, 1, 1, 8, stufen, laenge);
    }

    /** Anna mietet den Anker; zurueck kommt der Mietbeginn, nach dem das Fenster fragt. */
    private Instant mieten() {
        buch.gibNachzug(haus -> gerufen.add(haus + ":"
                + ablage.vonHaus(haus).map(Hausvertrag::schildtext).orElse("frei")));
        kasse.gutschreiben(ANNA, 2_000L, Buchungsgrund.TAGESBONUS);
        assertEquals(Hausbuch.Bescheid.GUT, buch.miete(ANNA, "anker", 2_000L).bescheid());
        gerufen.clear();
        return ablage.vonHaus("anker").orElseThrow().gemietetAm();
    }

    private String schild() {
        return ablage.vonHaus("anker").orElseThrow().schildtext();
    }

    @Test
    @DisplayName("31ne - leer, zu lang, falsche Zeichen: Absage, nichts gespeichert, kein Nachzug; Erfolg speichert und zieht EINMAL nach")
    void beschriften() {
        Instant gefragt = mieten();
        for (String falsch : List.of("", "   ", "Elf Zeichen", "<rot>Anna", "a&b", "--", " Anna")) {
            assertEquals(Hausbuch.Bescheid.FALSCHER_TEXT,
                    buch.beschrifte(ANNA, "anker", falsch, gefragt).bescheid(), falsch);
        }
        assertEquals("", schild(), "nichts gespeichert");
        assertEquals(List.of(), gerufen, "kein Nachzug bei einer Absage");
        // Zehn Zeichen ist genau die Grenze, ein Zeichen genuegt (keine Mindestlaenge).
        assertEquals(Hausbuch.Bescheid.GUT,
                buch.beschrifte(ANNA, "anker", "Zehn Zeich", gefragt).bescheid());
        assertEquals("Zehn Zeich", schild());
        assertEquals(List.of("anker:Zehn Zeich"), gerufen, "EIN Nachzug, Text schon gespeichert");
        assertEquals(Hausbuch.Bescheid.GUT, buch.beschrifte(ANNA, "anker", "\u00c4", gefragt).bescheid());
        assertEquals("\u00c4", schild());
        // Die Laenge kommt aus den Werten: kuerzer gestellt, gilt sie fuer die naechste Eingabe.
        werte = werte(3);
        assertEquals(Hausbuch.Bescheid.FALSCHER_TEXT,
                buch.beschrifte(ANNA, "anker", "Haus", gefragt).bescheid());
        assertEquals("\u00c4", schild());
    }

    @Test
    @DisplayName("31nf - nur der Mieter; ein Fenster von einem frueheren Vertrag schreibt nicht; veraltete Version ueberschreibt nichts")
    void riegel() {
        Instant gefragt = mieten();
        assertEquals(Hausbuch.Bescheid.KEIN_VERTRAG,
                buch.beschrifte(BERT, "anker", "Bert", gefragt).bescheid(), "Gast/Fremder");
        assertEquals(Hausbuch.Bescheid.KEIN_VERTRAG,
                buch.beschrifte(ANNA, "kate", "Anna", gefragt).bescheid(), "frei/unbekannt");
        assertEquals(Hausbuch.Bescheid.VERALTET, buch.beschrifte(ANNA, "anker", "Anna",
                gefragt.minusSeconds(1)).bescheid(), "anderer Mietbeginn");
        assertEquals("", schild());
        assertEquals(List.of(), gerufen);
        // Die Ablage selbst: alte Version oder fremder Mieter -> false, nichts geaendert.
        Hausvertrag alt = ablage.vonHaus("anker").orElseThrow();
        assertTrue(ablage.setzeSchildtext(alt, "Neu"));
        assertEquals(alt.version() + 1, ablage.vonHaus("anker").orElseThrow().version());
        assertFalse(ablage.setzeSchildtext(alt, "Alt"), "veraltete Version");
        Hausvertrag jetzt = ablage.vonHaus("anker").orElseThrow();
        assertFalse(ablage.setzeSchildtext(new Hausvertrag(jetzt.haus(), BERT, jetzt.miete(),
                jetzt.kaution(), jetzt.bezahltBis(), jetzt.ausfaelle(), jetzt.gekuendigt(),
                jetzt.schildtext(), jetzt.gemietetAm(), jetzt.version()), "Bert"), "fremder Mieter");
        assertEquals("Neu", schild());
    }

    @Test
    @DisplayName("31ng - Hauswerte: Namensschild 1 bis 32, ohne Angabe 15 (eine Schildzeile)")
    void werteBereich() {
        assertEquals(15, Hauswerte.VORGABE.namensschildLaenge());
        assertEquals(1, werte(1).namensschildLaenge());
        assertEquals(32, werte(32).namensschildLaenge());
        assertThrows(IllegalArgumentException.class, () -> werte(0));
        assertThrows(IllegalArgumentException.class, () -> werte(33));
        assertTrue(Hausbuch.schildtextBrauchbar("Haus Am Markt 3", 24));
        assertFalse(Hausbuch.schildtextBrauchbar("Haus Am Markt 3", 14));
    }
}
