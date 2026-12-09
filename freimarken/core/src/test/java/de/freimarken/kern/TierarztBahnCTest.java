package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Tierarzt [09.12.2026, C9]: Tod -> verletzt, Behandlung verletzt -> gesund gegen
 * {@code grund + je-stufe * Stufensumme}. Kennungen 31ou ff.
 */
@DisplayName("C9: der Tierarzt im Stallbuch")
class TierarztBahnCTest {

    private static final UUID ANNA = new UUID(0L, 9L);
    private static final Instant T0 = Instant.parse("2026-12-09T05:00:00Z");

    private SpeicherKasse kasse;
    private SpeicherPferde ablage;
    private AtomicReference<Pferdewerte> werte;
    private Stallbuch stall;

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        kasse.gutschreiben(ANNA, 100_000L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        ablage = new SpeicherPferde();
        werte = new AtomicReference<>(Pferdewerte.VORGABE);
        stall = new Stallbuch(ablage, werte::get, kasse, new Speicherzug());
    }

    /** Ein Pferd mit Tempo 2, Sprung 1, Leben 0 - der Tierarzt kostet 1000 + 3 * 400. */
    private void pferdMitStufen() {
        ablage.lege(new Pferdestand(ANNA, null, 0, "black", "none", 2, 1, 0, null,
                Pferdestand.GESUND, null, T0, T0));
    }

    private long gebucht() {
        return kasse.verlauf(ANNA, 100).stream()
                .filter(b -> b.grund() == Buchungsgrund.PFERD_TIERARZT).count();
    }

    private static Pferdewerte tierarztPreis(long grund, long jeStufe) {
        Pferdewerte v = Pferdewerte.VORGABE;
        return new Pferdewerte(v.an(), v.kaufpreis(), v.stufenHoechstens(), v.stufe0(),
                v.stufe5(), v.stufenpreis(), v.ruestung(), v.felle(), v.abzeichen(), grund,
                jeStufe, v.umbenennen(), v.reichweite());
    }

