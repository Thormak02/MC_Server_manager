package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das Stadtende raeumt die Feste ab [09.12.2026, E19, Gutachten 10]: Aufgeben, Raeumung und
 * Verfall fragen denselben Haken im Zug des Endes.
 */
@DisplayName("Stadtfest - Stadtende raeumt die Feste ab (Bahn E19)")
class StadtendeFestBahnETest {

    private static final String WELT = "freimarken:freistaedte";
    private static final Wirtschaftsstand VORGABE =
            new Wirtschaftsstand(Wirtschaftswerte.VORGABE);
    private static final Warpverzeichnis WARPS =
            Warpverzeichnis.ausWelten(List.of("kornmark", "altfurt", "freistaedte"));
    /** Feste Uhr - nie Instant.now() im Gepruefen. */
    private static final Instant JETZT = Instant.parse("2026-12-09T18:00:00Z");
    private static final Instant SPAETER = JETZT.plus(Duration.ofHours(2));
    private static final long KLEIN = 25_000L;
    /** 90 % von KLEIN - die Vorgabe {@code erstattung-prozent}. */
    private static final long ZURUECK = 22_500L;
    private static final long GUTHABEN = 200_000L;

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
        // EIN Zug fuer beide Buecher wie im Plugin: Ein geschachtelter Zug wirft hier wie in
        // der Datenbank - so faellt ein Haken auf, der selbst einen oeffnet.
        Speicherzug zug = new Speicherzug();
        freistaedte = new Freistadtbuch(Feldgrenze.freistaedte(), new SpeicherLager(), kasse,
                stadtkasse, WARPS, VORGABE, new Kosmetikattrappe(), zug);
        ablage = new SpeicherFeste();
        buch = new Festbuch(ablage, () -> Festwerte.VORGABE, stadtkasse, zug);
        // Derselbe Haken wie im Plugin (richteBahnEEin).
        Festbuch feste = buch;
        freistaedte.gibStadtende(stadt -> feste.beendeStadt(stadt));
    }

    private Parzelle stadt(UUID wer, String name) {
        freistaedte.gruende(WELT, wer, name, 99);
        Parzelle stadt = freistaedte.staedte(WELT).stream()
                .filter(s -> s.gehoert(wer)).findFirst().orElseThrow();
        stadtkasse.einzahlen(stadt, GUTHABEN, Buchungsgrund.STADTKASSE_GEBUEHR);
        return stadt;
    }

    private Festablage.Fest buche(Parzelle stadt, UUID wer, Instant beginn) {
        Festbuch.Antwort a = buch.buche(stadt, wer, "klein", WELT, 10, 64, 10, beginn, KLEIN,
                JETZT);
        assertEquals(Festbuch.Bescheid.GEBUCHT, a.bescheid());
        return a.fest().orElseThrow();
    }

    private long rueckbuchungen(Parzelle stadt) {
        return stadtkasse.verlauf(stadt, 100).stream()
                .filter(b -> b.grund() == Buchungsgrund.STADTKASSE_FEST_ZURUECK).count();
    }

    private String zustand(Festablage.Fest fest) {
        return ablage.lies(fest.id()).orElseThrow().zustand();
    }

    private int mitte(int feld) {
        return freistaedte.plan().feldMitte(feld);
    }

    /** Nach dem Ende: eine andere Stadt bucht im selben Fenster, der Takt sagt nichts. */
    private void fensterFrei(Festablage.Fest altes) {
        Parzelle andere = stadt(bert, "bertstadt");
        assertEquals(Festbuch.Bescheid.GEBUCHT, buch.buche(andere, bert, "klein", WELT, 0, 64,
                0, altes.beginn(), KLEIN, JETZT).bescheid(), "das Fenster ist frei");
        List<Festbuch.Wechsel> los = buch.takt(altes.beginn());
        assertEquals(1, los.size(), "nur das Fest der anderen Stadt beginnt");
        assertEquals("bertstadt", los.get(0).fest().stadt());
    }

    @Test
    @DisplayName("31ua-56 - Aufgeben: das geplante Fest ist abgesagt, 90 % einmal zurueck VOR"
            + " der Auszahlung; eine andere Stadt bucht das Fenster")
    void aufgeben() {
        Parzelle stadt = stadt(anna, "annastadt");
        Festablage.Fest fest = buche(stadt, anna, SPAETER);
        Freistadtbuch.Endeentscheid ende = freistaedte.gibAuf(WELT, anna, mitte(stadt.x()),
                mitte(stadt.z()));
        assertEquals(Freistadtbuch.Endebescheid.BEENDET, ende.bescheid());
        assertEquals(Festablage.ABGESAGT, zustand(fest));
        assertEquals(1L, rueckbuchungen(stadt));
        assertEquals(GUTHABEN - KLEIN + ZURUECK, ende.kasse(),
                "der Besitzer bekommt den Kassenstand MIT der Erstattung");
        assertEquals(0L, stadtkasse.stand(stadt));
        fensterFrei(fest);
    }

    @Test
    @DisplayName("31ua-57 - Raeumung durch das Team: dasselbe - abgesagt, einmal erstattet,"
            + " ausgezahlt, Fenster frei")
    void raeumung() {
        Parzelle stadt = stadt(anna, "annastadt");
        Festablage.Fest fest = buche(stadt, anna, SPAETER);
        Freistadtbuch.Endeentscheid ende = freistaedte.raeume(WELT, "annastadt");
        assertEquals(Freistadtbuch.Endebescheid.BEENDET, ende.bescheid());
        assertEquals(Festablage.ABGESAGT, zustand(fest));
        assertEquals(1L, rueckbuchungen(stadt));
        assertEquals(GUTHABEN - KLEIN + ZURUECK, ende.kasse());
        fensterFrei(fest);
    }

    @Test
    @DisplayName("31ua-58 - Verfall: abgesagt, die Erstattung bleibt in der Stadtkasse; ein"
            + " zweiter Verfall erstattet nicht nochmal")
    void verfall() {
        Parzelle stadt = stadt(anna, "annastadt");
        Festablage.Fest fest = buche(stadt, anna, SPAETER);
        assertTrue(freistaedte.lasseVerfallen(stadt).geschrieben());
        assertEquals(Festablage.ABGESAGT, zustand(fest));
        assertEquals(GUTHABEN - KLEIN + ZURUECK, stadtkasse.stand(stadt));
        // Mit dem alten Stand der Stadt (noch nicht verfallen) schreibt der Verfall erneut -
        // der Haken findet kein geplantes Fest mehr.
        assertTrue(freistaedte.lasseVerfallen(stadt).geschrieben());
        assertEquals(1L, rueckbuchungen(stadt));
        assertEquals(GUTHABEN - KLEIN + ZURUECK, stadtkasse.stand(stadt));
        fensterFrei(fest);
    }

    @Test
    @DisplayName("31ua-59 - ein laufendes Fest ist mit dem Ende vorbei: keine Erstattung, und"
            + " der Takt sagt kein Ende an")
    void laufendes() {
        Parzelle stadt = stadt(anna, "annastadt");
        Festablage.Fest fest = buche(stadt, anna, JETZT);
        assertEquals(1, buch.takt(JETZT).size());
        Freistadtbuch.Endeentscheid ende = freistaedte.gibAuf(WELT, anna, mitte(stadt.x()),
                mitte(stadt.z()));
        assertEquals(Freistadtbuch.Endebescheid.BEENDET, ende.bescheid());
        assertEquals(Festablage.VORBEI, zustand(fest));
        assertEquals(0L, rueckbuchungen(stadt));
        assertEquals(GUTHABEN - KLEIN, ende.kasse());
        assertTrue(buch.takt(fest.ende().plusSeconds(1L)).isEmpty(), "keine Endansage");
        assertTrue(!buch.laeuftIn(Stadtkasse.konto(stadt), JETZT.plusSeconds(1L)));
    }

    @Test
    @DisplayName("31ua-60 - doppeltes Ende erstattet einmal; fremde Feste bleiben, wie sie sind")
    void doppelt() {
        Parzelle stadt = stadt(anna, "annastadt");
        Parzelle andere = stadt(bert, "bertstadt");
        Festablage.Fest eigenes = buche(stadt, anna, SPAETER);
        Festablage.Fest fremdes = buche(andere, bert, SPAETER.plus(Duration.ofHours(1)));
        assertEquals(ZURUECK, buch.beendeStadt(stadt));
        assertEquals(0L, buch.beendeStadt(stadt), "zweites Ende: nichts mehr geplant");
        assertEquals(1L, rueckbuchungen(stadt));
        assertEquals(Festablage.ABGESAGT, zustand(eigenes));
        assertEquals(Festablage.GEPLANT, zustand(fremdes));
        assertEquals(GUTHABEN - KLEIN, stadtkasse.stand(andere));
    }
}
