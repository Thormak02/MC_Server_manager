package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftragsbuch.Bescheid;
import de.freimarken.kern.Auftragsbuch.Ergebnis;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Auftragsbrett - Lieferauftraege, Treuhand und Gebuehr (Bahn A, A8)")
class AuftragsbuchTest {

    private static final UUID GEBER = new UUID(0L, 11L);
    private static final UUID BERT = new UUID(0L, 12L);
    private static final UUID CARL = new UUID(0L, 13L);
    private static final long START = 10_000L;
    private static final String WEIZEN = "wheat|Weizen";

    /** Startguthaben > 0: eine Treuhand auf der Spielerkasse fiele sofort auf. */
    private final SpeicherKasse kasse = new SpeicherKasse(START);
    private final Treuhand treuhand = new Treuhand(new SpeicherKasse(0L));
    private final SpeicherAuftraege echt = new SpeicherAuftraege();
    private final AtomicInteger handel = new AtomicInteger(2);
    private final AtomicReference<Instant> jetzt =
            new AtomicReference<>(Instant.parse("2026-12-09T10:00:00Z"));
    private final Set<UUID> schuldner = new HashSet<>();
    /** Ist er gesetzt, liest das Buch diesen Stand statt des echten - ein Doppelklick. */
    private Auftrag eingefroren;

    private final Auftragsablage ablage = new Auftragsablage() {
        @Override
        public Auftrag lege(Auftrag neu) {
            return echt.lege(neu);
        }

        @Override
        public Optional<Auftrag> hole(long id) {
            return eingefroren != null ? Optional.of(eingefroren) : echt.hole(id);
        }

        @Override
        public List<Auftrag> offene() {
            return echt.offene();
        }

        @Override
        public List<Auftrag> offeneVon(UUID geber) {
            return echt.offeneVon(geber);
        }

        @Override
        public boolean liefere(long id, int bisher, UUID lieferer, int menge, long betrag,
                               boolean erledigt, Instant am) {
            return echt.liefere(id, bisher, lieferer, menge, betrag, erledigt, am);
        }

        @Override
        public boolean entferne(long id, int bisher, UUID nehmer, UUID team,
                                String grund) {
            return echt.entferne(id, bisher, nehmer, team, grund);
        }

        @Override
        public boolean schliesse(long id, int bisher, Auftrag.Zustand neu) {
            return echt.schliesse(id, bisher, neu);
        }

        @Override
        public boolean merkeUngelesen(long id, UUID geber) {
            return echt.merkeUngelesen(id, geber);
        }

        @Override
        public List<Auftrag> ungeleseneFuer(UUID geber) {
            return echt.ungeleseneFuer(geber);
        }

        @Override
        public boolean gelesen(long id, UUID geber, Auftrag.Zustand zustand) {
            return echt.gelesen(id, geber, zustand);
        }

        @Override
        public List<Auftrag> mitZustand(Auftrag.Zustand zustand) {
            return echt.mitZustand(zustand);
        }

        @Override
        public boolean nimmAn(long id, UUID nehmer) {
            return echt.nimmAn(id, nehmer);
        }

        @Override
        public boolean meldeFertig(long id, UUID nehmer, Instant am) {
            return echt.meldeFertig(id, nehmer, am);
        }

        @Override
        public boolean nimmAb(long id, UUID geber) {
            return echt.nimmAb(id, geber);
        }

        @Override
        public boolean laufeAb(long id, UUID nehmer) {
            return echt.laufeAb(id, nehmer);
        }

        @Override
        public boolean merkeNehmerUngelesen(long id, UUID nehmer) {
            return echt.merkeNehmerUngelesen(id, nehmer);
        }

        @Override
        public boolean streite(long id, UUID geber, String grund) {
            return echt.streite(id, geber, grund);
        }

        @Override
        public boolean entscheide(long id, UUID team, String vermerk) {
            return echt.entscheide(id, team, vermerk);
        }

        @Override
        public String vermerk(long id) {
            return echt.vermerk(id);
        }

        @Override
        public List<Auftrag> ungeleseneFuerNehmer(UUID nehmer) {
            return echt.ungeleseneFuerNehmer(nehmer);
        }

        @Override
        public boolean nehmerGelesen(long id, UUID nehmer, Auftrag.Zustand zustand) {
            return echt.nehmerGelesen(id, nehmer, zustand);
        }
    };

