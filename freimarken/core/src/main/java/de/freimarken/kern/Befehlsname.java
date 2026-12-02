package de.freimarken.kern;

import java.util.Locale;

/**
 * Der Name eines Befehls, wie eine Liste in der {@code config.yml} ihn traegt und wie ein
 * Spieler ihn tippt - EINE Form fuer beide Seiten.
 *
 * <p>Zwei Listen fragen dieselbe Sache: welche Befehle eine Stummschaltung mitsperrt
 * ({@link Strafwerte}) und welche Befehle keinen Gutscheincode tragen duerfen
 * ({@link Gutscheinwerte}). Stuende die Vereinheitlichung in jeder Liste selbst, liefe die
 * eine eines Tages anders als die andere - so wie am 25.11.2026, als der Eintrag den
 * Namensraum behielt und das Getippte ihn verlor, und ein Eintrag {@code "cmi:r"} in
 * KEINER Gestalt traf.
 *
 * <p><b>Ohne Schraegstrich, ohne Namensraum, klein.</b> Paper macht jeden Befehl auch
 * unter {@code plugin:befehl} erreichbar; die Regel gilt dem BEFEHL und nicht dem
 * Namensraum, also sind {@code /minecraft:me} und {@code /me} derselbe.
 */
public final class Befehlsname {

    private Befehlsname() {
    }

    /**
     * Ein Eintrag der Liste in seiner Form - leer, wenn nach Schraegstrich und Namensraum
     * nichts bleibt. Was dann geschieht, entscheidet die Liste: Sie nennt ihren Pfad.
     */
    public static String ausEintrag(String eintrag) {
        if (eintrag == null) {
            return "";
        }
        return ohneNamensraum(ohneSchraegstrich(eintrag.trim().toLowerCase(Locale.ROOT)));
    }

    /**
     * Das erste Wort eines getippten Befehls in derselben Form - mit Schraegstrich, mit
     * Argumenten und in beliebiger Schreibweise hereingegeben: {@code /MSG Hans hallo} ist
     * {@code msg}.
     */
    public static String ausGetippt(String getippt) {
        if (getippt == null) {
            return "";
        }
        String rein = ohneSchraegstrich(getippt.trim().toLowerCase(Locale.ROOT));
        int leer = rein.indexOf(' ');
        if (leer >= 0) {
            rein = rein.substring(0, leer);
        }
        return ohneNamensraum(rein);
    }

    private static String ohneSchraegstrich(String text) {
        String rein = text;
        while (rein.startsWith("/")) {
            rein = rein.substring(1);
        }
        return rein;
    }

    private static String ohneNamensraum(String text) {
        int doppelpunkt = text.indexOf(':');
        return doppelpunkt < 0 ? text : text.substring(doppelpunkt + 1);
    }
}
