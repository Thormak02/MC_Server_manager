package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Art;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Grundstueck;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Tat;
import de.freimarken.kern.Zellquader;
import de.freimarken.kern.Zug;
import de.freimarken.kern.ZwischenspeicherGrundstuecke;
import de.freimarken.kern.ZwischenspeicherLager;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Zug gegen die echte Datenbank - "ganz oder gar nicht" laesst sich nur hier beweisen.
 */
@DisplayName("Zug in MariaDB")
class DatenbankzugTest {

    private static final String WELT = "freistaedte";
    private static final long START = 50_000L;

    private static Datenbank datenbank;

    private MariaKasse kasse;
    private ZwischenspeicherLager lager;
    private ZwischenspeicherGrundstuecke grundstuecke;
    private Datenbankzug zug;

    private final UUID anna = UUID.randomUUID();
    private final UUID bert = UUID.randomUUID();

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
        kasse = new MariaKasse(datenbank, START);
        lager = new ZwischenspeicherLager(new MariaLager(datenbank));
        grundstuecke = new ZwischenspeicherGrundstuecke(new MariaGrundstuecke(datenbank));
        grundstuecke.fuellen(WELT);
        zug = new Datenbankzug(datenbank, lager, grundstuecke);
    }

    private Parzelle stadt(String name) {
        return lager.freistadtAnlegen(WELT, 1, 1, anna, 400_000L, name);
    }

    private long buchungen() throws SQLException {
        try (Statement frage = datenbank.verbindung().createStatement();
             var antwort = frage.executeQuery("SELECT COUNT(*) FROM buchungen")) {
            antwort.next();
            return antwort.getLong(1);
        }
    }

    @Test
    @DisplayName("Ein gelungener Zug schreibt alle Schritte fest")
    void gelungen() {
        Parzelle neu = zug.fuehreAus(() -> {
            assertTrue(kasse.abbuchen(anna, 20_000L, Buchungsgrund.FREISTADT_GEGRUENDET));
            Parzelle stadt = stadt("aue");
            lager.buergerrechteSetzen(stadt.id(), Set.of(Tat.values()[0]));
            return stadt;
        });

        datenbank.close();

        assertEquals(START - 20_000L, kasse.guthaben(anna));
        Parzelle danach = lager.besitzIn(WELT, Art.FREISTADT).get(0);
        assertEquals(neu.id(), danach.id());
        assertEquals(Set.of(Tat.values()[0]), danach.buergerrechte());
    }

    @Test
    @DisplayName("Wirft die Tat nach vier Schritten, ist KEINER geschehen - auch nicht die mit eigener Transaktion")
    void nichtsGeschehen() throws SQLException {
        Parzelle stadt = stadt("aue");
        Grundstueck haus = grundstuecke.anlegen(WELT, stadt.id(),
                new Zellquader(20, 20, 21, 21), anna, 100L);
        assertTrue(kasse.eroeffne(anna) && kasse.eroeffne(bert));
        long vorher = buchungen();
        IllegalStateException panne = new IllegalStateException("Probe");

        IllegalStateException geworfen = assertThrows(IllegalStateException.class,
                () -> zug.fuehreAus(() -> {
                    grundstuecke.entfernen(haus.id());
                    lager.entfernen(stadt.id());
                    kasse.gutschreiben(anna, 7L, Buchungsgrund.FREISTADT_AUFGEGEBEN);
                    assertTrue(kasse.abbuchen(bert, 9L, Buchungsgrund.STADTKASSE_ABGEHOBEN));
                    // Im Zug ist die Stadt weg, und der Zwischenspeicher merkt sich das.
                    assertTrue(lager.finde(WELT, 1, 1).isEmpty());
                    throw panne;
                }));

        assertEquals(panne, geworfen, "die Ursache selbst und keine Huelle");
        assertEquals(START, kasse.guthaben(anna));
        assertEquals(START, kasse.guthaben(bert));
        assertEquals(vorher, buchungen(), "keine Geldbewegung, also keine Zeile");
        assertEquals(stadt.id(), lager.finde(WELT, 1, 1).orElseThrow().id(),
                "der Besitzspeicher ist nach dem Wurf geleert");
        assertEquals(haus.id(), grundstuecke.anZelle(WELT, 20, 20).orElseThrow().id(),
                "die Grundstueckskarte ist nach dem Wurf neu gelesen");
    }

    @Test
    @DisplayName("Eine ungedeckte Buchung nimmt nur SICH zurueck, nicht den Zug davor")
    void ungedeckt() {
        boolean gedeckt = zug.fuehreAus(() -> {
            kasse.gutschreiben(anna, 5L, Buchungsgrund.FREISTADT_AUFGEGEBEN);
            return kasse.abbuchen(bert, START + 1L, Buchungsgrund.PARZELLE_GEKAUFT);
        });

        assertFalse(gedeckt);
        assertEquals(START + 5L, kasse.guthaben(anna));
        assertTrue(kasse.verlauf(bert, 5).isEmpty(), "auch das Konto entstand nicht");
    }

    @Test
    @DisplayName("Rollt MariaDB den ganzen Zug selbst zurueck, schreibt der Rest NICHT fest")
    void deadlock() {
        // ROLLBACK von Hand: Derselbe Zustand wie nach einem Deadlock, bei dem die Tat den
        // Fehler faengt und weitermacht.
        assertThrows(IllegalStateException.class, () -> zug.fuehreAus(() -> {
            kasse.gutschreiben(anna, 5L, Buchungsgrund.FREISTADT_AUFGEGEBEN);
            try (Statement satz = datenbank.verbindung().createStatement()) {
                satz.execute("ROLLBACK");
            } catch (SQLException fehler) {
                throw new IllegalStateException(fehler);
            }
            kasse.gutschreiben(bert, 5L, Buchungsgrund.STADTKASSE_AUSGEZAHLT);
            return true;
        }));

        assertEquals(START, kasse.guthaben(anna));
        assertEquals(START, kasse.guthaben(bert), "der Rest allein waere ein halber Zug");
    }

    @Test
    @DisplayName("Reisst die Verbindung mitten im Zug, ist nichts geschehen und danach alles wie vorher")
    void verbindungReisst() {
        assertThrows(IllegalStateException.class, () -> zug.fuehreAus(() -> {
            kasse.gutschreiben(anna, 5L, Buchungsgrund.FREISTADT_AUFGEGEBEN);
            try {
                datenbank.verbindung().unwrap(Connection.class).close();
            } catch (SQLException fehler) {
                throw new IllegalStateException(fehler);
            }
            kasse.gutschreiben(bert, 5L, Buchungsgrund.STADTKASSE_AUSGEZAHLT);
            return true;
        }));

        assertEquals(START, kasse.guthaben(anna));
        assertEquals(START, kasse.guthaben(bert));
        assertTrue(zug.fuehreAus(() -> true), "der naechste Zug laeuft wieder");
    }

    @Test
    @DisplayName("Ein anderer Faden schreibt neben dem Zug und geht nicht mit ihm zurueck")
    void andererFaden() {
        AtomicReference<Throwable> dort = new AtomicReference<>();
        assertThrows(IllegalStateException.class, () -> zug.fuehreAus(() -> {
            kasse.gutschreiben(anna, 5L, Buchungsgrund.FREISTADT_AUFGEGEBEN);
            Thread chat = new Thread(() ->
                    kasse.gutschreiben(bert, 3L, Buchungsgrund.TAGESBONUS));
            chat.setUncaughtExceptionHandler((faden, fehler) -> dort.set(fehler));
            chat.start();
            try {
                chat.join();
            } catch (InterruptedException fehler) {
                throw new IllegalStateException(fehler);
            }
            throw new IllegalStateException("Probe");
        }));

        assertEquals(null, dort.get());
        assertEquals(START, kasse.guthaben(anna));
        assertEquals(START + 3L, kasse.guthaben(bert));
    }

    /** Diese Verbindung schreibt fest - und dann kommt die Antwort nicht an. */
    static Connection wirftNachDemCommit(Connection echte) {
        return (Connection) java.lang.reflect.Proxy.newProxyInstance(
                DatenbankzugTest.class.getClassLoader(), new Class<?>[] {Connection.class},
                (sicht, methode, werte) -> {
                    Object antwort = methode.invoke(echte, werte);
                    if (methode.getName().equals("commit")) {
                        throw new SQLException("die Antwort kam nicht an");
                    }
                    return antwort;
                });
    }

    @Test
    @DisplayName("Wirft erst das Festschreiben, ist es UNGEWISS - hier ging es sogar durch")
    void festschreibenWirft() {
        Datenbankzug ungewiss = new Datenbankzug(datenbank, lager, grundstuecke,
                DatenbankzugTest::wirftNachDemCommit);

        assertThrows(Zug.Ungewiss.class, () -> ungewiss.fuehreAus(() -> {
            kasse.gutschreiben(anna, 5L, Buchungsgrund.FREISTADT_AUFGEGEBEN);
            return true;
        }));

        assertEquals(START + 5L, kasse.guthaben(anna));
    }

    @Test
    @DisplayName("Ein Zug in einem Zug wirft - und der aeussere nimmt sich zurueck")
    void geschachtelt() {
        assertThrows(IllegalStateException.class, () -> zug.fuehreAus(() -> {
            kasse.gutschreiben(anna, 5L, Buchungsgrund.FREISTADT_AUFGEGEBEN);
            return zug.fuehreAus(() -> true);
        }));
        assertEquals(START, kasse.guthaben(anna));
    }
}
