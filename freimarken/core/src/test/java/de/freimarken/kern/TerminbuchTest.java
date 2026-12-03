package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.freimarken.kern.Terminbuch.Ansage;
import de.freimarken.kern.Terminbuch.Bescheid;
import de.freimarken.kern.Terminbuch.Entscheid;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Der Kalender: was mit einem Termin wann geht")
class TerminbuchTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    /** 18:00 in Berlin. */
    private static final Instant JETZT = Instant.parse("2026-12-03T17:00:00Z");
    private static final UUID LEITER = new UUID(0L, 1L);
    private static final UUID ANNA = new UUID(0L, 2L);
    private static final String UNSICHTBAR = "a" + Character.toString(0x202E) + "b";

    private final SpeicherTermine ablage = new SpeicherTermine();
    private final SpeicherChronik chronik = new SpeicherChronik();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final Zugattrappe zug = new Zugattrappe(new Speicherzug());
    private Terminwerte werte = new Terminwerte(List.of(60, 10, 0), 90, 3, 2, 1_000L);
    private final Terminbuch buch = buch(ablage);

    private Terminbuch buch(Terminablage darunter) {
        return new Terminbuch(zug.um(Terminablage.class, "termine", darunter),
                zug.um(Chronikablage.class, "chronik", chronik),
                zug.um(Kasse.class, "kasse", kasse), zug, () -> werte, () -> BERLIN);
    }

    private static Instant in(long minuten) {
        return JETZT.plusSeconds(minuten * 60L);
    }

    private Termin lege(String titel, long beginn, long ende) {
        return ablage.lege(titel, "", in(beginn), in(ende), LEITER, JETZT);
    }

    private long fest() {
        ablage.setzeFest("angelwettbewerb", "Angeln", "", in(30), in(90), JETZT);
        return ablage.kommende(JETZT).stream().filter(Termin::fest).findFirst().orElseThrow()
                .nummer();
    }

    private Termin stand(Termin termin) {
        return ablage.hole(termin.nummer()).orElseThrow();
    }

    private static void ist(Bescheid bescheid, Termin termin, Entscheid entscheid) {
        assertEquals(new Entscheid(bescheid, Optional.ofNullable(termin), 0L, Optional.empty()),
                entscheid);
    }

    @Test
    @DisplayName("Ohne eines seiner Teile gibt es keinen Kalender")
    void vollstaendig() {
        for (int fehlt = 0; fehlt < 6; fehlt++) {
            int wer = fehlt;
            assertThrows(IllegalArgumentException.class, () -> new Terminbuch(
                    wer == 0 ? null : ablage, wer == 5 ? null : chronik, wer == 1 ? null : kasse,
                    wer == 2 ? null : zug, wer == 3 ? null : () -> werte,
                    wer == 4 ? null : () -> BERLIN));
        }
    }

    // ---- Anlegen

    @Test
    @DisplayName("Ein neuer Termin steht mit der eingestellten Dauer im Kalender")
    void neu() {
        Entscheid entscheid = buch.neu(LEITER, "24.12. 19:00 Adventsbauen", JETZT);

        Instant beginn = Instant.parse("2026-12-24T18:00:00Z");
        Termin termin = new Termin(1L, null, "Adventsbauen", "", beginn,
                beginn.plusSeconds(90L * 60L), null, LEITER, JETZT);
        ist(Bescheid.ANGELEGT, termin, entscheid);
        assertEquals(termin, stand(termin));
        assertEquals(Bescheid.ANGELEGT, buch.neu(null, "heute 19:00 Konsole", JETZT).bescheid());
    }

    @Test
    @DisplayName("Jede Klage hat ihren Bescheid, und angelegt ist dann nichts")
    void neuKlagt() {
        ist(Bescheid.ANGABE_TAG, null, buch.neu(LEITER, "bald 19:00 x", JETZT));
        ist(Bescheid.ANGABE_UHRZEIT, null, buch.neu(LEITER, "heute abends x", JETZT));
        ist(Bescheid.VERGANGEN, null, buch.neu(LEITER, "heute 17:00 x", JETZT));
        ist(Bescheid.ZU_WEIT, null, buch.neu(LEITER, "24.12.2028 17:00 x", JETZT));
        ist(Bescheid.OHNE_TITEL, null, buch.neu(LEITER, "heute 19:00", JETZT));
        for (String titel : List.of(UNSICHTBAR, "x".repeat(49), Character.toString(0xA7) + "c")) {
            ist(Bescheid.TEXT_UNBRAUCHBAR, null, buch.neu(LEITER, "heute 19:00 " + titel, JETZT));
        }
        assertEquals(List.of(), ablage.kommende(JETZT));
    }

    @Test
    @DisplayName("Die Hoechstzahl zaehlt abgesagte mit, vergangene und den Wettbewerb nicht")
    void zuViele() {
        fest();
        lege("vorbei", -9, 0);
        lege("eins", 5, 9);
        buch.sageAb(lege("zwei", 5, 9).nummer(), JETZT);

        assertEquals(Bescheid.ANGELEGT, buch.neu(LEITER, "heute 19:00 drei", JETZT).bescheid());
        ist(Bescheid.ZU_VIELE, null, buch.neu(LEITER, "heute 19:00 vier", JETZT));
        werte = new Terminwerte(List.of(), 60, 4, 2, 0L);
        assertEquals(Bescheid.ANGELEGT, buch.neu(LEITER, "heute 19:00 vier", JETZT).bescheid());
    }

    @Test
    @DisplayName("Wer nach GESTOERT wiederholt, hat den Termin trotzdem nur einmal")
    void neuWiederholt() {
        werte = new Terminwerte(List.of(), 60, 1, 10, 0L);
        // Schritt 2 ist das Schreiben: Der Termin steht, nur die Antwort kam nicht an.
        zug.wirftNach(2, new IllegalStateException("zu langsam"));
        assertEquals(Bescheid.GESTOERT,
                buch.neu(LEITER, "heute 19:00 Bauen", JETZT).bescheid());
        Termin termin = ablage.kommende(JETZT).getFirst();

        ist(Bescheid.ANGELEGT, termin, buch.neu(LEITER, "heute 19:00 Bauen", in(1)));
        assertEquals(List.of(termin), ablage.kommende(JETZT));
    }

    @Test
    @DisplayName("Derselbe Termin: gleicher Titel, Beginn und Anleger, von Hand, nicht abgesagt")
    void neuUnterscheidet() {
        werte = new Terminwerte(List.of(), 60, 50, 10, 0L);
        fest();
        ablage.aendere(lege("Bauen", 60, 90).abgesagt(JETZT));

        for (int mal = 0; mal < 2; mal++) {
            for (String angabe : List.of("heute 19:00 Bauen", "heute 19:00 Malen",
                    "heute 19:01 Bauen", "heute 18:30 Angeln")) {
                for (UUID wer : Arrays.asList(null, LEITER)) {
                    assertEquals(Bescheid.ANGELEGT, buch.neu(wer, angabe, JETZT).bescheid());
                }
            }
            assertEquals(2 + 8, ablage.kommende(JETZT).size());
        }
    }

    // ---- Aendern

    @Test
    @DisplayName("Beschreiben geht bis zum Ende")
    void beschreiben() {
        Termin termin = lege("laeuft", -5, 1);

        ist(Bescheid.GEAENDERT, termin.mitBeschreibung("Warp altfurt"),
                buch.beschreibe(termin.nummer(), "Warp altfurt", JETZT));
        assertEquals("Warp altfurt", stand(termin).beschreibung());
        for (String text : List.of(" ", UNSICHTBAR, "x".repeat(257))) {
            ist(Bescheid.TEXT_UNBRAUCHBAR, null, buch.beschreibe(termin.nummer(), text, JETZT));
        }
        ist(Bescheid.VORBEI, stand(termin), buch.beschreibe(termin.nummer(), "zu spaet", in(1)));
        assertEquals("Warp altfurt", stand(termin).beschreibung());
    }

    @Test
    @DisplayName("Die Dauer zaehlt ab dem Beginn, und ein neues Ende liegt nie vor jetzt")
    void dauer() {
        Termin termin = lege("laeuft", -30, 30);
        long nummer = termin.nummer();

        ist(Bescheid.GEAENDERT, termin.mitZeit(in(-30), in(90)), buch.dauer(nummer, "2h", JETZT));
        assertEquals(in(90), stand(termin).ende());
        assertEquals(Bescheid.GEAENDERT, buch.dauer(nummer, "14d", JETZT).bescheid());
        for (String wort : List.of("20161m", "dauerhaft", "2", "0h", "-2h")) {
            ist(Bescheid.DAUER_UNBRAUCHBAR, null, buch.dauer(nummer, wort, JETZT));
        }
        ist(Bescheid.GEAENDERT, termin.mitZeit(in(-30), JETZT), buch.dauer(nummer, "5m", JETZT));
        ist(Bescheid.VORBEI, stand(termin), buch.dauer(nummer, "2h", JETZT));
    }

    @Test
    @DisplayName("Verschieben behaelt die Dauer und braucht keinen Titel")
    void verschieben() {
        Termin termin = lege("Bauen", 5, 35);
        Instant beginn = Instant.parse("2026-12-25T19:00:00Z");

        ist(Bescheid.GEAENDERT, termin.mitZeit(beginn, beginn.plusSeconds(1_800L)),
                buch.verschiebe(termin.nummer(), "25.12. 20:00", JETZT));
        assertEquals(beginn, stand(termin).beginn());
        assertEquals(Bescheid.GEAENDERT,
                buch.verschiebe(termin.nummer(), "heute 18:10 egal", JETZT).bescheid());
        assertEquals("Bauen", stand(termin).titel());
        ist(Bescheid.VERGANGEN, null, buch.verschiebe(termin.nummer(), "heute 17:00", JETZT));
    }

    @Test
    @DisplayName("Absagen und Verschieben enden in der Sekunde des Beginns")
    void nurVorBeginn() {
        Termin termin = lege("Bauen", 5, 35);
        long nummer = termin.nummer();

        ist(Bescheid.SCHON_BEGONNEN, termin, buch.sageAb(nummer, in(5)));
        ist(Bescheid.SCHON_BEGONNEN, termin, buch.verschiebe(nummer, "morgen 18:00", in(5)));
        assertEquals(termin, stand(termin));

        Instant knapp = in(5).minusMillis(1L);
        ist(Bescheid.ABGESAGT, termin.abgesagt(knapp), buch.sageAb(nummer, knapp));
        assertEquals(termin.abgesagt(knapp), stand(termin));
    }

    @Test
    @DisplayName("An einem abgesagten Termin aendert sich nichts mehr")
    void abgesagt() {
        Termin termin = lege("Bauen", 5, 35).abgesagt(in(-1));
        ablage.aendere(termin);
        long nummer = termin.nummer();

        ist(Bescheid.ABGESAGT, termin, buch.sageAb(nummer, JETZT));
        ist(Bescheid.ABGESAGT, termin, buch.verschiebe(nummer, "morgen 18:00", JETZT));
        ist(Bescheid.ABGESAGT, termin, buch.beschreibe(nummer, "x", JETZT));
        ist(Bescheid.ABGESAGT, termin, buch.dauer(nummer, "2h", JETZT));
        ist(Bescheid.ABGESAGT, termin, buch.meldeAn(nummer, ANNA, JETZT));
        ist(Bescheid.ABGESAGT, termin, buch.preis(LEITER, nummer, ANNA, 5L, in(6)));
        assertEquals(termin, stand(termin));
        assertEquals(0, ablage.anmeldungen(nummer));
    }

    @Test
    @DisplayName("Die Zeile des Wettbewerbs aendert kein Befehl")
    void festeZeile() {
        long nummer = fest();
        Termin termin = ablage.hole(nummer).orElseThrow();

        ist(Bescheid.FEST, termin, buch.sageAb(nummer, JETZT));
        ist(Bescheid.FEST, termin, buch.verschiebe(nummer, "morgen 18:00", JETZT));
        ist(Bescheid.FEST, termin, buch.beschreibe(nummer, "x", JETZT));
        ist(Bescheid.FEST, termin, buch.dauer(nummer, "2h", JETZT));
        ist(Bescheid.FEST, termin, buch.meldeAn(nummer, ANNA, JETZT));
        ist(Bescheid.FEST, termin, buch.preis(LEITER, nummer, ANNA, 5L, in(31)));
        ist(Bescheid.FEST, termin, buch.entferne(nummer));
        assertEquals(Optional.of(termin), ablage.hole(nummer));
    }

    @Test
    @DisplayName("Entfernen geht auch nach dem Ende, in EINEM Zug und beliebig oft")
    void entfernen() {
        Termin termin = lege("Beleidigung", -50, -5);

        String nummer = Long.toString(termin.nummer());
        chronik.merke(Chronikzeile.mitName(Chronikart.TERMIN, nummer, JETZT, "Beleidigung", null));
        chronik.merke(Chronikzeile.mitName(Chronikart.TERMIN, "77", JETZT, "Markttag", null));
        chronik.merke(Chronikzeile.mitName(Chronikart.STADT_GEGRUENDET, nummer, JETZT, "Altdorf",
                "w"));

        ist(Bescheid.ENTFERNT, null, buch.entferne(termin.nummer()));
        assertEquals(List.of("termine.hole", Zugattrappe.BEGINN, "chronik.verbirg",
                "termine.verbirg", Zugattrappe.ENDE), zug.mitschrift());
        assertEquals(List.of("", "Markttag", "Altdorf"),
                chronik.alle().stream().map(Chronikzeile::name).toList());
        ist(Bescheid.ENTFERNT, null, buch.entferne(termin.nummer()));
        ist(Bescheid.UNBEKANNT, null, buch.entferne(99L));
        ist(Bescheid.UNBEKANNT, null, buch.beschreibe(termin.nummer(), "x", JETZT));

        zug.wirdUngewiss();
        assertEquals(Bescheid.GESTOERT, buch.entferne(termin.nummer()).bescheid());
    }

    // ---- Anzeigen und Anmelden

    @Test
    @DisplayName("Anmelden geht bis zum Ende, zweimal zaehlt einmal, und es laesst sich loesen")
    void anmelden() {
        Termin termin = lege("laeuft", -5, 1);
        long nummer = termin.nummer();

        ist(Bescheid.DABEI, termin, buch.meldeAn(nummer, ANNA, JETZT));
        ist(Bescheid.SCHON_DABEI, termin, buch.meldeAn(nummer, ANNA, JETZT));
        assertEquals(1, buch.zeige(nummer).orElseThrow().anmeldungen());
        ist(Bescheid.DOCH_NICHT, termin, buch.meldeAb(nummer, ANNA, JETZT));
        assertEquals(0, buch.zeige(nummer).orElseThrow().anmeldungen());
        ist(Bescheid.VORBEI, termin, buch.meldeAn(nummer, ANNA, in(1)));
        ist(Bescheid.UNBEKANNT, null, buch.meldeAn(99L, ANNA, JETZT));
    }

    @Test
    @DisplayName("Die Liste ist so lang wie eingestellt, gezeigt wird auch ein vergangener")
    void anzeigen() {
        Termin vorbei = lege("vorbei", -9, -5);
        Termin zwei = lege("zwei", 7, 9);
        Termin eins = lege("eins", 5, 9);
        lege("drei", 8, 9);

        assertEquals(List.of(eins, zwei), buch.kommende(JETZT));
        assertEquals(Optional.of(new Terminbuch.Auskunft(vorbei, 0, List.of())),
                buch.zeige(vorbei.nummer()));
        assertEquals(Optional.empty(), buch.zeige(99L));
    }

    @Test
    @DisplayName("Beim Beitritt steht der eine Termin, der in 24 Stunden beginnt")
    void demnaechst() {
        fest();
        lege("laeuft", 0, 9);
        ablage.aendere(lege("abgesagt", 5, 9).abgesagt(JETZT));
        assertEquals(Optional.empty(), buch.demnaechst(JETZT));

        Instant knapp = JETZT.plusMillis(1L);
        Termin termin = ablage.lege("morgen", "", in(24L * 60L).plusMillis(1L), in(9_999L),
                LEITER, JETZT);
        assertEquals(Optional.empty(), buch.demnaechst(JETZT));
        assertEquals(Optional.of(termin), buch.demnaechst(knapp));

        Termin frueher = lege("gleich", 1, 2);
        assertEquals(Optional.of(frueher), buch.demnaechst(JETZT));
    }

    // ---- Ansagen

    @Test
    @DisplayName("Eine Stufe ist genau einmal faellig: nach dem vorigen Takt, bis zu diesem")
    void ansageGrenzen() {
        Termin termin = lege("Bauen", 60, 90);

        assertEquals(List.of(new Ansage(termin, 60)), buch.faelligeAnsagen(in(-1), JETZT));
        assertEquals(List.of(), buch.faelligeAnsagen(JETZT, in(1)));
        assertEquals(List.of(), buch.faelligeAnsagen(in(-1), JETZT.minusMillis(1L)));
        assertEquals(List.of(new Ansage(termin, 0)), buch.faelligeAnsagen(in(59), in(60)));
    }

    @Test
    @DisplayName("Nach einem langen Aussetzer steht nur die spaeteste Stufe da, je Termin eine")
    void ansageNurEine() {
        Termin einer = lege("einer", 60, 90);
        Termin anderer = lege("anderer", 61, 90);

        assertEquals(List.of(new Ansage(einer, 10), new Ansage(anderer, 10)),
                buch.faelligeAnsagen(in(-1), in(55)));
    }

    @Test
    @DisplayName("Abgesagtes und den Wettbewerb sagt der Kalender nicht an, die Liste gilt sofort")
    void ansageNicht() {
        ablage.setzeFest("angelwettbewerb", "Angeln", "", in(60), in(90), JETZT);
        ablage.aendere(lege("abgesagt", 60, 90).abgesagt(in(-5)));
        assertEquals(List.of(), buch.faelligeAnsagen(in(-1), JETZT));

        Termin termin = lege("Bauen", 60, 90);
        werte = new Terminwerte(List.of(), 60, 50, 10, 0L);
        assertEquals(List.of(), buch.faelligeAnsagen(in(-1), JETZT));
        werte = new Terminwerte(List.of(59), 60, 50, 10, 0L);
        assertEquals(List.of(new Ansage(termin, 59)), buch.faelligeAnsagen(JETZT, in(1)));
    }

    @Test
    @DisplayName("Keine Stufe nach dem Beginn, und nach dem Ende auch der Beginn nicht mehr")
    void ansageZuSpaet() {
        Termin termin = lege("Bauen", 60, 63);
        werte = new Terminwerte(List.of(60, 5), 60, 50, 10, 0L);
        assertEquals(List.of(new Ansage(termin, 5)),
                buch.faelligeAnsagen(in(54), in(60).minusMillis(1L)));
        assertEquals(List.of(), buch.faelligeAnsagen(in(54), in(60)));

        werte = Terminwerte.VORGABE;
        assertEquals(List.of(new Ansage(termin, 0)),
                buch.faelligeAnsagen(in(54), in(63).minusMillis(1L)));
        assertEquals(List.of(), buch.faelligeAnsagen(in(54), in(63)));
    }

    // ---- Preise

    @Test
    @DisplayName("Deckelfrage, Preiszeile und Gutschrift liegen in EINEM Zug")
    void preisImZug() {
        Termin termin = lege("laeuft", 0, 30);

        ist(Bescheid.BEZAHLT, termin, buch.preis(LEITER, termin.nummer(), ANNA, 400L, JETZT));

        assertEquals(List.of("termine.hole", Zugattrappe.BEGINN, "termine.preisSumme",
                "termine.merkePreis", "kasse.gutschreiben", Zugattrappe.ENDE), zug.mitschrift());
        Buchung buchung = kasse.verlauf(ANNA, 1).getFirst();
        assertEquals(400L, buchung.betrag());
        assertEquals(Buchungsgrund.TERMIN_PREIS, buchung.grund());
        assertEquals(List.of(new Terminablage.Preis(ANNA, 400L)),
                buch.zeige(termin.nummer()).orElseThrow().preise());
    }

    @Test
    @DisplayName("Der Deckel gilt ueber alle Termine, bis genau an ihn heran, je Kalendertag")
    void deckel() {
        Termin einer = lege("einer", -60, 600);
        Termin anderer = lege("anderer", -60, 600);
        assertEquals(Bescheid.BEZAHLT,
                buch.preis(LEITER, einer.nummer(), ANNA, 600L, JETZT).bescheid());

        assertEquals(new Entscheid(Bescheid.PREIS_DECKEL, Optional.of(anderer), 400L,
                Optional.empty()), buch.preis(null, anderer.nummer(), ANNA, 401L, JETZT));
        assertEquals(600L, kasse.guthaben(ANNA));
        ist(Bescheid.BEZAHLT, anderer, buch.preis(null, anderer.nummer(), ANNA, 400L, JETZT));
        assertEquals(1_000L, kasse.guthaben(ANNA));

        // Mitternacht in Berlin ist 23:00 UTC, sechs Stunden nach JETZT.
        Instant mitternacht = in(360);
        assertEquals(0L, buch.preis(LEITER, einer.nummer(), ANNA, 1L,
                mitternacht.minusMillis(1L)).rest());
        assertEquals(1_000L, kasse.guthaben(ANNA));
        ist(Bescheid.BEZAHLT, einer, buch.preis(LEITER, einer.nummer(), ANNA, 1L, mitternacht));
    }

    @Test
    @DisplayName("Ein gesenkter Deckel laesst keinen negativen Rest, ein riesiger Preis scheitert")
    void deckelRaender() {
        long nummer = lege("laeuft", -60, 600).nummer();
        buch.preis(LEITER, nummer, ANNA, 600L, JETZT);

        Entscheid riesig = buch.preis(LEITER, nummer, ANNA, Long.MAX_VALUE, JETZT);
        assertEquals(Bescheid.PREIS_DECKEL, riesig.bescheid());
        assertEquals(400L, riesig.rest());
        werte = new Terminwerte(List.of(), 60, 50, 10, 500L);
        assertEquals(0L, buch.preis(LEITER, nummer, ANNA, 1L, JETZT).rest());
        assertEquals(600L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("Preise gibt es vom Beginn bis 24 Stunden nach dem Ende")
    void preisfrist() {
        Termin termin = lege("Bauen", 5, 10);
        long nummer = termin.nummer();
        Instant frist = in(10L + 24L * 60L);

        ist(Bescheid.PREIS_FRIST, termin,
                buch.preis(LEITER, nummer, ANNA, 1L, in(5).minusMillis(1L)));
        ist(Bescheid.PREIS_FRIST, termin, buch.preis(LEITER, nummer, ANNA, 1L,
                frist.plusMillis(1L)));
        assertEquals(0L, kasse.guthaben(ANNA));
        ist(Bescheid.BEZAHLT, termin, buch.preis(LEITER, nummer, ANNA, 1L, in(5)));
        ist(Bescheid.BEZAHLT, termin, buch.preis(LEITER, nummer, ANNA, 1L, frist));
    }

    @Test
    @DisplayName("Niemand zahlt sich selbst, niemand zahlt nichts, und bei 0 Mark Preisgeld zahlt keiner")
    void preisNicht() {
        long nummer = lege("laeuft", -60, 600).nummer();

        ist(Bescheid.PREIS_SELBST, null, buch.preis(ANNA, nummer, ANNA, 1L, JETZT));
        for (long mark : new long[] {0L, -1L}) {
            assertThrows(IllegalArgumentException.class,
                    () -> buch.preis(LEITER, nummer, ANNA, mark, JETZT));
        }
        werte = new Terminwerte(List.of(), 60, 50, 10, 0L);
        ist(Bescheid.PREIS_AUS, null, buch.preis(LEITER, nummer, ANNA, 1L, JETZT));
        assertEquals(List.of(), ablage.preise(nummer));
        assertEquals(0L, kasse.guthaben(ANNA));
    }

    @Test
    @DisplayName("Ein Wurf im Zug ist GESTOERT, ein ungewisses Festschreiben nicht")
    void preisWirft() {
        long nummer = lege("laeuft", -60, 600).nummer();
        // Schritt 1 ist die Frage nach dem Termin, danach kommt der Zug.
        for (int schritt = 1; schritt <= 4; schritt++) {
            for (Throwable wurf : List.of(new IllegalStateException("keine Verbindung"),
                    new NoClassDefFoundError("getauschte Datei"))) {
                zug.neu();
                zug.wirftNach(schritt, wurf);
                assertEquals(new Entscheid(Bescheid.GESTOERT, Optional.empty(), 0L,
                        Optional.of(wurf)), buch.preis(LEITER, nummer, ANNA, 1L, JETZT));
            }
        }
        zug.neu();
        zug.wirdUngewiss();
        Entscheid ungewiss = buch.preis(LEITER, nummer, ANNA, 1L, JETZT);
        assertEquals(Bescheid.PREIS_UNGEWISS, ungewiss.bescheid());
        assertEquals(Zug.Ungewiss.class, ungewiss.fehler().orElseThrow().getClass());
    }

    @Test
    @DisplayName("Antwortet die Ablage nicht, wirft kein schreibender Befehl")
    void gestoert() {
        for (int befehl = 0; befehl < 2; befehl++) {
            zug.neu();
            zug.wirftNach(1, new IllegalStateException("keine Verbindung"));
            assertEquals(Bescheid.GESTOERT, (befehl == 0
                    ? buch.neu(LEITER, "heute 19:00 x", JETZT) : buch.entferne(1L)).bescheid());
        }
    }
}
