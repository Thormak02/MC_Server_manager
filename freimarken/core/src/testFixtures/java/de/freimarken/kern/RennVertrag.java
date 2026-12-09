package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was jede Rennablage einhalten muss - egal ob im Speicher oder in MariaDB.
 *
 * <p>Die tragenden Zusagen: Eine Bestzeit wird nur BESSER, die Marken "erstes Ziel",
 * "Wochenpreis", Anmeldung und Abrechnung sagen genau EINMAL ja - an diesen Antworten haengt
 * Geld -, und die Bestenliste hat eine feste Reihenfolge. Die Sortierprobe trennt Zeit und
 * Kennung: Die schnellere Zeit gehoert der groesseren Kennung.
 */
public abstract class RennVertrag {

    protected static final Instant MITTAGS = Instant.parse("2026-12-05T12:00:00Z");

    protected static final Instant SPAETER = MITTAGS.plusSeconds(3600L);

    protected static final LocalDate WOCHE = LocalDate.of(2026, 11, 30);

    protected static final LocalDate NAECHSTE = WOCHE.plusWeeks(1);

    protected static final String REGATTA = "regatta";

    protected static final String TURM = "turm";

    /** Kennungen mit fester Ordnung: A ist kleiner als B, B kleiner als C. */
    protected static final UUID A = new UUID(0L, 1L);

    protected static final UUID B = new UUID(0L, 2L);

    protected static final UUID C = new UUID(0L, 3L);

    /** Eine frische, leere Ablage. */
    protected abstract Rennablage ablage();

    @Test
    @DisplayName("R1 - ohne Zeit gibt es keine Bestzeit, keinen Platz und keinen Wochenbesten")
    void leer() {
        Rennablage ablage = ablage();

        assertEquals(Optional.empty(), ablage.bestzeit(A, REGATTA));
        assertEquals(0, ablage.platz(A, REGATTA));
        assertEquals(0, ablage.fahrer(REGATTA));
        assertEquals(List.of(), ablage.bestzeiten(REGATTA, 10));
        assertEquals(Optional.empty(), ablage.wochenbester(REGATTA, WOCHE));
    }

    @Test
    @DisplayName("R2 - die Bestzeit wird nur besser, und merkeZeit sagt, was vorher galt")
    void nurBesser() {
        Rennablage ablage = ablage();

        assertEquals(Optional.empty(), ablage.merkeZeit(A, REGATTA, WOCHE, 60_000L, MITTAGS));
        assertEquals(Optional.of(60_000L), ablage.merkeZeit(A, REGATTA, WOCHE, 70_000L,
                SPAETER), "eine schlechtere Zeit sagt die alte");
        assertEquals(60_000L, ablage.bestzeit(A, REGATTA).orElseThrow().zeitMs(),
                "und schreibt sie NICHT");
        assertEquals(MITTAGS, ablage.bestzeit(A, REGATTA).orElseThrow().am());
        assertEquals(Optional.of(60_000L), ablage.merkeZeit(A, REGATTA, WOCHE, 50_000L,
                SPAETER));
        assertEquals(50_000L, ablage.bestzeit(A, REGATTA).orElseThrow().zeitMs());
        assertEquals(SPAETER, ablage.bestzeit(A, REGATTA).orElseThrow().am());
        assertEquals(Optional.empty(), ablage.bestzeit(A, TURM), "Strecken sind getrennt");
    }

