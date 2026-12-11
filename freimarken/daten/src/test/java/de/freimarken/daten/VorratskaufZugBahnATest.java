package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.freimarken.kern.Buchung;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Goldkasse;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Vorratsart;
import de.freimarken.kern.Vorratsbuch;
import de.freimarken.kern.Vorratskauf;
import de.freimarken.kern.Vorratswerte;
import de.freimarken.kern.Zug;
import de.freimarken.kern.ZwischenspeicherGrundstuecke;
import de.freimarken.kern.ZwischenspeicherLager;
import java.sql.SQLException;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Vorratskauf rollt in MariaDB zurueck [Merge 31, Auftrag A31]: sagt die Goldkasse im Zug
 * nein, nimmt der Datenbankzug die Ladungen in kosmetik_vorrat wieder heraus. Nur mit
 * Datenbank (Merge faehrt _test).
 */
@DisplayName("Vorratskauf im Datenbankzug (Bahn A, Merge 31)")
class VorratskaufZugBahnATest {

    private static final Instant T0 = Instant.parse("2026-12-10T12:00:00Z");

    private static Datenbank datenbank;

    private final UUID anna = UUID.randomUUID();
    private MariaKasse goldInnen;
    private Vorratsbuch buch;
    private Datenbankzug zug;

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
    }

    @AfterAll
    static void trennen() {
        if (datenbank != null) {
            datenbank.close();
        }
    }

    @BeforeEach
    void aufbauen() throws SQLException {
        datenbank.leereAlles();
        goldInnen = new MariaKasse(datenbank, 0L, Kassentabellen.GOLDMARK);
        buch = new Vorratsbuch(new MariaVorrat(datenbank), () -> T0);
        ZwischenspeicherGrundstuecke grundstuecke =
                new ZwischenspeicherGrundstuecke(new MariaGrundstuecke(datenbank));
        grundstuecke.fuellen("freistaedte");
        zug = new Datenbankzug(datenbank,
                new ZwischenspeicherLager(new MariaLager(datenbank)), grundstuecke);
    }

    /** Die Probe setzt ihre Werte selbst: 7 Goldmark fuer 10 Ladungen, Deckel 50. */
    private static Vorratswerte werte() {
        Map<Vorratsart, Vorratswerte.Ware> w = new EnumMap<>(Vorratsart.class);
        for (Vorratsart art : Vorratsart.values()) {
            w.put(art, new Vorratswerte.Ware(false, 1L, 1, 0));
        }
        w.put(Vorratsart.FEUERWERKSKISTE, new Vorratswerte.Ware(true, 7L, 10, 50));
        return new Vorratswerte(w, Vorratswerte.VORGABE.kiste());
    }

    /**
     * Die echte Goldkasse in MariaDB, die beim Pruefen 1000 Goldmark meldet - im Zug sagt die
     * echte Abbuchung dann nein (das Guthaben ist 0), wie nach einer Abbuchung dazwischen.
     */
    private Kasse meldetZuViel() {
        return new Kasse() {
            @Override
            public long guthaben(UUID spieler) {
                return spieler.equals(anna) ? 1_000L : 0L;
            }

            @Override
            public boolean eroeffne(UUID spieler) {
                return goldInnen.eroeffne(spieler);
            }

            @Override
            public boolean abbuchen(UUID spieler, long betrag, Buchungsgrund grund) {
                return goldInnen.abbuchen(spieler, betrag, grund);
            }

            @Override
            public void gutschreiben(UUID spieler, long betrag, Buchungsgrund grund) {
                goldInnen.gutschreiben(spieler, betrag, grund);
            }

            @Override
            public List<Buchung> verlauf(UUID spieler, int hoechstens) {
                return goldInnen.verlauf(spieler, hoechstens);
            }

            @Override
            public long summeSeit(UUID spieler, Instant ab, Buchungsgrund grund) {
                return goldInnen.summeSeit(spieler, ab, grund);
            }
        };
    }

    private List<Buchungsgrund> gruende() {
        return goldInnen.verlauf(anna, 20).stream().map(Buchung::grund)
                .filter(g -> g != Buchungsgrund.EROEFFNUNG).toList();
    }

    @Test
    @DisplayName("31kd-20 Kasse nein im Datenbankzug: GESTOERT, die Ladungen in kosmetik_vorrat"
            + " rollen zurueck, keine Buchung; Gegenbild ohne Rueckrollen behielte 10 Ladungen")
    void kasseNeinRolltZurueck() {
        Vorratskauf kauf = new Vorratskauf(buch, new Goldkasse(meldetZuViel()), zug,
                VorratskaufZugBahnATest::werte, () -> true);
        Vorratskauf.Entscheid e = kauf.kaufe(anna, Vorratsart.FEUERWERKSKISTE, 7L);
        assertEquals(Vorratskauf.Bescheid.GESTOERT, e.bescheid());
        assertEquals(0, buch.ladungen(anna, Vorratsart.FEUERWERKSKISTE),
                "die Ladungen sind zurueckgerollt");
        assertEquals(0L, goldInnen.guthaben(anna));
        assertEquals(List.of(), gruende());

        // Gegenbild: derselbe Kauf in einem Zug ohne Rueckrollen laesst die Ladungen stehen -
        // die Probe sieht also den Unterschied.
        Zug ohneRueckrollen = new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                return tat.get();
            }
        };
        Vorratskauf ohne = new Vorratskauf(buch, new Goldkasse(meldetZuViel()),
                ohneRueckrollen, VorratskaufZugBahnATest::werte, () -> true);
        assertEquals(Vorratskauf.Bescheid.GESTOERT,
                ohne.kaufe(anna, Vorratsart.FEUERWERKSKISTE, 7L).bescheid());
        assertEquals(10, buch.ladungen(anna, Vorratsart.FEUERWERKSKISTE));
    }

    @Test
    @DisplayName("31kd-21 gedeckter Kauf im Datenbankzug: Ladungen und Abbuchung stehen beide"
            + " (MUENZHAUS_KAUF)")
    void gedeckterKaufSteht() {
        Goldkasse gold = new Goldkasse(goldInnen);
        gold.gutschreiben(anna, 20L, Buchungsgrund.GOLDKAUF);
        Vorratskauf kauf = new Vorratskauf(buch, gold, zug, VorratskaufZugBahnATest::werte,
                () -> true);
        assertEquals(Vorratskauf.Bescheid.GEKAUFT,
                kauf.kaufe(anna, Vorratsart.FEUERWERKSKISTE, 7L).bescheid());
        assertEquals(10, buch.ladungen(anna, Vorratsart.FEUERWERKSKISTE));
        assertEquals(13L, goldInnen.guthaben(anna));
        assertEquals(List.of(Buchungsgrund.MUENZHAUS_KAUF, Buchungsgrund.GOLDKAUF), gruende());
    }
}
