package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.net.SocketTimeoutException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Bahn L44: Lesewiederholung an EINER Stelle und eigene Frist fuer die Schemaschritte. */
@DisplayName("Bahn L44: Lesewiederholung und Schemafrist")
class DatenbankBahnL44Test {

    /** Eine Attrappe: schreibt jeden Aufruf mit, antwortet auf die Pruefungen gutmuetig. */
    private static Connection attrappe(List<String> mitschrift, boolean autoCommit) {
        return attrappe(mitschrift, autoCommit, false);
    }

    /** @param zuruecksetzenWirft das zweite setNetworkTimeout wirft - die Verbindung starb */
    private static Connection attrappe(List<String> mitschrift, boolean autoCommit,
                                       boolean zuruecksetzenWirft) {
        int[] frist = {5_000};
        int[] gesetzt = {0};
        return (Connection) Proxy.newProxyInstance(DatenbankBahnL44Test.class.getClassLoader(),
                new Class<?>[] {Connection.class}, (selbst, methode, werte) -> {
                    String name = methode.getName();
                    switch (name) {
                        case "setNetworkTimeout":
                            if (zuruecksetzenWirft && ++gesetzt[0] == 2) {
                                throw new SQLException("44l: tot", "08S01");
                            }
                            mitschrift.add("frist " + werte[1]);
                            frist[0] = (Integer) werte[1];
                            return null;
                        case "getNetworkTimeout":
                            return frist[0];
                        case "isClosed":
                            return false;
                        case "isValid":
                            return true;
                        case "getAutoCommit":
                            return autoCommit;
                        case "close":
                            mitschrift.add("zu");
                            return null;
                        case "hashCode":
                            return System.identityHashCode(selbst);
                        case "equals":
                            return selbst == werte[0];
                        case "toString":
                            return "44l-Attrappe";
                        default:
                            return null;
                    }
                });
    }

    private static SQLException abgerissen() {
        return new SQLException("44l: Verbindung weg", "08S01");
    }

    @Test
    @DisplayName("44l-7 abgerissene Verbindung: verworfen, neu gebaut, die Lesung kommt beim"
            + " zweiten Versuch an")
    void zweiterVersuch() throws SQLException {
        List<String> mitschrift = new ArrayList<>();
        List<Connection> gebaut = new ArrayList<>();
        Datenbank db = new Datenbank(() -> {
            Connection neu = attrappe(mitschrift, true);
            gebaut.add(neu);
            return neu;
        });
        db.setzeLesewiederholung(2, 0L);
        String ergebnis = db.mitLesewiederholung(c -> {
            if (c == gebaut.get(0)) {
                throw abgerissen();
            }
            return "gelesen";
        });
        assertEquals("gelesen", ergebnis);
        assertEquals(2, gebaut.size(), "die erste Verbindung ist verworfen und neu gebaut");
        assertTrue(mitschrift.contains("zu"), "die tote Verbindung ist geschlossen");
    }

    @Test
    @DisplayName("44l-8 nie wiederholt: anderer Fehler, abgelaufene Frist, offene Transaktion,"
            + " ein Versuch, im Zug")
    void nieWiederholt() throws SQLException {
        AtomicInteger aufrufe = new AtomicInteger();
        Datenbank db = new Datenbank(() -> attrappe(new ArrayList<>(), true));
        db.setzeLesewiederholung(2, 0L);
        assertThrows(SQLException.class, () -> db.mitLesewiederholung(c -> {
            aufrufe.incrementAndGet();
            throw new SQLException("44l: Satzfehler", "42000");
        }));
        assertEquals(1, aufrufe.get(), "ein falscher Satz wird nicht richtiger");

        aufrufe.set(0);
        assertThrows(SQLException.class, () -> db.mitLesewiederholung(c -> {
            aufrufe.incrementAndGet();
            throw new SQLException("44l: Frist", "08000",
                    new SocketTimeoutException("Read timed out"));
        }));
        assertEquals(1, aufrufe.get(), "eine abgelaufene Frist hat den Faden schon 5 s gekostet");

        Datenbank offen = new Datenbank(() -> attrappe(new ArrayList<>(), false));
        offen.setzeLesewiederholung(2, 0L);
        aufrufe.set(0);
        assertThrows(SQLException.class, () -> offen.mitLesewiederholung(c -> {
            aufrufe.incrementAndGet();
            throw abgerissen();
        }));
        assertEquals(1, aufrufe.get(), "offene Transaktion: eine neue Verbindung laege daneben");

        db.setzeLesewiederholung(1, 0L);
        aufrufe.set(0);
        assertThrows(SQLException.class, () -> db.mitLesewiederholung(c -> {
            aufrufe.incrementAndGet();
            throw abgerissen();
        }));
        assertEquals(1, aufrufe.get(), "lese-versuche 1 heisst nie wiederholen");

        db.setzeLesewiederholung(2, 0L);
        aufrufe.set(0);
        try (Datenbank.Zugverbindung zug = db.beginneZug()) {
            assertNotNull(zug, "der Zug steht, solange gelesen wird");
            assertThrows(SQLException.class, () -> db.mitLesewiederholung(c -> {
                aufrufe.incrementAndGet();
                throw abgerissen();
            }));
        }
        assertEquals(1, aufrufe.get(), "im Zug stuende die neue Verbindung ausserhalb");
    }

