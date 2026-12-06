package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Leser fuer {@code wegweiser.yml} - je kaputtem Eintrag eine Klage [06.12.2026]. */
@DisplayName("Die Wegweiser-Datei")
class WeglisteTest {

    private static final String GUT = """
            welt: altfurt
            ziele:
              kornmark:
                name: "Kornmark"
                art: portal
                farbe: "#FFD84A"
                von: [20, -61, -1]
                bis: [22, -58, 1]
                punkte: [[0, -60, 0], [2, -60, 0], [4, -60, 0]]
                nach: [1, 2, -1]
              markt:
                name: "Markt"
                art: ort
                von: [-3, -61, -1]
                bis: [-1, -58, 1]
                punkte: [[0, -60, 0], [2, -60, 0]]
                nach: [-1, 0]
            """;

    @Test
    @DisplayName("1 - eine gute Datei: Ziele in Reihenfolge, Farbe klein, Bericht")
    void gut() {
        var ergebnis = Wegliste.ausQuelle(GUT);

        assertEquals(List.of(), ergebnis.klagen());
        assertEquals("altfurt", ergebnis.welt());
        assertEquals(List.of("kornmark", "markt"), List.copyOf(ergebnis.ziele().keySet()));
        assertEquals("#ffd84a", ergebnis.ziele().get("kornmark").farbe().get());
        assertTrue(ergebnis.ziele().get("markt").farbe().isEmpty());
        assertEquals(List.of("Wegweiser: 2 Ziele mit 5 Punkten in der Welt altfurt."),
                ergebnis.bericht());
    }

    @Test
    @DisplayName("2 - fehlt die Datei, ist das keine Klage")
    void fehlt() {
        var ergebnis = Wegliste.ausDatei(new File("gibt-es-nicht/wegweiser.yml"));

        assertFalse(ergebnis.dateiDa());
        assertEquals(List.of(), ergebnis.klagen());
        assertTrue(ergebnis.ziele().isEmpty());
    }

    @Test
    @DisplayName("3 - ein kaputter Eintrag kostet nur sich selbst")
    void kaputterEintrag() {
        var ergebnis = Wegliste.ausQuelle(GUT + """
                  zyklus:
                    name: "Zyklus"
                    art: ort
                    von: [0, 0, 0]
                    bis: [1, 1, 1]
                    punkte: [[0, 0, 0], [2, 0, 0]]
                    nach: [1, 0]
                  index:
                    name: "Index"
                    art: ort
                    von: [0, 0, 0]
                    bis: [1, 1, 1]
                    punkte: [[0, 0, 0], [2, 0, 0]]
                    nach: [-1, 5]
                  farbe:
                    name: "Farbe"
                    art: ort
                    farbe: gelb
                    von: [0, 0, 0]
                    bis: [1, 1, 1]
                    punkte: [[0, 0, 0]]
                    nach: [-1]
                  art:
                    name: "Art"
                    art: burg
                    von: [0, 0, 0]
                    bis: [1, 1, 1]
                    punkte: [[0, 0, 0]]
                    nach: [-1]
                  punkt:
                    name: "Punkt"
                    art: ort
                    von: [0, 0, 0]
                    bis: [1, 1, 1]
                    punkte: [[0, 0]]
                    nach: [-1]
                  laenge:
                    name: "Laenge"
                    art: ort
                    von: [0, 0, 0]
                    bis: [1, 1, 1]
                    punkte: [[0, 0, 0], [1, 0, 0]]
                    nach: [-1]
                  kasten:
                    name: "Kasten"
                    art: ort
                    von: [0, 0]
                    bis: [1, 1, 1]
                    punkte: [[0, 0, 0]]
                    nach: [-1]
                  aus:
                    name: "Aus"
                    art: ort
                    von: [0, 0, 0]
                    bis: [1, 1, 1]
                    punkte: [[0, 0, 0]]
                    nach: [-1]
                  nachtext:
                    name: "Nachtext"
                    art: ort
                    von: [0, 0, 0]
                    bis: [1, 1, 1]
                    punkte: [[0, 0, 0]]
                    nach: [x]
                """.indent(0));

        assertEquals(List.of("kornmark", "markt"), List.copyOf(ergebnis.ziele().keySet()));
        assertEquals(9, ergebnis.klagen().size(), ergebnis.klagen().toString());
        assertTrue(ergebnis.klagen().get(0).contains("ziele.zyklus"));
        assertTrue(ergebnis.klagen().get(0).contains("im Kreis"));
        assertTrue(ergebnis.klagen().get(1).contains("nach[1]"));
        assertTrue(ergebnis.klagen().get(2).contains("farbe"));
        assertTrue(ergebnis.klagen().get(3).contains("art"));
        assertTrue(ergebnis.klagen().get(4).contains("Punkt 1"));
        assertTrue(ergebnis.klagen().get(5).contains("1 Eintraege")
                || ergebnis.klagen().get(5).contains("2 Eintraege"));
        assertTrue(ergebnis.klagen().get(6).contains("von"));
        assertTrue(ergebnis.klagen().get(7).contains("aus"));
        assertTrue(ergebnis.klagen().get(8).contains("nach an Stelle 1"));
    }

    @Test
    @DisplayName("4 - Datei ohne welt oder ziele, und kein YAML: keine Ziele, eine Klage")
    void kopfKaputt() {
        assertEquals(1, Wegliste.ausQuelle("ziele: {}\n").klagen().size());
        assertEquals(1, Wegliste.ausQuelle("welt: altfurt\n").klagen().size());
        var kaputt = Wegliste.ausQuelle("welt: [altfurt\n  ziele: : :\n");
        assertEquals(1, kaputt.klagen().size());
        assertTrue(kaputt.ziele().isEmpty());
    }
}
