package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pruefer 28 [10.12.2026]: die EINE Regel "Text ist sichtbar brauchbar" in Klartext und die
 * Wege des Kerns, die sie fragen (Auftragsbuch: Dienst-Text, Warentext, Ablehnen- und
 * Entfernen-Grund; Melde-, Straf- und Gedenkbuch). Gegenproben: echter Text mit Akzenten,
 * Hangul, Braille, Emoji mit Variantenwaehler und Fueller neben Text bleibt erlaubt.
 */
@DisplayName("Klartext - sichtbar brauchbar (Pruefer 28)")
class KlartextSichtbarTest {

    private static final UUID GEBER = new UUID(0L, 0xA1L);
    private static final UUID NEHMER = new UUID(0L, 0xB1L);

    /** Fueller, Leerraum, kombinierende Zeichen und Variantenwaehler - je allein nichts. */
    private static final int[] UNSICHTBAR = {0x115F, 0x1160, 0x3164, 0xFFA0, 0x2800,
        0x00A0, 0x2007, 0x202F, 0x3000, 0x034F, 0x0301, 0x17B4, 0x17B5, 0x180B, 0x20DD,
        0xFE00, 0xFE0F, 0xE0100, 0xE01EF};

    private static String mal(int zeichen, int anzahl) {
        return new String(Character.toChars(zeichen)).repeat(anzahl);
    }

    private static List<String> nichtsSichtbares() {
        List<String> faelle = new ArrayList<>();
        for (int z : UNSICHTBAR) {
            faelle.add(mal(z, 1));
            faelle.add(mal(z, 3));
            faelle.add(" " + mal(z, 2) + " ");
        }
        faelle.add(mal(0x3164, 2) + mal(0x00A0, 2) + mal(0xFE0F, 1) + mal(0x0301, 1));
        return faelle;
    }

    /** Echter Text - darf nie abgewiesen werden. */
    private static List<String> echterText() {
        return List.of("Zaun streichen", "M\u00fchle 7", "Stra\u00dfe",
                "\ud55c\uad6d\uc5b4", "\u1100\u1161",
                "\u2803\u2817\u2801\u280a\u2807\u2807\u2811",
                "\u2764\ufe0f", "\ud83d\ude00\ufe0f Gruss", "e\u0301t\u0301e\u0301",
                "\u0e01\u0e34\u0e19", "Zaun" + mal(0x3164, 1), mal(0x3164, 30) + "Zaun",
                "Holz" + mal(0x2800, 2) + "Bau", "\u5e73", "7");
    }

    @Test
    @DisplayName("31uf-1 - die Regel: nur Fueller, geschuetzte Leerzeichen, kombinierende"
            + " Zeichen oder Variantenwaehler (allein, dreifach, mit Leerzeichen) zeigen nichts")
    void nichtsSichtbaresAbgewiesen() {
        List<String> faelle = nichtsSichtbares();
        assertEquals(UNSICHTBAR.length * 3 + 1, faelle.size(), "alle Faelle gebaut");
        for (String fall : faelle) {
            String wo = fall.codePoints().mapToObj(Integer::toHexString).toList().toString();
            assertFalse(Klartext.hatSichtbares(fall), wo);
            assertFalse(Klartext.sichtbarBrauchbar(fall), wo);
            assertFalse(Klartext.eingabeBrauchbar(fall, 1, 200), wo);
            // Freiwillig (kuerzestens 0): nur Leerraum gilt als leer, alles andere wird abgewiesen.
            boolean nurLeerraum = fall.codePoints().allMatch(
                    z -> Character.isSpaceChar(z) || Character.isWhitespace(z));
            assertEquals(nurLeerraum, Klartext.eingabeBrauchbar(fall, 0, 200), wo);
        }
        assertFalse(Klartext.sichtbarBrauchbar(null));
        assertFalse(Klartext.sichtbarBrauchbar(""));
    }

