package de.freimarken.kern;

import java.util.Optional;

/**
 * Was in der Chronik stehen kann.
 *
 * <p>Der SCHLUESSEL geht in die Datenbank und auf die Spielerseite, nicht der Name der
 * Konstante.
 */
public enum Chronikart {

    STADT_GEGRUENDET("stadt_gegruendet"),
    STADT_AUFGELOEST("stadt_aufgeloest"),
    TERMIN("termin"),
    ANGELSIEGER("angelsieger"),
    ANGELREKORD("angelrekord"),
    INSELSPITZE("inselspitze"),
    /** Ein Miniboss besiegt (Stand SIEG), gedrosselt je Art, Welt und Tag [Y47]. */
    GEGNER_SIEG("gegner_sieg"),
    /**
     * [R50 B50] Der Enderdrache zum ersten Mal besiegt (gueltiger Sieg am Drachenabend, vorher
     * nie besiegt) - einmal, mit dem Bezwinger; ausserhalb der Grenzen der Gegner-Siege.
     */
    ERSTBEZWINGUNG("erstbezwingung");

    private final String schluessel;

    Chronikart(String schluessel) {
        this.schluessel = schluessel;
    }

    public String schluessel() {
        return schluessel;
    }

    /** Die Art, die zum selben Bezug denselben Namen traegt; ohne eine solche sie selbst. */
    public Chronikart paar() {
        return switch (this) {
            case STADT_GEGRUENDET -> STADT_AUFGELOEST;
            case STADT_AUFGELOEST -> STADT_GEGRUENDET;
            case ANGELSIEGER -> ANGELREKORD;
            case ANGELREKORD -> ANGELSIEGER;
            case TERMIN, INSELSPITZE, GEGNER_SIEG, ERSTBEZWINGUNG -> this;
        };
    }

    /** Leer bei einem unbekannten Wort: Ein neueres Jar kann Zeilen hinterlassen haben. */
    public static Optional<Chronikart> ausSchluessel(String roh) {
        for (Chronikart art : values()) {
            if (art.schluessel.equals(roh)) {
                return Optional.of(art);
            }
        }
        return Optional.empty();
    }
}
