package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.SpeicherChronik;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherTermine;
import de.freimarken.kern.SpeicherWettbewerb;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Termin;
import de.freimarken.kern.Terminablage;
import de.freimarken.kern.Terminbuch;
import de.freimarken.kern.Terminwerte;
import de.freimarken.kern.Wettbewerbsbuch;
import de.freimarken.kern.Wettbewerbswerte;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Zugattrappe;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Die Terminwache")
class TerminwacheTest {

    /** In Berlin 12:00 Uhr am 3.12. */
    private static final Instant MITTAG = Instant.parse("2026-12-03T11:00:00Z");

    private final Spielerprobe anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(911));
    private final SpeicherTermine termine = new SpeicherTermine();
    private final Zugattrappe zug = new Zugattrappe(new Speicherzug());
    private final List<String> protokoll = new ArrayList<>();
    private final Wirtschaftsstand stand = new Wirtschaftsstand(wettbewerb(true));
    private Instant jetzt = MITTAG;

    @BeforeAll
    static void server() {
        Serverprobe.einmalSetzen();
    }

    /** Taeglich 18:00 bis 19:00 in Berlin. */
    private static Wirtschaftswerte wettbewerb(boolean an) {
        return Wirtschaftswerte.VORGABE.mitKalender(new Terminwerte(List.of(60, 10, 0), 60, 50,
                10, 0L)).mitWettbewerb(new Wettbewerbswerte(an, LocalTime.of(18, 0),
                Duration.ofMinutes(60), EnumSet.allOf(DayOfWeek.class), 0L, 0L, List.of(100), 1,
                Map.of(), 0));
    }

    private Terminwache wache(Sprache sprache) {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                protokoll.add(satz.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        SpeicherKasse kasse = new SpeicherKasse(0L);
        Terminablage ablage = zug.um(Terminablage.class, "termine", termine);
        return new Terminwache(new Terminbuch(ablage, new SpeicherChronik(), kasse, zug,
                () -> stand.werte().kalender(), () -> stand.werte().zeit().zone()), ablage,
                new Wettbewerbsbuch(kasse, new SpeicherWettbewerb(), stand, new Speicherzug()), sprache,
                () -> jetzt, () -> List.of(anna.spieler()), logger);
    }

    private static Instant um(int minuten) {
        return MITTAG.plusSeconds(minuten * 60L);
    }

    private List<String> gelesen() {
        List<String> zeilen = anna.chatBild().stream()
                .map(zeile -> zeile.replaceAll("&#[0-9a-f]{6}", "")).toList();
        anna.vergessen();
        return zeilen;
    }

    private Termin angeln() {
        return termine.kommende(jetzt).stream().filter(Termin::fest).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("Jede Ansage steht genau einmal im Chat, die zum Beginn mit ihrem eigenen Satz")
    void ansagen() {
        long nummer = termine.lege("Fest", "", um(30), um(90), null, MITTAG).nummer();
        Terminwache wache = wache(Sprachprobe.spracheAusDemJar());
        List<String> alle = new ArrayList<>();
        for (int minute = 1; minute <= 100; minute++) {
            jetzt = um(minute);
            wache.imTakt();
            for (String zeile : gelesen()) {
                alle.add(minute + " " + zeile);
            }
        }
        // Um 12:00 waren es noch 30 Minuten: Die Stufe 60 ist vorbei und kommt nicht nach.
        assertEquals(List.of("20 Fest beginnt in 10 Minuten - /termine zeigen " + nummer,
                "30 Fest beginnt jetzt - /termine zeigen " + nummer), alle);
        assertEquals(List.of(), protokoll);
    }

    @Test
    @DisplayName("Eine Ansage, die an der Datenbank scheiterte, wird nicht mit falscher Restzeit nachgeholt")
    void gestoerteAnsage() {
        termine.lege("Fest", "", um(60), um(90), null, MITTAG);
        Terminwache wache = wache(Sprachprobe.spracheAusDemJar());
        jetzt = um(1);
        wache.imTakt();
        jetzt = um(50);
        zug.neu();
        zug.wirftNach(1, new IllegalStateException("keine Verbindung"));
        wache.imTakt();
        assertEquals(List.of("Die Ansage der Termine ging nicht: IllegalStateException"),
                protokoll);

        jetzt = um(55);
        wache.imTakt();

        assertEquals(List.of(), gelesen());
    }

    @Test
    @DisplayName("Beim Beitritt steht der naechste Termin da - ausser der Satz ist leer")
    void beitritt() {
        long nummer = termine.lege("Fest", "", um(90), um(150), null, MITTAG).nummer();

        wache(Sprachprobe.spracheAusDemJar()).begruesse(anna.spieler());
        assertEquals(List.of("Fest beginnt 03.12. 13:30 - /termine zeigen " + nummer),
                gelesen());

        wache(Sprachprobe.mitZeilen(Map.of(TerminSatz.BEITRITT.pfad(), "")))
                .begruesse(anna.spieler());
        assertEquals(List.of(), gelesen());
    }

    @Test
    @DisplayName("Der naechste Angelwettbewerb steht im Kalender, geschrieben nur bei einer Aenderung")
    void wettbewerb() {
        Terminwache wache = wache(Sprachprobe.spracheAusDemJar());
        wache.imTakt();
        Termin heute = angeln();
        assertEquals("Angelwettbewerb", heute.titel());
        assertEquals(um(6 * 60), heute.beginn());
        assertEquals(um(7 * 60), heute.ende());

        zug.neu();
        jetzt = um(5 * 60);
        wache.imTakt();
        assertTrue(zug.mitschrift().stream().noneMatch("termine.setzeFest"::equals),
                zug.mitschrift().toString());

        jetzt = um(7 * 60);
        wache.imTakt();
        assertEquals(um(30 * 60), angeln().beginn());
        assertEquals(heute.nummer(), angeln().nummer());

        stand.uebernimm(wettbewerb(false));
        wache.imTakt();
        assertEquals(List.of(), termine.kommende(jetzt));
    }

    @Test
    @DisplayName("Passt der Titel des Wettbewerbs nicht, steht das EINMAL im Protokoll")
    void wettbewerbZuLang() {
        Terminwache wache = wache(Sprachprobe.mitZeilen(
                Map.of(TerminSatz.WETTBEWERB_TITEL.pfad(), "x".repeat(49))));
        wache.imTakt();
        jetzt = um(1);
        wache.imTakt();

        assertEquals(1, protokoll.size(), protokoll.toString());
        assertTrue(protokoll.getFirst().contains("termine.wettbewerb.titel"),
                protokoll.toString());
    }

    @Test
    @DisplayName("Anmeldungen beendeter Termine werden einmal am Tag geraeumt, ein Fehlschlag wird wiederholt")
    void geraeumt() {
        long nummer = termine.lege("Fest", "", um(-90), um(-30), null, MITTAG).nummer();
        termine.meldeAn(nummer, UUID.randomUUID(), MITTAG);
        Terminwache wache = wache(Sprachprobe.spracheAusDemJar());
        zug.neu();
        // kommende, setzeFest, raeumeAnmeldungen
        zug.wirftNach(3, new IllegalStateException("zu langsam"));
        wache.imTakt();
        assertEquals(List.of("Das Aufraeumen alter Anmeldungen ging nicht: IllegalStateException"),
                protokoll);

        zug.neu();
        wache.imTakt();
        wache.imTakt();
        assertEquals(1, zug.mitschrift().stream().filter("termine.raeumeAnmeldungen"::equals)
                .count(), zug.mitschrift().toString());
        assertEquals(0, termine.anmeldungen(nummer));
        jetzt = um(24 * 60);
        wache.imTakt();
        assertEquals(2, zug.mitschrift().stream().filter("termine.raeumeAnmeldungen"::equals)
                .count());
    }
}
