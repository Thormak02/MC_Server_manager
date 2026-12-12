package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Vertrag der Adressablage [D40] - Speicher und MariaDB gleich. */
public abstract class AdressVertrag {

    public static final Instant JETZT = Instant.parse("2026-12-11T10:15:30.123Z");
    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
    private static final UUID C = UUID.fromString("00000000-0000-0000-0000-0000000000c3");
    private static final String H1 = "a".repeat(64);
    private static final String H2 = "b".repeat(64);

    protected abstract Adressablage ablage();

    @Test
    @DisplayName("40d-v1 Adressen: niemand geteilt - leer; das Konto selbst zaehlt nie")
    void leer() {
        Adressablage a = ablage();
        a.merke(H1, A, JETZT);
        assertEquals(List.of(), a.teilen(A));
        assertEquals(List.of(), a.teilen(B));
    }

    @Test
    @DisplayName("40d-v2 Adressen: geteilt ueber eine von zwei Adressen, je Konto einmal,"
            + " juengstes zuletzt, juengste zuerst, Millisekunden bleiben")
    void geteilt() {
        Adressablage a = ablage();
        a.merke(H1, A, JETZT);
        a.merke(H2, A, JETZT);
        a.merke(H1, B, JETZT.minusSeconds(60));
        a.merke(H2, B, JETZT.minusSeconds(10).plusMillis(7));
        a.merke(H2, C, JETZT.minusSeconds(3600));
        assertEquals(List.of(new Adressablage.Eintrag(B, JETZT.minusSeconds(10).plusMillis(7)),
                new Adressablage.Eintrag(C, JETZT.minusSeconds(3600))), a.teilen(A));
        assertEquals(List.of(new Adressablage.Eintrag(A, JETZT)), a.teilen(C).subList(0, 1));
    }

    @Test
    @DisplayName("40d-v3 Adressen: merke erneuert zuletzt, keine zweite Zeile")
    void erneuert() {
        Adressablage a = ablage();
        a.merke(H1, B, JETZT.minusSeconds(100));
        a.merke(H1, B, JETZT);
        a.merke(H1, A, JETZT);
        assertEquals(List.of(new Adressablage.Eintrag(B, JETZT)), a.teilen(A));
    }

    @Test
    @DisplayName("40d-v4 Adressen: raeumeAuf loescht nur aeltere, hoechstens so viele")
    void raeumtAuf() {
        Adressablage a = ablage();
        a.merke(H1, A, JETZT);
        a.merke(H1, B, JETZT.minusSeconds(100));
        a.merke(H1, C, JETZT.minusSeconds(200));
        assertEquals(1, a.raeumeAuf(JETZT.minusSeconds(50), 1));
        assertEquals(1, a.raeumeAuf(JETZT.minusSeconds(50), 5));
        assertEquals(0, a.raeumeAuf(JETZT.minusSeconds(50), 5));
        assertEquals(List.of(), a.teilen(A));
    }

    @Test
    @DisplayName("41d-v6 Adressen: frische erneuert nur einen vorhandenen Eintrag, legt"
            + " keinen neuen an")
    void frische() {
        Adressablage a = ablage();
        a.merke(H1, B, JETZT.minusSeconds(100));
        assertEquals(true, a.frische(H1, B, JETZT));
        assertEquals(false, a.frische(H2, B, JETZT));
        assertEquals(false, a.frische(H1, C, JETZT));
        a.merke(H1, A, JETZT);
        assertEquals(List.of(new Adressablage.Eintrag(B, JETZT)), a.teilen(A));
        assertEquals(List.of(), a.teilen(C));
        assertThrows(IllegalArgumentException.class, () -> a.frische("", B, JETZT));
    }

    @Test
    @DisplayName("40d-v5 Adressen: leerer oder zu langer Hash und fehlender Spieler werfen")
    void pruefe() {
        Adressablage a = ablage();
        assertThrows(IllegalArgumentException.class, () -> a.merke("", A, JETZT));
        assertThrows(IllegalArgumentException.class, () -> a.merke("x".repeat(65), A, JETZT));
        assertThrows(IllegalArgumentException.class, () -> a.merke(H1, null, JETZT));
    }
}