    @Test
    @DisplayName("R3 - die Bestenliste: schnellste zuerst, Gleichstand nach dem frueheren")
    void reihenfolge() {
        Rennablage ablage = ablage();
        // Die schnellste Zeit gehoert der GROESSTEN Kennung - so faellt eine Sortierung
        // nach Kennung auf. A und B sind gleich schnell, B war frueher.
        ablage.merkeZeit(C, REGATTA, WOCHE, 40_000L, SPAETER);
        ablage.merkeZeit(A, REGATTA, WOCHE, 55_000L, SPAETER);
        ablage.merkeZeit(B, REGATTA, WOCHE, 55_000L, MITTAGS);

        List<Rennablage.Zeitzeile> liste = ablage.bestzeiten(REGATTA, 10);

        assertEquals(List.of(C, B, A), liste.stream().map(Rennablage.Zeitzeile::spieler)
                .toList());
        assertEquals(List.of(40_000L, 55_000L, 55_000L), liste.stream()
                .map(Rennablage.Zeitzeile::zeitMs).toList());
        assertEquals(1, ablage.platz(C, REGATTA));
        assertEquals(2, ablage.platz(B, REGATTA));
        assertEquals(3, ablage.platz(A, REGATTA));
        assertEquals(3, ablage.fahrer(REGATTA));
        assertEquals(List.of(C, B), ablage.bestzeiten(REGATTA, 2).stream()
                .map(Rennablage.Zeitzeile::spieler).toList(), "hoechstens so viele");
    }

    @Test
    @DisplayName("R4 - die Wochenzeit ist die beste DIESER Woche, nicht die Bestzeit")
    void woche() {
        Rennablage ablage = ablage();
        ablage.merkeZeit(A, REGATTA, WOCHE, 40_000L, MITTAGS);
        ablage.merkeZeit(A, REGATTA, NAECHSTE, 45_000L, SPAETER);
        ablage.merkeZeit(B, REGATTA, NAECHSTE, 50_000L, SPAETER);
        ablage.merkeZeit(B, REGATTA, NAECHSTE, 42_000L, SPAETER.plusSeconds(60L));

        Rennablage.Zeitzeile bester = ablage.wochenbester(REGATTA, NAECHSTE).orElseThrow();

        assertEquals(B, bester.spieler(), "A ist schneller - aber nicht in dieser Woche");
        assertEquals(42_000L, bester.zeitMs());
        assertEquals(A, ablage.wochenbester(REGATTA, WOCHE).orElseThrow().spieler());
        assertEquals(Optional.empty(), ablage.wochenbester(TURM, NAECHSTE));
    }

    @Test
    @DisplayName("R5 - erstes Ziel: genau einmal je Spieler und Strecke")
    void erstesZiel() {
        Rennablage ablage = ablage();

        assertTrue(ablage.merkeErstesZiel(A, REGATTA, MITTAGS));
        assertFalse(ablage.merkeErstesZiel(A, REGATTA, SPAETER),
                "der zweite Zieleinlauf ist nicht der erste - sonst zahlte er");
        assertTrue(ablage.merkeErstesZiel(A, TURM, SPAETER), "eine andere Strecke");
        assertTrue(ablage.merkeErstesZiel(B, REGATTA, SPAETER), "ein anderer Spieler");
    }

    @Test
    @DisplayName("R6 - Wochenpreis: genau einmal je Woche und Strecke")
    void wochenpreis() {
        Rennablage ablage = ablage();

        assertFalse(ablage.wochenpreisVergeben(WOCHE, REGATTA));
        assertTrue(ablage.merkeWochenpreis(WOCHE, REGATTA, A, 40_000L, MITTAGS));
        assertTrue(ablage.wochenpreisVergeben(WOCHE, REGATTA));
        assertFalse(ablage.merkeWochenpreis(WOCHE, REGATTA, B, 30_000L, SPAETER),
                "auch nicht fuer einen anderen Spieler");
        assertTrue(ablage.merkeWochenpreis(NAECHSTE, REGATTA, A, 40_000L, SPAETER));
        assertTrue(ablage.merkeWochenpreis(WOCHE, TURM, A, 40_000L, SPAETER));
    }

    @Test
    @DisplayName("R7 - raeumeWochen nimmt nur die Wochen DAVOR")
    void raeumen() {
        Rennablage ablage = ablage();
        ablage.merkeZeit(A, REGATTA, WOCHE, 40_000L, MITTAGS);
        ablage.merkeZeit(B, TURM, WOCHE, 40_000L, MITTAGS);
        ablage.merkeZeit(A, REGATTA, NAECHSTE, 40_000L, SPAETER);

        assertEquals(2, ablage.raeumeWochen(NAECHSTE));

        assertEquals(Optional.empty(), ablage.wochenbester(REGATTA, WOCHE));
        assertTrue(ablage.wochenbester(REGATTA, NAECHSTE).isPresent());
        assertTrue(ablage.bestzeit(A, REGATTA).isPresent(), "die Bestzeit bleibt");
    }

