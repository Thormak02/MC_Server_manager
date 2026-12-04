package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Handelskasse;
import de.freimarken.kern.Handelskasse.Fall;
import de.freimarken.kern.Handelskasse.Weg;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@DisplayName("Die Datei des ungewissen Handels")
class HandelsdateiTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID BEN = new UUID(0L, 2L);
    private static final Fall FALL = new Fall(Handelskasse.Sorte.HANDEL, 
            List.of(new Weg(ANNA, BEN, 500L, 50L), new Weg(BEN, ANNA, 20L, 0L)), 4_711L);

    @TempDir
    Path ordner;

    private final List<LogRecord> protokoll = new ArrayList<>();
    private Handelsdatei datei;
    private Path ort;

    @BeforeEach
    void aufbau() {
        datei = neu();
        ort = ordner.resolve(Handelsdatei.DATEI);
    }

    private Handelsdatei neu() {
        return new Handelsdatei(ordner.toFile(), Handelsprobe.schreibtIn(protokoll));
    }

    private List<Path> dateien() throws IOException {
        try (var alle = Files.list(ordner)) {
            return alle.toList();
        }
    }

    @Test
    @DisplayName("Was gemerkt ist, liest der naechste Lauf aufs Zeichen - bis es vergessen ist")
    void hinUndZurueck() throws IOException {
        assertEquals(Optional.empty(), datei.lies());
        assertTrue(datei.vergiss());

        assertTrue(datei.merke(new Fall(Handelskasse.Sorte.HANDEL, List.of(new Weg(BEN, ANNA, 1L, 0L)), 1L)));
        assertTrue(datei.merke(FALL));
        assertEquals(Optional.of(FALL), neu().lies());

        // Am Kistenshop, und der Bund kassiert; dazu die Schreibweise ohne Sorte.
        Fall shop = new Fall(Handelskasse.Sorte.BUNDSHOP, List.of(new Weg(ANNA, null, 7L, 0L)), 9L);
        assertTrue(datei.merke(shop));
        assertEquals(Optional.of(shop), neu().lies());
        Files.writeString(ort, "9\n" + BEN + " " + ANNA + " 1 0");
        assertEquals(Handelskasse.Sorte.HANDEL, neu().lies().orElseThrow().sorte());

        assertTrue(datei.vergiss());
        assertEquals(Optional.empty(), neu().lies());
        assertEquals(List.of(), dateien());
        assertEquals(List.of(), protokoll);
    }

    @Test
    @DisplayName("Was nicht zu lesen ist, steht im Protokoll und liegt beiseite")
    void unlesbar() throws IOException {
        for (String text : List.of("", "x", "# nur der Kopf", "12", "12\nAnna Ben 500 50")) {
            protokoll.clear();
            Files.writeString(ort, text);

            assertEquals(Optional.empty(), datei.lies(), text);
            assertEquals(Level.SEVERE, protokoll.getFirst().getLevel());
            assertTrue(protokoll.getFirst().getMessage().contains(text));
            assertFalse(Files.exists(ort));
            Path beiseite = dateien().getFirst();
            assertEquals(text, Files.readString(beiseite));
            assertTrue(protokoll.getFirst().getMessage().contains(beiseite.getFileName() + ""));
            Files.delete(beiseite);
        }
    }

    @Test
    @DisplayName("Klemmt das Schreiben oder das Loeschen, sagt sie es und wirft nicht")
    void klemmt() throws IOException {
        // Ein voller Ordner an ihrer Stelle laesst sich weder ersetzen noch loeschen.
        Files.createDirectory(ort);
        Files.writeString(ort.resolve("x"), "x");

        assertFalse(datei.merke(FALL));
        assertFalse(datei.vergiss());
        assertEquals(2, protokoll.size());
    }
}
