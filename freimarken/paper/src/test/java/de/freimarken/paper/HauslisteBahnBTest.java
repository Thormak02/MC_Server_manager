package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hauswerte;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Leser {@code hausmiete:} [08.12.2026, D1]: Datei, Altfurt-Haeuser, Fehleingaben. */
class HauslisteBahnBTest {

    private static YamlConfiguration lies(String pfad) throws Exception {
        try (var strom = HauslisteBahnBTest.class.getResourceAsStream(pfad)) {
            assertNotNull(strom, pfad + " liegt nicht im Klassenpfad");
            return YamlConfiguration.loadConfiguration(new InputStreamReader(strom,
                    StandardCharsets.UTF_8));
        }
    }

    private static YamlConfiguration text(String yaml) throws Exception {
        YamlConfiguration c = new YamlConfiguration();
        c.loadFromString(yaml);
        return c;
    }

    @Test
    @DisplayName("31la - Die ausgelieferte config.yml: Werte wie die Vorgabe, keine Klage, keine Haeuser")
    void ausgelieferteDatei() throws Exception {
        YamlConfiguration datei = lies("/config.yml");
        Hausliste.Ergebnis e = Hausliste.ausKonfiguration(datei);
        assertEquals(List.of(), e.klagen());
        assertEquals(Hauswerte.VORGABE, e.werte());
        Hausliste.Orte orte = Hausliste.orte(datei);
        assertEquals(List.of(), orte.haeuser());
        assertEquals(List.of(), orte.klagen());
    }

    @Test
    @DisplayName("31lb - Die 12 Haeuser aus config-altfurt.yml: ohne Klage im Verzeichnis")
    void altfurt() throws Exception {
        YamlConfiguration datei = lies("/de/freimarken/paper/hausmiete-altfurt.yml");
        Hausliste.Orte orte = Hausliste.orte(datei);
        assertEquals(List.of(), orte.klagen());
        assertEquals(12, orte.haeuser().size());
        Hausverzeichnis.Ergebnis v = Hausverzeichnis.pruefe(orte.haeuser(),
                Hauswerte.VORGABE.stufen().keySet(), List.of());
        assertEquals(List.of(), v.klagen());
        assertEquals(12, v.verzeichnis().anzahl());
        Haus anker = v.verzeichnis().mitSchluessel("goldener-anker");
        assertEquals("patrizier", anker.stufe());
        assertEquals("altfurt", anker.welt());
        assertEquals(2, anker.tueren().size());
        assertEquals(270, anker.heimBlick());
        assertTrue(anker.enthaelt(40, -50, 35));
    }

    @Test
    @DisplayName("31lc - Unbekannte Hausschluessel werden uebergangen, kaputter Bauraum verworfen")
    void fehleingaben() throws Exception {
        YamlConfiguration c = text("""
                hausmiete:
                  welt: altfurt
                  haeuser:
                    gut:
                      stufe: hof
                      bauraum: [[0, 0, 0, 3, 3, 3]]
                      kisten: [[1, 1, 1]]
                    kaputt:
                      stufe: hof
                      bauraum: [[0, 0, 0, 3]]
                    leer:
                      stufe: hof
                """);
        Hausliste.Orte orte = Hausliste.orte(c);
        assertEquals(List.of("gut"), orte.haeuser().stream().map(Haus::schluessel).toList());
        assertEquals(2, orte.klagen().size(), orte.klagen().toString());
    }

    @Test
    @DisplayName("31ld - Ein grosser Mietsprung ohne Bestaetigung wird verworfen")
    void sprung() throws Exception {
        YamlConfiguration c = text("""
                hausmiete:
                  stufen:
                    patrizier:
                      miete-je-woche: 500000
                    hof:
                      miete-je-woche: 40000
                """);
        Hausliste.Ergebnis e = Hausliste.ausKonfiguration(c);
        assertEquals(100_000L, e.werte().stufen().get("patrizier"));
        assertEquals(40_000L, e.werte().stufen().get("hof"));
        assertEquals(1, e.klagen().size(), e.klagen().toString());
        assertTrue(e.klagen().get(0).contains("hausmiete-patrizier"));
    }
}