    private final Auftragsbuch buch = neuesBuch();

    private Auftragsbuch neuesBuch() {
        Auftragsbuch neu = new Auftragsbuch(ablage, kasse, treuhand, new Speicherzug(),
                () -> new Auftragswerte(true, 5, 0L, 100L, 14, 0), handel::get, jetzt::get);
        // Die Sperre kommt wie im Plugin ueber gibSteuersperre [A9].
        neu.gibSteuersperre(new Steuersperre() {
                    @Override
                    public boolean gesperrt(UUID spieler) {
                        return schuldner.contains(spieler);
                    }

                    @Override
                    public boolean stadtGesperrt(Parzelle stadt) {
                        return false;
                    }
                });
        return neu;
    }

    /** Die tragende Summe: was in der Treuhand liegt, ist genau die Summe aller Reste. */
    private void treuhandStimmt() {
        assertEquals(echt.alle().stream().mapToLong(Auftrag::rest).sum(), treuhand.stand(),
                echt.alle().toString());
    }

    private Auftrag stelleEin(int menge, long belohnung) {
        Ergebnis e = buch.einstellen(GEBER, WEIZEN, menge, belohnung, "Weizen fuer die Muehle");
        assertEquals(Bescheid.GUT, e.bescheid());
        treuhandStimmt();
        return e.auftrag();
    }

    @Test
    @DisplayName("31ka-70 - einstellen: Belohnung in die Treuhand, Gebuehr weg, beides beim Geber")
    void einstellen() {
        Auftrag a = stelleEin(10, 1_000L);
        assertEquals(50L, a.gebuehr());
        assertEquals(START - 1_050L, kasse.guthaben(GEBER));
        assertEquals(1_000L, treuhand.stand());
        assertEquals(Auftrag.Zustand.OFFEN, echt.hole(a.id()).orElseThrow().zustand());
    }

    @Test
    @DisplayName("31ka-71 - anteilig abgerundet, der Letzte bekommt den Rest; zu viel -> nur Rest")
    void anteilig() {
        Auftrag a = stelleEin(3, 1_000L);
        Ergebnis b = buch.liefern(BERT, a.id(), WEIZEN, 1);
        assertEquals(333L, b.betrag());
        treuhandStimmt();
        Ergebnis c = buch.liefern(CARL, a.id(), WEIZEN, 64);
        assertEquals(2, c.menge(), "zu viel: nur der Rest wird genommen");
        assertEquals(667L, c.betrag(), "der Letzte bekommt den ganzen Rest");
        treuhandStimmt();
        assertEquals(0L, treuhand.stand());
        assertEquals(START + 333L, kasse.guthaben(BERT));
        assertEquals(START + 667L, kasse.guthaben(CARL));
        assertEquals(Auftrag.Zustand.ERLEDIGT, echt.hole(a.id()).orElseThrow().zustand());
        assertEquals(Bescheid.NICHT_OFFEN, buch.liefern(BERT, a.id(), WEIZEN, 1).bescheid());
    }

    @Test
    @DisplayName("31ka-72 - der Geber liefert nie selbst; falsche Ware wird nicht genommen")
    void geberUndFalscheWare() {
        Auftrag a = stelleEin(2, 1_000L);
        assertEquals(Bescheid.EIGENER, buch.liefern(GEBER, a.id(), WEIZEN, 2).bescheid());
        assertEquals(Bescheid.FALSCHE_WARE,
                buch.liefern(BERT, a.id(), "wheat|Weizen ", 2).bescheid());
        assertEquals(START - 1_050L, kasse.guthaben(GEBER));
        assertEquals(START, kasse.guthaben(BERT));
        assertEquals(List.of(), echt.lieferungen());
        treuhandStimmt();
    }

