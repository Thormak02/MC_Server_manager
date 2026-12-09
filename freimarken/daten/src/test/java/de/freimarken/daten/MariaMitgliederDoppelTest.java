package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Welcher Fehler bei {@code MariaMitglieder.setze} ein ZWEITER gleichzeitiger Befehl ist
 * [08.12.2026, C2] - ohne Datenbank, darum auch in der Bahn gemessen. Dass das erneute
 * Lesen dann GLEICH meldet, haelt der Vertrag (Speicher) und im Merge die Maria-Probe.
 */
class MariaMitgliederDoppelTest {

    @Test
    @DisplayName("C2: Integritaetsfehler (23) oder Verklemmung (40001) heisst erneut lesen")
    void doppelterSchluessel() {
        assertTrue(MariaMitglieder.istZeitgleicherZweiter(
                new SQLIntegrityConstraintViolationException("Duplicate entry")));
        assertTrue(MariaMitglieder.istZeitgleicherZweiter(
                new SQLException("Duplicate entry", "23000", 1062)));
        assertTrue(MariaMitglieder.istZeitgleicherZweiter(
                new SQLException("Deadlock found", "40001", 1213)));
        assertFalse(MariaMitglieder.istZeitgleicherZweiter(
                new SQLException("Verbindung weg", "08S01")));
        assertFalse(MariaMitglieder.istZeitgleicherZweiter(
                new SQLException("Zeitueberschreitung", "40000")));
        assertFalse(MariaMitglieder.istZeitgleicherZweiter(new SQLException("ohne Zustand")));
    }
}
