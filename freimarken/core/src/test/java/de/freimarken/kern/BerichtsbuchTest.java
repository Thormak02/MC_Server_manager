package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BerichtsbuchTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    /** Der Tag vor der ersten Woche. */
    private static final LocalDate START = LocalDate.of(2026, 12, 6);
    private static final LocalDate SONNTAG = START.plusWeeks(1);

    private static final UUID STADT = new UUID(0L, 99L);

    private final SpeicherBericht ablage = new SpeicherBericht();
    private final List<Berichtsbuch.Abschluss> gemeldet = new ArrayList<>();
    private Berichtsbuch buch = new Berichtsbuch(ablage, gemeldet::add);

    /** Montag, der 7. Dezember, um neun: Die Startzeile steht, die erste Woche laeuft. */
    @BeforeEach
    void beginne() {
        buche(1, 7, 1, "eroeffnung", 1_000L);
        assertEquals(Optional.empty(), takt(7, 9));
    }

    /** Ein Augenblick im Dezember 2026, in Ortszeit. */
    private static Instant am(int tag, int stunde) {
        return LocalDateTime.of(2026, 12, 1, 0, 0).plusDays(tag - 1L).plusHours(stunde)
                .atZone(BERLIN).toInstant();
    }

    private long buche(int spieler, int tag, int stunde, String grund, long betrag) {
        return ablage.buche(new UUID(0L, spieler), am(tag, stunde), grund, betrag);
    }

    /** Was dieser Takt abschliesst. */
    private Optional<Berichtsbuch.Abschluss> takt(Instant jetzt) {
        gemeldet.clear();
        buch.takt(jetzt, BERLIN, 3);
        return gemeldet.stream().findFirst();
    }

    private Optional<Berichtsbuch.Abschluss> takt(int tag, int stunde) {
        return takt(am(tag, stunde));
    }

    private void handle(int kaeufer, int verkaeufer, long preis) {
        buche(kaeufer, 8, 1, "shop_gekauft", -preis);
        buche(verkaeufer, 8, 1, "shop_verkauft", preis);
    }

    /**
     * In dieser Woche liesse sich ein Konto ausrechnen: Sie bleibt offen, bis drei Spieler Lohn
     * haben, und dann steht dessen Betrag nur mit ihrem zusammen da.
     */
    private void bleibtOffen(long einzelner, Map<Wirtschaftsgruppe, Long> daneben) {
        assertEquals(Optional.empty(), takt(14, 1), () -> ablage.gruppen(SONNTAG).toString());

        arbeite(15);
        assertEquals(0L, takt(21, 1).orElseThrow().ungebucht());
        Map<Wirtschaftsgruppe, Long> erwartet = new EnumMap<>(Wirtschaftsgruppe.class);
        erwartet.putAll(daneben);
        erwartet.put(Wirtschaftsgruppe.SONSTIGES, einzelner + 600L);
        assertEquals(erwartet, ablage.gruppen(SONNTAG.plusWeeks(1)));
    }

    /** Drei Spieler bekommen Lohn, zusammen 600. */
    private void arbeite(int tag) {
        buche(1, tag, 12, "beruf_verdienst", 100L);
        buche(2, tag, 12, "beruf_verdienst", 200L);
        buche(3, tag, 12, "beruf_verdienst", 300L);
    }

    /** Dieselbe Ablage; die genannte Methode wirft EINMAL, vorher oder nachdem sie wirkte. */
    private Berichtsbuch gestoert(String methode, boolean danach) {
        boolean[] offen = {true};
        return new Berichtsbuch((Berichtsablage) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {Berichtsablage.class},
                (sicht, aufruf, werte) -> {
                    boolean wirft = offen[0] && aufruf.getName().equals(methode);
                    offen[0] &= !wirft;
                    if (wirft && !danach) {
                        throw new IllegalStateException("Probe");
                    }
                    Object antwort;
                    try {
                        antwort = aufruf.invoke(ablage, werte);
                    } catch (InvocationTargetException fehler) {
                        throw fehler.getCause();
                    }
                    if (wirft) {
                        throw new Zug.Ungewiss(new IllegalStateException("Probe"));
                    }
                    return antwort;
                }), gemeldet::add);
    }

    @Test
    @DisplayName("Der Anfang ist eine Zeile fuer gestern, ohne Gruppen und ohne junge Buchungen")
    void anfang() {
        SpeicherBericht leer = new SpeicherBericht();
        leer.warTaetig(STADT, START);
        leer.buche(STADT, am(7, 8), "eroeffnung", 1_000L);
        leer.buche(STADT, am(7, 9).minus(Duration.ofMinutes(10)), "tagesbonus", 5L);
        leer.buche(STADT, am(7, 9).minus(Duration.ofMinutes(9)), "tagesbonus", 70L);

        new Berichtsbuch(leer, gemeldet::add).takt(am(7, 9), BERLIN, 3);

        assertEquals(List.of(), gemeldet);

        assertEquals(new Wirtschaftswoche(START, START, 1_005L, 1, 2L),
                leer.letzteWoche().orElseThrow());
        assertEquals(Map.of(), leer.gruppen(START));
    }

    @Test
    @DisplayName("Eine Woche reicht in Ortszeit von Montag bis Sonntag und schliesst einmal ab")
    void eineWoche() {
        arbeite(7);
        long letzte = buche(1, 13, 23, "laden_miete", -40L);
        buche(2, 14, 0, "beruf_verdienst", 1_000_000L);
        ablage.warTaetig(STADT, SONNTAG.minusDays(6));
        ablage.warTaetig(STADT, START);

        assertEquals(Optional.empty(), takt(10, 12));
        assertEquals(Optional.empty(), takt(am(14, 0).plusSeconds(599L)),
                "eine Buchung von 23:59 kann noch offen sein");
        Berichtsbuch.Abschluss abschluss = takt(am(14, 0).plusSeconds(600L)).orElseThrow();

        assertEquals(new Wirtschaftswoche(SONNTAG.minusDays(6), SONNTAG, 1_560L, 1, letzte),
                abschluss.woche());
        assertEquals(abschluss.woche(), ablage.letzteWoche().orElseThrow());
        assertEquals(0L, abschluss.ungebucht());
        assertEquals(Set.of(), abschluss.unbekannte());
        assertEquals(Map.of(Wirtschaftsgruppe.SONSTIGES, 560L), ablage.gruppen(SONNTAG));
        assertEquals(Optional.empty(), takt(14, 2));
    }

    @Test
    @DisplayName("Was am Ende der Woche liegen blieb, zaehlt in der naechsten")
    void naechsteWoche() {
        arbeite(7);
        buche(1, 14, 0, "beruf_verdienst", 7L);
        // Eine Nummer spaeter, aber frueher gebucht: Auch sie geht nicht verloren.
        buche(2, 13, 23, "beruf_verdienst", 8L);
        buche(3, 14, 1, "beruf_verdienst", 9L);

        assertTrue(takt(15, 0).isPresent());
        assertEquals(0L, takt(21, 1).orElseThrow().ungebucht());

        assertEquals(Map.of(Wirtschaftsgruppe.ARBEIT, 600L), ablage.gruppen(SONNTAG));
        assertEquals(Map.of(Wirtschaftsgruppe.ARBEIT, 24L), ablage.gruppen(SONNTAG.plusWeeks(1)));
        assertEquals(SONNTAG.plusDays(1), ablage.letzteWoche().orElseThrow().von());
    }

    @Test
    @DisplayName("Wer untereinander handelt, verdeckt den EINEN Kunden des Bundes nicht")
    void handelVerdecktNicht() {
        handle(2, 1, 100L);
        handle(1, 3, 20L);
        buche(3, 8, 1, "bundshop_gekauft", -5_000L);

        bleibtOffen(-5_000L, Map.of());
    }

    @Test
    @DisplayName("Auch zwei nicht, wo jeder den anderen ausrechnete - und der Grund ist egal")
    void handelVerdecktAuchZweiNicht() {
        handle(2, 1, 100L);
        buche(3, 8, 1, "shop_gekauft", -5_000L);
        buche(4, 8, 1, "shop_gekauft", -700L);

        bleibtOffen(-5_700L, Map.of());
    }

    @Test
    @DisplayName("Drei neue Spieler mit Startguthaben und Tagesbonus verdecken keinen Verkauf")
    void bekanntesVerdecktNicht() {
        for (int spieler = 1; spieler <= 3; spieler++) {
            buche(spieler, 8, 1, "eroeffnung", 50_000L);
            buche(spieler, 8, 1, "tagesbonus", 500L);
        }
        buche(3, 8, 1, "bundesmarkt_verkauf", 1_234L);

        bleibtOffen(1_234L, Map.of(Wirtschaftsgruppe.ANFANG, 150_000L,
                Wirtschaftsgruppe.BONUS, 1_500L));
    }

    @Test
    @DisplayName("Land, Miete und Kaution auch nicht: Die Preise stehen in der config.yml")
    void festpreiseVerdeckenNicht() {
        for (int spieler = 1; spieler <= 3; spieler++) {
            buche(spieler, 8, 1, "werder_gekauft", -75_000L);
            buche(spieler, 8, 1, "laden_miete", -500L);
            buche(spieler, 8, 1, "laden_kaution", -5_000L);
        }
        buche(3, 8, 1, "bundesmarkt_verkauf", 1_234L);

        bleibtOffen(1_234L, Map.of(Wirtschaftsgruppe.BODEN, -225_000L,
                Wirtschaftsgruppe.LAEDEN, -1_500L, Wirtschaftsgruppe.KAUTION, -15_000L));
    }

    @Test
    @DisplayName("Was die einzige Stadtkasse einnimmt, steht nie fuer sich")
    void stadtkasse() {
        ablage.gruendeStadt(STADT);
        ablage.buche(STADT, am(8, 1), "eroeffnung", 0L);
        for (int spieler = 1; spieler <= 3; spieler++) {
            buche(spieler, 8, 1, "freistadt_ladengebuehr", -250L * spieler);
            ablage.buche(STADT, am(8, 1), "stadtkasse_ladengebuehr", 250L * spieler);
            buche(spieler, 8, 1, "werder_gekauft", -75_000L);
        }
        buche(4, 8, 1, "grundstueck_gekauft", -9_000L);
        buche(5, 8, 1, "grundstueck_verkauft", 9_000L);
        buche(5, 8, 1, "grundstueck_gebuehr", -450L);
        ablage.buche(STADT, am(8, 1), "stadtkasse_gebuehr", 450L);

        bleibtOffen(-1_950L, Map.of(Wirtschaftsgruppe.BODEN, -225_000L));
    }

    @Test
    @DisplayName("Handel nur unter Spielern haelt keine Woche offen")
    void umlaufStoertNicht() {
        handle(1, 2, 100L);
        arbeite(8);

        assertTrue(takt(14, 1).isPresent());
        assertEquals(Map.of(Wirtschaftsgruppe.ARBEIT, 600L), ablage.gruppen(SONNTAG));
    }

    @Test
    @DisplayName("Reicht es nicht, laeuft der Zeitraum eine Woche weiter - auch ueber den Neustart")
    void laeuftWeiter() {
        buche(1, 8, 1, "beruf_verdienst", 10L);
        buche(2, 8, 1, "beruf_verdienst", 20L);
        assertEquals(Optional.empty(), takt(14, 1));
        assertEquals(Optional.empty(), takt(14, 2));
        buche(3, 15, 1, "beruf_verdienst", 30L);
        assertEquals(Optional.empty(), takt(16, 1));

        Berichtsbuch alt = buch;
        buch = new Berichtsbuch(ablage, gemeldet::add);
        assertEquals(Optional.empty(), takt(16, 1));
        assertEquals(Optional.empty(), takt(20, 1));
        Wirtschaftswoche woche = takt(21, 1).orElseThrow().woche();

        assertEquals(SONNTAG.minusDays(6), woche.von());
        assertEquals(SONNTAG.plusWeeks(1), woche.bis());
        assertEquals(Map.of(Wirtschaftsgruppe.ARBEIT, 60L), ablage.gruppen(woche.bis()));

        buch = alt;
        assertThrows(IllegalStateException.class, () -> takt(21, 1),
                "der alte Lauf schreibt sie nicht noch einmal ...");
        assertEquals(Optional.empty(), takt(21, 1), "... und faengt danach hinter ihr an");
    }

    @Test
    @DisplayName("Ein Neustart mitten in der Woche ergibt dieselbe Zeile")
    void neustart() {
        arbeite(7);
        takt(9, 1);
        buch = new Berichtsbuch(ablage, gemeldet::add);
        arbeite(9);
        takt(10, 1);

        assertEquals(0L, takt(14, 1).orElseThrow().ungebucht());
        assertEquals(Map.of(Wirtschaftsgruppe.ARBEIT, 1_200L), ablage.gruppen(SONNTAG));
    }

    @Test
    @DisplayName("Nach einem Wurf an jeder Stelle zaehlt nichts doppelt und fehlt nichts")
    void wurf() {
        int woche = 0;
        for (String methode : List.of("buchungenNach", "geldmengeNach", "aktive", "schliesseAb")) {
            for (boolean danach : new boolean[] {false, true}) {
                int montag = 7 + 7 * woche;
                arbeite(montag);
                arbeite(montag + 1);
                Berichtsbuch gestoert = gestoert(methode, danach);
                assertThrows(IllegalStateException.class, () -> {
                    gestoert.takt(am(montag + 2, 0), BERLIN, 3);
                    gestoert.takt(am(montag + 7, 1), BERLIN, 3);
                });
                gestoert.takt(am(montag + 7, 1), BERLIN, 3);

                LocalDate bis = SONNTAG.plusWeeks(woche++);
                assertEquals(bis, ablage.letzteWoche().orElseThrow().bis(), methode + danach);
                assertEquals(Map.of(Wirtschaftsgruppe.ARBEIT, 1_200L), ablage.gruppen(bis),
                        methode + danach);
            }
        }
    }

    @Test
    @DisplayName("Mehr Buchungen, als ein Takt liest: Die Woche schliesst erst, wenn alle da sind")
    void vieleBuchungen() {
        for (int i = 0; i < Berichtsbuch.JE_TAKT + 1; i++) {
            buche(1 + i % 3, 8, 1, "beruf_verdienst", 1L);
        }
        assertEquals(Optional.empty(), takt(14, 1));
        assertTrue(takt(14, 1).isPresent());
        assertEquals(Map.of(Wirtschaftsgruppe.ARBEIT, Berichtsbuch.JE_TAKT + 1L),
                ablage.gruppen(SONNTAG));
    }

    @Test
    @DisplayName("Der Abschluss nennt unbekannte Gruende und Geld ohne Buchung")
    void auffaelliges() {
        buche(1, 8, 1, "gibt_es_noch_nicht", 30L);
        arbeite(8);
        ablage.aendereOhneBuchung(new UUID(0L, 1L), 77L);

        Berichtsbuch.Abschluss abschluss = takt(14, 1).orElseThrow();

        assertEquals(Map.of(Wirtschaftsgruppe.SONSTIGES, 630L), ablage.gruppen(SONNTAG));
        assertEquals(Set.of("gibt_es_noch_nicht"), abschluss.unbekannte());
        assertEquals(77L, abschluss.ungebucht());
    }

    @Test
    @DisplayName("Ein unbekannter Grund verdeckt niemanden: Er kann eine Umbuchung sein")
    void unbekanntesVerdecktNicht() {
        buche(1, 8, 1, "gibt_es_noch_nicht", -40L);
        buche(2, 8, 1, "gibt_es_noch_nicht", 90L);
        buche(3, 8, 1, "bundesmarkt_verkauf", 1_234L);

        bleibtOffen(1_284L, Map.of());
    }

    @Test
    @DisplayName("Der Abschluss ist gemeldet, bevor er geschrieben ist - sonst kaeme er nie")
    void erstGemeldet() {
        buche(1, 8, 1, "gibt_es_noch_nicht", 30L);
        arbeite(8);
        ablage.aendereOhneBuchung(new UUID(0L, 1L), 77L);
        buch = gestoert("schliesseAb", true);

        assertThrows(Zug.Ungewiss.class, () -> takt(14, 1));

        assertEquals(List.of(77L), gemeldet.stream().map(Berichtsbuch.Abschluss::ungebucht)
                .toList());
        assertEquals(Set.of("gibt_es_noch_nicht"), gemeldet.getFirst().unbekannte());
        assertEquals(Optional.empty(), takt(14, 2), "die Woche steht schon da");
    }
}
