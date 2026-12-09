package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Werkstattregel.Stueck;
import de.freimarken.kern.Werkstattregel.Weg;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Die Werkstattregel (E10/E4)")
class WerkstattregelTest {

    private static Stueck werkzeug(int schaden, boolean mending) {
        return new Stueck("diamond_pickaxe", true, schaden, mending);
    }

    @Test
    @DisplayName("Reparatur: weniger Schaden als der erste Eingang - gleich viel ist keine")
    void reparatur() {
        Stueck buch = new Stueck("enchanted_book", false, 0, false);
        assertTrue(Werkstattregel.istReparatur(werkzeug(500, false), Stueck.LEER,
                werkzeug(100, false)));
        assertTrue(Werkstattregel.istReparatur(werkzeug(1, false), Stueck.LEER,
                werkzeug(0, false)));
        // Umbenennen und Buch auf Werkzeug: Schaden bleibt.
        assertFalse(Werkstattregel.istReparatur(werkzeug(500, false), Stueck.LEER,
                werkzeug(500, false)));
        assertFalse(Werkstattregel.istReparatur(werkzeug(500, false), buch,
                werkzeug(500, false)));
        // Frisch plus frisch: Verzauberungen zusammenlegen, kein Schaden verschwindet.
        assertFalse(Werkstattregel.istReparatur(werkzeug(0, false), werkzeug(0, false),
                werkzeug(0, false)));
        // Der Uebertrag: frisch vorn, beschaedigt hinten - das Ergebnis traegt keinen Schaden.
        assertTrue(Werkstattregel.istReparatur(werkzeug(0, false), werkzeug(1500, false),
                werkzeug(0, false)));
        // Kein Ergebnis oder keine Haltbarkeit: keine Reparatur.
        assertFalse(Werkstattregel.istReparatur(werkzeug(500, false), Stueck.LEER,
                Stueck.LEER));
        assertFalse(Werkstattregel.istReparatur(werkzeug(0, false), werkzeug(1500, false),
                Stueck.LEER));
        assertFalse(Werkstattregel.istReparatur(Stueck.LEER, Stueck.LEER, werkzeug(0, false)));
        assertFalse(Werkstattregel.istReparatur(new Stueck("book", false, 3, false),
                new Stueck("book", false, 3, false), new Stueck("book", false, 0, false)));
    }

    @Test
    @DisplayName("Wolfspanzer: Hornschild auf einen beschaedigten Panzer am Wolf - sonst nicht")
    void wolfspanzer() {
        Stueck panzer = new Stueck("wolf_armor", true, 20, false);
        assertTrue(Werkstattregel.istSchuppenReparatur(true, "armadillo_scute", panzer));
        assertFalse(Werkstattregel.istSchuppenReparatur(false, "armadillo_scute", panzer));
        assertFalse(Werkstattregel.istSchuppenReparatur(true, "bone", panzer));
        assertFalse(Werkstattregel.istSchuppenReparatur(true, "armadillo_scute",
                new Stueck("wolf_armor", true, 0, false)));
        assertFalse(Werkstattregel.istSchuppenReparatur(true, "armadillo_scute", Stueck.LEER));
    }

    @Test
    @DisplayName("Gravur: Umbenennen nur, wenn ein Ergebnis da ist und der Name wechselt")
    void gravurUmbenennen() {
        assertTrue(Werkstattregel.istGravurUmbenennung(true, true, "a", "b"));
        assertTrue(Werkstattregel.istGravurUmbenennung(true, true, "a", ""));
        assertFalse(Werkstattregel.istGravurUmbenennung(true, true, "a", "a"));
        assertFalse(Werkstattregel.istGravurUmbenennung(false, true, "a", "b"));
        assertFalse(Werkstattregel.istGravurUmbenennung(true, false, "a", "b"));
    }

    @Test
    @DisplayName("Mending: neu ist gesperrt, schon da bringt nichts")
    void mending() {
        assertTrue(Werkstattregel.bringtMending(werkzeug(0, false), werkzeug(0, true)));
        assertFalse(Werkstattregel.bringtMending(werkzeug(0, true), werkzeug(0, true)));
        assertFalse(Werkstattregel.bringtMending(werkzeug(0, false), werkzeug(0, false)));
        assertFalse(Werkstattregel.bringtMending(werkzeug(0, true), Stueck.LEER));
    }

