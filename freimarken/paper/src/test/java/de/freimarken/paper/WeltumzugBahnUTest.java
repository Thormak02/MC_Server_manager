package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Weltordner-Umzug beim Start [U44].
 *
 * <p>UMZUG-ALT-DATEI: nennt den alten Namen als QUELLE - die mechanische Umbenennung
 * laesst die Datei aus.
 */
@DisplayName("44u Weltordner-Umzug")
class WeltumzugBahnUTest {

    private static final byte[] UID = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16};

    @TempDir
    Path dimensionen;

    private Path alteWelt() throws IOException {
        Path alt = dimensionen.resolve("marktstadt");
        Files.createDirectories(alt.resolve("region"));
        Files.write(alt.resolve("uid.dat"), UID);
        return alt;
    }

    @Test
    @DisplayName("44u-4 Alter Ordner, kein neuer, Welt nicht geladen: umbenannt samt uid.dat")
    void benenntUm() throws IOException {
        Path alt = alteWelt();
        String zeile = Weltumzug.ziehe(dimensionen, "markstadt", false);
        assertNotNull(zeile);
        assertFalse(Files.exists(alt));
        assertTrue(Files.isDirectory(dimensionen.resolve("markstadt").resolve("region")));
        assertArrayEquals(UID, Files.readAllBytes(dimensionen.resolve("markstadt")
                .resolve("uid.dat")), "die Welt behaelt ihre Identitaet");
        assertNull(Weltumzug.ziehe(dimensionen, "markstadt", false),
                "ein zweiter Start findet nichts mehr");
    }

    @Test
    @DisplayName("44u-5 Neuer Ordner steht schon: nichts bewegt, aber eine Zeile")
    void beideDaBleibtAlles() throws IOException {
        Path alt = alteWelt();
        Files.createDirectories(dimensionen.resolve("markstadt"));
        assertNotNull(Weltumzug.ziehe(dimensionen, "markstadt", false));
        assertTrue(Files.exists(alt.resolve("uid.dat")));
        assertFalse(Files.exists(dimensionen.resolve("markstadt").resolve("uid.dat")));
    }

    @Test
    @DisplayName("44u-6 Welt schon geladen: nichts bewegt")
    void geladenBleibtAlles() throws IOException {
        Path alt = alteWelt();
        assertNotNull(Weltumzug.ziehe(dimensionen, "markstadt", true));
        assertTrue(Files.exists(alt.resolve("uid.dat")));
        assertFalse(Files.exists(dimensionen.resolve("markstadt")));
    }

    @Test
    @DisplayName("44u-7 Stumm, solange die Stadt im Plugin noch den alten Namen traegt")
    void stummVorDerUmbenennung() throws IOException {
        Path alt = alteWelt();
        assertNull(Weltumzug.ziehe(dimensionen, "marktstadt", false));
        assertNull(Weltumzug.ziehe(null, "markstadt", false));
        assertTrue(Files.exists(alt.resolve("uid.dat")));
        assertFalse(Files.exists(dimensionen.resolve("markstadt")));
    }
}
