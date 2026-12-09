package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Strafart;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Nebenfaeden lesen ueber ihre eigene Verbindung [09.12.2026, Bahn F13, Pruefer 11 Befund 1
 * und 3] - OHNE Datenbank, jede Verbindung eine Attrappe, die jeden Aufruf VOR dem Ausfuehren
 * mitschreibt (Muster F12-1).
 *
 * <p>Der Zustand, in dem der Riegel greift, wird hergestellt: Der Hauptfaden (der Probenfaden)
 * haelt die gemeinsame Verbindung c1 auf autoCommit=false, BEVOR ein Nebenfaden liest. Gelesen
 * wird ueber MariaStrafen.geltende - den Weg der Strafwache bei Anmeldung und Chat. Ein Wurf
 * oder eine Zusage im Nebenfaden laesst JUnit nicht scheitern; darum kommen Ergebnis und Wurf
 * heraus und werden im Probenfaden geprueft.
 */
@DisplayName("Bahn F13: Nebenfaeden lesen ueber die lesende Verbindung, nie ueber die gemeinsame")
class NebenfadenLeseBahnF13Test {

    private static final UUID WER = UUID.fromString("00000000-0000-0000-0000-000000000013");
    private static final Instant JETZT = Instant.parse("2026-12-09T10:00:00Z");

    /** Baut Attrappen c1, c2, ... und schreibt jeden Aufruf mit ("c2.setAutoCommit(true)"). */
    private static final class Werkstatt {
        final List<String> mitschrift = Collections.synchronizedList(new ArrayList<>());
        final List<Zustand> gebaut = Collections.synchronizedList(new ArrayList<>());

        static final class Zustand {
            final String name;
            volatile boolean zu;
            volatile boolean automatisch = true;

            Zustand(String name) {
                this.name = name;
            }
        }

