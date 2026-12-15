package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Vertrag jeder {@link Stadthinweisablage} [13.12.2026, N48] - Speicher und MariaDB.
 * Muster Meldewesen: anlegen, ungelesen lesen (aelteste zuerst), nur EIGENE und nur
 * ungelesene vermerken.
 */
public abstract class StadthinweisVertrag {

    /** Mit Millisekunden: DATETIME(3) muss sie halten, UTC hin und zurueck. */
    protected static final Instant T0 = Instant.parse("2026-12-13T23:55:00.123Z");

    private final UUID anna = UUID.randomUUID();
    private final UUID bert = UUID.randomUUID();

    protected abstract Stadthinweisablage ablage();

    protected void leeren() {
    }

    @BeforeEach
    void aufbauen() {
        leeren();
    }

    @Test
    @DisplayName("48n-V1: angelegt kommt mit allen Feldern zurueck, die aelteste zuerst,"
            + " nur die eigenen")
    void anlegenUndLesen() {
        Stadthinweisablage ablage = ablage();
        ablage.lege(anna, 7L, "annastadt", Stadthinweis.Art.AUFLAGE, T0);
        ablage.lege(bert, 8L, "bertstadt", Stadthinweis.Art.AUFLAGE, T0);
        ablage.lege(anna, 9L, "zweitstadt", Stadthinweis.Art.AUFLAGE, T0.plusSeconds(1));

        List<Stadthinweis> annas = ablage.ungelesen(anna);
        assertEquals(2, annas.size());
        Stadthinweis erster = annas.get(0);
        assertEquals(anna, erster.spieler());
        assertEquals(7L, erster.stadt());
        assertEquals("annastadt", erster.name());
        assertEquals(Stadthinweis.Art.AUFLAGE, erster.art());
        assertEquals(T0, erster.am());
        assertEquals(9L, annas.get(1).stadt());
        assertEquals(1, ablage.ungelesen(bert).size());
        assertEquals(List.of(), ablage.ungelesen(UUID.randomUUID()));
    }

    @Test
    @DisplayName("48n-V2: vermerken nur die eigenen und nur einmal")
    void vermerken() {
        Stadthinweisablage ablage = ablage();
        ablage.lege(anna, 7L, "annastadt", Stadthinweis.Art.AUFLAGE, T0);
        ablage.lege(bert, 8L, "bertstadt", Stadthinweis.Art.AUFLAGE, T0);
        long annas = ablage.ungelesen(anna).get(0).id();
        long berts = ablage.ungelesen(bert).get(0).id();

        assertEquals(0, ablage.vermerkeGelesen(anna, List.of(berts)), "fremder Hinweis");
        assertEquals(1, ablage.ungelesen(bert).size());
        assertEquals(1, ablage.vermerkeGelesen(anna, List.of(annas, berts)));
        assertEquals(List.of(), ablage.ungelesen(anna));
        assertEquals(0, ablage.vermerkeGelesen(anna, List.of(annas)), "schon gelesen");
    }

    @Test
    @DisplayName("48n-V3: fehlende Angaben und ein zu langer Name werfen"
            + " IllegalArgumentException")
    void fehlendeAngaben() {
        Stadthinweisablage ablage = ablage();
        assertThrows(IllegalArgumentException.class,
                () -> ablage.lege(null, 7L, "annastadt", Stadthinweis.Art.AUFLAGE, T0));
        assertThrows(IllegalArgumentException.class,
                () -> ablage.lege(anna, 7L, "x".repeat(Stadthinweis.NAME_HOECHSTENS + 1),
                        Stadthinweis.Art.AUFLAGE, T0));
        assertThrows(IllegalArgumentException.class, () -> ablage.ungelesen(null));
        assertThrows(IllegalArgumentException.class,
                () -> ablage.vermerkeGelesen(anna, null));
        assertEquals(List.of(), ablage.ungelesen(anna), "nichts halb angelegt");
    }
}
