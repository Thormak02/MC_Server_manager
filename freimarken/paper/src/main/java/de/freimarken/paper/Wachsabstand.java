package de.freimarken.paper;

/**
 * Ein wachsender Abstand zwischen vergeblichen Versuchen [43c-n] - fuer Mitfahrer des
 * Spielzeittakts, deren Versuch den Hauptfaden so lange anhalten kann, wie die Datenbank zum
 * Antworten braucht ({@link Handelsklaerung}, das Schmuck-Nachholen im {@link Verfallslauf}).
 * Die EINE Stelle fuer diese Regel.
 *
 * <p>Nach jedem vergeblichen Versuch laesst der Takt doppelt so viele Takte aus wie zuvor
 * (1, 2, 4, 8 ...), hoechstens {@link #HOECHSTENS}. Ein gelungener Versuch setzt ihn zurueck.
 */
final class Wachsabstand {

    /** So viele Takte werden nach vergeblichen Versuchen hoechstens ausgelassen. */
    static final int HOECHSTENS = 15;

    /** Wie viele Takte nach dem letzten vergeblichen Versuch ausgelassen werden. */
    private int abstand;

    /** Wie viele davon noch ausstehen. */
    private int auszulassen;

    /**
     * Ob dieser Takt versuchen soll. Sonst zaehlt er als ausgelassen.
     */
    boolean versuchen() {
        if (auszulassen > 0) {
            auszulassen--;
            return false;
        }
        return true;
    }

    /** Der Versuch gelang, oder es steht nichts mehr aus: ab jetzt wieder jeden Takt. */
    void gelungen() {
        abstand = 0;
        auszulassen = 0;
    }

    /**
     * Der Versuch war vergeblich: Der Abstand waechst.
     *
     * @return ob er damit ZUM ERSTEN MAL am Deckel steht - fuer genau eine Zeile im Protokoll
     */
    boolean vergeblich() {
        int vorher = abstand;
        abstand = Math.min(HOECHSTENS, Math.max(1, abstand * 2));
        auszulassen = abstand;
        return abstand == HOECHSTENS && vorher != HOECHSTENS;
    }

    /** Der naechste Takt versucht es sofort (Abschalten); der Abstand selbst bleibt. */
    void sofort() {
        auszulassen = 0;
    }
}
