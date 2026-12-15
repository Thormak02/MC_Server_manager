package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Spielzeitablage;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die eigene Verbindung des Spielzeit-Zwischenstands [13.12.2026, H49] - OHNE Datenbank:
 * Jede Verbindung ist eine Attrappe, die ihre Aufrufe mitschreibt (Muster F12).
 */
@DisplayName("Bahn H49: der Zwischenstand schreibt nur ueber die Spielzeitverbindung")
class SpielzeitverbindungBahnH49Test {

    private static final LocalDate HEUTE = LocalDate.of(2026, 12, 13);

    /** Baut c1, c2, ... und schreibt jeden Aufruf mit ("c2.commit()"). */
    private static final class Werkstatt {
        final List<String> mitschrift = Collections.synchronizedList(new ArrayList<>());
        final List<boolean[]> zustand = new ArrayList<>();
        /** Wirft das ZURUECKSETZEN auf autoCommit=true nach einer Transaktion? */
        boolean zuruecksetzenWirft;
        /** [H49-Behebung] Kein Aufbau moeglich - die Datenbank ist weg. */
        boolean aufbauWirft;
        /** [H49-Behebung] Die Anweisung bzw. das Festschreiben scheitert. */
        boolean batchWirft;
        boolean commitWirft;

        Connection baue() throws SQLException {
            if (aufbauWirft) {
                throw new SQLException("H49: Datenbank weg, kein Aufbau");
            }
            String name = "c" + (zustand.size() + 1);
            // [0] zu, [1] autoCommit, [2] war schon einmal auf false
            boolean[] z = {false, true, false};
            zustand.add(z);
            return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[] {Connection.class}, (selbst, methode, args) -> {
                        String m = methode.getName();
                        if (m.equals("toString")) {
                            return name;
                        }
                        if (m.equals("hashCode")) {
                            return System.identityHashCode(selbst);
                        }
                        if (m.equals("equals")) {
                            return selbst == args[0];
                        }
                        mitschrift.add(name + "." + m + (args == null ? "()" : "(" + args[0]
                                + ")"));
                        switch (m) {
                            case "isClosed":
                                return z[0];
                            case "close":
                                z[0] = true;
                                return null;
                            case "isValid":
                                return !z[0];
                            case "getAutoCommit":
                                return z[1];
                            case "setAutoCommit":
                                boolean neu = (Boolean) args[0];
                                if (neu && z[2] && zuruecksetzenWirft) {
                                    throw new SQLException("Netz weg beim Zuruecksetzen");
                                }
                                if (!neu) {
                                    z[2] = true;
                                }
                                z[1] = neu;
                                return null;
                            case "prepareStatement":
                                return anweisung();
                            case "commit":
                                if (commitWirft) {
                                    throw new SQLException("H49: Netz weg beim Commit");
                                }
                                return null;
                            default:
                                return null;
                        }
                    });
        }

        private PreparedStatement anweisung() {
            return (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[] {PreparedStatement.class}, (selbst, methode, args) -> {
                        switch (methode.getName()) {
                            case "executeBatch":
                                if (batchWirft) {
                                    throw new SQLException("H49: Netz weg im Stapel");
                                }
                                return new int[0];
                            case "hashCode":
                                return System.identityHashCode(selbst);
                            case "equals":
                                return selbst == args[0];
                            default:
                                return null;
                        }
                    });
        }

