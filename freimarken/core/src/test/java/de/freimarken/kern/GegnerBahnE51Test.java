package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn E51 - das Ei-Podest des Drachenabends: {@code ei-podest: {welt, x, y, z}} neben
 * {@code erstsieg-ei} in der Auftrittszeile. Nur der Leser, ohne Bukkit.
 */
@DisplayName("Ei-Podest (Bahn E51)")
class GegnerBahnE51Test {

    private static final Gegnerleser.Weltlage LAGE = new Gegnerleser.Weltlage(
            Map.of("end", "gewoehnlich", "altfurt", "flach", "hochwald", "gewoehnlich"),
            Set.of(), Set.of(), Map.of("end", "ende", "altfurt", "normal", "hochwald",
                    "normal"));

    private static Map<String, Object> m(Object... kv) {
        Map<String, Object> aus = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            aus.put((String) kv[i], kv[i + 1]);
        }
        return aus;
    }

    private static Map<String, Object> drache() {
        return m("anzeige", "Enderdrache", "stufe", "vanilla", "basis", "ender_dragon",
                "topf", 1300, "bleibt", true, "leine", 0, "gruppenzuschlag", false,
                "leiste", "vanilla", "mindest-prozent", 1);
    }

    /** Die Drachenzeile in end mit erstsieg-ei und (falls nicht null) ei-podest. */
    private static Gegnerleser.Ergebnis lies(String ei, Object podest) {
        Map<String, Object> zeile = m("termin", m("wochentag", "samstag", "uhrzeit", "20:00",
                        "vorlauf-minuten", 10), "kampf-hoechstens-minuten", 60,
                "wecken", List.of("abend"), "kampf-radius", 150, "erstsieg-ei", ei);
        if (podest != null) {
            zeile.put("ei-podest", podest);
        }
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("arten", m("enderdrache", drache()));
        d.put("welten", m("end", m("enderdrache", zeile)));
        return Gegnerleser.lies(d, LAGE, Set.of("kreis"), Set.of(), w -> true, g -> true,
                p -> true, u -> true, g -> true);
    }

    private static Gegnerwerte.Uebernahme uebernahme(Gegnerleser.Ergebnis e) {
        return e.werte().auftritt("end", "enderdrache").uebernahme();
    }

    private static boolean klagt(Gegnerleser.Ergebnis e, String teil) {
        return e.klagen().stream().anyMatch(k -> k.contains(teil));
    }

    @Test
    @DisplayName("51-1 ausstellen mit vollstaendigem Podest (negative Zahlen): ohne Klage, gilt")
    void podestGilt() {
        Gegnerleser.Ergebnis e = lies("ausstellen",
                m("welt", "altfurt", "x", -12, "y", -60, "z", -340));
        assertEquals(List.of(), e.klagen());
        Gegnerwerte.Uebernahme u = uebernahme(e);
        assertEquals(Gegnerwerte.Erstsiegei.AUSSTELLEN, u.erstsiegEi());
        assertEquals(new Gegnerwerte.Eipodest("altfurt", -12, -60, -340), u.eiPodest());
        assertEquals("altfurt -12 -60 -340", u.eiPodest().text());
    }

    @Test
    @DisplayName("51-2 ausstellen ohne Podest: Klage nennt vanilla, es gilt vanilla")
    void ohnePodestVanilla() {
        Gegnerleser.Ergebnis e = lies("ausstellen", null);
        assertEquals(List.of("gegner.yml welten.end.enderdrache.erstsieg-ei: ausstellen ohne"
                + " gueltiges ei-podest - es gilt vanilla (das Ei bleibt am Portal)."),
                e.klagen());
        assertEquals(Gegnerwerte.Erstsiegei.VANILLA, uebernahme(e).erstsiegEi());
        assertNull(uebernahme(e).eiPodest());
    }

    @Test
    @DisplayName("51-3 unvollstaendiges Podest: jedes fehlende Feld beklagt, kein Podest, vanilla")
    void unvollstaendig() {
        for (String fehlt : List.of("welt", "x", "y", "z")) {
            Map<String, Object> p = m("welt", "altfurt", "x", 1, "y", -60, "z", 2);
            p.remove(fehlt);
            Gegnerleser.Ergebnis e = lies("ausstellen", p);
            assertTrue(klagt(e, "ei-podest: braucht welt, x, y (-63 bis 319) und z als ganze"
                    + " Zahlen - fehlt oder ungueltig: " + fehlt + "; kein Podest."),
                    fehlt + ": " + e.klagen());
            assertTrue(klagt(e, "ausstellen ohne gueltiges ei-podest - es gilt vanilla"));
            assertNull(uebernahme(e).eiPodest());
            assertEquals(Gegnerwerte.Erstsiegei.VANILLA, uebernahme(e).erstsiegEi());
        }
    }

    @Test
    @DisplayName("51-4 ungueltige Zahlen, Hoehe ausserhalb, keine Liste: Klage, kein Podest")
    void ungueltig() {
        Gegnerleser.Ergebnis e = lies("ausstellen",
                m("welt", "altfurt", "x", 10.5, "y", 320, "z", "zehn"));
        assertTrue(klagt(e, "fehlt oder ungueltig: x, y, z; kein Podest."), e.klagen()
                .toString());
        assertNull(uebernahme(e).eiPodest());
        // [R51 Nachlese] -64 ist der Weltboden: dort fehlte der Traeger, der Setzer lehnte es
        // beim einmaligen Erstsieg ab - der Leser klagt schon beim Start.
        for (int y : new int[] {-65, -64}) {
            Gegnerleser.Ergebnis unten = lies("ausstellen",
                    m("welt", "altfurt", "x", 0, "y", y, "z", 0));
            assertTrue(klagt(unten, "fehlt oder ungueltig: y;"), unten.klagen().toString());
            assertNull(uebernahme(unten).eiPodest());
        }
        // Die Grenzen selbst gelten.
        assertEquals(List.of(), lies("ausstellen",
                m("welt", "altfurt", "x", 0, "y", -63, "z", 0)).klagen());
        assertEquals(List.of(), lies("ausstellen",
                m("welt", "altfurt", "x", 0, "y", 319, "z", 0)).klagen());
        Gegnerleser.Ergebnis liste = lies("ausstellen", List.of("altfurt", 1, 2, 3));
        assertTrue(klagt(liste, "ei-podest: [altfurt, 1, 2, 3] ist kein Abschnitt {welt, x, y,"
                + " z} - kein Podest."), liste.klagen().toString());
        assertEquals(Gegnerwerte.Erstsiegei.VANILLA, uebernahme(liste).erstsiegEi());
    }

    @Test
    @DisplayName("51-5 Welt nicht unter welten: der config.yml: Klage, kein Podest, vanilla")
    void unbekannteWelt() {
        Gegnerleser.Ergebnis e = lies("ausstellen",
                m("welt", "mondwelt", "x", 0, "y", 64, "z", 0));
        assertTrue(klagt(e, "ei-podest.welt: mondwelt ist keine Welt unter welten: der"
                + " config.yml - kein Podest."), e.klagen().toString());
        assertNull(uebernahme(e).eiPodest());
        assertEquals(Gegnerwerte.Erstsiegei.VANILLA, uebernahme(e).erstsiegEi());
    }

    @Test
    @DisplayName("51-6 Podest ohne ausstellen: Klage 'wirkt nicht', das Podest faellt weg")
    void podestOhneAusstellen() {
        Gegnerleser.Ergebnis e = lies("bezwinger",
                m("welt", "altfurt", "x", 0, "y", -60, "z", 0));
        assertEquals(List.of("gegner.yml welten.end.enderdrache.ei-podest: wirkt nur bei"
                + " erstsieg-ei: ausstellen - wirkt nicht."), e.klagen());
        assertNull(uebernahme(e).eiPodest());
        assertEquals(Gegnerwerte.Erstsiegei.BEZWINGER, uebernahme(e).erstsiegEi());
    }

    @Test
    @DisplayName("51-7 ei-podest gehoert zur Uebernahme: bei einem Nicht-Vanilla-Gegner beklagt")
    void nurVanilla() {
        assertTrue(Gegnerleser.UEBERNAHME_SCHLUESSEL.contains("ei-podest"));
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("arten", m("grauschatten", m("stufe", "miniboss", "basis", "wolf", "topf", 600)));
        d.put("welten", m("hochwald", m("grauschatten", m("wild",
                m("ersetzt", List.of("zombie")),
                "ei-podest", m("welt", "altfurt", "x", 0, "y", -60, "z", 0)))));
        Gegnerleser.Ergebnis e = Gegnerleser.lies(d, LAGE, Set.of("kreis"), Set.of(),
                w -> true, g -> true, p -> true, u -> true, g -> true);
        assertTrue(klagt(e, "gegner.yml welten.hochwald.grauschatten.ei-podest: nur bei"
                + " Vanilla-Bossen - wirkt nicht."), e.klagen().toString());
    }

    /** Eine Wither-Zeile in hochwald mit den gegebenen Schluesseln [R51 Nachlese]. */
    private static Gegnerleser.Ergebnis wither(Object... kv) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("arten", m("wither", m("stufe", "vanilla", "basis", "wither", "topf", 1300,
                "bloecke", "vanilla", "vanilla-beute", "erbauer", "leine", 40,
                "leine-tiefe", 20)));
        d.put("welten", m("hochwald", m("wither", m(kv))));
        return Gegnerleser.lies(d, LAGE, Set.of("kreis"), Set.of(), w -> true, g -> true,
                p -> true, u -> true, g -> true);
    }

    @Test
    @DisplayName("51-8 ausstellen oder ei-podest an einem anderen Vanilla-Boss: Klage, verworfen")
    void nurDrache() {
        String klage = "welten.hochwald.wither: erstsieg-ei: ausstellen und ei-podest gibt es"
                + " nur beim Enderdrachen (basis ender_dragon) - wirkt nicht.";
        Gegnerleser.Ergebnis beides = wither("erstsieg-ei", "ausstellen", "ei-podest",
                m("welt", "altfurt", "x", 0, "y", -60, "z", 0));
        assertEquals(1, beides.klagen().stream().filter(k -> k.contains(klage)).count(),
                beides.klagen().toString());
        Gegnerwerte.Uebernahme u = beides.werte().auftritt("hochwald", "wither").uebernahme();
        assertNull(u.eiPodest());
        assertEquals(Gegnerwerte.Erstsiegei.BEZWINGER, u.erstsiegEi());
        // Nur das Podest (auch ein kaputtes): dieselbe eine Klage, keine Podestklage dazu.
        Gegnerleser.Ergebnis podest = wither("ei-podest", m("welt", "mondwelt"));
        assertTrue(klagt(podest, klage), podest.klagen().toString());
        assertTrue(podest.klagen().stream().noneMatch(k -> k.contains("braucht welt")),
                podest.klagen().toString());
        // erstsieg-ei: vanilla ohne Podest bleibt wie vor E51 ohne Klage.
        Gegnerleser.Ergebnis still = wither("erstsieg-ei", "vanilla");
        assertTrue(still.klagen().stream().noneMatch(k -> k.contains("erstsieg-ei")),
                still.klagen().toString());
        assertEquals(Gegnerwerte.Erstsiegei.VANILLA,
                still.werte().auftritt("hochwald", "wither").uebernahme().erstsiegEi());
    }
}
