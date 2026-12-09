package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Marktwerbung [07.12.2026, C4]: Hervorhebung, Aushang, Verlaengern, Ablauf. */
class WerbebuchTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID TEAM = UUID.fromString("00000000-0000-0000-0000-0000000000ff");
    private static final Werbebuch.Stelle SHOP = new Werbebuch.Stelle("altfurt", -10, -60, 5);
    private static final Instant T0 = Instant.parse("2026-12-07T11:00:00Z");

    private final SpeicherWerbung ablage = new SpeicherWerbung();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final AtomicReference<Instant> jetzt = new AtomicReference<>(T0);
    // Eigene Zahlen, nicht die Vorgabe: Die Probe haengt nicht an der Preisliste.
    private Werbewerte werte = new Werbewerte(true, 100L, 10, 2, 300L, 3, 2, 13, 0);

    private Werbebuch buch() {
        return new Werbebuch(ablage, kasse, new Speicherzug(), () -> werte, jetzt::get);
    }

    private void geld(UUID wer, long betrag) {
        kasse.gutschreiben(wer, betrag, Buchungsgrund.TAGESBONUS);
    }

    private List<Long> werbebuchungen(UUID wer) {
        return kasse.verlauf(wer, 100).stream()
                .filter(b -> b.grund() == Buchungsgrund.WERBUNG)
                .sorted(java.util.Comparator.comparingLong(Buchung::id))
                .map(Buchung::betrag).toList();
    }

    private void spaeter(Duration d) {
        jetzt.set(jetzt.get().plus(d));
    }

    @Test
    @DisplayName("1 - Hervorhebung: Preis = Tage mal Tagessatz, genau EINE Buchung, Ende = jetzt + Tage")
    void hervorhebungEineBuchung() {
        geld(ANNA, 1_000L);
        Werbebuch b = buch();
        Werbebuch.Ergebnis frage = b.bieteMarkt(ANNA, SHOP, true, 3);
        assertEquals(Werbebuch.Bescheid.GUT, frage.bescheid());
        assertEquals(300L, frage.preis());
        assertTrue(werbebuchungen(ANNA).isEmpty(), "Fragen bucht nichts");
        Werbebuch.Ergebnis e = b.werbeMarkt(ANNA, SHOP, true, 3, 300L);
        assertEquals(Werbebuch.Bescheid.GUT, e.bescheid());
        assertEquals(List.of(-300L), werbebuchungen(ANNA));
        assertEquals(T0.plus(Duration.ofDays(3)), e.werbung().bis());
        assertEquals(1, b.tipps(w -> true).size());
    }

    @Test
    @DisplayName("Steuerschuld sperrt die Werbung - nichts gebucht [E3]")
    void steuerschuldSperrt() {
        geld(ANNA, 1_000L);
        Werbebuch b = buch();
        b.gibSteuersperre(GesperrteSteuer.spieler(ANNA));
        assertEquals(Werbebuch.Bescheid.STEUERSCHULD, b.werbeMarkt(ANNA, SHOP, true, 2, 200L)
                .bescheid());
        assertTrue(werbebuchungen(ANNA).isEmpty());
    }

    @Test
    @DisplayName("Steuerschuld: alle drei biete* sagen STEUERSCHULD, nichts gebucht; ohne Sperre GUT [F4]")
    void steuerschuldSperrtJedesAngebot() {
        geld(ANNA, 10_000L);
        Werbebuch b = buch();
        Werbung w = b.haengeAus(ANNA, "Eins", 1, 300L).werbung();
        List<Long> vorher = werbebuchungen(ANNA);
        b.gibSteuersperre(new NurBundkaufGesperrt(ANNA));
        assertEquals(Werbebuch.Bescheid.STEUERSCHULD, b.bieteMarkt(ANNA, SHOP, true, 3)
                .bescheid());
        assertEquals(Werbebuch.Bescheid.STEUERSCHULD, b.bieteAushang(ANNA, "Brot", 1)
                .bescheid());
        assertEquals(Werbebuch.Bescheid.STEUERSCHULD, b.bieteVerlaengern(ANNA, w.id(), 1)
                .bescheid());
        assertEquals(Werbebuch.Bescheid.STEUERSCHULD, b.verlaengere(ANNA, w.id(), 1, 300L)
                .bescheid());
        assertEquals(vorher, werbebuchungen(ANNA), "nichts gebucht");
        b.gibSteuersperre(Steuersperre.NIE);
        assertEquals(Werbebuch.Bescheid.GUT, b.bieteMarkt(ANNA, SHOP, true, 3).bescheid());
        assertEquals(Werbebuch.Bescheid.GUT, b.bieteAushang(ANNA, "Brot", 1).bescheid());
        assertEquals(Werbebuch.Bescheid.GUT, b.bieteVerlaengern(ANNA, w.id(), 1).bescheid());
    }

    @Test
    @DisplayName("2 - Fremder Shop, Null Tage, ueber der Hoechstdauer, Preis geaendert, zu wenig Geld: nichts gebucht")
    void absagen() {
        geld(ANNA, 150L);
        Werbebuch b = buch();
        assertEquals(Werbebuch.Bescheid.NICHT_DEIN_SHOP, b.werbeMarkt(ANNA, SHOP, false, 1,
                100L).bescheid());
        assertEquals(Werbebuch.Bescheid.UNGUELTIGE_DAUER, b.bieteMarkt(ANNA, SHOP, true, 0)
                .bescheid());
        assertEquals(Werbebuch.Bescheid.UNGUELTIGE_DAUER, b.bieteMarkt(ANNA, SHOP, true, 11)
                .bescheid());
        assertEquals(Werbebuch.Bescheid.NEUES_ANGEBOT, b.werbeMarkt(ANNA, SHOP, true, 1, 50L)
                .bescheid());
        assertEquals(Werbebuch.Bescheid.ZU_WENIG_GELD, b.werbeMarkt(ANNA, SHOP, true, 2, 200L)
                .bescheid());
        assertTrue(werbebuchungen(ANNA).isEmpty());
        assertTrue(b.tipps(w -> true).isEmpty());
        werte = new Werbewerte(false, 100L, 10, 2, 300L, 3, 2, 13, 0);
        assertEquals(Werbebuch.Bescheid.AUS, b.bieteMarkt(ANNA, SHOP, true, 1).bescheid());
    }

    @Test
    @DisplayName("3 - Verlaengern: ab dem alten Ende, EINE Zeile, je Bestellung eine Buchung, Deckel ab jetzt")
    void verlaengernMarkt() {
        geld(ANNA, 10_000L);
        Werbebuch b = buch();
        b.werbeMarkt(ANNA, SHOP, true, 4, 400L);
        spaeter(Duration.ofDays(1));
        Werbebuch.Ergebnis e = b.werbeMarkt(ANNA, SHOP, true, 2, 200L);
        assertEquals(Werbebuch.Bescheid.GUT, e.bescheid());
        assertEquals(T0.plus(Duration.ofDays(6)), e.bis());
        assertEquals(1, ablage.laufende(Werbebuch.MARKT, jetzt.get()).size());
        assertEquals(600L, ablage.laufende(Werbebuch.MARKT, jetzt.get()).get(0).bezahlt());
        assertEquals(List.of(-400L, -200L), werbebuchungen(ANNA));
        // Deckel ist jetzt(T0+1)+10 = T0+11: Ende T0+12 zu viel, T0+11 genau erlaubt.
        assertEquals(Werbebuch.Bescheid.UNGUELTIGE_DAUER, b.bieteMarkt(ANNA, SHOP, true, 6)
                .bescheid());
        assertEquals(Werbebuch.Bescheid.GUT, b.bieteMarkt(ANNA, SHOP, true, 5).bescheid());
    }

    @Test
    @DisplayName("4 - Ablauf: nach dem Ende kein Tipp mehr; der Ablauf-Lauf loescht erst nach der Aufbewahrung")
    void ablauf() {
        geld(ANNA, 1_000L);
        Werbebuch b = buch();
        b.werbeMarkt(ANNA, SHOP, true, 1, 100L);
        spaeter(Duration.ofDays(1).minusSeconds(1));
        assertEquals(1, b.tipps(w -> true).size());
        spaeter(Duration.ofSeconds(1));
        assertTrue(b.tipps(w -> true).isEmpty(), "genau am Ende abgelaufen");
        assertEquals(0, b.raeumeAb(), "noch aufbewahrt");
        spaeter(Werbebuch.AUFBEWAHRUNG.plusSeconds(1));
        assertEquals(1, b.raeumeAb());
        assertEquals(List.of(-100L), werbebuchungen(ANNA), "keine Erstattung beim Ablauf");
    }

    @Test
    @DisplayName("5 - Tipps: hoechstens markt-zeilen, bei mehr wechselnd je Minute (Uhr herein)")
    void tippsWechseln() {
        geld(ANNA, 10_000L);
        Werbebuch b = buch();
        for (int i = 0; i < 3; i++) {
            b.werbeMarkt(ANNA, new Werbebuch.Stelle("altfurt", i, -60, 0), true, 1, 100L);
        }
        jetzt.set(Instant.ofEpochSecond((T0.getEpochSecond() / 60L) * 60L));
        long minute = jetzt.get().getEpochSecond() / 60L;
        int start = (int) Math.floorMod(minute, 3L);
        assertEquals(List.of(start % 3, (start + 1) % 3),
                b.tipps(w -> true).stream().map(Werbung::x).toList());
        spaeter(Duration.ofMinutes(1));
        assertEquals(List.of((start + 1) % 3, (start + 2) % 3),
                b.tipps(w -> true).stream().map(Werbung::x).toList());
    }

    @Test
    @DisplayName("6 - Aushang: Text geprueft (leer, zu lang, spitze Klammer), Woche mal Preis, EINE Buchung")
    void aushangText() {
        geld(ANNA, 10_000L);
        Werbebuch b = buch();
        assertEquals(Werbebuch.Bescheid.OHNE_TEXT, b.bieteAushang(ANNA,
                Werbebuch.genormt("   "), 1).bescheid());
        assertEquals(Werbebuch.Bescheid.ZU_LANG, b.bieteAushang(ANNA,
                "Vierzehn Zeich", 1).bescheid());
        assertEquals(Werbebuch.Bescheid.FALSCHE_ZEICHEN, b.bieteAushang(ANNA,
                "<red>Brot", 1).bescheid());
        assertEquals(Werbebuch.Bescheid.FALSCHE_ZEICHEN, b.bieteAushang(ANNA,
                "Brot &c", 1).bescheid());
        assertEquals(Werbebuch.Bescheid.UNGUELTIGE_DAUER, b.bieteAushang(ANNA, "Brot", 4)
                .bescheid());
        assertEquals("Brot bei Anna", Werbebuch.genormt("  Brot   bei  Anna "));
        Werbebuch.Ergebnis e = b.haengeAus(ANNA, "Brot bei Anna", 2, 600L);
        assertEquals(Werbebuch.Bescheid.GUT, e.bescheid());
        assertEquals(List.of(-600L), werbebuchungen(ANNA));
        assertEquals(List.of("Brot bei Anna"), b.aushang().stream().map(Werbung::text)
                .toList());
    }

    @Test
    @DisplayName("7 - Volle Tafel: Absage mit dem naechsten freien Platz, nichts gebucht")
    void volleTafel() {
        geld(ANNA, 10_000L);
        geld(BERT, 10_000L);
        Werbebuch b = buch();
        b.haengeAus(ANNA, "Eins", 3, 900L);
        b.haengeAus(ANNA, "Zwei", 1, 300L);
        Werbebuch.Ergebnis e = b.haengeAus(BERT, "Drei", 1, 300L);
        assertEquals(Werbebuch.Bescheid.TAFEL_VOLL, e.bescheid());
        assertEquals(T0.plus(Duration.ofDays(7)), e.bis(), "die kuerzere Zeile endet zuerst");
        assertTrue(werbebuchungen(BERT).isEmpty());
        spaeter(Duration.ofDays(7));
        assertEquals(Werbebuch.Bescheid.GUT, b.haengeAus(BERT, "Drei", 1, 300L).bescheid());
    }

    @Test
    @DisplayName("8 - Aushang verlaengern: nur die eigene, ab dem alten Ende, Deckel, EINE Buchung")
    void aushangVerlaengern() {
        geld(ANNA, 10_000L);
        geld(BERT, 10_000L);
        Werbebuch b = buch();
        Werbung w = b.haengeAus(ANNA, "Eins", 1, 300L).werbung();
        assertEquals(Werbebuch.Bescheid.KEINE_WERBUNG, b.verlaengere(BERT, w.id(), 1, 300L)
                .bescheid());
        assertEquals(Werbebuch.Bescheid.UNGUELTIGE_DAUER, b.bieteVerlaengern(ANNA, w.id(), 3)
                .bescheid());
        Werbebuch.Ergebnis e = b.verlaengere(ANNA, w.id(), 2, 600L);
        assertEquals(Werbebuch.Bescheid.GUT, e.bescheid());
        assertEquals(T0.plus(Duration.ofDays(21)), b.aushang().get(0).bis());
        assertEquals(List.of(-300L, -600L), werbebuchungen(ANNA));
        assertTrue(werbebuchungen(BERT).isEmpty());
    }

    @Test
    @DisplayName("9 - Entfernen durch das Team: Zeile weg, keine Erstattung, zweites Entfernen nein")
    void entfernen() {
        geld(ANNA, 10_000L);
        Werbebuch b = buch();
        Werbung w = b.haengeAus(ANNA, "Eins", 1, 300L).werbung();
        assertTrue(b.entferne(w.id(), TEAM));
        assertTrue(b.aushang().isEmpty());
        assertFalse(b.entferne(w.id(), TEAM));
        assertEquals(List.of(-300L), werbebuchungen(ANNA));
        assertEquals(Werbebuch.Bescheid.KEINE_WERBUNG, b.bieteVerlaengern(ANNA, w.id(), 1)
                .bescheid(), "entfernt laesst sich nicht verlaengern");
    }

    @Test
    @DisplayName("10 - Verlaengern ist bedingt: eine inzwischen geaenderte Zeile bucht nichts")
    void verlaengernVeraltet() {
        geld(ANNA, 10_000L);
        Werbebuch b = buch();
        Werbung w = b.haengeAus(ANNA, "Eins", 1, 300L).werbung();
        Werbebuch.Ergebnis frage = b.bieteVerlaengern(ANNA, w.id(), 1);
        assertTrue(ablage.verlaengere(w, w.bis().plusSeconds(1), w.bezahlt()));
        Werbebuch.Ergebnis e = buchMitAlterFrage(frage);
        assertEquals(Werbebuch.Bescheid.VERALTET, e.bescheid());
        assertEquals(List.of(-300L), werbebuchungen(ANNA));
    }

    @Test
    @DisplayName("11 - Tipps: erst filtern, dann rotieren - eine tote Zeile im Fenster kostet keinen Platz")
    void tippsFilternVorDemFenster() {
        geld(ANNA, 10_000L);
        Werbebuch b = buch();
        for (int i = 0; i < 3; i++) {
            b.werbeMarkt(ANNA, new Werbebuch.Stelle("altfurt", i, -60, 0), true, 1, 100L);
        }
        // Die Uhr so, dass das Fenster ueber ALLEN drei Zeilen bei der toten (x = 0) beginnt:
        // Ohne Filter vor dem Fenster kaeme nur EINE lebende Zeile heraus.
        long minute = (T0.getEpochSecond() / 60L / 3L) * 3L;
        jetzt.set(Instant.ofEpochSecond(minute * 60L));
        assertEquals(0L, Math.floorMod(minute, 3L), "Vorbedingung: Fenster beginnt bei x = 0");
        List<Integer> gezeigt = b.tipps(w -> w.x() != 0).stream().map(Werbung::x).toList();
        assertEquals(2, gezeigt.size(), gezeigt.toString());
        assertFalse(gezeigt.contains(0));
    }

    @Test
    @DisplayName("12 - Aushang je Spieler: Deckel fuer Neubuchungen, Verlaengern bleibt frei, 0 = ohne Deckel")
    void aushangJeSpieler() {
        werte = new Werbewerte(true, 100L, 10, 2, 300L, 3, 5, 13, 1);
        geld(ANNA, 10_000L);
        geld(BERT, 10_000L);
        Werbebuch b = buch();
        Werbung w = b.haengeAus(ANNA, "Eins", 1, 300L).werbung();
        Werbebuch.Ergebnis zwei = b.haengeAus(ANNA, "Zwei", 1, 300L);
        assertEquals(Werbebuch.Bescheid.ZU_VIELE, zwei.bescheid());
        assertEquals(List.of(-300L), werbebuchungen(ANNA), "die Absage bucht nichts");
        assertEquals(Werbebuch.Bescheid.GUT, b.haengeAus(BERT, "Drei", 1, 300L).bescheid(),
                "der Deckel gilt je Spieler, nicht fuer die Tafel");
        assertEquals(Werbebuch.Bescheid.GUT, b.verlaengere(ANNA, w.id(), 1, 300L).bescheid());
        werte = new Werbewerte(true, 100L, 10, 2, 300L, 3, 5, 13, 0);
        assertEquals(Werbebuch.Bescheid.GUT, b.haengeAus(ANNA, "Zwei", 1, 300L).bescheid());
    }

    @Test
    @DisplayName("13 - Entfernen trifft nur Aushangzeilen: eine Markt-Hervorhebung laeuft weiter")
    void entfernenNurAushang() {
        geld(ANNA, 10_000L);
        Werbebuch b = buch();
        Werbung m = b.werbeMarkt(ANNA, SHOP, true, 2, 200L).werbung();
        assertFalse(b.entferne(m.id(), TEAM));
        assertEquals(List.of(m.id()), b.tipps(w -> true).stream().map(Werbung::id).toList());
    }

    /** Bucht mit einer Frage, die vor der Aenderung der Zeile gestellt wurde. */
    private Werbebuch.Ergebnis buchMitAlterFrage(Werbebuch.Ergebnis frage) {
        Werbeablage alt = new Werbeablage() {
            @Override
            public List<Werbung> laufende(String art, Instant j) {
                return List.of(frage.werbung());
            }

            @Override
            public Werbung lege(Werbung neu) {
                return ablage.lege(neu);
            }

            @Override
            public boolean verlaengere(Werbung a, Instant bis, long bezahlt) {
                return ablage.verlaengere(a, bis, bezahlt);
            }

            @Override
            public boolean entferne(long id, String art, UUID team) {
                return ablage.entferne(id, art, team);
            }

            @Override
            public int raeumeAb(Instant vor) {
                return ablage.raeumeAb(vor);
            }
        };
        return new Werbebuch(alt, kasse, new Speicherzug(), () -> werte, jetzt::get)
                .verlaengere(ANNA, frage.werbung().id(), 1, frage.preis());
    }
}
