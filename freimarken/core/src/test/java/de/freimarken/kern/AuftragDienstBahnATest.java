package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftragsbuch.Bescheid;
import de.freimarken.kern.Auftragsbuch.Ergebnis;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Dienstauftraege, Kern ohne Bedienung [09.12.2026, A12, E8]: Wechsel nur aus dem bisherigen
 * Zustand, Abnahmefrist ueber dieselbe Methode wie abnehmen.
 */
@DisplayName("Auftragsbrett - Dienstauftraege, Kern (Bahn A, A12)")
class AuftragDienstBahnATest {

    private static final UUID GEBER = new UUID(0L, 31L);
    private static final UUID NEHMER = new UUID(0L, 32L);
    private static final UUID CARL = new UUID(0L, 33L);
    private static final long START = 10_000L;

    private final SpeicherKasse kasse = new SpeicherKasse(START);
    private final Treuhand treuhand = new Treuhand(new SpeicherKasse(0L));
    private final SpeicherAuftraege echt = new SpeicherAuftraege();
    private final AtomicReference<Instant> jetzt =
            new AtomicReference<>(Instant.parse("2026-12-09T10:00:00Z"));
    private final Set<UUID> schuldner = new HashSet<>();
    /** Ist er gesetzt, liest das Buch diesen Stand statt des echten - ein Doppelklick. */
    private Auftrag eingefroren;
    /** Ist er gesetzt, wirft der Zug nach der Tat "ungewiss". */
    private boolean ungewiss;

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

    private final Zug zug = new Zug() {
        private final Speicherzug innen = new Speicherzug();

        @Override
        public <T> T fuehreAus(Supplier<T> tat) {
            T ergebnis = innen.fuehreAus(tat);
            if (ungewiss) {
                throw new Zug.Ungewiss(new IllegalStateException("Probe"));
            }
            return ergebnis;
        }
    };

    private final Auftragsbuch buch = neuesBuch();
    private static final UUID TEAM = new UUID(0L, 34L);
    /** Mitschrift des Meldehakens - VOR einem moeglichen Wurf geschrieben. */
    private final List<String> meldungen = new ArrayList<>();
    private final List<String> klagen = new ArrayList<>();
    private boolean meldungWirft;

    {
        buch.gibStreitmelder((melder, betroffener, grund) -> {
            meldungen.add(melder + " " + betroffener + " " + grund);
            if (meldungWirft) {
                throw new IllegalStateException("Meldungen gestoert");
            }
        }, klagen::add);
    }

