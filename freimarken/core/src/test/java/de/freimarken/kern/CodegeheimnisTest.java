package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Das gemeinsame Geheimnis der Codes [S48] - HMAC-SHA256 statt SHA-256.
 *
 * <p><b>Die festen Werte sind eine Absprache mit zwei anderen Programmen.</b> Dasselbe
 * Testgeheimnis und dieselben Hashes stehen in {@code spielerseite/tests/test_verknuepfung.py}
 * (die Seite findet den Hash, den das Plugin ablegt) und in {@code tests/test_code_geheimnis.py}
 * (der Manager schickt den Gutscheinhash, den /gutschein findet). Gerechnet mit Pythons
 * {@code hmac.new(bytes.fromhex(TEST), code, sha256)}.
 */
@DisplayName("Das Codegeheimnis")
class CodegeheimnisTest {

    /** Das feste Testgeheimnis - 32 Byte, nur fuer Proben. */
    static final String TESTGEHEIMNIS =
            "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff";

    /** HMAC-SHA256(TESTGEHEIMNIS, "ABCD2345"). */
    static final String HMAC_ABCD2345 =
            "677ea3ef5eda5632820e0f54fd7b495b16054eff9d973139b449edccb48e18da";

    /** HMAC-SHA256(TESTGEHEIMNIS, "ABCDEFGHJKLMNPQR"). */
    static final String HMAC_GUTSCHEIN =
            "9cf698be3ccfc5b167671fac48c49ccaf3bdd1a8ab9fba350d27a8aeeaef22e5";

    /** sha256("ABCD2345") - die alte Form. */
    static final String SHA_ABCD2345 =
            "a00d76646eba91b057841554d5c8334f498dc592ed744bce404f21fe271cd36e";

    /** sha256("ABCDEFGHJKLMNPQR") - die alte Form des Gutscheins. */
    static final String SHA_GUTSCHEIN =
            "7cf629bb82226bfb6356859edb341b8f36a74d8997c4fe385dbef6dc85c5c4bb";

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000a001");
    private static final Instant MITTAGS = Instant.parse("2026-12-13T12:00:00Z");

    @Test
    @DisplayName("48s-1 - mit Geheimnis: der Verknuepfcode wird HMAC, wie die Seite ihn sucht")
    void verknuepfcodeMitGeheimnis() {
        Codegeheimnis g = Codegeheimnis.aus(TESTGEHEIMNIS);
        assertTrue(g.da());
        assertEquals(HMAC_ABCD2345, Verknuepfcode.hash("ABCD-2345", g));
        assertEquals(HMAC_ABCD2345, Verknuepfcode.hash("abcd 2345", g),
                "Strich, Leerzeichen und Kleinschreibung aendern den Hash nicht");
        assertEquals(SHA_ABCD2345, Verknuepfcode.hash("ABCD-2345"),
                "ohne Geheimnis bleibt es SHA-256");
        assertEquals(SHA_ABCD2345, Verknuepfcode.hash("ABCD-2345", Codegeheimnis.OHNE));
    }

    @Test
    @DisplayName("48s-2 - Gutschein: erst die HMAC-Form, dann die alte; ohne Geheimnis nur SHA-256")
    void gutscheinFormen() {
        Codegeheimnis g = Codegeheimnis.aus(TESTGEHEIMNIS);
        assertEquals(List.of(HMAC_GUTSCHEIN, SHA_GUTSCHEIN),
                Gutscheincode.formen("ABCD-EFGH-JKLM-NPQR", g));
        assertEquals(List.of(SHA_GUTSCHEIN),
                Gutscheincode.formen("ABCD-EFGH-JKLM-NPQR", Codegeheimnis.OHNE));
        assertEquals(SHA_GUTSCHEIN, Gutscheincode.hash("ABCD-EFGH-JKLM-NPQR"));
    }

    @Test
    @DisplayName("48s-3 - unbrauchbare Texte ergeben OHNE: zu kurz, ungerade, kein Hex, leer")
    void unbrauchbar() {
        assertSame(Codegeheimnis.OHNE, Codegeheimnis.aus(null));
        assertSame(Codegeheimnis.OHNE, Codegeheimnis.aus(""));
        assertSame(Codegeheimnis.OHNE, Codegeheimnis.aus(TESTGEHEIMNIS.substring(2)));
        assertSame(Codegeheimnis.OHNE, Codegeheimnis.aus(TESTGEHEIMNIS + "a"));
        assertSame(Codegeheimnis.OHNE, Codegeheimnis.aus(TESTGEHEIMNIS.replace('a', 'x')));
        assertTrue(Codegeheimnis.aus("  " + TESTGEHEIMNIS.toUpperCase() + "\n").da(),
                "Rand und Grossbuchstaben zaehlen nicht - wie bei Seite und Manager");
        assertEquals(HMAC_ABCD2345, Codegeheimnis.aus(TESTGEHEIMNIS.toUpperCase())
                .hash("ABCD2345"));
    }

    @Test
    @DisplayName("48s-4 - die Datei: fehlt sie, OHNE; sonst gelesen; der Wert steht in keinem Text")
    void datei(@TempDir Path ordner) throws IOException {
        Path datei = ordner.resolve(Codegeheimnis.DATEI);
        assertSame(Codegeheimnis.OHNE, Codegeheimnis.lies(datei));
        Files.writeString(datei, TESTGEHEIMNIS + "\n", StandardCharsets.UTF_8);
        Codegeheimnis g = Codegeheimnis.lies(datei);
        assertTrue(g.da());
        assertFalse(g.toString().contains("0011"), "der Wert darf in keinem Text stehen");
        assertEquals("code.geheimnis", Codegeheimnis.DATEI,
                "der Name ist eine Absprache mit dem Manager (code_geheimnis_service.DATEINAME)");
    }

    @Test
    @DisplayName("48s-5 - Ende-zu-Ende: das Plugin legt mit Geheimnis den HMAC ab, den die Seite sucht")
    void verknuepfungLegtHmacAb() {
        var ablage = new SpeicherVerknuepfungen();
        int[] folge = {8, 9, 10, 11, 0, 1, 2, 3};
        AtomicInteger i = new AtomicInteger();
        var regel = new Verknuepfung(ablage, () -> Verknuepfwerte.VORGABE,
                grenze -> folge[i.getAndIncrement() % folge.length],
                Codegeheimnis.aus(TESTGEHEIMNIS));

        Verknuepfung.Ausstellung aus = regel.stelleAus(ANNA, MITTAGS);

        assertEquals("ABCD2345", aus.code());
        assertEquals(HMAC_ABCD2345, ablage.vonSpieler(ANNA).orElseThrow().codeHash());
        assertTrue(ablage.zuHash(SHA_ABCD2345).isEmpty(),
                "mit Geheimnis steht die alte Form nicht mehr in der Ablage");
    }

    @Test
    @DisplayName("48s-6 - der Vergleich ist zeitkonstant und sagt nur gleich oder nicht")
    void gleich() {
        assertTrue(Codegeheimnis.gleich(HMAC_ABCD2345, HMAC_ABCD2345));
        assertFalse(Codegeheimnis.gleich(HMAC_ABCD2345, SHA_ABCD2345));
        assertFalse(Codegeheimnis.gleich(null, SHA_ABCD2345));
    }
}
