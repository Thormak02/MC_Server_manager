package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Farmschutzwerte.Farmgebiet;
import de.freimarken.kern.Farmentstehwerte.Schritt;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Entstehen, die Spawner und die Kreischer-Ruhe [13.12.2026, R49 Bahn D] - reine Rechnung. */
class FarmentstehwerteBahnDTest {

    private static final Farmentstehwerte W = Farmentstehwerte.VORGABE;
    private static final String HOCHWALD = "freimarken:hochwald";

    @Test
    @DisplayName("D49-1: ein Spawngrund sperrt seine Arten; [] sperrt alle; custom nie")
    void gruende() {
        assertTrue(W.grundGesperrt("village_defense", "iron_golem"));
        assertFalse(W.grundGesperrt("village_defense", "zombie"));
        assertTrue(W.grundGesperrt("nether_portal", "zombified_piglin"));
        assertTrue(W.grundGesperrt("nether_portal", "irgendwas"));
        assertTrue(W.grundGesperrt("breeding", "shulker"));
        assertFalse(W.grundGesperrt("breeding", "cow"));
        assertFalse(W.grundGesperrt("natural", "zombie"));
        assertFalse(W.grundGesperrt("custom", "iron_golem"));
        assertFalse(W.grundGesperrt(null, "iron_golem"));
        Farmentstehwerte mit = new Farmentstehwerte(Map.of("custom", Set.of()),
                Set.of(), Set.of(), 64, 30, 128);
        assertFalse(mit.grundGesperrt("custom", "zombie"), "custom wird nie gesperrt");
    }

    @Test
    @DisplayName("D49-2: der gebaute Boden trifft nur Grund, Kategorie UND Marke")
    void boden() {
        assertTrue(W.bodenGesperrt("natural", "monster", true));
        assertFalse(W.bodenGesperrt("natural", "monster", false));
        assertFalse(W.bodenGesperrt("natural", "creature", true));
        assertFalse(W.bodenGesperrt("spawner", "monster", true));
        assertFalse(W.bodenGesperrt("custom", "monster", true));
    }

    @Test
    @DisplayName("D49-3: der Spawner zaehlt bis zum Vorrat, das letzte Wesen legt still")
    void vorrat() {
        assertEquals(Schritt.FREI, W.schritt(0));
        assertEquals(Schritt.FREI, W.schritt(62));
        assertEquals(Schritt.LETZTES, W.schritt(63));
        assertEquals(Schritt.ERSCHOEPFT, W.schritt(64));
        assertEquals(Schritt.ERSCHOEPFT, W.schritt(500));
        assertFalse(W.erschoepft(63));
        assertTrue(W.erschoepft(64));
        Farmentstehwerte eins = new Farmentstehwerte(Map.of(), Set.of(), Set.of(), 1, 30,
                128);
        assertEquals(Schritt.LETZTES, eins.schritt(0));
    }

    @Test
    @DisplayName("D49-4: Grenzen der Werte klagen mit einer Ausnahme")
    void grenzen() {
        assertThrows(IllegalArgumentException.class, () -> new Farmentstehwerte(Map.of(),
                Set.of(), Set.of(), 0, 30, 128));
        assertThrows(IllegalArgumentException.class, () -> new Farmentstehwerte(Map.of(),
                Set.of(), Set.of(), 64, 0, 128));
        assertThrows(IllegalArgumentException.class, () -> new Farmentstehwerte(Map.of(),
                Set.of(), Set.of(), 64, 30, 0));
        assertThrows(IllegalArgumentException.class, () -> new Farmentstehwerte(Map.of(),
                Set.of(), Set.of(), 10001, 30, 128));
    }

