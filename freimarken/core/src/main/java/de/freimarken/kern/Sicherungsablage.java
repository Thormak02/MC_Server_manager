package de.freimarken.kern;

import java.util.List;
import java.util.UUID;

/**
 * Die Ablage der Hochwald-Sicherungen [13.12.2026, V45] - Tabelle
 * {@code hochwald_sicherung} (Schema 123).
 *
 * <p>Drei Fragen und nicht mehr: Das {@link Hochwaldbuch} haelt alle Sicherungen im
 * Speicher und fragt die Ablage nur beim Start, beim Kauf und beim Aufgeben. Die Wache
 * laeuft bei jedem Blockereignis - eine Datenbankfrage dort waere bei einem Ausfall
 * eine gesperrte Welt.
 */
public interface Sicherungsablage {

    /** Alle Sicherungen - beim Start einmal gelesen. */
    List<Sicherung> alle();

    /**
     * Legt eine Sicherung an.
     *
     * @throws IllegalStateException wenn das Feld schon vergeben ist (eindeutiger
     *                               Schluessel)
     */
    Sicherung anlegen(String welt, int zelleX, int zelleZ, UUID eigentuemer, long preis);

    /**
     * Entfernt eine Sicherung - NUR wenn sie diesem Eigentuemer gehoert. Die Nummer
     * allein reicht nicht: Sie kommt nach einem Neustart wieder.
     *
     * @return ob eine Zeile entfernt wurde
     */
    boolean entfernen(long id, UUID eigentuemer);
}
