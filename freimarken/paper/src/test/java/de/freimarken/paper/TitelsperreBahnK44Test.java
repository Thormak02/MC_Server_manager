package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Titelsperre;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Titelsperre der ausgelieferten Dateien trifft keinen ausgelieferten Titel [K44
 * Behebung]. Ein Sperrwort, das einen verkauften Posten trifft, nimmt ihn auch denen
 * weg, die ihn bezahlt haben - geprueft werden Postenname UND Titelwort, wie im Plugin.
 */
class TitelsperreBahnK44Test {

    private YamlConfiguration lade(String name) throws Exception {
        try (var strom = getClass().getResourceAsStream("/" + name)) {
            assertTrue(strom != null, name + " liegt nicht im Klassenpfad");
            return YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
        }
    }

    @Test
    @DisplayName("44k-15 - config.yml titelsperre.woerter trifft keinen Titel unter kosmetik.posten")
    void dateiSperrtKeinenAusgeliefertenTitel() throws Exception {
        YamlConfiguration config = lade("config.yml");
        YamlConfiguration sprache = lade("sprache-vorlage.yml");
        List<String> woerter = config.getStringList("titelsperre.woerter");
        assertEquals(Titelsperre.VORGABE, woerter,
                "Datei und Programm bringen DIESELBE Liste");
        ConfigurationSection posten = config.getConfigurationSection(
                "muenzhaus.kosmetik.posten");
        assertTrue(posten != null, "muenzhaus.kosmetik.posten fehlt");
        List<String> getroffen = new ArrayList<>();
        int titel = 0;
        for (String schluessel : posten.getKeys(false)) {
            if (!"titel".equals(posten.getString(schluessel + ".art"))) {
                continue;
            }
            titel++;
            String wort = sprache.getString("muenzhaus.posten." + schluessel);
            Optional<String> treffer = Titelsperre.trifft(woerter, schluessel, wort);
            treffer.ifPresent(w -> getroffen.add(schluessel + " (" + w + ")"));
        }
        assertTrue(titel > 1, "die Datei hat Titel - sonst prueft die Probe nichts");
        assertEquals(List.of(), getroffen);
    }

    @Test
    @DisplayName("44k-15b - Quelltext: Titelsperre und Bauzaehlung (Deckel + Merker) sind im Plugin verdrahtet")
    void verdrahtet() throws Exception {
        String text = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        assertTrue(text.contains("kosmetikhaus.gibTitelsperre(this::titelGesperrt)"));
        assertTrue(text.contains("kosmetikstand.gibTitelsperre(this::titelGesperrt)"));
        assertTrue(text.contains("Bauzaehlung.deckel(wirtschaft.werte())"),
                "Deckel aus den verlangten Werten, nicht die Obergrenze der Bedingungsart");
        assertTrue(text.contains("baumerker.lies(wer, deckel,"), "Zaehlung je Spieler gemerkt");
    }
}
