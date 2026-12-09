package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Werbewerte;
import java.io.StringReader;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Leser von werbung: [07.12.2026, C4]. */
class WerbelisteTest {

    private static Werbeliste.Ergebnis lies(String yaml) {
        return Werbeliste.ausKonfiguration(
                YamlConfiguration.loadConfiguration(new StringReader(yaml)));
    }

    @Test
    @DisplayName("1 - Die ausgelieferte Datei ergibt genau die Vorgabe, ohne Klage")
    void ausgeliefert() {
        Werbeliste.Ergebnis e = Werbeliste.ausKonfiguration(
                YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(
                        Werbeliste.class.getResourceAsStream("/config.yml"),
                        java.nio.charset.StandardCharsets.UTF_8)));
        assertEquals(List.of(), e.klagen());
        assertEquals(Werbewerte.VORGABE, e.werte());
    }

    @Test
    @DisplayName("2 - Eigene Werte innerhalb Faktor 2 kommen an, jeder an seiner Stelle")
    void eigeneWerte() {
        Werbeliste.Ergebnis e = lies("""
                werbung:
                  an: false
                  markt: { je-tag: 1500, hoechstens-tage: 14, zeilen: 3 }
                  aushang: { je-woche: 2000, hoechstens-wochen: 2, zeilen: 6, textlaenge: 30,
                            je-spieler: 3 }
                """);
        assertEquals(List.of(), e.klagen());
        assertEquals(new Werbewerte(false, 1_500L, 14, 3, 2_000L, 2, 6, 30, 3), e.werte());
    }

    @Test
    @DisplayName("3 - Sprungschutz in beide Richtungen: ohne Bestaetigung die Vorgabe, mit ihr der Wert")
    void sprung() {
        String werte = """
                werbung:
                  markt: { je-tag: 5000 }
                  aushang: { je-woche: 500 }
                """;
        Werbeliste.Ergebnis ohne = lies(werte);
        assertEquals(1_000L, ohne.werte().marktJeTag());
        assertEquals(2_500L, ohne.werte().aushangJeWoche());
        assertFalse(ohne.klagen().isEmpty());
        Werbeliste.Ergebnis mit = lies(werte + """
                wirtschaft:
                  sprung-bestaetigt:
                    werbung-markt: "1000 -> 5000"
                    werbung-aushang: "2500 -> 500"
                """);
        assertEquals(5_000L, mit.werte().marktJeTag());
        assertEquals(500L, mit.werte().aushangJeWoche());
    }

    @Test
    @DisplayName("4 - Grenzen: Tage 0 und Textlaenge ueber 120 werden beklagt, es bleibt die Vorgabe")
    void grenzen() {
        Werbeliste.Ergebnis e = lies("""
                werbung:
                  markt: { hoechstens-tage: 0 }
                  aushang: { textlaenge: 121 }
                """);
        assertEquals(2, e.klagen().size(), e.klagen().toString());
        assertTrue(e.klagen().get(0).contains(Werbewerte.PFAD_MARKT_TAGE));
        assertTrue(e.klagen().get(1).contains(Werbewerte.PFAD_TEXTLAENGE));
        assertEquals(30, e.werte().marktTage());
        assertEquals(40, e.werte().textlaenge());
    }

    @Test
    @DisplayName("5 - Zeilen 0 nur mit an: false; bei an: true Klage und Vorgabe")
    void zeilenNullNurAus() {
        Werbeliste.Ergebnis an = lies("""
                werbung:
                  an: true
                  markt: { zeilen: 0 }
                  aushang: { zeilen: 0 }
                """);
        assertEquals(2, an.klagen().size(), an.klagen().toString());
        assertTrue(an.klagen().get(0).contains(Werbewerte.PFAD_MARKT_ZEILEN));
        assertTrue(an.klagen().get(1).contains(Werbewerte.PFAD_AUSHANG_ZEILEN));
        assertEquals(5, an.werte().marktZeilen());
        assertEquals(8, an.werte().aushangZeilen());
        Werbeliste.Ergebnis aus = lies("""
                werbung:
                  an: false
                  markt: { zeilen: 0 }
                  aushang: { zeilen: 0 }
                """);
        assertEquals(List.of(), aus.klagen());
        assertEquals(0, aus.werte().marktZeilen());
        assertEquals(0, aus.werte().aushangZeilen());
    }
}
