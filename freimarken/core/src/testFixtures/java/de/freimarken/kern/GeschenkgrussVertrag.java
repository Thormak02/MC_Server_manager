package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was JEDE {@link Geschenkgrussablage} halten muss [24.12.2026] - SpeicherGeschenkgruesse und
 * MariaGeschenkgruesse erben diese Proben.
 */
public abstract class GeschenkgrussVertrag {

    public static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000128001");
    public static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-000000128002");
    private static final Instant T0 = Instant.parse("2026-12-24T10:00:00.123Z");

    /** Eine frische, leere Ablage. */
    protected abstract Geschenkgrussablage ablage();

    private static Geschenkgruss gruss(String bestellung, UUID spieler, String text,
                                       Instant am) {
        return new Geschenkgruss(bestellung, spieler,
                new GeschenkNutzlast(true, "55 Goldmark", "Bert", true, text), am);
    }

    private static List<String> nummern(List<Geschenkgruss> liste) {
        return liste.stream().map(Geschenkgruss::bestellung).toList();
    }

    @Test
    @DisplayName("128-v1 Hin und zurueck: alle Felder, volle Laenge, Zeichen jenseits von"
            + " UTF-16, Millisekunden")
    void hinUndZurueck() {
        Geschenkgrussablage a = ablage();
        String breit = "\ud83d\ude00";
        Geschenkgruss voll = new Geschenkgruss("FM-AAAAAAAA", ANNA, new GeschenkNutzlast(true,
                breit.repeat(80), breit.repeat(40), true, breit.repeat(200)), T0);
        Geschenkgruss leer = new Geschenkgruss("FM-BBBBBBBB", ANNA, new GeschenkNutzlast(false,
                "30 Tage F\u00f6rderer", "", false, ""), T0.plusMillis(1));
        assertTrue(a.lege(voll));
        assertTrue(a.lege(leer));
        assertEquals(List.of(voll, leer), a.ungelesen(ANNA));
        assertEquals(List.of(), a.ungelesen(BERT));
    }

    @Test
    @DisplayName("128-v2 Dieselbe Bestellung noch einmal aendert nichts - auch nicht, wenn sie"
            + " schon gelesen ist")
    void wiederholungFolgenlos() {
        Geschenkgrussablage a = ablage();
        Geschenkgruss erste = gruss("FM-AAAAAAAA", ANNA, "erste", T0);
        assertTrue(a.lege(erste));
        assertFalse(a.lege(erste));
        assertFalse(a.lege(gruss("FM-AAAAAAAA", BERT, "zweite", T0.plusSeconds(9))));
        assertEquals(List.of(erste), a.ungelesen(ANNA));
        assertEquals(List.of(), a.ungelesen(BERT));
        assertTrue(a.vermerkeGelesen("FM-AAAAAAAA", ANNA, T0.plusSeconds(10)));
        assertFalse(a.lege(erste));
        assertEquals(List.of(), a.ungelesen(ANNA), "gelesen bleibt gelesen");
    }

    @Test
    @DisplayName("128-v3 Aelteste zuerst, je Spieler; vermerkt wird nur die eigene und nur"
            + " einmal")
    void reihenfolgeUndVermerk() {
        Geschenkgrussablage a = ablage();
        a.lege(gruss("FM-CCCCCCCC", ANNA, "spaet", T0.plusSeconds(60)));
        a.lege(gruss("FM-DDDDDDDD", ANNA, "frueh", T0));
        a.lege(gruss("FM-AAAAAAAA", ANNA, "mitte", T0.plusSeconds(30)));
        a.lege(gruss("FM-BBBBBBBB", BERT, "fremd", T0));
        assertEquals(List.of("FM-DDDDDDDD", "FM-AAAAAAAA", "FM-CCCCCCCC"),
                nummern(a.ungelesen(ANNA)));
        assertFalse(a.vermerkeGelesen("FM-DDDDDDDD", BERT, T0), "nicht die eigene");
        assertFalse(a.vermerkeGelesen("FM-EEEEEEEE", ANNA, T0), "unbekannt");
        assertTrue(a.vermerkeGelesen("FM-DDDDDDDD", ANNA, T0.plusSeconds(90)));
        assertFalse(a.vermerkeGelesen("FM-DDDDDDDD", ANNA, T0.plusSeconds(91)));
        assertEquals(List.of("FM-AAAAAAAA", "FM-CCCCCCCC"), nummern(a.ungelesen(ANNA)));
    }

    @Test
    @DisplayName("128-v4 Aufraeumen: nur vor der Grenze GELESENE, hoechstens so viele wie"
            + " verlangt; Ungelesene bleiben")
    void aufraeumen() {
        Geschenkgrussablage a = ablage();
        Instant grenze = T0.plus(Duration.ofDays(200));
        for (String nr : List.of("FM-AAAAAAAA", "FM-BBBBBBBB", "FM-CCCCCCCC")) {
            a.lege(gruss(nr, ANNA, "alt", T0));
            a.vermerkeGelesen(nr, ANNA, T0.plusSeconds(5));
        }
        a.lege(gruss("FM-DDDDDDDD", ANNA, "spaet gelesen", T0));
        a.vermerkeGelesen("FM-DDDDDDDD", ANNA, grenze);
        a.lege(gruss("FM-EEEEEEEE", ANNA, "nie gelesen", T0));
        assertEquals(0, a.raeumeAuf(grenze, 0));
        assertEquals(2, a.raeumeAuf(grenze, 2));
        assertEquals(1, a.raeumeAuf(grenze, 100));
        assertEquals(0, a.raeumeAuf(grenze, 100));
        assertEquals(List.of("FM-EEEEEEEE"), nummern(a.ungelesen(ANNA)));
        assertFalse(a.lege(gruss("FM-DDDDDDDD", ANNA, "x", T0)), "genau an der Grenze bleibt");
        assertTrue(a.lege(gruss("FM-AAAAAAAA", ANNA, "x", T0)), "die Zeile ist weg");
    }
}
