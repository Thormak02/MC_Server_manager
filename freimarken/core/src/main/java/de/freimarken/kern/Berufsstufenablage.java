package de.freimarken.kern;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Wo die gekauften Berufsstufen liegen [08.12.2026, E2, J1] - je Spieler und GRUNDBERUF eine
 * Zahl, keine Zeile heisst Stufe 0. Ablegen eines Berufs laesst die Zeile stehen: Die Stufe
 * ruht und gilt bei der Wiederwahl wieder.
 */
public interface Berufsstufenablage {

    /** Die Stufen dieses Spielers je Grundberuf (nur Stufen ueber 0). */
    Map<String, Integer> stufen(UUID spieler);

    /**
     * Hebt die Stufe um eins - NUR wenn sie noch {@code bisher} ist (0 heisst: noch keine
     * Zeile). Gehoert in den Zug der Abbuchung.
     *
     * @return ob gehoben wurde; {@code false} heisst: jemand war schneller
     */
    boolean hebe(UUID spieler, String beruf, int bisher, Instant am);
}
