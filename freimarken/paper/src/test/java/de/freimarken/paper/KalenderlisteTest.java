package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Berufsangabe;
import de.freimarken.kern.Berufsverzeichnis;
import de.freimarken.kern.Terminwerte;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Der Leser des Kalenders")
class KalenderlisteTest {

    private static YamlConfiguration yaml(String text) {
        return YamlConfiguration.loadConfiguration(new StringReader(text));
    }

    @Test
    @DisplayName("1 - die AUSGELIEFERTE config.yml ergibt genau die Vorgabe, klaglos")
    void ausgelieferteDatei() throws Exception {
        try (var strom = Kalenderliste.class.getResourceAsStream("/config.yml")) {
            var gelesen = Kalenderliste.ausKonfiguration(YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8)));

            assertEquals(List.of(), gelesen.klagen());
            assertEquals(Terminwerte.VORGABE, gelesen.werte());
            assertEquals(List.of("Kalender: Ein Termin dauert 60 Minuten, wenn niemand etwas"
                    + " anderes sagt. Angesagt wird er 60, 10, 0 Minuten vorher. Preise:"
                    + " hoechstens 10.000 Mark am Tag, ueber alle Termine zusammen."), gelesen.bericht());
        }
    }

    @Test
    @DisplayName("2 - jede Zeile kommt an, auch durch den Gesamtleser")
    void eingetragen() {
        assertEquals(new Terminwerte(List.of(5, 1440), 20_160, 500, 50, 50_000L),
                Wirtschaftsliste.ausKonfiguration(yaml("""
                        wirtschaft:
                          sprung-bestaetigt:
                            kalender-preisgeld: "10000 -> 50000"
                        kalender:
                          ansage-minuten: [5, 1440]
                          dauer-minuten: 20160
                          hoechstens-offen: 500
                          zeilen: 50
                          preisgeld-je-tag: 50000
                        """), Berufsverzeichnis.ausAngaben(
                                List.of(new Berufsangabe("bergmann", null))))
                        .werte().kalender());
    }

    @Test
    @DisplayName("3 - ohne den Abschnitt gilt die Vorgabe, und der Bericht nennt jede Zeile")
    void fehlend() {
        var gelesen = Kalenderliste.ausKonfiguration(yaml("wirtschaft:\n  x: 1\n"));

        assertEquals(List.of(), gelesen.klagen());
        assertEquals(Terminwerte.VORGABE, gelesen.werte());
        assertTrue(gelesen.bericht().getFirst().startsWith("5 von 5 Zeilen des Kalenders"
                + " fehlen"), gelesen.bericht().toString());
    }

    @Test
    @DisplayName("4 - jede kaputte Zeile wird einzeln beklagt, und fuer sie gilt die Vorgabe")
    void kaputt() {
        var gelesen = Kalenderliste.ausKonfiguration(yaml("""
                kalender:
                  ansage-minuten: 60
                  dauer-minuten: 20161
                  hoechstens-offen: 0
                  zeilen: 51
                  preisgeld-je-tag: -1
                """));

        assertEquals(Terminwerte.VORGABE, gelesen.werte());
        assertEquals(List.of(Terminwerte.PFAD_ANSAGE, Terminwerte.PFAD_DAUER,
                        Terminwerte.PFAD_HOECHSTENS_OFFEN, Terminwerte.PFAD_ZEILEN,
                        Terminwerte.PFAD_PREISGELD),
                gelesen.klagen().stream().map(klage -> klage.split(" ")[0]).toList());
    }

    @Test
    @DisplayName("5 - ohne die Bestaetigung bleibt das Preisgeld, wie es ausgeliefert ist")
    void preisgeldOhneBestaetigung() {
        var gelesen = Wirtschaftsliste.ausKonfiguration(
                yaml("kalender:\n  preisgeld-je-tag: 50000\n"), Berufsverzeichnis.ausAngaben(
                        List.of(new Berufsangabe("bergmann", null))));

        assertEquals(10_000L, gelesen.werte().kalender().preisgeldJeTag());
        assertEquals(1, gelesen.klagen().size(), gelesen.klagen().toString());
        assertTrue(gelesen.klagen().getFirst().contains("kalender-preisgeld: \"10000 -> 50000\""),
                gelesen.klagen().toString());
    }

    @Test
    @DisplayName("6 - eine kaputte Ansage faellt heraus, und eine leere Liste gilt")
    void ansagen() {
        var gelesen = Kalenderliste.ausKonfiguration(yaml("""
                kalender:
                  ansage-minuten: [0, -1, 1441, "5", 1.5, 1440]
                """));

        assertEquals(List.of(0, 1440), gelesen.werte().ansageMinuten());
        assertEquals(4, gelesen.klagen().size(), gelesen.klagen().toString());

        var leer = Kalenderliste.ausKonfiguration(yaml("kalender:\n  ansage-minuten: []\n"));
        assertEquals(List.of(), leer.werte().ansageMinuten());
        assertEquals(List.of(), leer.klagen());
        assertTrue(leer.bericht().getLast().contains("Angesagt wird er nicht."),
                leer.bericht().toString());
    }
}
