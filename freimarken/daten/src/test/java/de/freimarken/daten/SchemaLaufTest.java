package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * SchemaLauf ohne Datenbank: Host und Port bleiben aus der Fehlermeldung [35j-1].
 */
@DisplayName("SchemaLauf (ohne Datenbank)")
class SchemaLaufTest {

    @TempDir
    Path ordner;

    @Test
    @DisplayName("35j-1e: Host und Port des Treibers werden verdeckt, andere Zahlen nicht")
    void hostUndPortVerdeckt() {
        String zeile = SchemaLauf.ohneZugang(
                "Socket fail to connect to 127.0.0.1:1. Connection refused (Stand 107)",
                "jdbc:mariadb://127.0.0.1:1/freimarken", "fm", "geheim");
        assertFalse(zeile.contains("127.0.0.1"), zeile);
        assertFalse(zeile.contains(":1"), zeile);
        assertTrue(zeile.contains("Stand 107"), zeile);

        String adresse = SchemaLauf.ohneZugang(
                "Could not connect to address=(host=dbrechner)(port=3307)(type=primary)",
                "jdbc:mariadb://dbrechner:3307/freimarken?useSsl=false", "fm", "geheim");
        assertFalse(adresse.contains("dbrechner"), adresse);
        assertFalse(adresse.contains("3307"), adresse);
    }

    @Test
    @DisplayName("35j-1f: unerreichbare Adresse -> Exit 1, Meldung ohne Host und Port")
    void unerreichbar() throws Exception {
        Properties angaben = new Properties();
        angaben.setProperty("url", "jdbc:mariadb://127.0.0.1:1/freimarken_test");
        angaben.setProperty("benutzer", "niemand35");
        angaben.setProperty("passwort", "kennwort35");
        Path datei = ordner.resolve("datenbank.properties");
        try (var strom = Files.newOutputStream(datei)) {
            angaben.store(strom, null);
        }
        var aus = new ByteArrayOutputStream();
        var fehler = new ByteArrayOutputStream();
        int code = SchemaLauf.lauf(new String[] {"--properties", datei.toString()},
                new PrintStream(aus, true, StandardCharsets.UTF_8),
                new PrintStream(fehler, true, StandardCharsets.UTF_8));
        String text = fehler.toString(StandardCharsets.UTF_8);
        assertEquals(1, code, text);
        assertTrue(text.startsWith("SchemaLauf: "), text);
        for (String geheim : new String[] {"127.0.0.1", ":1", "niemand35", "kennwort35"}) {
            assertFalse(text.contains(geheim), text);
        }
    }
}
