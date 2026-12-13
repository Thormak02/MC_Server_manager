package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gegnerwerte;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.entity.EntityDamageEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Minibosse-Rest A [Y47]: Dateiprobe der ausgelieferten gegner.yml, Verdrahtung. */
@DisplayName("Gegner-Rest A (Bahn Y47)")
class GegnerBahnY47Test {

    private static Path resourcen() {
        return Quellen.ordner().getParent().getParent().getParent().getParent()
                .resolve("resources");
    }

    private static YamlConfiguration lade(String name) {
        return YamlConfiguration.loadConfiguration(new File(resourcen().resolve(name).toString()));
    }

    /** Die Namen der Schadensursachen, klein - wie Gegnerwache sie vergleicht. */
    private static Set<String> ursachen() {
        Set<String> aus = new TreeSet<>();
        for (EntityDamageEvent.DamageCause c : EntityDamageEvent.DamageCause.values()) {
            aus.add(c.name().toLowerCase(Locale.ROOT));
        }
        return aus;
    }

    @Test
    @DisplayName("47y-p1 Dateiprobe: jedes partikel, immun und ruf.wesen der AUSGELIEFERTEN gegner.yml gibt es")
    void dateiprobe() {
        ConfigurationSection arten = lade("gegner.yml").getConfigurationSection("arten");
        Set<String> ursachen = ursachen();
        List<String> falsch = new ArrayList<>();
        int partikel = 0;
        int immun = 0;
        int wesen = 0;
        for (String art : arten.getKeys(false)) {
            ConfigurationSection a = arten.getConfigurationSection(art);
            String p = a.getString("partikel");
            if (p != null) {
                partikel++;
                if (Bausteintafel.partikel(p) == null) {
                    falsch.add(art + ".partikel: " + p);
                }
            }
            for (String u : a.getStringList("immun")) {
                immun++;
                if (!ursachen.contains(u.trim().toLowerCase(Locale.ROOT))) {
                    falsch.add(art + ".immun: " + u);
                }
            }
            ConfigurationSection bausteine = a.getConfigurationSection("bausteine");
            if (bausteine == null) {
                continue;
            }
            for (String name : bausteine.getKeys(false)) {
                ConfigurationSection b = bausteine.getConfigurationSection(name);
                String bp = b.getString("partikel");
                if (bp != null) {
                    partikel++;
                    if (Bausteintafel.partikel(bp) == null) {
                        falsch.add(art + ".bausteine." + name + ".partikel: " + bp);
                    }
                }
                if ("ruf".equals(b.getString("typ"))) {
                    wesen++;
                    String w = b.getString("wesen", "zombie");
                    if (!Gegnerwerk.wesenBekannt(w.trim().toLowerCase(Locale.ROOT))) {
                        falsch.add(art + ".bausteine." + name + ".wesen: " + w);
                    }
                }
            }
        }
        assertEquals(List.of(), falsch);
        // Nicht leer laufen: Die Probe soll etwas gesehen haben.
        assertTrue(partikel >= 30 && immun >= 40 && wesen >= 15,
                partikel + " partikel, " + immun + " immun, " + wesen + " wesen");
    }

    @Test
    @DisplayName("47y-p2 Gegenprobe: ein Tippfehler in partikel, immun oder wesen faellt den Pruefern auf")
    void gegenprobe() {
        assertNull(Bausteintafel.partikel("smok"));
        assertNull(Bausteintafel.partikel("dust"), "Partikel mit Daten zaehlen nicht");
        assertFalse(ursachen().contains("fal"));
        assertTrue(ursachen().contains("fall") && ursachen().contains("fire_tick"));
        assertFalse(Gegnerwerk.wesenBekannt("wolff"));
        assertFalse(Gegnerwerk.wesenBekannt("arrow"), "kein Lebewesen");
        assertTrue(Gegnerwerk.wesenBekannt("wither_skeleton"));
    }

    @Test
    @DisplayName("47y-p3 Die ausgelieferte gegner.yml: chronik wie die Vorgabe, ohne Klage")
    void chronikAusgeliefert() {
        YamlConfiguration config = lade("config.yml");
        var e = Gegnerwerk.lies(Gegnerwerk.weltlage(config), lade("gegner.yml"));
        assertEquals(List.of(), e.klagen());
        assertEquals(Gegnerwerte.Chronikwerte.VORGABE, e.werte().chronik());
        // Jeder Miniboss jeder Welt passt mit Welt in die Spalte - sonst schnitte die
        // Kuerzung die Welt still ab.
        int bosse = 0;
        for (var welt : e.werte().welten().entrySet()) {
            String anzeige = config.getString("welten." + welt.getKey() + ".anzeigename");
            for (String art : welt.getValue().keySet()) {
                if (!e.werte().arten().get(art).stufe().istBoss()) {
                    continue;
                }
                bosse++;
                String text = de.freimarken.kern.Chronikbuch.siegname(
                        new de.freimarken.kern.Gegnerablage.Kampf(java.util.UUID.randomUUID(),
                                welt.getKey(), art, de.freimarken.kern.Gegnerablage.Weg.WILD,
                                null, 0L, java.time.Instant.EPOCH,
                                de.freimarken.kern.Gegnerablage.Stand.SIEG),
                        e.werte(), w -> config.getString("welten." + w + ".anzeigename"));
                assertTrue(anzeige != null && text.endsWith("(" + anzeige + ")")
                        && text.length() <= de.freimarken.kern.Chronikzeile.NAME_HOECHSTENS,
                        text);
            }
        }
        assertTrue(bosse >= 14, bosse + " Bosse");
    }

    @Test
    @DisplayName("47y-p4 Verdrahtet: Ankauf und Umfeld bei Start und Neuladen, Chronik liest die Siege")
    void verdrahtet() {
        String plugin = Quellen.text(Quellen.ordner().resolve("FreimarkenPlugin.java"));
        for (String teil : List.of("gegnerwerk.gibAnkauf(this::bundankaufpreise);",
                "bericht.addAll(gegnerwerk.umfeld());", "chroniklauf.gibGegner(")) {
            assertEquals(1, Quellen.zaehle(plugin, teil), teil);
        }
        // Der Ankauf haengt vor baue (der Startbericht nennt ihn), die Chronik danach.
        assertTrue(plugin.indexOf("gegnerwerk.gibAnkauf(") < plugin.indexOf(
                "gegnerwache = gegnerwerk.baue("));
        assertTrue(plugin.indexOf("chroniklauf.gibGegner(") > plugin.indexOf(
                "gegnerwache = gegnerwerk.baue("));
        String werk = Quellen.text(Quellen.ordner().resolve("Gegnerwerk.java"));
        assertEquals(1, Quellen.zaehle(werk, "umfeld().forEach(log::warning);"));
    }
}
