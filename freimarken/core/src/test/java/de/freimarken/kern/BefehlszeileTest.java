package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Schwaerzung der Befehlszeile (Plan 12b.7, Reparatur R2).
 *
 * <p><b>Die Beispiele sind die gemeinsamen der Absprache</b> und stehen WORTGLEICH in den
 * Proben des Managers: Weicht eine Seite ab, ist eine der zwei Suiten rot.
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
        {ANNA + "/msg Bob ABCD.EFGH.JKLM.NPQR", ANNA + "/msg Bob ****"},
        {ANNA + "/gutschein", ANNA + "/gutschein"},
        {ANNA + "/restart", ANNA + "/restart"},
        {ANNA + "/geld", ANNA + "/geld"},
        {"[Server] ABCD-EFGH-JKLM-NPQR", "[Server] ABCD-EFGH-JKLM-NPQR"},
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
}
