package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Die Formen, aus denen ein Stadtbanner gezeichnet wird - feste Masken auf einem Raster
 * von 20 mal 40 Punkten (Plan 15 Zeile 18a).
 *
 * <p><b>Die Formen sind Mechanik und keine Einstellung</b>, genau wie die
 * {@link Kosmetikart}en: Jede ist eine Rechnung, die entscheidet, welcher Punkt des Banners
 * die Farbe eines Zeichens bekommt. Welche ENTWUERFE es gibt - Grund, Zeichen, Farben -,
 * steht dagegen in der Einstellungsdatei, und dort waehlt der Betreiber aus dieser Liste.
 *
 * <p><b>Das Raster hat das Seitenverhaeltnis eines Minecraft-Banners</b>: 20 breit, 40 hoch,
 * gezaehlt von links oben. Gerechnet wird an der MITTE eines Punktes ({@code x + 0.5}), damit
 * jede Form auf beiden Seiten ihrer Achse gleich viele Punkte bekommt.
 *
 * <p><b>Rechts und links sind vom Betrachter aus gesehen</b> und nicht heraldisch:
 * {@code schraeg-rechts} faellt von links oben nach rechts unten, {@code schraeg-links} von
 * rechts oben nach links unten. Ein Betreiber liest das Bild auf der Karte, nicht ein
 * Wappenbuch.
 */
public enum Bannerform {

    /** Ein Streifen ueber das obere Drittel. */
    STREIFEN_OBEN("streifen-oben", "stripe_top"),

    /** Ein Streifen ueber das untere Drittel. */
    STREIFEN_UNTEN("streifen-unten", "stripe_bottom"),

    /** Ein Streifen ueber das linke Drittel. */
    STREIFEN_LINKS("streifen-links", "stripe_left"),

    /** Ein Streifen ueber das rechte Drittel. */
    STREIFEN_RECHTS("streifen-rechts", "stripe_right"),

    /** Das mittlere Drittel, waagerecht. */
    BALKEN("balken", "stripe_middle"),

    /** Das mittlere Drittel, senkrecht. */
    PFAHL("pfahl", "stripe_center"),

    /** Ein aufrechtes Kreuz, beide Arme vier Punkte stark. */
    KREUZ("kreuz", "straight_cross"),

    /** Beide Schraegen zugleich. */
    SCHRAEGKREUZ("schraegkreuz", "cross"),

    /** Eine Schraege von rechts oben nach links unten. */
    SCHRAEG_LINKS("schraeg-links", "stripe_downleft"),

    /** Eine Schraege von links oben nach rechts unten. */
    SCHRAEG_RECHTS("schraeg-rechts", "stripe_downright"),

    /** Ein Rand, zwei Punkte breit. */
    RAND("rand", "border"),

    /** Ein Kreis in der Mitte, sechs Punkte im Halbmesser. */
    KREIS("kreis", "circle"),

    /** Eine Raute in der Mitte. */
    RAUTE("raute", "rhombus"),

    /** Die obere Haelfte. */
    HALB_OBEN("halb-oben", "half_horizontal"),

    /** Die untere Haelfte. */
    HALB_UNTEN("halb-unten", "half_horizontal_bottom"),

    /** Die linke Haelfte. */
    HALB_LINKS("halb-links", "half_vertical"),

    /** Die rechte Haelfte. */
    HALB_RECHTS("halb-rechts", "half_vertical_right"),

    /** Ein Dreieck, dessen Grundseite die obere Kante ist und dessen Spitze die Mitte. */
    DREIECK_OBEN("dreieck-oben", "triangle_top"),

    /** Ein Dreieck, dessen Grundseite die untere Kante ist und dessen Spitze die Mitte. */
    DREIECK_UNTEN("dreieck-unten", "triangle_bottom");

    /** Wie breit das Raster ist, in Punkten. */
    public static final int BREITE = 20;

    /** Wie hoch das Raster ist, in Punkten - doppelt so hoch wie breit, wie ein Banner. */
    public static final int HOEHE = 40;

    /** Wie stark eine Schraege ist, als Anteil der Kante. */
    private static final double SCHRAEGE = 0.125;

    private final String schluessel;

    private final String muster;

