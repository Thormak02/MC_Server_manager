package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Wo Heimatpunkte, eigene Warps und die gekauften Plaetze liegen [06.12.2026, E1].
 *
 * <p>{@link #erhoeheGekauft} ist der Riegel gegen den doppelten Kauf zum selben Preis: Er
 * erhoeht nur, wenn der Zaehler noch {@code bisher} steht, und gehoert in denselben
 * {@link Zug} wie die Abbuchung.
 */
public interface Heimatablage {

    /** Ein gesetzter Punkt. Der Name ist klein geschrieben. */
    record Punkt(UUID besitzer, Heimatwerte.Art art, String name, String welt, double x,
                 double y, double z, float yaw, float pitch, Instant gesetzt) {
        public Punkt {
            if (besitzer == null || art == null || name == null || welt == null
                    || gesetzt == null) {
                throw new IllegalArgumentException("Ein Punkt braucht Besitzer, Art, Name,"
                        + " Welt und Zeit");
            }
        }
    }

    /** Alle Punkte dieser Art, die aeltesten zuerst. */
    List<Punkt> punkte(UUID besitzer, Heimatwerte.Art art);

    /** Setzt den Punkt; ein gleichnamiger wird ersetzt und behaelt seine Zeit. */
    void setze(Punkt punkt);

    /** @return {@code false}, wenn es den Punkt nicht gab */
    boolean entferne(UUID besitzer, Heimatwerte.Art art, String name);

    /** So viele Plaetze dieser Art hat der Spieler gekauft. */
    int gekauft(UUID besitzer, Heimatwerte.Art art);

    /** @return {@code false}, wenn der Zaehler nicht mehr {@code bisher} stand */
    boolean erhoeheGekauft(UUID besitzer, Heimatwerte.Art art, int bisher);

    /** Der Punkt mit diesem Namen, falls es ihn gibt. */
    default Optional<Punkt> punkt(UUID besitzer, Heimatwerte.Art art, String name) {
        return punkte(besitzer, art).stream().filter(p -> p.name().equals(name)).findFirst();
    }
}
