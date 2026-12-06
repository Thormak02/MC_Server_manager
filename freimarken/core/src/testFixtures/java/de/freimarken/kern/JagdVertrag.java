package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Was jede Jagdablage einhalten muss - im Speicher und in MariaDB [06.12.2026].
 *
 * <p>Die tragenden Zusagen sind die Riegel: Eine Ziehung je Woche, ein Stempel je Stand,
 * eine Zahlung je Marke. Eine Ablage, die immer {@code true} gaebe, zahlte jeden Klick.
 */
public abstract class JagdVertrag {

    protected static final Instant MITTAGS = Instant.parse("2026-12-05T12:00:00Z");
    protected static final Instant SPAETER = MITTAGS.plusSeconds(600L);
    protected static final LocalDate WOCHE = LocalDate.of(2026, 11, 30);
    protected static final LocalDate VORWOCHE = WOCHE.minusWeeks(1);
    protected static final UUID A = new UUID(7L, 1L);
    protected static final UUID B = new UUID(7L, 2L);

    /** Eine frische, leere Ablage. */
    protected abstract Jagdablage ablage();

    /** Der Zug der Jagdbuch-Proben - in MariaDB der echte. */
    protected Zug jagdzug() {
        return new Speicherzug();
    }

    /** Ein Jagdbuch ueber diese Ablage: zwei Stationen, Zeitlimit 30 Min., geschafft 11. */
    private Jagdbuch jagdbuch(Jagdablage ablage, Instant jetzt) {
        Jagdplan plan = Jagdplan.ausStationen(List.of(
                new Jagdstation("glocke", "Die Glocke", Fundstelle.Bereich.STADT, 1, -60, 1,
                        List.of("Ich laeute"), "Am Markt"),
                new Jagdstation("brunnen", "Der Brunnen", Fundstelle.Bereich.UMLAND, 9, -60,
                        9, List.of("Ich spruedele"), "Im Wald")));
        return new Jagdbuch(ablage, plan, new Jagdwerte(true, 2, 0, 5, 30,
                new Fundwerte.Belohnung(11L), new Fundwerte.Belohnung(0L), 220),
                new SpeicherKasse(0L), new SpeicherKosmetik(), () -> Kosmetikwerte.VORGABE,
                jagdzug(), () -> ZoneOffset.UTC, Clock.fixed(jetzt, ZoneOffset.UTC),
                new Random(1L));
    }

    private static Jagdbuch.Bescheid klick(Jagdbuch buch, UUID wer, Jagdstation station) {
        return buch.klick(wer, station.x(), station.y(), station.z()).bescheid();
    }

    @Test
    @DisplayName("Zuruecksetzen ohne Stempel macht keinen Zweitlauf - der neue Lauf zaehlt fuer"
            + " den Wochenbesten; ab dem ersten Stempel ist er ein Zweitlauf")
    void zuruecksetzenErstAbDemErstenStempel() {
        Jagdablage ablage = ablage();
        Jagdbuch buch = jagdbuch(ablage, MITTAGS);
        List<Jagdstation> woche = buch.dieseWoche();
        buch.starte(A);
        buch.starte(B);
        assertEquals(Jagdbuch.Bescheid.GESTEMPELT, klick(buch, B, woche.get(0)));

        assertEquals(new Jagdbuch.Ruecksetzung(1, false), buch.setzeZurueck(A));
        assertEquals(new Jagdbuch.Ruecksetzung(1, true), buch.setzeZurueck(B));

        assertFalse(ablage.zahlungVergeben(WOCHE, Jagdablage.markeZweitlauf(A)),
                "A hatte keinen Stempel - er kannte keine Station");
        assertTrue(ablage.zahlungVergeben(WOCHE, Jagdablage.markeZweitlauf(B)));
        Jagdbuch.Antwort neuA = buch.starte(A);
        Jagdbuch.Antwort neuB = buch.starte(B);
        assertEquals(Jagdbuch.Bescheid.GESTARTET, neuA.bescheid());
        assertEquals(OptionalLong.empty(), neuA.zweitlauf());
        assertEquals(Jagdbuch.Bescheid.GESTARTET, neuB.bescheid());
        assertEquals(OptionalLong.of(11L), neuB.zweitlauf(), "geschafft zahlt noch 11");
        for (Jagdstation station : woche) {
            klick(buch, A, station);
            klick(buch, B, station);
        }
        assertEquals(2, ablage.fertige(WOCHE));
        assertEquals(List.of(new Jagdablage.Zeitzeile(A, 0L)), ablage.wochenbeste(WOCHE, 5),
                "nur B kannte Stationen");
    }