    Bannerform(String schluessel, String muster) {
        this.schluessel = schluessel;
        this.muster = muster;
    }

    /**
     * Der Minecraft-Musterschluessel dieser Form (ohne {@code minecraft:}) - damit das
     * Wappenbanner im Spiel dasselbe Bild zeigt wie {@link Bannerbild}.
     *
     * <p>Ob es das Muster im laufenden Spiel gibt, prueft erst der Server beim Start; hier
     * steht nur die Zuordnung (eine je Form, keine doppelt).
     */
    public String muster() {
        return muster;
    }

    /** Das Wort in der Einstellungsdatei - klein, ASCII. */
    public String schluessel() {
        return schluessel;
    }

    /**
     * Ob diese Form den Punkt {@code (x, y)} bedeckt - von links oben gezaehlt.
     *
     * <p>Ein Punkt ausserhalb des Rasters ist nie bedeckt: Wer das Bild vergroessert,
     * fragt nur innerhalb, und eine Antwort fuer {@code x = 20} waere eine Spalte, die es
     * nicht gibt.
     */
    public boolean deckt(int x, int y) {
        if (x < 0 || x >= BREITE || y < 0 || y >= HOEHE) {
            return false;
        }
        double mx = x + 0.5;
        double my = y + 0.5;
        double u = mx / BREITE;
        double v = my / HOEHE;
        return switch (this) {
            case STREIFEN_OBEN -> v < 1.0 / 3;
            case STREIFEN_UNTEN -> v > 2.0 / 3;
            case STREIFEN_LINKS -> u < 1.0 / 3;
            case STREIFEN_RECHTS -> u > 2.0 / 3;
            case BALKEN -> v > 1.0 / 3 && v < 2.0 / 3;
            case PFAHL -> u > 1.0 / 3 && u < 2.0 / 3;
            case KREUZ -> Math.abs(mx - BREITE / 2.0) < 2 || Math.abs(my - HOEHE / 2.0) < 2;
            case SCHRAEGKREUZ -> Math.abs(u - v) <= SCHRAEGE
                    || Math.abs(u + v - 1) <= SCHRAEGE;
            case SCHRAEG_LINKS -> Math.abs(u + v - 1) <= SCHRAEGE;
            case SCHRAEG_RECHTS -> Math.abs(u - v) <= SCHRAEGE;
            case RAND -> x < 2 || x >= BREITE - 2 || y < 2 || y >= HOEHE - 2;
            case KREIS -> {
                double dx = mx - BREITE / 2.0;
                double dy = my - HOEHE / 2.0;
                yield dx * dx + dy * dy <= 36;
            }
            case RAUTE -> Math.abs(mx - BREITE / 2.0) / 8 + Math.abs(my - HOEHE / 2.0) / 16
                    <= 1;
            case HALB_OBEN -> y < HOEHE / 2;
            case HALB_UNTEN -> y >= HOEHE / 2;
            case HALB_LINKS -> x < BREITE / 2;
            case HALB_RECHTS -> x >= BREITE / 2;
            case DREIECK_OBEN -> v <= 0.5 - Math.abs(u - 0.5);
            case DREIECK_UNTEN -> 1 - v <= 0.5 - Math.abs(u - 0.5);
        };
    }

    /**
     * Die Form zu diesem Wort - leer, wenn es sie nicht gibt.
     *
     * <p>Leer und kein Wurf, wie bei {@link Kosmetikart#ausSchluessel}: Der Leser der
     * Einstellungsdatei klagt ueber ein unbekanntes Wort und braucht dafuer die Antwort
     * "gibt es nicht", keinen Abbruch.
     */
    public static Optional<Bannerform> ausSchluessel(String roh) {
        if (roh == null) {
            return Optional.empty();
        }
        String klein = roh.trim().toLowerCase(Locale.ROOT);
        for (Bannerform form : values()) {
            if (form.schluessel.equals(klein)) {
                return Optional.of(form);
            }
        }
        return Optional.empty();
    }

    /** Alle Woerter in der Reihenfolge der Aufzaehlung - fuer die Klage, die sie nennt. */
    public static List<String> alleSchluessel() {
        List<String> namen = new ArrayList<>();
        for (Bannerform form : values()) {
            namen.add(form.schluessel);
        }
        return List.copyOf(namen);
    }
}
