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

    /** Ein Sieg (oder anderer Stand) in Woche [B48] mit diesen Anteilen. */
    private static void kampfMit(Gegnerablage a, Instant beginn, Stand stand, UUID... wer) {
        UUID id = UUID.randomUUID();
        a.beginne(new Kampf(id, "hochwald", "grauschatten", Weg.WILD, null, 0L, beginn,
                Stand.OFFEN));
        for (UUID s : wer) {
            a.legeAnteil(id, new Gegnertopf.Anteil(s, 10L, 500, 0L));
        }
        if (stand != Stand.OFFEN) {
            assertTrue(a.schliesse(id, stand));
        }
    }

    @Test
    @DisplayName("48b-v1 Bezwinger der Woche: nur SIEG im Zeitraum, meiste Siege, Gleichstand"
            + " - wer zuerst, dann Kennung [B48]")
    void wochenbeste() {
        Gegnerablage a = ablage();
        UUID cora = UUID.fromString("00000000-0000-0000-0000-000000045003");
        Instant von = T0;
        Instant bis = T0.plusSeconds(7L * 86_400L);
        // Anna 2 Siege (letzter +2h), Bert 2 Siege (letzter +1h) - Bert war zuerst bei 2.
        kampfMit(a, T0.plusSeconds(600L), Stand.SIEG, ANNA, BERT);
        kampfMit(a, T0.plusSeconds(3600L), Stand.SIEG, BERT);
        kampfMit(a, T0.plusSeconds(7200L), Stand.SIEG, ANNA);
        // Zaehlt nicht: verfallen, offen, Rueckzug, vor und nach der Woche (bis exklusiv).
        kampfMit(a, T0.plusSeconds(60L), Stand.VERFALLEN, ANNA, cora);
        kampfMit(a, T0.plusSeconds(60L), Stand.OFFEN, ANNA);
        kampfMit(a, T0.plusSeconds(60L), Stand.RUECKZUG, ANNA);
        kampfMit(a, T0.minusSeconds(1L), Stand.SIEG, ANNA);
        kampfMit(a, bis, Stand.SIEG, ANNA);
        // Cora 1 Sieg genau am Anfang (von inklusive).
        kampfMit(a, von, Stand.SIEG, cora);
        List<Gegnerablage.Wochenplatz> beste = a.wochenbeste(von, bis, 10);
        assertEquals(List.of(BERT, ANNA, cora), beste.stream()
                .map(Gegnerablage.Wochenplatz::spieler).toList());
        assertEquals(List.of(2, 2, 1), beste.stream()
                .map(Gegnerablage.Wochenplatz::siege).toList());
        assertEquals(T0.plusSeconds(3600L), beste.getFirst().zuletzt());
        assertEquals(1, a.wochenbeste(von, bis, 1).size());
        assertEquals(List.of(), a.wochenbeste(bis.plusSeconds(1L), bis.plusSeconds(60L), 5));
        // Gleich viele Siege zur selben Zeit (eine spaetere Woche): die Kennung entscheidet.
        Instant spaeter = T0.plusSeconds(30L * 86_400L);
        kampfMit(a, spaeter.plusSeconds(10L), Stand.SIEG, BERT, ANNA);
        assertEquals(List.of(ANNA, BERT), a.wochenbeste(spaeter, spaeter.plusSeconds(86_400L),
                5).stream().map(Gegnerablage.Wochenplatz::spieler).toList());
    }

    @Test
    @DisplayName("49a-v1 Vanilla [R49 A]: Siege je Art zaehlen SIEG und SIEG_OHNE_PLATZ;"
            + " Ueberfaelle nie fuer Welttitel und Rangliste, wohl fuer ihre Leiter")
    void siegeJeArtUndUeberfall() {
        Gegnerablage a = ablage();
        UUID mitPlatz = UUID.randomUUID();
        UUID ohnePlatz = UUID.randomUUID();
        UUID verfallen = UUID.randomUUID();
        UUID ueberfall = UUID.randomUUID();
        a.beginne(new Kampf(mitPlatz, "nether", "wither", Weg.UEBERNAHME, null, 0L, T0,
                Stand.OFFEN));
        a.beginne(new Kampf(ohnePlatz, "nether", "wither", Weg.UEBERNAHME, null, 0L,
                T0.plusSeconds(60), Stand.OFFEN));
        a.beginne(new Kampf(verfallen, "nether", "wither", Weg.UEBERNAHME, null, 0L,
                T0.plusSeconds(120), Stand.OFFEN));
        a.beginne(new Kampf(ueberfall, "hochwald", "ueberfall", Weg.UEBERFALL, null, 0L,
                T0.plusSeconds(180), Stand.OFFEN));
        for (UUID k : List.of(mitPlatz, ohnePlatz, verfallen, ueberfall)) {
            a.legeAnteil(k, new Gegnertopf.Anteil(ANNA, 10L, 1000, 0L));
        }
        assertTrue(a.schliesse(mitPlatz, Stand.SIEG));
        assertTrue(a.schliesse(ohnePlatz, Stand.SIEG_OHNE_PLATZ));
        assertTrue(a.schliesse(verfallen, Stand.VERFALLEN));
        assertTrue(a.schliesse(ueberfall, Stand.SIEG));
        assertEquals(Stand.SIEG_OHNE_PLATZ, a.kampf(ohnePlatz).stand());
        assertEquals(Weg.UEBERNAHME, a.kampf(mitPlatz).weg());
        // Titelleiter je Art: mit und ohne Platz, nicht verfallen.
        assertEquals(2, a.siegeArten(ANNA, java.util.Set.of("wither")));
        assertEquals(1, a.siegeArten(ANNA, java.util.Set.of("ueberfall")));
        assertEquals(0, a.siegeArten(BERT, java.util.Set.of("wither")));
        assertEquals(0, a.siegeArten(ANNA, java.util.Set.of()));
        // Welttitel: der Vanilla-Sieg zaehlt (auch ohne Platz), der Ueberfall nicht.
        assertEquals(2, a.siege(ANNA, java.util.Set.of("nether")));
        assertEquals(0, a.siege(ANNA, java.util.Set.of("hochwald")));
        // Chronik: beide Siege, kein Ueberfall-Ausschluss (der Ueberfall IST ein Sieg).
        assertEquals(List.of(mitPlatz, ohnePlatz, ueberfall),
                a.siegeSeit(T0).stream().map(Kampf::id).toList());
        // Rangliste: nur SIEG, kein Ueberfall.
        List<Gegnerablage.Wochenplatz> woche = a.wochenbeste(T0, T0.plusSeconds(3600), 10);
        assertEquals(1, woche.size());
        assertEquals(1, woche.getFirst().siege());
    }

    @Test
    @DisplayName("48b-v2 Bezwinger der Woche: der Riegel haelt GENAU EINMAL je Woche [B48]")
    void wochenpreisEinmal() {
        Gegnerablage a = ablage();
        java.time.LocalDate woche = java.time.LocalDate.of(2026, 12, 7);
        assertFalse(a.wochenpreisVergeben(woche));
        assertTrue(a.merkeWochenpreis(woche, ANNA, 3, T0));
        assertTrue(a.wochenpreisVergeben(woche));
        assertFalse(a.merkeWochenpreis(woche, BERT, 5, T0.plusSeconds(60L)));
        assertFalse(a.wochenpreisVergeben(woche.plusWeeks(1)));
        assertTrue(a.merkeWochenpreis(woche.plusWeeks(1), BERT, 1, T0));
    }
}
