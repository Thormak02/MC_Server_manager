package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn E43 - Tore fuer Vogtei und Stollenberg [12.12.2026].
 *
 * <p>Die gebaute Stadt Altfurt hat beide Tore schon: Sie stehen im Westtor, und die
 * Lieferung bringt eine tore.yml mit zehn Toren. Nur die flache Vorgabe des Jars (vier
 * Torhaeuser, acht Nischen) hat fuer beide keine Nische. Diese Proben halten fest, dass
 * am Tor dieselbe Zutrittsregel gilt wie bei {@code /warp} - die Vogtei bleibt den
 * Foerderern - und dass die Datei das so sagt.
 */
class BahnE43Test {

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private static YamlConfiguration ausgelieferteKonfiguration() throws IOException {
        try (InputStream strom = BahnE43Test.class.getResourceAsStream("/config.yml")) {
            assertNotNull(strom, "config.yml liegt nicht im Klassenpfad");
            return YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
        }
    }

    private static String ausgelieferterText(String name) throws IOException {
        try (InputStream strom = BahnE43Test.class.getResourceAsStream("/" + name)) {
            assertNotNull(strom, name + " liegt nicht im Klassenpfad");
            return new String(strom.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static Path datei(String name) {
        return Quellen.alle().stream()
                .filter(pfad -> pfad.getFileName().toString().equals(name))
                .findFirst().orElseThrow(() -> new AssertionError("nicht gefunden: " + name));
    }

    private static Weltangabe welt(Weltenliste.Ergebnis liste, String name) {
        return liste.welten().stream().filter(w -> w.name().equals(name)).findFirst()
                .orElseThrow(() -> new AssertionError("keine Welt " + name));
    }

    @Test
    @DisplayName("43e-1 Vogtei am Tor: die AUSGELIEFERTE vogtei-Angabe sperrt ohne"
            + " freimarken.welt.vogtei und laesst mit ihm durch; Stollenberg steht jedem offen")
    void vogteiBleibtDenFoerderern() throws IOException {
        var welten = Weltenliste.ausKonfiguration(
                ausgelieferteKonfiguration().getConfigurationSection("welten"),
                "markstadt", "freistaedte", "hafenwerder", "wolkenwerder");
        assertEquals(List.of(), welten.klagen(), "die Welten lesen sauber");
        Weltangabe vogtei = welt(welten, "vogtei");
        Weltangabe stollenberg = welt(welten, "stollenberg");

        assertTrue(Zutrittsregel.pruefe(vogtei, recht -> false).isPresent(),
                "ohne Weltrecht darf niemand durch das Vogtei-Tor");
        assertEquals(Optional.empty(), Zutrittsregel.pruefe(vogtei,
                        Set.of(Zutrittsregel.VORSILBE_WELT + "vogtei")::contains),
                "mit freimarken.welt.vogtei (Foerderer, Stifter) geht es durch");
        assertEquals(Optional.empty(), Zutrittsregel.pruefe(stollenberg, recht -> false),
                "Stollenberg ist fuer jeden offen");
    }

    @Test
    @DisplayName("43e-2 Verdrahtung: das Tor reist nur ueber die Reise des Plugins, die"
            + " den Zutritt fragt - keine zweite Regel am Tor")
    void torFragtDieselbeRegel() {
        String torwache = Quellen.text(datei("Torwache.java"));
        assertTrue(torwache.contains(
                "reise.fuehre(ereignis.getPlayer(), ziel, eintrag.getKey(), tor);"),
                "das Tor uebergibt an die Reise");
        assertFalse(torwache.contains(".teleport"), "das Tor springt nicht selbst");
        assertFalse(torwache.contains("Zutrittsregel"), "keine zweite Regel am Tor");

        String plugin = Quellen.text(datei("FreimarkenPlugin.java"));
        assertTrue(plugin.contains("torwache = new Torwache(ankunftswelt, welten, torbuch, reise);"),
                "die Torwache bekommt DIESELBE Reise wie /warp");
        assertTrue(plugin.contains("(wer, welt) -> Zutrittsregel.pruefe("),
                "und diese Reise fragt die Zutrittsregel");

        String reise = Quellen.text(datei("Reise.java"));
        assertTrue(reise.contains(
                "zutritt.absage(spieler, ziel == null ? null : ziel.getWorld());"),
                "der Kern der Reise fragt den Zutritt vor dem Sprung");
    }

    @Test
    @DisplayName("43e-3 tore.yml-Kopf: nennt die gebaute Stadt mit dem Westtor fuer Vogtei"
            + " und Stollenberg und nicht mehr den Bundesmarkt")
    void kopfNenntDasWesttor() throws IOException {
        String datei = ausgelieferterText(Torbuch.DATEI);
        assertTrue(datei.contains("# DIE TORE IN ALTFURT\n"), "Ueberschrift");
        assertTrue(datei.contains("# Vogtei und Stollenberg stehen dort im Westtor"),
                "die gebaute Stadt hat beide Tore im Westtor");
        assertFalse(datei.contains("AM BUNDESMARKT"), "die Tore stehen nicht am Markt");
        for (String name : List.of("sprache-vorlage.yml", "plugin.yml")) {
            assertFalse(ausgelieferterText(name).contains("TORE AM BUNDESMARKT"), name);
        }
    }
}
