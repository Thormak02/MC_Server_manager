package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Form des Gutscheincodes - die Haelfte der Absprache mit dem Manager (Vertrag 10).
 *
 * <p><b>Die erwarteten Hashes sind NICHT aus {@link Gutscheincode#hash} geholt</b>,
 * sondern aus dem Vertrag abgeschrieben und dort mit Pythons {@code hashlib.sha256}
 * gerechnet. Dieselben zwei Beispiele stehen in den Proben des Managers - weicht eine
 * Seite ab, ist eine der zwei Suiten rot und nicht erst der erste verkaufte Gutschein
 * unbrauchbar.
 */
@DisplayName("Der Gutscheincode")
class GutscheincodeTest {

    /** sha256("ABCDEFGHJKLMNPQR") - das erste Beispiel der Absprache. */
    private static final String HASH_ABCD =
            "7cf629bb82226bfb6356859edb341b8f36a74d8997c4fe385dbef6dc85c5c4bb";

    /** sha256("23456789WXYZ2345") - das zweite. */
    private static final String HASH_2345 =
            "126082509f913e5891bce20838ad9d6d63f254ed236684f2a8df02e8a932eb5f";

    @Test
    @DisplayName("1 - das Beispiel der Absprache: mit Strichen und klein mit Leerzeichen derselbe Hash")
    void beispielDerAbsprache() {
        assertEquals(Optional.of("ABCDEFGHJKLMNPQR"),
                Gutscheincode.normalisiere("ABCD-EFGH-JKLM-NPQR"));
        assertEquals(Optional.of("ABCDEFGHJKLMNPQR"),
                Gutscheincode.normalisiere("abcd efgh jklm npqr"));
        assertEquals(HASH_ABCD, Gutscheincode.hash("ABCD-EFGH-JKLM-NPQR"));
        assertEquals(HASH_ABCD, Gutscheincode.hash("abcd efgh jklm npqr"));
        assertEquals(HASH_2345, Gutscheincode.hash("23456789WXYZ2345"));
    }

    @Test
    @DisplayName("2 - sechzehn Zeichen, nicht fuenfzehn und nicht siebzehn")
    void genauSechzehn() {
        assertEquals(16, Gutscheincode.LAENGE);
        assertEquals(Optional.empty(), Gutscheincode.normalisiere("ABCD-EFGH-JKLM-NPQ"));
        assertEquals(Optional.empty(),
                Gutscheincode.normalisiere("ABCD-EFGH-JKLM-NPQR-2"));
        // Ein Verknuepfungscode ist KEIN Gutschein: acht Zeichen.
        assertEquals(Optional.empty(), Gutscheincode.normalisiere("ABCD-2345"));
        assertEquals(Optional.empty(), Gutscheincode.normalisiere(""));
        assertEquals(Optional.empty(), Gutscheincode.normalisiere(null));
    }

    @Test
    @DisplayName("3 - ein Zeichen ausserhalb des Alphabets wird NICHT umgebogen")
    void nichtsUmbiegen() {
        // 0 statt O, 1 statt I: Der Manager biegt nichts um, also darf das Plugin es
        // auch nicht - sonst ergaeben zwei Seiten zwei Hashes.
        for (String falsch : new String[] {
                "ABCD-EFGH-JKLM-NPQ0", "ABCD-EFGH-JKLM-NPQO", "ABCD-EFGH-JKLM-NPQ1",
                "ABCD-EFGH-JKLM-NPQI", "ABCD_EFGH_JKLM_NPQR", "ABCD-EFGH-JKLM-NPQ\u00c4"}) {
            assertEquals(Optional.empty(), Gutscheincode.normalisiere(falsch), falsch);
        }
    }

    @Test
    @DisplayName("4 - ein ungueltiger Code wirft beim Hashen, und die Meldung nennt ihn nicht")
    void ungueltigWirftOhneKlartext() {
        // RUECKWAERTS getippt: Die Meldung nennt das Alphabet, und dort steht ABCD in
        // Folge - ein Code in Alphabetreihenfolge fiele hier faelschlich auf.
        IllegalArgumentException wurf = assertThrows(IllegalArgumentException.class,
                () -> Gutscheincode.hash("ZYXW-VUTS-RQPN-MLK0"));
        assertFalse(wurf.getMessage().contains("ZYXW"), wurf.getMessage());
        assertFalse(wurf.getMessage().contains("MLK"), wurf.getMessage());
    }

    @Test
    @DisplayName("5 - der Hash hat die Form, die die Tabelle traegt")
    void hashform() {
        assertTrue(Gutscheincode.istHash(HASH_ABCD));
        assertFalse(Gutscheincode.istHash(HASH_ABCD.toUpperCase(java.util.Locale.ROOT)),
                "hexadezimal KLEIN - so schreibt der Manager");
        assertFalse(Gutscheincode.istHash("ABCDEFGHJKLMNPQR"));
        assertFalse(Gutscheincode.istHash(null));
    }

    @Test
    @DisplayName("6 - angenommen wird nur, was die Schwaerzung im Protokoll erkennt")
    void nurWasDieSchwaerzungErkennt() {
        // BEIDE RICHTUNGEN, an einem Befehl, den Regel 1 NICHT deckt (der Vertipper
        // /gutscheine): Was angenommen wird, steht danach nicht mehr im Protokoll - und
        // was dort stehen bliebe, wird nicht angenommen.
        String vorspann = "Anna issued server command: /gutscheine ";
        for (String gut : new String[] {
                "ABCD-EFGH-JKLM-NPQR", "abcd efgh jklm npqr", "ABCDEFGH JKLMNPQR",
                "ABCD - EFGH - JKLM - NPQR", " ABCD-EFGH-JKLM-NPQR "}) {
            assertEquals(Optional.of("ABCDEFGHJKLMNPQR"), Gutscheincode.normalisiere(gut),
                    gut);
            String rest = Befehlszeile.schwaerze(vorspann + gut)
                    .substring(vorspann.length());
            assertEquals(gut.replace(gut.strip(), Befehlszeile.GESCHWAERZT), rest, gut);
        }
        // Jede dieser Formen nahm die Normalisierung frueher an: Ohne Striche und
        // Leerzeichen, gross geschrieben, sind es sechzehn Zeichen aus dem Alphabet.
        for (String schlecht : new String[] {
                "AB-CDEFGH-JKLMNPQR", "ABCD----EFGH-JKLM-NPQR", "A BCD EFGH JKLM NPQR",
                "ABCD-EFGH-JKLM-NP\u00df", "\u017fBCD-EFGH-JKLM-NPQR"}) {
            assertEquals(vorspann + schlecht, Befehlszeile.schwaerze(vorspann + schlecht),
                    "die Schwaerzung erkennt diese Form nicht - sonst prueft die Zeile"
                            + " darunter nichts: " + schlecht);
            assertEquals(Optional.empty(), Gutscheincode.normalisiere(schlecht),
                    "im Protokoll stuende dieser Code im Klartext: " + schlecht);
        }
    }

    /**
     * Das Muster von {@link Befehlszeile#CODEBLOCK} bis zum 01.12.2026 - ABGESCHRIEBEN und
     * nicht aus der geprueften Klasse geholt: Es ist die zweite, unabhaengige Quelle fuer
     * Probe 7.
     */
    private static final Pattern ALTER_CODEBLOCK = Pattern.compile(
            "(?i)(?<![0-9A-Z])[2-9A-HJ-NP-Z]{4}(?:[^0-9A-Z\\r\\n]{0,3}[2-9A-HJ-NP-Z]{4}){3}"
                    + "(?![0-9A-Z])");

    /** Die Normalisierung bis zum 01.12.2026, Zeile fuer Zeile abgeschrieben. */
    private static Optional<String> alteNormalisierung(String eingabe) {
        if (eingabe == null || !ALTER_CODEBLOCK.matcher(eingabe.strip()).matches()) {
            return Optional.empty();
        }
        String rein = eingabe.replace(" ", "").replace("-", "").toUpperCase(Locale.ROOT);
        if (rein.length() != Gutscheincode.LAENGE) {
            return Optional.empty();
        }
        for (int i = 0; i < rein.length(); i++) {
            if (Gutscheincode.ALPHABET.indexOf(rein.charAt(i)) < 0) {
                return Optional.empty();
            }
        }
        return Optional.of(rein);
    }

    @Test
    @DisplayName("7 - die engeren Trenner nehmen genau dieselben Eingaben an wie vorher")
    void engereTrennerGleicheEingaben() {
        // Seit dem 01.12.2026 trennen im Muster nur Leerzeichen und Strich. Die
        // Normalisierung nahm schon vorher nur diese zwei heraus: Jedes andere Zeichen
        // blieb stehen und scheiterte an den sechzehn Zeichen. Was vorher galt, gilt also
        // weiter - und was vorher an der Laenge scheiterte, scheitert jetzt am Muster.
        List<String> eingaben = new ArrayList<>();
        // Je Stelle meist eine Form, die gilt, und ab und zu eine, die nicht gilt - sonst
        // kaeme ein gueltiger Code unter zwanzigtausend kaum vor.
        String[][] gruppen = {{"ABCD", "efgh", "2345", "WXYZ", "NPQR"},
            {"ABC", "ABCDE", "AB0D", "abiO"}};
        String[][] trenner = {{"", " ", "-", "--", " - ", "---", "  -"},
            {"----", ".", "/", ",", ":", "_", "<", ">", "\t", ". ", " .", "-.", "\u00df",
                "\u2028", "\u00a0", "*"}};
        Random zufall = new Random(20261201L);
        for (int i = 0; i < 20000; i++) {
            StringBuilder eingabe = new StringBuilder();
            if (zufall.nextInt(8) == 0) {
                eingabe.append(stueck(zufall, trenner));
            }
            for (int g = 0; g < 4; g++) {
                if (g > 0) {
                    eingabe.append(stueck(zufall, trenner));
                }
                eingabe.append(stueck(zufall, gruppen));
            }
            if (zufall.nextInt(8) == 0) {
                eingabe.append(stueck(zufall, trenner));
            }
            eingaben.add(eingabe.toString());
        }
        int angenommen = 0;
        int anDerLaenge = 0;
        for (String eingabe : eingaben) {
            Optional<String> vorher = alteNormalisierung(eingabe);
            assertEquals(vorher, Gutscheincode.normalisiere(eingabe), eingabe);
            if (vorher.isPresent()) {
                angenommen++;
            } else if (ALTER_CODEBLOCK.matcher(eingabe.strip()).matches()) {
                // Das alte Muster liess sie durch, die Laenge nicht.
                anDerLaenge++;
            }
        }
        // Beide Faelle muessen auch VORKOMMEN, sonst prueft die Probe nichts.
        assertTrue(angenommen >= 500, "angenommen: " + angenommen);
        assertTrue(anDerLaenge >= 500, "an der Laenge gescheitert: " + anDerLaenge);
        // Die Faelle aus dem Gutachten einzeln: vorher an der Laenge, jetzt am Muster.
        for (String gescheitert : new String[] {"ABCD.EFGH.JKLM.NPQR", "ABCD/EFGH/JKLM/NPQR",
                "ABCD, EFGH, JKLM, NPQR", "ABCD:EFGH:JKLM:NPQR", "ABCD>EFGH>JKLM>NPQR"}) {
            assertTrue(ALTER_CODEBLOCK.matcher(gescheitert).matches(), gescheitert);
            assertFalse(Befehlszeile.CODEBLOCK.matcher(gescheitert).matches(), gescheitert);
            assertEquals(Optional.empty(), Gutscheincode.normalisiere(gescheitert),
                    gescheitert);
        }
        for (String gut : new String[] {"ABCD - EFGH - JKLM - NPQR", "abcd--efgh  jklm-npqr",
                "ABCDEFGHJKLMNPQR"}) {
            assertEquals(Optional.of("ABCDEFGHJKLMNPQR"), Gutscheincode.normalisiere(gut), gut);
        }
    }

    /** In vier von fuenf Faellen ein Stueck aus der ersten Liste, sonst aus der zweiten. */
    private static String stueck(Random zufall, String[][] listen) {
        String[] liste = listen[zufall.nextInt(5) < 4 ? 0 : 1];
        return liste[zufall.nextInt(liste.length)];
    }
}
