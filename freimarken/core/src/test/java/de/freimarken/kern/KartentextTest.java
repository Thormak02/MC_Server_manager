package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Text fuer die Karte der Freistaedte - maskiert, bevor er als HTML angezeigt wird
 * [Plan 15 Zeile 18a, K7].
 *
 * <p>Die Erwartungen stehen als fertige Zeichenketten da und kommen nicht aus der
 * geprueften Methode.
 */
@DisplayName("Der Kartentext")
class KartentextTest {

    @Test
    @DisplayName("1 - alle fuenf Zeichen werden maskiert, jedes einzeln")
    void alleFuenfZeichen() {
        assertEquals("&amp;", Kartentext.html("&"));
        assertEquals("&lt;", Kartentext.html("<"));
        assertEquals("&gt;", Kartentext.html(">"));
        assertEquals("&quot;", Kartentext.html("\""));
        assertEquals("&#39;", Kartentext.html("'"));
        assertEquals("&lt;b onclick=&quot;x&quot;&gt;Tom &amp; Jerry&#39;s&lt;/b&gt;",
                Kartentext.html("<b onclick=\"x\">Tom & Jerry's</b>"));
    }

    @Test
    @DisplayName("2 - ein schon maskiertes Zeichen wird nicht halb zurueckverwandelt")
    void undZuerstInEinemDurchlauf() {
        // Wer erst die Klammern ersetzt und danach das Und, macht aus "<" ein "&amp;lt;".
        assertEquals("&amp;lt;", Kartentext.html("&lt;"));
        assertEquals("&lt;&amp;", Kartentext.html("<&"));
    }

    @Test
    @DisplayName("3 - ein gewoehnlicher Name bleibt, null wird leer")
    void gewoehnlichBleibt() {
        assertEquals("carastadt - 2 Stadtbuerger", Kartentext.html("carastadt - 2 Stadtbuerger"));
        assertEquals("", Kartentext.html(null));
    }
}
