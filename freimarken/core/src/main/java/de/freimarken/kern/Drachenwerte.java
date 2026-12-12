package de.freimarken.kern;

import java.util.List;
import java.util.Map;

/**
 * Die Werte der Drachenfluege [11.12.2026, E40, Plan Anhang B] - {@code drachenfluege:} in
 * der {@code config.yml}. Die Flugstelle ist eine Figur mit {@code menue: drachenflug}; die
 * Routen liefert die Bauseite (Punktlisten in der Welt der Flugstelle).
 *
 * @param an                    der Schalter; aus heisst: kein Flug und keine Freischaltung
 * @param freischaltGoldmark    der einmalige Preis der Freischaltung in Goldmark
 * @param preisVorgabe          Mark je Flug, wenn die Route keinen eigenen Preis nennt
 * @param sekundenMindestens    die kuerzeste Flugzeit - eine Route darunter wird gestreckt
 * @param sekundenHoechstens    die laengste Flugzeit - eine Route darueber wird gerafft
 * @param kampfSekunden         so lange nach einem Treffer startet kein Flug (0 = nie gesperrt)
 * @param hoechstensGleichzeitig so viele Fluege zugleich auf dem Server (0 = ohne Grenze)
 * @param landeschutzSekunden   so lange nach der Landung kein Fallschaden
 * @param reichweite            so nah muss der Spieler an der Flugstelle stehen (Bloecke)
 * @param modell                der Gegenstand des Anzeigemodells (etwa dragon_head)
 * @param groesse               der Massstab des Anzeigemodells
 * @param bloeckeJeSekunde      so schnell fliegt eine Route ohne eigene Sekunden
 * @param routen                die Routen nach Kennung
 */
public record Drachenwerte(boolean an, long freischaltGoldmark, long preisVorgabe,
                           int sekundenMindestens, int sekundenHoechstens, long kampfSekunden,
                           int hoechstensGleichzeitig, int landeschutzSekunden, int reichweite,
                           String modell, double groesse, double bloeckeJeSekunde,
                           Map<String, Route> routen) {

    /** Hoechster Preis einer Freischaltung in Goldmark. */
    public static final long HOECHSTE_GOLDMARK = 10_000L;
    /** Hoechster Preis eines Flugs in Mark. */
    public static final long HOECHSTER_PREIS = Reisekostenwerte.HOECHSTER_BETRAG;
    /** Die kuerzeste erlaubte Flugzeit in Sekunden. */
    public static final int KUERZESTE_SEKUNDEN = 5;
    /** Die laengste erlaubte Flugzeit in Sekunden. */
    public static final int LAENGSTE_SEKUNDEN = 120;
    /** Die kleinste erlaubte Fluggeschwindigkeit in Bloecken je Sekunde. */
    public static final double LANGSAMSTE_BLOECKE = 1.0;
    /** Die groesste erlaubte Fluggeschwindigkeit in Bloecken je Sekunde. */
    public static final double SCHNELLSTE_BLOECKE = 100.0;

    /** Die Vorgabe - ohne Routen (die kommen von der Bauseite). */
    public static final Drachenwerte VORGABE = new Drachenwerte(true, 25L, 400L, 20, 40, 15L,
            10, 5, 6, "dragon_head", 3.0, 12.0, Map.of());

    /** Ein Punkt der Flugbahn. */
    public record Punkt(double x, double y, double z) {
    }

    /**
     * Eine Route.
     *
     * @param id            die Kennung {@code [a-z0-9-]}
     * @param name          der Anzeigename im Menue
     * @param figur         die Kennung der Flugstelle (Figur), von der sie startet
     * @param welt          die Welt der Route - die der Flugstelle
     * @param preis         Mark je Flug
     * @param sekunden      die Flugzeit, schon zwischen Mindest- und Hoechstzeit geklemmt
     * @param vergleichWelt die Welt, deren Warp-Reisekosten der Preis uebersteigen soll
     *                      ({@code ""} = der allgemeine Warp-Preis)
     * @param punkte        die Flugbahn, mindestens zwei Punkte
     * @param landung       der Landeplatz (Block) mit Blickrichtung
     * @param blick         die Blickrichtung bei der Landung
     * @param gegenstand    das Bild im Menue
     */
    public record Route(String id, String name, String figur, String welt, long preis,
                        int sekunden, String vergleichWelt, List<Punkt> punkte, Punkt landung,
                        float blick, String gegenstand) {
        public Route {
            punkte = List.copyOf(punkte);
            if (punkte.size() < 2) {
                throw new IllegalArgumentException("Eine Route braucht zwei Punkte: " + id);
            }
        }
    }

    public Drachenwerte {
        routen = Map.copyOf(routen);
    }

    /** Die Routen dieser Flugstelle, nach Kennung sortiert. */
    public List<Route> routenVon(String figur) {
        return routen.values().stream().filter(r -> r.figur().equals(figur))
                .sorted(java.util.Comparator.comparing(Route::id)).toList();
    }
}
