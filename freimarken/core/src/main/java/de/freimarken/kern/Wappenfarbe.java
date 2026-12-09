package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Die sechzehn Farben eines Wappens [08.12.2026, E6] - die Farbstoffe des Spiels, je mit
 * dem Farbwert, mit dem {@link Bannerbild} das Bild zeichnet.
 *
 * <p>Eine LISTE und kein Schalter: Name und Farbwert stehen nebeneinander, eine neue Farbe
 * ist eine Zeile. Der Name ist das Wort des Spiels (DyeColor klein), damit das Banner im
 * Spiel und das Bild auf der Seite dieselbe Farbe meinen.
 */
public final class Wappenfarbe {

    /** Eine Farbe: das Wort des Spiels und ihr Farbwert wie {@code #b02e26}. */
    public record Farbe(String name, String hex) {
    }

    /** Alle Farben in der Reihenfolge des Spiels. */
    public static final List<Farbe> ALLE = List.of(
            new Farbe("white", "#f9fffe"),
            new Farbe("orange", "#f9801d"),
            new Farbe("magenta", "#c74ebd"),
            new Farbe("light_blue", "#3ab3da"),
            new Farbe("yellow", "#fed83d"),
            new Farbe("lime", "#80c71f"),
            new Farbe("pink", "#f38baa"),
            new Farbe("gray", "#474f52"),
            new Farbe("light_gray", "#9d9d97"),
            new Farbe("cyan", "#169c9c"),
            new Farbe("purple", "#8932b8"),
            new Farbe("blue", "#3c44aa"),
            new Farbe("brown", "#835432"),
            new Farbe("green", "#5e7c16"),
            new Farbe("red", "#b02e26"),
            new Farbe("black", "#1d1d21"));

    private Wappenfarbe() {
    }

    /** Die Farbe zu diesem Wort - leer, wenn es sie nicht gibt (kein Wurf, der Leser klagt). */
    public static Optional<Farbe> zu(String roh) {
        if (roh == null) {
            return Optional.empty();
        }
        String klein = roh.trim().toLowerCase(Locale.ROOT);
        for (Farbe farbe : ALLE) {
            if (farbe.name().equals(klein)) {
                return Optional.of(farbe);
            }
        }
        return Optional.empty();
    }

    /** Alle Woerter in der Reihenfolge der Liste - fuer Klagen und Seiten. */
    public static List<String> namen() {
        List<String> namen = new ArrayList<>();
        for (Farbe farbe : ALLE) {
            namen.add(farbe.name());
        }
        return List.copyOf(namen);
    }
}
