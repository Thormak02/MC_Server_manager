package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Berufsangabe;
import de.freimarken.kern.Berufsverzeichnis;
import de.freimarken.kern.Handelswerte;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Der Leser des direkten Handels")
class HandelslisteTest {

    private static YamlConfiguration yaml(String text) {
        return YamlConfiguration.loadConfiguration(new StringReader(text));
    }

    @Test
    @DisplayName("1 - die AUSGELIEFERTE config.yml ergibt genau die Vorgabe, klaglos")
    void ausgelieferteDatei() throws Exception {
        try (var strom = Handelsliste.class.getResourceAsStream("/config.yml")) {
            var gelesen = Handelsliste.ausKonfiguration(YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8)));

            assertEquals(List.of(), gelesen.klagen());
            assertEquals(Handelswerte.VORGABE, gelesen.werte());
            assertEquals(List.of("Direkter Handel: Von 1.000 Mark bleiben dem, der sie"
                    + " bekommt, 950 (5 Prozent Gebuehr). Gehandelt wird ueberall, nach jeder"
                    + " Aenderung ist das Bestaetigen 3 Sekunden gesperrt. Betragstasten: 1,"
                    + " 10, 100, 1.000, 10.000, 100.000."), gelesen.bericht());
        }
    }

    @Test
    @DisplayName("2 - jede Zeile kommt an, auch durch den Gesamtleser")
    void eingetragen() {
        assertEquals(new Handelswerte(false, 7, 16L, 9L, 90L, List.of(5L, 2L)),
                Wirtschaftsliste.ausKonfiguration(yaml("""
                        spielerhandel:
                          an: false
                          marktgebuehr-prozent: 7
                          reichweite-bloecke: 16
                          sperre-nach-aenderung-sekunden: 9
                          anfrage-gueltig-sekunden: 90
                          mark-tasten: [5, 2]
                        """), Berufsverzeichnis.ausAngaben(
                                List.of(new Berufsangabe("bergmann", null))))
                        .werte().spielerhandel());
    }

    @Test
    @DisplayName("3 - ohne den Abschnitt gilt die Vorgabe, und der Bericht nennt jede Zeile")
    void fehlend() {
        var gelesen = Handelsliste.ausKonfiguration(yaml("wirtschaft:\n  x: 1\n"));

        assertEquals(List.of(), gelesen.klagen());
        assertEquals(Handelswerte.VORGABE, gelesen.werte());
        assertTrue(gelesen.bericht().getFirst().startsWith("6 von 6 Zeilen des direkten"
                + " Handels fehlen"), gelesen.bericht().toString());
    }

    @Test
    @DisplayName("4 - jede kaputte Zeile wird einzeln beklagt, und fuer sie gilt die Vorgabe")
    void kaputt() {
        var gelesen = Handelsliste.ausKonfiguration(yaml("""
                spielerhandel:
                  an: ja
                  marktgebuehr-prozent: 51
                  reichweite-bloecke: -1
                  sperre-nach-aenderung-sekunden: 31
                  anfrage-gueltig-sekunden: 9
                  mark-tasten: 100
                """));

        assertEquals(Handelswerte.VORGABE, gelesen.werte());
        assertEquals(List.of(Handelswerte.PFAD_AN, Handelswerte.PFAD_GEBUEHR,
                        Handelswerte.PFAD_REICHWEITE, Handelswerte.PFAD_SPERRE,
                        Handelswerte.PFAD_ANFRAGE, Handelswerte.PFAD_MARKTASTEN),
                gelesen.klagen().stream().map(klage -> klage.split(" ")[0]).toList());
    }

    @Test
    @DisplayName("5 - eine kaputte Taste faellt heraus, die neunte auch, und eine leere Liste gilt")
    void tasten() {
        var gelesen = Handelsliste.ausKonfiguration(yaml("""
                spielerhandel:
                  mark-tasten: [1, 0, 1.000, "5", 2, 3, 4, 5, 6, 7, 8, 9]
                """));

        assertEquals(List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L), gelesen.werte().markTasten());
        assertEquals(4, gelesen.klagen().size(), gelesen.klagen().toString());

        var leer = Handelsliste.ausKonfiguration(yaml("spielerhandel:\n  mark-tasten: []\n"));
        assertEquals(List.of(), leer.werte().markTasten());
        assertEquals(List.of(), leer.klagen());
    }
}
