package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Berichtswerte;
import de.freimarken.kern.Berufsangabe;
import de.freimarken.kern.Berufsverzeichnis;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Der Leser des Wirtschaftsberichts")
class BerichtslisteTest {

    private static YamlConfiguration yaml(String text) {
        return YamlConfiguration.loadConfiguration(new StringReader(text));
    }

    @Test
    @DisplayName("1 - die AUSGELIEFERTE config.yml ergibt genau die Vorgabe, klaglos")
    void ausgelieferteDatei() throws Exception {
        try (var strom = Berichtsliste.class.getResourceAsStream("/config.yml")) {
            var gelesen = Berichtsliste.ausKonfiguration(YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8)));

            assertEquals(List.of(), gelesen.klagen());
            assertEquals(Berichtswerte.VORGABE, gelesen.werte());
            assertEquals(List.copyOf(Berichtswerte.VORGABE.warenkorb().keySet()),
                    List.copyOf(gelesen.werte().warenkorb().keySet()), "auch die Reihenfolge");
            assertEquals(List.of("Wirtschaftsbericht: Jede Zahl fasst mindestens 3 Konten"
                    + " zusammen. Im Warenkorb: Diamant, Eisenbarren, Goldbarren, Eichenstamm,"
                    + " Stein, Weizen."), gelesen.bericht());
        }
    }

    @Test
    @DisplayName("2 - jede Zeile kommt an, auch durch den Gesamtleser")
    void eingetragen() {
        assertEquals(new Berichtswerte(5, Map.of("cod", "Kabeljau")),
                Wirtschaftsliste.ausKonfiguration(yaml("""
                        bericht:
                          mindestens-konten: 5
                          warenkorb:
                            cod: Kabeljau
                        """), Berufsverzeichnis.ausAngaben(
                                List.of(new Berufsangabe("bergmann", null))))
                        .werte().bericht());
    }

    @Test
    @DisplayName("3 - ohne den Abschnitt gilt die Vorgabe, und der Bericht nennt jede Zeile")
    void fehlend() {
        var gelesen = Berichtsliste.ausKonfiguration(yaml("wirtschaft:\n  x: 1\n"));

        assertEquals(List.of(), gelesen.klagen());
        assertEquals(Berichtswerte.VORGABE, gelesen.werte());
        assertTrue(gelesen.bericht().getFirst().startsWith("2 von 2 Zeilen des"
                + " Wirtschaftsberichts fehlen"), gelesen.bericht().toString());
    }

    @Test
    @DisplayName("4 - unter drei Konten geht es nicht, und was kein Warenkorb ist, auch nicht")
    void kaputt() {
        var gelesen = Berichtsliste.ausKonfiguration(yaml("""
                bericht:
                  mindestens-konten: 2
                  warenkorb: [diamond]
                """));

        assertEquals(Berichtswerte.VORGABE, gelesen.werte());
        assertEquals(List.of(Berichtswerte.PFAD_MINDESTENS_KONTEN, Berichtswerte.PFAD_WARENKORB),
                gelesen.klagen().stream().map(klage -> klage.split(" ")[0]).toList());
    }

    @Test
    @DisplayName("5 - eine kaputte Ware kostet nur sich selbst, ein leerer Korb gilt")
    void waren() {
        var gelesen = Berichtsliste.ausKonfiguration(yaml("""
                bericht:
                  mindestens-konten: 3
                  warenkorb:
                    stone: "Stein"
                    diamant: "Diamant"
                    Diamond: "Diamant"
                    granite: "stein"
                    dirt: " "
                    wheat: "Weizen"
                """));

        assertEquals(Map.of("stone", "Stein", "wheat", "Weizen"), gelesen.werte().warenkorb());
        assertEquals(4, gelesen.klagen().size(), gelesen.klagen().toString());

        var leer = Berichtsliste.ausKonfiguration(yaml("bericht:\n  warenkorb: {}\n"));
        assertEquals(Map.of(), leer.werte().warenkorb());
        assertEquals(List.of(), leer.klagen());
        assertTrue(leer.bericht().getLast().endsWith("Im Warenkorb: nichts."),
                leer.bericht().toString());
    }
}
