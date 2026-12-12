package de.freimarken.kern;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Das Ladenverzeichnis zum Suchen - {@code /markt suchen <Gegenstand>} (Plan 7, gebaut
 * 11.12.2026): "zeigt Anbieter, Preis und Weg. Ohne das laeuft man durch 80 Laeden."
 *
 * <p>Gesucht wird nach dem GEGENSTAND und nie nach dem Warennamen des Schildes: Der ist
 * gekuerzt und darf nicht verglichen werden ({@code ShopwareTafel}). Welcher Gegenstand
 * eine Ware ist, weiss nur die Schicht am Spiel; sie reicht es als Naht herein.
 *
 * <p>Die Reihenfolge ist die Antwort auf "wo bekomme ich es am billigsten": erst die
 * Shops, die VERKAUFEN, nach Preis je Stueck aufsteigend; dann die, die nur ANKAUFEN,
 * nach Ankauf je Stueck absteigend. Gleichstand nach der Stelle - dieselbe Frage gibt
 * jedem dieselbe Liste.
 */
public final class Warensuche {

    private Warensuche() {
    }

    /**
     * Die Shops, deren Ware dieser Gegenstand ist - geordnet wie oben.
     *
     * @param gegenstand die Naht: der Gegenstand einer Ware wie in {@code /give}, oder
     *                   {@code null}, wenn er nicht zu bestimmen ist
     */
    public static List<Kistenshop> finde(List<Kistenshop> shops, String gesucht,
            Function<Warenprobe, String> gegenstand) {
        if (shops == null || gegenstand == null) {
            throw new IllegalArgumentException("Ohne Shops und Naht gibt es keine Suche");
        }
        String wort = normal(gesucht);
        List<Kistenshop> treffer = new ArrayList<>();
        if (wort.isEmpty()) {
            return treffer;
        }
        for (Kistenshop shop : shops) {
            if (wort.equals(normal(gegenstand.apply(shop.ware())))
                    && (shop.verkauftWare() || shop.kauftWare())) {
                treffer.add(shop);
            }
        }
        treffer.sort(REIHENFOLGE);
        return treffer;
    }

    /** Alle Gegenstaende, die irgendein Shop handelt - sortiert, fuer die Vervollstaendigung. */
    public static List<String> gegenstaende(List<Kistenshop> shops,
            Function<Warenprobe, String> gegenstand) {
        TreeSet<String> namen = new TreeSet<>();
        for (Kistenshop shop : shops) {
            String name = normal(gegenstand.apply(shop.ware()));
            if (!name.isEmpty()) {
                namen.add(name);
            }
        }
        return List.copyOf(namen);
    }

    /** Kleingeschrieben, ohne {@code minecraft:} - wie in {@code /give}. */
    static String normal(String roh) {
        if (roh == null) {
            return "";
        }
        String wort = roh.trim().toLowerCase(Locale.ROOT);
        return wort.startsWith("minecraft:") ? wort.substring("minecraft:".length()) : wort;
    }

    /**
     * Verkaeufer vor reinen Ankaeufern; je Gruppe nach Preis je Stueck, ueber Kreuz
     * gerechnet statt geteilt - eine Division runden hiesse, zwei Preise gleich zu nennen,
     * die es nicht sind.
     */
    static final Comparator<Kistenshop> REIHENFOLGE = (a, b) -> {
        if (a.verkauftWare() != b.verkauftWare()) {
            return a.verkauftWare() ? -1 : 1;
        }
        int preis;
        if (a.verkauftWare()) {
            preis = Long.compare(a.kaufpreis() * b.menge(), b.kaufpreis() * a.menge());
        } else {
            preis = Long.compare(b.verkaufpreis() * a.menge(), a.verkaufpreis() * b.menge());
        }
        return preis != 0 ? preis : Kistenshop.NACH_STELLE.compare(a, b);
    };
}
