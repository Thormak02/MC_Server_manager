package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gegnerablage.Kampf;
import de.freimarken.kern.Gegnerablage.Stand;
import de.freimarken.kern.Gegnerablage.Weg;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was JEDE {@link Gegnerablage} halten muss [12.12.2026, Q45] - SpeicherGegner und
 * MariaGegner erben diese Proben.
 */
public abstract class GegnerVertrag {

    public static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000045001");
    public static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-000000045002");
    private static final Instant T0 = Instant.parse("2026-12-12T22:00:00Z");

    /** Eine frische, leere Ablage. */
    protected abstract Gegnerablage ablage();

    private static Kampf kampf(UUID id, Weg weg, UUID beschwoerer, long preis) {
        return new Kampf(id, "hochwald", "hirschkoenig", weg, beschwoerer, preis, T0,
                Stand.OFFEN);
    }

    @Test
    @DisplayName("45q-v1 Gegner: Abklingzeit setzen, ersetzen, je Welt leeren")
    void abklingzeit() {
        Gegnerablage a = ablage();
        a.setzeAbklingzeit("hochwald", "grauschatten", T0);
        a.setzeAbklingzeit("hochwald", "grauschatten", T0.plusSeconds(3600));
        a.setzeAbklingzeit("kornmark", "borstenvater", T0);
        assertEquals(T0.plusSeconds(3600), a.abklingzeiten()
                .get(Gegnerablage.schluessel("hochwald", "grauschatten")));
        assertEquals(2, a.abklingzeiten().size());
        assertEquals(1, a.leereAbklingzeiten("kornmark"));
        assertEquals(1, a.abklingzeiten().size());
    }

    @Test
    @DisplayName("45q-v2 Gegner: ein Kampf schliesst GENAU EINMAL (die Erlaubnis fuer Geld)")
    void schliesstEinmal() {
        Gegnerablage a = ablage();
        UUID id = UUID.randomUUID();
        a.beginne(kampf(id, Weg.WILD, null, 0L));
        assertTrue(a.schliesse(id, Stand.SIEG));
        assertFalse(a.schliesse(id, Stand.SIEG));
        assertFalse(a.schliesse(id, Stand.ERSTATTET));
        assertEquals(Stand.SIEG, a.kampf(id).stand());
        assertFalse(a.schliesse(UUID.randomUUID(), Stand.RUECKZUG));
    }

    @Test
    @DisplayName("45q-v3 Gegner: offene Kaempfe mit Beschwoerer und Preis zurueck")
    void offene() {
        Gegnerablage a = ablage();
        UUID eins = UUID.randomUUID();
        UUID zwei = UUID.randomUUID();
        a.beginne(kampf(eins, Weg.LOCKMITTEL, ANNA, 900L));
        a.beginne(kampf(zwei, Weg.WILD, null, 0L));
        a.schliesse(zwei, Stand.RUECKZUG);
        List<Kampf> offen = a.offene();
        assertEquals(1, offen.size());
        assertEquals(ANNA, offen.get(0).beschwoerer());
        assertEquals(900L, offen.get(0).preis());
        assertEquals(Weg.LOCKMITTEL, offen.get(0).weg());
        assertEquals(T0, offen.get(0).begonnen());
        assertNull(a.kampf(UUID.randomUUID()));
        assertNull(a.kampf(zwei).beschwoerer());
    }

    @Test
    @DisplayName("45q-v4 Gegner: Anteile je Kampf, getrennt nach Kampf")
    void anteile() {
        Gegnerablage a = ablage();
        UUID id = UUID.randomUUID();
        a.beginne(kampf(id, Weg.WILD, null, 0L));
        a.legeAnteil(id, new Gegnertopf.Anteil(ANNA, 300L, 600, 540L));
        a.legeAnteil(id, new Gegnertopf.Anteil(BERT, 200L, 400, 360L));
        List<Gegnertopf.Anteil> l = a.anteile(id).stream()
                .sorted(Comparator.comparing(Gegnertopf.Anteil::spieler)).toList();
        assertEquals(List.of(new Gegnertopf.Anteil(ANNA, 300L, 600, 540L),
                new Gegnertopf.Anteil(BERT, 200L, 400, 360L)), l);
        assertTrue(a.anteile(UUID.randomUUID()).isEmpty());
    }

