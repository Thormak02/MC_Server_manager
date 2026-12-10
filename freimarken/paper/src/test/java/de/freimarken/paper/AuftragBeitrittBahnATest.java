package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Auftragsbuch;
import de.freimarken.kern.Auftragswerte;
import de.freimarken.kern.SpeicherAbholfach;
import de.freimarken.kern.SpeicherAuftraege;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Treuhand;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Beitrittssaetze der Dienste fuer Geber und Nehmer [09.12.2026, A15, antwort-als-zustand]. */
@DisplayName("Auftragsbrett - Beitrittssaetze der Dienste, Geber und Nehmer (Bahn A, A15)")
class AuftragBeitrittBahnATest {

    private static final UUID GEBER = UUID.fromString("00000000-0000-0000-0000-00000000001a");
    private static final UUID NEHMER = UUID.fromString("00000000-0000-0000-0000-00000000001b");
    private static final UUID TEAM = UUID.fromString("00000000-0000-0000-0000-00000000001c");

    private final AtomicReference<Instant> jetzt =
            new AtomicReference<>(Instant.parse("2026-12-09T20:00:00Z"));
    /** 0: da; 1: nicht da; 2: Senden wirft. */
    private final AtomicInteger boteArt = new AtomicInteger(1);
    private final List<String> folge = new ArrayList<>();
    private final List<String> klagen = new ArrayList<>();
    private SpeicherAuftraege ablage;
    private Auftragsbuch buch;
    private Auftragmenue menue;

    @BeforeEach
    void frisch() {
        ablage = new SpeicherAuftraege();
        buch = new Auftragsbuch(ablage, new SpeicherKasse(100_000L),
                new Treuhand(new SpeicherKasse(0L)), new Speicherzug(),
                () -> new Auftragswerte(true, 5, 0L, 100L, 14, 0, 3), () -> 0, jetzt::get);
        menue = new Auftragmenue(buch, new SpeicherAbholfach(), jetzt::get, b -> b + " M",
                muster -> new Auftragmenue.Bild("Weizen", "wheat"), (wer, satz, e) -> {
                    // Die Mitschrift VOR dem Senden (Lehre mitschrift-sieht-keinen-wurf).
                    folge.add((wer.equals(GEBER) ? "G " : "N ") + satz + " "
                            + new java.util.TreeMap<>(e.werte()));
                    if (boteArt.get() == 2) {
                        throw new IllegalStateException("Verbindung weg");
                    }
                    return boteArt.get() == 0;
                }, klagen::add);
    }

