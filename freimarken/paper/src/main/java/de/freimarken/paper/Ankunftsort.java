package de.freimarken.paper;

import de.freimarken.kern.Quader;
import java.util.Optional;

/**
 * Wo ein Ankunftshaus steht [R61a] - die Ecke mit den kleinsten Koordinaten, und alles, was
 * daraus folgt.
 *
 * <p>Alle zehn Haeuser haben dasselbe Mass und denselben Grundriss: 15 breit, 14 hoch, 15
 * tief, Fussboden auf der untersten Lage, Tuer im Sueden (x 6..8, z 12..14). Darum genuegt
 * EINE Ecke. Reine Rechnerei, ohne Welt.
 *
 * @param x die westliche Kante
 * @param y die Lage des Fussbodens
 * @param z die noerdliche Kante
 */
record Ankunftsort(int x, int y, int z) {

    /** Breite und Tiefe des Hauses. */
    static final int KANTE = 15;

    /** Hoehe des Hauses, den Fussboden mitgezaehlt. */
    static final int HOEHE = 14;

    /** Wo der Ankommende steht, vom Ursprung aus. */
    static final int ANKUNFT_X = 7;
    static final int ANKUNFT_Y = 1;
    static final int ANKUNFT_Z = 9;

    /** Nach Norden - auf die Figur zu. */
    static final float BLICK = 180.0F;

    /** Wo die Figur steht, vom Ursprung aus - dieser Platz bleibt frei [R61b stellt sie]. */
    static final int FIGUR_X = 7;
    static final int FIGUR_Y = 1;
    static final int FIGUR_Z = 4;

    /** Nach Sueden - auf den Ankommenden zu. */
    static final float FIGUR_BLICK = 0.0F;

    /** Der Vorplatz vor der Tuer: x 4..10, fuenf Bloecke tief, vier hoch freigeraeumt. */
    static final int VORPLATZ_VON = 4;
    static final int VORPLATZ_BIS = 10;
    static final int VORPLATZ_TIEFE = 5;
    static final int VORPLATZ_HOEHE = 4;

    /** So viel Luft ueber dem Haus und Boden darunter ist mitgeschuetzt. */
    static final int LUFT = 4;
    static final int SOCKEL = 4;

    /** Das Haus, dessen Ankunftspunkt genau hier liegt. */
    static Ankunftsort umAnkunft(int ankunftX, int ankunftY, int ankunftZ) {
        return new Ankunftsort(ankunftX - ANKUNFT_X, ankunftY - ANKUNFT_Y,
                ankunftZ - ANKUNFT_Z);
    }

    /** Dasselbe Haus auf einer anderen Hoehe. */
    Ankunftsort aufHoehe(int hoehe) {
        return new Ankunftsort(x, hoehe, z);
    }

    int ankunftX() {
        return x + ANKUNFT_X;
    }

    int ankunftY() {
        return y + ANKUNFT_Y;
    }

    int ankunftZ() {
        return z + ANKUNFT_Z;
    }

    int figurX() {
        return x + FIGUR_X;
    }

    int figurY() {
        return y + FIGUR_Y;
    }

    int figurZ() {
        return z + FIGUR_Z;
    }

    /** Das Haus selbst. */
    Quader haus() {
        return new Quader(x, y, z, x + KANTE - 1, y + HOEHE - 1, z + KANTE - 1);
    }

    /** Der Vorplatz mit seinem Boden. */
    Quader vorplatz() {
        return new Quader(x + VORPLATZ_VON, y, z + KANTE,
                x + VORPLATZ_BIS, y + VORPLATZ_HOEHE, z + KANTE + VORPLATZ_TIEFE - 1);
    }

    /** Die Flaeche, in der gebaut und gefuellt wird: Haus mit einem Block Rand und Vorplatz. */
    Quader grundflaeche() {
        return new Quader(x - 1, y, z - 1, x + KANTE, y, z + KANTE + VORPLATZ_TIEFE - 1);
    }

    /** Was rings um das Haus geschuetzt ist: ein Block Rand, Sockel darunter, Luft darueber. */
    Quader schutzHaus() {
        return new Quader(x - 1, y - SOCKEL, z - 1,
                x + KANTE, y + HOEHE - 1 + LUFT, z + KANTE);
    }

    /** Was am Vorplatz geschuetzt ist. */
    Quader schutzVorplatz() {
        Quader v = vorplatz();
        return new Quader(v.vonX(), y - SOCKEL, v.vonZ(),
                v.bisX(), v.bisY() + LUFT, v.bisZ());
    }

    /** Der Text fuer den Merker der Welt. */
    String alsText() {
        return x + ";" + y + ";" + z;
    }

    /** Liest einen Merker - leer bei Unsinn, dann gilt die Welt als neu. */
    static Optional<Ankunftsort> ausText(String text) {
        String[] teile = text == null ? new String[0] : text.split(";", -1);
        if (teile.length != 3) {
            return Optional.empty();
        }
        try {
            return Optional.of(new Ankunftsort(Integer.parseInt(teile[0]),
                    Integer.parseInt(teile[1]), Integer.parseInt(teile[2])));
        } catch (NumberFormatException keineZahl) {
            return Optional.empty();
        }
    }
}
