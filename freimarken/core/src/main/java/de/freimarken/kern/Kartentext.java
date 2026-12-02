package de.freimarken.kern;

/**
 * Text fuer die Karte der Freistaedte - maskiert, bevor er in ein HTML-Feld geht [Plan 15
 * Zeile 18a, K7].
 *
 * <p><b>BlueMap zeigt das Detail eines Markers als HTML</b> - so, wie es hereinkommt. Die
 * Beschriftung maskiert BlueMap selbst ({@code &}, {@code <}, {@code >}; gemessen an
 * bluemap-api 2.8.2), sie geht darum NICHT hier durch, sonst stuende sie doppelt maskiert
 * da. Ein Stadtname ist heute auf Kleinbuchstaben, Ziffern und Bindestrich beschraenkt
 * ({@link Stadtname}), und der Satz um ihn herum steht in der Sprachdatei des Betreibers -
 * maskiert wird trotzdem jedes Zeichen, das HTML etwas bedeutet. Wer morgen einen freieren
 * Namen erlaubt oder einen Satz mit einer spitzen Klammer schreibt, baut sonst ein Stueck
 * Seite in die Karte jedes Besuchers.
 */
public final class Kartentext {

    private Kartentext() {
    }

    /**
     * Der Text mit maskierten Sonderzeichen: {@code & < > " '}.
     *
     * <p>Das Kaufmanns-Und ZUERST und in demselben Durchlauf wie die anderen - wer erst die
     * Klammern ersetzt und danach das Und, macht aus {@code &lt;} ein {@code &amp;lt;}.
     * Ein Durchlauf Zeichen fuer Zeichen kann das nicht.
     *
     * @param roh der Text, {@code null} gilt als leer
     */
    public static String html(String roh) {
        if (roh == null) {
            return "";
        }
        StringBuilder maskiert = new StringBuilder(roh.length() + 16);
        for (int i = 0; i < roh.length(); i++) {
            char zeichen = roh.charAt(i);
            switch (zeichen) {
                case '&' -> maskiert.append("&amp;");
                case '<' -> maskiert.append("&lt;");
                case '>' -> maskiert.append("&gt;");
                case '"' -> maskiert.append("&quot;");
                case '\'' -> maskiert.append("&#39;");
                default -> maskiert.append(zeichen);
            }
        }
        return maskiert.toString();
    }
}