    @Test
    @DisplayName("31ka-73 - Doppelklick: mit dem alten Stand zahlt liefern und zurueckziehen"
            + " nur einmal")
    void doppelklick() {
        // Ein zweiter offener Auftrag haelt Geld in der Treuhand: Ohne ihn fiele eine
        // Doppelzahlung schon an der leeren Treuhand auf und verdeckte den Riegel der Ablage.
        stelleEin(1, 5_000L);
        // Eine TEILlieferung: Der Auftrag bleibt offen, nur geliefert = bisher haelt den
        // zweiten Klick auf (und keine Pruefung der Zahlen im Auftrag selbst).
        Auftrag a = stelleEin(4, 1_000L);
        eingefroren = echt.hole(a.id()).orElseThrow();
        assertEquals(Bescheid.GUT, buch.liefern(BERT, a.id(), WEIZEN, 1).bescheid());
        assertEquals(Bescheid.VERALTET, buch.liefern(BERT, a.id(), WEIZEN, 1).bescheid());
        assertEquals(START + 250L, kasse.guthaben(BERT));
        assertEquals(1, echt.lieferungen().size());
        eingefroren = null;
        treuhandStimmt();

        Auftrag z = stelleEin(2, 500L);
        eingefroren = echt.hole(z.id()).orElseThrow();
        long vorher = kasse.guthaben(GEBER);
        assertEquals(Bescheid.GUT, buch.zurueckziehen(GEBER, z.id()).bescheid());
        assertEquals(Bescheid.VERALTET, buch.zurueckziehen(GEBER, z.id()).bescheid());
        assertEquals(vorher + 500L, kasse.guthaben(GEBER), "Gebuehr bleibt weg, Rest einmal");
        eingefroren = null;
        treuhandStimmt();
    }

    @Test
    @DisplayName("31ka-74 - Gebuehr unter der Handelsgebuehr: die hoehere gilt, aufgerundet")
    void gebuehr() {
        handel.set(7);
        Auftrag a = stelleEin(1, 1_010L);
        assertEquals(71L, a.gebuehr(), "7 % von 1010 = 70,7 -> 71");
        handel.set(3);
        assertEquals(51L, buch.gebuehr(1_001L), "5 % von 1001 = 50,05 -> 51");
        assertEquals(1L, new Auftragswerte(true, 1, 0L, 1L, 1, 0).gebuehr(1L, 0));
        assertEquals(0L, new Auftragswerte(true, 0, 0L, 1L, 1, 0).gebuehr(500L, 0));
        assertEquals(100L, new Auftragswerte(true, 5, 100L, 1L, 1, 0).gebuehr(100L, 0));
        assertEquals(new Auftragswerte(true, 5, 100L, 100L, 14, 0, 3, 3, 7), Auftragswerte.VORGABE);
    }

    @Test
    @DisplayName("31ka-75 - Steuerschuld sperrt das Einstellen, nie liefern, zurueckziehen,"
            + " Ablauf")
    void steuerschuld() {
        schuldner.add(GEBER);
        assertEquals(Bescheid.STEUERSCHULD,
                buch.einstellen(GEBER, WEIZEN, 2, 1_000L, "x").bescheid());
        assertEquals(START, kasse.guthaben(GEBER));
        assertEquals(List.of(), echt.alle());
        schuldner.clear();

        Auftrag a = stelleEin(2, 1_000L);
        Auftrag b = stelleEin(2, 1_000L);
        Auftrag c = stelleEin(2, 1_000L);
        schuldner.add(GEBER);
        schuldner.add(BERT);
        assertEquals(Bescheid.GUT, buch.liefern(BERT, a.id(), WEIZEN, 2).bescheid());
        assertEquals(Bescheid.GUT, buch.zurueckziehen(GEBER, b.id()).bescheid());
        jetzt.set(jetzt.get().plus(Duration.ofDays(15)));
        List<Ergebnis> abgelaufen = buch.ablaufen(jetzt.get());
        assertEquals(1, abgelaufen.size());
        assertEquals(Bescheid.GUT, abgelaufen.getFirst().bescheid());
        assertEquals(c.id(), abgelaufen.getFirst().auftrag().id());
        treuhandStimmt();
        assertEquals(0L, treuhand.stand());
    }

