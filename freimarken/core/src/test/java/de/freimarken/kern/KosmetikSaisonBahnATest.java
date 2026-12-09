package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Saisonkosmetik [08.12.2026, E9, Bahn A Runde 1]: Ein Posten mit {@code monate} wird nur in
 * diesen Monaten VERKAUFT; wer ihn besitzt, legt ihn das ganze Jahr an.
 *
 * <p>Die Posten stehen hier und nicht in der Vorgabe - eine Preisaenderung in der Datei
 * bricht keine dieser Proben. Die Uhr ist ein Feld, damit jede Probe ihren Tag setzt.
 */
@DisplayName("Saisonkosmetik (Bahn A)")
class KosmetikSaisonBahnATest {

    private static final UUID ANNA = UUID.nameUUIDFromBytes(
            "anna".getBytes(StandardCharsets.UTF_8));

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    private static final Optional<Parzelle> KEINE = Optional.empty();

    private static Set<Integer> monate(Integer... monate) {
        return new LinkedHashSet<>(List.of(monate));
    }

    private static final List<Kosmetikposten> POSTEN = List.of(
            new Kosmetikposten("titel-ganzjahr", Kosmetikart.TITEL, 2L, Map.of(),
                    new Kosmetikposten.Titel()),
            new Kosmetikposten("titel-winter", Kosmetikart.TITEL, 5L, Map.of(),
                    new Kosmetikposten.Titel(), false, monate(12, 1)),
            new Kosmetikposten("titel-dezember", Kosmetikart.TITEL, 5L, Map.of(),
                    new Kosmetikposten.Titel(), false, monate(12)),
            new Kosmetikposten("titel-mai", Kosmetikart.TITEL, 5L, Map.of(),
                    new Kosmetikposten.Titel(), false, monate(5)),
            Kosmetikposten.nurAlsBelohnung("titel-fundmai", Kosmetikart.TITEL,
                    new Kosmetikposten.Titel(), monate(5)));

    /** Kasse, die jede Buchung mitschreibt - VOR dem Buchen. */
    private static final class Buchkasse extends Kassenattrappe {

        private final List<String> mitschrift = new ArrayList<>();

        Buchkasse() {
            super(0L);
        }

        @Override
        public boolean abbuchen(UUID spieler, long betrag, Buchungsgrund grund) {
            mitschrift.add("abbuchen " + betrag + " " + grund);
            return echte.abbuchen(spieler, betrag, grund);
        }

        @Override
        public void gutschreiben(UUID spieler, long betrag, Buchungsgrund grund) {
            mitschrift.add("gutschreiben " + betrag + " " + grund);
            echte.gutschreiben(spieler, betrag, grund);
        }
    }

    private static final class Aufbau {

        private final Buchkasse kasse = new Buchkasse();
        private final Goldkasse gold = new Goldkasse(kasse);
        private final Kosmetikattrappe ablage = new Kosmetikattrappe();
        private Instant jetzt;
        private final Kosmetikhaus haus;

        Aufbau(ZoneId zone, String jetzt) {
            this.jetzt = Instant.parse(jetzt);
            Muenzwerte werte = new Muenzwerte(true, Muenzwerte.VORGABE_KATALOG,
                    Kosmetikwerte.VORGABE.mitPosten(POSTEN));
            Muenzhaus muenzhaus = new Muenzhaus(gold,
                    new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitMuenzhaus(werte)),
                    (wer, gebraucht) -> Map.of(), new Speicherzug());
            haus = new Kosmetikhaus(muenzhaus, ablage, Kosmetikwandel.NICHTS, () -> zone,
                    () -> this.jetzt, () -> true);
            kasse.echte.eroeffne(ANNA);
            kasse.echte.gutschreiben(ANNA, 100L, Buchungsgrund.WECHSEL_GOLDMARK_HER);
        }

