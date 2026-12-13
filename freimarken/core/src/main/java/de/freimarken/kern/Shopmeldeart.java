package de.freimarken.kern;

import java.util.Locale;
import java.util.Optional;

/**
 * Wie ein Shopbesitzer von den Handeln an seinen Kistenshops erfaehrt [13.12.2026, K44
 * Nacharbeit, Schema 119 {@code shop_meldung}; Entscheidung des Nutzers 12.12.: "je Spieler
 * einstellbar Sammelmeldung (STANDARD) oder sofort je Kauf"].
 */
public enum Shopmeldeart {

    /** Ab Werk: beim Einloggen und im Takt eine Zeile je Richtung, gesamt ueber alle Shops. */
    SAMMEL("sammel"),
    /** Je Handel sofort eine Zeile, wenn der Besitzer online ist - sonst wie SAMMEL. */
    SOFORT("sofort"),
    /** Gar keine Meldung; es wird auch nichts gesammelt. */
    AUS("aus");

    /** Was gilt, solange ein Spieler nie etwas eingestellt hat. */
    public static final Shopmeldeart VORGABE = SAMMEL;

    private final String wort;

    Shopmeldeart(String wort) {
        this.wort = wort;
    }

    /** Das Wort im Befehl und in der Spalte {@code art}. */
    public String wort() {
        return wort;
    }

    /** Das Wort zurueck - leer, wenn es keines dieser drei ist (Gross/klein egal). */
    public static Optional<Shopmeldeart> ausWort(String text) {
        if (text == null) {
            return Optional.empty();
        }
        String gesucht = text.trim().toLowerCase(Locale.ROOT);
        for (Shopmeldeart art : values()) {
            if (art.wort.equals(gesucht)) {
                return Optional.of(art);
            }
        }
        return Optional.empty();
    }
}
