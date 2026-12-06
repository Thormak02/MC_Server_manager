package de.freimarken.paper;

import de.freimarken.kern.Kosmetikposten;
import java.util.Optional;

/**
 * Wie die Fuehrung des Rundgangs aussieht - der Block {@code rundgang.fuehrung} der
 * {@code config.yml} [05.12.2026].
 *
 * <p>Gelesen von {@link Rundgangsliste}, gebraucht von {@link Rundgangsfuehrung}. NUR BEIM
 * START: Der Takt steckt im gestellten Zeitgeber, und ein Neuladen, das ihn neu stellte,
 * liesse nach zwei Neuladen drei Zeitgeber laufen - dieselbe Entscheidung wie bei
 * {@code zeit.takt-sekunden}. Die uebrigen Werte gehen mit, damit der Block EINE Regel hat.
 *
 * <p><b>Der Partikel ist eine {@link Kosmetikposten.Laufspur}</b> - dieselbe Beschreibung
 * wie bei der gekauften Laufspur, mit derselben Pruefung gegen diesen Server
 * ({@code Kosmetikliste.partikel}). Eine zweite Fassung der Frage "welche Partikel gehen"
 * wiche eines Tages ab.
 *
 * @param an             ob die Spur und die Anzeige ueberhaupt laufen
 * @param spur           der Partikel und, bei {@code dust}, seine Farbe
 * @param taktTicks      alle wie viele Ticks die Spur gezeichnet wird
 * @param vorschauPunkte wie viele Punkte voraus die Spur zeigt
 * @param abstandHoehe   wie weit ueber der Fusshoehe die Spur schwebt, in Bloecken
 * @param abweichung     ab wie vielen Bloecken Abstand zum Weg die Spur in Luftlinie
 *                       zurueckzeigt
 */
record Fuehrungswerte(boolean an, Kosmetikposten.Laufspur spur, int taktTicks,
                      int vorschauPunkte, double abstandHoehe, int abweichung) {

    static final int TAKT_MIN = 2;
    static final int TAKT_MAX = 100;
    static final int VORSCHAU_MIN = 1;
    static final int VORSCHAU_MAX = 32;
    static final double HOEHE_MAX = 3.0;
    static final int ABWEICHUNG_MIN = 4;
    static final int ABWEICHUNG_MAX = 256;

    /**
     * Was gilt, wenn die Datei nichts sagt - und was sie ab Werk sagt.
     *
     * <p>Goldener Staub in Markgold (#C6A15B), zweimal je Sekunde, acht Punkte voraus -
     * bei zwei bis drei Bloecken Punktabstand gut zwanzig Bloecke Weg. Ruhig genug, dass
     * er nicht blendet, und dicht genug, dass man ihm in einer Gasse folgen kann.
     */
    static final Fuehrungswerte VORGABE = new Fuehrungswerte(true,
            new Kosmetikposten.Laufspur("dust", Optional.of("#c6a15b")), 10, 8, 0.3, 24);

    Fuehrungswerte {
        if (spur == null) {
            throw new IllegalArgumentException("Die Fuehrung braucht einen Partikel");
        }
        if (taktTicks < TAKT_MIN || taktTicks > TAKT_MAX) {
            throw new IllegalArgumentException("takt-ticks " + taktTicks + " liegt nicht"
                    + " zwischen " + TAKT_MIN + " und " + TAKT_MAX);
        }
        if (vorschauPunkte < VORSCHAU_MIN || vorschauPunkte > VORSCHAU_MAX) {
            throw new IllegalArgumentException("vorschau-punkte " + vorschauPunkte
                    + " liegt nicht zwischen " + VORSCHAU_MIN + " und " + VORSCHAU_MAX);
        }
        if (!(abstandHoehe >= 0.0 && abstandHoehe <= HOEHE_MAX)) {
            throw new IllegalArgumentException("abstand-hoehe " + abstandHoehe
                    + " liegt nicht zwischen 0 und " + HOEHE_MAX);
        }
        if (abweichung < ABWEICHUNG_MIN || abweichung > ABWEICHUNG_MAX) {
            throw new IllegalArgumentException("abweichung " + abweichung + " liegt nicht"
                    + " zwischen " + ABWEICHUNG_MIN + " und " + ABWEICHUNG_MAX);
        }
    }

    /** Wie die Werte im Startbericht stehen. */
    String alsText() {
        return (an ? "an" : "AUS") + ", " + spur.partikel()
                + spur.farbe().map(farbe -> " " + farbe).orElse("") + ", alle " + taktTicks
                + " Ticks, " + vorschauPunkte + " Punkte voraus, " + abstandHoehe
                + " ueber dem Boden, abseits ab " + abweichung + " Bloecken";
    }
}
