package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Abholgut;
import de.freimarken.kern.Abholstueck;
import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Auftragsablage;
import de.freimarken.kern.Auftragsbuch;
import de.freimarken.kern.Auftragswerte;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherAuftraege;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Steuersperre;
import de.freimarken.kern.Treuhand;
import de.freimarken.kern.Zug;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Auftragsbrett am Kontorschreiber [09.12.2026, E8, A9, Bahn A Runde 9]. */
@DisplayName("Auftragsbrett - Menue am Kontorschreiber (Bahn A)")
class AuftragmenueBahnATest {

    private static final UUID GEBER = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final String WEIZEN = "muster-weizen";
    private static final long START = 10_000L;

    private final AtomicReference<Instant> jetzt =
            new AtomicReference<>(Instant.parse("2026-12-09T20:00:00Z"));
    private final List<String> mitschrift = new ArrayList<>();
    private final Set<UUID> schuldner = new HashSet<>();
    /** 0: echter Zug; 1: Tat laeuft, dann Ungewiss; 2: Ungewiss ohne Tat. */
    private final AtomicInteger zugArt = new AtomicInteger();
    private SpeicherAuftraege echt;
    private SpeicherKasse kasse;
    private Treuhand treuhand;
    private SpeicherAbholfach fach;
    private Auftragsbuch buch;
    private Auftragmenue menue;
    private List<String> gesagt;
    private List<String> klagen;

