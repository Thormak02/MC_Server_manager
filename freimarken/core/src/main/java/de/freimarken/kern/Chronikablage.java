package de.freimarken.kern;

import java.util.List;

/** Wo die Chronik steht. Sie waechst nur: Verborgene Zeilen werden leer, nie geloescht. */
public interface Chronikablage {

    /**
     * Schreibt eine neue Zeile und vergibt ihre Nummer.
     *
     * @return {@code false}, wenn es zu dieser Art und diesem Bezug schon eine gibt - auch
     *         eine verborgene; dann aendert sich nichts
     */
    boolean merke(Chronikzeile neue);

    /** Jede Zeile, auch die verborgenen: Ohne sie kaeme Entferntes beim Abgleich wieder. */
    List<Chronikzeile> alle();

    /**
     * Leert Name und Kennung dieser einen Zeile und blendet sie aus. Punkte, Welt und Bezug
     * bleiben.
     *
     * @return ob es die Zeile gibt - auch beim zweiten Mal
     */
    boolean verbirg(Chronikart art, String bezug);

    /**
     * Dasselbe ueber die Nummer, und mit der Zeile verschwindet ihr {@link Chronikart#paar}:
     * Dort steht derselbe Name noch einmal.
     */
    default boolean verbirg(long nummer) {
        for (Chronikzeile zeile : alle()) {
            if (zeile.nummer() == nummer) {
                verbirg(zeile.art().paar(), zeile.bezug());
                return verbirg(zeile.art(), zeile.bezug());
            }
        }
        return false;
    }
}
