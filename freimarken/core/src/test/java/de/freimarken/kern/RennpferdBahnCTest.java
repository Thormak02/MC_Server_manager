package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Rennen mit eigenem Pferd [C10, D5]: die eine Rechnung Pferdewerte.rennpferd. */
class RennpferdBahnCTest {

    private static final Instant JETZT = Instant.parse("2026-12-09T12:00:00Z");
    private static final UUID WER = new UUID(0L, 7L);
    private static final double GENAU = 1e-9;

    /** Ein Leihpferd mit eigenem Bonus - je Stufe 0.01, also stiege Stufe 5 auf +0.05. */
    private static final Rennwerte.Pferd LEIH = new Rennwerte.Pferd(0.225, 0.45, 20.0, 0.01,
            0.025);

    private static Pferdestand mitStufen(int tempo, int sprung, int leben) {
        Pferdestand stand = Pferdestand.neu(WER, "black", "white_dots", JETZT);
        for (int i = 0; i < tempo; i++) {
            stand = stand.mitStufe(Pferdestand.Eigenschaft.TEMPO, JETZT);
        }
        for (int i = 0; i < sprung; i++) {
            stand = stand.mitStufe(Pferdestand.Eigenschaft.SPRUNG, JETZT);
        }
        for (int i = 0; i < leben; i++) {
            stand = stand.mitStufe(Pferdestand.Eigenschaft.LEBEN, JETZT);
        }
        return stand;
    }

    @Test
    @DisplayName("31qh - der Bonus ist hart gedeckelt: Stufe 5 mit 0.01 je Stufe gibt 0.25,"
            + " nicht 0.275; ab Werk Stufe 5 ebenso 0.25, Stufe 2 gibt 0.235")
    void bonusGedeckelt() {
        Pferdewerte.Rennpferd fuenf = Pferdewerte.rennpferd(LEIH, mitStufen(5, 0, 0));
        assertEquals(0.25, fuenf.werte().tempo(), GENAU);
        assertEquals(5, fuenf.stufe());
        Pferdewerte.Rennpferd zwei = Pferdewerte.rennpferd(LEIH, mitStufen(2, 0, 0));
        assertEquals(0.245, zwei.werte().tempo(), GENAU);
        assertEquals(0.25, Pferdewerte.rennpferd(Rennwerte.Pferd.VORGABE, mitStufen(5, 0, 0))
                .werte().tempo(), GENAU);
        assertEquals(0.235, Pferdewerte.rennpferd(Rennwerte.Pferd.VORGABE, mitStufen(2, 0, 0))
                .werte().tempo(), GENAU);
        assertEquals(0.225, Rennwerte.Pferd.VORGABE.tempo(), GENAU);
        // 0 schaltet den Bonus ab.
        Rennwerte.Pferd ohne = new Rennwerte.Pferd(0.225, 0.45, 20.0, 0.0, 0.0);
        assertEquals(0.225, Pferdewerte.rennpferd(ohne, mitStufen(5, 0, 0)).werte().tempo(),
                GENAU);
    }

    @Test
    @DisplayName("31qi - Sprung und Leben sind IMMER die des Leihpferdes, Fell und Abzeichen"
            + " die des eigenen")
    void sprungUndLebenGeliehen() {
        Pferdewerte.Rennpferd p = Pferdewerte.rennpferd(LEIH, mitStufen(1, 5, 5));
        assertEquals(0.45, p.werte().sprung(), GENAU);
        assertEquals(20.0, p.werte().leben(), GENAU);
        assertEquals(0.235, p.werte().tempo(), GENAU);
        assertEquals("black", p.fell());
        assertEquals("white_dots", p.abzeichen());
    }

    @Test
    @DisplayName("31qj - kein oder ein verletztes Pferd: die Leihwerte, Stufe 0, kein Fell")
    void keinOderVerletzt() {
        Pferdewerte.Rennpferd kein = Pferdewerte.rennpferd(LEIH, null);
        assertEquals(LEIH, kein.werte());
        assertEquals(0, kein.stufe());
        assertNull(kein.fell());
        Pferdewerte.Rennpferd verletzt = Pferdewerte.rennpferd(LEIH,
                mitStufen(5, 0, 0).mitVerletzung(JETZT));
        assertEquals(LEIH, verletzt.werte());
        assertEquals(0, verletzt.stufe());
        assertNull(verletzt.abzeichen());
    }
}
