package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;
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
 *   <li>{@link #GUTSCHEINBEFEHL}: Ist es {@code /gutschein} oder {@code /frage} (auch mit
 *       Namensraum) und folgt danach noch etwas, wird ALLES dahinter durch
 *       {@code " ****"} ersetzt. Der Befehl allein bleibt stehen. {@code /frage} traegt den
 *       Fragetext an die Auskunft [19.12.2026, R56] - der gehoert nicht ins Protokoll
 *       (Entwurf KI-Assistent 6.4).</li>
 *   <li>{@link #CODEBLOCK}: Danach wird im Rest der Zeile - hinter der ERSTEN
 *       Befehlsmarke, der Spielername davor bleibt stehen - jeder Block, der aussieht wie
 *       ein Code, durch {@code "****"} ersetzt: sechzehn Zeichen aus dem
 *       {@link Gutscheincode#ALPHABET} in Vierergruppen mit bis zu drei Leerzeichen oder
 *       Strichen dazwischen. Das deckt den Vertipper ({@code /gutscheine CODE}) und jeden
 *       anderen Befehl, in den ein Code geraten ist.</li>
 * </ol>
 *
 * <p><b>Nur Leerzeichen und Strich trennen</b> [01.12.2026, Entscheidung des Betreibers]:
 * genau die zwei Zeichen, die {@link Gutscheincode#normalisiere} herausnimmt. Vorher
 * trennte jedes Zeichen ausser Buchstabe, Ziffer und Zeilenende - gemessen an den
 * Mitschnitten der NAS traf das Stacktraces ({@code java.base/java.lang}) und Saetze mit
 * Komma oder Doppelpunkt, also Formen, die {@code /gutschein} nie annahm.
 *
 * <p><b>Geschwaerzt wird die VEREINIGUNG aller Fenster</b> ({@link #enthaeltCode} und
 * Regel 2 fragen dieselbe Rechnung): An jeder Stelle der Zeile wird geprueft, ob dort ein
 * Block beginnt, und ueberlappende Bloecke werden zu EINEM {@code "****"}. Von links und
 * ohne Ueberlappung genommen blieben bis zu zwoelf Codezeichen stehen -
 * {@code "/msg AnnaBert ABCD-EFGH-JKLM-NPQR"} wurde {@code "/msg ****-JKLM-NPQR"}, weil
 * schon {@code "AnnaBert ABCD-EFGH"} die Form hat. Ein Wort aus vier, acht oder zwoelf
 * Codezeichen direkt vor dem Code geht dabei mit. Ausgenommen ist ein Fenster, das eine
 * UUID beruehrt ({@link #UUID}): Geschwaerzt waere sie keine UUID mehr, und ein zweiter
 * Durchgang naehme sich ihren Rest.
 *
 * <p><b>Idempotent</b>: {@code schwaerze(schwaerze(x)) == schwaerze(x)}. Darauf stuetzt
 * sich der Protokollfilter des Plugins - er schreibt die geschwaerzte Zeile neu, und die
 * neue Zeile laeuft noch einmal durch ihn hindurch.
 *
 * <p><b>Dieselbe Regel steht WORTGLEICH im Manager</b> ({@code app/services/log_maske.py},
 * fuer Server ohne dieses Plugin, etwa die Lobby): gleiche Muster, gleiche Rechnung. Fuer
 * Zeilen MIT Befehlsmarke stehen dieselben Beispiele in beiden Probensuiten, und die
 * Proben des Managers lesen die Paare aus {@code BefehlszeileTest} und rechnen sie nach.
 * Zeilen OHNE Marke laesst diese Klasse stehen; der Manager schwaerzt dort jeden Block
 * (seine Regel 3), das Plugin faengt den Chat selbst ab ({@code Gutscheinwache}). Die
 * Muster sind ASCII - {@code (?i)} ohne {@code UNICODE_CASE}.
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

    /**
     * Regel 1 - die Befehle {@code /gutschein} und {@code /frage}, auch mit Namensraum
     * ({@code /freimarken:gutschein}). Der Name ist aelter als {@code /frage}.
     *
     * <p>{@link Pattern#UNIX_LINES}, und der Mustertext bleibt wortgleich: Ohne den
     * Schalter passt Javas {@code $} auch vor einem abschliessenden U+0085, U+2028 oder
     * U+2029, das {@code $} des Managers nur vor einem Zeilenvorschub. Aus
     * {@code "/gutschein"} mit so einem Zeichen dahinter machte das Plugin
     * {@code "/gutschein ****"} und der Manager nichts. Ein Code rutschte dabei nicht
     * durch, aber die zwei Fassungen sollen dieselbe Zeile ergeben.
     */
    static final Pattern GUTSCHEINBEFEHL = Pattern.compile(
            "(?i)(issued server command: /(?:[a-z0-9_.\\-]+:)?(?:gutschein|frage))(?=\\s|$)",
            Pattern.UNIX_LINES);

    /**
     * Der Block, der aussieht wie ein Gutscheincode - ohne den Schalter fuer Gross/Klein.
     *
     * <p>Im Manager wortgleich {@code _CODEBLOCK_MUSTER}; seine Proben lesen diese Zeile
     * aus dem Quelltext und vergleichen.
     */
    private static final String CODEMUSTER =
            "(?<![0-9A-Z])[2-9A-HJ-NP-Z]{4}(?:[ -]{0,3}[2-9A-HJ-NP-Z]{4}){3}(?![0-9A-Z])";

    /**
     * Regel 2 - ein Block, der aussieht wie ein Gutscheincode.
     *
     * <p>Oeffentlich, weil {@link Gutscheincode#normalisiere} genau daran prueft: Eine
     * zweite Fassung des Musters liefe irgendwann auseinander.
     */
    public static final Pattern CODEBLOCK = Pattern.compile("(?i)" + CODEMUSTER);

    /** Derselbe Block als Fenster an JEDER Stelle - der Vorausblick findet auch ueberlappende. */
    private static final Pattern CODEFENSTER =
            Pattern.compile("(?i)(?=(" + CODEMUSTER + "))");

    /**
     * Eine UUID (8-4-4-4-12 hexadezimal) - in ihr steht kein Code.
     *
     * <p>Im Manager wortgleich {@code _UUID}. Etwa jede fuenfte UUID traegt ein Fenster in
     * Codeform, und Paper schreibt bei jedem Beitritt {@code "UUID of player ..."}.
     */
    static final Pattern UUID = Pattern.compile(
            "(?i)(?<![0-9A-Z])[0-9A-F]{8}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{12}"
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
        return ergebnis.substring(0, rest) + schwaerzeBloecke(ergebnis.substring(rest));
    }

    /**
     * Ob in diesem Text ein Block steht, der aussieht wie ein Gutscheincode - irgendwo,
     * ohne Befehlsmarke, und nicht in einer UUID.
     *
     * <p>Fuer die Wache, die einen Code im Chat abfaengt: DIESELBE Rechnung wie Regel 2,
     * damit nie eine Zeile durchgeht, deren Block die Schwaerzung im Protokoll nehmen
     * wuerde, und nie eine abgefangen wird, die sie stehen liesse.
     */
    public static boolean enthaeltCode(String text) {
        return text != null && !spannen(text).isEmpty();
    }

    /** Regel 2 fuer einen Text: jede Spanne aus {@link #spannen} wird EIN {@code "****"}. */
    private static String schwaerzeBloecke(String text) {
        List<int[]> spannen = spannen(text);
        if (spannen.isEmpty()) {
            return text;
        }
        StringBuilder ergebnis = new StringBuilder();
        int bis = 0;
        for (int[] spanne : spannen) {
            ergebnis.append(text, bis, spanne[0]).append(GESCHWAERZT);
            bis = spanne[1];
        }
        return ergebnis.append(text.substring(bis)).toString();
    }

    /**
     * Die Spannen, die geschwaerzt werden: jedes Codefenster, das keine UUID beruehrt,
     * ueberlappende zu einer zusammengefasst - in der Reihenfolge der Zeile.
     *
     * <p>Wortgleich mit {@code _schwaerze_bloecke} im Manager. Auch ein Fenster, das nur
     * in eine UUID HINEINREICHT, bleibt stehen: Geschwaerzt waere sie keine UUID mehr, und
     * ein zweiter Durchgang naehme sich ihren Rest - die Regel waere nicht mehr idempotent.
     * Ein Code daneben hat sein eigenes Fenster, das die UUID nicht beruehrt.
     */
    private static List<int[]> spannen(String text) {
        List<int[]> spannen = new ArrayList<>();
        if (!CODEBLOCK.matcher(text).find()) {
            return spannen;
        }
        List<int[]> uuids = new ArrayList<>();
        Matcher uuid = UUID.matcher(text);
        while (uuid.find()) {
            uuids.add(new int[] {uuid.start(), uuid.end()});
        }
        Matcher fenster = CODEFENSTER.matcher(text);
        while (fenster.find()) {
            int anfang = fenster.start(1);
            int schluss = fenster.end(1);
            if (beruehrt(uuids, anfang, schluss)) {
                continue;
            }
            int[] letzte = spannen.isEmpty() ? null : spannen.get(spannen.size() - 1);
            if (letzte != null && anfang < letzte[1]) {
                letzte[1] = Math.max(letzte[1], schluss);
            } else {
                spannen.add(new int[] {anfang, schluss});
            }
        }
        return spannen;
    }

    private static boolean beruehrt(List<int[]> uuids, int anfang, int schluss) {
        for (int[] uuid : uuids) {
            if (anfang < uuid[1] && uuid[0] < schluss) {
                return true;
            }
        }
        return false;
    }
}