    @Test
    @DisplayName("44l-9 Verbindungsfehler: Zustand 08 ja, Frist und Satzfehler nein")
    void verbindungsfehler() {
        assertTrue(Datenbank.verbindungsfehler(abgerissen()));
        assertTrue(Datenbank.verbindungsfehler(
                new java.sql.SQLNonTransientConnectionException("weg")));
        assertFalse(Datenbank.verbindungsfehler(new SQLTimeoutException("Frist", "08000")));
        assertFalse(Datenbank.verbindungsfehler(new SQLException("x", "08000",
                new SocketTimeoutException("Read timed out"))));
        assertFalse(Datenbank.verbindungsfehler(new SQLException("Satz", "42000")));
        assertFalse(Datenbank.verbindungsfehler(new SQLException("ohne Zustand")));
    }

    @Test
    @DisplayName("44l-10 Schemafrist: vor der Arbeit gesetzt, danach zurueck - auch wenn sie"
            + " wirft")
    void schemafrist() throws SQLException {
        List<String> mitschrift = new ArrayList<>();
        Connection c = attrappe(mitschrift, true);
        Datenbank.mitFrist(c, 600_000, () -> mitschrift.add("arbeit"));
        assertEquals(List.of("frist 600000", "arbeit", "frist 5000"), mitschrift);

        mitschrift.clear();
        SQLException wurf = new SQLException("44l: ALTER scheitert");
        SQLException gefangen = assertThrows(SQLException.class,
                () -> Datenbank.mitFrist(c, 600_000, () -> {
                    throw wurf;
                }));
        assertSame(wurf, gefangen);
        assertEquals(List.of("frist 600000", "frist 5000"), mitschrift);

        // Die Verbindung stirbt mitten im ALTER: Auch das Zuruecksetzen wirft. Der Wurf der
        // ARBEIT muss ankommen - sonst startete das Plugin auf einem halben Schema.
        List<String> tot = new ArrayList<>();
        Connection stirbt = attrappe(tot, true, true);
        SQLException alter = new SQLException("44l: ALTER bricht ab", "08S01");
        assertSame(alter, assertThrows(SQLException.class,
                () -> Datenbank.mitFrist(stirbt, 600_000, () -> {
                    throw alter;
                })));
        assertEquals(List.of("frist 600000", "zu"), tot,
                "nicht zurueckzusetzen: die Verbindung wird geschlossen");
    }

    @Test
    @DisplayName("44l-11 Bereiche der Einstellwerte; startzahl nimmt nur echte Zahlen")
    void bereiche() {
        Datenbank db = new Datenbank(() -> attrappe(new ArrayList<>(), true));
        assertThrows(IllegalArgumentException.class, () -> db.setzeSchemafrist(4));
        assertThrows(IllegalArgumentException.class, () -> db.setzeLesewiederholung(0, 0L));
        assertThrows(IllegalArgumentException.class, () -> db.setzeLesewiederholung(2, 2_001L));
        assertEquals(600, Datenbank.startzahl(600, 5, 86_400));
        assertNull(Datenbank.startzahl("600", 5, 86_400), "Text ist keine Zahl");
        assertNull(Datenbank.startzahl(4, 5, 86_400));
        assertNull(Datenbank.startzahl(null, 5, 86_400));
    }

    @Test
    @DisplayName("44l-12 Quelltext: migriere laeuft unter mitFrist, Abfrage.lies unter der"
            + " Lesewiederholung")
    void verdrahtet() throws Exception {
        String db = Files.readString(Path.of(
                "src/main/java/de/freimarken/daten/Datenbank.java"));
        int migriere = db.indexOf("public synchronized void migriere()");
        int ende = db.indexOf("\n    }\n", migriere);
        assertTrue(db.substring(migriere, ende).contains("mitFrist(c, schemafristMs,"));
        String abfrage = Files.readString(Path.of(
                "src/main/java/de/freimarken/daten/Abfrage.java"));
        int lies = abfrage.indexOf("<T> List<T> lies(");
        assertTrue(abfrage.substring(lies, abfrage.indexOf("\n    }\n", lies))
                .contains("datenbank.mitLesewiederholung("));
    }
}
