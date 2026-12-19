package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Schwaerzung der Befehlszeile (Plan 12b.7, Reparatur R2).
 *
 * <p><b>Die Beispiele sind die gemeinsamen der Absprache.</b> Fuer jede Zeile MIT
 * Befehlsmarke steht dasselbe Paar in derselben Reihenfolge in den Proben des Managers
 * ({@code tests/test_log_maske.py}), und jene Proben LESEN {@link #BEISPIELE} aus diesem
 * Quelltext und rechnen jede Befehlszeile nach: Weicht eine Seite ab, ist eine der zwei
 * Suiten rot. Zeilen OHNE Marke laesst das Plugin stehen ({@code "[Server] ..."}); der
 * Manager schwaerzt dort seit dem 01.12.2026 jeden Block (seine Regel 3) - diese Zeilen
 * sind darum mit Absicht verschieden und werden dort nicht verglichen.
 *
 * <p>Der Leser im Manager kennt nur Paare aus {@code ANNA} und Literalen, je Paar eine
 * Zeile, die mit {@code "{"} beginnt. Ein anderer Ausdruck macht seine Probe rot.
 */
@DisplayName("Die Schwaerzung der Befehlszeile")
class BefehlszeileTest {

    private static final String ANNA = "Anna issued server command: ";

    /** Eingabe und Ausgabe - die gemeinsamen Beispiele, abgeschrieben. */
    private static final String[][] BEISPIELE = {
        {ANNA + "/gutschein ABCD-EFGH-JKLM-NPQR", ANNA + "/gutschein ****"},
        {ANNA + "/GUTSCHEIN abcd efgh jklm npqr", ANNA + "/GUTSCHEIN ****"},
        {ANNA + "/freimarken:gutschein 23456789WXYZ2345", ANNA + "/freimarken:gutschein ****"},
        {ANNA + "/gutscheine ABCD-EFGH-JKLM-NPQR", ANNA + "/gutscheine ****"},
        // /frage traegt den Fragetext an die Auskunft [19.12.2026, R56] - nie ins Protokoll.
        {ANNA + "/frage Wie kaufe ich eine Parzelle?", ANNA + "/frage ****"},
        {ANNA + "/freimarken:frage ok", ANNA + "/freimarken:frage ****"},
        {ANNA + "/FRAGE wo wohnt Bob?", ANNA + "/FRAGE ****"},
        {ANNA + "/frage", ANNA + "/frage"},
        {ANNA + "/fragen Bob", ANNA + "/fragen Bob"},
        // Nur Leerzeichen und Strich trennen [01.12.2026]: Mit Punkten nimmt /gutschein
        // den Code nicht an, und die Zeile bleibt stehen.
        {ANNA + "/msg Bob ABCD.EFGH.JKLM.NPQR", ANNA + "/msg Bob ABCD.EFGH.JKLM.NPQR"},
        // Die Vereinigung der Fenster: von links genommen blieb "****-JKLM-NPQR".
        {ANNA + "/msg AnnaBert ABCD-EFGH-JKLM-NPQR", ANNA + "/msg ****"},
        // In einer UUID steht kein Code - auch nicht in einer Befehlszeile.
        {ANNA + "/msg Bob 2345abcd-6789-abcd-ef23-456789abcdef",
            ANNA + "/msg Bob 2345abcd-6789-abcd-ef23-456789abcdef"},
        {ANNA + "/gutschein", ANNA + "/gutschein"},
        {ANNA + "/restart", ANNA + "/restart"},
        {ANNA + "/geld", ANNA + "/geld"},
        {"[Server] ABCD-EFGH-JKLM-NPQR", "[Server] ABCD-EFGH-JKLM-NPQR"},
        // Ein Zeichen, das nur Java als Zeilenende liest, ist weder Ende noch Leerraum:
        // Regel 1 greift nicht, wie im Manager (Pattern.UNIX_LINES).
        {ANNA + "/gutschein\u2028", ANNA + "/gutschein\u2028"},
        {ANNA + "/gutschein\u0085", ANNA + "/gutschein\u0085"},
        {ANNA + "/gutschein\u2029", ANNA + "/gutschein\u2029"},
    };

    /** Weitere Zeilen, an denen die Idempotenz haengen koennte. */
    private static final String[] KANTEN = {
        "[12:34:56 INFO]: " + ANNA + "/gutschein ABCD-EFGH-JKLM-NPQR",
        ANNA + "/gutschein ",
        ANNA + "/gutschein ****",
        ANNA + "/gutschein-ABCD-EFGH-JKLM-NPQR",
        ANNA + "/ABCDEFGHJKLMNPQR:gutschein ABCD",
        ANNA + "/msg Bob ABCD-EFGH-JKLM-NPQR-STUV und 23456789WXYZ2345",
        ANNA + "/msg Bob " + ANNA + "/gutschein ABCD",
        "ABCDEFGHJKLMNPQR issued server command: /msg ABCDEFGHJKLMNPQR",
        "",
    };

    @Test
    @DisplayName("1 - die gemeinsamen Beispiele der Absprache")
    void gemeinsameBeispiele() {
        for (String[] beispiel : BEISPIELE) {
            assertEquals(beispiel[1], Befehlszeile.schwaerze(beispiel[0]), beispiel[0]);
        }
    }

    @Test
    @DisplayName("2 - idempotent: zweimal geschwaerzt ist einmal geschwaerzt")
    void idempotent() {
        // Der Protokollfilter des Plugins schreibt die geschwaerzte Zeile NEU, und sie
        // laeuft noch einmal durch ihn. Aendert der zweite Durchgang etwas, schreibt er
        // wieder neu - ohne Ende.
        for (String[] beispiel : BEISPIELE) {
            for (String zeile : beispiel) {
                String einmal = Befehlszeile.schwaerze(zeile);
                assertEquals(einmal, Befehlszeile.schwaerze(einmal), zeile);
            }
        }
        for (String zeile : KANTEN) {
            String einmal = Befehlszeile.schwaerze(zeile);
            assertEquals(einmal, Befehlszeile.schwaerze(einmal), zeile);
        }
        assertNull(Befehlszeile.schwaerze(null));
    }

    @Test
    @DisplayName("3 - die Marke ohne Gross/Klein, der Vorspann und der Spielername bleiben stehen")
    void markeUndVorspann() {
        assertEquals("[12:34:56 INFO]: " + ANNA + "/gutschein ****",
                Befehlszeile.schwaerze("[12:34:56 INFO]: " + ANNA
                        + "/gutschein ABCD-EFGH-JKLM-NPQR"));
        assertEquals("Anna ISSUED SERVER COMMAND: /msg Bob ****",
                Befehlszeile.schwaerze("Anna ISSUED SERVER COMMAND: /msg Bob"
                        + " ABCD-EFGH-JKLM-NPQR"));
        // Regel 2 wirkt erst HINTER der Marke: Ein Spielername aus sechzehn Zeichen des
        // Alphabets ist kein Code und bleibt lesbar.
        assertEquals("ABCDEFGHJKLMNPQR issued server command: /msg Bob ****",
                Befehlszeile.schwaerze("ABCDEFGHJKLMNPQR issued server command: /msg Bob"
                        + " ABCDEFGHJKLMNPQR"));
    }

    @Test
    @DisplayName("4 - Regel 1 nimmt bei /gutschein ALLES dahinter, auch einen halben Code")
    void regelEinsNimmtAlles() {
        assertEquals(ANNA + "/gutschein ****",
                Befehlszeile.schwaerze(ANNA + "/gutschein ABCD-EFGH"));
        assertEquals(ANNA + "/Freimarken:Gutschein ****",
                Befehlszeile.schwaerze(ANNA + "/Freimarken:Gutschein abcd"));
        // Kein Gutscheinbefehl, kein Code: bleibt stehen.
        assertEquals(ANNA + "/hilfe gutschein",
                Befehlszeile.schwaerze(ANNA + "/hilfe gutschein"));
        assertEquals(ANNA + "/gutscheinliste x",
                Befehlszeile.schwaerze(ANNA + "/gutscheinliste x"));
    }

    @Test
    @DisplayName("5 - Regel 2 kennt genau das Alphabet des Codes")
    void alphabetDesCodes() {
        // Das Muster schreibt das Alphabet ein zweites Mal hin. Laeuft es von
        // Gutscheincode.ALPHABET weg, stuende ein echter Code ungeschwaerzt da - oder
        // die Normalisierung naehme einen an, den niemand schwaerzt.
        for (char zeichen = ' '; zeichen < 127; zeichen++) {
            String sechzehn = String.valueOf(zeichen).repeat(16);
            boolean imAlphabet = Gutscheincode.ALPHABET.indexOf(
                    Character.toUpperCase(zeichen)) >= 0;
            assertEquals(imAlphabet,
                    Befehlszeile.CODEBLOCK.matcher(sechzehn).matches(),
                    "Zeichen '" + zeichen + "'");
        }
    }

    @Test
    @DisplayName("6 - Gross/Klein nur fuer ASCII, wortgleich mit dem Manager")
    void nurAscii() {
        // Dieselben Zeilen stehen in den Proben des Managers (test_log_maske, KANTEN).
        // Mit UNICODE_CASE passte hier das lange s auf S (gemessen: die Zeilen 1 und 3
        // wuerden geschwaerzt); im Manager ohne re.ASCII passen langes s und
        // Kelvinzeichen - dann schwaerzte nur eine Seite.
        String[] zeilen = {
            ANNA + "/msg Bob \u017fBCD-EFGH-JKLM-NPQR",
            ANNA + "/msg Bob \u212aBCD-EFGH-JKLM-NPQR",
            ANNA + "/gut\u017fchein x",
        };
        for (String zeile : zeilen) {
            assertEquals(zeile, Befehlszeile.schwaerze(zeile), zeile);
        }
    }

    @Test
    @DisplayName("7 - Regel 2 nimmt die Vereinigung der Fenster, nicht von links")
    void vereinigungDerFenster() {
        // Gutachten g1, Fund 2: "AnnaBert ABCD-EFGH" hat schon die Form eines Codes, und
        // von links ohne Ueberlappung genommen blieben bis zu zwoelf Codezeichen stehen.
        assertEquals(ANNA + "/msg ****",
                Befehlszeile.schwaerze(ANNA + "/msg AnnaBert ABCD-EFGH-JKLM-NPQR"));
        assertEquals(ANNA + "/msg ****",
                Befehlszeile.schwaerze(ANNA + "/msg ThePaperKart ABCD-EFGH-JKLM-NPQR"));
        // Zwei Codes, durch ein Leerzeichen getrennt, sind EIN Zug.
        assertEquals(ANNA + "/msg Bob ****.",
                Befehlszeile.schwaerze(ANNA + "/msg Bob ABCD-EFGH-JKLM-NPQR"
                        + " WXYZ-2345-6789-ABCD."));
        // Eine UUID bleibt, ein Code daneben nicht.
        assertEquals(ANNA + "/msg 2345abcd-6789-abcd-ef23-456789abcdef ****",
                Befehlszeile.schwaerze(ANNA + "/msg 2345abcd-6789-abcd-ef23-456789abcdef"
                        + " ABCDEFGHJKLMNPQR"));
    }

    @Test
    @DisplayName("8 - getrennt wird nur mit Leerzeichen und Strich")
    void nurLeerzeichenUndStrich() {
        // Entscheidung des Betreibers vom 01.12.2026: dieselben zwei Zeichen, die
        // Gutscheincode.normalisiere herausnimmt. Jedes andere Zeichen dazwischen - Punkt,
        // Schraegstrich, Komma, Doppelpunkt, spitze Klammer - macht keinen Code.
        int geschwaerzt = 0;
        for (char trenner = ' '; trenner < 127; trenner++) {
            String code = String.join(String.valueOf(trenner), "ABCD", "EFGH", "JKLM", "NPQR");
            String zeile = ANNA + "/msg Bob " + code;
            boolean erwartet = trenner == ' ' || trenner == '-';
            assertEquals(erwartet, !zeile.equals(Befehlszeile.schwaerze(zeile)),
                    "Trenner '" + trenner + "'");
            assertEquals(erwartet, Befehlszeile.enthaeltCode(code), "Trenner '" + trenner + "'");
            if (erwartet) {
                geschwaerzt++;
            }
        }
        assertEquals(2, geschwaerzt);
        // Bis zu DREI dieser Zeichen zwischen zwei Gruppen, nicht vier.
        assertTrue(Befehlszeile.enthaeltCode("ABCD - EFGH JKLM-NPQR"));
        assertFalse(Befehlszeile.enthaeltCode("ABCD -- EFGH JKLM-NPQR"));
    }

    @Test
    @DisplayName("9 - enthaeltCode: dieselbe Rechnung wie Regel 2, mit der UUID-Ausnahme")
    void enthaeltCode() {
        for (String text : new String[] {"ABCD-EFGH-JKLM-NPQR",
                "mein code: abcd efgh jklm npqr!", "<Anna> ABCD-EFGH-JKLM-NPQR",
                "Anna 2345abcd-6789-abcd-ef23-456789abcdef ABCDEFGHJKLMNPQR",
                // Der angenommene Preis: vier Woerter aus je vier Codezeichen.
                "ganz egal auch wenn"}) {
            assertTrue(Befehlszeile.enthaeltCode(text), text);
        }
        for (String text : new String[] {
                "UUID of player Anna is 2345abcd-6789-abcd-ef23-456789abcdef",
                "ganz egal, auch wenn du willst", "ganz kurz: wann kann ich kommen",
                "java.base/java.lang.Thread", "ABCD.EFGH.JKLM.NPQR", "ABCD-EFGH-JKLM",
                "ABCD-EFGH-JKLM-NPQRS", "", null}) {
            assertFalse(Befehlszeile.enthaeltCode(text), String.valueOf(text));
        }
        // Dieselbe Rechnung wie die Schwaerzung: Was enthaeltCode meldet, nimmt Regel 2
        // aus einer Befehlszeile, und umgekehrt - an zufaelligen Zeilen ohne Marke.
        String vorspann = ANNA + "/x ";
        Random zufall = new Random(20261201L);
        int treffer = 0;
        for (int i = 0; i < 3000; i++) {
            String text = zufallszeile(zufall, false);
            boolean geschwaerzt = !(vorspann + text).equals(Befehlszeile.schwaerze(vorspann + text));
            assertEquals(geschwaerzt, Befehlszeile.enthaeltCode(text), text);
            if (geschwaerzt) {
                treffer++;
            }
        }
        assertTrue(treffer >= 100, "die Probe muss Codes auch TREFFEN: " + treffer);
    }

    @Test
    @DisplayName("10 - idempotent auch fuer zufaellige Zeilen")
    void idempotentZufaellig() {
        // Wortgleich mit test_idempotent_auch_fuer_zufaellige_zeilen im Manager, mit den
        // Stuecken einer Befehlszeile: Mit der Vereinigung der Fenster ist die Frage neu,
        // ob ein zweiter Durchgang aus dem Rest neben "****" ein neues Fenster macht.
        Random zufall = new Random(20261129L);
        int geprueft = 0;
        int geschwaerzt = 0;
        for (int i = 0; i < 4000; i++) {
            String zeile = zufallszeile(zufall, true);
            String einmal = Befehlszeile.schwaerze(zeile);
            assertEquals(einmal, Befehlszeile.schwaerze(einmal), zeile);
            geprueft++;
            if (!einmal.equals(zeile)) {
                geschwaerzt++;
            }
        }
        assertEquals(4000, geprueft);
        assertTrue(geschwaerzt >= 100, "die Probe muss Regel 2 auch TREFFEN: " + geschwaerzt);
    }

    private static final String[] STUECKE = {"ABCD", "efgh", "2345", "WXYZ", "-", " ", ".",
        "  ", "\t", "x", "I", "O", "0", "1", "****", "/msg Bob ", ":", "_", "AnnaBert ",
        "2345abcd-6789-abcd-ef23-456789abcdef", "<Anna> ", "gutschein", "/"};

    private static final String[] MARKEN = {"issued server command: ",
        "ISSUED SERVER COMMAND:", "issued server command: /gutschein ",
        "issued server command: /freimarken:gutschein"};

    /** Eine Zeile aus Stuecken; mit {@code marke} steht irgendwo eine Befehlsmarke darin. */
    private static String zufallszeile(Random zufall, boolean marke) {
        StringBuilder zeile = new StringBuilder();
        int stuecke = 1 + zufall.nextInt(14);
        int markeBei = marke ? zufall.nextInt(stuecke) : -1;
        for (int i = 0; i < stuecke; i++) {
            if (i == markeBei) {
                zeile.append(MARKEN[zufall.nextInt(MARKEN.length)]);
            }
            zeile.append(STUECKE[zufall.nextInt(STUECKE.length)]);
        }
        return zeile.toString();
    }
}
