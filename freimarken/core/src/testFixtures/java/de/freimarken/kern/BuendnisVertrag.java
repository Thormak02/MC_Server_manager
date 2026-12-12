package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Vertrag jeder Buendnisablage [A39] - Speicher und MariaDB. */
public abstract class BuendnisVertrag {

    public static final Instant JETZT = Instant.parse("2026-12-11T10:15:30.123Z");
    static final UUID A = new UUID(0L, 0xA1L);
    static final UUID B = new UUID(0L, 0xB1L);
    static final UUID C = new UUID(0L, 0xC1L);
    static final UUID BUND = new UUID(0L, 0xB0B0L);
    static final UUID ANDERER = new UUID(0L, 0xB0B1L);

    protected abstract Buendnisablage ablage();

    private static Buendnisablage.Mitglied m(UUID stadt, UUID bund, boolean fuehrt,
                                             Instant seit) {
        return new Buendnisablage.Mitglied(stadt, bund, "Hanse", fuehrt, 0L, seit);
    }

    @Test
    @DisplayName("39a-1 Buendnisablage: leer, eintragen, lesen mit Millisekunden")
    void eintragenLesen() {
        Buendnisablage a = ablage();
        assertEquals(List.of(), a.alle());
        assertEquals(Optional.empty(), a.vonStadt(A));
        Buendnisablage.Mitglied eins = m(A, BUND, true, JETZT);
        a.trageEin(eins);
        assertEquals(Optional.of(eins), a.vonStadt(A));
        assertEquals(List.of(eins), a.mitglieder(BUND));
        assertEquals(List.of(), a.mitglieder(ANDERER));
    }

    @Test
    @DisplayName("39a-2 Buendnisablage: eine Stadt hoechstens in einem Buendnis - auch nicht"
            + " im anderen")
    void einBuendnisJeStadt() {
        Buendnisablage a = ablage();
        a.trageEin(m(A, BUND, true, JETZT));
        assertThrows(IllegalStateException.class,
                () -> a.trageEin(m(A, ANDERER, true, JETZT)));
        assertEquals(BUND, a.vonStadt(A).orElseThrow().buendnis());
    }

    @Test
    @DisplayName("39a-3 Buendnisablage: Mitglieder aelteste zuerst, Name und Fuehrung je"
            + " Buendnis, das andere bleibt")
    void ordnungNameFuehrung() {
        Buendnisablage a = ablage();
        a.trageEin(m(B, BUND, false, JETZT.plusSeconds(5)));
        a.trageEin(m(A, BUND, true, JETZT));
        a.trageEin(new Buendnisablage.Mitglied(C, ANDERER, "Bund", true, 0L, JETZT));
        assertEquals(List.of(A, B), a.mitglieder(BUND).stream()
                .map(Buendnisablage.Mitglied::stadt).toList());
        a.benenne(BUND, "Neue Hanse");
        a.setzeFuehrung(BUND, B);
        assertEquals("Neue Hanse", a.vonStadt(A).orElseThrow().name());
        assertEquals("Neue Hanse", a.vonStadt(B).orElseThrow().name());
        assertFalse(a.vonStadt(A).orElseThrow().fuehrt());
        assertTrue(a.vonStadt(B).orElseThrow().fuehrt());
        assertEquals("Bund", a.vonStadt(C).orElseThrow().name());
        assertTrue(a.vonStadt(C).orElseThrow().fuehrt());
    }

    @Test
    @DisplayName("39a-4 Buendnisablage: austragen genau einer, einzahlen zaehlt hoch")
    void austragenEinzahlen() {
        Buendnisablage a = ablage();
        a.trageEin(m(A, BUND, true, JETZT));
        a.trageEin(m(B, BUND, false, JETZT.plusSeconds(1)));
        a.zahleEin(A, 300L);
        a.zahleEin(A, 45L);
        assertEquals(345L, a.vonStadt(A).orElseThrow().eingezahlt());
        assertEquals(0L, a.vonStadt(B).orElseThrow().eingezahlt());
        assertTrue(a.trageAus(A));
        assertFalse(a.trageAus(A));
        assertEquals(List.of(B), a.mitglieder(BUND).stream()
                .map(Buendnisablage.Mitglied::stadt).toList());
        assertThrows(IllegalStateException.class, () -> a.zahleEin(A, 1L));
    }

    @Test
    @DisplayName("42j-2 Einladungen: anlegen, ersetzen, Millisekunden, loeschen je Ziel, je"
            + " Buendnis, einzeln und abgelaufen (bis <= jetzt)")
    void einladungen() {
        Buendnisablage a = ablage();
        assertEquals(List.of(), a.einladungen());
        Buendnisablage.Einladung ab = new Buendnisablage.Einladung(A, BUND, B, C, JETZT);
        Buendnisablage.Einladung aa = new Buendnisablage.Einladung(A, ANDERER, B, C,
                JETZT.plusMillis(1));
        Buendnisablage.Einladung bb = new Buendnisablage.Einladung(B, BUND, A, C,
                JETZT.plusMillis(2));
        a.ladeEin(bb);
        a.ladeEin(ab);
        a.ladeEin(aa);
        assertEquals(List.of(ab, aa, bb), a.einladungen());
        // Ersetzen: dasselbe Ziel und Buendnis, neue Frist.
        Buendnisablage.Einladung neu = new Buendnisablage.Einladung(A, BUND, C, B,
                JETZT.plusSeconds(60));
        a.ladeEin(neu);
        assertEquals(List.of(neu, aa, bb), a.einladungen());
        // Abgelaufen: bis <= jetzt - die Grenze genau getroffen.
        assertEquals(1, a.loescheAbgelaufene(JETZT.plusMillis(1)));
        assertEquals(List.of(neu, bb), a.einladungen());
        assertTrue(a.loescheEinladung(B, BUND));
        assertFalse(a.loescheEinladung(B, BUND));
        a.ladeEin(bb);
        a.loescheEinladungenAn(A);
        assertEquals(List.of(bb), a.einladungen());
        a.ladeEin(aa);
        a.loescheEinladungenVon(BUND);
        assertEquals(List.of(aa), a.einladungen());
    }
}
