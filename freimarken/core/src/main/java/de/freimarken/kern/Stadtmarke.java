package de.freimarken.kern;

import java.util.Optional;
import java.util.UUID;

/**
 * Eine Freistadt, wie sie auf der Karte steht - Flaeche, Farbe, Banner und Zahlen [Plan 15
 * Zeile 18a, K7].
 *
 * <p><b>Nur Name und Zahlen</b> (Entscheidung 4 des Betreibers): kein Besitzer, keine
 * Regeln, kein Freitext. Was auf einer oeffentlichen Karte steht, liest jeder Besucher der
 * Seite, auch ohne Konto.
 *
 * <p><b>Die Kennung kommt aus der KASSE</b> und nicht aus der Nummer der Parzelle: Die Kasse
 * ist eine Zufallskennung, die nie wieder vergeben wird; eine Zeilennummer kommt nach einem
 * Neustart der Datenbank womoeglich wieder - und dann truege eine neue Stadt die Marke einer
 * alten.
 *
 * <p>Unveraenderlich, und das ist mehr als Ordnung: Die Liste geht aus dem Hauptfaden in
 * den Faden, der die Karte schreibt.
 *
 * @param kasse   die Stadtkasse - daraus die Kennungen der Marker
 * @param name    der Name der Stadt, roh (maskiert wird beim Schreiben)
 * @param x1      die kleinste x-Koordinate des Baulands
 * @param z1      die kleinste z-Koordinate des Baulands
 * @param x2      die Kante gegenueber, AUSSCHLIESSLICH - x1 plus Feldkante
 * @param z2      die Kante gegenueber, AUSSCHLIESSLICH - z1 plus Feldkante
 * @param mitteX  die Feldmitte auf x, dort steht das Banner
 * @param mitteZ  die Feldmitte auf z
 * @param flaeche die Flaechenfarbe wie {@code #395948}
 * @param banner  das Banner der Stadt, wenn sie eines traegt
 * @param buerger wie viele Stadtbuerger sie hat
 */
public record Stadtmarke(UUID kasse, String name, int x1, int z1, int x2, int z2,
                         int mitteX, int mitteZ, String flaeche,
                         Optional<Kosmetikposten.Stadtbanner> banner, int buerger) {

    /** Die Vorsilbe der Flaechenmarker. */
    public static final String VORSILBE_STADT = "stadt-";

    /** Die Vorsilbe der Bannermarker. */
    public static final String VORSILBE_BANNER = "banner-";

    public Stadtmarke {
        // Zwei Riegel, und beide schuetzen die Karte vor einem stillen Unsinn: Ohne Kasse
        // hiesse jede Marke "stadt-null", und zwei Staedte ueberschrieben einander; eine
        // Farbe, die keine ist, liesse farbwert() erst beim Schreiben werfen - im Faden der
        // Karte, wo es niemand dem Kauf zuordnet.
        if (kasse == null) {
            throw new IllegalArgumentException("Eine Stadtmarke ohne Kasse hat keine Kennung");
        }
        flaeche = Kosmetikposten.hexfarbe(flaeche).orElseThrow(
                () -> new IllegalArgumentException("Die Flaechenfarbe von " + name
                        + " ist keine Farbe wie #395948."));
    }

    /** Die Kennung der Flaeche: {@code stadt-<kasse>}. */
    public String id() {
        return VORSILBE_STADT + kasse;
    }

    /** Die Kennung des Banners: {@code banner-<kasse>}. */
    public String bannerId() {
        return VORSILBE_BANNER + kasse;
    }

    /** Die Flaechenfarbe als Zahl {@code 0xRRGGBB} - fuer die Karte. */
    public int farbwert() {
        return Integer.parseInt(flaeche.substring(1), 16);
    }
}
