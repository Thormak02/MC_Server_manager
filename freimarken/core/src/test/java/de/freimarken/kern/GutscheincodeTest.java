package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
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
}