    /** Die Ablage schreibt VOR jedem Aufruf mit (Lehre mitschrift-sieht-keinen-wurf). */
    private Auftragsablage mitschreibend() {
        return new Auftragsablage() {
            @Override
            public Auftrag lege(Auftrag neu) {
                return echt.lege(neu);
            }

            @Override
            public Optional<Auftrag> hole(long id) {
                return echt.hole(id);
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
                mitschrift.add("liefere " + menge);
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
    }

    @BeforeEach
    void frisch() {
        echt = new SpeicherAuftraege();
        kasse = new SpeicherKasse(START);
        treuhand = new Treuhand(new SpeicherKasse(0L));
        fach = new SpeicherAbholfach();
        Speicherzug speicherzug = new Speicherzug();
        Zug zug = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                return switch (zugArt.get()) {
                    case 1 -> {
                        speicherzug.fuehreAus(tat);
                        throw new Zug.Ungewiss(new IllegalStateException("probe"));
                    }
                    case 2 -> throw new Zug.Ungewiss(new IllegalStateException("probe"));
                    default -> speicherzug.fuehreAus(tat);
                };
            }
        };
        buch = new Auftragsbuch(mitschreibend(), kasse, treuhand, zug,
                () -> Auftragswerte.VORGABE, () -> 0, jetzt::get);
        buch.gibSteuersperre(new Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return schuldner.contains(spieler);
            }

            @Override
            public boolean stadtGesperrt(Parzelle stadt) {
                return false;
            }
        });
        gesagt = new ArrayList<>();
        klagen = new ArrayList<>();
        menue = new Auftragmenue(buch, fach, jetzt::get, b -> b + " M",
                muster -> new Auftragmenue.Bild("Weizen", "wheat"), (wer, satz, e) ->
                gesagt.add("an " + wer + ": " + satz), klagen::add);
    }

    private Auftragmenue.Sager sag() {
        return (satz, werte) -> gesagt.add(satz.toString());
    }

    /** Ein Rucksack mit {@code stueck} Weizen; nimm und gib schreiben in die Mitschrift. */
    private final class Probesack implements Auftragmenue.Rucksack {
        int stueck;
        final List<Abholgut> zurueck = new ArrayList<>();
        boolean voll;

        Probesack(int stueck) {
            this.stueck = stueck;
        }

        @Override
        public Auftragmenue.Ware nimm(String muster, int hoechstens) {
            mitschrift.add("nimm " + hoechstens);
            int n = WEIZEN.equals(muster) ? Math.min(stueck, hoechstens) : 0;
            stueck -= n;
            return new Auftragmenue.Ware(n, n == 0 ? List.of()
                    : List.of(new Abholgut(n + "x WHEAT", "stapel-" + n)));
        }

        @Override
        public List<Abholgut> gib(List<Abholgut> stapel) {
            mitschrift.add("gib " + stapel.size());
            if (voll) {
                return stapel;
            }
            zurueck.addAll(stapel);
            return List.of();
        }
    }

    private Auftrag stelleEin(int menge, long belohnung) {
        Auftragsbuch.Ergebnis e = buch.einstellen(GEBER, WEIZEN, menge, belohnung, "");
        assertEquals(Auftragsbuch.Bescheid.GUT, e.bescheid());
        return e.auftrag();
    }

    private List<String> herkuenfte(UUID wer) {
        return fach.fuerSpieler(wer).stream().map(Abholstueck::herkunft).toList();
    }

    @Test
    @DisplayName("31ka-80 - Liefern nimmt die Ware VOR dem Buchen; Erfolg: Ware ins Abholfach"
            + " des Gebers (auftrag:<nr>), Belohnung an den Lieferer")
    void wareZuerst() {
        Auftrag a = stelleEin(10, 1_000L);
        Probesack sack = new Probesack(64);
        menue.liefern(BERT, a, sack, sag());
        assertEquals(List.of("nimm 10", "liefere 10"), mitschrift);
        assertEquals(List.of("auftrag:" + a.id()), herkuenfte(GEBER));
        assertEquals(START + 1_000L, kasse.guthaben(BERT));
        assertEquals(List.of("an " + GEBER + ": AN_GEBER_GELIEFERT", "GELIEFERT"), gesagt);
        assertTrue(sack.zurueck.isEmpty());
    }

    @Test
    @DisplayName("31ka-81 - eine Absage des Buchs gibt genau die genommenen Stapel zurueck,"
            + " voller Rucksack: ins Abholfach des Lieferers")
    void absageGibtZurueck() {
        Auftrag a = stelleEin(10, 1_000L);
        jetzt.set(jetzt.get().plus(Duration.ofDays(15)));
        Probesack sack = new Probesack(4);
        menue.liefern(BERT, a, sack, sag());
        assertEquals(List.of("nimm 10", "gib 1"), mitschrift);
        assertEquals(List.of(new Abholgut("4x WHEAT", "stapel-4")), sack.zurueck);
        assertEquals(START, kasse.guthaben(BERT));
        assertEquals(List.of("ABGELAUFEN"), gesagt);

        mitschrift.clear();
        gesagt.clear();
        Probesack voll = new Probesack(4);
        voll.voll = true;
        menue.liefern(BERT, a, voll, sag());
        assertEquals(List.of("auftrag:" + a.id()), herkuenfte(BERT));
        assertEquals(List.of(), herkuenfte(GEBER));
        assertEquals(List.of("WARE_IM_FACH", "ABGELAUFEN"), gesagt);
    }

    @Test
    @DisplayName("31ka-82 - UNGEWISS, aber gebucht: frisch gelesen, Ware zum Geber, Satz"
            + " vielleicht gebucht")
    void ungewissGebucht() {
        Auftrag a = stelleEin(10, 1_000L);
        zugArt.set(1);
        Probesack sack = new Probesack(10);
        menue.liefern(BERT, a, sack, sag());
        assertEquals(List.of("auftrag:" + a.id()), herkuenfte(GEBER));
        assertTrue(sack.zurueck.isEmpty());
        assertEquals(List.of("an " + GEBER + ": AN_GEBER_GELIEFERT", "UNGEWISS"), gesagt);
        assertTrue(klagen.stream().anyMatch(k -> k.contains("frisch gelesen: gebucht")),
                klagen.toString());
    }

    @Test
    @DisplayName("31ka-83 - UNGEWISS und nicht gebucht: frisch gelesen, Ware zurueck an den"
            + " Lieferer, Satz vielleicht gebucht")
    void ungewissNichtGebucht() {
        Auftrag a = stelleEin(10, 1_000L);
        zugArt.set(2);
        Probesack sack = new Probesack(10);
        menue.liefern(BERT, a, sack, sag());
        assertEquals(List.of(), herkuenfte(GEBER));
        assertEquals(List.of(new Abholgut("10x WHEAT", "stapel-10")), sack.zurueck);
        assertEquals(List.of("UNGEWISS"), gesagt);
        assertTrue(klagen.stream().anyMatch(k -> k.contains("nicht gebucht, Ware zurueck")),
                klagen.toString());
    }

    @Test
    @DisplayName("31ka-84 - leere Hand und unbekanntes Material: Satz, kein Entwurf, nichts"
            + " gebucht")
    void unbekanntesMaterial() {
        assertFalse(menue.wareGewaehlt(GEBER, Optional.empty(), sag()));
        assertEquals(List.of("MATERIAL_UNBEKANNT"), gesagt);
        assertTrue(menue.entwurf(GEBER).isEmpty());
        assertNull(menue.seite(GEBER, "Kontorschreiber", Auftragmenue.EINSTELLEN_JA + "1100",
                () -> true, new Probesack(0), sag()));
        assertEquals(START, kasse.guthaben(GEBER));
        assertEquals(List.of(), echt.alle());
    }

    @Test
    @DisplayName("31ka-85 - Einstellen ueber Fenster und Ja-Seite: Preis im Namen, Doppelklick"
            + " bucht einmal; Steuerschuld sperrt nur das Einstellen")
    void einstellenUndSteuer() {
        assertTrue(menue.wareGewaehlt(GEBER, Optional.of(WEIZEN), sag()));
        assertFalse(menue.mengeGesetzt(GEBER, "-5", sag()));
        assertTrue(menue.mengeGesetzt(GEBER, "10", sag()));
        assertTrue(menue.belohnungGesetzt(GEBER, "1000", sag()));
        long preis = 1_000L + buch.gebuehr(1_000L);
        schuldner.add(GEBER);
        assertNull(menue.seite(GEBER, "K", Auftragmenue.EINSTELLEN_JA + preis, () -> true,
                new Probesack(0), sag()));
        assertEquals(START, kasse.guthaben(GEBER));
        assertTrue(menue.entwurf(GEBER).isPresent(), "Absage ohne Buchung laesst ihn stehen");
        schuldner.clear();
        menue.seite(GEBER, "K", Auftragmenue.EINSTELLEN_JA + (preis + 1), () -> true,
                new Probesack(0), sag());
        assertEquals(START, kasse.guthaben(GEBER));
        menue.seite(GEBER, "K", Auftragmenue.EINSTELLEN_JA + preis, () -> true,
                new Probesack(0), sag());
        menue.seite(GEBER, "K", Auftragmenue.EINSTELLEN_JA + preis, () -> true,
                new Probesack(0), sag());
        assertEquals(START - preis, kasse.guthaben(GEBER));
        assertEquals(1, echt.alle().size());
        assertEquals(List.of("UNGUELTIG", "STEUERSCHULD_KAUF", "NEUER_PREIS", "EINGESTELLT",
                "KEIN_ENTWURF"), gesagt);

        schuldner.add(BERT);
        gesagt.clear();
        menue.liefern(BERT, echt.alle().getFirst(), new Probesack(10), sag());
        assertEquals(START + 1_000L, kasse.guthaben(BERT));
        assertEquals("GELIEFERT", gesagt.getLast());
    }

    @Test
    @DisplayName("31ka-86 - Zurueckziehen ueber die Ja-Seite: Rest zurueck, die Gebuehr nicht")
    void zurueckziehen() {
        Auftrag a = stelleEin(10, 1_000L);
        long nachEinstellen = kasse.guthaben(GEBER);
        assertNull(menue.seite(GEBER, "K", Auftragmenue.ZURUECKZIEHEN_JA + a.id(),
                () -> false, new Probesack(0), sag()));
        assertEquals(nachEinstellen, kasse.guthaben(GEBER));
        menue.seite(GEBER, "K", Auftragmenue.ZURUECKZIEHEN_JA + a.id(), () -> true,
                new Probesack(0), sag());
        menue.seite(GEBER, "K", Auftragmenue.ZURUECKZIEHEN_JA + a.id(), () -> true,
                new Probesack(0), sag());
        assertEquals(nachEinstellen + 1_000L, kasse.guthaben(GEBER));
        assertEquals(List.of("FERN", "ZURUECKGEZOGEN", "NICHT_OFFEN"), gesagt);
        assertEquals(0L, treuhand.stand());
    }

    @Test
    @DisplayName("31ka-87 - die Ware-Naht weist Leihgaben und Spezialwerkzeug ab, als Muster"
            + " UND beim Nehmen (Quelltext)")
    void leihgabeAbgewiesen() {
        String roh = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("Auftragmenue.java"))
                .findFirst().orElseThrow());
        String flach = String.join(" ", roh.split("\\s+"));
        assertTrue(flach.contains("return stapel != null && !stapel.isEmpty()"
                + " && !Leihgaben.istLeihgabe(stapel) && !Werkzeugschutz.ist(stapel);"), flach);
        assertTrue(flach.contains("if (!leer && !nehmbar(hand)) {"
                + " sag.sag(AuftragSatz.WARE_GESPERRT, Einsatz.keine()); return null; }"));
        assertTrue(flach.contains("if (!nehmbar(s) || !vorbild.isSimilar(s)) { continue; }"));
    }

    @Test
    @DisplayName("31ka-88 - Verdrahtung in richteBahnAEin, eigener Ablauf-Takt ruft ablaufen,"
            + " nie am Bankfach-Mitlaeufer (Quelltext)")
    void verdrahtung() {
        String roh = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow());
        String bahn = koerper(roh, "private void richteBahnAEin() {");
        assertTrue(bahn.contains("richteAuftraegeEin();"), bahn);
        String ein = koerper(roh, "private void richteAuftraegeEin() {");
        assertTrue(ein.contains("new de.freimarken.kern.Treuhand(new MariaKasse(datenbank,"
                + " 0L));"), ein);
        assertTrue(ein.contains("new de.freimarken.kern.Treuhand(new SpeicherKasse(0L));"));
        assertTrue(ein.contains("auftragsbuch.gibSteuersperre(steuerweiche);"));
        assertTrue(ein.contains("wirtschaft.werte().spielerhandel().gebuehrProzent()"));
        assertTrue(ein.contains("auftragTaktLauf = getServer().getScheduler()"
                + ".runTaskTimer(this, this::auftragTakt,"), ein);
        assertTrue(ein.contains("ortsmenues.melde(\"auftragsbrett\","));
        assertFalse(ein.contains("Mitlaeufer"), ein);
        String takt = koerper(roh, "private void auftragTakt() {");
        assertTrue(takt.contains("buch.ablaufen(uhr.instant())"), takt);
        assertTrue(koerper(roh, "private void beendeBahnA() {")
                .contains("auftragTaktLauf.cancel();"));
    }

    private static String koerper(String roh, String kopf) {
        int anfang = roh.indexOf(kopf);
        assertTrue(anfang >= 0, kopf);
        int ende = roh.indexOf("\n    }\n", anfang);
        return String.join(" ", roh.substring(anfang, ende).split("\\s+"));
    }
}
