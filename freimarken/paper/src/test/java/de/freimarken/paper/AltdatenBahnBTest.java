package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Art;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Zustand;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Altdaten von vor der Sichtbar-Regel beim ZEIGEN [10.12.2026, B31]: Ein Namensschild nur aus
 * Fuellern zeigt am Weltschild den Hausnamen und belegt das Eingabefenster nicht vor - wie ein
 * Vertrag ohne Schild. Ein Regeltext mit Umkehr- oder Formatzeichen neben Text zeigt im
 * Freistadtmenue "keine Regeln". Keine Datenpflege - die Zeile in der Ablage bleibt, nur die
 * Anzeige fragt dieselbe Regel wie die Eingabe.
 */
class AltdatenBahnBTest {

    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final Haus ANKER = new Haus("anker", "patrizier", "Zum Anker", "altfurt",
            List.of(), List.of(new Quader(0, 0, 0, 5, 5, 5)), new Haus.Punkt(1, 0, 1), null, 0);

    /** Schilder, die vor B28 gespeichert werden konnten und nichts zeigen. */
    private static List<String> fuellschilder() {
        String hf = String.valueOf((char) 0x3164);
        return List.of(hf, hf + hf + hf, hf + " " + hf, String.valueOf((char) 0x115F),
                String.valueOf((char) 0x1160) + (char) 0xFFA0, "   ");
    }

    private static Hausvertrag vertrag(String schild) {
        return new Hausvertrag("anker", ANNA, 1_000L, 1_000L, LocalDate.of(2026, 12, 14), 0,
                false, schild, Instant.EPOCH, 1L);
    }

    private static String bild(List<Component> zeilen) {
        StringBuilder b = new StringBuilder();
        zeilen.forEach(z -> b.append(Sprachprobe.nurText(z)).append('\n'));
        return b.toString();
    }

    private static Parzelle stadt(String regeln) {
        return new Parzelle(1L, "freimarken:freistaedte", 3, -7, ANNA, Set.of(), 400_000L,
                Instant.EPOCH, Art.FREISTADT, Parzelle.KEIN_ELTERNTEIL, Zustand.AKTIV,
                "annastadt", Parzelle.KEINE_RECHTE, UUID.randomUUID(), regeln,
                Parzelle.NIE_BESUCHT);
    }

    @Test
    @DisplayName("31uh-3 - ein altes Fuellschild zeigt am Weltschild den Hausnamen und belegt"
            + " das Fenster nicht vor - genau wie ein Vertrag ohne Schild")
    void fuellschildWieKeins() {
        String ohne = bild(Hausschildwache.schildzeilen(SPRACHE, ANKER, vertrag(""), "Anna"));
        assertTrue(ohne.contains("Zum Anker"), ohne);
        for (String alt : fuellschilder()) {
            assertFalse(Hausbuch.schildtextZeigt(alt), alt);
            assertEquals(alt, vertrag(alt).schildtext(), "der Vertrag traegt ihn wirklich");
            assertEquals(ohne, bild(Hausschildwache.schildzeilen(SPRACHE, ANKER, vertrag(alt),
                    "Anna")), "Weltschild wie ohne Schild");
            assertEquals("", Hausseiten.schildEingabe(ANKER, alt, 12).vorbelegung(),
                    "Fenster wie ohne Schild");
        }
        assertEquals("", Hausseiten.schildEingabe(ANKER, "", 12).vorbelegung());
        // Gegenprobe: ein Schild, das etwas zeigt - auch mit Fueller daneben und laenger als
        // die heutige Grenze - bleibt stehen.
        for (String gut : List.of("Ankerstube", "Zum" + (char) 0x3164 + "Anker",
                "Die lange alte Stube")) {
            assertTrue(Hausbuch.schildtextZeigt(gut), gut);
            String mit = bild(Hausschildwache.schildzeilen(SPRACHE, ANKER, vertrag(gut),
                    "Anna"));
            assertTrue(mit.contains(gut) && !mit.contains("Zum Anker"), mit);
            assertEquals(gut, Hausseiten.schildEingabe(ANKER, gut, 24).vorbelegung());
        }
    }

    @Test
    @DisplayName("31uh-4 - eine alte Regel mit Umkehr-, Format- oder Abschnittszeichen neben Text"
            + " zeigt im Freistadtmenue 'keine Regeln'; ein gewoehnlicher Text wird gezeigt")
    void alteRegelZeigtKeine() {
        String leer = bild(Freistadttext.regelnZeilen(SPRACHE, stadt(Parzelle.KEINE_REGELN)));
        assertTrue(leer.contains("annastadt hat noch keine Regeln"), leer);
        for (String alt : List.of("Kein PvP" + (char) 0x202E + ".",
                (char) 0x200F + "Hausordnung", "Bitte" + (char) 0x200B + " gruessen",
                (char) 0x00A7 + "cRot")) {
            assertEquals(leer, bild(Freistadttext.regelnZeilen(SPRACHE, stadt(alt))), alt);
        }
        String gut = bild(Freistadttext.regelnZeilen(SPRACHE, stadt("Kein PvP.")));
        assertTrue(gut.contains("Kein PvP.") && !gut.contains("keine Regeln"), gut);
    }

    @Test
    @DisplayName("31uh-5 - Quelltext: Schildanzeige und Eingabe fragen EINE Stelle"
            + " (Hausbuch.schildtextZeigt), kein isBlank am Schildtext; hatRegeln fragt die"
            + " Eingaberegel")
    void eineStelle() {
        Map<String, Integer> zeigt = new TreeMap<>();
        Map<String, Integer> blank = new TreeMap<>();
        for (Path datei : Quellen.alleDateien()) {
            String text = Quellen.text(datei);
            String name = datei.getFileName().toString();
            int z = Quellen.zaehle(text, "schildtextZeigt(");
            int b = Quellen.zaehle(text, "schildtext().isBlank()")
                    + Quellen.zaehle(text, "schildtext().isEmpty()");
            if (z > 0) {
                zeigt.put(name, z);
            }
            if (b > 0) {
                blank.put(name, b);
            }
        }
        // Hausbuch: die Frage selbst und ihr Gebrauch in schildtextBrauchbar und
        // schildNeuSetzen [B37]; Weltschild und Fenster je einmal. MariaHausmiete macht aus
        // leer NULL - das ist Schreiben.
        assertEquals(Map.of("Hausbuch.java", 3, "Hausschildwache.java", 1,
                "Hausseiten.java", 1), zeigt);
        assertEquals(Map.of("MariaHausmiete.java", 1), blank);
        String parzelle = quelle("Parzelle.java");
        int frage = parzelle.indexOf("public boolean hatRegeln() {");
        int ende = parzelle.indexOf("}", frage);
        String rumpf = parzelle.substring(frage, ende);
        assertTrue(rumpf.contains("Klartext.eingabeBrauchbar(regeln, 1, REGELN_GROESSTENS)"),
                rumpf);
        assertFalse(rumpf.contains("hatSichtbares"), rumpf);
    }

    private static String quelle(String name) {
        for (Path datei : Quellen.alleDateien()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new IllegalStateException(name);
    }
}
