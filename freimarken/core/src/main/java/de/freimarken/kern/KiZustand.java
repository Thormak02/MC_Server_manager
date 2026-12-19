package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;

/**
 * Der Zustand einer Frage an die Auskunft [19.12.2026, R56, Entwurf 10.4] - das Wort steht
 * in der Spalte {@code ki_fragen.zustand} und in der Nutzlast von
 * {@code freimarken ki-antwort}.
 *
 * <p>Die neun Zustaende des Managers kommen ueber die Konsole herein; {@link #OFFEN} und
 * {@link #VERFALLEN} gibt es nur im Spielschema und nie in einer Nutzlast - ein Manager, der
 * "offen" schickte, haette die Frage nicht beantwortet, und "verfallen" setzt nur das Plugin.
 *
 * <p>{@link #zaehlt()} ist die Spalte "zaehlt gegen die Tagesgrenze" aus 10.4. Das Plugin
 * zaehlt damit nur VORAB (eigener Kanal); massgeblich ist der Manager, der beide Kanaele
 * sieht. {@code offen} zaehlt vorlaeufig mit - sonst liesse sich die Grenze mit vielen
 * schnellen Fragen ueberholen, bevor die erste beantwortet ist.
 */
public enum KiZustand {

    /** Modellantwort, im Manager geprueft. */
    BEANTWORTET("beantwortet", true, true),
    /** Themenfremd - fester Text. */
    FREMD("fremd", true, true),
    /** {@code stop_reason: refusal} - fester Text. */
    ABGELEHNT("abgelehnt", true, true),
    /** Grenze je Spieler erreicht (Seite und Chat zusammen). */
    TAGESGRENZE("tagesgrenze", false, true),
    /** Tagesdeckel fuer alle erreicht. */
    ALLE_GRENZE("alle_grenze", false, true),
    /** Unter- oder Monatsdeckel erreicht. */
    PAUSE("pause", false, true),
    /** Funktion oder Kanal aus. */
    GESCHLOSSEN("geschlossen", false, true),
    /** {@code stop_reason: max_tokens}. */
    ZU_LANG("zu_lang", false, true),
    /** Fehler, Zeitlimit, kaputtes JSON. */
    STOERUNG("stoerung", false, true),
    /** Nur Spielschema: wartet auf den Manager. Zaehlt vorlaeufig. */
    OFFEN("offen", true, false),
    /** Nur Spielschema: nie zugestellt (Start mit offener Frage, Frist verstrichen). */
    VERFALLEN("verfallen", false, false);

    private final String wort;
    private final boolean zaehlt;
    private final boolean vomManager;

    KiZustand(String wort, boolean zaehlt, boolean vomManager) {
        this.wort = wort;
        this.zaehlt = zaehlt;
        this.vomManager = vomManager;
    }

    /** Das Wort in Spalte und Nutzlast. */
    public String wort() {
        return wort;
    }

    /** Ob eine Frage in diesem Zustand gegen die Tagesgrenze zaehlt (10.4). */
    public boolean zaehlt() {
        return zaehlt;
    }

    /** Ob der Manager diesen Zustand ueber die Konsole melden darf. */
    public boolean vomManager() {
        return vomManager;
    }

    /** Ob eine Antwort in diesem Zustand an den Spieler geht (alles, was der Manager setzt). */
    public boolean zustellbar() {
        return vomManager;
    }

    /** Der Zustand zum Wort - {@code null} bei einem unbekannten (der Aufrufer klagt). */
    public static KiZustand ausWort(String wort) {
        for (KiZustand z : values()) {
            if (z.wort.equals(wort)) {
                return z;
            }
        }
        return null;
    }

    /** Die Woerter der zaehlenden Zustaende, in fester Reihenfolge - fuer die Abfrage. */
    public static List<String> zaehlendeWoerter() {
        List<String> woerter = new ArrayList<>();
        for (KiZustand z : values()) {
            if (z.zaehlt) {
                woerter.add(z.wort);
            }
        }
        return List.copyOf(woerter);
    }
}
