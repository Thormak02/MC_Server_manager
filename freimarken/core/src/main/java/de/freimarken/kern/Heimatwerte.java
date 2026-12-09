package de.freimarken.kern;

/**
 * Was ein weiterer Heimatpunkt-Platz und ein Platz fuer einen eigenen Warp kostet
 * [06.12.2026, E1].
 *
 * <p>Entscheidung des Nutzers: Der ERSTE Heimatpunkt ist kostenlos, jeder weitere Platz wird
 * fuer Mark gekauft, gestaffelt; eigene Warps ebenso, aber ohne freien Platz. Die Staffel
 * haengt am KAUFZAEHLER und nicht an der Platznummer: Der k-te Kauf kostet
 * {@code grundpreis * 2^(k-1)}. Damit bleibt der Preis fuer ein Mitglied stabil, wenn sein
 * Zuschlag wegfaellt.
 *
 * <p>Getragen von {@link Reisekostenwerte#heimat()}: Die Plaetze sind die Ziele, deren
 * Reise dort ihren Preis hat, und so laufen sie durch dasselbe Neuladen.
 *
 * @param heimFrei        so viele Heimatpunkte hat jeder ohne Kauf (Vorgabe 1)
 * @param heimGrundpreis  was der erste gekaufte Heimatpunkt-Platz kostet
 * @param heimHoechstens  so viele Heimatpunkt-Plaetze kann einer hoechstens KAUFEN, 0 heisst
 *                        unbegrenzt
 * @param warpGrundpreis  was der erste gekaufte Warp-Platz kostet
 * @param warpHoechstens  so viele Warp-Plaetze kann einer hoechstens kaufen, 0 unbegrenzt
 */
public record Heimatwerte(int heimFrei, long heimGrundpreis, int heimHoechstens,
                          long warpGrundpreis, int warpHoechstens) {

    public static final String PFAD_HEIM_FREI = "heimat.frei";
    public static final String PFAD_HEIM_GRUNDPREIS = "heimat.platz-grundpreis";
    public static final String PFAD_HEIM_HOECHSTENS = "heimat.plaetze-hoechstens";
    public static final String PFAD_WARP_GRUNDPREIS = "heimat.warp-grundpreis";
    public static final String PFAD_WARP_HOECHSTENS = "heimat.warps-hoechstens";

    /** Ab so vielen Kaeufen wird nicht weiter verdoppelt - Arithmetik, keine Balance. */
    public static final int MAX_VERDOPPLUNGEN = 40;

    /** Mehr Plaetze als das sind ein Vertipper. */
    public static final int HOECHSTE_ZAHL = 1_000;

    /** Dieselbe Hausgrenze wie bei den Reisekosten - eine Konstante, kein Klassenzugriff. */
    public static final long HOECHSTER_BETRAG = Verdienstwerte.HOECHSTER_TAGESDECKEL;

    // Die Hoechstzahlen sind die der UNTERSTEN Rangstufe (raenge.leiter): Sie gelten als
    // Untergrenze fuer jeden, die Leiter hebt sie [07.12.2026].
    public static final Heimatwerte VORGABE = new Heimatwerte(1, 5_000L, 1, 25_000L, 1);

    public Heimatwerte {
        if (heimFrei < 0 || heimFrei > HOECHSTE_ZAHL || heimHoechstens < 0
                || heimHoechstens > HOECHSTE_ZAHL || warpHoechstens < 0
                || warpHoechstens > HOECHSTE_ZAHL) {
            throw new IllegalArgumentException("Platzzahlen von 0 bis " + HOECHSTE_ZAHL);
        }
        // Die Hausgrenze als Konstante und KEIN Aufruf in Reisekostenwerte: Deren VORGABE
        // haelt diese VORGABE, und ein Methodenaufruf dorthin waehrend der eigenen
        // Klasseninitialisierung liesse beide Klassen mit null zurueck.
        if (heimGrundpreis < 0L || heimGrundpreis > HOECHSTER_BETRAG || warpGrundpreis < 0L
                || warpGrundpreis > HOECHSTER_BETRAG) {
            throw new IllegalArgumentException("Ein Platzpreis von 0 bis "
                    + HOECHSTER_BETRAG);
        }
    }

    /** Die Art eines Punktes. */
    public enum Art { HEIM, WARP }

    /** So viele Plaetze gibt es ohne Kauf - bei Warps keinen. */
    public int frei(Art art) {
        return art == Art.HEIM ? heimFrei : 0;
    }

    /** Hoechstzahl der KAEUFE dieser Art, 0 heisst unbegrenzt. */
    public int hoechstens(Art art) {
        return art == Art.HEIM ? heimHoechstens : warpHoechstens;
    }

    /**
     * Was der naechste Kauf kostet, wenn schon {@code gekauft} Plaetze gekauft sind.
     *
     * @return der Preis, oder -1, wenn kein weiterer Platz zu haben ist (Obergrenze erreicht
     *         oder der Preis laege ueber der Hausgrenze)
     */
    public long naechsterPreis(Art art, int gekauft) {
        if (art == null) {
            throw new IllegalArgumentException("Art und Kaufzahl sind Pflicht");
        }
        return naechsterPreis(art, gekauft, hoechstens(art));
    }

    /**
     * Wie {@link #naechsterPreis(Art, int)}, mit der Grenze DIESES Spielers [07.12.2026]:
     * Raenge und Mitgliedschaft heben das Maximum der Kaeufe, die Grenze kommt darum vom
     * Aufrufer (FreimarkenPlugin/Heimatgrenze) und nicht aus der Datei.
     *
     * @param grenze so viele Kaeufe hoechstens, 0 heisst unbegrenzt
     */
    public long naechsterPreis(Art art, int gekauft, int grenze) {
        if (art == null || gekauft < 0 || grenze < 0) {
            throw new IllegalArgumentException("Art und Kaufzahl sind Pflicht");
        }
        if (grenze > 0 && gekauft >= grenze) {
            return -1L;
        }
        long grund = art == Art.HEIM ? heimGrundpreis : warpGrundpreis;
        int stufen = Math.min(gekauft, MAX_VERDOPPLUNGEN);
        // 2^40 mal Hausgrenze passt nicht in ein long - darum Schritt fuer Schritt und
        // beim ersten Ueberschreiten abbrechen.
        long preis = grund;
        for (int i = 0; i < stufen; i++) {
            preis *= 2L;
            if (preis > HOECHSTER_BETRAG) {
                return -1L;
            }
        }
        return preis;
    }
}
