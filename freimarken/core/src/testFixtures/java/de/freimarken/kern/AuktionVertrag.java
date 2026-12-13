package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was JEDE {@link Auktionsablage} halten muss [12.12.2026, H44] - SpeicherAuktionen und
 * MariaAuktionen erben diese Proben.
 */
public abstract class AuktionVertrag {

    public static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000044001");
    public static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-000000044002");
    public static final UUID CARL = UUID.fromString("00000000-0000-0000-0000-000000044003");
    private static final Instant T0 = Instant.parse("2026-12-12T12:00:00.123Z");

    /** Eine frische, leere Ablage. */
    protected abstract Auktionsablage ablage();

    private static Auktion auktion(String kennung, UUID einsteller, int stunden) {
        return new Auktion(UUID.fromString(kennung), einsteller,
                new Abholgut("16x Diamant", "{\"id\":\"diamond\",\"count\":16}"), "diamond",
                100L, 500L, T0, T0.plusSeconds(3600L * stunden), null, 0L);
    }

    private static final String K1 = "00000000-0000-0000-0000-0000000441a1";
    private static final String K2 = "00000000-0000-0000-0000-0000000441a2";

    @Test
    @DisplayName("44h-v1 Auktion: lege und lies geben dieselbe Auktion, Kennung nur einmal")
    void legeUndLies() {
        Auktionsablage a = ablage();
        Auktion x = auktion(K1, ANNA, 24);
        assertTrue(a.lege(x));
        assertFalse(a.lege(x));
        assertEquals(x, a.lies(x.kennung()).orElseThrow());
        assertTrue(a.lies(UUID.fromString(K2)).isEmpty());
    }

    @Test
    @DisplayName("44h-v2 Auktion: setzeGebot nur auf den erwarteten Stand - zweimal derselbe"
            + " Stand gibt einmal true")
    void gebotBedingt() {
        Auktionsablage a = ablage();
        Auktion x = auktion(K1, ANNA, 24);
        a.lege(x);
        assertTrue(a.setzeGebot(x.kennung(), null, 0L, BERT, 100L));
        assertFalse(a.setzeGebot(x.kennung(), null, 0L, CARL, 120L));
        assertFalse(a.setzeGebot(x.kennung(), BERT, 99L, CARL, 120L));
        assertTrue(a.setzeGebot(x.kennung(), BERT, 100L, CARL, 120L));
        Auktion jetzt = a.lies(x.kennung()).orElseThrow();
        assertEquals(CARL, jetzt.bieter());
        assertEquals(120L, jetzt.gebot());
        assertEquals(List.of(jetzt), a.mitGebotVon(CARL));
        assertEquals(List.of(), a.mitGebotVon(BERT));
    }

    @Test
    @DisplayName("44h-v3 Auktion: entferne nur auf den erwarteten Stand, danach ist sie weg")
    void entferneBedingt() {
        Auktionsablage a = ablage();
        Auktion x = auktion(K1, ANNA, 24);
        a.lege(x);
        a.setzeGebot(x.kennung(), null, 0L, BERT, 100L);
        assertFalse(a.entferne(x.kennung(), null, 0L));
        assertTrue(a.entferne(x.kennung(), BERT, 100L));
        assertFalse(a.entferne(x.kennung(), BERT, 100L));
        assertTrue(a.lies(x.kennung()).isEmpty());
    }

    @Test
    @DisplayName("44h-v4 Auktion: faellig sind die abgelaufenen, das frueheste Ende zuerst,"
            + " mit Grenze")
    void faellig() {
        Auktionsablage a = ablage();
        Auktion lang = auktion(K1, ANNA, 48);
        Auktion kurz = auktion(K2, BERT, 12);
        a.lege(lang);
        a.lege(kurz);
        assertEquals(List.of(), a.faellig(T0.plusSeconds(3600L * 12 - 1), 10));
        assertEquals(List.of(kurz), a.faellig(T0.plusSeconds(3600L * 12), 10));
        assertEquals(List.of(kurz, lang), a.faellig(T0.plusSeconds(3600L * 48), 10));
        assertEquals(List.of(kurz), a.faellig(T0.plusSeconds(3600L * 48), 1));
        assertEquals(List.of(kurz, lang), a.alle());
        assertEquals(List.of(lang), a.vonEinsteller(ANNA));
    }

    @Test
    @DisplayName("44h-v5 Auktion: liesGesperrt sieht dasselbe wie lies - die stehende Zeile,"
            + " sonst nichts")
    void liesGesperrt() {
        Auktionsablage a = ablage();
        Auktion x = auktion(K1, ANNA, 24);
        assertTrue(a.liesGesperrt(x.kennung()).isEmpty());
        a.lege(x);
        assertEquals(x, a.liesGesperrt(x.kennung()).orElseThrow());
        assertTrue(a.liesGesperrt(UUID.fromString(K2)).isEmpty());
        assertTrue(a.liesGesperrt(null).isEmpty());
    }

    private static final String K3 = "00000000-0000-0000-0000-0000000441a3";

    @Test
    @DisplayName("44h-n-v6 Auktion: koepfe nur laufende, ohne Ware, gefiltert und seitenweise"
            + " in Listenreihe")
    void koepfe() {
        Auktionsablage a = ablage();
        Auktion lang = auktion(K1, ANNA, 48);
        Auktion kurz = auktion(K2, BERT, 12);
        Auktion mitte = auktion(K3, ANNA, 24);
        a.lege(lang);
        a.lege(kurz);
        a.lege(mitte);
        assertTrue(a.setzeGebot(mitte.kennung(), null, 0L, CARL, 150L));
        Instant jetzt = T0.plusSeconds(60L);
        assertEquals(List.of(Auktionskopf.von(kurz), Auktionskopf.von(mitte.mitGebot(CARL,
                150L)), Auktionskopf.von(lang)), a.koepfe(jetzt, null, null, 0, 10));
        assertEquals(List.of(Auktionskopf.von(mitte.mitGebot(CARL, 150L))),
                a.koepfe(jetzt, null, null, 1, 1));
        assertEquals(List.of(Auktionskopf.von(mitte.mitGebot(CARL, 150L)),
                Auktionskopf.von(lang)), a.koepfe(jetzt, ANNA, null, 0, 10));
        assertEquals(List.of(Auktionskopf.von(mitte.mitGebot(CARL, 150L))),
                a.koepfe(jetzt, null, CARL, 0, 10));
        assertEquals(List.of(), a.koepfe(jetzt, null, null, 0, 0));
        // Abgelaufen (ende == jetzt) steht in keiner Liste mehr - nur noch in faellig.
        assertEquals(List.of(Auktionskopf.von(mitte.mitGebot(CARL, 150L)),
                Auktionskopf.von(lang)), a.koepfe(T0.plusSeconds(3600L * 12), null, null, 0,
                10));
        assertEquals("16x Diamant", a.koepfe(jetzt, null, null, 0, 1).getFirst()
                .beschriftung());
    }
}
