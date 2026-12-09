package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Regattabuch;
import de.freimarken.kern.RennVertrag;
import de.freimarken.kern.Rennablage;
import de.freimarken.kern.Rennbuch;
import de.freimarken.kern.Rennplan;
import de.freimarken.kern.Rennstrecke;
import de.freimarken.kern.Rennverzeichnis;
import de.freimarken.kern.Rennwerte;
import de.freimarken.kern.ZwischenspeicherGrundstuecke;
import de.freimarken.kern.ZwischenspeicherLager;
import java.sql.SQLException;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Derselbe Rennvertrag wie im Arbeitsspeicher - diesmal gegen die echte Datenbank.
 *
 * <p>Ohne Zugangsdaten werden die Proben uebersprungen. Oben drauf, was nur die Datenbank
 * beweisen kann: Ein Zieleinlauf und eine Abrechnung gehen im Zug ganz oder gar nicht durch
 * - wirft die Kasse, steht auch die Marke nicht da, und der naechste Versuch zahlt einmal.
 */
@DisplayName("Rennen in MariaDB")
class MariaRennenTest extends RennVertrag {

    private static Datenbank datenbank;
    private static MariaRennen rennen;

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt. "
                        + "Erst skripte/mariadb_einrichten.bat ausfuehren.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
        rennen = new MariaRennen(datenbank);
    }

    @AfterAll
    static void trennen() {
        if (datenbank != null) {
            datenbank.close();
        }
    }

    @BeforeEach
    void leeren() throws SQLException {
        datenbank.leereAlles();
    }

    @Override
    protected Rennablage ablage() {
        return rennen;
    }

    private static Rennstrecke regatta() {
        return new Rennstrecke("regatta", Rennstrecke.Art.BOOT, "Regatta",
                new Quader(0, -60, 0, 4, -58, 4),
                List.of(new Rennstrecke.Punkt(1, -59, 1, 270f),
                        new Rennstrecke.Punkt(3, -59, 1, 270f)),
                List.of(Rennstrecke.Tor.boot(new Quader(10, -60, 0, 10, -58, 4))),
                new Quader(0, -60, 0, 4, -58, 4), OptionalInt.empty());
    }

    private static Datenbankzug zug() {
        return new Datenbankzug(datenbank,
                new ZwischenspeicherLager(new MariaLager(datenbank)),
                new ZwischenspeicherGrundstuecke(new MariaGrundstuecke(datenbank)));
    }

    @Test
    @DisplayName("leereAlles raeumt alle sechs Tabellen mit weg")
    void leereAllesRaeumtMitWeg() throws SQLException {
        rennen.merkeZeit(A, REGATTA, WOCHE, 1_000L, MITTAGS);
        rennen.merkeErstesZiel(A, REGATTA, MITTAGS);
        rennen.merkeWochenpreis(WOCHE, REGATTA, A, 1_000L, MITTAGS);
        rennen.meldeAn("lauf", MITTAGS, A, 1L, MITTAGS);
        rennen.merkeAbgerechnet("lauf", MITTAGS);

        datenbank.leereAlles();

        assertEquals(Optional.empty(), rennen.bestzeit(A, REGATTA));
        assertEquals(Optional.empty(), rennen.wochenbester(REGATTA, WOCHE));
        assertTrue(rennen.merkeErstesZiel(A, REGATTA, MITTAGS));
        assertFalse(rennen.wochenpreisVergeben(WOCHE, REGATTA));
        assertEquals(List.of(), rennen.anmeldungen("lauf"));
        assertFalse(rennen.istAbgerechnet("lauf"));
    }

    @Test
    @DisplayName("Ein Zieleinlauf im Zug: wirft die Kasse, steht weder Zeit noch Marke da")
    void ganzOderGarNicht() {
        UUID anna = UUID.randomUUID();
        MariaKasse echteKasse = new MariaKasse(datenbank, 0L);
        Rennwerte werte = new Rennwerte(Map.of(
                Rennstrecke.Art.BOOT, new Rennwerte.Paar(new Rennwerte.Belohnung(300L,
                        Optional.of("titel-wanderer")), new Rennwerte.Belohnung(0L)),
                Rennstrecke.Art.LAUF, new Rennwerte.Paar(new Rennwerte.Belohnung(1L),
                        new Rennwerte.Belohnung(0L)),
            Rennstrecke.Art.PFERD, Rennwerte.VORGABE.jeArt().get(Rennstrecke.Art.PFERD),
            Rennstrecke.Art.FLUG, Rennwerte.VORGABE.jeArt().get(Rennstrecke.Art.FLUG),
            Rennstrecke.Art.SCHIESSEN, Rennwerte.VORGABE.jeArt().get(Rennstrecke.Art.SCHIESSEN)), Map.of(), Rennwerte.VORGABE_LIMIT);
        Clock uhr = Clock.fixed(MITTAGS, ZoneOffset.UTC);
        Rennverzeichnis verzeichnis = Rennverzeichnis.ausStrecken(List.of(regatta()));
        Rennbuch gestoert = new Rennbuch(rennen, verzeichnis, werte,
                new KaputteKasse(echteKasse), new MariaKosmetik(datenbank),
                () -> Kosmetikwerte.VORGABE, zug(), () -> ZoneOffset.UTC, uhr);

        assertEquals(Rennbuch.Bescheid.GESTOERT,
                gestoert.ziel(anna, regatta(), 60_000L).bescheid());

        assertEquals(Optional.empty(), rennen.bestzeit(anna, REGATTA),
                "die Zeit ist mit der Buchung zurueckgenommen");
        assertEquals(0L, echteKasse.summeSeit(anna, Instant.EPOCH,
                Buchungsgrund.RENNEN_BELOHNUNG));

        Rennbuch heil = new Rennbuch(rennen, verzeichnis, werte, echteKasse,
                new MariaKosmetik(datenbank), () -> Kosmetikwerte.VORGABE, zug(),
                () -> ZoneOffset.UTC, uhr);
        Rennbuch.Zieleinlauf einlauf = heil.ziel(anna, regatta(), 60_000L);

        assertEquals(Rennbuch.Bescheid.EINGETRAGEN, einlauf.bescheid());
        assertTrue(einlauf.erstesZiel(), "die Marke war zurueckgenommen - jetzt ist es das"
                + " erste Ziel");
        assertEquals(Optional.of("titel-wanderer"), einlauf.kosmetik());
        assertEquals(1, einlauf.platz());
        assertEquals(300L, echteKasse.summeSeit(anna, Instant.EPOCH,
                Buchungsgrund.RENNEN_BELOHNUNG));
        assertFalse(heil.ziel(anna, regatta(), 50_000L).erstesZiel());
        assertEquals(300L, echteKasse.summeSeit(anna, Instant.EPOCH,
                Buchungsgrund.RENNEN_BELOHNUNG), "der zweite Einlauf zahlt nichts");
    }

    @Test
    @DisplayName("Ein Bootsrennen: anmelden, abrechnen - der Topf geht einmal heraus")
    void bootsrennen() {
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();
        MariaKasse kasse = new MariaKasse(datenbank, 0L);
        kasse.gutschreiben(anna, 500L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        kasse.gutschreiben(bert, 500L, Buchungsgrund.BETREIBER_GUTSCHRIFT);
        Rennplan plan = new Rennplan(true, "regatta", Set.of(DayOfWeek.SATURDAY),
                LocalTime.of(18, 0), 30, 100L, 20L, List.of(70, 30), 2, 5, 10, 0);
        Instant anmeldung = Instant.parse("2026-12-05T17:45:00Z");
        Regattabuch buch = new Regattabuch(rennen,
                Rennverzeichnis.ausStrecken(List.of(regatta())), plan, kasse, zug(),
                () -> ZoneOffset.UTC, Clock.fixed(anmeldung, ZoneOffset.UTC));

        assertEquals(Regattabuch.Bescheid.ANGEMELDET, buch.meldeAn(anna).bescheid());
        assertEquals(Regattabuch.Bescheid.ANGEMELDET, buch.meldeAn(bert).bescheid());
        assertEquals(Regattabuch.Bescheid.SCHON_DABEI, buch.meldeAn(anna).bescheid());
        Rennplan.Regatta regatta = buch.aktuell(anmeldung).orElseThrow();

        Regattabuch.Entscheid abrechnung = buch.rechneAb(regatta, List.of(bert, anna));

        assertEquals(Regattabuch.Bescheid.ABGERECHNET, abrechnung.bescheid());
        assertEquals(220L, abrechnung.topf());
        assertEquals(400L + 154L, kasse.guthaben(bert));
        assertEquals(400L + 66L, kasse.guthaben(anna));
        assertEquals(Regattabuch.Bescheid.SCHON_ABGERECHNET,
                buch.rechneAb(regatta, List.of(bert)).bescheid());
        assertEquals(400L + 154L, kasse.guthaben(bert), "der zweite Aufruf zahlt nichts");
    }

    /** Eine Kasse, die beim Gutschreiben wirft - sonst die echte. */
    private record KaputteKasse(Kasse echte) implements Kasse {

        @Override
        public long guthaben(UUID spieler) {
            return echte.guthaben(spieler);
        }

        @Override
        public boolean eroeffne(UUID spieler) {
            return echte.eroeffne(spieler);
        }

        @Override
        public boolean abbuchen(UUID spieler, long betrag, Buchungsgrund grund) {
            return echte.abbuchen(spieler, betrag, grund);
        }

        @Override
        public void gutschreiben(UUID spieler, long betrag, Buchungsgrund grund) {
            throw new IllegalStateException("Probe: die Kasse antwortet nicht");
        }

        @Override
        public List<de.freimarken.kern.Buchung> verlauf(UUID spieler, int hoechstens) {
            return echte.verlauf(spieler, hoechstens);
        }

        @Override
        public long summeSeit(UUID spieler, Instant ab, Buchungsgrund grund) {
            return echte.summeSeit(spieler, ab, grund);
        }
    }
}