        Kosmetikhaus.Bescheid kauf(String posten) {
            return haus.kaufe(ANNA, posten, KEINE).bescheid();
        }

        boolean besitzt(String posten) {
            return ablage.echte().besitz(ANNA).stream()
                    .anyMatch(stueck -> stueck.posten().equals(posten));
        }
    }

    @Test
    @DisplayName("31ka-1 - in der Saison gekauft: GEKAUFT, abgebucht mit MUENZHAUS_KAUF")
    void inDerSaison() {
        Aufbau a = new Aufbau(ZoneOffset.UTC, "2026-12-15T12:00:00Z");
        assertEquals(Kosmetikhaus.Bescheid.BEREIT,
                a.haus.pruefe(ANNA, "titel-winter", KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT, a.kauf("titel-winter"));
        assertEquals(List.of("abbuchen 5 MUENZHAUS_KAUF"), a.kasse.mitschrift);
        assertTrue(a.besitzt("titel-winter"));
    }

    @Test
    @DisplayName("31ka-2 - ausser der Saison: AUSSER_SAISON, keine Buchung, kein Besitz,"
            + " die Ablage nicht beschrieben")
    void ausserDerSaison() {
        Aufbau a = new Aufbau(ZoneOffset.UTC, "2026-07-15T12:00:00Z");
        assertEquals(Kosmetikhaus.Bescheid.AUSSER_SAISON,
                a.haus.pruefe(ANNA, "titel-winter", KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.AUSSER_SAISON, a.kauf("titel-winter"));
        assertEquals(List.of(), a.kasse.mitschrift, "nichts gebucht");
        assertEquals(List.of(), a.ablage.schreibzugriffe(), "nichts gegriffen");
        assertFalse(a.besitzt("titel-winter"));
        // Derselbe Tag, ein Posten ohne Monate: der Riegel trifft nur die Saison.
        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT, a.kauf("titel-ganzjahr"));
    }

    @Test
    @DisplayName("31ka-3 - [12, 1]: am 31.12. und am 1.1. kaufbar, am 1.2. nicht")
    void ueberDenJahreswechsel() {
        for (String tag : List.of("2026-12-31T12:00:00Z", "2027-01-01T12:00:00Z")) {
            Aufbau a = new Aufbau(ZoneOffset.UTC, tag);
            assertEquals(Kosmetikhaus.Bescheid.GEKAUFT, a.kauf("titel-winter"), tag);
        }
        Aufbau februar = new Aufbau(ZoneOffset.UTC, "2027-02-01T12:00:00Z");
        assertEquals(Kosmetikhaus.Bescheid.AUSSER_SAISON, februar.kauf("titel-winter"));
    }

    @Test
    @DisplayName("31ka-4 - die Monatsgrenze zaehlt in der Zone des Servers, nicht in UTC")
    void monatsgrenzeInDerZone() {
        // 31.12. 23:30 UTC ist in Berlin schon der 1. Januar. [12] ist dort also NICHT
        // mehr kaufbar, in UTC noch. Die Erwartung kommt aus dem Kalender, nicht aus dem
        // Haus - und nur dieses Paar faengt eine vertauschte Zone.
        String grenze = "2026-12-31T23:30:00Z";
        Instant zeitpunkt = Instant.parse(grenze);
        assertEquals(1, LocalDate.ofInstant(zeitpunkt, BERLIN).getMonthValue(),
                "die Vorbedingung: in Berlin ist schon Januar");
        assertEquals(12, LocalDate.ofInstant(zeitpunkt, ZoneOffset.UTC).getMonthValue(),
                "die Vorbedingung: in UTC noch Dezember");
        assertEquals(Kosmetikhaus.Bescheid.AUSSER_SAISON,
                new Aufbau(BERLIN, grenze).kauf("titel-dezember"));
        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT,
                new Aufbau(ZoneOffset.UTC, grenze).kauf("titel-dezember"));
    }

    @Test
    @DisplayName("31ka-5 - ausser der Saison BESESSEN: anlegen und ablegen gehen")
    void besessenBleibtAnlegbar() {
        Aufbau a = new Aufbau(ZoneOffset.UTC, "2026-12-15T12:00:00Z");
        assertEquals(Kosmetikhaus.Bescheid.GEKAUFT, a.kauf("titel-winter"));
        a.jetzt = Instant.parse("2027-07-15T12:00:00Z");
        assertEquals(Kosmetikhaus.Bescheid.ABGELEGT,
                a.haus.lege(ANNA, "titel-winter", KEINE).bescheid());
        assertEquals(Kosmetikhaus.Bescheid.ANGELEGT,
                a.haus.trage(ANNA, "titel-winter", KEINE).bescheid());
        // Und die Tafel zeigt ihn als besessen - ausser der Saison, aber anlegbar.
        Kosmetikhaus.Zeile zeile = zeile(a, "titel-winter");
        assertTrue(zeile.besessen() && zeile.anlegbar() && zeile.angelegt());
        assertEquals(OptionalInt.of(12), zeile.wiederAb());
    }

    @Test
    @DisplayName("31ka-6 - die Tafel: wiederAb ist der naechste Monat nach heute")
    void tafelWiederAb() {
        Aufbau juli = new Aufbau(ZoneOffset.UTC, "2026-07-15T12:00:00Z");
        assertEquals(OptionalInt.of(12), zeile(juli, "titel-winter").wiederAb());
        assertEquals(OptionalInt.of(5), zeile(juli, "titel-mai").wiederAb());
        assertTrue(zeile(juli, "titel-ganzjahr").jetztKaufbar());
        Aufbau februar = new Aufbau(ZoneOffset.UTC, "2027-02-10T12:00:00Z");
        assertEquals(OptionalInt.of(12), zeile(februar, "titel-winter").wiederAb(),
                "nach Januar kommt Dezember, nicht der Januar desselben Jahres");
        Aufbau dezember = new Aufbau(ZoneOffset.UTC, "2026-12-10T12:00:00Z");
        assertTrue(zeile(dezember, "titel-winter").jetztKaufbar());
        assertEquals(OptionalInt.of(5), zeile(dezember, "titel-mai").wiederAb());
    }

    @Test
    @DisplayName("31ka-7 - nur-belohnung mit Monaten bleibt NUR_BELOHNUNG, auch in der Saison")
    void belohnungMitMonaten() {
        for (String tag : List.of("2027-05-10T12:00:00Z", "2027-07-10T12:00:00Z")) {
            Aufbau a = new Aufbau(ZoneOffset.UTC, tag);
            assertEquals(Kosmetikhaus.Bescheid.NUR_BELOHNUNG, a.kauf("titel-fundmai"), tag);
            assertEquals(List.of(), a.kasse.mitschrift, tag);
        }
    }

    @Test
    @DisplayName("31ka-8 - die Steuersperre bleibt: in der Saison mit Schuld STEUERSCHULD")
    void steuersperreBleibt() {
        Aufbau a = new Aufbau(ZoneOffset.UTC, "2026-12-15T12:00:00Z");
        a.haus.gibSteuersperre(GesperrteSteuer.spieler(ANNA));
        assertEquals(Kosmetikhaus.Bescheid.STEUERSCHULD, a.kauf("titel-winter"));
        assertEquals(List.of(), a.kasse.mitschrift);
        assertFalse(a.besitzt("titel-winter"));
    }

    @Test
    @DisplayName("31ka-9 - der Posten haelt seine Monate: Bereich, Reihenfolge, Gleichheit")
    void postenHaeltMonate() {
        for (int falsch : new int[] {0, 13, -1}) {
            assertThrows(IllegalArgumentException.class, () -> new Kosmetikposten("titel-x",
                    Kosmetikart.TITEL, 1L, Map.of(), new Kosmetikposten.Titel(), false,
                    Set.of(falsch)), "Monat " + falsch);
        }
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikposten("titel-x",
                Kosmetikart.TITEL, 1L, Map.of(), new Kosmetikposten.Titel(), false, null));
        Kosmetikposten winter = POSTEN.get(1);
        assertEquals(List.of(12, 1), List.copyOf(winter.monate()), "die Reihenfolge der Datei");
        assertEquals("[12, 1]", winter.monateText());
        assertTrue(POSTEN.get(0).ganzjaehrig());
        assertNotEquals(POSTEN.get(2), new Kosmetikposten("titel-dezember", Kosmetikart.TITEL,
                5L, Map.of(), new Kosmetikposten.Titel()), "die Monate zaehlen zur Gleichheit");
        assertTrue(winter.kaufbarAm(LocalDate.of(2027, 1, 31)));
        assertFalse(winter.kaufbarAm(LocalDate.of(2027, 2, 1)));
    }

    @Test
    @DisplayName("31ka-10 - ohne Zone kein Haus")
    void ohneZone() {
        Muenzhaus muenzhaus = new Muenzhaus(new Goldkasse(new Kassenattrappe(0L)),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE), (wer, gebraucht) -> Map.of(),
                new Speicherzug());
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikhaus(muenzhaus,
                new Kosmetikattrappe(), Kosmetikwandel.NICHTS, null, Instant::now, () -> true));
    }

    @Test
    @DisplayName("31ka-11 - die Vorgabe traegt die sieben Saisonposten mit ihren Monaten")
    void vorgabeSaison() {
        Map<String, String> erwartet = Map.of(
                "laufspur-schnee", "[12, 1]", "titel-winterwanderer", "[12]",
                "feuerwerk-silvester", "[12, 1]", "laufspur-bluete", "[4, 5]",
                "titel-maienkoenig", "[5]", "laufspur-irrlicht", "[10]",
                "titel-erntedank", "[9, 10]",
                // [08.12.2026, A2] die Sternschnuppe der Pfeilspur
                "pfeilspur-sternschnuppe", "[8]");
        Map<String, String> saison = Kosmetikwerte.VORGABE.posten().stream()
                .filter(posten -> !posten.ganzjaehrig())
                .collect(Collectors.toMap(Kosmetikposten::schluessel,
                        Kosmetikposten::monateText));
        assertEquals(erwartet, saison);
    }

    @Test
    @DisplayName("31ka-12 - geaenderte Monate nennt das Neuladen, gleiche schweigen")
    void neuladenNenntMonate() {
        var stand = new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitMuenzhaus(
                Muenzwerte.VORGABE.mitKosmetik(Kosmetikwerte.VORGABE.mitPosten(POSTEN))));
        List<Kosmetikposten> anders = new ArrayList<>(POSTEN);
        anders.set(1, new Kosmetikposten("titel-winter", Kosmetikart.TITEL, 5L, Map.of(),
                new Kosmetikposten.Titel(), false, monate(11, 12)));
        var geaendert = stand.uebernimm(Wirtschaftswerte.VORGABE.mitMuenzhaus(
                Muenzwerte.VORGABE.mitKosmetik(Kosmetikwerte.VORGABE.mitPosten(anders))))
                .geaendert();
        assertTrue(geaendert.contains("muenzhaus.kosmetik.posten.titel-winter.monate:"
                + " \"[12, 1]\" -> \"[11, 12]\""), "fehlt in " + geaendert);
        assertFalse(geaendert.stream().anyMatch(zeile -> zeile.contains("titel-mai.monate")),
                "gleiche Monate schweigen: " + geaendert);
    }

    private static Kosmetikhaus.Zeile zeile(Aufbau a, String posten) {
        return a.haus.tafel(ANNA, KEINE).orElseThrow().zeilen().stream()
                .filter(zeile -> zeile.posten().schluessel().equals(posten))
                .findFirst().orElseThrow();
    }
}