    @Test
    @DisplayName("D49-5: ein Farmgebiet (EIN Leser, K49) - Ecken zaehlen, andere Welt nicht, vertauschte Ecken gehen")
    void gebiet() {
        Farmgebiet g = new Farmgebiet("eisen", HOCHWALD, 140, 90, 140, 100, 60, 100);
        assertTrue(g.enthaelt(HOCHWALD, 100, 60, 100));
        assertTrue(g.enthaelt(HOCHWALD, 140, 90, 140));
        assertTrue(g.enthaelt("FREIMARKEN:HOCHWALD", 120, 70, 120));
        assertFalse(g.enthaelt(HOCHWALD, 141, 70, 120));
        assertFalse(g.enthaelt(HOCHWALD, 120, 59, 120));
        assertFalse(g.enthaelt("freimarken:kornmark", 120, 70, 120));
        assertFalse(g.enthaelt(null, 120, 70, 120));
        Farmschutzwerte mit = Farmschutzwerte.AUS.mitFarmgebieten(List.of(g));
        assertEquals("eisen", mit.farmgebiet(HOCHWALD, 120, 70, 120).name());
        assertNull(mit.farmgebiet(HOCHWALD, 0, 0, 0));
        assertTrue(mit.istServerSpawner(HOCHWALD, 120, 70, 120));
        assertFalse(Farmschutzwerte.AUS.istServerSpawner(HOCHWALD, 120, 70, 120));
        assertThrows(IllegalArgumentException.class,
                () -> new Farmgebiet(" ", HOCHWALD, 0, 0, 0, 1, 1, 1));
    }

    @Test
    @DisplayName("D49-6: der Fingerabdruck aendert sich mit Vorrat und Gebieten")
    void fingerabdruck() {
        Farmgebiet g = new Farmgebiet("eisen", HOCHWALD, 100, 60, 100, 140, 90, 140);
        Farmschutzwerte leer = Farmschutzwerte.AUS;
        Farmschutzwerte mit = leer.mitFarmgebieten(List.of(g));
        Farmentstehwerte a = new Farmentstehwerte(Map.of(), Set.of(), Set.of(), 64, 30, 128);
        Farmentstehwerte b = new Farmentstehwerte(Map.of(), Set.of(), Set.of(), 65, 30, 128);
        assertEquals(a.fingerabdruck(leer), W.fingerabdruck(leer));
        assertNotEquals(a.fingerabdruck(leer), b.fingerabdruck(leer));
        assertNotEquals(a.fingerabdruck(leer), a.fingerabdruck(mit));
        // Die Ruhe der Waerter haengt nicht an den Spawnern.
        Farmentstehwerte d = new Farmentstehwerte(Map.of(), Set.of(), Set.of(), 64, 31, 128);
        assertEquals(a.fingerabdruck(leer), d.fingerabdruck(leer));
    }

    @Test
    @DisplayName("D49-7: sich schneidende Gebiete werden genannt (Klage des einen Lesers)")
    void ueberschneidung() {
        Farmgebiet a = new Farmgebiet("a", HOCHWALD, 0, 0, 0, 10, 10, 10);
        Farmgebiet b = new Farmgebiet("b", HOCHWALD, 10, 10, 10, 20, 20, 20);
        Farmgebiet c = new Farmgebiet("c", HOCHWALD, 11, 11, 11, 20, 20, 20);
        Farmgebiet d = new Farmgebiet("d", "freimarken:vogtei", 0, 0, 0, 10, 10, 10);
        Farmschutzwerte w = Farmschutzwerte.AUS.mitFarmgebieten(List.of(a, b, c, d));
        List<String> zeilen = w.ueberschneidungen();
        assertEquals(2, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.get(0).contains("\"a\"") && zeilen.get(0).contains("\"b\""));
        // Ohne Hoehe reicht ein Gebiet ueber die ganze Hoehe: [x, z]-Rechteck schneidet.
        Farmgebiet flach = new Farmgebiet("flach", HOCHWALD, 0, 0, 0, 10, 0, 10, false);
        Farmgebiet hoch = new Farmgebiet("hoch", HOCHWALD, 5, 200, 5, 6, 210, 6);
        assertEquals(1, Farmschutzwerte.AUS.mitFarmgebieten(List.of(flach, hoch))
                .ueberschneidungen().size());
    }

