package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was JEDE {@link Fertigkeitsablage} halten muss [11.12.2026, C39] - SpeicherFertigkeiten
 * und MariaFertigkeiten erben diese Proben.
 */
public abstract class FertigkeitsVertrag {

    public static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000003901");
    public static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-000000003902");

    /** Eine frische, leere Ablage. */
    protected abstract Fertigkeitsablage ablage();

    @Test
    @DisplayName("39c-v1 Fertigkeiten: ein unbekannter Spieler hat keine Erfahrung")
    void unbekannt() {
        assertEquals(Map.of(), ablage().lies(ANNA));
    }

    @Test
    @DisplayName("39c-v2 Fertigkeiten: addiere zaehlt hinzu und ersetzt nie")
    void zaehltHinzu() {
        Fertigkeitsablage a = ablage();
        a.addiere(ANNA, "holzfaeller", 5L);
        a.addiere(ANNA, "holzfaeller", 7L);
        assertEquals(Map.of("holzfaeller", 12L), a.lies(ANNA));
    }

    @Test
    @DisplayName("39c-v3 Fertigkeiten: Spieler und Berufe sind getrennt")
    void getrennt() {
        Fertigkeitsablage a = ablage();
        a.addiere(ANNA, "holzfaeller", 3L);
        a.addiere(ANNA, "bergmann", 4L);
        a.addiere(BERT, "holzfaeller", 9L);
        assertEquals(Map.of("holzfaeller", 3L, "bergmann", 4L), a.lies(ANNA));
        assertEquals(Map.of("holzfaeller", 9L), a.lies(BERT));
    }

    @Test
    @DisplayName("39c-v4 Fertigkeiten: grosse Zahlen kommen ganz zurueck")
    void grosseZahl() {
        Fertigkeitsablage a = ablage();
        a.addiere(ANNA, "fischer", 5_000_000_000L);
        assertEquals(Map.of("fischer", 5_000_000_000L), a.lies(ANNA));
    }

    @Test
    @DisplayName("39c-v5 Fertigkeiten: 0, leerer und zu langer Beruf werden abgewiesen")
    void abgewiesen() {
        Fertigkeitsablage a = ablage();
        assertThrows(IllegalArgumentException.class, () -> a.addiere(ANNA, "bauer", 0L));
        assertThrows(IllegalArgumentException.class, () -> a.addiere(ANNA, " ", 1L));
        assertThrows(IllegalArgumentException.class,
                () -> a.addiere(ANNA, "x".repeat(33), 1L));
        assertThrows(IllegalArgumentException.class, () -> a.addiere(null, "bauer", 1L));
        assertEquals(Map.of(), a.lies(ANNA));
    }

    @Test
    @DisplayName("42j-n1 Fertigkeitskurve: ohne Zeile leer, die zweite ersetzt die erste ganz")
    void kurve() {
        Fertigkeitsablage a = ablage();
        assertEquals(Optional.empty(), a.liesKurve());
        a.schreibeKurve(new Fertigkeitsablage.Kurve(100, 50, 100));
        assertEquals(Optional.of(new Fertigkeitsablage.Kurve(100, 50, 100)), a.liesKurve());
        // Alle drei Werte anders: ein vertauschter oder stehengebliebener faellt auf.
        a.schreibeKurve(new Fertigkeitsablage.Kurve(7, 0, 1000));
        assertEquals(Optional.of(new Fertigkeitsablage.Kurve(7, 0, 1000)), a.liesKurve());
        assertEquals(Map.of(), a.lies(ANNA));
    }

    @Test
    @DisplayName("42j-n2 Fertigkeitskurve: Werte ausserhalb der Grenzen und null werden abgewiesen")
    void kurveAbgewiesen() {
        assertThrows(IllegalArgumentException.class, () -> new Fertigkeitsablage.Kurve(0, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new Fertigkeitsablage.Kurve(1, -1, 1));
        assertThrows(IllegalArgumentException.class, () -> new Fertigkeitsablage.Kurve(1, 1, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new Fertigkeitsablage.Kurve(1, 1, Fertigkeitswerte.HOECHSTE_STUFE + 1));
        Fertigkeitsablage a = ablage();
        assertThrows(IllegalArgumentException.class, () -> a.schreibeKurve(null));
        assertEquals(Optional.empty(), a.liesKurve());
    }
}