    @Test
    @DisplayName("Schleifstein: BEIDE Plaetze mit Haltbarkeit - ein Stueck allein entzaubert")
    void schleifstein() {
        assertTrue(Werkstattregel.istSchleifsteinReparatur(werkzeug(0, false),
                werkzeug(300, false)));
        assertFalse(Werkstattregel.istSchleifsteinReparatur(werkzeug(300, false),
                Stueck.LEER));
        assertFalse(Werkstattregel.istSchleifsteinReparatur(Stueck.LEER,
                werkzeug(300, false)));
        assertFalse(Werkstattregel.istSchleifsteinReparatur(werkzeug(300, false),
                new Stueck("enchanted_book", false, 0, true)));
    }

    @Test
    @DisplayName("Vorlage: alle 18 Verzierungen, NICHT die Netherit-Aufwertung")
    void vorlagen() {
        List<String> muster = List.of("sentry", "dune", "coast", "wild", "ward", "eye", "vex",
                "tide", "snout", "rib", "spire", "wayfinder", "shaper", "silence", "raiser",
                "host", "flow", "bolt");
        assertEquals(18, muster.size());
        for (String name : muster) {
            assertTrue(Werkstattregel.istVerzierungsvorlage(
                    name + "_armor_trim_smithing_template"), name);
        }
        assertFalse(Werkstattregel.istVerzierungsvorlage(
                "netherite_upgrade_smithing_template"));
        assertFalse(Werkstattregel.istVerzierungsvorlage("diamond"));
        assertFalse(Werkstattregel.istVerzierungsvorlage(""));
        assertFalse(Werkstattregel.istVerzierungsvorlage(null));
    }

    @Test
    @DisplayName("Rezept: nur minecraft:repair_item ist das Reparaturrezept")
    void rezept() {
        assertTrue(Werkstattregel.istReparaturrezept("minecraft:repair_item"));
        assertFalse(Werkstattregel.istReparaturrezept("repair_item"));
        assertFalse(Werkstattregel.istReparaturrezept(
                "minecraft:sentry_armor_trim_smithing_template"));
        assertFalse(Werkstattregel.istReparaturrezept(null));
    }

    @Test
    @DisplayName("Werte: Hauptschalter UND Liste - aus sperrt nichts")
    void schalter() {
        var an = new Werkstattregel.Werte(true, EnumSet.of(Weg.SCHLEIFSTEIN), "");
        assertTrue(an.sperrt(Weg.SCHLEIFSTEIN));
        assertFalse(an.sperrt(Weg.AMBOSS_REPARATUR));
        var aus = new Werkstattregel.Werte(false, EnumSet.allOf(Weg.class), "");
        for (Weg weg : Weg.values()) {
            assertFalse(aus.sperrt(weg), weg.datei());
        }
        assertTrue(aus.bericht().startsWith("Werkstatt: AUS"), aus.bericht());
    }

    @Test
    @DisplayName("Namen: unbekannt wird beklagt, leere Liste sperrt nichts, Gross/Klein gleich")
    void namen() {
        List<String> klagen = new ArrayList<>();
        var werte = Werkstattregel.Werte.aus(true,
                List.of("Schleifstein", "mending-wirkung", "amboss", " "), " Unbreaking ",
                klagen);
        assertEquals(Set.of(Weg.SCHLEIFSTEIN, Weg.MENDING_WIRKUNG), werte.gesperrt());
        assertEquals(1, klagen.size());
        assertTrue(klagen.get(0).startsWith("werkstatt.sperren: 'amboss' ist kein Weg"),
                klagen.get(0));
        assertEquals("unbreaking", werte.mendingErsatz());
        List<String> keine = new ArrayList<>();
        var leer = Werkstattregel.Werte.aus(true, List.of(), null, keine);
        assertEquals(List.of(), keine);
        for (Weg weg : Weg.values()) {
            assertFalse(leer.sperrt(weg), weg.datei());
        }
        assertEquals("", leer.mendingErsatz());
        assertNull(Weg.zuName("nix"));
        assertNull(Weg.zuName(null));
    }

    @Test
    @DisplayName("Bericht: an nennt jeden gesperrten und jeden offenen Weg")
    void bericht() {
        var werte = new Werkstattregel.Werte(true,
                EnumSet.of(Weg.AMBOSS_REPARATUR, Weg.MENDING_WIRKUNG), "");
        String zeile = werte.bericht();
        assertTrue(zeile.startsWith("Werkstatt-Sperren aktiv: amboss-reparatur,"
                + " mending-wirkung. Offen: schleifstein,"), zeile);
        assertTrue(zeile.endsWith("Mending-Ersatz im Buch: keiner (Buch faellt weg)."), zeile);
    }
}
