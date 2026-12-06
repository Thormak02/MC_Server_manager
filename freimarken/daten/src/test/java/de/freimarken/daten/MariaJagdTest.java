package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Fundstelle;
import de.freimarken.kern.Fundwerte;
import de.freimarken.kern.JagdVertrag;
import de.freimarken.kern.Jagdablage;
import de.freimarken.kern.Jagdbuch;
import de.freimarken.kern.Jagdplan;
import de.freimarken.kern.Jagdstation;
import de.freimarken.kern.Jagdwerte;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.ZwischenspeicherGrundstuecke;
import de.freimarken.kern.ZwischenspeicherLager;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Derselbe Jagdvertrag wie im Arbeitsspeicher - diesmal gegen die echte Datenbank.
 *
 * <p>Ohne Zugangsdaten werden die Proben uebersprungen.
 */
@DisplayName("Schnitzeljagd in MariaDB")
class MariaJagdTest extends JagdVertrag {

    private static Datenbank datenbank;
    private static MariaJagd jagd;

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
        jagd = new MariaJagd(datenbank);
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
    protected Jagdablage ablage() {
        return jagd;
    }

    /** Die Zweitlauf-Regel laeuft durch den echten Zug - wie im Betrieb. */
    @Override
    protected de.freimarken.kern.Zug jagdzug() {
        return zug();
    }

    @Test
    @DisplayName("leereAlles raeumt alle drei Tabellen mit weg")
    void leereAllesRaeumtMitWeg() throws SQLException {
        jagd.merkeZiehung(WOCHE, List.of("glocke"), MITTAGS);
        jagd.beginne(WOCHE, A, MITTAGS);
        jagd.merkeZahlung(WOCHE, "geschafft:" + A, A, 1L, 1L, MITTAGS);

        datenbank.leereAlles();

        assertEquals(Optional.empty(), jagd.ziehung(WOCHE));
        assertEquals(Optional.empty(), jagd.lauf(WOCHE, A));
        assertFalse(jagd.zahlungVergeben(WOCHE, "geschafft:" + A));
    }

    @Test
    @DisplayName("Die laengste Ziehung (zehn Namen zu 32 Zeichen) passt in die Spalte")
    void laengsteZiehung() {
        List<String> namen = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) {
            namen.add(("station" + i + "x".repeat(32)).substring(0, 32));
        }
        assertTrue(jagd.merkeZiehung(WOCHE, namen, MITTAGS));
        assertEquals(Optional.of(namen), jagd.ziehung(WOCHE));
    }

    @Test
    @DisplayName("Ganz oder gar nicht: wirft die Kasse beim letzten Stempel, ist der Stempel"
            + " samt Zeit und Marke zurueckgenommen - der naechste Klick zahlt genau einmal")
    void ganzOderGarNicht() {
        MariaKasse echteKasse = new MariaKasse(datenbank, 0L);
        Jagdstation glocke = new Jagdstation("glocke", "Die Glocke", Fundstelle.Bereich.STADT,
                1, -60, 1, List.of("Ich laeute"), "Am Markt");
        Jagdstation brunnen = new Jagdstation("brunnen", "Der Brunnen",
                Fundstelle.Bereich.UMLAND, 9, -60, 9, List.of("Ich spruedele"), "Im Wald");
        Jagdplan plan = Jagdplan.ausStationen(List.of(glocke, brunnen));
        Jagdwerte werte = new Jagdwerte(true, 2, 0, 5, 0, new Fundwerte.Belohnung(1_000L),
                new Fundwerte.Belohnung(0L), 220);
        Clock uhr = Clock.fixed(MITTAGS, ZoneOffset.UTC);
        Jagdbuch heil = new Jagdbuch(jagd, plan, werte, echteKasse,
                new MariaKosmetik(datenbank), () -> Kosmetikwerte.VORGABE, zug(),
                () -> ZoneOffset.UTC, uhr, new Random(1L));
        Jagdbuch gestoert = new Jagdbuch(jagd, plan, werte, new KaputteKasse(echteKasse),
                new MariaKosmetik(datenbank), () -> Kosmetikwerte.VORGABE, zug(),
                () -> ZoneOffset.UTC, uhr, new Random(1L));
        UUID anna = UUID.randomUUID();
        assertEquals(Jagdbuch.Bescheid.GESTARTET, heil.starte(anna).bescheid());
        List<Jagdstation> reihe = heil.dieseWoche();
        Jagdstation erste = reihe.get(0);
        Jagdstation letzte = reihe.get(1);
        assertEquals(Jagdbuch.Bescheid.GESTEMPELT,
                heil.klick(anna, erste.x(), erste.y(), erste.z()).bescheid());

        assertEquals(Jagdbuch.Bescheid.GESTOERT,
                gestoert.klick(anna, letzte.x(), letzte.y(), letzte.z()).bescheid());

        Jagdablage.Lauf lauf = jagd.lauf(WOCHE, anna).orElseThrow();
        assertEquals(1, lauf.stempel(), "der letzte Stempel ist mit der Buchung zurueck");
        assertTrue(lauf.zeitMs().isEmpty(), "die Zeit ist mit der Buchung zurueck");
        assertFalse(jagd.zahlungVergeben(WOCHE, Jagdbuch.markeGeschafft(anna)),
                "die Marke ist mit der Buchung zurueck");
        assertEquals(0L, echteKasse.summeSeit(anna, Instant.EPOCH,
                Buchungsgrund.JAGD_BELOHNUNG));

        Jagdbuch.Antwort geschafft = heil.klick(anna, letzte.x(), letzte.y(), letzte.z());

        assertEquals(Jagdbuch.Bescheid.GESCHAFFT, geschafft.bescheid());
        assertEquals(1_000L, geschafft.mark());
        assertEquals(1_000L, echteKasse.summeSeit(anna, Instant.EPOCH,
                Buchungsgrund.JAGD_BELOHNUNG));
        assertEquals(Jagdbuch.Bescheid.STILL,
                heil.klick(anna, letzte.x(), letzte.y(), letzte.z()).bescheid());
        assertEquals(1_000L, echteKasse.summeSeit(anna, Instant.EPOCH,
                Buchungsgrund.JAGD_BELOHNUNG), "der zweite Klick zahlt nichts");
    }

    private static Datenbankzug zug() {
        return new Datenbankzug(datenbank,
                new ZwischenspeicherLager(new MariaLager(datenbank)),
                new ZwischenspeicherGrundstuecke(new MariaGrundstuecke(datenbank)));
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
