package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Eine Zeile des Rueckbau-Journals [09.12.2026, B8]: der Ursprung EINES Blockorts in einem
 * Miethaus, gemerkt bei der ersten Aenderung (Tabelle {@code haus_rueckbau}).
 *
 * <p>Die Grenzen stehen hier und nicht in den Ablagen: So scheitern die fluechtige und die
 * Datenbankfassung an derselben Stelle mit demselben Typ, und die Spalte schneidet nie
 * stumm ab.
 *
 * @param haus      der Hausschluessel aus {@code hausmiete.haeuser}; die Welt ist
 *                  {@code hausmiete.welt}
 * @param ort       der Block
 * @param ursprung  der BlockData-Text VOR der ersten Aenderung (Luft ist ein Ursprung)
 * @param gemerktAm wann gemerkt wurde - kommt herein, die Ablage entscheidet nie "jetzt"
 * @param mieter    wem der Hausrat beim Rueckbau zusteht [B9] - {@code null} nur bei Zeilen
 *                  von vor Schritt 95 (die baut der Rueckbau nicht)
 */
public record Rueckbaueintrag(String haus, Haus.Punkt ort, String ursprung,
                              Instant gemerktAm, UUID mieter) {

    /** Ohne Mieter [B8] - {@code null}. */
    public Rueckbaueintrag(String haus, Haus.Punkt ort, String ursprung, Instant gemerktAm) {
        this(haus, ort, ursprung, gemerktAm, null);
    }

    /** So lang darf ein Hausschluessel hier sein - die Spalte {@code haus}. */
    public static final int HOECHSTE_HAUSLAENGE = 32;

    /** So lang darf ein BlockData-Text sein - die Spalte {@code ursprung}. */
    public static final int HOECHSTE_URSPRUNGSLAENGE = 1024;

    public Rueckbaueintrag {
        pruefeHaus(haus);
        if (ort == null) {
            throw new IllegalArgumentException("Ohne Ort gibt es nichts zu merken");
        }
        if (ursprung == null || ursprung.isBlank()) {
            throw new IllegalArgumentException("Ohne Ursprung gibt es nichts zurueckzusetzen"
                    + " - Luft ist ein Ursprung, leer nicht");
        }
        if (ursprung.length() > HOECHSTE_URSPRUNGSLAENGE) {
            throw new IllegalArgumentException("Ursprung zu lang (" + ursprung.length()
                    + " Zeichen, hoechstens " + HOECHSTE_URSPRUNGSLAENGE + ")");
        }
        if (gemerktAm == null) {
            throw new IllegalArgumentException("Ohne Zeitpunkt wird nichts gemerkt");
        }
    }

    /** Prueft einen Hausschluessel - dieselbe Regel fuer jede Frage nach einem Haus. */
    static void pruefeHaus(String haus) {
        if (haus == null || haus.isBlank()) {
            throw new IllegalArgumentException("Ohne Haus gibt es kein Journal");
        }
        if (haus.length() > HOECHSTE_HAUSLAENGE) {
            throw new IllegalArgumentException("Hausschluessel zu lang (" + haus.length()
                    + " Zeichen, hoechstens " + HOECHSTE_HAUSLAENGE + ")");
        }
    }
}
