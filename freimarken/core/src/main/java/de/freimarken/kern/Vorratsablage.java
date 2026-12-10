package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Wo der Vorrat an Verbrauchsware liegt [10.12.2026, A28] - je Traeger und Art eine Zahl
 * Ladungen. Zugesagt fuer JEDE Umsetzung (VorratVertrag):
 * <ul>
 *   <li>ein unbekannter Traeger hat 0 Ladungen;</li>
 *   <li>{@link #fuegeHinzu} ADDIERT zum Bestand, nur mit mehr als 0 Ladungen;</li>
 *   <li>{@link #verbrauche} nimmt genau eine Ladung, nur wenn eine da ist - nie unter 0, und
 *       bei zwei gleichzeitigen Verbraeuchen der letzten Ladung gewinnt genau einer.</li>
 * </ul>
 * Ein Fehler des Speichers geht als Wurf hinaus; die Ablage faengt nichts.
 */
public interface Vorratsablage {

    /** Die Ladungen dieses Traegers fuer diese Art - 0, wenn er keine hat. */
    int gib(UUID traeger, Vorratsart art);

    /**
     * Legt {@code ladungen} (mehr als 0) zum Bestand und gibt den neuen Bestand zurueck.
     * Bei der Datenbank wird er nach dem Schreiben neu gelesen und kann dann schon eine
     * gleichzeitige fremde Zugabe enthalten [Merge 28].
     *
     * @param jetzt der Zeitpunkt fuer {@code zuletzt} - aus Java, nie aus der Datenbank
     */
    int fuegeHinzu(UUID traeger, Vorratsart art, int ladungen, Instant jetzt);

    /**
     * Nimmt eine Ladung, wenn eine da ist.
     *
     * @return {@code true} genau dann, wenn diese Ladung jetzt genommen wurde
     */
    boolean verbrauche(UUID traeger, Vorratsart art, Instant jetzt);

    /** Hinzugefuegt wird nur mehr als 0 - ein Abzug geht nur ueber verbrauche. */
    static void pruefeMenge(int mehr) {
        if (mehr <= 0) {
            throw new IllegalArgumentException("Hinzufuegen nur mit mehr als 0 Ladungen: "
                    + mehr);
        }
    }
}
