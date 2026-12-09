package de.freimarken.kern;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Die Einstellwerte der Hausmiete [08.12.2026, D1] - {@code hausmiete:} in der config.
 *
 * @param an                   ob neue Vertraege geschlossen werden; laufende zahlen weiter
 * @param ausfaelleBisRaeumung nach wie vielen Wochen Sperre der Vertrag endet - 0 = nie
 *                             raeumen (nur sperren)
 * @param kautionWochen        die Kaution in Wochenmieten - 0 = keine Kaution
 * @param hoechstensJeSpieler  wie viele Haeuser ein Spieler hoechstens mietet - 0 = kein
 *                             Deckel
 * @param hoechstensGaeste     wie viele Gaeste ein Haus hoechstens hat (B2) - 0 = kein
 *                             Deckel
 * @param stufen               je Stufe die Wochenmiete in Mark, in der Reihenfolge der Datei
 * @param namensschildLaenge   so viele Zeichen hat das Namensschild am Haus hoechstens (B7),
 *                             1 bis {@link #HOECHSTES_NAMENSSCHILD}
 * @param innenausbau          ob der Mieter im Bauraum bauen darf (B9); false = Bauen aus,
 *                             ein laufender Rueckbau geht weiter
 * @param rueckbauJeTick       so viele Orte setzt der Rueckbau je Schlag zurueck (B10),
 *                             1 bis {@link #HOECHSTER_RUECKBAU_JE_TICK}
 */
public record Hauswerte(boolean an, int ausfaelleBisRaeumung, int kautionWochen,
                        int hoechstensJeSpieler, int hoechstensGaeste,
                        Map<String, Long> stufen, int namensschildLaenge,
                        boolean innenausbau, int rueckbauJeTick) {

    /** Der Innenausbau ab Werk [B9/B10]: aus, bis jeder Weg geprueft und gegengeprueft ist. */
    public static final boolean VORGABE_INNENAUSBAU = false;
    /** Orte je Rueckbau-Schlag ab Werk [B10] und die Obergrenze (zu hoch = Ruckler). */
    public static final int VORGABE_RUECKBAU_JE_TICK = 64;
    public static final int HOECHSTER_RUECKBAU_JE_TICK = 1_024;

    /** Ohne Rueckbau-Zahl - die Vorgabe {@link #VORGABE_RUECKBAU_JE_TICK} [B10]. */
    public Hauswerte(boolean an, int ausfaelleBisRaeumung, int kautionWochen,
                     int hoechstensJeSpieler, int hoechstensGaeste, Map<String, Long> stufen,
                     int namensschildLaenge, boolean innenausbau) {
        this(an, ausfaelleBisRaeumung, kautionWochen, hoechstensJeSpieler, hoechstensGaeste,
                stufen, namensschildLaenge, innenausbau, VORGABE_RUECKBAU_JE_TICK);
    }

    /** Ohne Innenausbau-Schalter - die Vorgabe {@link #VORGABE_INNENAUSBAU} [B9]. */
    public Hauswerte(boolean an, int ausfaelleBisRaeumung, int kautionWochen,
                     int hoechstensJeSpieler, int hoechstensGaeste, Map<String, Long> stufen,
                     int namensschildLaenge) {
        this(an, ausfaelleBisRaeumung, kautionWochen, hoechstensJeSpieler, hoechstensGaeste,
                stufen, namensschildLaenge, VORGABE_INNENAUSBAU);
    }

    public static final long HOECHSTE_MIETE = 10_000_000L;
    public static final int HOECHSTE_ZAHL = 1_000;
    /** Das Namensschild [B7]: Vorgabe (eine Schildzeile, 9.12.) und Obergrenze (Spalte 48). */
    public static final int VORGABE_NAMENSSCHILD = 15;
    public static final int HOECHSTES_NAMENSSCHILD = 32;

    public static final Hauswerte VORGABE = new Hauswerte(true, 3, 1, 1, 8, ordne());

    public Hauswerte {
        if (stufen == null || ausfaelleBisRaeumung < 0 || ausfaelleBisRaeumung > HOECHSTE_ZAHL
                || kautionWochen < 0 || kautionWochen > HOECHSTE_ZAHL
                || hoechstensJeSpieler < 0 || hoechstensJeSpieler > HOECHSTE_ZAHL
                || hoechstensGaeste < 0 || hoechstensGaeste > HOECHSTE_ZAHL) {
            throw new IllegalArgumentException("Hausmiete: Stufen fehlen oder eine Zahl liegt"
                    + " ausserhalb 0 bis " + HOECHSTE_ZAHL);
        }
        for (Map.Entry<String, Long> e : stufen.entrySet()) {
            if (e.getValue() == null || e.getValue() < 0L || e.getValue() > HOECHSTE_MIETE) {
                throw new IllegalArgumentException("Hausmiete: die Miete der Stufe "
                        + e.getKey() + " liegt nicht zwischen 0 und " + HOECHSTE_MIETE);
            }
        }
        if (namensschildLaenge < 1 || namensschildLaenge > HOECHSTES_NAMENSSCHILD) {
            throw new IllegalArgumentException("Hausmiete: das Namensschild hat 1 bis "
                    + HOECHSTES_NAMENSSCHILD + " Zeichen, nicht " + namensschildLaenge);
        }
        if (rueckbauJeTick < 1 || rueckbauJeTick > HOECHSTER_RUECKBAU_JE_TICK) {
            throw new IllegalArgumentException("Hausmiete: rueckbau-je-tick liegt zwischen 1"
                    + " und " + HOECHSTER_RUECKBAU_JE_TICK + ", nicht " + rueckbauJeTick);
        }
        stufen = Collections.unmodifiableMap(new LinkedHashMap<>(stufen));
    }

    /** Ohne Namensschild-Laenge - die Vorgabe {@link #VORGABE_NAMENSSCHILD} [B7]. */
    public Hauswerte(boolean an, int ausfaelleBisRaeumung, int kautionWochen,
                     int hoechstensJeSpieler, int hoechstensGaeste, Map<String, Long> stufen) {
        this(an, ausfaelleBisRaeumung, kautionWochen, hoechstensJeSpieler, hoechstensGaeste,
                stufen, VORGABE_NAMENSSCHILD);
    }

    /** Die Kaution zu einer Wochenmiete. */
    public long kaution(long miete) {
        return Math.multiplyExact((long) kautionWochen, miete);
    }

    /** patrizier, stadthaus, hof - in dieser Reihenfolge (Map.of ist ungeordnet). */
    private static Map<String, Long> ordne() {
        Map<String, Long> o = new LinkedHashMap<>();
        o.put("patrizier", 100_000L);
        o.put("stadthaus", 50_000L);
        o.put("hof", 35_000L);
        return o;
    }
}
