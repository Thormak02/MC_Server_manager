package de.freimarken.paper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Der Weltordner der Grundstuecksstadt zieht beim Start um [U44, Nutzerentscheid 12.12.2026].
 *
 * <p>Die Stadt heisst Markstadt (Waehrung Mark), auch als Weltschluessel. Liegt beim Start
 * noch der Ordner unter dem alten Namen da und keiner unter dem neuen, wird er UMBENANNT
 * und nicht neu erzeugt: Verschoben wird der ganze Ordner, also wandert {@code uid.dat}
 * mit, und die Welt behaelt ihre Identitaet (Spieler, die dort ausgeloggt waren, landen
 * nicht in der Oberwelt). Der Manager tut dasselbe schon vor dem Start; dies hier ist der
 * Rueckfall fuer einen Server ohne ihn.
 *
 * <p>UMZUG-ALT-DATEI: Diese Datei nennt den alten Namen als QUELLE - die mechanische
 * Umbenennung laesst sie aus. Wirksam wird sie erst, wenn die Stadt im Plugin wirklich
 * {@link #NEU} heisst: Vorher ist der Aufruf stumm.
 */
final class Weltumzug {

    /** Der fruehere Weltschluessel. */
    static final String ALT = "marktstadt";
    /** Der neue Weltschluessel. */
    static final String NEU = "markstadt";

    private Weltumzug() {
    }

    /**
     * Benennt {@code dimensionen/ALT} in {@code dimensionen/NEU} um, wenn es sein soll.
     *
     * @param dimensionen der Ordner der Welten dieses Plugins
     *                    ({@code <level-name>/dimensions/<namensraum>}, Paper ab 26.1)
     * @param welt        der Weltschluessel der Grundstuecksstadt, wie das Plugin ihn heute
     *                    fuehrt - nur {@link #NEU} loest etwas aus
     * @param geladen     ist eine der beiden Welten schon geladen? Dann wird nichts bewegt.
     * @return eine Zeile fuers Startprotokoll, oder {@code null}, wenn nichts zu tun war
     */
    static String ziehe(Path dimensionen, String welt, boolean geladen) {
        if (!NEU.equals(welt) || dimensionen == null) {
            return null;
        }
        Path alt = dimensionen.resolve(ALT);
        Path neu = dimensionen.resolve(NEU);
        if (!Files.isDirectory(alt)) {
            return null;
        }
        if (Files.exists(neu)) {
            return "Weltordner " + alt + " liegt noch neben " + neu + " - beide bleiben,"
                    + " gilt der neue. Den alten von Hand pruefen und beiseitelegen.";
        }
        if (geladen) {
            return "Weltordner " + alt + " nicht umbenannt - die Welt ist schon geladen.";
        }
        try {
            Files.move(alt, neu);
        } catch (IOException fehler) {
            return "Weltordner " + alt + " konnte nicht umbenannt werden ("
                    + fehler.getClass().getSimpleName() + ") - die Welt " + NEU
                    + " entsteht dann neu.";
        }
        return "Weltordner " + alt + " nach " + neu + " umbenannt (Welt behaelt uid.dat).";
    }
}
