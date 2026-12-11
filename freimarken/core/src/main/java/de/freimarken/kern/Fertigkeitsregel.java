package de.freimarken.kern;

import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;

/**
 * Die Regeln der Fertigkeiten [11.12.2026, C39] - ohne Bukkit, voll pruefbar.
 */
public final class Fertigkeitsregel {

    private Fertigkeitsregel() {
    }

    /**
     * Welcher Grundberuf die Erfahrung einer gezaehlten Taetigkeit bekommt: der gehaltene
     * Beruf mit dem HOECHSTEN Satz der Lohnliste fuer Taetigkeit und Material; eine
     * Spezialisierung zaehlt zu ihrem Grundberuf (wie beim Stufenzuschlag). Bei gleichem
     * Satz der alphabetisch erste Beruf. {@code null}, wenn keiner einen Satz hat.
     *
     * @param grundberuf Spezialisierung -> Grundberuf (ein Grundberuf auf sich selbst)
     */
    public static String erfahrungsberuf(Lohntafel loehne, Set<String> gehalten,
                                         Taetigkeit taetigkeit, String material,
                                         Function<String, String> grundberuf) {
        if (loehne == null || gehalten == null || taetigkeit == null || material == null) {
            return null;
        }
        String bester = null;
        long satz = 0L;
        for (String beruf : new TreeSet<>(gehalten)) {
            long s = loehne.pfennige(beruf, taetigkeit, material);
            if (s > satz) {
                satz = s;
                bester = beruf;
            }
        }
        if (bester == null) {
            return null;
        }
        String grund = grundberuf == null ? null : grundberuf.apply(bester);
        return grund == null ? bester : grund;
    }

    /**
     * Ob eine Chance in Promille trifft. {@code zufall} liefert zu 1000 eine Zahl 0..999.
     */
    public static boolean trifft(int promille, IntUnaryOperator zufall) {
        if (promille <= 0) {
            return false;
        }
        if (promille >= Fertigkeitswerte.VOLL) {
            return true;
        }
        return zufall.applyAsInt(Fertigkeitswerte.VOLL) < promille;
    }

    /** Die verdoppelte Menge eines Stapels, gedeckelt auf die Stapelgroesse. */
    public static int verdoppelt(int menge, int hoechstens) {
        if (menge <= 0) {
            return menge;
        }
        return (int) Math.max(menge, Math.min((long) hoechstens, 2L * menge));
    }
}
