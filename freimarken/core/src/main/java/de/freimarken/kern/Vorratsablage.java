package de.freimarken.kern;

import java.time.Instant;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Wo der Vorrat an Verbrauchsware liegt [10.12.2026, A28] - je Traeger und Art eine Zahl
 * Ladungen. Zugesagt fuer JEDE Umsetzung (VorratVertrag):
 * <ul>
 *   <li>ein unbekannter Traeger hat 0 Ladungen;</li>
 *   <li>{@link #fuegeHinzu} ADDIERT zum Bestand, nur mit mehr als 0 Ladungen;</li>
 *   <li>{@link #verbrauche} nimmt genau eine Ladung, nur wenn eine da ist - nie unter 0, und
 *       bei zwei gleichzeitigen Verbraeuchen der letzten Ladung gewinnt genau einer;</li>
 *   <li>der SCHALTER je Traeger und Art [A33] ist an, solange der Traeger nie geschaltet
 *       hat; {@link #schalte} aendert nur ihn und keine Ladung, und keine Ladungsbuchung
 *       aendert ihn.</li>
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
     * Legt {@code ladungen} (mehr als 0) nur dann dazu, wenn der Bestand danach hoechstens
     * {@code hoechst} ist [35j-2] - in EINEM Schritt, nicht als Lesen und dann Schreiben:
     * zwei gleichzeitige Kaeufe sahen sonst beide denselben Bestand unter dem Deckel und
     * legten beide dazu. {@code hoechst} 0 heisst kein Deckel (wie
     * {@code Vorratswerte.Ware.ueberDeckel}).
     *
     * @return der neue Bestand; leer, wenn nichts gelegt wurde, weil es ueber den Deckel
     *         ginge
     */
    OptionalInt fuegeHinzuHoechstens(UUID traeger, Vorratsart art, int ladungen, int hoechst,
                                     Instant jetzt);

    /**
     * Nimmt eine Ladung, wenn eine da ist.
     *
     * @return {@code true} genau dann, wenn diese Ladung jetzt genommen wurde
     */
    boolean verbrauche(UUID traeger, Vorratsart art, Instant jetzt);

    /**
     * Ob der Schalter dieses Traegers fuer diese Art an ist [A33] - {@code true}, solange er
     * nie geschaltet hat (die Vorgabe ist an).
     */
    boolean schalterAn(UUID traeger, Vorratsart art);

    /** Setzt den Schalter dieses Traegers fuer diese Art [A33]; die Ladungen bleiben. */
    void schalte(UUID traeger, Vorratsart art, boolean an);

    /** Ein Deckel ist 0 (keiner) oder mehr [35j-2]. */
    static void pruefeDeckel(int hoechst) {
        if (hoechst < 0) {
            throw new IllegalArgumentException("Hoechstvorrat unter 0: " + hoechst);
        }
    }

    /** Ob {@code bestand + mehr} den Deckel {@code hoechst} uebersteigt; 0 = kein Deckel. */
    static boolean ueberDeckel(int bestand, int mehr, int hoechst) {
        return hoechst > 0 && (long) bestand + mehr > hoechst;
    }

    /** Hinzugefuegt wird nur mehr als 0 - ein Abzug geht nur ueber verbrauche. */
    static void pruefeMenge(int mehr) {
        if (mehr <= 0) {
            throw new IllegalArgumentException("Hinzufuegen nur mit mehr als 0 Ladungen: "
                    + mehr);
        }
    }
}