    @Test
    @DisplayName("R8 - vergiss nimmt Bestzeit, Wochenzeit und erstes Ziel, auf Wunsch je Strecke")
    void vergiss() {
        Rennablage ablage = ablage();
        ablage.merkeZeit(A, REGATTA, WOCHE, 40_000L, MITTAGS);
        ablage.merkeErstesZiel(A, REGATTA, MITTAGS);
        ablage.merkeZeit(A, TURM, WOCHE, 40_000L, MITTAGS);
        ablage.merkeErstesZiel(A, TURM, MITTAGS);
        ablage.merkeZeit(B, REGATTA, WOCHE, 50_000L, MITTAGS);

        assertEquals(3, ablage.vergiss(A, REGATTA));

        assertEquals(Optional.empty(), ablage.bestzeit(A, REGATTA));
        assertEquals(B, ablage.wochenbester(REGATTA, WOCHE).orElseThrow().spieler());
        assertTrue(ablage.merkeErstesZiel(A, REGATTA, SPAETER), "das erste Ziel zahlt erneut");
        assertTrue(ablage.bestzeit(A, TURM).isPresent(), "die andere Strecke bleibt");

        assertEquals(4, ablage.vergiss(A, null), "turm: Zeit, Woche, Marke - und die neue"
                + " Marke auf regatta");
        assertEquals(Optional.empty(), ablage.bestzeit(A, TURM));
        assertTrue(ablage.bestzeit(B, REGATTA).isPresent(), "ein anderer Spieler bleibt");
        assertEquals(0, ablage.vergiss(C, null));
    }

    @Test
    @DisplayName("R9 - Anmeldung: einmal je Spieler, in der Reihenfolge der Anmeldung")
    void anmeldung() {
        Rennablage ablage = ablage();
        String lauf = "regatta@2026-12-05T18:00:00Z";
        Instant beginn = Instant.parse("2026-12-05T18:00:00Z");

        assertTrue(ablage.meldeAn(lauf, beginn, C, 250L, MITTAGS));
        assertTrue(ablage.meldeAn(lauf, beginn, A, 0L, SPAETER));
        assertFalse(ablage.meldeAn(lauf, beginn, C, 250L, SPAETER),
                "zweimal dabei kostet nicht zweimal");

        assertEquals(List.of(new Rennablage.Anmeldung(C, 250L, MITTAGS),
                new Rennablage.Anmeldung(A, 0L, SPAETER)), ablage.anmeldungen(lauf));
        assertEquals(List.of(), ablage.anmeldungen("regatta@2026-12-12T18:00:00Z"));
    }

    @Test
    @DisplayName("R10 - Abrechnung: einmal je Rennen; offene Rennen findet die Nachlese")
    void abrechnung() {
        Rennablage ablage = ablage();
        String alt = "regatta@2026-12-05T10:00:00Z";
        String neu = "regatta@2026-12-05T18:00:00Z";
        ablage.meldeAn(alt, Instant.parse("2026-12-05T10:00:00Z"), A, 250L, MITTAGS);
        ablage.meldeAn(neu, Instant.parse("2026-12-05T18:00:00Z"), A, 250L, MITTAGS);

        assertEquals(List.of(alt), ablage.offeneLaeufe(Instant.parse("2026-12-05T11:00:00Z")),
                "nur, was vor der Grenze begann");
        assertFalse(ablage.istAbgerechnet(alt));
        assertTrue(ablage.merkeAbgerechnet(alt, SPAETER));
        assertFalse(ablage.merkeAbgerechnet(alt, SPAETER), "der zweite Takt zahlt nicht");
        assertTrue(ablage.istAbgerechnet(alt));
        assertEquals(List.of(), ablage.offeneLaeufe(Instant.parse("2026-12-05T11:00:00Z")));
        assertEquals(List.of(neu), ablage.offeneLaeufe(Instant.parse("2026-12-06T00:00:00Z")));
    }