        Connection baue() {
            Zustand z = new Zustand("c" + (gebaut.size() + 1));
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

    /** Hauptfaden = Probenfaden; c1 steht und haelt eine Transaktion. */
    private static Datenbank mitOffenerTransaktion(Werkstatt w) throws SQLException {
        Datenbank db = new Datenbank(w::baue);
        db.setzeHauptfaden(Thread.currentThread());
        Connection gemeinsam = db.verbindung();
        assertEquals("c1", gemeinsam.toString());
        gemeinsam.setAutoCommit(false);
        w.mitschrift.clear();
        return db;
    }

    /** Laesst {@code tat} auf einem eigenen Faden laufen; Ergebnis und Wurf kommen heraus. */
    private static <T> T aufNebenfaden(Callable<T> tat) throws InterruptedException {
        AtomicReference<T> ergebnis = new AtomicReference<>();
        AtomicReference<Throwable> wurf = new AtomicReference<>();
        Thread faden = new Thread(() -> {
            try {
                ergebnis.set(tat.call());
            } catch (Throwable fehler) {
                wurf.set(fehler);
            }
        }, "Probe-Nebenfaden");
        faden.start();
        faden.join(10_000L);
        assertFalse(faden.isAlive(), "der Nebenfaden haengt");
        if (wurf.get() != null) {
            throw new AssertionError("Wurf im Nebenfaden", wurf.get());
        }
        return ergebnis.get();
    }

    private static Optional<?> bannAbfrage(MariaStrafen ablage) {
        return ablage.geltende(WER, Strafart.BANN, JETZT);
    }

    @Test
    @DisplayName("F13-1 - die Strafwachen-Abfrage auf einem Nebenfaden geht ueber c2, c1 mit"
            + " seiner offenen Transaktion bekommt keinen einzigen Aufruf")
    void nebenfadenLiestNichtInDerFremdenTransaktion() throws Exception {
        Werkstatt w = new Werkstatt();
        Datenbank db = mitOffenerTransaktion(w);
        MariaStrafen ablage = new MariaStrafen(db);
        assertEquals(Optional.empty(), aufNebenfaden(() -> bannAbfrage(ablage)));
        assertEquals(List.of(), w.von("c1"), "die gemeinsame wird nicht einmal gefragt");
        List<String> c2 = w.von("c2");
        assertTrue(c2.contains("c2.setAutoCommit(true)"), c2.toString());
        assertTrue(c2.contains("c2.anweisung.executeQuery"), c2.toString());
        assertFalse(c2.contains("c2.setAutoCommit(false)"), c2.toString());
        assertEquals(2, w.gebaut.size(), "genau zwei Verbindungen");
        // Der Hauptfaden hat weiter seine c1, mitsamt der Transaktion.
        assertEquals("c1", db.verbindung().toString());
        assertFalse(w.gebaut.get(0).automatisch);
    }

    @Test
    @DisplayName("F13-2 - ist c1 unbrauchbar, schliesst ein Nebenfaden sie NICHT und baut sie"
            + " nicht neu; das bleibt dem Hauptfaden")
    void nebenfadenSchliesstDieGemeinsameNie() throws Exception {
        Werkstatt w = new Werkstatt();
        Datenbank db = mitOffenerTransaktion(w);
        // Der Zustand, in dem der alte Weg geschlossen und neu gebaut haette.
        w.gebaut.get(0).zu = true;
        MariaStrafen ablage = new MariaStrafen(db);
        aufNebenfaden(() -> bannAbfrage(ablage));
        aufNebenfaden(() -> bannAbfrage(ablage));
        assertEquals(List.of(), w.von("c1"), "kein isClosed, kein close auf c1");
        assertEquals(2, w.gebaut.size(), "zweimal gelesen, eine lesende Verbindung");
        assertEquals(2, w.von("c2").stream()
                .filter(z -> z.equals("c2.anweisung.executeQuery")).count());
    }

    @Test
    @DisplayName("F13-3 - verwerfen() auf einem Nebenfaden schliesst nur die lesende; die"
            + " gemeinsame des Hauptfadens bleibt stehen")
    void verwerfenImNebenfaden() throws Exception {
        Werkstatt w = new Werkstatt();
        Datenbank db = mitOffenerTransaktion(w);
        MariaStrafen ablage = new MariaStrafen(db);
        aufNebenfaden(() -> {
            bannAbfrage(ablage);
            db.verwerfen();
            return null;
        });
        assertEquals(List.of(), w.von("c1"));
        assertTrue(w.gebaut.get(1).zu, "die lesende ist verworfen");
        assertFalse(w.gebaut.get(0).zu, "die gemeinsame steht");
        // Gegenrichtung im Hauptfaden: verwerfen trifft dort die gemeinsame.
        db.verwerfen();
        assertTrue(w.gebaut.get(0).zu);
    }

    @Test
    @DisplayName("F13-4 - Gegenrichtung: im Hauptfaden und ohne gesetzten Hauptfaden liest"
            + " die Abfrage ueber die gemeinsame, ohne zweite Verbindung")
    void hauptfadenUndOhneHauptfaden() throws Exception {
        Werkstatt w = new Werkstatt();
        Datenbank mit = new Datenbank(w::baue);
        mit.setzeHauptfaden(Thread.currentThread());
        bannAbfrage(new MariaStrafen(mit));
        assertEquals(1, w.gebaut.size());
        assertTrue(w.von("c1").contains("c1.anweisung.executeQuery"));

        Werkstatt v = new Werkstatt();
        Datenbank ohne = new Datenbank(v::baue);
        aufNebenfaden(() -> bannAbfrage(new MariaStrafen(ohne)));
        assertEquals(1, v.gebaut.size(), "ohne Hauptfaden wie bisher");
        assertTrue(v.von("c1").contains("c1.anweisung.executeQuery"));
        assertThrows(IllegalArgumentException.class, () -> ohne.setzeHauptfaden(null));
    }

    @Test
    @DisplayName("F13-5 - nach close() baut weder die lesende noch die Schreibverbindung neu"
            + " auf: ein Wurf, keine neue Verbindung")
    void nachCloseKeinNeubau() throws Exception {
        Werkstatt w = new Werkstatt();
        Datenbank db = mitOffenerTransaktion(w);
        MariaStrafen ablage = new MariaStrafen(db);
        aufNebenfaden(() -> bannAbfrage(ablage));
        Connection schreiben = db.schreibverbindung();
        assertEquals("c3", schreiben.toString());
        db.close();
        assertTrue(w.gebaut.get(0).zu && w.gebaut.get(1).zu && w.gebaut.get(2).zu,
                "close() schliesst alle drei");
        IllegalStateException lesend = assertThrows(IllegalStateException.class,
                db::leseverbindung);
        assertTrue(lesend.getMessage().contains("geschlossen"), lesend.getMessage());
        assertThrows(IllegalStateException.class, db::schreibverbindung);
        // Der Weg der Strafwache: der Wurf kommt heraus (die Wache laesst dann herein).
        AssertionError imFaden = assertThrows(AssertionError.class,
                () -> aufNebenfaden(() -> bannAbfrage(ablage)));
        assertSame(IllegalStateException.class, imFaden.getCause().getClass());
        assertEquals(3, w.gebaut.size(), "nichts neu gebaut");
    }
}
