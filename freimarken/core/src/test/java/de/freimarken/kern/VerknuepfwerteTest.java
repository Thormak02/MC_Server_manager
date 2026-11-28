package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Einstellungen von {@code /verknuepfen} - Frist und Adresse. */
@DisplayName("Die Verknuepfwerte")
class VerknuepfwerteTest {

    @Test
    @DisplayName("1 - die Vorgabe: zehn Minuten und die Adresse aus Plan 12b.6")
    void vorgabe() {
        assertEquals(10, Verknuepfwerte.VORGABE.fristMinuten());
        assertEquals("https://die-freimarken.mc.friedrich-dietrich.de/verknuepfen",
                Verknuepfwerte.VORGABE.adresse());
        assertTrue(Verknuepfwerte.VORGABE.ungereimtheiten().isEmpty(),
                "die Vorgabe selbst ist unauffaellig: "
                        + Verknuepfwerte.VORGABE.ungereimtheiten());
        assertEquals(Verknuepfwerte.VORGABE, Wirtschaftswerte.VORGABE.verknuepfung(),
                "und sie steht im Gesamtsatz");
    }

    @Test
    @DisplayName("2 - die Frist an ihren Grenzen, in beiden Richtungen")
    void fristGrenzen() {
        assertEquals(1, Verknuepfwerte.VORGABE.mitFrist(1).fristMinuten());
        assertEquals(60, Verknuepfwerte.VORGABE.mitFrist(60).fristMinuten());
        assertThrows(IllegalArgumentException.class, () -> Verknuepfwerte.VORGABE.mitFrist(0));
        assertThrows(IllegalArgumentException.class,
                () -> Verknuepfwerte.VORGABE.mitFrist(61));
        assertFalse(Verknuepfwerte.brauchbareFrist(-1L));
        // Als long geprueft: die unteren 32 Bit dieser Zahl waeren 10.
        assertFalse(Verknuepfwerte.brauchbareFrist(4_294_967_306L));
    }

    @Test
    @DisplayName("3 - eine Adresse braucht http(s) und keinen Leerraum")
    void adresse() {
        assertTrue(Verknuepfwerte.brauchbareAdresse("https://a.test/verknuepfen"));
        for (String falsch : new String[] {"", "die-freimarken.de", "ftp://a.test",
                "https://a .test", "https://", "https://a.test/" + "x".repeat(200)}) {
            assertFalse(Verknuepfwerte.brauchbareAdresse(falsch), falsch);
        }
        assertFalse(Verknuepfwerte.brauchbareAdresse(null));
        assertThrows(IllegalArgumentException.class,
                () -> Verknuepfwerte.VORGABE.mitAdresse("keine adresse"));
    }

    @Test
    @DisplayName("4 - eine lange Frist und eine Adresse ohne https stehen im Bericht")
    void ungereimtheiten() {
        List<String> lang = Verknuepfwerte.VORGABE.mitFrist(45).ungereimtheiten();
        assertEquals(1, lang.size(), lang.toString());
        assertTrue(lang.get(0).startsWith(Verknuepfwerte.PFAD_FRIST), lang.get(0));

        List<String> offen = Verknuepfwerte.VORGABE.mitAdresse("http://a.test/v")
                .ungereimtheiten();
        assertEquals(1, offen.size(), offen.toString());
        assertTrue(offen.get(0).startsWith(Verknuepfwerte.PFAD_ADRESSE), offen.get(0));
        assertEquals(List.of(), Verknuepfwerte.VORGABE.mitFrist(30).ungereimtheiten(),
                "dreissig Minuten sind noch unauffaellig - die Grenze ist echt groesser");
    }

    @Test
    @DisplayName("5 - ein Neuladen nennt Frist UND Adresse, wenn sie sich aendern")
    void neuladenNenntBeide() {
        // DIE NEULADEZEILE (Tafel 31cw haelt, dass es sie gibt; hier steht, dass sie
        // das Richtige sagt). Ohne sie wechselte der Wert stumm, und /freimarken
        // neuladen sagte "nichts geaendert".
        var stand = new Wirtschaftsstand(Wirtschaftswerte.VORGABE);

        var uebernahme = stand.uebernimm(Wirtschaftswerte.VORGABE.mitVerknuepfung(
                Verknuepfwerte.VORGABE.mitFrist(5).mitAdresse("https://neu.test/v")));

        assertEquals(List.of(Verknuepfwerte.PFAD_FRIST + ": 10 -> 5",
                        Verknuepfwerte.PFAD_ADRESSE + ": \"" + Verknuepfwerte.VORGABE_ADRESSE
                                + "\" -> \"https://neu.test/v\""),
                uebernahme.geaendert());
        assertEquals(5, stand.werte().verknuepfung().fristMinuten(),
                "und der neue Wert GILT danach");
    }

    @Test
    @DisplayName("6 - ohne Verknuepfwerte gibt es keinen Gesamtsatz")
    void ohneWerteKeinSatz() {
        assertThrows(IllegalArgumentException.class,
                () -> Wirtschaftswerte.VORGABE.mitVerknuepfung(null));
    }
}
