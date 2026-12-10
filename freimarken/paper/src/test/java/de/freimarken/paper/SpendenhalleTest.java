package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bundesprojekt;
import de.freimarken.kern.Kosmetikwerte;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Spendenstock und Bossbar der Spendenhalle [07.12.2026, B2 F1/F2] - die Rechnungen ohne
 * Server, der Leser der Knopfbetraege und die Verdrahtung im Plugin.
 */
@DisplayName("Spendenhalle: Bossbar und Spendenstock")
class SpendenhalleTest {

    private static final Jagdliste.Knopf STOCK = new Jagdliste.Knopf(-2, -59, -53);

    @Test
    @DisplayName("Umkreis: der Rand zaehlt mit, ein Block weiter nicht; Mitte des Blocks")
    void umkreis() {
        // Mitte des Stocks: -1.5 / -58.5 / -52.5.
        assertTrue(Spendenhalle.imUmkreis(-1.5, -58.5, -52.5, STOCK, 12));
        assertTrue(Spendenhalle.imUmkreis(10.5, -58.5, -52.5, STOCK, 12), "genau 12");
        assertFalse(Spendenhalle.imUmkreis(11.5, -58.5, -52.5, STOCK, 12), "13");
        assertTrue(Spendenhalle.imUmkreis(-1.5, -46.5, -52.5, STOCK, 12), "12 nach oben");
        assertFalse(Spendenhalle.imUmkreis(-1.5, -45.5, -52.5, STOCK, 12), "13 nach oben");
        assertFalse(Spendenhalle.imUmkreis(-1.5, -58.5, -52.4, STOCK, 0), "Radius 0");
    }

    @Test
    @DisplayName("Anteil: 0 bis 1, ueber dem Ziel voll, nie negativ")
    void anteil() {
        assertEquals(0.0F, Spendenhalle.anteil(0L, 500_000L));
        assertEquals(0.25F, Spendenhalle.anteil(125_000L, 500_000L));
        assertEquals(1.0F, Spendenhalle.anteil(500_000L, 500_000L));
        assertEquals(1.0F, Spendenhalle.anteil(750_000L, 500_000L), "150 %");
        assertEquals(1.0F, Spendenhalle.anteil(Long.MAX_VALUE, 1L));
        assertEquals(0.0F, Spendenhalle.anteil(-5L, 500_000L));
        assertEquals(0.0F, Spendenhalle.anteil(5L, 0L));
    }

    @Test
    @DisplayName("Titel der Bossbar: Name und die Zahl - auch ueber 100 %")
    void titel() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        Bundesprojekt p = new Bundesprojekt(1L, "turm", "Leuchtturm", "", 500_000L, 750_000L,
                Bundesprojekt.Zustand.ERREICHT, false, Instant.EPOCH, Instant.EPOCH, null);
        assertEquals("Leuchtturm - 150 %",
                Sprachprobe.nurText(Spendenhalle.titel(sprache, p)));
    }

    @Test
    @DisplayName("Knoepfe: je Betrag ab der Mindestspende ein Klick auf /spenden Betrag Projekt")
    void knoepfe() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        Component zeile = SpendenBefehle.knoepfe(sprache, "turm",
                List.of(50L, 1_000L, 10_000L), 100L);
        List<ClickEvent<?>> klicks = new ArrayList<>();
        for (Component kind : zeile.children()) {
            if (kind.clickEvent() != null) {
                klicks.add(kind.clickEvent());
            }
        }
        assertEquals(List.of(ClickEvent.runCommand("/spenden 1000 turm"),
                ClickEvent.runCommand("/spenden 10000 turm")), klicks, "50 liegt unter 100");
        String text = Sprachprobe.nurText(zeile);
        assertTrue(text.contains("[1.000"), text);
        assertFalse(text.contains("bestaetigen"), text);
    }

    private static Bundesprojektliste.Ergebnis lies(String... zeilen) {
        var gelesen = new YamlConfiguration();
        try {
            gelesen.loadFromString(String.join("\n", zeilen) + "\n");
        } catch (org.bukkit.configuration.InvalidConfigurationException kaputt) {
            throw new IllegalStateException("Die Probe tippt kein gueltiges YAML", kaputt);
        }
        return Bundesprojektliste.ausKonfiguration(gelesen, Kosmetikwerte.VORGABE);
    }

    @Test
    @DisplayName("spendenstock-betraege: gelesen, sortiert; Falsches beklagt; fehlt es, die Vorgabe")
    void betraege() {
        var gut = lies("bundesprojekte:", "  spendenstock-betraege: [5000, 500, 5000]");
        assertEquals(List.of(500L, 5000L), gut.knoepfe());
        assertEquals(List.of(), gut.klagen());
        var falsch = lies("bundesprojekte:", "  mindestspende: 100",
                "  spendenstock-betraege: [50, \"1000\", 2000]");
        assertEquals(List.of(2000L), falsch.knoepfe());
        assertEquals(2, falsch.klagen().size(), falsch.klagen().toString());
        var leer = lies("bundesprojekte:", "  spendenstock-betraege: [1.000]");
        assertEquals(Bundesprojektliste.VORGABE_KNOEPFE, leer.knoepfe());
        var ohne = lies("bundesprojekte:", "  an: true");
        assertEquals(Bundesprojektliste.VORGABE_KNOEPFE, ohne.knoepfe());
        assertEquals(List.of(), ohne.klagen());
        assertEquals(List.of(1_000L, 10_000L, 50_000L, 100_000L),
                Bundesprojektliste.VORGABE_KNOEPFE);
    }

    @Test
    @DisplayName("Verdrahtung: angemeldet, Takt, Erneuern nach jeder Spende, Abbau im onDisable")
    void verdrahtung() {
        String plugin = null;
        for (Path datei : Quellen.alleDateien()) {
            if (datei.getFileName().toString().equals("FreimarkenPlugin.java")) {
                plugin = Quellen.text(datei);
            }
        }
        assertNotNull(plugin);
        for (String zeile : List.of("registerEvents(spendenhalle, this)",
                "runTaskTimer(this, halle::takt, Spendenhalle.TAKT",
                "halle.erneuere();\n                }, getLogger(), uhr);",
                "spendenhalle.beende();",
                "spendenBefehle.zeigeStock(wer, bundesprojektliste.knoepfe())")) {
            assertTrue(plugin.contains(zeile), zeile);
        }
    }
}
