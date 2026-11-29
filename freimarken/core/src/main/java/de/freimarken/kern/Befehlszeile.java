package de.freimarken.kern;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Die Schwaerzung einer Befehlszeile im Serverprotokoll (Plan 12b.7, Reparatur R2).
 *
 * <p><b>Warum es das braucht:</b> Paper schreibt jeden Spielerbefehl VOR der Ausfuehrung
 * als {@code "<name> issued server command: /..."} in die Konsole und nach
 * {@code latest.log} ({@code commands.log} in der spigot.yml, ab Werk an). Ein
 * Gutscheincode, der dort steht, ist Geld: Greift die Abklingzeit, ist die Ablage
 * gestoert oder hat sich der Spieler im Befehlsnamen vertippt, ist er noch gueltig - und
 * jeder, der die Konsole lesen darf, loest ihn vor dem Beschenkten ein.
 *
 * <p><b>Die Regel gilt NUR fuer Befehlszeilen</b> - Zeilen, die ohne Ruecksicht auf
 * Gross- und Kleinschreibung {@code "issued server command:"} enthalten. Alles andere
 * bleibt, wie es ist.
 *
 * <ol>
 *   <li>{@link #GUTSCHEINBEFEHL}: Ist es {@code /gutschein} (auch mit Namensraum) und
 *       folgt danach noch etwas, wird ALLES dahinter durch {@code " ****"} ersetzt.
 *       {@code /gutschein} allein bleibt stehen.</li>
 *   <li>{@link #CODEBLOCK}: Danach wird im Rest der Zeile - hinter der ERSTEN
 *       Befehlsmarke, der Spielername davor bleibt stehen - jeder Block, der aussieht wie
 *       ein Code, durch {@code "****"} ersetzt: sechzehn Zeichen aus dem
 *       {@link Gutscheincode#ALPHABET} in Vierergruppen mit bis zu drei Trennzeichen
 *       dazwischen. Das deckt den Vertipper ({@code /gutscheine CODE}) und jeden anderen
 *       Befehl, in den ein Code geraten ist.</li>
 * </ol>
 *
 * <p><b>Idempotent</b>: {@code schwaerze(schwaerze(x)) == schwaerze(x)}. Darauf stuetzt
 * sich der Protokollfilter des Plugins - er schreibt die geschwaerzte Zeile neu, und die
 * neue Zeile laeuft noch einmal durch ihn hindurch.
 *
 * <p><b>Dieselbe Regel steht WORTGLEICH im Manager</b> (Server ohne dieses Plugin, etwa
 * die Lobby): gleiche Muster, gleiche Beispiele in beiden Probensuiten. Die Muster sind
 * ASCII - {@code (?i)} ohne {@code UNICODE_CASE}.
 *
 * <p><b>Die Normalisierung des Codes haengt an {@link #CODEBLOCK}</b>
 * ({@link Gutscheincode#normalisiere}): Was diese Regel nicht als Code erkennt, nimmt
 * {@code /gutschein} nicht an. So steht nie ein gueltiger Code im Protokoll, den die
 * Schwaerzung uebersehen hat - SOLANGE aus dem Befehl kein Wurf herauskommt. Einen Wurf
 * schreibt Paper als {@code "Command exception: /<befehl>"} ins Protokoll, mit der ganzen
 * Befehlszeile und ohne die Marke dieser Regel. Darum faengt
 * {@code GutscheinBefehle.loeseEin} um die Pruefung des Codes {@code RuntimeException}
 * und {@code LinkageError} und antwortet selbst.
 */
public final class Befehlszeile {

    /** Woran eine Befehlszeile zu erkennen ist - ohne Gross/Klein, als blosser Text. */
    static final Pattern MARKE = Pattern.compile("issued server command:",
            Pattern.CASE_INSENSITIVE | Pattern.LITERAL);

    /** Regel 1 - der Befehl {@code /gutschein}, auch {@code /freimarken:gutschein}. */
    static final Pattern GUTSCHEINBEFEHL = Pattern.compile(
            "(?i)(issued server command: /(?:[a-z0-9_.\\-]+:)?gutschein)(?=\\s|$)");

    /**
     * Regel 2 - ein Block, der aussieht wie ein Gutscheincode.
     *
     * <p>Oeffentlich, weil {@link Gutscheincode#normalisiere} genau daran prueft: Eine
     * zweite Fassung des Musters liefe irgendwann auseinander.
     */
    public static final Pattern CODEBLOCK = Pattern.compile(
            "(?i)(?<![0-9A-Z])[2-9A-HJ-NP-Z]{4}(?:[^0-9A-Z\\r\\n]{0,3}[2-9A-HJ-NP-Z]{4}){3}"
                    + "(?![0-9A-Z])");

    /** Was an der Stelle des Geschwaerzten steht. */
    public static final String GESCHWAERZT = "****";

    private Befehlszeile() {
    }

    /**
     * Die Zeile, wie sie ins Protokoll darf.
     *
     * @return dieselbe Zeile, wenn es keine Befehlszeile ist oder nichts zu schwaerzen
     *         gibt; {@code null} bleibt {@code null}
     */
    public static String schwaerze(String zeile) {
        if (zeile == null) {
            return null;
        }
        Matcher marke = MARKE.matcher(zeile);
        if (!marke.find()) {
            return zeile;
        }
        String ergebnis = zeile;
        Matcher befehl = GUTSCHEINBEFEHL.matcher(ergebnis);
        if (befehl.find() && befehl.end() < ergebnis.length()) {
            ergebnis = ergebnis.substring(0, befehl.end()) + " " + GESCHWAERZT;
        }
        // Die erste Marke steht vor dem Befehl aus Regel 1 oder ist seine eigene - das
        // Abschneiden dahinter verschiebt sie nicht.
        int rest = marke.end();
        return ergebnis.substring(0, rest)
                + CODEBLOCK.matcher(ergebnis.substring(rest)).replaceAll(GESCHWAERZT);
    }
}