    @Test
    @DisplayName("Neustart nach Ablauf ohne Stempel macht keinen Zweitlauf; mit Stempel einen")
    void neustartErstAbDemErstenStempel() {
        Jagdablage ablage = ablage();
        Jagdbuch frueh = jagdbuch(ablage, MITTAGS);
        List<Jagdstation> woche = frueh.dieseWoche();
        frueh.starte(A);
        frueh.starte(B);
        assertEquals(Jagdbuch.Bescheid.GESTEMPELT, klick(frueh, B, woche.get(0)));

        Jagdbuch spaet = jagdbuch(ablage, MITTAGS.plusSeconds(31L * 60L));
        Jagdbuch.Antwort neuA = spaet.starte(A);
        Jagdbuch.Antwort neuB = spaet.starte(B);

        assertEquals(Jagdbuch.Bescheid.NEU_BEGONNEN, neuA.bescheid());
        assertEquals(OptionalLong.empty(), neuA.zweitlauf());
        assertEquals(Jagdbuch.Bescheid.NEU_BEGONNEN, neuB.bescheid());
        assertEquals(OptionalLong.of(11L), neuB.zweitlauf());
        assertFalse(ablage.zahlungVergeben(WOCHE, Jagdablage.markeZweitlauf(A)));
        assertTrue(ablage.zahlungVergeben(WOCHE, Jagdablage.markeZweitlauf(B)));
        assertEquals(OptionalLong.of(11L), spaet.stand(B).zweitlauf(), "auch in /jagd");
        assertEquals(OptionalLong.empty(), spaet.stand(A).zweitlauf());
        for (Jagdstation station : woche) {
            klick(spaet, A, station);
            klick(spaet, B, station);
        }
        assertEquals(List.of(new Jagdablage.Zeitzeile(A, 0L)), ablage.wochenbeste(WOCHE, 5));
    }

    @Test
    @DisplayName("Eine Ziehung je Woche - die zweite schreibt nicht, die erste bleibt")
    void eineZiehung() {
        Jagdablage ablage = ablage();
        assertEquals(Optional.empty(), ablage.ziehung(WOCHE));
        assertTrue(ablage.merkeZiehung(WOCHE, List.of("glocke", "brunnen"), MITTAGS));
        assertFalse(ablage.merkeZiehung(WOCHE, List.of("muehle"), SPAETER));
        assertEquals(Optional.of(List.of("glocke", "brunnen")), ablage.ziehung(WOCHE));
    }