    @Test
    @DisplayName("31uf-2 - Gegenprobe: Umlaute, Hangul-Silben und -Jamo, Braille-Woerter,"
            + " Emoji mit Variantenwaehler, Akzente, Thai und Fueller neben Text bleiben erlaubt")
    void echterTextBleibt() {
        for (String text : echterText()) {
            String wo = text.codePoints().mapToObj(Integer::toHexString).toList().toString();
            assertTrue(Klartext.sichtbarBrauchbar(text), wo);
            assertTrue(Klartext.eingabeBrauchbar(text, 1, 200), wo);
        }
        assertTrue(Klartext.sichtbaresZeichen(0x2801), "Braille mit Punkt");
        assertTrue(Klartext.sichtbaresZeichen(0xAC00), "Hangul-Silbe");
        assertFalse(Klartext.sichtbaresZeichen(0x2800), "leeres Braillemuster");
    }

    @Test
    @DisplayName("31uf-3 - Umkehr- und Formatzeichen bleiben verboten, auch neben Text;"
            + " eingabeBrauchbar mit kuerzestens 0 laesst den leeren Text zu, Laenge und"
            + " Abschnittszeichen wie brauchbar")
    void umkehrUndGrenzen() {
        for (int z : new int[] {0x202E, 0x200F, 0x2066, 0x200B, 0x200D, 0x00AD}) {
            String t = "Holz" + mal(z, 1) + "tlaz";
            assertFalse(Klartext.sichtbarBrauchbar(t), Integer.toHexString(z));
            assertFalse(Klartext.eingabeBrauchbar(t, 0, 200), Integer.toHexString(z));
        }
        assertTrue(Klartext.eingabeBrauchbar("", 0, 200));
        assertTrue(Klartext.eingabeBrauchbar("   ", 0, 200));
        assertFalse(Klartext.eingabeBrauchbar("", 1, 200));
        assertFalse(Klartext.eingabeBrauchbar("abcd", 1, 3));
        assertFalse(Klartext.eingabeBrauchbar("a\u00a7cb", 1, 200));
        assertFalse(Klartext.eingabeBrauchbar("ab", 3, 200));
        assertTrue(Klartext.eingabeBrauchbar("abc", 3, 200));
    }

    private final AtomicReference<Instant> uhr =
            new AtomicReference<>(Instant.parse("2026-12-10T10:00:00Z"));
    private final SpeicherAuftraege ablage = new SpeicherAuftraege();
    private final Auftragsbuch buch = new Auftragsbuch(ablage, new SpeicherKasse(100_000L),
            new Treuhand(new SpeicherKasse(0L)), new Speicherzug(),
            () -> Auftragswerte.VORGABE, () -> 0, uhr::get);

