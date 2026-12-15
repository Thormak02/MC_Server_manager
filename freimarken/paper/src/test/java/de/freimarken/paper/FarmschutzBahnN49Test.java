package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Farmregel;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Naehte der Runde 49 [13.12.2026, N49] - Geruest ohne Verhalten. */
class FarmschutzBahnN49Test {

    private static YamlConfiguration ausgeliefert() throws Exception {
        try (var ein = FarmschutzBahnN49Test.class.getClassLoader()
                .getResourceAsStream("config.yml")) {
            assertNotNull(ein, "config.yml liegt nicht in der Jar");
            return YamlConfiguration.loadConfiguration(
                    new InputStreamReader(ein, StandardCharsets.UTF_8));
        }
    }

    @Test
    @DisplayName("N49-1: eine frische Fassade (ohne Werte und Sprache) laeuft wie vor R49 -"
            + " die echten Proben stehen in FarmschutzBahnC49Test")
    void fassadeTutNichts() {
        Farmschutz f = new Farmschutz();
        for (Farmregel regel : Farmregel.values()) {
            assertFalse(f.gilt(null, regel), regel.schluessel());
        }
        assertTrue(f.erlaubt(null));
        assertNull(f.spielerHinter(null));
        assertFalse(f.hatAngehalten(null));
        // melde und merkeAngehalten sind still - auch ohne jeden Wert.
        f.melde(Farmregel.ERTRAG, null, null, null, null);
        f.merkeAngehalten(null);
        assertFalse(f.hatAngehalten(null));
    }

    @Test
    @DisplayName("N49-2: die Marken freimarken:erbauer und freimarken:vanilla")
    void marken() {
        assertEquals("freimarken:erbauer", Farmschutz.ERBAUER.asString());
        assertEquals("freimarken:vanilla", Farmschutz.VANILLA.asString());
    }

    @Test
    @DisplayName("N49-3: der Elite-Haken tut ab Werk nichts")
    void elitehakenTutNichts() {
        assertFalse(Elitehaken.KEINER.werteAuf(null, "hauptmann", "hochwald"));
    }

    @Test
    @DisplayName("N49-4: farmschutz in der ausgelieferten config.yml - Nutzerentscheide 13.12.")
    void kopfzeilenDerDatei() throws Exception {
        ConfigurationSection f = ausgeliefert().getConfigurationSection("farmschutz");
        assertNotNull(f, "farmschutz fehlt in der config.yml");
        // Jeder Name ist bekannt, und die Liste ist genau die Vorgabe der Regeln.
        List<String> klagen = new ArrayList<>();
        List<String> namen = new ArrayList<>();
        for (String name : f.getStringList("regeln")) {
            Farmregel regel = Farmregel.vonName(name, "farmschutz.regeln", klagen);
            if (regel != null) {
                namen.add(regel.schluessel());
            }
        }
        assertEquals(List.of(), klagen);
        assertEquals(Farmregel.namenAbWerk(), namen);
        // Beim Dorf ab Werk NUR rabatt.
        List<String> dorf = new ArrayList<>();
        for (String name : namen) {
            if (Farmregel.vonName(name, "x", null).bereich() == Farmregel.Bereich.DORF) {
                dorf.add(name);
            }
        }
        assertEquals(List.of("rabatt"), dorf);
        // Leer ab Werk: welten und farmgebiete; der Spawner-Vorrat 64.
        assertTrue(f.isConfigurationSection("welten"));
        assertTrue(f.getConfigurationSection("welten").getKeys(false).isEmpty());
        assertTrue(f.isConfigurationSection("farmgebiete"));
        assertTrue(f.getConfigurationSection("farmgebiete").getKeys(false).isEmpty());
        assertEquals(64, f.getInt("spawner.vorrat"));
        assertEquals(24, f.getInt("hinweis.umkreis"));
        assertEquals(60, f.getInt("hinweis.chunk-sekunden"));
        assertEquals(120, f.getInt("hinweis.spieler-sekunden"));
        assertEquals("poof", f.getString("hinweis.partikel"));
    }
}
