package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Nutzlast von {@code freimarken ki-antwort} [R56 Bahn J56, Entwurf 10.3]: Base64URL ohne
 * Auffuellung, drei Felder, Grenzen - und Klagen, die den Inhalt nie nennen.
 */
@DisplayName("Nutzlast der Auskunft (Bahn J56)")
class KiNutzlastBahnJ56Test {

    private static String b64(String text) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String b64(byte[] roh) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(roh);
    }

    @Test
    @DisplayName("56j-n1 Hin und zurueck: beantwortet mit Seite, Umlaut und Zeichen jenseits"
            + " von UTF-16")
    void hinUndZurueck() {
        String antwort = "Gr\u00fc\u00dfe \ud83d\ude00 - mit /parzelle nehmen.";
        KiNutzlast n = new KiNutzlast(KiZustand.BEANTWORTET, "grundstuecke", antwort);
        String kodiert = n.schreibe();
        assertTrue(KiNutzlast.ZEICHEN.matcher(kodiert).matches(), kodiert);
        assertEquals(n, KiNutzlast.lies(kodiert));
        // Leere Felder am Ende gehen nicht verloren.
        assertEquals(new KiNutzlast(KiZustand.FREMD, "", ""),
                KiNutzlast.lies(b64("fremd\n\n")));
        assertEquals(new KiNutzlast(KiZustand.TAGESGRENZE, "regeln", ""),
                KiNutzlast.lies(b64("tagesgrenze\nregeln\n")));
    }

    @Test
    @DisplayName("56j-n2 Alle neun Zustaende des Managers gehen durch, offen und verfallen nie")
    void zustaende() {
        int vomManager = 0;
        for (KiZustand z : KiZustand.values()) {
            String text = z.wort() + "\n\n" + (z == KiZustand.BEANTWORTET ? "ja" : "");
            if (z.vomManager()) {
                assertEquals(z, KiNutzlast.lies(b64(text)).zustand());
                vomManager++;
            } else {
                assertThrows(IllegalArgumentException.class, () -> KiNutzlast.lies(b64(text)));
            }
        }
        assertEquals(9, vomManager);
        assertThrows(IllegalArgumentException.class,
                () -> KiNutzlast.lies(b64("erfunden\n\n")));
    }

    @Test
    @DisplayName("56j-n3 Grenzen: 2000 Zeichen Nutzlast, 350 Codepunkte Antwort, Seite"
            + " [a-z0-9-]{1,64}")
    void grenzen() {
        String gerade = "a".repeat(350);
        assertEquals(gerade, KiNutzlast.lies(b64("beantwortet\n\n" + gerade)).antwort());
        assertThrows(IllegalArgumentException.class,
                () -> KiNutzlast.lies(b64("beantwortet\n\n" + "a".repeat(351))));
        // 350 Zeichen ausserhalb von UTF-16 sind 700 char - und doch erlaubt.
        String breit = "\ud83d\ude00".repeat(350);
        assertEquals(breit, KiNutzlast.lies(b64("beantwortet\n\n" + breit)).antwort());
        assertThrows(IllegalArgumentException.class,
                () -> KiNutzlast.lies(b64("beantwortet\n\n" + breit + "a")));
        // Die Nutzlast selbst: 2000 Zeichen gehen bis zum Dekodieren, 2001 nicht.
        String lang = "A".repeat(KiNutzlast.HOECHSTENS_NUTZLAST + 1);
        IllegalArgumentException zuLang = assertThrows(IllegalArgumentException.class,
                () -> KiNutzlast.lies(lang));
        assertFalse(zuLang.getMessage().contains("AAAA"));
        assertEquals("a-1", KiNutzlast.lies(b64("fremd\na-1\n")).seite());
        assertEquals("x".repeat(64), KiNutzlast.lies(b64("fremd\n" + "x".repeat(64) + "\n"))
                .seite());
        for (String seite : new String[] {"x".repeat(65), "Gross", "a b", "../x", "a_b"}) {
            assertThrows(IllegalArgumentException.class,
                    () -> KiNutzlast.lies(b64("beantwortet\n" + seite + "\nja")), seite);
        }
    }

    @Test
    @DisplayName("56j-n4 Kaputt: Auffuellung, fremde Zeichen, kein UTF-8, zwei Felder,"
            + " Antwort ausserhalb von beantwortet - die Klage nennt den Inhalt nicht")
    void kaputt() {
        String geheim = "GEHEIMERTEXT";
        String mitAuffuellung = Base64.getUrlEncoder()
                .encodeToString(("beantwortet\n\n" + geheim + "x").getBytes(
                        StandardCharsets.UTF_8));
        assertTrue(mitAuffuellung.endsWith("="), mitAuffuellung);
        String[] kaputte = {
            "",
            mitAuffuellung,
            b64("beantwortet\n\n" + geheim).replace('-', '+') + "+/",
            b64("beantwortet\n\n" + geheim) + " x",
            b64(new byte[] {(byte) 0xC3, (byte) 0x28, '\n', '\n'}),
            b64("beantwortet\n" + geheim),
            b64("fremd\n\n" + geheim),
            b64("beantwortet\n\n"),
            b64("beantwortet\n\n   "),
            "A",
        };
        for (String nutzlast : kaputte) {
            IllegalArgumentException klage = assertThrows(IllegalArgumentException.class,
                    () -> KiNutzlast.lies(nutzlast), nutzlast);
            assertFalse(klage.getMessage().contains(geheim), klage.getMessage());
            assertFalse(klage.getMessage().contains(nutzlast.isEmpty() ? "\u0000" : nutzlast),
                    klage.getMessage());
        }
        assertThrows(IllegalArgumentException.class, () -> KiNutzlast.lies(null));
    }

    @Test
    @DisplayName("56j-n5 saeubere: Paragrafenzeichen und Steuerzeichen raus, spitze Klammern"
            + " bleiben woertlich")
    void saeubere() {
        assertEquals("Hallo Welt <red>rot</red> <click:run_command:/op x>klick</click>",
                KiNutzlast.saeubere("\u00a7cHallo\nWelt\t<red>rot</red>\u0007"
                        + " <click:run_command:/op x>klick</click>\u00a7r"));
        assertEquals("links rechts", KiNutzlast.saeubere("links\u202e\u200b rechts"));
        assertEquals("", KiNutzlast.saeubere(null));
        assertEquals("a b", KiNutzlast.saeubere("  a \r\n\u2028 b  "));
    }
}