    @Test
    @DisplayName("31ou - Tod: gesund -> verletzt mit Zeitpunkt, einmal; kein Pferd -> nichts; kein Geld")
    void verletze() {
        assertFalse(stall.verletze(ANNA, T0), "ohne Pferd nichts");
        pferdMitStufen();
        assertTrue(stall.verletze(ANNA, T0.plusSeconds(5)));
        Pferdestand s = ablage.stand(ANNA).orElseThrow();
        assertEquals(Pferdestand.VERLETZT, s.zustand());
        assertTrue(s.istVerletzt());
        assertEquals(T0.plusSeconds(5), s.verletztAm());
        assertFalse(stall.verletze(ANNA, T0.plusSeconds(9)), "schon verletzt");
        assertEquals(T0.plusSeconds(5), ablage.stand(ANNA).orElseThrow().verletztAm());
        assertEquals(100_000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("31ov - Tierarzt bucht 1000 + 400 je Stufe, Pferd gesund; Doppelklick zahlt einmal")
    void behandeltEinmal() {
        pferdMitStufen();
        assertEquals(Stallbuch.Bescheid.NICHT_VERLETZT, stall.bieteTierarzt(ANNA).bescheid());
        stall.verletze(ANNA, T0);
        Stallbuch.Antwort angebot = stall.bieteTierarzt(ANNA);
        assertEquals(Stallbuch.Bescheid.ANGEBOT, angebot.bescheid());
        assertEquals(2_200L, angebot.preis());
        Stallbuch.Antwort a = stall.tierarzt(ANNA, 2_200L, T0.plusSeconds(60));
        assertEquals(Stallbuch.Bescheid.ERLEDIGT, a.bescheid());
        assertEquals(2_200L, a.preis());
        Pferdestand s = ablage.stand(ANNA).orElseThrow();
        assertEquals(Pferdestand.GESUND, s.zustand());
        assertNull(s.verletztAm());
        assertEquals(97_800L, kasse.guthaben(ANNA));
        assertEquals(1L, gebucht());
        // Derselbe Ja-Knopf noch einmal: gesund -> nichts mehr zu tun, keine zweite Buchung.
        assertEquals(Stallbuch.Bescheid.NICHT_VERLETZT,
                stall.tierarzt(ANNA, 2_200L, T0.plusSeconds(61)).bescheid());
        assertEquals(97_800L, kasse.guthaben(ANNA));
        assertEquals(1L, gebucht());
    }

    @Test
    @DisplayName("31ow - Preis geaendert -> NEUES_ANGEBOT mit dem neuen Preis, nichts gebucht, weiter verletzt")
    void neuesAngebot() {
        pferdMitStufen();
        stall.verletze(ANNA, T0);
        werte.set(tierarztPreis(1_500L, 400L));
        Stallbuch.Antwort a = stall.tierarzt(ANNA, 2_200L, T0);
        assertEquals(Stallbuch.Bescheid.NEUES_ANGEBOT, a.bescheid());
        assertEquals(2_700L, a.preis());
        assertTrue(ablage.stand(ANNA).orElseThrow().istVerletzt());
        assertEquals(0L, gebucht());
        // Zu wenig Geld: nichts gebucht, weiter verletzt.
        kasse.abbuchen(ANNA, 98_000L, Buchungsgrund.BETREIBER_ABZUG);
        assertEquals(Stallbuch.Bescheid.ZU_WENIG_GELD,
                stall.tierarzt(ANNA, 2_700L, T0).bescheid());
        assertTrue(ablage.stand(ANNA).orElseThrow().istVerletzt());
    }

    @Test
    @DisplayName("31ox - Ungewiss: Bescheid UNGEWISS mit dem FRISCH gelesenen Stand (angekommen -> gesund)")
    void ungewissLiestFrisch() {
        pferdMitStufen();
        stall.verletze(ANNA, T0);
        Zug kamAn = new Zug() {
            @Override
            public <T> T fuehreAus(java.util.function.Supplier<T> tat) {
                tat.get();
                throw new Zug.Ungewiss(new RuntimeException("Leitung weg"));
            }
        };
        Stallbuch.Antwort a = new Stallbuch(ablage, werte::get, kasse, kamAn)
                .tierarzt(ANNA, 2_200L, T0);
        assertEquals(Stallbuch.Bescheid.UNGEWISS, a.bescheid());
        assertEquals(2_200L, a.preis());
        assertEquals(Pferdestand.GESUND, a.stand().orElseThrow().zustand());
        // Nicht angekommen: der frische Stand ist weiter verletzt.
        Pferdestand verletzt = new Pferdestand(new UUID(0L, 10L), null, 0, "black", "none", 0,
                0, 0, null, Pferdestand.GESUND, null, T0, T0).mitVerletzung(T0);
        ablage.lege(verletzt);
        kasse.eroeffne(verletzt.spieler());
        kasse.gutschreiben(verletzt.spieler(), 5_000L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        Zug kamNichtAn = new Zug() {
            @Override
            public <T> T fuehreAus(java.util.function.Supplier<T> tat) {
                throw new Zug.Ungewiss(new RuntimeException("Leitung weg"));
            }
        };
        Stallbuch.Antwort b = new Stallbuch(ablage, werte::get, kasse, kamNichtAn)
                .tierarzt(verletzt.spieler(), 1_000L, T0);
        assertEquals(Stallbuch.Bescheid.UNGEWISS, b.bescheid());
        assertTrue(b.stand().orElseThrow().istVerletzt());
    }

    @Test
    @DisplayName("31qg - nur der Vergleich beim Ersetzen haelt den Doppelklick: alter Stand gelesen -> NEUES_ANGEBOT, einmal gebucht")
    void vergleichHaeltDoppelklick() {
        pferdMitStufen();
        stall.verletze(ANNA, T0);
        Pferdestand alt = ablage.stand(ANNA).orElseThrow();
        // Eine Ablage, die immer den alten (verletzten) Stand liest - wie zwei Klicks, die
        // beide vor dem ersten Schreiben gelesen haben. Geschrieben wird echt.
        Pferdeablage veraltet = new Pferdeablage() {
            @Override
            public java.util.Optional<Pferdestand> stand(UUID spieler) {
                return java.util.Optional.of(alt);
            }

            @Override
            public boolean lege(Pferdestand neu) {
                return ablage.lege(neu);
            }

            @Override
            public boolean ersetze(Pferdestand a, Pferdestand neu) {
                return ablage.ersetze(a, neu);
            }
        };
        Stallbuch b = new Stallbuch(veraltet, werte::get, kasse, new Speicherzug());
        assertEquals(Stallbuch.Bescheid.ERLEDIGT, b.tierarzt(ANNA, 2_200L, T0).bescheid());
        assertEquals(Stallbuch.Bescheid.NEUES_ANGEBOT, b.tierarzt(ANNA, 2_200L, T0).bescheid());
        assertEquals(1L, gebucht());
        assertEquals(97_800L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("31oy - Steuerschuld sperrt den Tierarzt nicht (die Stufe schon); Preis 0 bucht nichts")
    void steuerschuldUndFrei() {
        pferdMitStufen();
        stall.verletze(ANNA, T0);
        stall.gibSteuersperre(new Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                return ANNA.equals(spieler);
            }

            @Override
            public boolean stadtGesperrt(Parzelle stadt) {
                return false;
            }
        });
        assertEquals(Stallbuch.Bescheid.STEUERSCHULD,
                stall.bieteStufe(ANNA, Pferdestand.Eigenschaft.TEMPO).bescheid());
        assertEquals(Stallbuch.Bescheid.ANGEBOT, stall.bieteTierarzt(ANNA).bescheid());
        werte.set(tierarztPreis(0L, 0L));
        Stallbuch.Antwort a = stall.tierarzt(ANNA, 0L, T0);
        assertEquals(Stallbuch.Bescheid.ERLEDIGT, a.bescheid());
        assertFalse(ablage.stand(ANNA).orElseThrow().istVerletzt());
        assertEquals(0L, gebucht());
        assertEquals(100_000L, kasse.guthaben(ANNA));
    }
}
