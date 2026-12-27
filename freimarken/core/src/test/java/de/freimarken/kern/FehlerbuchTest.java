package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Die Regeln von /bugreport")
class FehlerbuchTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-4000-8000-0000000000a1");
    private static final Instant MITTAGS = Instant.parse("2026-12-27T12:00:00Z");

    private final SpeicherFehlerberichte ablage = new SpeicherFehlerberichte();
    private Meldewerte werte = new Meldewerte(false, 60L, 1, 10, 2);
    private final Fehlerbuch buch = new Fehlerbuch(ablage, () -> werte);

    private Fehlerbuch.Entscheid melde(String text, long sekunde) {
        return buch.melde(ANNA, text, "altfurt", 1, 2, 3, "", MITTAGS.plusSeconds(sekunde));
    }

    @Test
    @DisplayName("Abklingzeit mit Restsekunden, dann die Hoechstzahl offener Berichte")
    void bremsen() {
        // Der Schalter von /melden steht hier auf aus und gilt fuer /bugreport nicht.
        assertEquals(Fehlerbuch.Bescheid.ANGELEGT, melde("Der Shop klemmt", 0).bescheid());
        assertEquals(new Fehlerbuch.Entscheid(Fehlerbuch.Bescheid.ABKLINGZEIT, null, 1L),
                melde("Der Shop klemmt", 59));
        assertEquals(Fehlerbuch.Bescheid.ANGELEGT, melde("Das Tor klemmt", 60).bescheid());
        assertEquals(new Fehlerbuch.Entscheid(Fehlerbuch.Bescheid.ZU_VIELE_OFFENE, null, 2L),
                melde("Der Zaun klemmt", 200));
        ablage.setze(1L, ANNA, Fehlerstand.BEHOBEN, "", false, MITTAGS);
        assertEquals(Fehlerbuch.Bescheid.ANGELEGT, melde("Der Zaun klemmt", 200).bescheid());
        // Eine verstellte Uhr verlangt die volle Zeit, nie mehr.
        assertEquals(60L, melde("Der Zaun klemmt", -5_000).zahl());
        werte = null;
        assertEquals(Fehlerbuch.Bescheid.ANGELEGT, melde("Der Zaun klemmt", 900).bescheid());
    }

    @Test
    @DisplayName("Zu kurz, zu lang oder nur Leerzeichen wird nicht angelegt")
    void text() {
        for (String text : new String[] {"kaputt", " ".repeat(20), "x".repeat(257), null}) {
            assertEquals(Fehlerbuch.Bescheid.TEXT_UNBRAUCHBAR, melde(text, 0).bescheid(), text);
        }
        assertEquals(Fehlerbuch.Bescheid.ANGELEGT, melde("x".repeat(256), 0).bescheid());
    }

    @Test
    @DisplayName("Die Nutzlast: hin und zurueck, alles andere ist eine Klage ohne Inhalt")
    void nutzlast() {
        FehlerNutzlast heil = new FehlerNutzlast(Fehlerstand.BEHOBEN, "Sch\u00f6n gemeldet");
        assertEquals(heil, FehlerNutzlast.lies(heil.schreibe()));
        // So schreibt sie der Manager (tests/test_fehlerberichte.py haelt dieselbe Zeile).
        assertEquals("QkVIT0JFTgpTY2jDtm4gZ2VtZWxkZXQ", heil.schreibe());
        for (String kaputt : new String[] {"BEHOBEN", "GEHEIM\nx", "BEHOBEN\na\nb",
                "OFFEN\n" + "x".repeat(257)}) {
            String roh = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(kaputt.getBytes(StandardCharsets.UTF_8));
            String klage = assertThrows(IllegalArgumentException.class,
                    () -> FehlerNutzlast.lies(roh)).getMessage();
            assertEquals(-1, klage.indexOf("GEHEIM"), klage);
        }
        assertThrows(IllegalArgumentException.class, () -> FehlerNutzlast.lies(null));
    }
}
