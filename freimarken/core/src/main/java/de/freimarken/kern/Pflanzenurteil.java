package de.freimarken.kern;

import java.util.Collection;
import java.util.Set;

/**
 * DIE ENTSCHEIDUNGEN DER PFLANZENWACHE [13.12.2026, R49 Plan 2.5/6, Bahn E] - reine
 * Rechnung ohne Server, mit Werten von aussen.
 *
 * <p>Die Typen sind allgemein ({@code T}): Die Wache fragt mit {@code Material}, die
 * Proben koennen es mit Zeichenketten. Jede Frage antwortet nur "halten oder nicht"; ob
 * die REGEL in der Welt gilt, hat die Wache vorher bei der Fassade erfragt.
 *
 * <p><b>Handanbau, Gras, Farn und Blumen sind nie betroffen</b>: Es zaehlt nur, was in
 * {@code arten} steht, und dort stehen sie nicht.
 */
public final class Pflanzenurteil {

    private Pflanzenurteil() {
    }

    /**
     * Haelt der Kolbenhub an? Ja, wenn unter den bewegten oder gebrochenen Bloecken eine
     * geschuetzte Pflanze ist (fuer einen Kolben gelten alle Pflanzen als "brechen").
     */
    public static <T> boolean kolbenHaelt(Collection<T> bloecke, Set<T> arten) {
        if (bloecke == null || arten.isEmpty()) {
            return false;
        }
        for (T block : bloecke) {
            if (arten.contains(block)) {
                return true;
            }
        }
        return false;
    }

    /** Haelt der Fluss an? Nur WASSER vor einer Pflanze - Lava bringt ohnehin keinen Ertrag. */
    public static <T> boolean wasserHaelt(boolean vonWasser, T ziel, Set<T> arten) {
        return vonWasser && ziel != null && arten.contains(ziel);
    }

    /**
     * Haelt das Wachstum an? Nur AIR -> CACTUS neben einem festen Block oder Lava - nie
     * eine Altersaenderung (Giesskanne, Erntesegen) und nie ein Kaktus an freier Luft.
     */
    public static boolean kaktusHaelt(boolean vorherLuft, boolean neuKaktus,
            boolean festerNachbar) {
        return vorherLuft && neuKaktus && festerNachbar;
    }

    /**
     * Haelt der Spender an? Der Gegenstand steht auf der Liste und das Ziel ist weder
     * Luft noch ein Behaelter (in Truhe und Trichter darf er weiter ausgeben).
     */
    public static <T> boolean spenderHaelt(T gegenstand, Set<T> gegenstaende,
            boolean zielLeer, boolean zielBehaelter) {
        return gegenstand != null && gegenstaende.contains(gegenstand) && !zielLeer
                && !zielBehaelter;
    }

    /** Haelt der Spender am Bienenstock? Gegenstand auf der Liste, Ziel Stock oder Nest. */
    public static <T> boolean stockHaelt(T gegenstand, Set<T> gegenstaende,
            boolean zielIstStock) {
        return zielIstStock && gegenstand != null && gegenstaende.contains(gegenstand);
    }

    /**
     * Haelt das Wesen an? Der Bauer erntet oder pflanzt (alt oder neu ist eine Art), und
     * es ist KEINE Plugin-Figur.
     */
    public static <T> boolean wesenHaelt(T alt, T neu, Set<T> arten, boolean figur) {
        return !figur && (arten.contains(alt) || arten.contains(neu));
    }

    /**
     * Haelt der Pfeil an? Ein Spender-Pfeil ({@code vonSpender}) auf eine Pflanze
     * (Chorus). Ein Spielerpfeil legt eine Spur und geht durch.
     */
    public static <T> boolean pfeilHaelt(boolean vonSpender, T block, Set<T> arten) {
        return vonSpender && arten.contains(block);
    }

    /**
     * Soll der Nachbruch ohne Drop fallen? Eine Pflanze, die Spur deckt ihn NICHT.
     */
    public static <T> boolean zerfallOhneDrop(T block, Set<T> arten, boolean spurDeckt) {
        return arten.contains(block) && !spurDeckt;
    }

    /**
     * Soll ein Kolben- oder Wasserbruch ohne Drop fallen (das Netz unter der ersten
     * Linie)? Eine Pflanze, gebrochen durch Kolben oder Wasser - die Spur zaehlt hier
     * NIE.
     */
    public static <T> boolean bruchOhneDrop(T block, Set<T> arten, boolean kolbenOderWasser) {
        return kolbenOderWasser && arten.contains(block);
    }

    /** Gehoert ein gesetzter Block zu den Maschinen des Bauhinweises? */
    public static <T> boolean bauhinweisBlock(T gesetzt, Set<T> maschinen) {
        return gesetzt != null && maschinen.contains(gesetzt);
    }

    /**
     * Ist der Bauhinweis fuer diesen Spieler faellig? {@code letzte} ist die Zeit des
     * letzten (Millisekunden) oder {@code null}; {@code minuten} das Mindestintervall.
     */
    public static boolean bauhinweisFaellig(Long letzte, long jetztMillis, int minuten) {
        return letzte == null || jetztMillis - letzte >= minuten * 60_000L;
    }
}
