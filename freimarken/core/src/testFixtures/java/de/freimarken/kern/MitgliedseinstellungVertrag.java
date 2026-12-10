package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Vertrag jeder {@link Mitgliedseinstellungsablage} [09.12.2026, C11] - Speicher und
 * MariaDB fahren dieselben Proben.
 */
public abstract class MitgliedseinstellungVertrag {

    protected static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    protected static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
    /** Mit Millisekunden - die Spalte ist DATETIME(3). */
    protected static final Instant ZEIT = Instant.parse("2026-12-09T05:30:12.345Z");

    protected abstract Mitgliedseinstellungsablage ablage();

    @Test
    @DisplayName("31qq-01 Rundweg: nie gesetzt -> leer; gesetzt -> genau so gelesen")
    void rundweg() {
        assertEquals(Optional.empty(), ablage().lies(ANNA));
        Mitgliedseinstellung gesetzt = new Mitgliedseinstellung(ANNA, false, true,
                Optional.of(ZEIT));
        ablage().setze(gesetzt);
        assertEquals(Optional.of(gesetzt), ablage().lies(ANNA));
        assertEquals(Optional.empty(), ablage().lies(BERT), "Bert blieb unberuehrt");
    }

    @Test
    @DisplayName("31qq-02 Ersetzen, auch zurueck auf nie erinnert (Zeit NULL)")
    void ersetzenMitNull() {
        ablage().setze(new Mitgliedseinstellung(ANNA, true, true, Optional.of(ZEIT)));
        Mitgliedseinstellung abWerk = Mitgliedseinstellung.abWerk(ANNA);
        ablage().setze(abWerk);
        assertEquals(Optional.of(abWerk), ablage().lies(ANNA));
    }

    @Test
    @DisplayName("31qq-03 null wird abgewiesen")
    void nullAbgewiesen() {
        assertThrows(IllegalArgumentException.class, () -> ablage().setze(null));
        assertEquals(Optional.empty(), ablage().lies(null));
    }

    @Test
    @DisplayName("31qq-04 mitTafel [A23]: nur wer zugestimmt hat, nach Kennung sortiert;"
            + " Zustimmung zurueck -> weg")
    void mitTafel() {
        assertEquals(java.util.List.of(), ablage().mitTafel());
        ablage().setze(new Mitgliedseinstellung(BERT, true, true, Optional.empty()));
        ablage().setze(new Mitgliedseinstellung(ANNA, true, false, Optional.of(ZEIT)));
        assertEquals(java.util.List.of(BERT), ablage().mitTafel(), "Anna ohne Zustimmung");
        ablage().setze(new Mitgliedseinstellung(ANNA, false, true, Optional.of(ZEIT)));
        assertEquals(java.util.List.of(ANNA, BERT), ablage().mitTafel());
        ablage().setze(Mitgliedseinstellung.abWerk(BERT));
        assertEquals(java.util.List.of(ANNA), ablage().mitTafel(), "Bert nahm sie zurueck");
    }
}
