package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Leser von {@code farmschutz.pflanzen} [13.12.2026, R49 Bahn E]. */
@DisplayName("Pflanzenwerte - Leser und Grenzen")
class PflanzenwerteTest {

    private static Map<String, Object> vollstaendig() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("arten", List.of("crops", "Sugar_Cane", " bamboo "));
        m.put("spender-gegenstaende", List.of("bone_meal"));
        m.put("stock-gegenstaende", List.of("shears", "glass_bottle"));
        m.put("handspur", new LinkedHashMap<>(Map.of("ticks", 90, "hoehe", 16, "weite", 1,
                "chorus-weite", 12)));
        m.put("bauhinweis-minuten", 45);
        m.put("bauhinweis-bloecke", List.of("piston", "observer"));
        m.put("bauhinweis-abstand", 3);
        return m;
    }

    @Test
    @DisplayName("E49-K1: eine vollstaendige Datei wird gelesen, Namen klein und ohne Rand")
    void liestAlles() {
        Pflanzenwerte.Ergebnis e = Pflanzenwerte.lies(vollstaendig());
        assertEquals(List.of(), e.klagen());
        Pflanzenwerte w = e.werte();
        assertEquals(Set.of("crops", "sugar_cane", "bamboo"), w.arten());
        assertEquals(Set.of("bone_meal"), w.spenderGegenstaende());
        assertEquals(Set.of("shears", "glass_bottle"), w.stockGegenstaende());
        assertEquals(90, w.handspurTicks());
        assertEquals(16, w.handspurHoehe());
        assertEquals(1, w.handspurWeite());
        assertEquals(12, w.handspurChorusWeite());
        assertEquals(45, w.bauhinweisMinuten());
        assertEquals(Set.of("piston", "observer"), w.bauhinweisBloecke());
        assertEquals(3, w.bauhinweisAbstand());
        assertEquals(1, e.bericht().size());
    }

    @Test
    @DisplayName("E49-K2: ein fehlender Abschnitt schuetzt nichts und klagt nicht doppelt")
    void fehlenderAbschnitt() {
        Pflanzenwerte.Ergebnis e = Pflanzenwerte.lies(null);
        assertEquals(Pflanzenwerte.VORGABE, e.werte());
        assertTrue(e.werte().arten().isEmpty());
        assertEquals(List.of(), e.klagen());
        assertFalse(e.bericht().isEmpty());
    }

    @Test
    @DisplayName("E49-K3: fehlende Zahlen nehmen die Vorgabe")
    void zahlenFehlen() {
        Pflanzenwerte w = Pflanzenwerte.lies(new LinkedHashMap<>()).werte();
        assertEquals(60, w.handspurTicks());
        assertEquals(32, w.handspurHoehe());
        assertEquals(0, w.handspurWeite());
        assertEquals(8, w.handspurChorusWeite());
        assertEquals(30, w.bauhinweisMinuten());
        assertEquals(2, w.bauhinweisAbstand());
    }

    @Test
    @DisplayName("E49-K4: Zahlen ausserhalb der Grenzen klagen mit Pfad und nehmen die Vorgabe")
    void zahlenAusserhalb() {
        Map<String, Object> m = vollstaendig();
        m.put("handspur", new LinkedHashMap<>(Map.of("ticks", 100000, "hoehe", -1,
                "weite", "viel", "chorus-weite", 2.5)));
        m.put("bauhinweis-minuten", 0);
        m.put("bauhinweis-abstand", 99);
        Pflanzenwerte.Ergebnis e = Pflanzenwerte.lies(m);
        assertEquals(6, e.klagen().size(), e.klagen().toString());
        for (String pfad : List.of("handspur.ticks", "handspur.hoehe", "handspur.weite",
                "handspur.chorus-weite", "bauhinweis-minuten", "bauhinweis-abstand")) {
            assertTrue(e.klagen().stream().anyMatch(k -> k.startsWith(
                    "farmschutz.pflanzen." + pfad + " ")), pfad);
        }
        assertEquals(60, e.werte().handspurTicks());
        assertEquals(32, e.werte().handspurHoehe());
        assertEquals(30, e.werte().bauhinweisMinuten());
        assertEquals(2, e.werte().bauhinweisAbstand());
    }

    @Test
    @DisplayName("E49-K5: ein schlechter Name faellt weg, die anderen gelten")
    void schlechterName() {
        Map<String, Object> m = vollstaendig();
        m.put("arten", List.of("sugar_cane", "Zucker Rohr", "", "bamboo"));
        Pflanzenwerte.Ergebnis e = Pflanzenwerte.lies(m);
        assertEquals(2, e.klagen().size());
        assertEquals(Set.of("sugar_cane", "bamboo"), e.werte().arten());
    }

    @Test
    @DisplayName("E49-K6: eine Liste, die keine ist, bleibt leer und klagt")
    void keineListe() {
        Map<String, Object> m = vollstaendig();
        m.put("arten", "crops");
        m.put("handspur", 5);
        Pflanzenwerte.Ergebnis e = Pflanzenwerte.lies(m);
        assertTrue(e.werte().arten().isEmpty());
        assertTrue(e.klagen().stream().anyMatch(k -> k.contains("farmschutz.pflanzen.arten")));
        assertTrue(e.klagen().stream().anyMatch(k -> k.contains("handspur ist kein Abschnitt")));
        assertEquals(60, e.werte().handspurTicks());
    }

    @Test
    @DisplayName("E49-K7: die Weite der Spur waechst bei Chorus und Kakao, nie darunter")
    void spurWeite() {
        Pflanzenwerte w = new Pflanzenwerte(Set.of(), Set.of(), Set.of(), 60, 32, 0, 8, 30,
                Set.of(), 2);
        assertEquals(0, w.spurWeite(false, false));
        assertEquals(1, w.spurWeite(false, true));
        assertEquals(8, w.spurWeite(true, false));
        assertEquals(8, w.spurWeite(true, true));
        Pflanzenwerte breit = new Pflanzenwerte(Set.of(), Set.of(), Set.of(), 60, 32, 3, 8, 30,
                Set.of(), 2);
        assertEquals(3, breit.spurWeite(false, true));
    }
}
