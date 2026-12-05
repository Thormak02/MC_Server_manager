package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was jede Fundablage einhalten muss - egal ob im Speicher oder in MariaDB.
 *
 * <p>Gleiche Bauart wie {@link RundgangVertrag}. Die tragende Zusage ist "dieselbe Stelle
 * zweimal ist NICHT neu": An dieser Antwort haengt, ob gebucht wird - eine Ablage, die
 * immer {@code true} gibt, zahlte jeden Klick.
 */
public abstract class FundVertrag {

    /** Ein fester Zeitpunkt - eine Ablage hat keine eigene Uhr. */
    protected static final Instant MITTAGS = Instant.parse("2026-12-05T12:00:00Z");

    protected static final Instant SPAETER = MITTAGS.plusSeconds(3600L);

    protected static final String BRUNNENEI = "brunnenei";

    protected static final String KIRCHTURM = "kirchturm";

    /** Eine frische, leere Ablage. */
    protected abstract Fundablage ablage();

    @Test
    @DisplayName("Ein unbekannter Spieler hat nichts gefunden - und das ist kein Fehler")
    void unbekannterHatNichts() {
        assertEquals(Set.of(), ablage().gefunden(UUID.randomUUID()));
    }

    @Test
    @DisplayName("Ein Fund steht danach drin - und merke sagt, dass er neu war")
    void fundStehtDrin() {
        Fundablage ablage = ablage();
        UUID anna = UUID.randomUUID();

        assertTrue(ablage.merke(anna, BRUNNENEI, MITTAGS), "der erste Fund ist neu");

        assertEquals(Set.of(BRUNNENEI), ablage.gefunden(anna));
    }

    @Test
    @DisplayName("Dieselbe Stelle zweimal ist NICHT neu - der Riegel gegen die zweite Belohnung")
    void zweimalDieselbe() {
        Fundablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        ablage.merke(anna, BRUNNENEI, MITTAGS);

        assertFalse(ablage.merke(anna, BRUNNENEI, SPAETER),
                "ein zweiter Klick auf dieselbe Stelle ist nichts Neues - sonst zahlte er");
        assertEquals(Set.of(BRUNNENEI), ablage.gefunden(anna));
    }

    @Test
    @DisplayName("Funde sind je Spieler getrennt")
    void jeSpieler() {
        Fundablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        ablage.merke(anna, BRUNNENEI, MITTAGS);

        assertTrue(ablage.merke(bert, BRUNNENEI, MITTAGS),
                "was Anna gefunden hat, hat Bert noch nicht");
        assertTrue(ablage.merke(anna, KIRCHTURM, MITTAGS));
        assertEquals(Set.of(BRUNNENEI, KIRCHTURM), ablage.gefunden(anna));
        assertEquals(Set.of(BRUNNENEI), ablage.gefunden(bert));
    }

    @Test
    @DisplayName("Die Marke fuer alle gefunden ist eine Zeile wie jede andere")
    void markeAlleGefunden() {
        Fundablage ablage = ablage();
        UUID anna = UUID.randomUUID();

        assertTrue(ablage.merke(anna, Fundablage.ALLE_GEFUNDEN, MITTAGS));
        assertFalse(ablage.merke(anna, Fundablage.ALLE_GEFUNDEN, SPAETER),
                "alle gefunden zahlt einmal");
        assertEquals(Set.of(Fundablage.ALLE_GEFUNDEN), ablage.gefunden(anna));
    }

    @Test
    @DisplayName("Zuruecksetzen nimmt alle Zeilen des Spielers, die Marke eingeschlossen")
    void vergissNimmtAlles() {
        Fundablage ablage = ablage();
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        ablage.merke(anna, BRUNNENEI, MITTAGS);
        ablage.merke(anna, KIRCHTURM, MITTAGS);
        ablage.merke(anna, Fundablage.ALLE_GEFUNDEN, MITTAGS);
        ablage.merke(bert, BRUNNENEI, MITTAGS);

        assertEquals(3, ablage.vergiss(anna));

        assertEquals(Set.of(), ablage.gefunden(anna));
        assertEquals(Set.of(BRUNNENEI), ablage.gefunden(bert), "Bert bleibt unberuehrt");
        assertTrue(ablage.merke(anna, BRUNNENEI, SPAETER),
                "nach dem Zuruecksetzen ist ein Fund wieder neu");
        assertEquals(0, ablage.vergiss(UUID.randomUUID()),
                "wer nichts hat, verliert nichts - und es ist kein Fehler");
    }

    @Test
    @DisplayName("Der Name wird klein abgelegt")
    void nameKlein() {
        Fundablage ablage = ablage();
        UUID anna = UUID.randomUUID();

        assertTrue(ablage.merke(anna, " BrunnenEi ", MITTAGS));

        assertEquals(Set.of(BRUNNENEI), ablage.gefunden(anna));
        assertFalse(ablage.merke(anna, BRUNNENEI, SPAETER));
    }

    @Test
    @DisplayName("Ohne Spieler, Stelle oder Zeitpunkt wirft merke - und ein zu langer Name auch")
    void pflichten() {
        Fundablage ablage = ablage();
        UUID anna = UUID.randomUUID();

        assertThrows(IllegalArgumentException.class,
                () -> ablage.merke(null, BRUNNENEI, MITTAGS));
        assertThrows(IllegalArgumentException.class,
                () -> ablage.merke(anna, " ", MITTAGS));
        assertThrows(IllegalArgumentException.class,
                () -> ablage.merke(anna, BRUNNENEI, null));
        assertThrows(IllegalArgumentException.class,
                () -> ablage.merke(anna, "a".repeat(Fundstelle.HOECHSTE_SCHLUESSELLAENGE + 1),
                        MITTAGS));
        assertThrows(IllegalArgumentException.class, () -> ablage.gefunden(null));
        assertThrows(IllegalArgumentException.class, () -> ablage.vergiss(null));
        assertEquals(Set.of(), ablage.gefunden(anna), "eine abgewiesene Zeile steht nicht da");
    }
}
