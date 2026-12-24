package de.freimarken.kern;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Die Nutzlast von {@code freimarken geschenk <bestellung> <spieler-uuid> <nutzlast>}
 * [24.12.2026] - Base64URL ohne Auffuellung der UTF-8-Zeichenkette aus GENAU fuenf Feldern,
 * getrennt durch Zeilenumbruch: {@code geschenk}, {@code was}, {@code von}, {@code gast},
 * {@code gruss}.
 *
 * <p>Zeichenvorrat, Laenge und das strenge UTF-8 sind dieselben wie bei der Auskunft
 * ({@link KiNutzlast#klartext}). Gezaehlt werden CODEPUNKTE, weil der Manager in Python
 * zaehlt; die Spalten von {@code geschenk_gruesse} haben dieselben Laengen.
 *
 * <p><b>Die Klagen nennen nie den Inhalt</b>: Sie stehen im Serverprotokoll, und dort haben
 * Name und Gruss eines Kaeufers nichts zu suchen.
 *
 * <p><b>Abgewiesen wird nur, was die Form verletzt</b>, keine Zusammenstellung: Ein Gast ohne
 * Namen oder ein Gruss zum eigenen Kauf haengt an einer bezahlten Bestellung und geht durch.
 *
 * @param geschenk ob ein anderer bezahlt hat; sonst ist es der eigene Kauf
 * @param was      1 bis 80 Zeichen, fertiger Text wie "55 Goldmark"
 * @param von      0 bis 40 Zeichen; leer heisst anonym
 * @param gast     ob {@code von} von einem Gast der Spielerseite stammt - ungeprueft
 * @param gruss    0 bis 200 Zeichen; leer heisst keiner
 */
public record GeschenkNutzlast(boolean geschenk, String was, String von, boolean gast,
                               String gruss) {

    /** Der laengste Text in {@code was} in Codepunkten. */
    public static final int HOECHSTENS_WAS = 80;

    /** Der laengste Name in {@code von} in Codepunkten. */
    public static final int HOECHSTENS_VON = 40;

    /** Der laengste Gruss in Codepunkten. */
    public static final int HOECHSTENS_GRUSS = 200;

    private static final int FELDER = 5;

    public GeschenkNutzlast {
        was = was == null ? "" : was;
        von = von == null ? "" : von;
        gruss = gruss == null ? "" : gruss;
        // Nach dem Saeubern gefragt: Ein "was" aus lauter Steuerzeichen stuende sonst als
        // "Dein Kauf ist freigeschaltet: ." beim Spieler.
        if (KiNutzlast.saeubere(was).isEmpty()) {
            throw new IllegalArgumentException("Das Feld was ist leer");
        }
        pruefeLaenge("was", was, HOECHSTENS_WAS);
        pruefeLaenge("von", von, HOECHSTENS_VON);
        pruefeLaenge("gruss", gruss, HOECHSTENS_GRUSS);
    }

    private static void pruefeLaenge(String feld, String text, int hoechstens) {
        if (text.codePointCount(0, text.length()) > hoechstens) {
            throw new IllegalArgumentException("Das Feld " + feld + " hat mehr als "
                    + hoechstens + " Zeichen");
        }
    }

    /**
     * Liest eine Nutzlast. Wirft {@link IllegalArgumentException} mit einem Grund, der den
     * Inhalt NICHT nennt.
     */
    public static GeschenkNutzlast lies(String nutzlast) {
        // Mit -1: Ein leerer Gruss am Ende ist ein Feld. Und ohne Obergrenze: Ein Umbruch im
        // Gruss waere ein sechstes Feld und ist damit eine Klage.
        String[] teile = KiNutzlast.klartext(nutzlast).split("\n", -1);
        if (teile.length != FELDER) {
            throw new IllegalArgumentException("Die Nutzlast hat nicht genau fuenf Felder"
                    + " (geschenk, was, von, gast, gruss)");
        }
        return new GeschenkNutzlast(schalter("geschenk", teile[0]), teile[1], teile[2],
                schalter("gast", teile[3]), teile[4]);
    }

    private static boolean schalter(String feld, String text) {
        return switch (text) {
            case "0" -> false;
            case "1" -> true;
            default -> throw new IllegalArgumentException("Das Feld " + feld
                    + " ist weder 0 noch 1");
        };
    }

    /** Die Gegenrichtung zu {@link #lies} - fuer Proben und als Beispiel fuer den Manager. */
    public String schreibe() {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                ((geschenk ? "1" : "0") + "\n" + was + "\n" + von + "\n" + (gast ? "1" : "0")
                        + "\n" + gruss).getBytes(StandardCharsets.UTF_8));
    }
}
