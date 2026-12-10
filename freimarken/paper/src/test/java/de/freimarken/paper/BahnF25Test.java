package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn F25 [10.12.2026]: Der Leserfang von {@link BahnF11Test} sieht auch einen Lese-Helfer,
 * der {@code getConfig()} und einen Pfad bekommt.
 *
 * <p>Gemessener Anlass: A23 liest {@code mitgliedschaft.stiftertafel} im Plugin ueber
 * {@code Jagdliste.aushang(getConfig(), Stiftertafel.PFAD_ORT, klagen)}. Die Ernte kannte
 * nur {@code getConfig().getX(...)}, der Lauf ueber die statischen Leser erreicht keine
 * Instanzmethode - der Eintrag in OHNE_LESER blieb darum gruen, obwohl er gelesen wird.
 * In dieser Kopie gibt es den A23-Aufruf nicht; die Proben geben die Gestalt als Text herein
 * und loesen Helfer und Konstanten am HEUTIGEN Code auf.
 */
@DisplayName("Bahn F25: der Leserfang sieht Lese-Helfer mit getConfig() und einem Pfad")
class BahnF25Test {

    @Test
    @DisplayName("F25-1 - die A23-Gestalt (Helfer, getConfig(), Klasse.KONSTANTE, Umbruch)"
            + " wird geerntet, mit heutigem Helfer und heutiger Konstante")
    void aGestaltWirdGeerntet() throws Exception {
        Set<String> helfer = BahnF11Test.lesehelfer();
        for (String h : List.of("Jagdliste.aushang", "Jagdliste.ganz", "Jagdliste.janein",
                "Jagdliste.welt")) {
            assertTrue(helfer.contains(h), h + " fehlt in " + helfer);
        }
        List<String> falsch = new ArrayList<>();
        Map<String, String> ernte = BahnF11Test.helferleser("FreimarkenPlugin.java",
                "class X {\n    void richte() {\n        Optional<Rennstrecke.Punkt> ort =\n"
                + "                Jagdliste.aushang(getConfig(), Schmiedeliste.PFAD_TAFEL,"
                + " klagen);\n    }\n}\n", helfer, falsch);
        assertEquals(List.of(), falsch);
        assertEquals(Map.of(Schmiedeliste.PFAD_TAFEL, "FreimarkenPlugin.java:4"), ernte);
        // Die echte Ernte laeuft weiter ohne Wurf und kennt die alten Gestalten.
        Map<String, String> echt = BahnF11Test.instanzleser();
        assertTrue(echt.containsKey("auftraege.welt"), echt.toString());
        assertTrue(echt.containsKey(Hausliste.PFAD_WELT), echt.toString());
    }

    @Test
    @DisplayName("F25-2 - Gestalten: eigene Konstante, Konstante anderer Klasse, Zeichenkette,"
            + " plugin.getConfig(); unbekannter Helfer zaehlt nicht; Variable, Verkettung und"
            + " fremde Konstante klagen")
    void gestalten() throws Exception {
        Set<String> helfer = BahnF11Test.lesehelfer();
        // Nur nicht-private Helfer mit (ConfigurationSection, String pfad, ...).
        assertFalse(helfer.contains("Jagdliste.station"), helfer.toString());
        assertFalse(helfer.contains("Werbeliste.aushang"), helfer.toString());
        assertFalse(helfer.contains("Truhenliste.stellen"), helfer.toString());

        List<String> falsch = new ArrayList<>();
        Map<String, String> ernte = BahnF11Test.helferleser("Schmiedeliste.java", """
                a = Jagdliste.aushang(getConfig(), PFAD_TAFEL, klagen);
                b = Jagdliste.ganz(getConfig(), Hausliste.PFAD_WELT, 1, 0, 9, klagen, bericht);
                c = Jagdliste.janein(getConfig(), "probe.schalter", true, klagen, bericht);
                d = Jagdliste.welt(plugin.getConfig(),
                        "probe.welt", klagen, bericht);
                e = Truhenliste.stellen(getConfig(), WELT, klagen);
                f = Werbeliste.aushang(getConfig(), klagen);
                """, helfer, falsch);
        assertEquals(List.of(), falsch);
        assertEquals(Map.of(
                Schmiedeliste.PFAD_TAFEL, "Schmiedeliste.java:1",
                Hausliste.PFAD_WELT, "Schmiedeliste.java:2",
                "probe.schalter", "Schmiedeliste.java:3",
                "probe.welt", "Schmiedeliste.java:4"), ernte);

        List<String> klagen = new ArrayList<>();
        Map<String, String> nichts = BahnF11Test.helferleser("Schmiedeliste.java", """
                a = Jagdliste.aushang(getConfig(), pfad, klagen);
                b = Jagdliste.ganz(getConfig(), PFAD + ".zahl", 1, 0, 9, klagen, bericht);
                c = Jagdliste.janein(getConfig(), Gibtsnicht.PFAD_X, true, klagen, bericht);
                d = Jagdliste.welt(getConfig(), PFAD_GIBTSNICHT, klagen, bericht);
                """, helfer, klagen);
        assertEquals(Map.of(), nichts);
        assertEquals(List.of(
                "Schmiedeliste.java:1: Jagdliste.aushang(getConfig(), ...) - Pfad in anderer"
                        + " Gestalt, Zeichenkette oder Konstante noetig",
                "Schmiedeliste.java:2: Jagdliste.ganz(getConfig(), ...) - Pfad in anderer"
                        + " Gestalt, Zeichenkette oder Konstante noetig",
                "Schmiedeliste.java:3: Jagdliste.janein(getConfig(), ...) - Pfad nicht"
                        + " aufloesbar",
                "Schmiedeliste.java:4: Jagdliste.welt(getConfig(), ...) - Pfad nicht"
                        + " aufloesbar"), klagen);
    }
}