    @Test
    @DisplayName("Ein Lauf beginnt einmal, stempelt nur vom erwarteten Stand und endet einmal")
    void laufMitRiegeln() {
        Jagdablage ablage = ablage();
        assertTrue(ablage.beginne(WOCHE, A, MITTAGS));
        assertFalse(ablage.beginne(WOCHE, A, SPAETER), "ein zweiter Start setzt nichts zurueck");
        assertTrue(ablage.stemple(WOCHE, A, 0, SPAETER));
        assertFalse(ablage.stemple(WOCHE, A, 0, SPAETER), "derselbe Stand stempelt nur einmal");
        Jagdablage.Lauf lauf = ablage.lauf(WOCHE, A).orElseThrow();
        assertEquals(1, lauf.stempel());
        assertEquals(MITTAGS, lauf.begonnen());
        assertEquals(SPAETER, lauf.gestempelt());
        assertTrue(ablage.beende(WOCHE, A, 600_000L, SPAETER));
        assertFalse(ablage.beende(WOCHE, A, 1L, SPAETER), "die Zeit steht einmal");
        assertEquals(OptionalLong.of(600_000L), ablage.lauf(WOCHE, A).orElseThrow().zeitMs());
        assertFalse(ablage.stemple(WOCHE, A, 1, SPAETER), "ein fertiger Lauf stempelt nicht");
        assertFalse(ablage.beginneNeu(WOCHE, A, SPAETER), "ein fertiger beginnt nicht neu");
    }

    @Test
    @DisplayName("beginneNeu setzt einen offenen Lauf auf null Stempel und die neue Startzeit")
    void neuBeginnen() {
        Jagdablage ablage = ablage();
        ablage.beginne(WOCHE, A, MITTAGS);
        ablage.stemple(WOCHE, A, 0, MITTAGS);
        assertTrue(ablage.beginneNeu(WOCHE, A, SPAETER));
        Jagdablage.Lauf lauf = ablage.lauf(WOCHE, A).orElseThrow();
        assertEquals(0, lauf.stempel());
        assertEquals(SPAETER, lauf.begonnen());
    }

    @Test
    @DisplayName("Eine Zahlungsmarke ist einmal neu - je Woche und Marke")
    void zahlungEinmal() {
        Jagdablage ablage = ablage();
        assertTrue(ablage.merkeZahlung(WOCHE, "geschafft:" + A, A, 1000L, 5L, MITTAGS));
        assertFalse(ablage.merkeZahlung(WOCHE, "geschafft:" + A, A, 1000L, 5L, SPAETER));
        assertTrue(ablage.zahlungVergeben(WOCHE, "geschafft:" + A));
        assertFalse(ablage.zahlungVergeben(VORWOCHE, "geschafft:" + A));
        assertTrue(ablage.merkeZahlung(VORWOCHE, "geschafft:" + A, A, 1000L, 5L, MITTAGS));
    }

    @Test
    @DisplayName("Wochenbeste: nur Fertige der Woche, die Schnellste zuerst, und ihre Zahl")
    void wochenbeste() {
        Jagdablage ablage = ablage();
        ablage.beginne(WOCHE, A, MITTAGS);
        ablage.beende(WOCHE, A, 9_000L, SPAETER);
        ablage.beginne(WOCHE, B, MITTAGS);
        ablage.beende(WOCHE, B, 7_000L, SPAETER);
        ablage.beginne(VORWOCHE, A, MITTAGS);
        ablage.beende(VORWOCHE, A, 1_000L, SPAETER);
        ablage.beginne(WOCHE, new UUID(7L, 3L), MITTAGS);
        assertEquals(List.of(new Jagdablage.Zeitzeile(B, 7_000L),
                new Jagdablage.Zeitzeile(A, 9_000L)), ablage.wochenbeste(WOCHE, 5));
        assertEquals(List.of(new Jagdablage.Zeitzeile(B, 7_000L)),
                ablage.wochenbeste(WOCHE, 1));
        assertEquals(2, ablage.fertige(WOCHE));
    }