    @Test
    @DisplayName("45q-v5 Gegner: Siege zaehlen nur SIEG in den genannten Welten [Q45 G3]")
    void siege() {
        Gegnerablage a = ablage();
        UUID eins = UUID.randomUUID();
        UUID zwei = UUID.randomUUID();
        UUID lava = UUID.randomUUID();
        UUID vogtei = UUID.randomUUID();
        UUID offen = UUID.randomUUID();
        a.beginne(kampf(eins, Weg.WILD, null, 0L));
        a.beginne(kampf(zwei, Weg.WILD, null, 0L));
        a.beginne(kampf(lava, Weg.WILD, null, 0L));
        a.beginne(new Kampf(vogtei, "vogtei", "vogt", Weg.WILD, null, 0L, T0, Stand.OFFEN));
        a.beginne(kampf(offen, Weg.WILD, null, 0L));
        for (UUID k : List.of(eins, zwei, lava, vogtei, offen)) {
            a.legeAnteil(k, new Gegnertopf.Anteil(ANNA, 10L, 1000, 0L));
        }
        a.legeAnteil(eins, new Gegnertopf.Anteil(BERT, 5L, 500, 0L));
        assertTrue(a.schliesse(eins, Stand.SIEG));
        assertTrue(a.schliesse(zwei, Stand.SIEG));
        assertTrue(a.schliesse(lava, Stand.VERFALLEN));
        assertTrue(a.schliesse(vogtei, Stand.SIEG));
        assertEquals(2, a.siege(ANNA, java.util.Set.of("hochwald")));
        assertEquals(3, a.siege(ANNA, java.util.Set.of("hochwald", "vogtei")));
        assertEquals(1, a.siege(BERT, java.util.Set.of("hochwald", "vogtei")));
        assertEquals(0, a.siege(ANNA, java.util.Set.of("nether")));
        assertEquals(0, a.siege(ANNA, java.util.Set.of()));
    }

    @Test
    @DisplayName("47y-v1 Gegner: siegeSeit nennt nur SIEG ab dem Zeitpunkt, nach Beginn [Y47]")
    void siegeSeit() {
        Gegnerablage a = ablage();
        UUID frueh = UUID.randomUUID();
        UUID spaet = UUID.randomUUID();
        UUID genau = UUID.randomUUID();
        UUID lava = UUID.randomUUID();
        UUID offen = UUID.randomUUID();
        a.beginne(new Kampf(spaet, "hochwald", "grauschatten", Weg.WILD, null, 0L,
                T0.plusSeconds(600L), Stand.OFFEN));
        a.beginne(new Kampf(frueh, "hochwald", "grauschatten", Weg.WILD, null, 0L,
                T0.minusSeconds(60L), Stand.OFFEN));
        a.beginne(new Kampf(genau, "nether", "glutmutter", Weg.LOCKMITTEL, ANNA, 900L, T0,
                Stand.OFFEN));
        a.beginne(new Kampf(lava, "hochwald", "grauschatten", Weg.WILD, null, 0L,
                T0.plusSeconds(60L), Stand.OFFEN));
        a.beginne(new Kampf(offen, "hochwald", "grauschatten", Weg.WILD, null, 0L,
                T0.plusSeconds(60L), Stand.OFFEN));
        for (UUID k : List.of(frueh, spaet, genau)) {
            assertTrue(a.schliesse(k, Stand.SIEG));
        }
        assertTrue(a.schliesse(lava, Stand.VERFALLEN));
        assertEquals(List.of(genau, spaet), a.siegeSeit(T0).stream().map(Kampf::id).toList());
        assertEquals(Stand.SIEG, a.siegeSeit(T0).getFirst().stand());
        assertEquals("nether", a.siegeSeit(T0).getFirst().welt());
        assertEquals(3, a.siegeSeit(T0.minusSeconds(3600L)).size());
        assertEquals(List.of(), a.siegeSeit(T0.plusSeconds(3600L)));
    }
}
