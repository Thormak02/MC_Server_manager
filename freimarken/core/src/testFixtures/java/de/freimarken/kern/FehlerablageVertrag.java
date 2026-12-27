package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Was jede {@link Fehlerablage} haelt - im Arbeitsspeicher und in MariaDB. */
public abstract class FehlerablageVertrag {

    private static final UUID ANNA = UUID.fromString("00000000-0000-4000-8000-0000000000a1");
    private static final UUID BERT = UUID.fromString("00000000-0000-4000-8000-0000000000b2");
    private static final Instant MITTAGS = Instant.parse("2026-12-27T12:00:00Z");

    protected abstract Fehlerablage ablage();

    private Fehlerbericht lege(UUID wer, String text, int minute) {
        return ablage().lege(wer, text, "Altfurt", 1, -60, -3, "Freimarken 1, Modus survival",
                MITTAGS.plusSeconds(60L * minute));
    }

    @Test
    @DisplayName("Ein neuer Bericht ist offen, vollstaendig und keine Neuigkeit")
    void neuerBericht() {
        Fehlerbericht neu = lege(ANNA, "Der Shop nimmt kein Eisen", 0);

        assertTrue(neu.nummer() > 0L);
        assertEquals(List.of(neu), ablage().vonSpieler(ANNA, 5));
        assertEquals(new Fehlerbericht(neu.nummer(), ANNA, "Der Shop nimmt kein Eisen",
                "altfurt", 1, -60, -3, "Freimarken 1, Modus survival", MITTAGS,
                Fehlerstand.OFFEN, "", true), neu);
        assertEquals(List.of(), ablage().ungelesen(ANNA));
    }

    @Test
    @DisplayName("Zaehlen und letzte Zeit gelten je Spieler; Fertiges zaehlt nicht mehr")
    void zaehlen() {
        assertEquals(Optional.empty(), ablage().letzterVon(ANNA));
        Fehlerbericht erster = lege(ANNA, "Erster Fehler am Tor", 0);
        Fehlerbericht zweiter = lege(ANNA, "Zweiter Fehler am Tor", 5);
        lege(BERT, "Dritter Fehler am Tor", 9);

        assertEquals(2, ablage().offeneVon(ANNA));
        assertEquals(Optional.of(MITTAGS.plusSeconds(300L)), ablage().letzterVon(ANNA));
        assertEquals(List.of(zweiter), ablage().vonSpieler(ANNA, 1));
        ablage().setze(erster.nummer(), ANNA, Fehlerstand.IN_ARBEIT, "", true, MITTAGS);
        assertEquals(2, ablage().offeneVon(ANNA));
        ablage().setze(erster.nummer(), ANNA, Fehlerstand.BEHOBEN, "", false, MITTAGS);
        ablage().setze(zweiter.nummer(), ANNA, Fehlerstand.KEIN_FEHLER, "", false, MITTAGS);
        assertEquals(0, ablage().offeneVon(ANNA));
        assertEquals(1, ablage().offeneVon(BERT));
    }

    @Test
    @DisplayName("Setzen trifft nur den Bericht DIESES Spielers und ist wiederholbar")
    void setzen() {
        Fehlerbericht einer = lege(ANNA, "Fehler am Markt", 0);

        assertFalse(ablage().setze(einer.nummer(), BERT, Fehlerstand.BEHOBEN, "x", false,
                MITTAGS));
        assertEquals(Fehlerstand.OFFEN, ablage().vonSpieler(ANNA, 1).get(0).stand());
        for (int lauf = 0; lauf < 2; lauf++) {
            assertTrue(ablage().setze(einer.nummer(), ANNA, Fehlerstand.BEHOBEN,
                    "Danke, \u00e4 und \u20ac", false, MITTAGS), "Lauf " + lauf);
        }
        assertEquals("Danke, \u00e4 und \u20ac", ablage().vonSpieler(ANNA, 1).get(0).antwort());
    }

    @Test
    @DisplayName("Gelesen wird genau die gelesene Fassung - eine neuere bleibt ungelesen")
    void gelesen() {
        Fehlerbericht einer = lege(ANNA, "Fehler am Hafen", 0);
        ablage().setze(einer.nummer(), ANNA, Fehlerstand.IN_ARBEIT, "Wo genau?", false, MITTAGS);
        Fehlerbericht alt = ablage().ungelesen(ANNA).get(0);
        ablage().setze(einer.nummer(), ANNA, Fehlerstand.BEHOBEN, "Erledigt", false, MITTAGS);

        ablage().vermerkeGelesen(alt);
        Fehlerbericht neu = ablage().ungelesen(ANNA).get(0);
        assertEquals("Erledigt", neu.antwort());
        ablage().vermerkeGelesen(neu);
        assertEquals(List.of(), ablage().ungelesen(ANNA));
        assertEquals(Fehlerstand.BEHOBEN, ablage().vonSpieler(ANNA, 1).get(0).stand());
    }
}
