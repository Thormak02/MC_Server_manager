package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Stall im Speicher [C3]. */
class StallbuchTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final Instant T0 = Instant.parse("2026-12-08T22:00:00Z");

    private SpeicherKasse kasse;
    private SpeicherPferde ablage;
    private AtomicReference<Pferdewerte> werte;
    private Stallbuch stall;

    @BeforeEach
    void frisch() {
        kasse = new SpeicherKasse(0L);
        kasse.eroeffne(ANNA);
        ablage = new SpeicherPferde();
        werte = new AtomicReference<>(Pferdewerte.VORGABE);
        stall = new Stallbuch(ablage, werte::get, kasse, new Speicherzug());
    }

    private void gib(long betrag) {
        kasse.gutschreiben(ANNA, betrag, Buchungsgrund.BETREIBER_GUTSCHRIFT);
    }

    private long gebucht(Buchungsgrund grund) {
        return kasse.verlauf(ANNA, 100).stream().filter(b -> b.grund() == grund).count();
    }

    @Test
    @DisplayName("Kauf bucht genau einmal; ein zweites Pferd wird abgewiesen")
    void kaufEinmal() {
        gib(30_000L);
        Stallbuch.Antwort angebot = stall.bieteKauf(ANNA, "black", "white_dots");
        assertEquals(Stallbuch.Bescheid.ANGEBOT, angebot.bescheid());
        assertEquals(10_000L, angebot.preis());
        Stallbuch.Antwort kauf = stall.kaufe(ANNA, "black", "white_dots", 10_000L, T0);
        assertEquals(Stallbuch.Bescheid.ERLEDIGT, kauf.bescheid());
        assertEquals(20_000L, kasse.guthaben(ANNA));
        assertEquals(1L, gebucht(Buchungsgrund.PFERD_KAUF));
        Pferdestand stand = ablage.stand(ANNA).orElseThrow();
        assertEquals("black", stand.fell());
        assertEquals(0, stand.tempo() + stand.sprung() + stand.leben());
        // Doppelt bestaetigt: kein zweites Pferd, keine zweite Buchung.
        assertEquals(Stallbuch.Bescheid.SCHON_PFERD,
                stall.kaufe(ANNA, "black", "white_dots", 10_000L, T0).bescheid());
        assertEquals(Stallbuch.Bescheid.SCHON_PFERD,
                stall.bieteKauf(ANNA, "white", "none").bescheid());
        assertEquals(20_000L, kasse.guthaben(ANNA));
        assertEquals(1L, gebucht(Buchungsgrund.PFERD_KAUF));
    }

    @Test
    @DisplayName("Geld fehlt -> nichts gebucht, nichts gespeichert")
    void geldFehlt() {
        gib(9_999L);
        assertEquals(Stallbuch.Bescheid.ZU_WENIG_GELD,
                stall.kaufe(ANNA, "black", "none", 10_000L, T0).bescheid());
        assertTrue(ablage.stand(ANNA).isEmpty());
        assertEquals(9_999L, kasse.guthaben(ANNA));
        assertEquals(0L, gebucht(Buchungsgrund.PFERD_KAUF));
    }

    @Test
    @DisplayName("Unbekanntes Fell oder Abzeichen -> UNGUELTIG")
    void eingabe() {
        gib(30_000L);
        assertEquals(Stallbuch.Bescheid.UNGUELTIG,
                stall.kaufe(ANNA, "lila", "none", 10_000L, T0).bescheid());
        assertEquals(Stallbuch.Bescheid.UNGUELTIG,
                stall.bieteKauf(ANNA, "black", "streifen").bescheid());
        assertTrue(ablage.stand(ANNA).isEmpty());
    }

    @Test
    @DisplayName("Stufe 1..5 mit 2^(k-1), danach STUFE_MAX ohne Buchung")
    void stufen() {
        gib(10_000L + 4_000L * 31);
        stall.kaufe(ANNA, "black", "none", -1L, T0);
        long[] erwartet = {4_000L, 8_000L, 16_000L, 32_000L, 64_000L};
        for (int k = 0; k < 5; k++) {
            Stallbuch.Antwort a = stall.bieteStufe(ANNA, Pferdestand.Eigenschaft.TEMPO);
            assertEquals(erwartet[k], a.preis());
            assertEquals(Stallbuch.Bescheid.ERLEDIGT, stall.stufe(ANNA,
                    Pferdestand.Eigenschaft.TEMPO, a.preis(), T0).bescheid());
        }
        assertEquals(5, ablage.stand(ANNA).orElseThrow().tempo());
        assertEquals(0L, kasse.guthaben(ANNA));
        gib(1_000_000L);
        assertEquals(Stallbuch.Bescheid.STUFE_MAX,
                stall.bieteStufe(ANNA, Pferdestand.Eigenschaft.TEMPO).bescheid());
        assertEquals(Stallbuch.Bescheid.STUFE_MAX,
                stall.stufe(ANNA, Pferdestand.Eigenschaft.TEMPO, -1L, T0).bescheid());
        assertEquals(5L, gebucht(Buchungsgrund.PFERD_STUFE));
        assertEquals(1_000_000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("Ohne Pferd keine Stufe, keine Ruestung, kein Name")
    void keinPferd() {
        gib(100_000L);
        assertEquals(Stallbuch.Bescheid.KEIN_PFERD,
                stall.stufe(ANNA, Pferdestand.Eigenschaft.LEBEN, -1L, T0).bescheid());
        assertEquals(Stallbuch.Bescheid.KEIN_PFERD,
                stall.ruestung(ANNA, "iron_horse_armor", -1L, T0).bescheid());
        assertEquals(Stallbuch.Bescheid.KEIN_PFERD,
                stall.benenne(ANNA, "blitz", -1L, T0).bescheid());
        assertEquals(100_000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("Erster Name frei, zweiter kostet umbenennen; gleicher Name -> GLEICH")
    void name() {
        gib(10_000L + 2_500L);
        stall.kaufe(ANNA, "black", "none", -1L, T0);
        Stallbuch.Antwort erst = stall.bieteName(ANNA, "Blitz");
        assertEquals(0L, erst.preis());
        assertEquals(Stallbuch.Bescheid.ERLEDIGT, stall.benenne(ANNA, "Blitz", 0L, T0)
                .bescheid());
        assertEquals("blitz", ablage.stand(ANNA).orElseThrow().name());
        assertEquals(2_500L, kasse.guthaben(ANNA));
        assertEquals(0L, gebucht(Buchungsgrund.PFERD_NAME));
        assertEquals(Stallbuch.Bescheid.GLEICH,
                stall.benenne(ANNA, "blitz", -1L, T0).bescheid());
        assertEquals(2_500L, stall.bieteName(ANNA, "donner").preis());
        assertEquals(Stallbuch.Bescheid.ERLEDIGT,
                stall.benenne(ANNA, "donner", 2_500L, T0).bescheid());
        assertEquals(0L, kasse.guthaben(ANNA));
        assertEquals(1L, gebucht(Buchungsgrund.PFERD_NAME));
        assertEquals(Stallbuch.Bescheid.UNGUELTIG,
                stall.bieteName(ANNA, "x!").bescheid());
    }

    @Test
    @DisplayName("Ruestung aus der Liste; dieselbe noch einmal -> GLEICH")
    void ruestung() {
        gib(10_000L + 6_000L);
        stall.kaufe(ANNA, "black", "none", -1L, T0);
        assertEquals(Stallbuch.Bescheid.UNGUELTIG,
                stall.bieteRuestung(ANNA, "netherite_horse_armor").bescheid());
        assertEquals(Stallbuch.Bescheid.ERLEDIGT,
                stall.ruestung(ANNA, "iron_horse_armor", 6_000L, T0).bescheid());
        assertEquals("iron_horse_armor", ablage.stand(ANNA).orElseThrow().ruestung());
        assertEquals(Stallbuch.Bescheid.GLEICH,
                stall.bieteRuestung(ANNA, "iron_horse_armor").bescheid());
        assertEquals(1L, gebucht(Buchungsgrund.PFERD_RUESTUNG));
    }

    @Test
    @DisplayName("STEUERSCHULD sperrt Kauf, Stufe, Ruestung und Name - Geld reicht")
    void steuerschuld() {
        gib(100_000L);
        stall.kaufe(ANNA, "black", "none", -1L, T0);
        stall.gibSteuersperre(new NurBundkaufGesperrt(ANNA));
        UUID bert = new UUID(0L, 2L);
        kasse.eroeffne(bert);
        assertEquals(Stallbuch.Bescheid.STEUERSCHULD,
                stall.stufe(ANNA, Pferdestand.Eigenschaft.SPRUNG, -1L, T0).bescheid());
        assertEquals(Stallbuch.Bescheid.STEUERSCHULD,
                stall.bieteRuestung(ANNA, "iron_horse_armor").bescheid());
        assertEquals(Stallbuch.Bescheid.STEUERSCHULD,
                stall.benenne(ANNA, "blitz", -1L, T0).bescheid());
        assertEquals(90_000L, kasse.guthaben(ANNA));
        assertEquals(0L, gebucht(Buchungsgrund.PFERD_STUFE));
        // Der Zwilling ohne Schuld kommt bis zum Geld - die Sperre trifft nur ANNA.
        assertEquals(Stallbuch.Bescheid.ZU_WENIG_GELD,
                stall.kaufe(bert, "black", "none", -1L, T0).bescheid());
    }

    @Test
    @DisplayName("STEUERSCHULD sperrt den Kauf selbst")
    void steuerschuldKauf() {
        gib(100_000L);
        stall.gibSteuersperre(new NurBundkaufGesperrt(ANNA));
        assertEquals(Stallbuch.Bescheid.STEUERSCHULD,
                stall.kaufe(ANNA, "black", "none", -1L, T0).bescheid());
        assertTrue(ablage.stand(ANNA).isEmpty());
    }

    @Test
    @DisplayName("Preisaenderung zwischen Angebot und Bestaetigung -> NEUES_ANGEBOT, nichts gebucht")
    void neuesAngebot() {
        gib(100_000L);
        long alt = stall.bieteKauf(ANNA, "black", "none").preis();
        Pferdewerte v = Pferdewerte.VORGABE;
        werte.set(new Pferdewerte(true, 12_000L, v.stufenHoechstens(), v.stufe0(), v.stufe5(),
                v.stufenpreis(), v.ruestung(), v.felle(), v.abzeichen(), v.tierarztGrund(),
                v.tierarztJeStufe(), v.umbenennen(), v.reichweite()));
        Stallbuch.Antwort a = stall.kaufe(ANNA, "black", "none", alt, T0);
        assertEquals(Stallbuch.Bescheid.NEUES_ANGEBOT, a.bescheid());
        assertEquals(12_000L, a.preis());
        assertTrue(ablage.stand(ANNA).isEmpty());
        assertEquals(100_000L, kasse.guthaben(ANNA));
        assertEquals(Stallbuch.Bescheid.ERLEDIGT,
                stall.kaufe(ANNA, "black", "none", a.preis(), T0).bescheid());
        assertEquals(88_000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("Stall aus -> AUS vor allem anderen")
    void aus() {
        Pferdewerte v = Pferdewerte.VORGABE;
        werte.set(new Pferdewerte(false, v.kaufpreis(), v.stufenHoechstens(), v.stufe0(),
                v.stufe5(), v.stufenpreis(), v.ruestung(), v.felle(), v.abzeichen(),
                v.tierarztGrund(), v.tierarztJeStufe(), v.umbenennen(), v.reichweite()));
        stall.gibSteuersperre(new NurBundkaufGesperrt(ANNA));
        assertEquals(Stallbuch.Bescheid.AUS,
                stall.kaufe(ANNA, "lila", "none", -1L, T0).bescheid());
    }

    @Test
    @DisplayName("Fell oder Abzeichen null -> UNGUELTIG, keine Ausnahme [C5]")
    void nullEingabe() {
        gib(30_000L);
        assertEquals(Stallbuch.Bescheid.UNGUELTIG,
                stall.bieteKauf(ANNA, null, "none").bescheid());
        assertEquals(Stallbuch.Bescheid.UNGUELTIG,
                stall.bieteKauf(ANNA, "black", null).bescheid());
        assertEquals(Stallbuch.Bescheid.UNGUELTIG,
                stall.kaufe(ANNA, null, null, -1L, T0).bescheid());
        assertTrue(ablage.stand(ANNA).isEmpty());
        assertEquals(30_000L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("Im Zug gelten die frisch gelesenen Werte: gestrichenes Fell -> UNGUELTIG [C5]")
    void frischImZug() {
        gib(30_000L);
        Pferdewerte v = Pferdewerte.VORGABE;
        Pferdewerte ohneSchwarz = new Pferdewerte(v.an(), v.kaufpreis(), v.stufenHoechstens(),
                v.stufe0(), v.stufe5(), v.stufenpreis(), v.ruestung(),
                java.util.List.of("white"), v.abzeichen(), v.tierarztGrund(),
                v.tierarztJeStufe(), v.umbenennen(), v.reichweite());
        // Der Zug laedt "neu", bevor er die Tat ausfuehrt - genau zwischen Pruefung und Zug.
        Zug neuladen = new Zug() {
            @Override
            public <T> T fuehreAus(java.util.function.Supplier<T> tat) {
                werte.set(ohneSchwarz);
                return tat.get();
            }
        };
        Stallbuch b = new Stallbuch(ablage, werte::get, kasse, neuladen);
        assertEquals(Stallbuch.Bescheid.UNGUELTIG,
                b.kaufe(ANNA, "black", "none", 10_000L, T0).bescheid());
        assertTrue(ablage.stand(ANNA).isEmpty());
        assertEquals(30_000L, kasse.guthaben(ANNA));
        assertEquals(0L, gebucht(Buchungsgrund.PFERD_KAUF));
    }

    @Test
    @DisplayName("Ungewiss -> UNGEWISS (vielleicht gebucht), nie ein stilles Nichts")
    void ungewiss() {
        gib(100_000L);
        Zug wirft = new Zug() {
            @Override
            public <T> T fuehreAus(java.util.function.Supplier<T> tat) {
                tat.get();
                throw new Zug.Ungewiss(new RuntimeException("Leitung weg"));
            }
        };
        Stallbuch b = new Stallbuch(ablage, werte::get, kasse, wirft);
        Stallbuch.Antwort a = b.kaufe(ANNA, "black", "none", -1L, T0);
        assertEquals(Stallbuch.Bescheid.UNGEWISS, a.bescheid());
        assertEquals(10_000L, a.preis());
        assertFalse(a.stand().isPresent());
    }

    @Test
    @DisplayName("Ablage: lege nur einmal, ersetze nur vom gelesenen Stand aus")
    void ablageVertrag() {
        Pferdestand neu = Pferdestand.neu(ANNA, "black", "none", T0);
        assertTrue(ablage.lege(neu));
        assertFalse(ablage.lege(Pferdestand.neu(ANNA, "white", "none", T0)));
        Pferdestand eins = neu.mitStufe(Pferdestand.Eigenschaft.TEMPO, T0);
        assertTrue(ablage.ersetze(neu, eins));
        // Vom alten Stand aus ein zweites Mal: abgewiesen.
        assertFalse(ablage.ersetze(neu, neu.mitStufe(Pferdestand.Eigenschaft.TEMPO, T0)));
        assertEquals(1, ablage.stand(ANNA).orElseThrow().tempo());
        assertTrue(eins.geaendertAm().isAfter(neu.geaendertAm()),
                "dieselbe Millisekunde: die Schranke ruckt trotzdem weiter");
    }
}
