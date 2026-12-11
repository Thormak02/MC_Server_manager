package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Rueckbaueintrag;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die eigene Verbindung des Journal-Schreibfadens [09.12.2026, Bahn F12, last-0] - OHNE
 * Datenbank: Jede Verbindung ist eine Attrappe ({@link Proxy}), die jeden Aufruf VOR dem
 * Ausfuehren mitschreibt (auch ein werfender Aufruf steht so in der Mitschrift).
 *
 * <p>Der Zustand, in dem der Riegel greift, wird hergestellt: Die gemeinsame Verbindung
 * steht schon und ist auf autoCommit=false (der Hauptfaden haelt eine Transaktion), bevor
 * gemerkt wird.
 */
@DisplayName("Bahn F12: das Rueckbau-Journal schreibt nur ueber seine eigene Verbindung")
class RueckbauSchreibquelleBahnF12Test {

    private static final Haus.Punkt ORT = new Haus.Punkt(3, -60, 7);
    private static final Rueckbaueintrag ZEILE = new Rueckbaueintrag("anker", ORT,
            "minecraft:air", Instant.parse("2026-12-09T10:00:00Z"),
            UUID.fromString("00000000-0000-0000-0000-000000000029"));

    /** Baut Attrappen c1, c2, ... und schreibt jeden Aufruf mit ("c2.setAutoCommit(true)"). */
    private static final class Werkstatt {
        final List<String> mitschrift = Collections.synchronizedList(new ArrayList<>());
        final List<Zustand> gebaut = new ArrayList<>();
        /** Wirft die NAECHSTE gebaute Verbindung bei prepareStatement? */
        SQLException wirftBeimNaechsten;

        static final class Zustand {
            final String name;
            boolean zu;
            boolean automatisch = true;
            SQLException wirft;

            Zustand(String name) {
                this.name = name;
            }
        }

        Connection baue() {
            Zustand z = new Zustand("c" + (gebaut.size() + 1));
            z.wirft = wirftBeimNaechsten;
            gebaut.add(z);
            return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[] {Connection.class}, (selbst, methode, args) -> {
                        String m = methode.getName();
                        switch (m) {
                            case "toString":
                                return z.name;
                            case "hashCode":
                                return System.identityHashCode(selbst);
                            case "equals":
                                return selbst == args[0];
                            default:
                                break;
                        }
                        mitschrift.add(z.name + "." + m
                                + (args == null ? "()" : "(" + args[0] + ")"));
                        switch (m) {
                            case "isClosed":
                                return z.zu;
                            case "close":
                                z.zu = true;
                                return null;
                            case "isValid":
                                return !z.zu;
                            case "getAutoCommit":
                                return z.automatisch;
                            case "setAutoCommit":
                                z.automatisch = (Boolean) args[0];
                                return null;
                            case "prepareStatement":
                                if (z.wirft != null) {
                                    throw z.wirft;
                                }
                                return anweisung(z.name);
                            default:
                                return null;
                        }
                    });
        }

        private PreparedStatement anweisung(String verbindung) {
            return (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[] {PreparedStatement.class}, (selbst, methode, args) -> {
                        String m = methode.getName();
                        if (m.equals("executeUpdate") || m.equals("executeQuery")) {
                            mitschrift.add(verbindung + ".anweisung." + m);
                        }
                        switch (m) {
                            case "executeUpdate":
                                return 1;
                            case "executeQuery":
                                return leer();
                            case "hashCode":
                                return System.identityHashCode(selbst);
                            case "equals":
                                return selbst == args[0];
                            case "toString":
                                return verbindung + ".anweisung";
                            default:
                                return null;
                        }
                    });
        }

        private static ResultSet leer() {
            return (ResultSet) Proxy.newProxyInstance(Werkstatt.class.getClassLoader(),
                    new Class<?>[] {ResultSet.class}, (selbst, methode, args) ->
                            methode.getName().equals("next") ? Boolean.FALSE : null);
        }

