package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Einstellung der Gutscheinwache - welche Befehle keinen Gutscheincode tragen duerfen
 * (Gutachten g4, Funde 1 und 2; Entscheidung des Betreibers vom 01.12.2026).
 */
@DisplayName("Die Gutscheinwerte")
class GutscheinwerteTest {

    @Test
    @DisplayName("1 - die Vorgabe: me, say, teammsg, tm - und kein Befehl an EINEN Empfaenger")
    void vorgabe() {
        // Ausgeschrieben und nicht aus VORGABE_WACHE_BEFEHLE geholt: Faellt ein Name aus
        // der Vorgabe, geht ein Code ueber ihn an alle Spieler.
        assertEquals(List.of("me", "say", "teammsg", "tm"),
                Gutscheinwerte.VORGABE.wacheBefehle());
        for (String privat : new String[] {"msg", "tell", "w"}) {
            assertFalse(Gutscheinwerte.VORGABE.wacheBefehle().contains(privat),
                    "einen Code privat weiterzugeben ist erlaubt: " + privat);
        }
        assertEquals(List.of(), Gutscheinwerte.VORGABE.ungereimtheiten());
        assertEquals(Gutscheinwerte.VORGABE, Wirtschaftswerte.VORGABE.gutschein(),
                "und sie steht im Gesamtsatz");
    }

    @Test
    @DisplayName("2 - die Namen in EINER Form: ohne Schraegstrich, ohne Namensraum, klein")
    void form() {
        var werte = new Gutscheinwerte(Arrays.asList("/ME", "minecraft:say", " Tm ", "me"));
        assertEquals(List.of("me", "say", "tm"), werte.wacheBefehle());
        assertThrows(IllegalArgumentException.class,
                () -> new Gutscheinwerte(Arrays.asList("me", " ")));
        assertThrows(IllegalArgumentException.class,
                () -> new Gutscheinwerte(Arrays.asList("me", null)));
        assertThrows(IllegalArgumentException.class,
                () -> new Gutscheinwerte(List.of("minecraft:")));
        assertThrows(IllegalArgumentException.class, () -> new Gutscheinwerte(null));
    }

    @Test
    @DisplayName("3 - bewacht wird das erste Wort, auch mit Namensraum")
    void bewacht() {
        var werte = Gutscheinwerte.VORGABE;
        for (String getippt : new String[] {"/me ABCD-EFGH-JKLM-NPQR", "/ME hallo",
                "/minecraft:me x", "/say x", "/teammsg x", "/tm x", "/tm", "//say x"}) {
            assertTrue(werte.bewachtBefehl(getippt), getippt);
        }
        for (String getippt : new String[] {"/msg Bob ABCD-EFGH-JKLM-NPQR", "/tell Bob x",
                "/w Bob x", "/mex", "/gutschein ABCD-EFGH-JKLM-NPQR", "/", "", null}) {
            assertFalse(werte.bewachtBefehl(getippt), String.valueOf(getippt));
        }
        // Ein Eintrag mit Namensraum faengt den Befehl in BEIDEN Gestalten.
        var mitRaum = new Gutscheinwerte(List.of("chat:rundruf"));
        assertTrue(mitRaum.bewachtBefehl("/chat:rundruf x"));
        assertTrue(mitRaum.bewachtBefehl("/rundruf x"));
    }

    @Test
    @DisplayName("4 - eine leere Liste gilt, und der Bericht sagt, was sie heisst")
    void leer() {
        var leer = Gutscheinwerte.VORGABE.mitWacheBefehle(List.of());
        assertEquals(List.of(), leer.wacheBefehle());
        assertFalse(leer.bewachtBefehl("/me x"));
        List<String> saetze = leer.ungereimtheiten();
        assertEquals(1, saetze.size(), saetze.toString());
        assertTrue(saetze.get(0).startsWith(Gutscheinwerte.PFAD_WACHE_BEFEHLE), saetze.get(0));
    }

    @Test
    @DisplayName("5 - ein Neuladen nennt die Liste in BEIDE Richtungen, und Unveraendertes schweigt")
    void neuladen() {
        // Die Neuladezeile (Tafel 31cw haelt, dass es sie gibt; hier steht, dass sie das
        // Richtige sagt). Ohne sie wechselte die Liste stumm.
        var stand = new Wirtschaftsstand(Wirtschaftswerte.VORGABE);

        var weg = stand.uebernimm(Wirtschaftswerte.VORGABE.mitGutschein(
                Gutscheinwerte.VORGABE.mitWacheBefehle(List.of("me", "rundruf"))));
        assertEquals(List.of(Gutscheinwerte.PFAD_WACHE_BEFEHLE
                        + ": 4 -> 2 Namen, dazu: rundruf, weg: say, teammsg, tm"),
                weg.geaendert());
        assertTrue(stand.werte().gutschein().bewachtBefehl("/rundruf x"),
                "und der neue Wert GILT danach");

        var her = stand.uebernimm(Wirtschaftswerte.VORGABE);
        assertEquals(List.of(Gutscheinwerte.PFAD_WACHE_BEFEHLE
                        + ": 2 -> 4 Namen, dazu: say, teammsg, tm, weg: rundruf"),
                her.geaendert());

        assertEquals(List.of(), stand.uebernimm(Wirtschaftswerte.VORGABE).geaendert(),
                "unveraendert: keine Zeile");
    }

    @Test
    @DisplayName("6 - ohne Gutscheinwerte gibt es keinen Gesamtsatz")
    void ohneWerteKeinSatz() {
        assertThrows(IllegalArgumentException.class,
                () -> Wirtschaftswerte.VORGABE.mitGutschein(null));
    }

    @Test
    @DisplayName("7 - der Befehl zum Einloesen kommt in KEINER Gestalt in die Liste, me bleibt")
    void einloesebefehl() {
        // Ausgeschrieben: Unter diesem Namen meldet GutscheinBefehle den Befehl an, und
        // GutscheinBefehlTest tippt ihn so. Bewacht, braeche die Wache jedes Einloesen ab
        // (Gutachten j1, Fund 3).
        assertEquals("gutschein", Gutscheinwerte.EINLOESEBEFEHL);
        for (String eintrag : new String[] {"gutschein", "GUTSCHEIN", "freimarken:gutschein",
                "/Freimarken:Gutschein", " gutschein "}) {
            var nein = assertThrows(IllegalArgumentException.class,
                    () -> new Gutscheinwerte(List.of("me", eintrag)), eintrag);
            assertTrue(nein.getMessage().contains(Gutscheinwerte.PFAD_WACHE_BEFEHLE)
                    && nein.getMessage().contains("der Befehl zum Einloesen"),
                    nein.getMessage());
            // Auch der Weg des Neuladens kommt nicht daran vorbei.
            assertThrows(IllegalArgumentException.class,
                    () -> Gutscheinwerte.VORGABE.mitWacheBefehle(List.of(eintrag)), eintrag);
        }
        // Die Gegenrichtung: Gesperrt ist nur der Befehl selbst, kein aehnlicher Name -
        // und me bleibt.
        var aehnlich = new Gutscheinwerte(List.of("me", "gutscheine", "gutschein2"));
        assertEquals(List.of("me", "gutscheine", "gutschein2"), aehnlich.wacheBefehle());
        assertFalse(aehnlich.bewachtBefehl("/gutschein ABCD-EFGH-JKLM-NPQR"));
    }
}
