package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Berufsstufenwerte;
import java.io.StringReader;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Leser von berufsstufen: [08.12.2026, E2, J1]. */
class BerufsstufenlisteTest {

    private static Berufsstufenliste.Ergebnis lies(String yaml) {
        return Berufsstufenliste.ausKonfiguration(
                YamlConfiguration.loadConfiguration(new StringReader(yaml)),
                FaehigkeitslisteTest.BERUFE);
    }

    @Test
    @DisplayName("1 - Die ausgelieferte Datei ergibt genau die Vorgabe, ohne Klage")
    void ausgeliefert() {
        Berufsstufenliste.Ergebnis e = Berufsstufenliste.ausKonfiguration(
                YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(
                        Berufsstufenliste.class.getResourceAsStream("/config.yml"),
                        java.nio.charset.StandardCharsets.UTF_8)),
                FaehigkeitslisteTest.BERUFE);
        assertEquals(List.of(), e.klagen());
        assertEquals(Berufsstufenwerte.VORGABE, e.werte());
    }

    @Test
    @DisplayName("2 - Eigene Werte innerhalb Faktor 2 kommen an, auch eine vierte Stufe")
    void eigeneWerte() {
        Berufsstufenliste.Ergebnis e = lies("""
                berufsstufen:
                  an: false
                  stufen:
                    1: { name: lehrling, preis: 30000, lohn-prozent: 4 }
                    2: { name: meister, preis: 70000, lohn-prozent: 9 }
                    3: { name: altmeister, preis: 130000, lohn-prozent: 9 }
                    4: { name: zunftherr, preis: 0, lohn-prozent: 20 }
                """);
        assertEquals(List.of(), e.klagen());
        assertEquals(new Berufsstufenwerte(false, List.of(
                new Berufsstufenwerte.Stufe(1, "lehrling", 30_000L, 4),
                new Berufsstufenwerte.Stufe(2, "meister", 70_000L, 9),
                new Berufsstufenwerte.Stufe(3, "altmeister", 130_000L, 9),
                new Berufsstufenwerte.Stufe(4, "zunftherr", 0L, 20))), e.werte());
    }

    @Test
    @DisplayName("3 - Luecke 1,3 und fallender Zuschlag: Klage, die Stufen der Vorgabe gelten")
    void lueckeUndFallend() {
        Berufsstufenliste.Ergebnis luecke = lies("""
                berufsstufen:
                  stufen:
                    1: { name: geselle, preis: 25000, lohn-prozent: 5 }
                    3: { name: altmeister, preis: 120000, lohn-prozent: 15 }
                """);
        assertTrue(luecke.klagen().stream().anyMatch(k -> k.contains("Stufe 2 fehlt")),
                luecke.klagen().toString());
        assertEquals(Berufsstufenwerte.VORGABE.stufen(), luecke.werte().stufen());
        Berufsstufenliste.Ergebnis fallend = lies("""
                berufsstufen:
                  stufen:
                    1: { name: geselle, preis: 25000, lohn-prozent: 10 }
                    2: { name: meister, preis: 60000, lohn-prozent: 5 }
                """);
        assertTrue(fallend.klagen().stream().anyMatch(k -> k.contains("weniger als")),
                fallend.klagen().toString());
        assertEquals(Berufsstufenwerte.VORGABE.stufen(), fallend.werte().stufen());
    }

    @Test
    @DisplayName("4 - Sprungschutz: Preis ueber Faktor 2 braucht berufsstufe-<n>")
    void sprung() {
        String werte = """
                berufsstufen:
                  stufen:
                    1: { name: geselle, preis: 90000, lohn-prozent: 5 }
                """;
        Berufsstufenliste.Ergebnis ohne = lies(werte);
        assertEquals(25_000L, ohne.werte().stufe(1).preis());
        Berufsstufenliste.Ergebnis mit = lies(werte + """
                wirtschaft:
                  sprung-bestaetigt:
                    berufsstufe-1: "25000 -> 90000"
                """);
        assertEquals(90_000L, mit.werte().stufe(1).preis());
    }

    @Test
    @DisplayName("5 - Neue Stufe 4 ohne Preis, mit Text oder ohne Bestaetigung kostet nie 0: sie und 5 entfallen")
    void neueStufeOhnePreis() {
        String kopf = """
                berufsstufen:
                  stufen:
                    1: { name: geselle, preis: 25000, lohn-prozent: 5 }
                    2: { name: meister, preis: 60000, lohn-prozent: 10 }
                    3: { name: altmeister, preis: 120000, lohn-prozent: 15 }
                """;
        String fuenf = "    5: { name: zunftherr, preis: 1, lohn-prozent: 30 }\n";
        for (String vier : List.of(
                "    4: { name: grossmeister, lohn-prozent: 20 }\n",
                "    4: { name: grossmeister, preis: \"250000\", lohn-prozent: 20 }\n",
                "    4: { name: grossmeister, preis: 250.5, lohn-prozent: 20 }\n",
                "    4: { name: grossmeister, preis: 250000, lohn-prozent: 20 }\n")) {
            Berufsstufenliste.Ergebnis e = lies(kopf + vier + fuenf);
            assertEquals(3, e.werte().hoechste(), vier + e.klagen());
            assertEquals(Berufsstufenwerte.VORGABE.stufen(), e.werte().stufen(), vier);
            assertTrue(e.klagen().stream().anyMatch(k -> k.contains("Stufe 4 und alle darueber"
                    + " entfallen")), vier + e.klagen());
        }
        // Gegenprobe: mit Bestaetigung kommt Stufe 4 an - und 5 mit ihr.
        Berufsstufenliste.Ergebnis mit = lies(kopf
                + "    4: { name: grossmeister, preis: 250000, lohn-prozent: 20 }\n"
                + "    5: { name: zunftherr, preis: 0, lohn-prozent: 30 }\n"
                + "wirtschaft:\n  sprung-bestaetigt:\n    berufsstufe-4: \"0 -> 250000\"\n");
        assertEquals(List.of(), mit.klagen());
        assertEquals(250_000L, mit.werte().stufe(4).preis());
        assertEquals(5, mit.werte().hoechste());
    }
}