    private Auftrag fertig() {
        Auftrag a = buch.einstellenDienst(GEBER, 1_000L, "Zaun streichen").auftrag();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(NEHMER, a.id()).bescheid());
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.fertigMelden(NEHMER, a.id()).bescheid());
        return a;
    }

    private void beitritt(UUID wer) {
        boteArt.set(0);
        folge.clear();
        menue.liefereHinweise(wer);
    }

    @Test
    @DisplayName("31kc-24 - Geber: fertig nennt die Tage bis zur Frist des Takts (Frist um,"
            + " Takt noch nicht gelaufen: eigener Satz), entschieden den Betrag zurueck;"
            + " danach still")
    void geber() {
        Auftrag a = fertig();
        jetzt.set(jetzt.get().plus(Duration.ofHours(30)));
        beitritt(GEBER);
        assertEquals(List.of("G BEITRITT_FERTIG {nr=" + a.id() + ", tage=2}"), folge);
        Auftrag b = fertig();
        jetzt.set(buch.abnahmeBis(ablage.hole(b.id()).orElseThrow()));
        beitritt(GEBER);
        assertEquals(List.of("G BEITRITT_FERTIG_HEUTE {nr=" + b.id() + "}"), folge);
        beitritt(GEBER);
        assertEquals(List.of(), folge, "EINMAL");
        jetzt.set(Instant.parse("2026-12-09T20:00:00Z"));
        Auftrag c = fertig();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.ablehnen(GEBER, c.id(), "Nur halb fertig")
                .bescheid());
        buch.gelesen(c.id(), GEBER, Auftrag.Zustand.STREIT);
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.entscheide(TEAM, c.id(), 25, "").bescheid());
        beitritt(GEBER);
        assertEquals(List.of("G BEITRITT_ENTSCHIEDEN {betrag=750 M, nr=" + c.id() + "}"),
                folge);
    }

    @Test
    @DisplayName("31kc-25 - Nehmer: abgelehnt, dann entschieden (auch 0), abgenommen und"
            + " abgelaufen je ein Satz, einmal; eine neuere Entscheidung kommt wieder")
    void nehmer() {
        Auftrag a = fertig();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.ablehnen(GEBER, a.id(), "Nur halb fertig")
                .bescheid());
        beitritt(NEHMER);
        assertEquals(List.of("N NEHMER_STREIT {nr=" + a.id() + "}"), folge);
        beitritt(NEHMER);
        assertEquals(List.of(), folge, "EINMAL");
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.entscheide(TEAM, a.id(), 0, "").bescheid());
        beitritt(NEHMER);
        assertEquals(List.of("N NEHMER_ENTSCHIEDEN_NICHTS {nr=" + a.id() + "}"), folge);
        Auftrag b = fertig();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.abnehmen(GEBER, b.id()).bescheid());
        Auftrag c = buch.einstellenDienst(GEBER, 1_000L, "Hecke schneiden").auftrag();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(NEHMER, c.id()).bescheid());
        jetzt.set(jetzt.get().plus(Duration.ofDays(15)));
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.ablaufen(jetzt.get()).get(0).bescheid());
        beitritt(NEHMER);
        assertEquals(List.of("N NEHMER_ABGENOMMEN {betrag=1000 M, nr=" + b.id() + "}",
                "N NEHMER_ABGELAUFEN {nr=" + c.id() + "}"), folge);
        Auftrag d = fertig();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.ablehnen(GEBER, d.id(), "Nur halb fertig")
                .bescheid());
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.entscheide(TEAM, d.id(), 60, "").bescheid());
        beitritt(NEHMER);
        assertEquals(List.of("N NEHMER_ENTSCHIEDEN {betrag=600 M, nr=" + d.id() + "}"), folge);
    }

    @Test
    @DisplayName("31kc-26 - Nehmer: Wurf beim Senden laesst die Marke stehen und wird geklagt;"
            + " ab SAMMEL_AB eine Sammelzeile; der Geber-Teil laeuft trotzdem")
    void wurfUndSammel() {
        List<Long> nr = new ArrayList<>();
        for (int i = 0; i < Auftragmenue.SAMMEL_AB; i++) {
            Auftrag a = fertig();
            buch.abnehmen(GEBER, a.id());
            nr.add(a.id());
        }
        boteArt.set(2);
        menue.liefereHinweise(NEHMER);
        assertEquals(nr, buch.ungeleseneFuerNehmer(NEHMER).stream().map(Auftrag::id).toList());
        assertTrue(klagen.stream().anyMatch(k -> k.contains("Nehmer " + NEHMER
                + " nicht zugestellt (IllegalStateException)")), klagen.toString());
        beitritt(NEHMER);
        assertEquals(List.of("N NEHMER_SAMMEL {anzahl=" + nr.size() + "}"), folge);
        assertEquals(List.of(), buch.ungeleseneFuerNehmer(NEHMER));
    }

    @Test
    @DisplayName("31kc-32 - Geber: ein abgelaufener Dienst (nie angenommen UND angenommen)"
            + " nennt beim Beitritt den Dienst-Satz genau einmal, nur mit nr - kein"
            + " geliefert/menge")
    void dienstAbgelaufen() {
        Auftrag a = buch.einstellenDienst(GEBER, 1_000L, "Zaun streichen").auftrag();
        jetzt.set(jetzt.get().plus(Duration.ofDays(15)));
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.ablaufen(jetzt.get()).get(0).bescheid());
        beitritt(GEBER);
        assertEquals(List.of("G BEITRITT_DIENST_ABGELAUFEN {nr=" + a.id() + "}"), folge);
        beitritt(GEBER);
        assertEquals(List.of(), folge, "EINMAL");
        Auftrag b = buch.einstellenDienst(GEBER, 1_000L, "Hecke schneiden").auftrag();
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(NEHMER, b.id()).bescheid());
        jetzt.set(jetzt.get().plus(Duration.ofDays(15)));
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.ablaufen(jetzt.get()).get(0).bescheid());
        beitritt(GEBER);
        assertEquals(List.of("G BEITRITT_DIENST_ABGELAUFEN {nr=" + b.id() + "}"), folge);
        beitritt(GEBER);
        assertEquals(List.of(), folge, "EINMAL");
    }

    @Test
    @DisplayName("31kc-33 - Geber: ein abgelaufener LIEFERauftrag mit 0 geliefert bleibt beim"
            + " alten Satz mit 0 von 5")
    void lieferungAbgelaufen() {
        Auftrag a = buch.einstellen(GEBER, "muster-weizen", 5, 1_000L, "").auftrag();
        assertEquals(Auftrag.Zustand.OFFEN, a.zustand());
        jetzt.set(jetzt.get().plus(Duration.ofDays(15)));
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.ablaufen(jetzt.get()).get(0).bescheid());
        beitritt(GEBER);
        assertEquals(List.of("G BEITRITT_ABGELAUFEN {geliefert=0, menge=5, nr=" + a.id() + "}"),
                folge);
    }

    @Test
    @DisplayName("31kc-34 - Sammelzeile ab SAMMEL_AB auch mit abgelaufenen Diensten gleich;"
            + " der Live-Takt sendet weiter nur AN_GEBER_ABGELAUFEN, der Dienst-Satz hat"
            + " genau eine Stelle")
    void sammelUndLive() {
        for (int i = 0; i < Auftragmenue.SAMMEL_AB; i++) {
            buch.einstellenDienst(GEBER, 1_000L, "Zaun " + i);
        }
        jetzt.set(jetzt.get().plus(Duration.ofDays(15)));
        assertEquals(Auftragmenue.SAMMEL_AB, buch.ablaufen(jetzt.get()).size());
        beitritt(GEBER);
        assertEquals(List.of("G BEITRITT_SAMMEL {anzahl=" + Auftragmenue.SAMMEL_AB + "}"),
                folge);
        List<String> stellen = new ArrayList<>();
        for (java.nio.file.Path d : Quellen.alle()) {
            String t = Quellen.text(d);
            int ab = t.indexOf("AuftragSatz.BEITRITT_DIENST_ABGELAUFEN");
            while (ab >= 0) {
                stellen.add(d.getFileName().toString());
                ab = t.indexOf("AuftragSatz.BEITRITT_DIENST_ABGELAUFEN", ab + 1);
            }
        }
        assertEquals(List.of("Auftragmenue.java"), stellen);
        // [A19] Der Live-Takt: fehlt die Datei, ist die Probe ROT, nicht still gruen.
        String live = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow());
        assertTrue(live.contains("sprache.bau(AuftragSatz.AN_GEBER_ABGELAUFEN"), "Live");
        assertTrue(!live.contains("AuftragSatz.BEITRITT_ABGELAUFEN"), "Live ohne Beitritt");
    }
}