    private Auftrag fertigerDienst() {
        Auftragsbuch.Ergebnis r = buch.einstellenDienst(GEBER, 1_000L, "Zaun streichen");
        assertEquals(Auftragsbuch.Bescheid.GUT, r.bescheid());
        long nr = r.auftrag().id();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(NEHMER, nr).bescheid());
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.fertigMelden(NEHMER, nr).bescheid());
        return ablage.hole(nr).orElseThrow();
    }

    @Test
    @DisplayName("31uf-4 - Auftragsbuch: Ablehnen-Grund und Entfernen-Grund aus drei NBSP oder"
            + " drei U+3164 werden abgewiesen (kein Streit, nichts entfernt); ein echter Grund geht")
    void grundeImBuch() {
        Auftrag a = fertigerDienst();
        for (String grund : List.of(mal(0x00A0, 3), mal(0x3164, 3), mal(0x0301, 4))) {
            assertEquals(Auftragsbuch.Bescheid.UNGUELTIG,
                    buch.ablehnen(GEBER, a.id(), grund).bescheid());
            assertEquals(Auftrag.Zustand.FERTIG, ablage.hole(a.id()).orElseThrow().zustand());
        }
        Auftragsbuch.Ergebnis w = buch.einstellenDienst(GEBER, 1_000L, "Heu wenden");
        long nr = w.auftrag().id();
        for (String grund : List.of(mal(0x00A0, 3), mal(0x3164, 3), mal(0xFE0F, 2))) {
            assertEquals(Auftragsbuch.Bescheid.UNGUELTIG, buch.entferne(null, nr, grund)
                    .bescheid());
            assertEquals(Auftrag.Zustand.OFFEN, ablage.hole(nr).orElseThrow().zustand());
        }
        // Gegenprobe: ein echter Grund (mit Fueller daneben) geht beide Wege.
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.ablehnen(GEBER, a.id(),
                "Fehlt" + mal(0x3164, 1) + " noch").bescheid());
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.entferne(null, nr, "Anstoessig")
                .bescheid());
    }

    @Test
    @DisplayName("31uf-5 - Auftragsbuch: Warentext mit Umkehrzeichen oder nur aus Fuellern wird"
            + " abgewiesen, leer und echter Text gehen; Dienst-Text nur aus kombinierenden"
            + " Zeichen oder Variantenwaehlern wird abgewiesen")
    void warenUndDienstText() {
        for (String text : List.of("Holz\u202etlaz", mal(0x3164, 1), mal(0x2800, 3),
                mal(0x0301, 2), mal(0xFE0F, 1))) {
            String wo = text.codePoints().mapToObj(Integer::toHexString).toList().toString();
            assertEquals(Auftragsbuch.Bescheid.UNGUELTIG,
                    buch.einstellen(GEBER, "wheat", 8, 1_000L, text).bescheid(), wo);
            assertFalse(Auftragsbuch.warenTextBrauchbar(text), wo);
        }
        for (String text : List.of(mal(0x034F, 1), mal(0xFE0F, 3), mal(0x17B4, 2),
                mal(0x180B, 1), mal(0xE0100, 2))) {
            String wo = text.codePoints().mapToObj(Integer::toHexString).toList().toString();
            assertEquals(Auftragsbuch.Bescheid.UNGUELTIG,
                    buch.einstellenDienst(GEBER, 1_000L, text).bescheid(), wo);
        }
        assertEquals(List.of(), buch.offene());
        assertTrue(Auftragsbuch.warenTextBrauchbar(""));
        assertTrue(Auftragsbuch.warenTextBrauchbar("Holz fuer" + mal(0x3164, 1) + " den Bau"));
        assertEquals(Auftragsbuch.Bescheid.GUT,
                buch.einstellen(GEBER, "wheat", 8, 1_000L, "").bescheid());
        assertEquals(Auftragsbuch.Bescheid.GUT,
                buch.einstellen(GEBER, "wheat", 8, 1_000L, "M\u00fchle \u2764\ufe0f").bescheid());
        assertEquals(Auftragsbuch.Bescheid.GUT,
                buch.einstellenDienst(GEBER, 1_000L, "\ud55c\uad6d " + mal(0xFE0F, 1))
                        .bescheid());
    }

    @Test
    @DisplayName("31uf-6 - Melde-, Straf- und Gedenkbuch fragen dieselbe Regel: Fuellgrund"
            + " abgewiesen, echter Grund erlaubt; eine Tafel nur aus Fuellzeilen ist leer")
    void andereBuecher() {
        String fuell = mal(0x3164, 6);
        String nbsp = mal(0x00A0, 6);
        String echt = "Griefing am Hafen";
        assertFalse(Meldebuch.brauchbarerGrund(fuell));
        assertFalse(Meldebuch.brauchbarerGrund(nbsp));
        assertFalse(Meldebuch.brauchbarerGrund("Griefing\u202e am Hafen"));
        assertTrue(Meldebuch.brauchbarerGrund(echt));
        assertFalse(Strafe.brauchbarerGrund(fuell));
        assertFalse(Strafe.brauchbarerGrund(nbsp));
        assertTrue(Strafe.brauchbarerGrund(echt));
        assertTrue(Gedenkbuch.pruefeText(mal(0x3164, 3) + "|" + mal(0x00A0, 2)).isEmpty());
        assertTrue(Gedenkbuch.pruefeText(mal(0x0301, 2)).isEmpty());
        assertTrue(Gedenkbuch.pruefeText("Friedrich|" + mal(0x3164, 1)).isPresent());
        assertTrue(Gedenkbuch.pruefeText("\ud55c\uad6d").isPresent());
    }
}
