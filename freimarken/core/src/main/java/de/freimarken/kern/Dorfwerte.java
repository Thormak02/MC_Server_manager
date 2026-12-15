package de.freimarken.kern;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * DIE WERTE DES DORFSCHUTZES [13.12.2026, R49 Bahn D]: die Gewichte des Rufs und die
 * Erfahrung, die einem Dorfbewohner das Neuwuerfeln nimmt - gelesen aus
 * {@code farmschutz.dorf}.
 *
 * <p>Warum Gewichte? Die Regel {@code rabatt} nimmt Vanilla den Preisnachlass aus Ruf,
 * Heilung und Held des Dorfes, laesst aber den AUFSCHLAG bei schlechtem Ruf stehen
 * (V49 Punkt 12). Dafuer rechnet das Plugin den Ruf selbst nach, und die Gewichte der fuenf
 * Rufarten sind Vanilla-Konstanten ({@code GossipType}). Sie stehen in der Datei, damit
 * keine Zahl nur im Code lebt.
 *
 * @param rufGewichte die fuenf Rufarten (klein: major_negative, minor_negative,
 *                    minor_positive, major_positive, trading) auf ihr Gewicht
 * @param neuwurfErfahrung die Erfahrung, die ein Dorfbewohner bekommt, dessen Beruf-Verlust
 *                    verhindert wurde - ab 1 gilt sein Beruf als fest
 */
public record Dorfwerte(Map<String, Integer> rufGewichte, int neuwurfErfahrung) {

    /** Die Rufarten, wie Bukkit sie nennt ({@code ReputationType}), klein. */
    public static final java.util.List<String> RUFARTEN = java.util.List.of(
            "major_negative", "minor_negative", "minor_positive", "major_positive", "trading");

    public static final int HOECHSTES_GEWICHT = 100;
    public static final int HOECHSTE_ERFAHRUNG = 1000;

    /** Die Vanilla-Gewichte (GossipType) und Erfahrung 1. */
    public static final Dorfwerte VORGABE = new Dorfwerte(Map.of("major_negative", -5,
            "minor_negative", -1, "minor_positive", 1, "major_positive", 5, "trading", 1), 1);

    public Dorfwerte {
        Map<String, Integer> kopie = new LinkedHashMap<>();
        for (String art : RUFARTEN) {
            Integer g = rufGewichte.get(art);
            if (g == null) {
                throw new IllegalArgumentException("Das Gewicht von " + art + " fehlt");
            }
            if (Math.abs(g) > HOECHSTES_GEWICHT) {
                throw new IllegalArgumentException("Das Gewicht von " + art + " liegt"
                        + " zwischen -" + HOECHSTES_GEWICHT + " und " + HOECHSTES_GEWICHT);
            }
            kopie.put(art, g);
        }
        rufGewichte = java.util.Collections.unmodifiableMap(kopie);
        if (neuwurfErfahrung < 1 || neuwurfErfahrung > HOECHSTE_ERFAHRUNG) {
            throw new IllegalArgumentException("Die Erfahrung liegt zwischen 1 und "
                    + HOECHSTE_ERFAHRUNG + ": " + neuwurfErfahrung);
        }
    }

    /**
     * Der Ruf eines Spielers bei einem Dorfbewohner: die Summe aus Wert mal Gewicht je Art.
     *
     * @param werte die Rohwerte je Rufart (klein); eine fehlende Art zaehlt 0
     */
    public int ruf(Map<String, Integer> werte) {
        long summe = 0;
        for (Map.Entry<String, Integer> g : rufGewichte.entrySet()) {
            Integer wert = werte.get(g.getKey().toLowerCase(Locale.ROOT));
            if (wert != null) {
                summe += (long) wert * g.getValue();
            }
        }
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, summe));
    }

    /**
     * Der Aufschlag auf den Preis, wenn der Rabatt wegfaellt: Vanilla rechnet
     * {@code -floor(ruf * preisfaktor)}; ein negativer Ruf gibt einen Aufschlag, ein
     * positiver einen Nachlass. Hier bleibt NUR der Aufschlag - nie unter 0.
     */
    public static int aufschlag(int ruf, float preisfaktor) {
        int diff = -(int) Math.floor(ruf * preisfaktor);
        return Math.max(0, diff);
    }
}
