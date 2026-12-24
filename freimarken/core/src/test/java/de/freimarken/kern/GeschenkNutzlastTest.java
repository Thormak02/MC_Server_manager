package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Nutzlast von {@code freimarken geschenk} [24.12.2026] - Grenzen und Klagen. */
@DisplayName("Nutzlast der Geschenknachricht")
class GeschenkNutzlastTest {

    private static final String BREIT = "\ud83d\ude00";

    private static String b64(byte[] roh) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(roh);
    }

    private static String b64(String text) {
        return b64(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("128-n1 Hin und zurueck; ein von Hand gebauter Text des Managers wird gelesen")
    void hinUndZurueck() {
        GeschenkNutzlast n = new GeschenkNutzlast(true, "55 Goldmark", "J\u00f6rg", true,
                "Viel Spa\u00df " + BREIT);
        assertEquals(n, GeschenkNutzlast.lies(n.schreibe()));
        assertEquals(n, GeschenkNutzlast.lies(b64("1\n55 Goldmark\nJ\u00f6rg\n1\nViel Spa\u00df "
                + BREIT)));
        assertEquals(new GeschenkNutzlast(false, "55 Goldmark", "", false, ""),
                GeschenkNutzlast.lies(b64("0\n55 Goldmark\n\n0\n")));
        // Keine Zusatzregel: Ein Gast ohne Namen ist ein anonymes Geschenk.
        assertTrue(GeschenkNutzlast.lies(b64("1\nx\n\n1\n")).von().isEmpty());
    }

    @Test
    @DisplayName("128-n2 Grenzen in Codepunkten: 80, 40, 200 - auch mit den breitesten Zeichen"
            + " passt alles in 2000 Zeichen")
    void grenzen() {
        String voll = b64("1\n" + BREIT.repeat(80) + "\n" + BREIT.repeat(40) + "\n1\n"
                + BREIT.repeat(200));
        assertTrue(voll.length() <= KiNutzlast.HOECHSTENS_NUTZLAST, "" + voll.length());
        assertEquals(BREIT.repeat(200), GeschenkNutzlast.lies(voll).gruss());
        for (String zuLang : new String[] {
            "1\n" + "a".repeat(81) + "\nB\n0\n",
            "1\nx\n" + "a".repeat(41) + "\n0\n",
            "1\nx\nB\n0\n" + "a".repeat(201),
        }) {
            assertThrows(IllegalArgumentException.class,
                    () -> GeschenkNutzlast.lies(b64(zuLang)), zuLang);
        }
    }

    @Test
    @DisplayName("128-n3 Kaputt ist eine Klage, und sie nennt den Inhalt nie")
    void kaputt() {
        String geheim = "GEHEIMERTEXT";
        String[] kaputte = {
            "",
            b64("1\n" + geheim + "\nB\n0"),                    // vier Felder
            b64("1\n" + geheim + "\nB\n0\nZeile\nZeile"),      // sechs Felder
            b64("2\n" + geheim + "\nB\n0\n"),
            b64("1\n" + geheim + "\nB\n" + geheim + "\n"),
            b64("1\n" + geheim + "\nB\n\n"),
            b64("1\n\nB\n0\n" + geheim),                       // was leer
            b64("1\n \u202e\nB\n0\n" + geheim),                // was nur unsichtbar
            b64("1\n" + geheim + "\nB\n0\n") + "=",
            b64("1\n" + geheim + "\nB\n0\n") + " x",
            b64(new byte[] {'1', '\n', (byte) 0xC3, (byte) 0x28, '\n', '\n', '0', '\n'}),
            "A".repeat(KiNutzlast.HOECHSTENS_NUTZLAST + 1),
        };
        for (String nutzlast : kaputte) {
            IllegalArgumentException klage = assertThrows(IllegalArgumentException.class,
                    () -> GeschenkNutzlast.lies(nutzlast), nutzlast);
            assertFalse(klage.getMessage().contains(geheim), klage.getMessage());
            assertFalse(!nutzlast.isEmpty() && klage.getMessage().contains(nutzlast),
                    klage.getMessage());
        }
        assertThrows(IllegalArgumentException.class, () -> GeschenkNutzlast.lies(null));
    }
}
