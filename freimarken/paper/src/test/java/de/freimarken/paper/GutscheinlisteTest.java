package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Berufsangabe;
import de.freimarken.kern.Berufsverzeichnis;
import de.freimarken.kern.Gutscheinwerte;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Leser des Abschnitts {@code gutschein:} (Gutachten g4, Fund 1).
 *
 * <p>Moeglich ohne laufenden Server, weil {@code YamlConfiguration} reine Dateiarbeit ist.
 */
@DisplayName("Der Leser der Gutscheinwache")
class GutscheinlisteTest {

    private static Gutscheinliste.Ergebnis lies(String yaml) {
        return Gutscheinliste.ausKonfiguration(
                YamlConfiguration.loadConfiguration(new StringReader(yaml)));
    }

    @Test
    @DisplayName("1 - die AUSGELIEFERTE config.yml ergibt genau die Vorgabe, klaglos")
    void ausgelieferteDatei() throws Exception {
        YamlConfiguration datei;
        try (var strom = Gutscheinliste.class.getResourceAsStream("/config.yml")) {
            datei = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
        }

        var gelesen = Gutscheinliste.ausKonfiguration(datei);

        assertEquals(List.of(), gelesen.klagen());
        assertEquals(Gutscheinwerte.VORGABE, gelesen.werte(),
                "die ausgelieferte Form IST die Vorgabe - sonst gilt beim Erststart"
                        + " etwas anderes als beim Rueckfall");
        assertEquals(List.of("Gutscheinwache: ein Gutscheincode wird im Chat und in 4"
                        + " Befehl(en) abgefangen: me, say, teammsg, tm."), gelesen.bericht());
    }

    @Test
    @DisplayName("2 - eingetragene Namen in EINER Form, mit Namensraum, und die Rechenprobe nennt sie")
    void eingetragen() {
        var gelesen = lies("""
                gutschein:
                  wache-befehle:
                    - /ME
                    - chat:rundruf
                """);

        assertEquals(List.of(), gelesen.klagen());
        assertEquals(List.of("me", "rundruf"), gelesen.werte().wacheBefehle());
        assertTrue(gelesen.werte().bewachtBefehl("/chat:rundruf x"));
        assertTrue(gelesen.bericht().contains("Gutscheinwache: ein Gutscheincode wird im"
                + " Chat und in 2 Befehl(en) abgefangen: me, rundruf."),
                gelesen.bericht().toString());
    }

    @Test
    @DisplayName("3 - eine FEHLENDE Liste gibt die Vorgabe und sagt es")
    void fehlend() {
        // Bukkit unterscheidet "fehlt" nicht von "ohne Wert" - die Zeile nennt beides.
        for (String yaml : new String[] {"wirtschaft:\n  x: 1\n", "gutschein:\n  wache-befehle:\n"}) {
            var gelesen = lies(yaml);
            assertEquals(List.of(), gelesen.klagen(), yaml);
            assertEquals(Gutscheinwerte.VORGABE, gelesen.werte(), yaml);
            assertTrue(gelesen.bericht().get(0).startsWith(Gutscheinwerte.PFAD_WACHE_BEFEHLE
                    + " fehlt oder hat keinen Wert"), gelesen.bericht().toString());
        }
    }

    @Test
    @DisplayName("4 - eine AUSDRUECKLICH leere Liste gilt und wird gemeldet")
    void leer() {
        var gelesen = lies("gutschein:\n  wache-befehle: []\n");

        assertEquals(List.of(), gelesen.klagen());
        assertEquals(List.of(), gelesen.werte().wacheBefehle());
        assertTrue(gelesen.bericht().get(0).startsWith(Gutscheinwerte.PFAD_WACHE_BEFEHLE
                + " ist leer"), gelesen.bericht().toString());
        assertTrue(gelesen.bericht().contains(
                "Gutscheinwache: ein Gutscheincode wird nur im Chat abgefangen."),
                gelesen.bericht().toString());
    }

    @Test
    @DisplayName("5 - ein kaputter Eintrag wird einzeln uebersprungen, kein Wurf")
    void kaputterEintrag() {
        var gelesen = lies("""
                gutschein:
                  wache-befehle:
                    - me
                    - ""
                    - "minecraft:"
                    - say
                """);

        assertEquals(List.of("me", "say"), gelesen.werte().wacheBefehle());
        assertEquals(2, gelesen.klagen().size(), gelesen.klagen().toString());
        for (String klage : gelesen.klagen()) {
            assertTrue(klage.startsWith(Gutscheinwerte.PFAD_WACHE_BEFEHLE), klage);
        }
    }

    @Test
    @DisplayName("6 - keine Liste: Klage und die Vorgabe")
    void keineListe() {
        var gelesen = lies("gutschein:\n  wache-befehle: me\n");

        assertEquals(Gutscheinwerte.VORGABE, gelesen.werte());
        assertEquals(1, gelesen.klagen().size(), gelesen.klagen().toString());
        assertTrue(gelesen.klagen().get(0).startsWith(Gutscheinwerte.PFAD_WACHE_BEFEHLE
                + " ist \"me\""), gelesen.klagen().get(0));
    }

    @Test
    @DisplayName("7 - der Gesamtleser traegt die Liste weiter")
    void gesamtleser() {
        // Ohne die Zeile in Wirtschaftsliste laese dieser Leser richtig, und die Wache
        // bekaeme trotzdem die Vorgabe.
        var gelesen = Wirtschaftsliste.ausKonfiguration(YamlConfiguration.loadConfiguration(
                new StringReader("gutschein:\n  wache-befehle: [rundruf]\n")),
                Berufsverzeichnis.ausAngaben(List.of(new Berufsangabe("bergmann", null))));
        assertEquals(List.of("rundruf"), gelesen.werte().gutschein().wacheBefehle());
    }

    @Test
    @DisplayName("8 - der Befehl zum Einloesen wird in jeder Gestalt uebersprungen und geklagt, der Rest bleibt")
    void einloesebefehl() {
        // Bewacht, braeche die Wache jedes /gutschein CODE ab (Gutachten j1, Fund 3).
        // rundruf steht mit Absicht darin und ist nicht in der Vorgabe: Fiele der Leser
        // auf die Vorgabe zurueck, statt den Eintrag einzeln zu ueberspringen, stuende hier
        // me, say, teammsg, tm.
        var gelesen = lies("""
                gutschein:
                  wache-befehle:
                    - me
                    - gutschein
                    - GUTSCHEIN
                    - freimarken:gutschein
                    - rundruf
                """);

        assertEquals(List.of("me", "rundruf"), gelesen.werte().wacheBefehle());
        assertFalse(gelesen.werte().bewachtBefehl("/gutschein ABCD-EFGH-JKLM-NPQR"));
        assertTrue(gelesen.werte().bewachtBefehl("/me ABCD-EFGH-JKLM-NPQR"));
        String hinten = " - das ist /gutschein, der Befehl zum Einloesen. Bewacht, braeche"
                + " die Wache jedes Einloesen ab. Er wird uebersprungen.";
        assertEquals(List.of(
                "gutschein.wache-befehle enthaelt den Eintrag \"gutschein\"" + hinten,
                "gutschein.wache-befehle enthaelt den Eintrag \"GUTSCHEIN\"" + hinten,
                "gutschein.wache-befehle enthaelt den Eintrag \"freimarken:gutschein\""
                        + hinten), gelesen.klagen());
        assertTrue(gelesen.bericht().contains("Gutscheinwache: ein Gutscheincode wird im"
                + " Chat und in 2 Befehl(en) abgefangen: me, rundruf."),
                gelesen.bericht().toString());
    }
}
