package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Verknuepfwerte;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Leser des Abschnitts {@code verknuepfung:} (Schritt 17).
 *
 * <p>Moeglich ohne laufenden Server, weil {@code YamlConfiguration} reine Dateiarbeit ist.
 */
@DisplayName("Der Leser der Verknuepfung")
class VerknuepflisteTest {

    private static Verknuepfliste.Ergebnis lies(String yaml) {
        return Verknuepfliste.ausKonfiguration(
                YamlConfiguration.loadConfiguration(new StringReader(yaml)));
    }

    @Test
    @DisplayName("1 - die AUSGELIEFERTE config.yml ergibt genau die Vorgabe, klaglos")
    void ausgelieferteDatei() throws Exception {
        YamlConfiguration datei;
        try (var strom = Verknuepfliste.class.getResourceAsStream("/config.yml")) {
            datei = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
        }

        var gelesen = Verknuepfliste.ausKonfiguration(datei);

        assertEquals(List.of(), gelesen.klagen());
        assertEquals(Verknuepfwerte.VORGABE, gelesen.werte(),
                "die ausgelieferte Form IST die Vorgabe - sonst gilt beim Erststart"
                        + " etwas anderes als beim Rueckfall");
    }

    @Test
    @DisplayName("2 - die Rechenprobe steht im Bericht, mit Frist UND Adresse")
    void rechenprobeImBericht() {
        // IM BERICHT und nicht als eigene Startzeile: Der Bericht kommt auch bei jedem
        // Neuladen, und eine Adresse ist am ehesten falsch, kurz nachdem jemand sie
        // geaendert hat.
        var gelesen = lies("""
                verknuepfung:
                  frist-minuten: 7
                  adresse: "https://a.test/v"
                """);

        assertEquals(List.of(), gelesen.klagen());
        assertEquals(new Verknuepfwerte(7, "https://a.test/v"), gelesen.werte());
        assertTrue(gelesen.bericht().contains("Verknuepfung: /verknuepfen gibt einen Code"
                        + " fuer 7 Minute(n); eingeloest wird er unter https://a.test/v."),
                gelesen.bericht().toString());
    }

    @Test
    @DisplayName("3 - ein FEHLENDER Abschnitt gibt die Vorgabe und sagt es")
    void fehlenderAbschnitt() {
        var gelesen = lies("wirtschaft:\n  x: 1\n");

        assertEquals(List.of(), gelesen.klagen());
        assertEquals(Verknuepfwerte.VORGABE, gelesen.werte());
        assertTrue(gelesen.bericht().get(0).startsWith("Nicht in der Datei"),
                gelesen.bericht().toString());
    }

    @Test
    @DisplayName("4 - eine unbrauchbare Frist wird beklagt, und die ADRESSE bleibt")
    void unbrauchbareFrist() {
        // Je Wert einzeln: Ein Tippfehler in der Frist soll die eingestellte Adresse
        // nicht mitnehmen.
        for (String frist : new String[] {"0", "61", "2.5", "\"zehn\"", "4294967306"}) {
            var gelesen = lies("verknuepfung:\n  frist-minuten: " + frist
                    + "\n  adresse: \"https://a.test/v\"\n");

            assertEquals(1, gelesen.klagen().size(), frist + ": " + gelesen.klagen());
            assertTrue(gelesen.klagen().get(0).startsWith(Verknuepfwerte.PFAD_FRIST),
                    gelesen.klagen().get(0));
            assertEquals(new Verknuepfwerte(10, "https://a.test/v"), gelesen.werte(),
                    frist);
        }
    }

    @Test
    @DisplayName("5 - eine unbrauchbare Adresse wird beklagt, und die FRIST bleibt")
    void unbrauchbareAdresse() {
        for (String adresse : new String[] {"\"die-freimarken.de\"", "\"https://a b\"",
                "12", "\"\""}) {
            var gelesen = lies("verknuepfung:\n  frist-minuten: 5\n  adresse: "
                    + adresse + "\n");

            assertEquals(1, gelesen.klagen().size(), adresse + ": " + gelesen.klagen());
            assertTrue(gelesen.klagen().get(0).startsWith(Verknuepfwerte.PFAD_ADRESSE),
                    gelesen.klagen().get(0));
            assertEquals(Verknuepfwerte.VORGABE.mitFrist(5), gelesen.werte(), adresse);
        }
    }

    @Test
    @DisplayName("6 - eine lange Frist steht als Ungereimtheit im Bericht")
    void langeFristImBericht() {
        var gelesen = lies("verknuepfung:\n  frist-minuten: 45\n");

        assertEquals(List.of(), gelesen.klagen());
        assertTrue(gelesen.bericht().stream()
                        .anyMatch(zeile -> zeile.startsWith(Verknuepfwerte.PFAD_FRIST + " ist 45")),
                gelesen.bericht().toString());
    }
}
