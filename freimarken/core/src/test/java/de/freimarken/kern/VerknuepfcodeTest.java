package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Form des Verknuepfungscodes - die Haelfte der Absprache mit der Spielerseite.
 *
 * <p><b>Die erwarteten Hashes sind NICHT aus {@link Verknuepfcode#hash} geholt</b>,
 * sondern mit einem anderen Werkzeug gerechnet (Pythons {@code hashlib.sha256}) und hier
 * abgeschrieben. Eine Probe, die ihre Erwartung aus der gepruefen Funktion holt, faengt
 * kein Vertauschen - und genau das waere hier der Fehler, der sich erst zeigt, wenn sich
 * niemand verknuepfen kann.
 */
@DisplayName("Der Verknuepfungscode")
class VerknuepfcodeTest {

    /** sha256("ABCD2345"), gerechnet mit hashlib - das Beispiel der Absprache. */
    private static final String HASH_ABCD2345 =
            "a00d76646eba91b057841554d5c8334f498dc592ed744bce404f21fe271cd36e";

    /** sha256("22222222") - der Code aus lauter erstem Zeichen. */
    private static final String HASH_22222222 =
            "33a7d3da476a32ac237b3f603a1be62fad00299e0d4b5a8db8d913104edec629";

    @Test
    @DisplayName("1 - das Beispiel der Absprache: ABCD-2345 ergibt sha256(ABCD2345)")
    void beispielDerAbsprache() {
        assertEquals(HASH_ABCD2345, Verknuepfcode.hash("ABCD-2345"));
        assertEquals(HASH_ABCD2345, Verknuepfcode.hash("ABCD2345"),
                "mit und ohne Strich derselbe Hash - der Strich ist nur Anzeige");
        assertEquals(HASH_ABCD2345, Verknuepfcode.hash("abcd 2345"),
                "klein und mit Leerzeichen getippt ergibt denselben Hash");
    }

    @Test
    @DisplayName("2 - das Alphabet hat 32 verschiedene Zeichen und keines zum Verwechseln")
    void alphabet() {
        String alphabet = Verknuepfcode.ALPHABET;
        assertEquals(32, alphabet.length());
        assertEquals(32, alphabet.chars().distinct().count(), "jedes Zeichen einmal");
        for (char weg : new char[] {'0', '1', 'O', 'I'}) {
            assertEquals(-1, alphabet.indexOf(weg), "das Zeichen " + weg
                    + " laesst sich verwechseln und gehoert nicht hinein");
        }
    }

    @Test
    @DisplayName("3 - ein fester Zufall ergibt einen bekannten Code")
    void festerZufall() {
        // Die Stellen 8, 9, 10, 11, 0, 1, 2, 3 im Alphabet sind A B C D 2 3 4 5.
        int[] folge = {8, 9, 10, 11, 0, 1, 2, 3};
        AtomicInteger i = new AtomicInteger();

        String code = Verknuepfcode.ziehe(grenze -> {
            assertEquals(32, grenze, "gefragt wird mit der Groesse des Alphabets");
            return folge[i.getAndIncrement()];
        });

        assertEquals("ABCD2345", code);
        assertEquals(8, i.get(), "genau acht Zuege");
        assertEquals("ABCD-2345", Verknuepfcode.anzeige(code));
        assertEquals(HASH_ABCD2345, Verknuepfcode.hash(code));
    }

    @Test
    @DisplayName("4 - die Grenzen des Alphabets: erstes und letztes Zeichen")
    void grenzenDesAlphabets() {
        assertEquals("22222222", Verknuepfcode.ziehe(grenze -> 0));
        assertEquals(HASH_22222222, Verknuepfcode.hash("2222-2222"));
        assertEquals("ZZZZZZZZ", Verknuepfcode.ziehe(grenze -> grenze - 1));
    }

    @Test
    @DisplayName("5 - ein Zufall ausserhalb der Grenze wird nicht stumm abgeschnitten")
    void zufallAusserhalbWirft() {
        // Ein Abschneiden (etwa mit %) machte einzelne Zeichen haeufiger als andere -
        // und ein ungleich verteilter Code ist leichter zu erraten.
        assertThrows(IllegalStateException.class, () -> Verknuepfcode.ziehe(g -> g));
        assertThrows(IllegalStateException.class, () -> Verknuepfcode.ziehe(g -> -1));
        assertThrows(IllegalArgumentException.class, () -> Verknuepfcode.ziehe(null));
    }

    @Test
    @DisplayName("6 - die Eingabe wird normalisiert, und Ungueltiges wird abgewiesen")
    void normalisieren() {
        assertEquals(Optional.of("ABCD2345"), Verknuepfcode.normalisiere(" ab-cd 23-45 "));
        // Abgewiesen, und zwar OHNE Umbiegen: Eine 0 wird nicht zum O und ein I nicht
        // zur 1 - die Seite biegt nicht um, und zwei Umbiegungen ergaeben zwei Hashes.
        for (String falsch : new String[] {"ABCD-234", "ABCD-23456", "ABCD-2340",
                "ABCD-234O", "ABCD-2341", "ABCD-234I", "ABCD_2345", "", "--------"}) {
            assertEquals(Optional.empty(), Verknuepfcode.normalisiere(falsch), falsch);
        }
        assertEquals(Optional.empty(), Verknuepfcode.normalisiere(null));
        assertThrows(IllegalArgumentException.class, () -> Verknuepfcode.hash("ABCD-234O"));
        assertThrows(IllegalArgumentException.class, () -> Verknuepfcode.anzeige("kurz"));
    }

    @Test
    @DisplayName("7 - ein Hash hat die Form, die die Tabelle traegt")
    void formDesHashes() {
        assertTrue(Verknuepfcode.istHash(HASH_ABCD2345));
        assertEquals(64, Verknuepfcode.hash("ABCD2345").length());
        assertFalse(Verknuepfcode.istHash(HASH_ABCD2345.toUpperCase(java.util.Locale.ROOT)),
                "Kleinbuchstaben - so steht es in der Absprache");
        assertFalse(Verknuepfcode.istHash("ABCD2345"), "ein Klartext ist kein Hash");
        assertFalse(Verknuepfcode.istHash(null));
    }

    @Test
    @DisplayName("8 - mit echtem Zufall kommen verschiedene Codes aus dem Alphabet")
    void echterZufall() {
        // Kein Beweis fuer Zufall - aber ein Zeuge dafuer, dass der Betriebsweg
        // (SecureRandom::nextInt) durch dieselbe Naht passt und nicht immer dasselbe
        // liefert.
        java.security.SecureRandom zufall = new java.security.SecureRandom();
        Set<String> gezogen = new HashSet<>();
        for (int n = 0; n < 50; n++) {
            String code = Verknuepfcode.ziehe(zufall::nextInt);
            assertTrue(Verknuepfcode.normalisiere(code).isPresent(), code);
            gezogen.add(code);
        }
        assertEquals(50, gezogen.size(), "fuenfzig Codes, fuenfzig verschiedene");
    }
}
