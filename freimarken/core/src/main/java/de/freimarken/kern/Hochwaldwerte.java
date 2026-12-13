package de.freimarken.kern;

/**
 * Die Einstellungen der Hochwald-Sicherung [13.12.2026, V45] - Abschnitt
 * {@code hochwald.sicherung} der config.yml.
 *
 * @param an          ob neue Sicherungen zu kaufen sind; bestehende schuetzen immer
 * @param preis       Mark je Sicherung, einmalig (Plan 8.2: 5.000)
 * @param hoechstzahl Sicherungen je Spieler, 0 = unbegrenzt
 * @param feldgroesse Kante eines Rasterfeldes in Bloecken - NUR BEIM START gelesen,
 *                    denn eine andere Zahl verschoebe jedes verkaufte Feld
 * @param ankunftsabstand so viele Bloecke um den Ankunftspunkt bleibt jedes Feld frei
 */
public record Hochwaldwerte(boolean an, long preis, int hoechstzahl, int feldgroesse,
                            int ankunftsabstand) {

    public static final long HOECHSTER_PREIS = 10_000_000L;
    public static final int HOECHSTE_ZAHL = 1_000;
    public static final int KLEINSTES_FELD = 8;
    public static final int GROESSTES_FELD = 256;
    public static final int HOECHSTER_ABSTAND = 1_000;

    public static final Hochwaldwerte VORGABE = new Hochwaldwerte(true, 5_000L, 3, 32, 48);

    public Hochwaldwerte {
        if (preis < 0 || preis > HOECHSTER_PREIS) {
            throw new IllegalArgumentException("Preis ausserhalb 0.." + HOECHSTER_PREIS);
        }
        if (hoechstzahl < 0 || hoechstzahl > HOECHSTE_ZAHL) {
            throw new IllegalArgumentException("Hoechstzahl ausserhalb 0.." + HOECHSTE_ZAHL);
        }
        if (feldgroesse < KLEINSTES_FELD || feldgroesse > GROESSTES_FELD) {
            throw new IllegalArgumentException("Feldgroesse ausserhalb " + KLEINSTES_FELD
                    + ".." + GROESSTES_FELD);
        }
        if (ankunftsabstand < 0 || ankunftsabstand > HOECHSTER_ABSTAND) {
            throw new IllegalArgumentException("Ankunftsabstand ausserhalb 0.."
                    + HOECHSTER_ABSTAND);
        }
    }
}