        List<String> von(String verbindung) {
            synchronized (mitschrift) {
                return mitschrift.stream().filter(z -> z.startsWith(verbindung + ".")
                        && !z.startsWith(verbindung + ".isClosed")
                        && !z.startsWith(verbindung + ".isValid")).toList();
            }
        }
    }

    private static List<Spielzeitablage.Zuschlag> einZug() {
        return List.of(Spielzeitablage.Zuschlag.nurAnwesend(
                UUID.fromString("00000000-0000-0000-0000-000000000049"), HEUTE, 300L));
    }

    /** Die gemeinsame steht (c1) und haelt eine Transaktion. */
    private static Datenbank mitOffenerTransaktion(Werkstatt w) throws SQLException {
        Datenbank db = new Datenbank(w::baue);
        Connection gemeinsam = db.verbindung();
        assertEquals("c1", gemeinsam.toString());
        gemeinsam.setAutoCommit(false);
        w.mitschrift.clear();
        return db;
    }

    @Test
    @DisplayName("H49-D1 - der Zug geht ganz ueber c2 (Transaktion, commit, autoCommit zurueck);"
            + " die gemeinsame mit ihrer offenen Transaktion wird nicht gefragt")
    void nurUeberDieSpielzeitverbindung() throws SQLException {
        Werkstatt w = new Werkstatt();
        Datenbank db = mitOffenerTransaktion(w);
        MariaSpielzeit.nebenfaden(db).schreibeFort(einZug());
        assertEquals(List.of(), w.von("c1"));
        List<String> c2 = w.von("c2");
        assertEquals("c2.setAutoCommit(true)", c2.get(0), "die Eigenleitung baut auf true");
        assertTrue(c2.contains("c2.setAutoCommit(false)"));
        assertTrue(c2.indexOf("c2.commit()") > c2.indexOf("c2.setAutoCommit(false)"));
        assertEquals("c2.setAutoCommit(true)", c2.get(c2.size() - 1),
                "zuletzt zurueck auf autoCommit");
        assertTrue(w.zustand.get(1)[1], "c2 steht wieder auf autoCommit=true");
        assertEquals(2, w.zustand.size());
    }

    @Test
    @DisplayName("H49-D2 - die Hauptfassung schreibt weiter ueber die gemeinsame, ohne eine"
            + " zweite Verbindung")
    void hauptfassungBleibt() throws SQLException {
        Werkstatt w = new Werkstatt();
        Datenbank db = new Datenbank(w::baue);
        new MariaSpielzeit(db).schreibeFort(einZug());
        assertEquals(1, w.zustand.size());
        assertTrue(w.von("c1").contains("c1.commit()"));
    }

    @Test
    @DisplayName("H49-D3 - auf einem Nebenfaden: lesende und Spielzeitverbindung sind zwei,"
            + " verwerfen() trifft nur die lesende")
    void verwerfenTrifftSieNicht() throws SQLException {
        Werkstatt w = new Werkstatt();
        Datenbank db = new Datenbank(w::baue);
        db.setzeHauptfaden(new Thread(() -> { }));
        Connection lesend = db.verbindung();
        Connection eigen = db.spielzeitverbindung();
        assertFalse(lesend == eigen);
        db.verwerfen();
        assertTrue(lesend.isClosed());
        assertFalse(eigen.isClosed());
        assertTrue(eigen == db.spielzeitverbindung(), "dieselbe bleibt stehen");
    }

    @Test
    @DisplayName("H49-D4 - scheitert das Zuruecksetzen, verwirft der Zug NUR seine eigene"
            + " Verbindung; der naechste Zug baut eine frische")
    void zuruecksetzenScheitert() throws SQLException {
        Werkstatt w = new Werkstatt();
        Datenbank db = mitOffenerTransaktion(w);
        w.zuruecksetzenWirft = true;
        MariaSpielzeit.nebenfaden(db).schreibeFort(einZug());
        assertTrue(w.zustand.get(1)[0], "c2 ist geschlossen");
        assertFalse(w.zustand.get(0)[0], "die gemeinsame steht");
        w.zuruecksetzenWirft = false;
        MariaSpielzeit.nebenfaden(db).schreibeFort(einZug());
        assertEquals(3, w.zustand.size(), "c3 ist die frische");
    }

    @Test
    @DisplayName("H49-D5 - nach close() baut niemand sie neu; der Zug wirft und schreibt nichts")
    void nachDemSchliessen() throws SQLException {
        Werkstatt w = new Werkstatt();
        Datenbank db = new Datenbank(w::baue);
        Connection eigen = db.spielzeitverbindung();
        db.close();
        assertTrue(eigen.isClosed());
        assertThrows(IllegalStateException.class, db::spielzeitverbindung);
        assertThrows(IllegalStateException.class,
                () -> MariaSpielzeit.nebenfaden(db).schreibeFort(einZug()));
        assertEquals(1, w.zustand.size());
    }

    @Test
    @DisplayName("H49-D6 - kommt keine Verbindung zustande, wirft der Zug OhneVerbindung:"
            + " beweisbar nichts geschrieben, die Liste darf zurueck")
    void ohneVerbindung() {
        Werkstatt w = new Werkstatt();
        w.aufbauWirft = true;
        Datenbank db = new Datenbank(w::baue);
        Spielzeitablage.OhneVerbindung f = assertThrows(Spielzeitablage.OhneVerbindung.class,
                () -> MariaSpielzeit.nebenfaden(db).schreibeFort(einZug()));
        assertTrue(f.getCause() instanceof SQLException, String.valueOf(f.getCause()));
        assertEquals(0, w.zustand.size(), "keine Verbindung, keine Anweisung");
    }

    @Test
    @DisplayName("H49-D7 - Gegenprobe: scheitert der Stapel oder der Commit, ist es NICHT"
            + " OhneVerbindung - unklar, nie wiederholt")
    void nachDemAufbauUnklar() {
        for (String fall : List.of("batch", "commit")) {
            Werkstatt w = new Werkstatt();
            w.batchWirft = fall.equals("batch");
            w.commitWirft = fall.equals("commit");
            Datenbank db = new Datenbank(w::baue);
            IllegalStateException f = assertThrows(IllegalStateException.class,
                    () -> MariaSpielzeit.nebenfaden(db).schreibeFort(einZug()));
            assertFalse(f instanceof Spielzeitablage.OhneVerbindung, fall);
            assertEquals(1, w.zustand.size(), fall + ": die Verbindung stand");
        }
    }
}
