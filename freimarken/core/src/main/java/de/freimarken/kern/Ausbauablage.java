package de.freimarken.kern;

import java.util.Map;

/**
 * Wo die Ausbaustufe jeder Freistadt liegt [07.12.2026, C1]. Keine Zeile heisst Stufe 1.
 *
 * <p>{@link #erhoehe} ist der Riegel gegen den doppelten Kauf: Er hebt nur, wenn die
 * Stufe NOCH auf {@code bisher} steht - dasselbe Muster wie bei den Heimatplaetzen.
 */
public interface Ausbauablage {

    /** Die gespeicherte Stufe dieser Stadt; 1, wenn keine Zeile da ist. */
    int stufe(long stadtId);

    /** Alle gespeicherten Stufen - fuer den Zwischenspeicher beim Start. */
    Map<Long, Integer> alle();

    /**
     * Hebt die Stufe von {@code bisher} auf {@code bisher + 1}.
     *
     * @return {@code false}, wenn sie nicht mehr auf {@code bisher} stand
     */
    boolean erhoehe(long stadtId, int bisher);

    /**
     * Die vom Besitzer gesetzten Verkaufsgebuehren [Nutzer 07.12.2026] - nur Staedte, die
     * eine gesetzt haben. Gelesen beim Start, fuer den Zwischenspeicher.
     */
    Map<Long, Integer> gebuehren();

    /**
     * Setzt die Verkaufsgebuehr dieser Stadt. Legt die Zeile auf Stufe 1 an, wenn es noch
     * keine gibt - {@link #erhoehe} von 1 muss eine solche Zeile darum heben koennen.
     */
    void setzeGebuehr(long stadtId, int prozent);
}
