package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.OptionalLong;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Regel der Laufspur - jeder Ausschluss in beide Richtungen, die Drossel an der Grenze.
 *
 * <p>Jede Probe aendert GENAU EINE Sache gegenueber dem Grundfall, der zeichnet: Ein
 * Ausschluss, der nur zusammen mit einem anderen greift, waere sonst nicht zu sehen.
 */
@DisplayName("Die Regel der Laufspur")
class SpurregelTest {

    /** Die Werte: alle 150 ms, in der Datei steht nur der NAME altfurt. */
    private static final Kosmetikwerte.Spurwerte WERTE =
            new Kosmetikwerte.Spurwerte(150, 32, 2, Set.of("altfurt"));

    /** Der SCHLUESSEL zu altfurt - so traegt ihn die Welt. */
    private static final Set<String> SCHLUESSEL = Set.of("freimarken:altfurt");

    /** Sichtbar, in altfurt - hier wird gezeichnet. */
    private static final Effektlage OFFEN =
            new Effektlage("freimarken:altfurt", false, false, false);

    private static boolean zeichne(Effektlage lage) {
        return Spurregel.zeichne(lage, 10_000L, OptionalLong.empty(), WERTE, SCHLUESSEL);
    }

    @Test
    @DisplayName("1 - der Grundfall zeichnet - die Gegenrichtung jedes Ausschlusses")
    void grundfall() {
        assertTrue(zeichne(OFFEN));
        assertTrue(Spurregel.zeichne(OFFEN, 0L, OptionalLong.empty(), WERTE, SCHLUESSEL),
                "ohne fruehere Spur gibt es keine Drossel - auch nicht bei der Uhr 0");
    }

    @Test
    @DisplayName("2 - nur in einer der Welten, und verglichen wird der SCHLUESSEL")
    void welt() {
        assertFalse(zeichne(new Effektlage("freimarken:marktstadt", false, false, false)),
                "eine Welt, die nicht in der Liste steht");
        assertFalse(zeichne(new Effektlage("altfurt", false, false, false)),
                "der NAME ist nicht der Schluessel - die Welt traegt freimarken:altfurt");
        assertFalse(Spurregel.zeichne(OFFEN, 10_000L, OptionalLong.empty(), WERTE, Set.of()),
                "eine leere Liste heisst in keiner Welt");
    }

    @Test
    @DisplayName("3 - kein Zuschauer, nicht unsichtbar, nicht versteckt - je einzeln")
    void verborgen() {
        assertFalse(zeichne(new Effektlage("freimarken:altfurt", true, false, false)),
                "ein Zuschauer zeichnet keine Spur");
        assertFalse(zeichne(new Effektlage("freimarken:altfurt", false, true, false)),
                "ein Unsichtbarer zeichnet keine Spur - sie verriete, wo er geht");
        assertFalse(zeichne(new Effektlage("freimarken:altfurt", false, false, true)),
                "ein Versteckter zeichnet keine Spur");
    }

    @Test
    @DisplayName("4 - die Drossel an der Grenze: abstand-ms minus eins nein, genau und plus eins ja")
    void drossel() {
        OptionalLong vorhin = OptionalLong.of(1_000L);
        assertFalse(Spurregel.zeichne(OFFEN, 1_149L, vorhin, WERTE, SCHLUESSEL), "149 ms");
        assertTrue(Spurregel.zeichne(OFFEN, 1_150L, vorhin, WERTE, SCHLUESSEL), "150 ms");
        assertTrue(Spurregel.zeichne(OFFEN, 1_151L, vorhin, WERTE, SCHLUESSEL), "151 ms");

        // Der Abstand kommt aus den WERTEN und nicht aus einer Zahl im Programm.
        var langsam = new Kosmetikwerte.Spurwerte(500, 32, 2, Set.of("altfurt"));
        assertFalse(Spurregel.zeichne(OFFEN, 1_499L, vorhin, langsam, SCHLUESSEL), "499 ms");
        assertTrue(Spurregel.zeichne(OFFEN, 1_500L, vorhin, langsam, SCHLUESSEL), "500 ms");
    }

    @Test
    @DisplayName("5 - eine Lage ohne Welt gibt es nicht")
    void lageOhneWelt() {
        assertThrows(IllegalArgumentException.class,
                () -> new Effektlage(null, false, false, false));
        assertThrows(IllegalArgumentException.class,
                () -> new Effektlage(" ", false, false, false));
    }
}
