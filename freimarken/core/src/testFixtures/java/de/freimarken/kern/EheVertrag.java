package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Vertrag jeder {@link Eheablage} [11.12.2026, B39] - Speicher und MariaDB halten ihn
 * gleich.
 */
public abstract class EheVertrag {

    /** Ein Zeitpunkt mit Millisekunden - sie muessen zurueckkommen. */
    public static final Instant JETZT = Instant.parse("2026-12-11T10:15:30.123Z");

    public static final UUID A = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    public static final UUID B = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
    public static final UUID C = UUID.fromString("00000000-0000-0000-0000-0000000000c3");

    /** Eine frische, leere Ablage. */
    protected abstract Eheablage ablage();

    @Test
    @DisplayName("39b-1 Ehe: schliessen legt beide Seiten an, mit Datum auf die Millisekunde")
    void beideSeiten() {
        Eheablage a = ablage();
        assertEquals(Optional.empty(), a.ehe(A));
        assertTrue(a.schliesse(A, B, JETZT));
        assertEquals(Optional.of(new Eheablage.Ehe(A, B, JETZT, null, null)), a.ehe(A));
        assertEquals(Optional.of(new Eheablage.Ehe(B, A, JETZT, null, null)), a.ehe(B));
        assertEquals(Optional.empty(), a.ehe(C));
    }

    @Test
    @DisplayName("39b-2 Ehe: hoechstens eine je Spieler - die zweite schreibt GAR NICHTS")
    void hoechstensEine() {
        Eheablage a = ablage();
        assertTrue(a.schliesse(A, B, JETZT));
        assertFalse(a.schliesse(C, A, JETZT.plusSeconds(1)));
        assertFalse(a.schliesse(B, C, JETZT.plusSeconds(1)));
        // C bleibt ledig - keine halbe Ehe.
        assertEquals(Optional.empty(), a.ehe(C));
        assertEquals(B, a.ehe(A).orElseThrow().partner());
    }

    @Test
    @DisplayName("39b-3 Ehe: der Scheidungsantrag steht auf beiden Seiten und geht wieder weg")
    void scheidungsantrag() {
        Eheablage a = ablage();
        assertFalse(a.setzeScheidung(A, A, JETZT));
        assertTrue(a.schliesse(A, B, JETZT));
        Instant ab = JETZT.plusSeconds(86_400);
        assertTrue(a.setzeScheidung(B, B, ab));
        assertEquals(new Eheablage.Ehe(A, B, JETZT, B, ab), a.ehe(A).orElseThrow());
        assertEquals(new Eheablage.Ehe(B, A, JETZT, B, ab), a.ehe(B).orElseThrow());
        assertTrue(a.setzeScheidung(A, null, null));
        assertEquals(new Eheablage.Ehe(A, B, JETZT, null, null), a.ehe(A).orElseThrow());
        assertEquals(new Eheablage.Ehe(B, A, JETZT, null, null), a.ehe(B).orElseThrow());
    }

    @Test
    @DisplayName("39b-4 Ehe: loesen nimmt beide Seiten und den Heimatpunkt; danach ist eine"
            + " neue Ehe moeglich")
    void loesen() {
        Eheablage a = ablage();
        assertFalse(a.loese(A, JETZT));
        assertTrue(a.schliesse(A, B, JETZT));
        assertTrue(a.setzeHeim(A, new Eheablage.Heim(A, "minecraft:altfurt", 1.5, -60, 2.5,
                90f, 10f, JETZT)));
        assertTrue(a.loese(B, JETZT));
        assertEquals(Optional.empty(), a.ehe(A));
        assertEquals(Optional.empty(), a.ehe(B));
        assertEquals(Optional.empty(), a.heim(A));
        assertTrue(a.schliesse(A, C, JETZT.plusSeconds(5)));
        // Der alte Heimatpunkt kommt mit der neuen Ehe NICHT zurueck.
        assertEquals(Optional.empty(), a.heim(A));
        assertEquals(Optional.empty(), a.heim(C));
    }

    @Test
    @DisplayName("39b-29 Scheidungsvermerk: loesen legt ihn dem PARTNER ab, er ist keine Ehe,"
            + " haelt keine neue auf, und quittieren nimmt ihn weg")
    void vermerk() {
        Eheablage a = ablage();
        assertEquals(Optional.empty(), a.vermerk(B));
        assertFalse(a.quittiere(B));
        assertTrue(a.schliesse(A, B, JETZT));
        assertTrue(a.loese(A, JETZT.plusSeconds(60)));
        assertEquals(Optional.of(new Eheablage.Vermerk(B, A, JETZT.plusSeconds(60))),
                a.vermerk(B));
        // Wer selbst vollzog, bekommt keinen.
        assertEquals(Optional.empty(), a.vermerk(A));
        assertEquals(Optional.empty(), a.ehe(B));
        assertEquals(Optional.empty(), a.heim(B));
        // Der Vermerk steht einer neuen Ehe nicht im Weg - und ueberlebt sie.
        assertTrue(a.schliesse(B, C, JETZT.plusSeconds(120)));
        assertEquals(C, a.ehe(B).orElseThrow().partner());
        assertTrue(a.setzeScheidung(B, B, JETZT.plusSeconds(130)));
        assertEquals(B, a.ehe(C).orElseThrow().scheidungVon());
        assertEquals(A, a.vermerk(B).orElseThrow().von());
        // Ein zweiter Vermerk ersetzt den alten.
        assertTrue(a.loese(C, JETZT.plusSeconds(200)));
        assertEquals(Optional.of(new Eheablage.Vermerk(B, C, JETZT.plusSeconds(200))),
                a.vermerk(B));
        assertTrue(a.quittiere(B));
        assertEquals(Optional.empty(), a.vermerk(B));
        assertFalse(a.quittiere(B));
    }

    @Test
    @DisplayName("39b-5 Ehe: der gemeinsame Heimatpunkt gilt fuer beide, setzen ersetzt")
    void heim() {
        Eheablage a = ablage();
        Eheablage.Heim h = new Eheablage.Heim(A, "minecraft:altfurt", 1.5, -60, -2.25, 90f,
                -10f, JETZT);
        assertFalse(a.setzeHeim(A, h));
        assertTrue(a.schliesse(A, B, JETZT));
        assertEquals(Optional.empty(), a.heim(B));
        assertTrue(a.setzeHeim(A, h));
        assertEquals(Optional.of(h), a.heim(A));
        assertEquals(Optional.of(h), a.heim(B));
        Eheablage.Heim neu = new Eheablage.Heim(B, "minecraft:grundstuecke", 100, 70, 200,
                0f, 0f, JETZT.plusSeconds(60));
        assertTrue(a.setzeHeim(B, neu));
        assertEquals(Optional.of(neu), a.heim(A));
        assertEquals(Optional.empty(), a.heim(C));
    }
}
