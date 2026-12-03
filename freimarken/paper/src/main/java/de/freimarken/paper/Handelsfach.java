package de.freimarken.paper;

import de.freimarken.kern.Spielerhandel;

/**
 * Welches Fach im Handelsfenster was ist. Links das eigene Angebot und darunter die
 * Betragstasten, rechts das Angebot des anderen, unten Summen und Knoepfe.
 *
 * @param nummer der wievielte Posten, die wievielte Taste oder welcher Platz im Rucksack
 */
record Handelsfach(Art art, int nummer) {

    enum Art { POSTEN, MARK, BESTAETIGEN, ABBRECHEN, RUCKSACK, NICHTS }

    static final int FAECHER = 54;
    static final int TRENNSPALTE = 4;

    static final int MEIN_GELD = 45;
    static final int BESTAETIGEN = 48;
    static final int ABBRECHEN = 49;
    static final int SEIN_GELD = 50;
    static final int SEIN_STAND = 53;

    private static final int BREITE = 9;
    /** So viele Faecher breit ist eine Seite. */
    private static final int SEITE = TRENNSPALTE;
    /** Die Zeile mit Summen und Knoepfen. */
    static final int LETZTE_ZEILE = 5;

    private static final int RUCKSACK = 36;
    private static final int SCHNELLLEISTE = 9;

    /**
     * @param roh das Fach ueber BEIDE Inventare gezaehlt, wie Bukkit es meldet: erst das
     *            Fenster, dann der Rucksack, zuletzt die Schnellleiste
     */
    static Handelsfach von(int roh) {
        if (roh == BESTAETIGEN) {
            return new Handelsfach(Art.BESTAETIGEN, 0);
        }
        if (roh == ABBRECHEN) {
            return new Handelsfach(Art.ABBRECHEN, 0);
        }
        if (roh >= FAECHER && roh < FAECHER + RUCKSACK) {
            return new Handelsfach(Art.RUCKSACK,
                    (roh - FAECHER + SCHNELLLEISTE) % RUCKSACK);
        }
        if (roh < 0 || roh >= LETZTE_ZEILE * BREITE || roh % BREITE >= SEITE) {
            return new Handelsfach(Art.NICHTS, 0);
        }
        int nummer = roh / BREITE * SEITE + roh % BREITE;
        return nummer < Spielerhandel.FAECHER
                ? new Handelsfach(Art.POSTEN, nummer)
                : new Handelsfach(Art.MARK, nummer - Spielerhandel.FAECHER);
    }

    static int meinPosten(int nummer) {
        return nummer / SEITE * BREITE + nummer % SEITE;
    }

    static int seinPosten(int nummer) {
        return meinPosten(nummer) + TRENNSPALTE + 1;
    }

    static int marktaste(int nummer) {
        return meinPosten(Spielerhandel.FAECHER + nummer);
    }

    static int trenner(int zeile) {
        return zeile * BREITE + TRENNSPALTE;
    }
}