    @Test
    @DisplayName("verwirfWoche nimmt Ziehung und Laeufe der Woche - Zahlungen und andere Wochen bleiben")
    void verwerfen() {
        Jagdablage ablage = ablage();
        ablage.merkeZiehung(WOCHE, List.of("glocke"), MITTAGS);
        ablage.merkeZiehung(VORWOCHE, List.of("glocke"), MITTAGS);
        ablage.beginne(WOCHE, A, MITTAGS);
        ablage.beginne(WOCHE, B, MITTAGS);
        ablage.beginne(VORWOCHE, A, MITTAGS);
        ablage.merkeZahlung(WOCHE, "geschafft:" + A, A, 1L, 1L, MITTAGS);
        assertEquals(2, ablage.verwirfWoche(WOCHE));
        assertEquals(Optional.empty(), ablage.ziehung(WOCHE));
        assertEquals(Optional.empty(), ablage.lauf(WOCHE, A));
        assertTrue(ablage.lauf(VORWOCHE, A).isPresent());
        assertTrue(ablage.ziehung(VORWOCHE).isPresent());
        assertTrue(ablage.zahlungVergeben(WOCHE, "geschafft:" + A));
    }

    @Test
    @DisplayName("vergiss nimmt nur den Lauf dieses Spielers in dieser Woche")
    void vergessen() {
        Jagdablage ablage = ablage();
        ablage.beginne(WOCHE, A, MITTAGS);
        ablage.beginne(WOCHE, B, MITTAGS);
        ablage.beginne(VORWOCHE, A, MITTAGS);
        assertEquals(1, ablage.vergiss(WOCHE, A));
        assertEquals(0, ablage.vergiss(WOCHE, A));
        assertTrue(ablage.lauf(WOCHE, B).isPresent());
        assertTrue(ablage.lauf(VORWOCHE, A).isPresent());
    }

    @Test
    @DisplayName("raeumeWochen nimmt Ziehungen und Laeufe davor - die Woche selbst bleibt")
    void raeumen() {
        Jagdablage ablage = ablage();
        ablage.merkeZiehung(VORWOCHE, List.of("glocke"), MITTAGS);
        ablage.merkeZiehung(WOCHE, List.of("glocke"), MITTAGS);
        ablage.beginne(VORWOCHE, A, MITTAGS);
        ablage.beginne(WOCHE, A, MITTAGS);
        ablage.raeumeWochen(WOCHE);
        assertEquals(Optional.empty(), ablage.ziehung(VORWOCHE));
        assertEquals(Optional.empty(), ablage.lauf(VORWOCHE, A));
        assertTrue(ablage.ziehung(WOCHE).isPresent());
        assertTrue(ablage.lauf(WOCHE, A).isPresent());
    }

    @Test
    @DisplayName("Wochenbeste uebergeht einen Zweitlauf (Marke zweitlauf:<spieler>); verwirfWoche"
            + " nimmt diese Marke mit, Zahlungen bleiben")
    void zweitlaufZaehltNicht() {
        Jagdablage ablage = ablage();
        ablage.beginne(WOCHE, A, MITTAGS);
        ablage.beende(WOCHE, A, 1_000L, SPAETER);
        ablage.beginne(WOCHE, B, MITTAGS);
        ablage.beende(WOCHE, B, 7_000L, SPAETER);
        assertTrue(ablage.merkeZahlung(WOCHE, "zweitlauf:" + A, A, 0L, 0L, MITTAGS));
        assertTrue(ablage.merkeZahlung(VORWOCHE, "zweitlauf:" + B, B, 0L, 0L, MITTAGS));
        ablage.merkeZahlung(WOCHE, "geschafft:" + A, A, 1L, 1_000L, SPAETER);

        assertEquals(List.of(new Jagdablage.Zeitzeile(B, 7_000L)), ablage.wochenbeste(WOCHE, 5),
                "A kannte die Stationen schon - seine Zeit wird nicht gewertet");
        assertEquals(2, ablage.fertige(WOCHE), "fertig ist er trotzdem");

        ablage.verwirfWoche(WOCHE);
        assertFalse(ablage.zahlungVergeben(WOCHE, "zweitlauf:" + A),
                "neue Ziehung, neues Wissen - die Marke geht mit den Laeufen");
        assertTrue(ablage.zahlungVergeben(WOCHE, "geschafft:" + A));
        assertTrue(ablage.zahlungVergeben(VORWOCHE, "zweitlauf:" + B));
    }
}