    private Auftragsbuch neuesBuch() {
        Auftragsbuch neu = new Auftragsbuch(ablage, kasse, treuhand, zug,
                () -> new Auftragswerte(true, 5, 0L, 100L, 14, 0, 3), () -> 2, jetzt::get);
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

    private Auftrag dienst() {
        Ergebnis e = buch.einstellenDienst(GEBER, 1_000L, "Zaun am Hof streichen");
        assertEquals(Bescheid.GUT, e.bescheid());
        treuhandStimmt();
        return e.auftrag();
    }

    private Auftrag fertigerDienst() {
        Auftrag a = dienst();
        assertEquals(Bescheid.GUT, buch.annehmen(NEHMER, a.id()).bescheid());
        assertEquals(Bescheid.GUT, buch.fertigMelden(NEHMER, a.id()).bescheid());
        return echt.hole(a.id()).orElseThrow();
    }

    @Test
    @DisplayName("31kb-07 - Dienst einstellen ueber den bestehenden Weg: Treuhand, Gebuehr,"
            + " Steuersperre; menge 0, kein muster; das Brett zeigt ihn (seit A24)")
    void einstellen() {
        Auftrag a = dienst();
        assertEquals(Auftrag.DIENST, a.art());
        assertEquals(0, a.menge());
        assertNull(a.muster());
        assertNull(a.nehmer());
        assertEquals(1_000L, treuhand.stand());
        assertEquals(START - 1_000L - 50L, kasse.guthaben(GEBER));
        assertEquals(List.of(a), buch.offene(), "seit A24 haengt der Dienst am Brett");
        assertEquals(List.of(a), echt.offene());

        schuldner.add(GEBER);
        assertEquals(Bescheid.STEUERSCHULD,
                buch.einstellenDienst(GEBER, 1_000L, "noch einer").bescheid());
        assertEquals(1, echt.alle().size());
        treuhandStimmt();
        assertThrows(IllegalArgumentException.class, () -> new Auftrag(0L, GEBER,
                Auftrag.DIENST, "wheat|Weizen", 0, 0, "x", 1L, 1L, 0L, Auftrag.Zustand.OFFEN,
                jetzt.get(), jetzt.get()), "ein Dienst mit Ware");
    }

    @Test
    @DisplayName("31kb-08 - annehmen: genau einer, der Geber nie; zweimal (auch mit altem"
            + " Stand) nimmt einmal an")
    void annehmen() {
        Auftrag a = dienst();
        assertEquals(Bescheid.EIGENER, buch.annehmen(GEBER, a.id()).bescheid());
        assertEquals(Auftrag.Zustand.OFFEN, echt.hole(a.id()).orElseThrow().zustand());

        eingefroren = a;
        assertEquals(Bescheid.GUT, buch.annehmen(NEHMER, a.id()).bescheid());
        assertEquals(Bescheid.VERALTET, buch.annehmen(CARL, a.id()).bescheid(),
                "Doppelklick mit altem Stand");
        eingefroren = null;
        assertEquals(Bescheid.NICHT_OFFEN, buch.annehmen(CARL, a.id()).bescheid());
        Auftrag nach = echt.hole(a.id()).orElseThrow();
        assertEquals(Auftrag.Zustand.ANGENOMMEN, nach.zustand());
        assertEquals(NEHMER, nach.nehmer());
        assertEquals(Bescheid.NICHT_OFFEN, buch.zurueckziehen(GEBER, a.id()).bescheid(),
                "zurueckziehen nur vor der Annahme");
        assertEquals(START - 1_050L, kasse.guthaben(GEBER));
        treuhandStimmt();
    }

    @Test
    @DisplayName("31kb-09 - fertig meldet nur der Nehmer; der Geber bekommt die Marke im Zug")
    void fertig() {
        Auftrag a = dienst();
        assertEquals(Bescheid.NICHT_OFFEN, buch.fertigMelden(NEHMER, a.id()).bescheid(),
                "vor der Annahme");
        buch.annehmen(NEHMER, a.id());
        assertEquals(Bescheid.NICHT_DEINER, buch.fertigMelden(CARL, a.id()).bescheid());
        assertEquals(Bescheid.NICHT_DEINER, buch.fertigMelden(GEBER, a.id()).bescheid());
        assertEquals(List.of(), echt.ungeleseneFuer(GEBER));
        Ergebnis e = buch.fertigMelden(NEHMER, a.id());
        assertEquals(Bescheid.GUT, e.bescheid());
        assertEquals(Auftrag.Zustand.FERTIG, e.auftrag().zustand());
        assertEquals(jetzt.get(), e.auftrag().fertigAm());
        assertEquals(List.of(a.id()), echt.ungeleseneFuer(GEBER).stream().map(Auftrag::id)
                .toList());
        assertEquals(Bescheid.NICHT_OFFEN, buch.fertigMelden(NEHMER, a.id()).bescheid());
        treuhandStimmt();
    }

    @Test
    @DisplayName("31kb-10 - abnehmen nur der Geber; zweimal mit altem Stand zahlt einmal;"
            + " Treuhand -> Nehmer, Marke fuer den Nehmer")
    void abnehmen() {
        Auftrag a = fertigerDienst();
        assertEquals(Bescheid.NICHT_DEINER, buch.abnehmen(NEHMER, a.id()).bescheid());
        assertEquals(Bescheid.NICHT_DEINER, buch.abnehmen(CARL, a.id()).bescheid());

        eingefroren = a;
        Ergebnis e = buch.abnehmen(GEBER, a.id());
        assertEquals(Bescheid.GUT, e.bescheid());
        assertEquals(1_000L, e.betrag());
        assertEquals(Bescheid.VERALTET, buch.abnehmen(GEBER, a.id()).bescheid(),
                "Doppelklick mit altem Stand");
        eingefroren = null;
        assertEquals(Bescheid.NICHT_OFFEN, buch.abnehmen(GEBER, a.id()).bescheid());

        assertEquals(START + 1_000L, kasse.guthaben(NEHMER), "genau einmal gezahlt");
        assertEquals(0L, treuhand.stand());
        assertEquals(Auftrag.Zustand.ABGENOMMEN, echt.hole(a.id()).orElseThrow().zustand());
        assertEquals(Set.of(a.id()), echt.nehmerUngelesen());
        treuhandStimmt();
    }

    @Test
    @DisplayName("44j-19 - Verdienst-Haken auftragsbau: genau einmal je guter Abnahme, mit"
            + " dem Nehmer; Fehlversuche und ein werfender Haken aendern nichts")
    void abnahmehaken() {
        List<UUID> gerufen = new ArrayList<>();
        buch.gibAbnahmehaken(auftrag -> gerufen.add(auftrag.nehmer()));
        Auftrag a = fertigerDienst();
        buch.abnehmen(NEHMER, a.id());
        assertEquals(List.of(), gerufen, "NICHT_DEINER ruft nicht");

        assertEquals(Bescheid.GUT, buch.abnehmen(GEBER, a.id()).bescheid());
        assertEquals(Bescheid.NICHT_OFFEN, buch.abnehmen(GEBER, a.id()).bescheid());
        assertEquals(List.of(NEHMER), gerufen, "einmal, mit dem Nehmer");

        buch.gibAbnahmehaken(auftrag -> {
            throw new IllegalStateException("44j");
        });
        Auftrag b = fertigerDienst();
        Instant grenze = b.fertigAm().plus(Duration.ofDays(3));
        List<Ergebnis> e = buch.abnahmefrist(grenze);
        assertEquals(1, e.size());
        assertEquals(Bescheid.GUT, e.get(0).bescheid(), "der Wurf des Hakens aendert nichts");
        assertEquals(START + 2_000L, kasse.guthaben(NEHMER));
        treuhandStimmt();
    }

    @Test
    @DisplayName("31kb-11 - Abnahmefrist genau an der Grenze: davor nichts, an ihr einmal,"
            + " ein zweiter Lauf zahlt nichts")
    void abnahmefrist() {
        Auftrag a = fertigerDienst();
        Instant grenze = a.fertigAm().plus(Duration.ofDays(3));
        assertEquals(List.of(), buch.abnahmefrist(grenze.minusMillis(1L)));
        assertEquals(START, kasse.guthaben(NEHMER));

        List<Ergebnis> e = buch.abnahmefrist(grenze);
        assertEquals(1, e.size());
        assertEquals(Bescheid.GUT, e.get(0).bescheid());
        assertEquals(List.of(), buch.abnahmefrist(grenze), "ein zweiter Lauf zahlt nichts");
        assertEquals(List.of(), buch.abnahmefrist(grenze.plus(Duration.ofDays(9))));
        assertEquals(START + 1_000L, kasse.guthaben(NEHMER));
        assertEquals(START - 1_050L, kasse.guthaben(GEBER));
        treuhandStimmt();
    }

    @Test
    @DisplayName("31kb-12 - Laufzeit gilt bis fertig: angenommen und abgelaufen -> Rest an den"
            + " Geber; fertig laeuft nicht ab; nach der Frist kein Annehmen und kein fertig")
    void laufzeit() {
        Auftrag offen = dienst();
        Auftrag angenommen = dienst();
        buch.annehmen(NEHMER, angenommen.id());
        Auftrag fertig = dienst();
        buch.annehmen(CARL, fertig.id());
        buch.fertigMelden(CARL, fertig.id());

        jetzt.set(offen.frist());
        assertEquals(Bescheid.ABGELAUFEN, buch.annehmen(CARL, offen.id()).bescheid());
        assertEquals(Bescheid.ABGELAUFEN, buch.fertigMelden(NEHMER, angenommen.id())
                .bescheid());
        List<Ergebnis> e = buch.ablaufen(jetzt.get());
        assertEquals(List.of(Bescheid.GUT, Bescheid.GUT), e.stream().map(Ergebnis::bescheid)
                .toList());
        assertEquals(Auftrag.Zustand.ABGELAUFEN, echt.hole(offen.id()).orElseThrow().zustand());
        assertEquals(Auftrag.Zustand.ABGELAUFEN,
                echt.hole(angenommen.id()).orElseThrow().zustand());
        assertEquals(Auftrag.Zustand.FERTIG, echt.hole(fertig.id()).orElseThrow().zustand());
        assertEquals(START - 1_050L - 50L - 50L, kasse.guthaben(GEBER),
                "zwei Reste zurueck, die Gebuehren nicht");
        assertEquals(List.of(), buch.ablaufen(jetzt.get()), "ein zweiter Lauf zahlt nichts");
        treuhandStimmt();
    }

    @Test
    @DisplayName("31kb-13 - ungewisser Zug beim Abnehmen: UNGEWISS mit frisch gelesenem Stand")
    void ungewiss() {
        Auftrag a = fertigerDienst();
        ungewiss = true;
        Ergebnis e = buch.abnehmen(GEBER, a.id());
        assertEquals(Bescheid.UNGEWISS, e.bescheid());
        assertEquals(Auftrag.Zustand.ABGENOMMEN, e.auftrag().zustand(),
                "frisch gelesen, nicht der Stand vor dem Zug");
        ungewiss = false;
        assertEquals(Bescheid.NICHT_OFFEN, buch.abnehmen(GEBER, a.id()).bescheid());
        assertEquals(START + 1_000L, kasse.guthaben(NEHMER));
        assertTrue(buch.abnahmefrist(a.fertigAm().plus(Duration.ofDays(30))).isEmpty());
    }

    // ---- A13: Streit und Schlichtung -------------------------------------------------------

    private Auftrag streit() {
        Auftrag a = fertigerDienst();
        assertEquals(Bescheid.GUT, buch.ablehnen(GEBER, a.id(), "Zaun nur halb gestrichen")
                .bescheid());
        return echt.hole(a.id()).orElseThrow();
    }

    @Test
    @DisplayName("31kc-03 - ablehnen nur der Geber, nur aus fertig, Grund Pflicht; zweimal (auch"
            + " mit altem Stand) einmal; bucht nichts; Meldehaken genau einmal")
    void ablehnen() {
        Auftrag a = dienst();
        buch.annehmen(NEHMER, a.id());
        assertEquals(Bescheid.NICHT_OFFEN, buch.ablehnen(GEBER, a.id(), "noch nicht fertig")
                .bescheid(), "vor fertig");
        buch.fertigMelden(NEHMER, a.id());
        Auftrag fertig = echt.hole(a.id()).orElseThrow();
        assertEquals(Bescheid.NICHT_DEINER, buch.ablehnen(NEHMER, a.id(), "will mehr Geld")
                .bescheid());
        assertEquals(Bescheid.NICHT_DEINER, buch.ablehnen(CARL, a.id(), "gefaellt mir nicht")
                .bescheid());
        assertEquals(Bescheid.UNGUELTIG, buch.ablehnen(GEBER, a.id(), "  ").bescheid());
        assertEquals(Bescheid.UNGUELTIG, buch.ablehnen(GEBER, a.id(), "ab").bescheid());
        assertEquals(Bescheid.UNGUELTIG, buch.ablehnen(GEBER, a.id(), null).bescheid());
        assertEquals(Bescheid.UNGUELTIG, buch.ablehnen(GEBER, a.id(), "x".repeat(201))
                .bescheid());
        assertEquals(Bescheid.UNGUELTIG, buch.ablehnen(GEBER, a.id(), "halb" + (char) 167
                + "cgestrichen").bescheid(), "Steuerzeichen");
        assertEquals(Bescheid.UNGUELTIG, buch.ablehnen(GEBER, a.id(), "halb" + (char) 0x200B
                + "gestrichen").bescheid(), "unsichtbar");
        assertEquals(Auftrag.Zustand.FERTIG, echt.hole(a.id()).orElseThrow().zustand());
        assertEquals(List.of(), meldungen);

        eingefroren = fertig;
        Ergebnis e = buch.ablehnen(GEBER, a.id(), "  Zaun nur halb gestrichen ");
        assertEquals(Bescheid.GUT, e.bescheid());
        assertEquals(Bescheid.VERALTET, buch.ablehnen(GEBER, a.id(), "nochmal geklickt")
                .bescheid(), "Doppelklick mit altem Stand");
        eingefroren = null;
        assertEquals(Bescheid.NICHT_OFFEN, buch.ablehnen(GEBER, a.id(), "nochmal geklickt")
                .bescheid());
        assertEquals(Auftrag.Zustand.STREIT, echt.hole(a.id()).orElseThrow().zustand());
        assertEquals("Zaun nur halb gestrichen", echt.vermerk(a.id()));
        assertEquals(List.of(GEBER + " " + NEHMER + " auftrag:" + a.id()
                + " Zaun nur halb gestrichen"), meldungen, "genau einmal, nach dem Zug");
        assertEquals(1_000L, echt.hole(a.id()).orElseThrow().rest());
        assertEquals(START, kasse.guthaben(NEHMER));
        assertEquals(List.of(echt.hole(a.id()).orElseThrow()), buch.streitfaelle());
        treuhandStimmt();
    }

    @Test
    @DisplayName("31kc-04 - im Streit zahlt kein Takt: Abnahmefrist und Ablauf fassen STREIT"
            + " nie an; ablehnen nach der Abnahmefrist geht nicht mehr")
    void taktImStreit() {
        Auftrag a = streit();
        Instant spaet = a.fertigAm().plus(Duration.ofDays(60));
        assertEquals(List.of(), buch.abnahmefrist(spaet));
        assertEquals(List.of(), buch.ablaufen(spaet));
        assertEquals(Auftrag.Zustand.STREIT, echt.hole(a.id()).orElseThrow().zustand());
        assertEquals(START, kasse.guthaben(NEHMER));
        assertEquals(1_000L, treuhand.stand());

        Auftrag spaeter = fertigerDienst();
        jetzt.set(spaeter.fertigAm().plus(Duration.ofDays(3)));
        assertEquals(Bescheid.ABGELAUFEN, buch.ablehnen(GEBER, spaeter.id(), "zu spaet dran")
                .bescheid(), "an der Grenze der Abnahmefrist schuetzt die Frist den Nehmer");
        jetzt.set(spaeter.fertigAm().plus(Duration.ofDays(3)).minusMillis(1L));
        assertEquals(Bescheid.GUT, buch.ablehnen(GEBER, spaeter.id(), "knapp davor")
                .bescheid());
        treuhandStimmt();
    }

    /** Die Erwartung OHNE teile(): exakt ueber BigInteger. */
    private static long nehmerAnteil(long rest, int prozent) {
        return BigInteger.valueOf(rest).multiply(BigInteger.valueOf(prozent))
                .divide(BigInteger.valueOf(100L)).longValueExact();
    }

    @Test
    @DisplayName("31kc-05 - teile: Nehmer abgerundet, Summe == rest, ueber viele Werte und am"
            + " Rand; ausserhalb 0..100 ein Wurf")
    void teile() {
        assertEquals(new Auftragsbuch.Teilung(300L, 700L), Auftragsbuch.teile(1_000L, 30));
        assertEquals(new Auftragsbuch.Teilung(299L, 700L), Auftragsbuch.teile(999L, 30));
        assertEquals(new Auftragsbuch.Teilung(0L, 1L), Auftragsbuch.teile(1L, 99));
        assertEquals(new Auftragsbuch.Teilung(50L, 51L), Auftragsbuch.teile(101L, 50));
        assertEquals(new Auftragsbuch.Teilung(0L, 0L), Auftragsbuch.teile(0L, 50));
        assertEquals(new Auftragsbuch.Teilung(Long.MAX_VALUE, 0L),
                Auftragsbuch.teile(Long.MAX_VALUE, 100));
        for (long rest : new long[] {0L, 1L, 7L, 99L, 100L, 101L, 999L, 12_345L,
                Long.MAX_VALUE / 3L, Long.MAX_VALUE}) {
            for (int p = 0; p <= 100; p++) {
                Auftragsbuch.Teilung t = Auftragsbuch.teile(rest, p);
                assertEquals(rest, t.nehmer() + t.geber(), rest + " zu " + p);
                assertEquals(nehmerAnteil(rest, p), t.nehmer(), rest + " zu " + p);
            }
        }
        for (long rest = 0L; rest <= 1_000L; rest++) {
            for (int p = 0; p <= 100; p += 7) {
                assertEquals(nehmerAnteil(rest, p), Auftragsbuch.teile(rest, p).nehmer());
            }
        }
        assertThrows(IllegalArgumentException.class, () -> Auftragsbuch.teile(10L, -1));
        assertThrows(IllegalArgumentException.class, () -> Auftragsbuch.teile(10L, 101));
        assertThrows(IllegalArgumentException.class, () -> Auftragsbuch.teile(-1L, 10));
    }

    @Test
    @DisplayName("31kc-06 - entscheiden teilen 30: beide Buchungen aus der Treuhand, Nehmer"
            + " abgerundet, Summe == rest; zweimal (auch mit altem Stand) zahlt einmal")
    void entscheidenTeilen() {
        Auftrag s = dienstMitRest(999L);
        assertEquals(Bescheid.NICHT_OFFEN, buch.entscheide(TEAM, s.id(), 30, "").bescheid(),
                "nur aus Streit");
        assertEquals(Bescheid.GUT, buch.ablehnen(GEBER, s.id(), "Zaun nur halb gestrichen")
                .bescheid());
        Auftrag imStreit = echt.hole(s.id()).orElseThrow();
        long geberVorher = kasse.guthaben(GEBER);
        assertEquals(Bescheid.UNGUELTIG, buch.entscheide(TEAM, s.id(), 101, "").bescheid());
        assertEquals(Bescheid.UNGUELTIG, buch.entscheide(TEAM, s.id(), -1, "").bescheid());

        eingefroren = imStreit;
        Ergebnis e = buch.entscheide(TEAM, s.id(), 30, "halb gestrichen ist halb bezahlt");
        assertEquals(Bescheid.GUT, e.bescheid());
        assertEquals(299L, e.betrag());
        assertEquals(700L, e.zahl());
        assertEquals(Bescheid.VERALTET, buch.entscheide(TEAM, s.id(), 100, "").bescheid(),
                "Doppelklick mit altem Stand");
        eingefroren = null;
        assertEquals(Bescheid.NICHT_OFFEN, buch.entscheide(TEAM, s.id(), 100, "").bescheid());

        assertEquals(START + 299L, kasse.guthaben(NEHMER));
        assertEquals(geberVorher + 700L, kasse.guthaben(GEBER));
        assertEquals(List.of(299L), kasse.verlauf(NEHMER, 99).stream()
                .filter(b -> b.grund() == Buchungsgrund.AUFTRAG_BELOHNUNG)
                .map(Buchung::betrag).toList());
        Auftrag nach = echt.hole(s.id()).orElseThrow();
        assertEquals(Auftrag.Zustand.ENTSCHIEDEN, nach.zustand());
        assertEquals(0L, nach.rest());
        assertEquals(Optional.of(TEAM), echt.entschiedenVon(s.id()));
        assertEquals("Zaun nur halb gestrichen | Team 30% an den Nehmer: halb gestrichen ist"
                + " halb bezahlt", echt.vermerk(s.id()));
        assertTrue(echt.nehmerUngelesen().contains(s.id()));
        assertTrue(echt.ungeleseneFuer(GEBER).stream().anyMatch(a -> a.id() == s.id()));
        assertEquals(List.of(), buch.streitfaelle());
        treuhandStimmt();
    }

    /** Ein fertiger Dienst mit dieser Belohnung. */
    private Auftrag dienstMitRest(long belohnung) {
        Ergebnis e = buch.einstellenDienst(GEBER, belohnung, "Dach decken");
        assertEquals(Bescheid.GUT, e.bescheid());
        buch.annehmen(NEHMER, e.auftrag().id());
        buch.fertigMelden(NEHMER, e.auftrag().id());
        return echt.hole(e.auftrag().id()).orElseThrow();
    }

    @Test
    @DisplayName("31kc-07 - entscheiden ganz: 100 alles an den Nehmer, 0 alles an den Geber;"
            + " ein Betrag 0 bucht nichts; Konsole = entschieden_von leer")
    void entscheidenGanz() {
        Auftrag n = streit();
        long geberVorher = kasse.guthaben(GEBER);
        int geberBuchungen = kasse.verlauf(GEBER, 999).size();
        assertEquals(Bescheid.GUT, buch.entscheide(null, n.id(), 100, null).bescheid());
        assertEquals(START + 1_000L, kasse.guthaben(NEHMER));
        assertEquals(geberVorher, kasse.guthaben(GEBER));
        assertEquals(geberBuchungen, kasse.verlauf(GEBER, 999).size(), "0 bucht nichts");
        assertEquals(Optional.empty(), echt.entschiedenVon(n.id()));

        Auftrag g = streit();
        int nehmerBuchungen = kasse.verlauf(NEHMER, 999).size();
        long geberDavor = kasse.guthaben(GEBER);
        assertEquals(Bescheid.GUT, buch.entscheide(TEAM, g.id(), 0, "Pfusch").bescheid());
        assertEquals(geberDavor + 1_000L, kasse.guthaben(GEBER));
        assertEquals(nehmerBuchungen, kasse.verlauf(NEHMER, 999).size(), "0 bucht nichts");
        assertEquals(0L, treuhand.stand());
        treuhandStimmt();
    }

    @Test
    @DisplayName("31kc-08 - Meldehaken wirft: der Streit bleibt stehen, eine Klage, kein"
            + " zweiter Versuch")
    void meldungWirft() {
        Auftrag a = fertigerDienst();
        meldungWirft = true;
        assertEquals(Bescheid.GUT, buch.ablehnen(GEBER, a.id(), "Zaun nur halb gestrichen")
                .bescheid());
        assertEquals(1, meldungen.size());
        assertEquals(1, klagen.size());
        assertTrue(klagen.get(0).contains("IllegalStateException"), klagen.get(0));
        assertEquals(Auftrag.Zustand.STREIT, echt.hole(a.id()).orElseThrow().zustand());
        treuhandStimmt();
    }

    @Test
    @DisplayName("31kc-09 - ungewisser Zug: ablehnen meldet nicht, entscheiden gibt den frisch"
            + " gelesenen Stand; ein zweites Entscheiden zahlt nichts")
    void ungewissImStreit() {
        Auftrag a = fertigerDienst();
        ungewiss = true;
        Ergebnis e = buch.ablehnen(GEBER, a.id(), "Zaun nur halb gestrichen");
        assertEquals(Bescheid.UNGEWISS, e.bescheid());
        assertEquals(Auftrag.Zustand.STREIT, e.auftrag().zustand(), "vielleicht gebucht");
        assertEquals(List.of(), meldungen);
        Ergebnis d = buch.entscheide(TEAM, a.id(), 50, "");
        assertEquals(Bescheid.UNGEWISS, d.bescheid());
        assertEquals(Auftrag.Zustand.ENTSCHIEDEN, d.auftrag().zustand());
        ungewiss = false;
        assertEquals(Bescheid.NICHT_OFFEN, buch.entscheide(TEAM, a.id(), 50, "").bescheid());
        assertEquals(START + 500L, kasse.guthaben(NEHMER));
        treuhandStimmt();
    }

    @Test
    @DisplayName("31kc-10 - Quelltext: EIN Ausloeser (streite nur in ablehnen), EIN Meldeweg"
            + " (der Haken nur dort), EINE Entscheidstelle")
    void eineStelle() throws Exception {
        String buchText = Files.readString(Path.of(
                "src/main/java/de/freimarken/kern/Auftragsbuch.java"));
        assertEquals(1, zaehle(buchText, "ablage.streite("));
        assertEquals(1, zaehle(buchText, "streitmelder.melde("));
        assertEquals(1, zaehle(buchText, "ablage.entscheide("));
        int ablehnen = buchText.indexOf("public Ergebnis ablehnen(");
        int naechste = buchText.indexOf("public ", ablehnen + 10);
        assertTrue(ablehnen > 0 && buchText.indexOf("ablage.streite(") > ablehnen
                && buchText.indexOf("streitmelder.melde(") < naechste,
                "beides in ablehnen");
    }

    private static int zaehle(String text, String muster) {
        int n = 0;
        for (int i = text.indexOf(muster); i >= 0; i = text.indexOf(muster, i + 1)) {
            n++;
        }
        return n;
    }
}
