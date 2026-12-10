package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Stadtfest [09.12.2026, E17, J3]: Buchen, Abstand, Sperre, Absage, Takt. */
@DisplayName("Stadtfest - Festbuch (Bahn E17)")
class FestBahnETest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Wirtschaftsstand VORGABE =
            new Wirtschaftsstand(Wirtschaftswerte.VORGABE);
    private static final Warpverzeichnis WARPS =
            Warpverzeichnis.ausWelten(List.of("kornmark", "altfurt", "freistaedte"));
    /** Feste Uhr - nie Instant.now() im Gepruefen. */
    private static final Instant JETZT = Instant.parse("2026-12-09T18:00:00Z");
    private static final long KLEIN = 25_000L;

    private final UUID anna = UUID.randomUUID();
    private final UUID bert = UUID.randomUUID();

    private Freistadtbuch freistaedte;
    private Stadtkasse stadtkasse;
    private SpeicherFeste ablage;
    private Festbuch buch;

    @BeforeEach
    void aufbauen() {
        Kasse kasse = new SpeicherKasse(10_000_000L);
        stadtkasse = new Stadtkasse(new SpeicherKasse(0L));
        freistaedte = new Freistadtbuch(Feldgrenze.freistaedte(), new SpeicherLager(), kasse,
                stadtkasse, WARPS, VORGABE, new Kosmetikattrappe(), new Speicherzug());
        ablage = new SpeicherFeste();
        buch = new Festbuch(ablage, () -> Festwerte.VORGABE, stadtkasse, new Speicherzug());
    }

    private Parzelle stadt(UUID wer, String name, long guthaben) {
        freistaedte.gruende(WELT, wer, name, 99);
        Parzelle stadt = freistaedte.staedte(WELT).stream()
                .filter(s -> s.gehoert(wer)).findFirst().orElseThrow();
        if (guthaben > 0L) {
            stadtkasse.einzahlen(stadt, guthaben, Buchungsgrund.STADTKASSE_GEBUEHR);
        }
        return stadt;
    }

    private Festbuch.Antwort buche(Parzelle stadt, UUID wer, Instant beginn, Instant jetzt) {
        return buch.buche(stadt, wer, "klein", WELT, 10, 64, 10, beginn, KLEIN, jetzt);
    }

    private long festbuchungen(Parzelle stadt) {
        return stadtkasse.verlauf(stadt, 100).stream()
                .filter(b -> b.grund() == Buchungsgrund.STADTKASSE_FEST).count();
    }

    @Test
    @DisplayName("31ua-39 - bucht STADTKASSE_FEST genau einmal: Ja-Seite nennt den Preis,"
            + " der Doppelklick trifft den Abstand und bucht nichts")
    void buchtEinmal() {
        Parzelle stadt = stadt(anna, "annastadt", 200_000L);
        Festbuch.Antwort angebot = buch.biete(stadt, anna, "klein", JETZT, JETZT);
        assertEquals(Festbuch.Bescheid.ANGEBOT, angebot.bescheid());
        assertEquals(KLEIN, angebot.preis());
        assertTrue(ablage.offene().isEmpty(), "das Angebot bucht nichts");
        Festbuch.Antwort erst = buche(stadt, anna, JETZT, JETZT);
        assertEquals(Festbuch.Bescheid.GEBUCHT, erst.bescheid());
        assertEquals(Festablage.GEPLANT, erst.fest().orElseThrow().zustand());
        assertEquals(JETZT.plus(Duration.ofMinutes(5)), erst.fest().orElseThrow().ende());
        Festbuch.Antwort zweit = buche(stadt, anna, JETZT, JETZT);
        assertEquals(Festbuch.Bescheid.ABSTAND, zweit.bescheid());
        assertEquals(175_000L, stadtkasse.stand(stadt));
        assertEquals(1L, festbuchungen(stadt));
        assertEquals(1, ablage.offene().size());
        assertEquals(Festbuch.Bescheid.NEUES_ANGEBOT,
                buch.buche(stadt, anna, "klein", WELT, 0, 0, 0, JETZT.plusSeconds(86_400L),
                        KLEIN - 1L, JETZT).bescheid(),
                "ein anderer Preis als auf der Ja-Seite bucht nichts");
        assertEquals(Festbuch.Bescheid.UNBEKANNTES_PAKET,
                buch.biete(stadt, anna, "riesig", JETZT, JETZT).bescheid());
    }

    @Test
    @DisplayName("31ua-40 - serverweit 30 Minuten Abstand: 29 nach dem Ende abgewiesen,"
            + " 30 nach dem Ende gebucht")
    void abstand() {
        Parzelle a = stadt(anna, "annastadt", 200_000L);
        Parzelle b = stadt(bert, "bertstadt", 200_000L);
        assertEquals(Festbuch.Bescheid.GEBUCHT, buche(a, anna, JETZT, JETZT).bescheid());
        Instant ende = JETZT.plus(Duration.ofMinutes(5));
        Festbuch.Antwort zuNah = buche(b, bert, ende.plus(Duration.ofMinutes(29)), JETZT);
        assertEquals(Festbuch.Bescheid.ABSTAND, zuNah.bescheid());
        assertEquals("annastadt", zuNah.naechstes().orElseThrow().stadt());
        assertEquals(200_000L, stadtkasse.stand(b));
        assertEquals(Festbuch.Bescheid.GEBUCHT,
                buche(b, bert, ende.plus(Duration.ofMinutes(30)), JETZT).bescheid());
        assertEquals(175_000L, stadtkasse.stand(b));
    }

    @Test
    @DisplayName("31ua-41 - Steuerschuld der Stadt sperrt das Fest; nichts gebucht")
    void steuerschuld() {
        Parzelle stadt = stadt(anna, "annastadt", 200_000L);
        buch.gibSteuersperre(GesperrteSteuer.stadt(stadt));
        assertEquals(Festbuch.Bescheid.STEUERSCHULD,
                buch.biete(stadt, anna, "klein", JETZT, JETZT).bescheid());
        assertEquals(Festbuch.Bescheid.STEUERSCHULD, buche(stadt, anna, JETZT, JETZT).bescheid());
        assertEquals(200_000L, stadtkasse.stand(stadt));
        assertTrue(ablage.offene().isEmpty());
    }

    @Test
    @DisplayName("31ua-42 - zu wenig in der Stadtkasse: abgewiesen ohne Buchung und ohne Zeile")
    void zuWenig() {
        Parzelle stadt = stadt(anna, "annastadt", KLEIN - 1L);
        assertEquals(Festbuch.Bescheid.ZU_WENIG, buche(stadt, anna, JETZT, JETZT).bescheid());
        assertEquals(KLEIN - 1L, stadtkasse.stand(stadt));
        assertEquals(0L, festbuchungen(stadt));
        assertTrue(ablage.offene().isEmpty());
    }

    @Test
    @DisplayName("31ua-43 - Absage bis 60 Minuten vorher: 90 % zurueck, einmal; danach"
            + " nichts und das Fest bleibt")
    void absage() {
        Parzelle stadt = stadt(anna, "annastadt", 200_000L);
        Instant beginn = JETZT.plus(Duration.ofHours(2));
        long id = buche(stadt, anna, beginn, JETZT).fest().orElseThrow().id();
        Festbuch.Antwort ab = buch.sageAb(stadt, anna, id, beginn.minus(Duration.ofHours(1)));
        assertEquals(Festbuch.Bescheid.ABGESAGT, ab.bescheid());
        assertEquals(22_500L, ab.erstattung());
        assertEquals(197_500L, stadtkasse.stand(stadt));
        assertEquals(Festbuch.Bescheid.KEIN_FEST,
                buch.sageAb(stadt, anna, id, JETZT).bescheid(), "doppelte Absage");
        assertEquals(197_500L, stadtkasse.stand(stadt));
        long zwei = buche(stadt, anna, beginn, JETZT).fest().orElseThrow().id();
        Festbuch.Antwort spaet = buch.sageAb(stadt, anna, zwei,
                beginn.minus(Duration.ofMinutes(60)).plusSeconds(1L));
        assertEquals(Festbuch.Bescheid.ZU_SPAET, spaet.bescheid());
        assertEquals(172_500L, stadtkasse.stand(stadt));
        assertEquals(Festablage.GEPLANT, ablage.lies(zwei).orElseThrow().zustand());
    }

    @Test
    @DisplayName("31ua-44 - ungewisser Zug heisst vielleicht gebucht: das Fest frisch gelesen")
    void ungewiss() {
        Parzelle stadt = stadt(anna, "annastadt", 200_000L);
        Zug ungewiss = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                tat.get();
                throw new Zug.Ungewiss(new IllegalStateException("Festschreiben"));
            }
        };
        Festbuch unklar = new Festbuch(ablage, () -> Festwerte.VORGABE, stadtkasse, ungewiss);
        Instant krumm = JETZT.plusNanos(5_123_456L);
        Festbuch.Antwort a = unklar.buche(stadt, anna, "klein", WELT, 1, 2, 3, krumm, KLEIN,
                JETZT);
        assertEquals(Festbuch.Bescheid.UNGEWISS, a.bescheid());
        assertTrue(a.fest().isPresent(), "die Zeile ist da - vielleicht gebucht");
        assertEquals(JETZT.plusMillis(5L), a.fest().orElseThrow().beginn(),
                "Beginn auf Millisekunden wie DATETIME(3), sonst findet das Nachlesen nichts");
    }

    @Test
    @DisplayName("31ua-45 - ein Nicht-Besitzer bucht nicht und sagt nicht ab")
    void fremde() {
        Parzelle stadt = stadt(anna, "annastadt", 200_000L);
        assertEquals(Festbuch.Bescheid.FREMDE_STADT, buche(stadt, bert, JETZT, JETZT).bescheid());
        long id = buche(stadt, anna, JETZT.plus(Duration.ofHours(3)), JETZT).fest()
                .orElseThrow().id();
        assertEquals(Festbuch.Bescheid.FREMDE_STADT,
                buch.sageAb(stadt, bert, id, JETZT).bescheid());
        assertEquals(175_000L, stadtkasse.stand(stadt));
    }

    @Test
    @DisplayName("31ua-46 - Takt: Beginn und Ende je genau einmal; ein verpasstes Fest endet"
            + " still")
    void takt() {
        Parzelle stadt = stadt(anna, "annastadt", 500_000L);
        Instant beginn = JETZT.plus(Duration.ofHours(1));
        long id = buche(stadt, anna, beginn, JETZT).fest().orElseThrow().id();
        assertTrue(buch.takt(JETZT).isEmpty());
        List<Festbuch.Wechsel> los = buch.takt(beginn);
        assertEquals(1, los.size());
        assertTrue(los.get(0).begonnen());
        assertTrue(buch.takt(beginn.plusSeconds(1L)).isEmpty(), "Beginn nur einmal");
        assertTrue(buch.laeuftIn(Stadtkasse.konto(stadt), beginn.plusSeconds(1L)));
        Instant ende = beginn.plus(Duration.ofMinutes(5));
        List<Festbuch.Wechsel> aus = buch.takt(ende);
        assertEquals(1, aus.size());
        assertTrue(!aus.get(0).begonnen());
        assertTrue(buch.takt(ende.plusSeconds(1L)).isEmpty(), "Ende nur einmal");
        assertEquals(Festablage.VORBEI, ablage.lies(id).orElseThrow().zustand());
        Instant spaeter = JETZT.plus(Duration.ofHours(5));
        long verpasst = buche(stadt, anna, spaeter, JETZT).fest().orElseThrow().id();
        assertTrue(buch.takt(spaeter.plus(Duration.ofHours(1))).isEmpty(),
                "Server war aus: keine Ansage");
        assertEquals(Festablage.VORBEI, ablage.lies(verpasst).orElseThrow().zustand());
    }

    @Test
    @DisplayName("31ua-47 - hoechstens EIN offenes Fest je Stadt: ein zweites mit genug Abstand"
            + " abgewiesen, ohne Buchung; nach der Absage geht es wieder [E18, Pruefer 17]")
    void einOffenesJeStadt() {
        Parzelle stadt = stadt(anna, "annastadt", 500_000L);
        Instant beginn = JETZT.plus(Duration.ofHours(2));
        long id = buche(stadt, anna, beginn, JETZT).fest().orElseThrow().id();
        Instant weit = beginn.plus(Duration.ofHours(10));
        Festbuch.Antwort angebot = buch.biete(stadt, anna, "klein", weit, JETZT);
        assertEquals(Festbuch.Bescheid.SCHON_GEPLANT, angebot.bescheid(), "schon die Ja-Seite");
        assertEquals(id, angebot.naechstes().orElseThrow().id());
        Festbuch.Antwort zweit = buche(stadt, anna, weit, JETZT);
        assertEquals(Festbuch.Bescheid.SCHON_GEPLANT, zweit.bescheid());
        assertEquals(475_000L, stadtkasse.stand(stadt));
        assertEquals(1L, festbuchungen(stadt));
        assertEquals(Festbuch.Bescheid.ABGESAGT, buch.sageAb(stadt, anna, id, JETZT).bescheid());
        assertEquals(Festbuch.Bescheid.GEBUCHT, buche(stadt, anna, weit, JETZT).bescheid(),
                "Gegenprobe: ohne offenes Fest bucht die Stadt wieder");
        Parzelle andere = stadt(bert, "bertstadt", 500_000L);
        assertEquals(Festbuch.Bescheid.GEBUCHT, buche(andere, bert, JETZT, JETZT).bescheid(),
                "eine ANDERE Stadt ist davon nicht betroffen");
    }

    @Test
    @DisplayName("31ua-48 - SCHON_GEPLANT auch frisch im Zug: ein Fest, das zwischen Pruefung"
            + " und Zug dazukommt, haelt die zweite Buchung auf")
    void einOffenesImZug() {
        Parzelle stadt = stadt(anna, "annastadt", 500_000L);
        Zug dazwischen = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                ablage.lege(stadt.kasse(), "annastadt", "klein", KLEIN, WELT, 0, 0, 0,
                        JETZT.plus(Duration.ofHours(20)), JETZT.plus(Duration.ofHours(21)));
                return tat.get();
            }
        };
        Festbuch zweiter = new Festbuch(ablage, () -> Festwerte.VORGABE, stadtkasse,
                dazwischen);
        Festbuch.Antwort a = zweiter.buche(stadt, anna, "klein", WELT, 1, 2, 3, JETZT, KLEIN,
                JETZT);
        assertEquals(Festbuch.Bescheid.SCHON_GEPLANT, a.bescheid());
        assertEquals(500_000L, stadtkasse.stand(stadt));
        assertEquals(1, ablage.offene().size());
    }

    @Test
    @DisplayName("31ua-49 - Beginn hoechstens vorlauf-stunden voraus: 24 Std. gebucht, 24 Std."
            + " und 1 Sek. abgewiesen; 0 heisst keine Grenze")
    void vorlauf() {
        // Die Probe setzt ihren Vorlauf selbst (24) - nicht die Vorgabe [E23: ab Werk 48].
        Festwerte vierundzwanzig = new Festwerte(true, 30, 90, 60, Festwerte.VORGABE.pakete(),
                24);
        buch = new Festbuch(ablage, () -> vierundzwanzig, stadtkasse, new Speicherzug());
        Parzelle stadt = stadt(anna, "annastadt", 500_000L);
        Instant grenze = JETZT.plus(Duration.ofHours(24));
        Festbuch.Antwort zuWeit = buche(stadt, anna, grenze.plusSeconds(1L), JETZT);
        assertEquals(Festbuch.Bescheid.ZU_WEIT, zuWeit.bescheid());
        assertEquals(Festbuch.Bescheid.ZU_WEIT,
                buch.biete(stadt, anna, "klein", grenze.plusSeconds(1L), JETZT).bescheid());
        assertEquals(500_000L, stadtkasse.stand(stadt));
        assertTrue(ablage.offene().isEmpty());
        assertEquals(Festbuch.Bescheid.GEBUCHT, buche(stadt, anna, grenze, JETZT).bescheid(),
                "Gegenprobe: genau auf der Grenze");
        Festwerte ohne = new Festwerte(true, 30, 90, 60, Festwerte.VORGABE.pakete(), 0);
        Festbuch frei = new Festbuch(new SpeicherFeste(), () -> ohne, stadtkasse,
                new Speicherzug());
        Parzelle andere = stadt(bert, "bertstadt", 500_000L);
        assertEquals(Festbuch.Bescheid.GEBUCHT, frei.buche(andere, bert, "klein", WELT, 0, 0, 0,
                JETZT.plus(Duration.ofDays(30)), KLEIN, JETZT).bescheid(), "0 = keine Grenze");
    }

    /** Werte mit gross 24 Std. Mindestvorlauf, Vorlauf 48 - von der Probe gesetzt [E23]. */
    private static Festwerte mitMindest() {
        java.util.Map<String, Festwerte.Paket> pakete = new java.util.LinkedHashMap<>();
        pakete.put("klein", new Festwerte.Paket(KLEIN, 5, 0));
        pakete.put("gross", new Festwerte.Paket(100_000L, 15, 24));
        return new Festwerte(true, 30, 90, 60, pakete, 48);
    }

    @Test
    @DisplayName("31ua-82 - Mindestvorlauf im Kern: gross sofort und in 1 Std. ZU_FRUEH (nichts"
            + " gebucht, auch die Ja-Seite); 24 Std. minus Kulanz gebucht, 1 ms davor nicht;"
            + " klein sofort mit krummer Uhr gebucht [E23]")
    void mindestvorlauf() {
        Festwerte w = mitMindest();
        buch = new Festbuch(ablage, () -> w, stadtkasse, new Speicherzug());
        List<Festablage.Fest> gehoert = new java.util.ArrayList<>();
        buch.gibNachBuchung(gehoert::add);
        Parzelle stadt = stadt(anna, "annastadt", 500_000L);
        for (Instant beginn : List.of(JETZT, JETZT.plus(Duration.ofHours(1)))) {
            Festbuch.Antwort a = buch.buche(stadt, anna, "gross", WELT, 10, 64, 10, beginn,
                    100_000L, JETZT);
            assertEquals(Festbuch.Bescheid.ZU_FRUEH, a.bescheid(), beginn.toString());
            assertEquals(100_000L, a.preis());
            assertEquals(Festbuch.Bescheid.ZU_FRUEH,
                    buch.biete(stadt, anna, "gross", beginn, JETZT).bescheid());
        }
        Instant grenze = JETZT.plus(Duration.ofHours(24)).minus(Festbuch.KULANZ);
        assertEquals(Festbuch.Bescheid.ZU_FRUEH, buch.buche(stadt, anna, "gross", WELT, 10, 64,
                10, grenze.minusMillis(1L), 100_000L, JETZT).bescheid(), "1 ms vor der Kulanz");
        assertEquals(500_000L, stadtkasse.stand(stadt), "nichts abgebucht");
        assertTrue(ablage.offene().isEmpty(), "nichts gebucht");
        assertTrue(gehoert.isEmpty(), "keine Ansage ohne Buchung");
        assertEquals(Festbuch.Bescheid.GEBUCHT, buch.buche(stadt, anna, "gross", WELT, 10, 64,
                10, grenze, 100_000L, JETZT).bescheid(), "genau auf der Kulanzgrenze");
        assertEquals(1, gehoert.size(), "der Haken genau einmal");
        assertEquals("gross", gehoert.get(0).paket());
        Parzelle andere = stadt(bert, "bertstadt", 500_000L);
        Instant krumm = JETZT.plus(Duration.ofDays(2)).plusNanos(123_456L);
        Festbuch.Antwort sofort = buch.buche(andere, bert, "klein", WELT, 0, 0, 0, krumm, KLEIN,
                krumm);
        assertEquals(Festbuch.Bescheid.GEBUCHT, sofort.bescheid(),
                "klein ohne Mindestvorlauf: sofort auch mit Nanosekunden");
        assertEquals(2, gehoert.size(), "der Haken hoert jede sichere Buchung");
    }

    @Test
    @DisplayName("31ua-83 - ungewisse Buchung ruft den Haken nach der Buchung NICHT (keine Ansage),"
            + " ein werfender Haken kippt die Buchung nicht [E23]")
    void hakenNurBeiGebucht() {
        Festwerte w = mitMindest();
        Parzelle stadt = stadt(anna, "annastadt", 500_000L);
        Zug ungewiss = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                tat.get();
                throw new Zug.Ungewiss(new IllegalStateException("Festschreiben"));
            }
        };
        Festbuch unklar = new Festbuch(ablage, () -> w, stadtkasse, ungewiss);
        List<Festablage.Fest> gehoert = new java.util.ArrayList<>();
        unklar.gibNachBuchung(gehoert::add);
        Festbuch.Antwort a = unklar.buche(stadt, anna, "gross", WELT, 1, 2, 3,
                JETZT.plus(Duration.ofHours(30)), 100_000L, JETZT);
        assertEquals(Festbuch.Bescheid.UNGEWISS, a.bescheid());
        assertTrue(a.fest().isPresent(), "vielleicht gebucht - die Zeile ist da");
        assertTrue(gehoert.isEmpty(), "bei UNGEWISS keine Ansage");
        Festbuch laut = new Festbuch(new SpeicherFeste(), () -> w, stadtkasse,
                new Speicherzug());
        laut.gibNachBuchung(f -> {
            throw new IllegalStateException("Ansage kaputt");
        });
        Parzelle andere = stadt(bert, "bertstadt", 500_000L);
        assertEquals(Festbuch.Bescheid.GEBUCHT, laut.buche(andere, bert, "gross", WELT, 1, 2, 3,
                JETZT.plus(Duration.ofHours(30)), 100_000L, JETZT).bescheid());
    }

    @Test
    @DisplayName("31ua-95 - Haken nach der Absage: nur bei ABGESAGT genau einmal mit dem Fest;"
            + " nie bei ZU_SPAET, UNGEWISS oder Stadtende; ein Wurf kippt die Absage nicht [E24]")
    void hakenNachAbsage() {
        Festwerte w = mitMindest();
        buch = new Festbuch(ablage, () -> w, stadtkasse, new Speicherzug());
        List<Festablage.Fest> gehoert = new java.util.ArrayList<>();
        buch.gibNachAbsage(gehoert::add);
        Parzelle stadt = stadt(anna, "annastadt", 500_000L);
        Festablage.Fest fest = buch.buche(stadt, anna, "gross", WELT, 1, 2, 3,
                JETZT.plus(Duration.ofHours(30)), 100_000L, JETZT).fest().orElseThrow();
        assertEquals(Festbuch.Bescheid.ZU_SPAET, buch.sageAb(stadt, anna, fest.id(),
                fest.beginn().minusSeconds(60L)).bescheid());
        assertTrue(gehoert.isEmpty(), "zu spaet: keine Ansage");
        assertEquals(Festbuch.Bescheid.ABGESAGT,
                buch.sageAb(stadt, anna, fest.id(), JETZT).bescheid());
        assertEquals(List.of(fest), gehoert, "genau einmal, das Fest vor der Absage");
        assertEquals(Festbuch.Bescheid.KEIN_FEST,
                buch.sageAb(stadt, anna, fest.id(), JETZT).bescheid());
        assertEquals(1, gehoert.size(), "eine zweite Absage ruft ihn nicht");

        Festablage.Fest zweites = buch.buche(stadt, anna, "gross", WELT, 1, 2, 3,
                JETZT.plus(Duration.ofHours(40)), 100_000L, JETZT).fest().orElseThrow();
        buch.beendeStadt(stadt);
        assertEquals(Festablage.ABGESAGT, ablage.lies(zweites.id()).orElseThrow().zustand());
        assertEquals(1, gehoert.size(), "das Stadtende ruft ihn nicht");

        Zug ungewiss = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                tat.get();
                throw new Zug.Ungewiss(new IllegalStateException("Festschreiben"));
            }
        };
        Parzelle andere = stadt(bert, "bertstadt", 500_000L);
        Festablage.Fest drittes = buch.buche(andere, bert, "gross", WELT, 1, 2, 3,
                JETZT.plus(Duration.ofHours(44)), 100_000L, JETZT).fest().orElseThrow();
        Festbuch unklar = new Festbuch(ablage, () -> w, stadtkasse, ungewiss);
        unklar.gibNachAbsage(gehoert::add);
        assertEquals(Festbuch.Bescheid.UNGEWISS,
                unklar.sageAb(andere, bert, drittes.id(), JETZT).bescheid());
        assertEquals(1, gehoert.size(), "bei UNGEWISS keine Ansage");

        SpeicherFeste frisch = new SpeicherFeste();
        Festbuch laut = new Festbuch(frisch, () -> w, stadtkasse, new Speicherzug());
        laut.gibNachAbsage(f -> {
            throw new IllegalStateException("Ansage kaputt");
        });
        Festablage.Fest viertes = laut.buche(andere, bert, "gross", WELT, 1, 2, 3,
                JETZT.plus(Duration.ofHours(30)), 100_000L, JETZT).fest().orElseThrow();
        long vorher = stadtkasse.stand(andere);
        assertEquals(Festbuch.Bescheid.ABGESAGT,
                laut.sageAb(andere, bert, viertes.id(), JETZT).bescheid());
        assertEquals(Festablage.ABGESAGT, frisch.lies(viertes.id()).orElseThrow().zustand());
        assertTrue(stadtkasse.stand(andere) > vorher, "erstattet trotz werfender Ansage");
    }
}
