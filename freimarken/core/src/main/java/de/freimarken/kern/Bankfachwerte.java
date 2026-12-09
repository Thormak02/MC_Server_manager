package de.freimarken.kern;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Die Einstellwerte der Bankfaecher [07.12.2026, C3] - {@code bankfach:} in der config.
 *
 * @param an                 ob neue Faecher gemietet werden koennen. Laufende Faecher
 *                           zahlen auch abgeschaltet weiter
 * @param groessen           je Groesse Reihen (1 bis 6, je 9 Plaetze) und Wochenmiete, in
 *                           der Reihenfolge der Datei
 * @param hoechstensJeSpieler wie viele laufende Faecher ein Spieler hoechstens hat - 0 =
 *                           kein Deckel
 * @param raeumungNachWochen nach wie vielen Wochen Sperre der Inhalt ins Abholfach wandert
 *                           und das Fach endet - 0 = nie raeumen (nur sperren)
 */
public record Bankfachwerte(boolean an, Map<String, Groesse> groessen, int hoechstensJeSpieler,
                            int raeumungNachWochen, int mindestTage) {

    /** Die Mindestlaufzeit ab Werk: eine Woche [08.12.2026, Gesamtgutachten E1]. */
    public static final int VORGABE_MINDEST_TAGE = 7;

    /** Ohne Mindestlaufzeit genannt: die Vorgabe. */
    public Bankfachwerte(boolean an, Map<String, Groesse> groessen, int hoechstensJeSpieler,
                         int raeumungNachWochen) {
        this(an, groessen, hoechstensJeSpieler, raeumungNachWochen, VORGABE_MINDEST_TAGE);
    }

    public static final long HOECHSTE_MIETE = 10_000_000L;
    public static final int HOECHSTE_REIHEN = 6;
    public static final int PLAETZE_JE_REIHE = 9;
    public static final int HOECHSTE_ZAHL = 1_000;

    /** Eine Groesse: Reihen und Wochenmiete. */
    public record Groesse(int reihen, long mieteJeWoche) {
        public Groesse {
            if (reihen < 1 || reihen > HOECHSTE_REIHEN || mieteJeWoche < 0L
                    || mieteJeWoche > HOECHSTE_MIETE) {
                throw new IllegalArgumentException("Bankfach: 1 bis " + HOECHSTE_REIHEN
                        + " Reihen, Miete 0 bis " + HOECHSTE_MIETE);
            }
        }

        public int plaetze() {
            return reihen * PLAETZE_JE_REIHE;
        }
    }

    public static final Bankfachwerte VORGABE = new Bankfachwerte(true, ordne(Map.of(
            "klein", new Groesse(3, 1_500L), "gross", new Groesse(6, 4_000L))), 0, 3);

    public Bankfachwerte {
        if (groessen == null || hoechstensJeSpieler < 0 || hoechstensJeSpieler > HOECHSTE_ZAHL
                || raeumungNachWochen < 0 || raeumungNachWochen > HOECHSTE_ZAHL
                || mindestTage < 0 || mindestTage > HOECHSTE_ZAHL) {
            throw new IllegalArgumentException("Bankfach: Groessen fehlen oder eine Zahl liegt"
                    + " ausserhalb 0 bis " + HOECHSTE_ZAHL);
        }
        groessen = Collections.unmodifiableMap(new LinkedHashMap<>(groessen));
    }

    /** klein vor gross - Map.of ist ungeordnet. */
    private static Map<String, Groesse> ordne(Map<String, Groesse> m) {
        Map<String, Groesse> o = new LinkedHashMap<>();
        o.put("klein", m.get("klein"));
        o.put("gross", m.get("gross"));
        return o;
    }
}