    @Test
    @DisplayName("D49-8: die Vorgabe ist die ausgelieferte (Eisenfarm, Portal, Shulker, Ei, Boden)")
    void vorgabe() {
        assertEquals(Set.of("village_defense", "nether_portal", "breeding", "dispense_egg"),
                W.gruende().keySet());
        assertEquals(Set.of("natural"), W.bodenGruende());
        assertEquals(Set.of("monster"), W.bodenKategorien());
        assertEquals(64, W.vorrat());
        assertEquals(30, W.ruheMinuten());
        assertEquals(128, W.ruheUmkreis());
        assertTrue(Farmschutzwerte.VORGABE.farmgebiete().isEmpty());
        assertNotNull(W.gruendeBericht());
    }

    // ------------------------------------------------------------ Kreischer-Ruhe

    private static final long MIN = 60_000L;

    @Test
    @DisplayName("D49-9: ohne Tod keine Ruhe; nach dem Tod 30 Minuten im Umkreis 128")
    void ruheNurNachDemTod() {
        Kreischerruhe r = new Kreischerruhe();
        assertEquals(0, r.verbleibendeMinuten(HOCHWALD, 0, 0, 0, 30, 128));
        r.merkeTod(HOCHWALD, 100, 100, 0);
        assertEquals(30, r.verbleibendeMinuten(HOCHWALD, 100, 100, 0, 30, 128));
        assertEquals(30, r.verbleibendeMinuten(HOCHWALD, 100, 100, 1, 30, 128),
                "eine Millisekunde spaeter: 29,99 Minuten, aufgerundet 30");
        assertEquals(29, r.verbleibendeMinuten(HOCHWALD, 100, 100, 60_001, 30, 128));
    }

    @Test
    @DisplayName("D49-9b: Zeit und Umkreis")
    void ruheZeitUndUmkreis() {
        Kreischerruhe r = new Kreischerruhe();
        r.merkeTod(HOCHWALD, 0, 0, 0);
        assertEquals(30, r.verbleibendeMinuten(HOCHWALD, 0, 0, 0, 30, 128));
        assertEquals(10, r.verbleibendeMinuten(HOCHWALD, 128, 0, 20 * MIN, 30, 128));
        assertEquals(1, r.verbleibendeMinuten(HOCHWALD, 0, 0, 30 * MIN - 1, 30, 128));
        assertEquals(0, r.verbleibendeMinuten(HOCHWALD, 0, 0, 30 * MIN, 30, 128));
        r.merkeTod(HOCHWALD, 0, 0, 0);
        assertEquals(0, r.verbleibendeMinuten(HOCHWALD, 129, 0, 1, 30, 128), "ausserhalb");
        assertEquals(0, r.verbleibendeMinuten("freimarken:vogtei", 0, 0, 1, 30, 128),
                "andere Welt");
    }

    @Test
    @DisplayName("D49-9c: die Liste altert beim Zugriff und ist nach oben begrenzt")
    void ruheAltert() {
        Kreischerruhe r = new Kreischerruhe();
        for (int i = 0; i < Kreischerruhe.HOECHSTENS + 50; i++) {
            r.merkeTod(HOCHWALD, i * 1000, 0, i);
        }
        assertEquals(Kreischerruhe.HOECHSTENS, r.anzahl());
        assertEquals(0, r.verbleibendeMinuten(HOCHWALD, 0, 0, 40 * MIN, 30, 128));
        assertEquals(0, r.anzahl(), "alles ist ueber 30 Minuten alt und faellt heraus");
        // Eine Uhr, die rueckwaerts springt, zaehlt den Eintrag nicht mit.
        r.merkeTod(HOCHWALD, 0, 0, 100 * MIN);
        assertEquals(0, r.verbleibendeMinuten(HOCHWALD, 0, 0, 50 * MIN, 30, 128));
    }
}
