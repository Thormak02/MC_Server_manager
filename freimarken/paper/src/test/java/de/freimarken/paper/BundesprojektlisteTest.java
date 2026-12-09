package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bundesprojekt;
import de.freimarken.kern.Bundesprojektablage;
import de.freimarken.kern.Bundesprojektwerte;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Rennstrecke;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Abschnitt {@code bundesprojekte:} und die Tafel der Spendenhalle [07.12.2026, B2] -
 * Werte aus der Jar-Datei, der Ort in der Form der Bauseite ({@code config-altfurt.yml}).
 */
@DisplayName("Die Bundesprojektliste")
class BundesprojektlisteTest {

    private static YamlConfiguration datei(String... zeilen) {
        var gelesen = new YamlConfiguration();
        try {
            gelesen.loadFromString(String.join("\n", zeilen) + "\n");
        } catch (org.bukkit.configuration.InvalidConfigurationException kaputt) {
            throw new IllegalStateException("Die Probe tippt kein gueltiges YAML", kaputt);
        }
        return gelesen;
    }

    @Test
    @DisplayName("1 - die AUSGELIEFERTE config.yml ergibt die Vorgabe, klaglos und ohne Ort")
    void ausgelieferteDatei() throws Exception {
        try (var strom = Bundesprojektliste.class.getResourceAsStream("/config.yml")) {
            var gelesen = Bundesprojektliste.ausKonfiguration(YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8)),
                    Kosmetikwerte.VORGABE);
            assertEquals(List.of(), gelesen.klagen());
            assertEquals(Bundesprojektwerte.VORGABE, gelesen.werte());
            assertEquals("altfurt", gelesen.welt());
            assertEquals(Optional.empty(), gelesen.aushang(), "ohne Ort keine Tafel");
            assertEquals(Optional.empty(), gelesen.spendenstock());
        }
    }

    @Test
    @DisplayName("2 - die Form der Bauseite: welt, aushang, spendenstock, bossbar-radius")
    void formDerBauseite() {
        var gelesen = Bundesprojektliste.ausKonfiguration(datei(
                "bundesprojekte:",
                "  welt: altfurt",
                "  aushang: [10, -50, -40, 0]",
                "  spendenstock: [7, -52, -39]",
                "  bossbar-radius: 12"), Kosmetikwerte.VORGABE);
        assertEquals(List.of(), gelesen.klagen());
        assertEquals(Optional.of(new Rennstrecke.Punkt(10, -50, -40, 0f)), gelesen.aushang());
        assertEquals(Optional.of(new Jagdliste.Knopf(7, -52, -39)), gelesen.spendenstock());
        assertEquals(12, gelesen.bossbarRadius());
        assertEquals(Bundesprojektwerte.VORGABE, gelesen.werte(), "Spielwerte bleiben");
    }

    @Test
    @DisplayName("3 - ein Titel ohne Posten und eine 100 unter den Meilensteinen sind Klagen")
    void klagen() {
        var gelesen = Bundesprojektliste.ausKonfiguration(datei(
                "bundesprojekte:",
                "  meilensteine: [50, 100]",
                "  titel-stufen:",
                "    - { ab: 50000, kosmetik: \"titel-goenner\" }",
                "    - { ab: 90000, kosmetik: \"titel-gibtesnicht\" }",
                "  spendenstock: [7, -52]"), Kosmetikwerte.VORGABE);
        assertEquals(3, gelesen.klagen().size(), gelesen.klagen().toString());
        assertEquals(List.of(50), gelesen.werte().meilensteine());
        assertEquals(List.of(new Bundesprojektwerte.Titelstufe(50_000L, "titel-goenner")),
                gelesen.werte().titelStufen());
        assertEquals(Optional.empty(), gelesen.spendenstock());
    }

    @Test
    @DisplayName("4 - die Tafel: ueber 100 % steht die Zahl, der Balken ist voll, Spender mit Platz")
    void tafel() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        Bundesprojekt p = new Bundesprojekt(1L, "turm", "Leuchtturm", "", 1_000L, 1_400L,
                Bundesprojekt.Zustand.ERREICHT, false, Instant.EPOCH, Instant.EPOCH, null);
        UUID anna = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
        String text = Sprachprobe.nurText(net.kyori.adventure.text.Component.join(
                net.kyori.adventure.text.JoinConfiguration.newlines(),
                Spendenaushang.zeilen(sprache, Bundesprojektwerte.VORGABE, List.of(p),
                        Map.of(1L, List.of(new Bundesprojektablage.Spender(anna, 900L))),
                        wer -> "Anna")));
        assertTrue(text.contains("(140 %)"), text);
        assertTrue(text.contains("||||||||||||||||||||\n"), "voller Balken: " + text);
        assertTrue(text.contains("1. Anna"), text);
        assertTrue(text.contains("Erreicht"), text);
    }
}
