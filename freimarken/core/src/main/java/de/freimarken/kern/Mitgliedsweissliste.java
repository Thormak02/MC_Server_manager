package de.freimarken.kern;

import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Welche Knoten der Konsolenzweig {@code /freimarken mitglied setze} setzen darf
 * [08.12.2026, Teil 8 M1] - rein, ohne Server.
 *
 * <p>Erlaubt sind genau drei Formen, alles andere ist eine Absage (auch
 * {@code freimarken.mitglied}, {@code *} und Knoten fremder Plugins):
 * <ul>
 *   <li>{@code freimarken.extra.<zone>.<1..1000>} mit {@code zone} aus {@link #ZONEN};</li>
 *   <li>die Weltvorsilbe + eine Welt mit {@code premium: true};</li>
 *   <li>die Stufenvorsilbe + eine Stufe aus {@code mitgliedschaft.stufen}.</li>
 * </ul>
 * Die zwei Vorsilben, die Premiumwelten und die Stufen werden HEREINGEREICHT: Sie gehoeren
 * dem Paper-Teil ({@code Zutrittsregel}, {@code Mitgliedsfrage}), und die Welten und Stufen
 * fragt der Aufrufer je Befehl neu, weil ein Neuladen die Stufen aendern kann.
 */
public final class Mitgliedsweissliste {

    /** Die Vorsilbe der Zuschlaege. */
    public static final String VORSILBE_EXTRA = "freimarken.extra.";

    /** Die Zuschlagsarten, deren Anzahlknoten die Mitgliedschaft setzen darf. */
    public static final List<String> ZONEN = List.of("parzellen", "gruppe", "inseln",
            "wolken", "freistaedte", "heimatpunkte", "warps");

    /** Die groesste Zahl eines Zuschlagsknotens. */
    public static final int HOECHSTE_ZAHL = 1000;

    /** Zahl ohne Vorzeichen und ohne fuehrende Null: parseInt naehme "+2" und "02". */
    private static final Pattern EXTRA = Pattern.compile(
            Pattern.quote(VORSILBE_EXTRA) + "([a-z]+)\\.([1-9][0-9]{0,3})");

    private final Set<String> premiumWelten;
    private final Set<String> stufen;
    private final String weltVorsilbe;
    private final String stufenVorsilbe;

    /**
     * @param premiumWelten  die Namen der Welten mit {@code premium: true}
     * @param stufen         die Stufennamen aus {@code mitgliedschaft.stufen}
     * @param weltVorsilbe   die Vorsilbe des Weltrechts ({@code freimarken.welt.})
     * @param stufenVorsilbe die Vorsilbe der Stufenknoten ({@code freimarken.mitgliedsstufe.})
     */
    public Mitgliedsweissliste(Set<String> premiumWelten, List<String> stufen,
                               String weltVorsilbe, String stufenVorsilbe) {
        if (premiumWelten == null || stufen == null || weltVorsilbe == null
                || weltVorsilbe.isEmpty() || stufenVorsilbe == null
                || stufenVorsilbe.isEmpty()) {
            throw new IllegalArgumentException("Die Weissliste braucht Welten, Stufen und"
                    + " beide Vorsilben");
        }
        this.premiumWelten = Set.copyOf(premiumWelten);
        this.stufen = Set.copyOf(stufen);
        this.weltVorsilbe = weltVorsilbe;
        this.stufenVorsilbe = stufenVorsilbe;
    }

    /** Ob der Konsolenzweig diesen Knoten setzen darf. */
    public boolean erlaubt(String knoten) {
        if (knoten == null || knoten.isEmpty()
                || knoten.length() > Mitgliedsablage.KNOTEN_HOECHSTENS) {
            return false;
        }
        Matcher extra = EXTRA.matcher(knoten);
        if (extra.matches()) {
            return ZONEN.contains(extra.group(1))
                    && Integer.parseInt(extra.group(2)) <= HOECHSTE_ZAHL;
        }
        if (knoten.startsWith(weltVorsilbe)) {
            return premiumWelten.contains(knoten.substring(weltVorsilbe.length()));
        }
        if (knoten.startsWith(stufenVorsilbe)) {
            return stufen.contains(knoten.substring(stufenVorsilbe.length()));
        }
        return false;
    }
}