        List<String> von(String verbindung) {
            synchronized (mitschrift) {
                return mitschrift.stream().filter(z -> z.startsWith(verbindung + "."))
                        .toList();
            }
        }
    }

    /** Die gemeinsame steht (c1) und haelt eine Transaktion - erst dann wird gemerkt. */
    private static Datenbank mitOffenerTransaktion(Werkstatt w) throws SQLException {
        Datenbank db = new Datenbank(w::baue);
        Connection gemeinsam = db.verbindung();
        assertEquals("c1", gemeinsam.toString());
        gemeinsam.setAutoCommit(false);
        w.mitschrift.clear();
        return db;
    }

    @Test
    @DisplayName("F12-1 - merke und vergiss gehen NUR ueber die Schreibverbindung, nie ueber"
            + " die gemeinsame mit ihrer offenen Transaktion; dort nie autoCommit=false")
    void nurUeberDieSchreibverbindung() throws SQLException {
        Werkstatt w = new Werkstatt();
        Datenbank db = mitOffenerTransaktion(w);
        MariaRueckbau ablage = new MariaRueckbau(db);
        assertTrue(ablage.merke(ZEILE));
        assertTrue(ablage.vergiss("anker", ORT));
        assertEquals(List.of(), w.von("c1"), "die gemeinsame wird nicht einmal gefragt");
        // Die Pruefaufrufe (isClosed, getAutoCommit, isValid je nach Uhr) zaehlen nicht mit.
        List<String> c2 = w.von("c2").stream().filter(z -> !z.startsWith("c2.isClosed")
                && !z.startsWith("c2.getAutoCommit") && !z.startsWith("c2.isValid")).toList();
        assertEquals(List.of("c2.setAutoCommit(true)",
                "c2.prepareStatement(INSERT INTO haus_rueckbau (haus, x, y, z, ursprung,"
                        + " gemerkt_am, mieter) VALUES (?, ?, ?, ?, ?, ?, ?))",
                "c2.anweisung.executeUpdate",
                "c2.prepareStatement(DELETE FROM haus_rueckbau WHERE haus = ? AND x = ? AND"
                        + " y = ? AND z = ?)",
                "c2.anweisung.executeUpdate"), c2, "beides auf c2, in dieser Folge");
        assertFalse(w.von("c2").contains("c2.setAutoCommit(false)"));
        assertEquals(2, w.gebaut.size(), "genau zwei Verbindungen");
    }

    @Test
    @DisplayName("F12-2 - Gegenrichtung: alle() und vonHaus lesen weiter ueber die gemeinsame")
    void lesenUeberDieGemeinsame() throws SQLException {
        Werkstatt w = new Werkstatt();
        Datenbank db = new Datenbank(w::baue);
        MariaRueckbau ablage = new MariaRueckbau(db);
        assertEquals(List.of(), ablage.alle());
        assertEquals(List.of(), ablage.vonHaus("anker"));
        assertEquals(1, w.gebaut.size(), "keine zweite Verbindung fuers Lesen");
        assertTrue(w.von("c1").contains("c1.anweisung.executeQuery"));
    }

    @Test
    @DisplayName("F12-3 - ein Wurf der Schreibverbindung kommt als IllegalStateException mit"
            + " Ursache heraus, nicht still als false")
    void wurfNichtStill() throws SQLException {
        Werkstatt w = new Werkstatt();
        Datenbank db = mitOffenerTransaktion(w);
        SQLException netz = new SQLException("Netz ist weg", "08S01");
        w.wirftBeimNaechsten = netz;
        MariaRueckbau ablage = new MariaRueckbau(db);
        IllegalStateException beimMerken = assertThrows(IllegalStateException.class,
                () -> ablage.merke(ZEILE));
        assertSame(netz, beimMerken.getCause());
        IllegalStateException beimVergessen = assertThrows(IllegalStateException.class,
                () -> ablage.vergiss("anker", ORT));
        assertSame(netz, beimVergessen.getCause());
        // Mitgeschrieben VOR dem Wurf: Die Anfrage ging an c2, nicht an c1.
        assertEquals(2, w.von("c2").stream().filter(z -> z.startsWith("c2.prepareStatement"))
                .count());
        assertEquals(List.of(), w.von("c1"));
    }

    @Test
    @DisplayName("F12-4 - verwerfen() im Hauptfaden laesst die Schreibverbindung stehen;"
            + " eine geschlossene wird neu gebaut; close() schliesst beide"
            + " und danach baut sie nichts mehr [F13]")
    void eigenerLebenslauf() throws SQLException {
        Werkstatt w = new Werkstatt();
        Datenbank db = mitOffenerTransaktion(w);
        MariaRueckbau ablage = new MariaRueckbau(db);
        assertTrue(ablage.merke(ZEILE));
        db.verwerfen();
        assertTrue(w.gebaut.get(0).zu, "die gemeinsame ist verworfen");
        assertFalse(w.gebaut.get(1).zu, "die Schreibverbindung steht noch");
        assertFalse(w.von("c2").contains("c2.close()"));
        // Geschlossen (MariaDB nach Stunden Leerlauf) -> die naechste Zeile auf c3.
        w.gebaut.get(1).zu = true;
        assertTrue(ablage.merke(ZEILE));
        assertEquals(3, w.gebaut.size());
        assertTrue(w.von("c3").contains("c3.setAutoCommit(true)"));
        assertTrue(w.von("c3").contains("c3.anweisung.executeUpdate"));
        // Doch auf autoCommit=false gestellt -> nicht weiterbenutzt, sondern geschlossen.
        w.gebaut.get(2).automatisch = false;
        assertTrue(ablage.merke(ZEILE));
        assertTrue(w.gebaut.get(2).zu);
        assertEquals(4, w.gebaut.size());
        db.close();
        assertTrue(w.gebaut.get(3).zu, "close() schliesst auch die Schreibverbindung");
        // [F13, Pruefer 11 Befund 3] Ein ueberfaelliger Schreibfaden nach close(): ein Wurf,
        // keine neue Verbindung, die bis zum Prozessende leckt.
        assertThrows(IllegalStateException.class, db::schreibverbindung);
        assertThrows(IllegalStateException.class, () -> ablage.merke(ZEILE));
        assertEquals(4, w.gebaut.size(), "nach close() nichts neu gebaut");
    }

    @Test
    @DisplayName("F12-5 - in einem Zug wirft die Schreibverbindung, statt dessen Verbindung"
            + " oder die gemeinsame zu liefern")
    void nieImZug() throws SQLException {
        Werkstatt w = new Werkstatt();
        Datenbank db = new Datenbank(w::baue);
        try (Datenbank.Zugverbindung zug = db.beginneZug()) {
            assertNotNull(zug, "der Zug laeuft");
            IllegalStateException wurf = assertThrows(IllegalStateException.class,
                    db::schreibverbindung);
            assertTrue(wurf.getMessage().contains("Zug"), wurf.getMessage());
        }
        assertEquals(1, w.gebaut.size(), "nur die Zugverbindung");
        Connection danach = db.schreibverbindung();
        assertEquals("c2", danach.toString(), "ausserhalb des Zuges geht es");
    }
}
