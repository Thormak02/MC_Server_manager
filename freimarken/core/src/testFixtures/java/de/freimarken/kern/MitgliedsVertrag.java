package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Vertrag der Mitgliedsablage [08.12.2026, Teil 8 M1] - dieselben Proben fuer
 * {@link SpeicherMitglieder} (core) und {@code MariaMitglieder} (daten).
 */
public abstract class MitgliedsVertrag {

    protected static final UUID ANNA = UUID.fromString(
            "11111111-2222-3333-4444-555555555555");
    protected static final UUID BERT = UUID.fromString(
            "66666666-7777-8888-9999-000000000000");
    protected static final String STIFTER = "freimarken.mitgliedsstufe.stifter";
    protected static final Instant JETZT = Instant.parse("2026-12-08T12:00:00Z");
    protected static final Instant IN_30_TAGEN = Instant.parse("2027-01-07T12:00:00Z");
    protected static final Instant IN_10_TAGEN = Instant.parse("2026-12-18T12:00:00Z");

    /** Die Ablage unter Probe - je Probe frisch oder geleert. */
    protected abstract Mitgliedsablage ablage();

    protected static Mitgliedsbeleg beleg(String nummer, UUID wer, Instant bis) {
        return new Mitgliedsbeleg(nummer, STIFTER, wer, bis, JETZT);
    }

    @Test
    @DisplayName("Neuer Beleg schreibt das Recht mit genau dem gesendeten Ende")
    public void neu() {
        Mitgliedsablage ablage = ablage();
        assertEquals(Mitgliedsablage.Ergebnis.NEU, ablage.setze(beleg("FM-AAAA2222", ANNA,
                IN_30_TAGEN)));
        assertEquals(List.of(new Mitgliedsrecht(ANNA, STIFTER, IN_30_TAGEN, "FM-AAAA2222",
                JETZT)), ablage.gueltige(ANNA, JETZT));
        assertEquals(List.of(), ablage.alle(BERT));
    }

    @Test
    @DisplayName("Derselbe Beleg mit gleichem Ende: GLEICH, nichts geaendert")
    public void gleich() {
        Mitgliedsablage ablage = ablage();
        ablage.setze(beleg("FM-AAAA2222", ANNA, IN_30_TAGEN));
        var vorher = ablage.alle(ANNA);
        assertEquals(Mitgliedsablage.Ergebnis.GLEICH, ablage.setze(new Mitgliedsbeleg(
                "FM-AAAA2222", STIFTER, ANNA, IN_30_TAGEN, IN_10_TAGEN)));
        // Auch der Zeitpunkt bleibt der erste: kein Schreiben.
        assertEquals(vorher, ablage.alle(ANNA));
    }

    @Test
    @DisplayName("Derselbe Beleg mit anderem Ende oder Spieler: ABWEICHEND, nichts geaendert")
    public void abweichend() {
        Mitgliedsablage ablage = ablage();
        ablage.setze(beleg("FM-AAAA2222", ANNA, IN_30_TAGEN));
        var vorher = ablage.alle(ANNA);
        assertEquals(Mitgliedsablage.Ergebnis.ABWEICHEND,
                ablage.setze(beleg("FM-AAAA2222", ANNA, IN_10_TAGEN)));
        assertEquals(Mitgliedsablage.Ergebnis.ABWEICHEND,
                ablage.setze(beleg("FM-AAAA2222", BERT, IN_30_TAGEN)));
        assertEquals(vorher, ablage.alle(ANNA));
        assertEquals(List.of(), ablage.alle(BERT));
    }

    @Test
    @DisplayName("Zweiter Beleg fuer denselben Knoten setzt das Ende auch KLEINER (kein max)")
    public void keinMaximum() {
        Mitgliedsablage ablage = ablage();
        ablage.setze(beleg("FM-AAAA2222", ANNA, IN_30_TAGEN));
        assertEquals(Mitgliedsablage.Ergebnis.NEU,
                ablage.setze(beleg("FM-AAAA2222-R", ANNA, IN_10_TAGEN)));
        assertEquals(IN_10_TAGEN, ablage.alle(ANNA).get(0).bis());
        assertEquals("FM-AAAA2222-R", ablage.alle(ANNA).get(0).beleg());
        assertEquals(1, ablage.alle(ANNA).size());
    }

    @Test
    @DisplayName("Ende in der Vergangenheit: gueltige() leer, die Zeile bleibt")
    public void vergangen() {
        Mitgliedsablage ablage = ablage();
        ablage.setze(beleg("FM-AAAA2222", ANNA, IN_30_TAGEN));
        ablage.setze(beleg("FM-AAAA2222-R", ANNA, JETZT));
        assertEquals(List.of(), ablage.gueltige(ANNA, JETZT));
        assertEquals(1, ablage.alle(ANNA).size());
        assertEquals(1, ablage.gueltige(ANNA, JETZT.minusSeconds(1)).size());
    }

    @Test
    @DisplayName("Belegform und Kennung streng")
    public void formen() {
        Mitgliedsablage ablage = ablage();
        assertTrue(Mitgliedsablage.istBeleg("FM-AAAA2222-R"));
        assertTrue(Mitgliedsablage.istBeleg("123456789012345678901234"));
        assertFalse(Mitgliedsablage.istBeleg("1234567890123456789012345"));
        assertFalse(Mitgliedsablage.istBeleg(""));
        assertFalse(Mitgliedsablage.istBeleg("FM_1"));
        assertFalse(Mitgliedsablage.istBeleg("FM 1"));
        assertEquals(ANNA, Mitgliedsablage.kennung(ANNA.toString()));
        assertNull(Mitgliedsablage.kennung("1-2-3-4-5"));
        assertNull(Mitgliedsablage.kennung("111111112222333344445555555555555555"));
        assertThrows(IllegalArgumentException.class, () -> ablage.setze(
                new Mitgliedsbeleg("FM 1", STIFTER, ANNA, JETZT, JETZT)));
        assertThrows(IllegalArgumentException.class, () -> ablage.setze(
                new Mitgliedsbeleg("FM-1", "x".repeat(97), ANNA, JETZT, JETZT)));
    }
}
