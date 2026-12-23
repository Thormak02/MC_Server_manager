package de.freimarken.kern;

/**
 * Welche Parzellen niemand nehmen kann, weil dort etwas fuer alle steht [R61a].
 *
 * <p>Das Plugin gibt dem {@link Besitzbuch} beim Start die echte ueber
 * {@code gibReservierung} - nach dem Muster der {@link Steuersperre}. Ab Werk ist nichts
 * reserviert.
 *
 * <p>Gefragt wird erst, wenn die Parzelle NIEMANDEM gehoert: Wer sie schon hatte, behaelt
 * sie mit allem, was dazugehoert.
 */
@FunctionalInterface
public interface Parzellensperre {

    /** Nichts ist reserviert. */
    Parzellensperre KEINE = (x, z) -> false;

    /** Ob diese Parzelle (Nummern im Raster) nicht zu haben ist. */
    boolean gesperrt(int parzelleX, int parzelleZ);
}