    @Test
    @DisplayName("31ka-76 - zu wenig Geld: nichts gebucht, kein Auftrag; genau gedeckt geht")
    void zuWenigGeld() {
        assertTrue(kasse.abbuchen(GEBER, START - 1_049L, Buchungsgrund.BETREIBER_ABZUG));
        Ergebnis e = buch.einstellen(GEBER, WEIZEN, 2, 1_000L, "x");
        assertEquals(Bescheid.ZU_WENIG_GELD, e.bescheid());
        assertEquals(1_050L, e.betrag());
        assertEquals(1_049L, kasse.guthaben(GEBER));
        assertEquals(0L, treuhand.stand());
        assertEquals(List.of(), echt.alle());
        assertEquals(Bescheid.ZU_KLEIN, buch.einstellen(GEBER, WEIZEN, 2, 99L, "x").bescheid());

        kasse.gutschreiben(GEBER, 1L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        stelleEin(2, 1_000L);
        assertEquals(0L, kasse.guthaben(GEBER));
    }

    @Test
    @DisplayName("31ka-77 - Ablauf zahlt den offenen Rest zurueck; danach liefert niemand mehr")
    void ablauf() {
        Auftrag a = stelleEin(3, 1_000L);
        assertEquals(333L, buch.liefern(BERT, a.id(), WEIZEN, 1).betrag());
        long vorher = kasse.guthaben(GEBER);
        jetzt.set(a.frist());
        assertEquals(Bescheid.ABGELAUFEN, buch.liefern(CARL, a.id(), WEIZEN, 1).bescheid());
        List<Ergebnis> e = buch.ablaufen(a.frist().minusMillis(1L));
        assertEquals(List.of(), e, "vor der Frist laeuft nichts ab");
        e = buch.ablaufen(a.frist());
        assertEquals(1, e.size());
        assertEquals(667L, e.getFirst().betrag());
        assertEquals(vorher + 667L, kasse.guthaben(GEBER));
        assertEquals(Auftrag.Zustand.ABGELAUFEN, echt.hole(a.id()).orElseThrow().zustand());
        assertEquals(List.of(), buch.ablaufen(a.frist()), "ein zweiter Lauf zahlt nichts");
        treuhandStimmt();
    }

    @Test
    @DisplayName("44j-21 - Verdienst-Haken vorratshaltung: genau einmal je ERFUELLTEM"
            + " Lieferauftrag, mit dem Lieferer der letzten Lieferung; Teillieferung,"
            + " Fehlversuch und ein werfender Haken aendern nichts")
    void erfuellungshaken() {
        List<UUID> gerufen = new java.util.ArrayList<>();
        List<String> waren = new java.util.ArrayList<>();
        buch.gibErfuellungshaken((lieferer, auftrag) -> {
            gerufen.add(lieferer);
            waren.add(auftrag.muster());
        });
        Auftrag a = stelleEin(3, 1_000L);
        assertEquals(Bescheid.GUT, buch.liefern(BERT, a.id(), WEIZEN, 1).bescheid());
        assertEquals(List.of(), gerufen, "eine Teillieferung erfuellt nichts");
        assertEquals(Bescheid.FALSCHE_WARE, buch.liefern(CARL, a.id(), "stone|Stein", 2)
                .bescheid());
        assertEquals(Bescheid.EIGENER, buch.liefern(GEBER, a.id(), WEIZEN, 2).bescheid());
        assertEquals(List.of(), gerufen, "Fehlversuche rufen nicht");

        assertEquals(Bescheid.GUT, buch.liefern(CARL, a.id(), WEIZEN, 64).bescheid());
        assertEquals(List.of(CARL), gerufen, "einmal, mit dem Lieferer der letzten Lieferung");
        assertEquals(List.of(WEIZEN), waren, "der Haken sieht die Ware");
        assertEquals(Bescheid.NICHT_OFFEN, buch.liefern(BERT, a.id(), WEIZEN, 1).bescheid());
        assertEquals(List.of(CARL), gerufen, "ein erledigter Auftrag ruft nicht noch einmal");

        buch.gibErfuellungshaken((lieferer, auftrag) -> {
            throw new IllegalStateException("44j");
        });
        Auftrag b = stelleEin(1, 1_000L);
        Ergebnis e = buch.liefern(BERT, b.id(), WEIZEN, 1);
        assertEquals(Bescheid.GUT, e.bescheid(), "der Wurf des Hakens aendert nichts");
        assertEquals(1_000L, e.betrag());
        assertEquals(START + 333L + 1_000L, kasse.guthaben(BERT));
        assertEquals(Auftrag.Zustand.ERLEDIGT, echt.hole(b.id()).orElseThrow().zustand());
        treuhandStimmt();
    }
}
