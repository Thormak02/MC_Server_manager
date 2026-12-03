package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BerichtsregelTest {

    private static final Instant JETZT = Instant.parse("2026-12-14T09:00:00Z");
    private static final Instant SPAET = JETZT.plus(Duration.ofDays(9));

    private final Map<Wirtschaftsgruppe, Map<UUID, Long>> bewegt =
            new EnumMap<>(Wirtschaftsgruppe.class);

    /** Die Spieler {@code ab}, {@code ab + 1}, ... bekommen je einen dieser Betraege. */
    private void buche(Wirtschaftsgruppe gruppe, int ab, long... betraege) {
        Map<UUID, Long> konten = bewegt.computeIfAbsent(gruppe, neu -> new HashMap<>());
        for (int i = 0; i < betraege.length; i++) {
            Berichtsregel.zaehle(konten, new UUID(0L, ab + i), betraege[i]);
        }
    }

    private Map<Wirtschaftsgruppe, Long> bericht() {
        return Berichtsregel.legeZusammen(bewegt, 3);
    }

    private static List<Long> lesbar(Instant ende, Instant... zeitpunkte) {
        List<Berichtsablage.Zeile> zeilen = new ArrayList<>();
        for (Instant zeitpunkt : zeitpunkte) {
            zeilen.add(new Berichtsablage.Zeile(zeilen.size() + 1L, new UUID(0L, 1L), zeitpunkt,
                    "tagesbonus", 1L));
        }
        return Berichtsregel.lesbare(zeilen, JETZT, ende).stream()
                .map(Berichtsablage.Zeile::id).toList();
    }

    @Test
    @DisplayName("Drei Konten genuegen, zwei nicht - sie gehen in Sonstiges")
    void schwelle() {
        buche(Wirtschaftsgruppe.ARBEIT, 1, 10L, 20L, 30L);
        buche(Wirtschaftsgruppe.LOTTERIE, 4, -5L, -6L);
        buche(Wirtschaftsgruppe.WECHSEL, 6, 100L, 1L);

        assertEquals(Map.of(Wirtschaftsgruppe.ARBEIT, 60L, Wirtschaftsgruppe.SONSTIGES, 90L),
                bericht());
    }

    @Test
    @DisplayName("Ein Spieler in drei Gruppen ist EIN Konto")
    void vereinigungStattSumme() {
        buche(Wirtschaftsgruppe.BUNDESMARKT, 1, -100L, 2L);
        buche(Wirtschaftsgruppe.LOTTERIE, 1, -10L, 3L);
        buche(Wirtschaftsgruppe.WECHSEL, 1, 1L);

        assertEquals(Map.of(), bericht());
    }

    @Test
    @DisplayName("Reicht Sonstiges nicht, kommt die kleinste Gruppe dazu und keine weitere")
    void kleinsteGruppeDazu() {
        buche(Wirtschaftsgruppe.BODEN, 1, -100L);
        buche(Wirtschaftsgruppe.ARBEIT, 2, 1L, 1L, 1L, 1L, 1L);
        buche(Wirtschaftsgruppe.LOTTERIE, 2, 7L, 7L, 7L);
        buche(Wirtschaftsgruppe.WECHSEL, 2, 9L, 9L, 9L);

        assertEquals(Map.of(Wirtschaftsgruppe.ARBEIT, 5L, Wirtschaftsgruppe.SONSTIGES, -79L,
                Wirtschaftsgruppe.WECHSEL, 27L), bericht(), "bei Gleichstand die erste");
    }

    @Test
    @DisplayName("Ein Rest im Umlauf steht nie fuer sich, wie viele Konten er auch hat")
    void umlaufNieFuerSich() {
        buche(Wirtschaftsgruppe.UMLAUF, 1, 5L, 6L, 7L, 8L);
        assertEquals(Map.of(), bericht());

        buche(Wirtschaftsgruppe.ARBEIT, 1, 1L, 2L, 3L);
        assertEquals(Map.of(Wirtschaftsgruppe.SONSTIGES, 32L), bericht());
    }

    @Test
    @DisplayName("Wer zahlt und alles zurueckbekommt, verdeckt niemanden")
    void ausgeglichenesKontoZaehltNicht() {
        buche(Wirtschaftsgruppe.BUNDESMARKT, 1, -500L, -500L, -700L, -800L);
        buche(Wirtschaftsgruppe.BUNDESMARKT, 1, 500L, 500L);
        buche(Wirtschaftsgruppe.ARBEIT, 5, 0L, 0L, 0L);
        assertEquals(Map.of(), bericht());

        // Ebenso, wenn der Ausgleich in einer anderen kleinen Gruppe steht.
        buche(Wirtschaftsgruppe.LOTTERIE, 8, 5L, 6L);
        buche(Wirtschaftsgruppe.WECHSEL, 8, -5L, -6L);
        assertEquals(Map.of(), bericht());
    }

    @Test
    @DisplayName("Eine Gruppe, die sich aufhebt, zieht keine andere hinein")
    void leereGruppe() {
        buche(Wirtschaftsgruppe.KAUTION, 1, 0L);
        buche(Wirtschaftsgruppe.UMLAUF, 1, -70L, 70L);
        buche(Wirtschaftsgruppe.ARBEIT, 4, 1L, 2L, 3L);

        assertEquals(Map.of(Wirtschaftsgruppe.ARBEIT, 6L), bericht());
    }

    @Test
    @DisplayName("Bucht der Betreiber Geld von A auf B, verdeckt das den Dritten nicht")
    void umbuchungVerdecktNicht() {
        buche(Wirtschaftsgruppe.BUND, 1, 1_000L, -1_000L, -50L);
        assertEquals(Map.of(), bericht(), "die Summe waere genau der Betrag des Dritten");

        buche(Wirtschaftsgruppe.ARBEIT, 1, 5L, 6L, 7L, 8L);
        assertEquals(Map.of(Wirtschaftsgruppe.SONSTIGES, -24L), bericht());
    }

    @Test
    @DisplayName("Auch in Sonstiges steht nie genau der Betrag eines Einzelnen")
    void einzelnerInSonstiges() {
        buche(Wirtschaftsgruppe.LOTTERIE, 1, 1_000L);
        buche(Wirtschaftsgruppe.WECHSEL, 2, -1_000L);
        buche(Wirtschaftsgruppe.BUNDESMARKT, 3, -50L);

        assertEquals(Map.of(), bericht());
    }

    @Test
    @DisplayName("Was jeder weiss, verdeckt niemanden: Startguthaben neben EINEM Bundkunden")
    void bekanntesVerdecktNicht() {
        buche(Wirtschaftsgruppe.ANFANG, 1, 50_000L, 50_000L);
        buche(Wirtschaftsgruppe.BUNDESMARKT, 3, -4_000L);
        assertEquals(Map.of(), bericht(), "100.000 sind bekannt, der Rest waere sein Kauf");

        buche(Wirtschaftsgruppe.ARBEIT, 4, 1L, 2L);
        assertEquals(Map.of(Wirtschaftsgruppe.SONSTIGES, 96_003L), bericht(),
                "gezaehlt wird es trotzdem");
    }

    @Test
    @DisplayName("Eine bekannte Gruppe mit genug Konten bleibt fuer sich - sie hilft nicht")
    void bekanntesHilftNicht() {
        buche(Wirtschaftsgruppe.BODEN, 1, -4_000L);
        buche(Wirtschaftsgruppe.WETTBEWERB, 2, 300L, -100L, -101L);
        assertEquals(Map.of(), bericht());

        buche(Wirtschaftsgruppe.ARBEIT, 2, 1L, 2L, 3L, 4L);
        assertEquals(Map.of(Wirtschaftsgruppe.WETTBEWERB, 99L, Wirtschaftsgruppe.SONSTIGES,
                -3_990L), bericht());
    }

    @Test
    @DisplayName("Ohne Bewegung gibt es nichts abzuschliessen")
    void nichtsBewegt() {
        assertEquals(Map.of(), bericht());
    }

    @Test
    @DisplayName("Zusammenlegen laesst nichts weg, und hinter jeder Zahl stehen genug Konten")
    void nichtsFaelltWeg() {
        Random wuerfel = new Random(4711L);
        int abgeschlossen = 0;
        for (int lauf = 0; lauf < 3_000; lauf++) {
            bewegt.clear();
            for (Wirtschaftsgruppe gruppe : List.of(Wirtschaftsgruppe.ARBEIT,
                    Wirtschaftsgruppe.HANDEL, Wirtschaftsgruppe.BODEN, Wirtschaftsgruppe.ANFANG,
                    Wirtschaftsgruppe.UMLAUF)) {
                for (int buchung = wuerfel.nextInt(6); buchung > 0; buchung--) {
                    buche(gruppe, wuerfel.nextInt(9), wuerfel.nextInt(-4, 5));
                }
            }
            Map<Wirtschaftsgruppe, Long> netto = bericht();
            if (netto.isEmpty()) {
                continue;
            }
            abgeschlossen++;
            long alles = bewegt.values().stream().flatMap(konten -> konten.values().stream())
                    .mapToLong(Long::longValue).sum();
            assertEquals(alles, netto.values().stream().mapToLong(Long::longValue).sum());
            Set<UUID> geheim = new HashSet<>();
            bewegt.forEach((gruppe, konten) -> {
                if (netto.containsKey(gruppe)) {
                    assertTrue(konten.size() >= 3, gruppe + ": " + bewegt);
                } else if (gruppe == Wirtschaftsgruppe.ARBEIT
                        || gruppe == Wirtschaftsgruppe.HANDEL) {
                    geheim.addAll(konten.keySet());
                }
            });
            assertTrue(!netto.containsKey(Wirtschaftsgruppe.SONSTIGES) || geheim.size() >= 3,
                    "Sonstiges: " + bewegt);
        }
        assertTrue(abgeschlossen > 1_000, "gemessen wurde fast nichts: " + abgeschlossen);
    }

    @Test
    @DisplayName("Eine junge Buchung haelt das Lesen an - auch fuer aeltere dahinter")
    void haeltAnJungenAn() {
        Instant alt = JETZT.minus(Duration.ofMinutes(10));

        assertEquals(List.of(1L), lesbar(SPAET, alt, alt.plusMillis(1L), alt.minusSeconds(9L)));
    }

    @Test
    @DisplayName("Der erste Augenblick der naechsten Woche gehoert nicht mehr dazu")
    void haeltAmEndeAn() {
        Instant ende = JETZT.minus(Duration.ofHours(1));

        assertEquals(List.of(1L), lesbar(ende, ende.minusMillis(1L), ende, ende.minusSeconds(9L)));
    }

    @Test
    @DisplayName("Eine Woche endet am Sonntag")
    void wochenende() {
        LocalDate sonntag = LocalDate.of(2026, 12, 13);

        assertEquals(sonntag, Berichtsregel.wochenende(sonntag.minusDays(6)));
        assertEquals(sonntag, Berichtsregel.wochenende(sonntag));
    }

    @Test
    @DisplayName("Ein Goldmarkgrund im Markbuch ist ein unbekannter")
    void gruppeZumGrund() {
        assertEquals(Optional.of(Wirtschaftsgruppe.UMLAUF),
                Berichtsregel.gruppe("grundstueck_gekauft"));
        assertEquals(Optional.of(Wirtschaftsgruppe.ANFANG), Berichtsregel.gruppe("eroeffnung"));
        assertEquals(Optional.empty(), Berichtsregel.gruppe("gibt_es_noch_nicht"));
        assertEquals(Optional.empty(), Berichtsregel.gruppe("goldkauf"));
    }

    @Test
    @DisplayName("Die Gegenrechnung nennt, was am Buch vorbeiging")
    void gegenrechnung() {
        Map<Wirtschaftsgruppe, Long> netto =
                Map.of(Wirtschaftsgruppe.ARBEIT, 50L, Wirtschaftsgruppe.BODEN, -20L);

        assertEquals(0L, Berichtsregel.ungebucht(1_000L, netto, 1_030L));
        assertEquals(-7L, Berichtsregel.ungebucht(1_000L, netto, 1_023L));
    }
}
