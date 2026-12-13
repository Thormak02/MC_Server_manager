package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@DisplayName("Schildnachzug [B43]")
class SchildnachzugTest {

    @TempDir
    Path ordner;

    @Test
    @DisplayName("43b-9 Offene Schildstellen ueberleben einen Neustart; gestrichen bleibt"
            + " gestrichen; Chunk und Welt getrennt; die EINE Regel")
    void ueberlebtNeustart() throws Exception {
        Path datei = ordner.resolve("schild-nachzug.txt");
        Schildnachzug vorher = new Schildnachzug(datei);
        Schildnachzug.Stelle a = new Schildnachzug.Stelle("minecraft:markstadt", -17, 64, 33);
        Schildnachzug.Stelle b = new Schildnachzug.Stelle("minecraft:markstadt", -20, 70, 40);
        Schildnachzug.Stelle c = new Schildnachzug.Stelle("minecraft:welt", -17, 64, 33);
        vorher.merke(a);
        vorher.merke(a);
        vorher.merke(b);
        vorher.merke(c);

        Schildnachzug nachher = new Schildnachzug(datei);
        assertEquals(List.of(a, b, c), nachher.alle(), "alle drei, einmal");
        assertEquals(List.of(a, b), nachher.imChunk("minecraft:markstadt", -2, 2));
        assertEquals(List.of(c), nachher.imChunk("minecraft:welt", -2, 2));
        assertTrue(nachher.imChunk("minecraft:markstadt", -1, 2).isEmpty());

        nachher.streiche(a);
        assertEquals(List.of(b, c), new Schildnachzug(datei).alle(), "gestrichen bleibt weg");
        assertEquals("minecraft:markstadt -20 70 40\nminecraft:welt -17 64 33\n",
                Files.readString(datei));

        assertEquals(Schildnachzug.Tat.SCHREIBEN, Schildnachzug.tat(true, true));
        assertEquals(Schildnachzug.Tat.WEG, Schildnachzug.tat(false, true));
        assertEquals(Schildnachzug.Tat.STREICHEN, Schildnachzug.tat(true, false));
        assertEquals(Schildnachzug.Tat.STREICHEN, Schildnachzug.tat(false, false));
    }

    @Test
    @DisplayName("43b-9b Unlesbare Zeilen werden uebergangen, ohne Datei ist nichts offen")
    void unlesbareZeilen() throws Exception {
        Path datei = ordner.resolve("schild-nachzug.txt");
        assertTrue(new Schildnachzug(datei).alle().isEmpty());
        Files.writeString(datei, "kaputt\nminecraft:welt 1 2\nminecraft:welt a 2 3\n"
                + "minecraft:welt 1 2 3\n");
        assertEquals(List.of(new Schildnachzug.Stelle("minecraft:welt", 1, 2, 3)),
                new Schildnachzug(datei).alle());
    }
}
