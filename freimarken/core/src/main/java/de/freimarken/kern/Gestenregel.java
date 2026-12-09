package de.freimarken.kern;

import java.time.Duration;
import java.time.Instant;

/**
 * Die Geste der Faehigkeiten [08.12.2026, E2, J2]: Schleichen + Klick in die Luft mit dem
 * Berufswerkzeug.
 *
 * <p>Normal: Rechts = Stufe 1, Links = Stufe 2. Bei Berufen, deren Werkzeug den
 * Rechtsklick selbst braucht (Angel wirft aus, Bogen spannt): Links = Stufe 1, zweimal
 * Links binnen des Fensters = Stufe 2. Stufe 1 wartet dort darum das Fenster ab - loeste
 * schon der erste Tipp aus, verbrauchte jeder Doppeltipp die Abklingzeit von Stufe 1 mit.
 */
public final class Gestenregel {

    /** Das Fenster fuer den Doppeltipp. */
    public static final Duration FENSTER = Duration.ofSeconds(1);

    private Gestenregel() {
    }

    /** Was ein Klick bedeutet. */
    public enum Deutung {
        /** Nichts - der Klick gehoert dem Spiel. */
        NICHTS,
        /** Stufe 1, sofort. */
        STUFE_1,
        /** Stufe 2, sofort. */
        STUFE_2,
        /** Stufe 1, wenn bis zum Ende des Fensters kein zweiter Klick kommt. */
        STUFE_1_SPAETER
    }

    /**
     * @param nurLinks       ob der Beruf nur Links kennt
     * @param rechts         ob es ein Rechtsklick war
     * @param letzterLinks   der Zeitpunkt des wartenden ersten Linksklicks, oder {@code null}
     */
    public static Deutung deute(boolean nurLinks, boolean rechts, Instant letzterLinks,
                                Instant jetzt) {
        if (!nurLinks) {
            return rechts ? Deutung.STUFE_1 : Deutung.STUFE_2;
        }
        if (rechts) {
            return Deutung.NICHTS;
        }
        if (letzterLinks != null && !jetzt.isAfter(letzterLinks.plus(FENSTER))) {
            return Deutung.STUFE_2;
        }
        return Deutung.STUFE_1_SPAETER;
    }

    /** Die Stufe einer Deutung - 0 fuer {@link Deutung#NICHTS}. */
    public static int stufe(Deutung d) {
        return switch (d) {
            case NICHTS -> 0;
            case STUFE_1, STUFE_1_SPAETER -> 1;
            case STUFE_2 -> 2;
        };
    }
}