    @Test
    @DisplayName("R12 - eine Anmeldung streichen: einmal, mit dem Betrag, die anderen bleiben")
    void streichen() {
        Rennablage ablage = ablage();
        String lauf = "regatta@2026-12-05T18:00:00Z";
        Instant beginn = Instant.parse("2026-12-05T18:00:00Z");
        ablage.meldeAn(lauf, beginn, A, 250L, MITTAGS);
        ablage.meldeAn(lauf, beginn, B, 100L, MITTAGS);

        assertEquals(Optional.of(250L), ablage.streiche(lauf, A));
        assertEquals(Optional.empty(), ablage.streiche(lauf, A), "ein zweites Streichen zahlt nie");
        assertEquals(Optional.empty(), ablage.streiche(lauf, C));
        assertEquals(List.of(new Rennablage.Anmeldung(B, 100L, MITTAGS)),
                ablage.anmeldungen(lauf));
    }

    @Test
    @DisplayName("R11 - ohne Spieler, Zeitpunkt oder Woche wird nichts geschrieben")
    void pflichten() {
        Rennablage ablage = ablage();

        assertThrows(IllegalArgumentException.class,
                () -> ablage.merkeZeit(null, REGATTA, WOCHE, 1L, MITTAGS));
        assertThrows(IllegalArgumentException.class,
                () -> ablage.merkeZeit(A, REGATTA, null, 1L, MITTAGS));
        assertThrows(IllegalArgumentException.class,
                () -> ablage.merkeZeit(A, REGATTA, WOCHE, -1L, MITTAGS));
        assertThrows(IllegalArgumentException.class,
                () -> ablage.merkeErstesZiel(A, "x".repeat(33), MITTAGS),
                "laenger als die Spalte - abgewiesen, bevor MariaDB es tut");
        assertThrows(IllegalArgumentException.class,
                () -> ablage.meldeAn("x".repeat(65), MITTAGS, A, 1L, MITTAGS));
        assertEquals(Optional.empty(), ablage.bestzeit(A, REGATTA));
    }

    @Test
    @DisplayName("31qk - die Pferdestufe steht an Bestzeit und Wochenzeit und wechselt nur mit"
            + " der Zeit [C10]")
    void pferdestufeAnDerZeit() {
        Rennablage ablage = ablage();

        ablage.merkeZeit(A, TURM, WOCHE, 50_000L, MITTAGS, 3);
        assertEquals(Integer.valueOf(3), ablage.bestzeit(A, TURM).orElseThrow().pferdStufe());
        // Langsamer mit besserem Pferd: Zeit und Stufe bleiben.
        ablage.merkeZeit(A, TURM, WOCHE, 60_000L, SPAETER, 5);
        assertEquals(Integer.valueOf(3), ablage.bestzeit(A, TURM).orElseThrow().pferdStufe());
        assertEquals(Integer.valueOf(3), ablage.wochenbester(TURM, WOCHE).orElseThrow()
                .pferdStufe());
        // Schneller mit dem blanken Leihpferd: Stufe 0 mit der neuen Zeit.
        ablage.merkeZeit(A, TURM, WOCHE, 40_000L, SPAETER, 0);
        assertEquals(Integer.valueOf(0), ablage.bestzeit(A, TURM).orElseThrow().pferdStufe());
        assertEquals(Integer.valueOf(0), ablage.bestzeiten(TURM, 1).get(0).pferdStufe());
        assertEquals(Integer.valueOf(0), ablage.wochenbester(TURM, WOCHE).orElseThrow()
                .pferdStufe());
        // Jede andere Strecke: keine Stufe.
        ablage.merkeZeit(B, REGATTA, WOCHE, 40_000L, MITTAGS);
        assertEquals(null, ablage.bestzeit(B, REGATTA).orElseThrow().pferdStufe());
    }
}
