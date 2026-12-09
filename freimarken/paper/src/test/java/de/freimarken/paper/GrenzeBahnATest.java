package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Quelltexttafeln der Bahn A [08.12.2026, R0-Regel: eigene Klasse, Kennung 31ka..].
 */
@DisplayName("Grenzen der Bahn A")
class GrenzeBahnATest {

    private static String plugintext() {
        return Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString()
                        .equals("FreimarkenPlugin.java"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("FreimarkenPlugin.java fehlt")));
    }

    @Test
    @DisplayName("31ka - das Kosmetikhaus des Plugins rechnet den Monat in der Zone des"
            + " Servers, nicht in der UTC-Vorgabe des kurzen Baus")
    void kosmetikhausMitZone() {
        // [E9] Der Riegel der Saison hat seine Proben im Kern (KosmetikSaisonBahnATest).
        // Ohne diesen Anschluss liefe das Plugin ueber den kurzen Bau mit UTC, und am
        // Monatsende verkaufte es eine Stunde zu lang oder zu kurz - stumm.
        String plugin = plugintext();
        assertEquals(1, Quellen.zaehle(plugin, "new Kosmetikhaus("),
                "genau ein Kosmetikhaus im Plugin");
        int haus = plugin.indexOf("new Kosmetikhaus(");
        // Bis zur schliessenden Klammer des Baus - der Wandel darin hat eigene Semikolons.
        int tiefe = 0;
        int ende = haus;
        while (ende < plugin.length()) {
            char zeichen = plugin.charAt(ende);
            if (zeichen == '(') {
                tiefe++;
            } else if (zeichen == ')' && --tiefe == 0) {
                break;
            }
            ende++;
        }
        String bau = String.join(" ", plugin.substring(haus, ende).split("\\s+"));
        assertTrue(bau.contains("}, () -> wirtschaft.werte().zeit().zone(), uhr::instant, () ->"
                        + " Kartenziel.stadtschmuckSichtbar("),
                "das Kosmetikhaus bekommt nicht die Zone der Wirtschaft vor der Uhr: " + bau);
    }
}
