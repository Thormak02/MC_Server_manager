package de.freimarken.kern;

import java.util.Map;
import java.util.UUID;

/**
 * Die Erfahrung je Spieler und Grundberuf [11.12.2026, C39] - Tabelle {@code fertigkeiten}.
 *
 * <p>Zugesagt fuer JEDE Umsetzung (FertigkeitsVertrag): ein unbekannter Spieler ist leer;
 * {@link #addiere} ZAEHLT HINZU (nie ersetzen - ein zweiter Schreibzug desselben Zuwachses
 * waere sonst unsichtbar); Spieler und Berufe sind getrennt. Ein Fehler geht als Wurf hinaus.
 */
public interface Fertigkeitsablage {

    /** Hoechstlaenge des Berufsschluessels (Spalte {@code beruf}). */
    int BERUF_LAENGE = 32;

    /** Die Erfahrung je Beruf - leer, wenn er keine hat. */
    Map<String, Long> lies(UUID wer);

    /** Zaehlt {@code erfahrung} (ab 1) zur Erfahrung in diesem Beruf hinzu. */
    void addiere(UUID wer, String beruf, long erfahrung);

    /** Spieler, Beruf und Menge pruefen; sonst IllegalArgumentException. */
    static void pruefe(UUID wer, String beruf, long erfahrung) {
        if (wer == null) {
            throw new IllegalArgumentException("Ohne Spieler keine Erfahrung");
        }
        if (beruf == null || beruf.isBlank() || beruf.length() > BERUF_LAENGE) {
            throw new IllegalArgumentException("Beruf ungueltig: " + beruf);
        }
        if (erfahrung < 1L) {
            throw new IllegalArgumentException("Erfahrung ab 1: " + erfahrung);
        }
    }
}
