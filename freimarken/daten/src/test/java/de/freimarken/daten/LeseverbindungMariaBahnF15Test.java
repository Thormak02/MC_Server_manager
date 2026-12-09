package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Strafart;
import de.freimarken.kern.Strafdauer;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die lesende Verbindung der Nebenfaeden gegen die ECHTE Datenbank (_test-Schema) [09.12.2026,
 * Bahn F15, Block 1a] - F13-1..5 liefen nur mit Attrappen. Ohne Zugangsdaten sichtbar
 * uebersprungen.
 *
 * <p>Je Probe eine EIGENE {@link Datenbank}: {@code close()} ist endgueltig, und der Hauptfaden
 * (der Probenfaden) wird je Instanz gesetzt. Hergestellt wird der Zustand, in dem der Riegel
 * greift: Der Hauptfaden haelt die gemeinsame Verbindung auf autoCommit=false mit einer
 * nicht festgeschriebenen Zeile (Muster MariaKasse). Ein Nebenfaden, der ueber die gemeinsame
 * laese, saehe diese Zeile - ueber die lesende sieht er sie erst nach dem commit.
 */
@DisplayName("Bahn F15: lesende Verbindung der Nebenfaeden in MariaDB")
class LeseverbindungMariaBahnF15Test {

    private static final UUID GEBANNT = new UUID(0L, 1501L);
    private static final UUID FREI = new UUID(0L, 1502L);
    private static final Instant JETZT = Instant.parse("2026-12-09T11:00:00.123Z");
    private static final Instant SPAETER = JETZT.plusSeconds(60L);
    private static final int WELLE = 20;

    private static String url;

    private Datenbank db;
    private Connection gehalten;

    @BeforeAll
    static void zugang() throws SQLException {
        url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        try (Datenbank schema = neu()) {
            schema.migriere();
        }
    }

    private static Datenbank neu() {
        return new Datenbank(url, System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
    }

    @BeforeEach
    void aufbauen() throws SQLException {
        db = neu();
        db.leereAlles();
        db.setzeHauptfaden(Thread.currentThread());
    }

    /**
     * Eine offene Transaktion mit Zeilensperren liesse das leereAlles der naechsten Probe bis
     * zum lock-wait-timeout haengen - darum hier zurueckrollen, bevor geschlossen wird.
     */
    @AfterEach
    void abbauen() {
        if (gehalten != null) {
            try {
                if (!gehalten.isClosed()) {
                    gehalten.rollback();
                    gehalten.setAutoCommit(true);
                }
            } catch (SQLException ignoriert) {
                // Sie ist ohnehin hin; close() raeumt den Rest.
            }
            gehalten = null;
        }
        if (db != null) {
            db.close();
            db = null;
        }
    }

    /** Hauptfaden: die gemeinsame Verbindung auf autoCommit=false, wie MariaKasse beim Login. */
    private Connection haltTransaktion() throws SQLException {
        gehalten = db.verbindung();
        gehalten.setAutoCommit(false);
        return gehalten;
    }

    private Optional<?> bann(MariaStrafen strafen, UUID wer) {
        return strafen.geltende(wer, Strafart.BANN, SPAETER);
    }

    private long verbindungsnummer() {
        return new Abfrage(db, "Probe").lies(z -> z.getLong(1), "SELECT CONNECTION_ID()")
                .getFirst();
    }

    private long bannzeilen() {
        return new Abfrage(db, "Probe").lies(z -> z.getLong(1),
                "SELECT COUNT(*) FROM strafen WHERE betroffener = ?", GEBANNT).getFirst();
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
        faden.join(20_000L);
        assertFalse(faden.isAlive(), "der Nebenfaden haengt");
        if (wurf.get() != null) {
            throw new AssertionError("Wurf im Nebenfaden", wurf.get());
        }
        return ergebnis.get();
    }

    @Test
    @DisplayName("F15-1 - Nebenfaden sieht die offene Zeile des Hauptfadens NICHT, nach dessen"
            + " commit schon; er liest ueber eine andere Verbindung")
    void siehtNurFestgeschriebenes() throws Exception {
        MariaStrafen strafen = new MariaStrafen(db);
        Connection c1 = haltTransaktion();
        long haupt = verbindungsnummer();
        strafen.lege(GEBANNT, Strafart.BANN, "Probe F15", null, JETZT, Strafdauer.UNBEGRENZT);
        // Gegenrichtung zuerst: die Zeile steht - in der Transaktion des Hauptfadens.
        assertTrue(bann(strafen, GEBANNT).isPresent(), "der Hauptfaden sieht seine Zeile");

        assertEquals(Optional.empty(), aufNebenfaden(() -> bann(strafen, GEBANNT)),
                "nicht festgeschrieben - der Nebenfaden darf sie nicht sehen");
        long neben = aufNebenfaden(this::verbindungsnummer);
        assertNotEquals(haupt, neben, "der Nebenfaden liest ueber eine eigene Verbindung");

        c1.commit();
        assertTrue(aufNebenfaden(() -> bann(strafen, GEBANNT)).isPresent(),
                "festgeschrieben - jetzt sieht er sie");
        assertEquals(neben, (long) aufNebenfaden(this::verbindungsnummer),
                "dieselbe lesende Verbindung");
        assertSame(c1, db.verbindung(), "der Hauptfaden hat weiter seine gemeinsame");
        assertFalse(c1.getAutoCommit(), "und deren Einstellung");
        assertEquals(haupt, verbindungsnummer());
    }

    @Test
    @DisplayName("F15-2 - Login-Welle: " + WELLE + " Runden, je drei Nebenfaeden gleichzeitig;"
            + " kein Wurf, richtige Antworten, alle auf derselben lesenden Verbindung")
    void loginWelle() throws Exception {
        MariaStrafen strafen = new MariaStrafen(db);
        strafen.lege(GEBANNT, Strafart.BANN, "Probe F15", null, JETZT, Strafdauer.UNBEGRENZT);
        // Der Hauptfaden haelt waehrenddessen seine Transaktion offen (ohne Zeile darin).
        haltTransaktion();
        long haupt = verbindungsnummer();

        int faeden = 3;
        List<Throwable> wuerfe = Collections.synchronizedList(new ArrayList<>());
        List<Long> nummern = Collections.synchronizedList(new ArrayList<>());
        List<String> antworten = Collections.synchronizedList(new ArrayList<>());
        for (int runde = 0; runde < WELLE; runde++) {
            CyclicBarrier start = new CyclicBarrier(faeden);
            List<Thread> welle = new ArrayList<>();
            for (int i = 0; i < faeden; i++) {
                UUID wer = i % 2 == 0 ? GEBANNT : FREI;
                Thread t = new Thread(() -> {
                    try {
                        start.await(10L, TimeUnit.SECONDS);
                        boolean gebannt = bann(strafen, wer).isPresent();
                        antworten.add(wer + "=" + gebannt);
                        nummern.add(verbindungsnummer());
                    } catch (Throwable fehler) {
                        wuerfe.add(fehler);
                    }
                }, "Probe-Anmeldung-" + runde + "-" + i);
                welle.add(t);
                t.start();
            }
            for (Thread t : welle) {
                t.join(20_000L);
                assertFalse(t.isAlive(), "ein Nebenfaden haengt: " + t.getName());
            }
        }
        if (!wuerfe.isEmpty()) {
            AssertionError sammel = new AssertionError(wuerfe.size() + " Wuerfe in der Welle");
            wuerfe.forEach(sammel::addSuppressed);
            throw sammel;
        }
        assertEquals(WELLE * faeden, antworten.size());
        long gebanntJa = antworten.stream().filter(a -> a.equals(GEBANNT + "=true")).count();
        long freiNein = antworten.stream().filter(a -> a.equals(FREI + "=false")).count();
        assertEquals(WELLE * 2L, gebanntJa, antworten.toString());
        assertEquals(WELLE * 1L, freiNein, antworten.toString());
        assertEquals(1L, nummern.stream().distinct().count(),
                "alle Nebenfaeden teilen EINE lesende Verbindung: " + nummern.stream()
                        .distinct().toList());
        assertNotEquals(haupt, (long) nummern.getFirst(), "und es ist nicht die gemeinsame");
        assertEquals(haupt, verbindungsnummer(), "der Hauptfaden blieb auf seiner");
    }

    @Test
    @DisplayName("F15-3 - verwerfen() auf dem Nebenfaden laesst die laufende Transaktion des"
            + " Hauptfadens heil: beide Zeilen kommen mit dem commit an")
    void verwerfenImNebenfadenLaesstHauptfadenHeil() throws Exception {
        MariaStrafen strafen = new MariaStrafen(db);
        Connection c1 = haltTransaktion();
        long haupt = verbindungsnummer();
        strafen.lege(GEBANNT, Strafart.BANN, "erste", null, JETZT, Strafdauer.UNBEGRENZT);
        long nebenVorher = aufNebenfaden(() -> {
            bann(strafen, GEBANNT);
            long nr = verbindungsnummer();
            db.verwerfen();
            return nr;
        });
        // Auf derselben Verbindung, in derselben Transaktion weiter.
        assertSame(c1, db.verbindung());
        assertFalse(c1.isClosed(), "die gemeinsame steht");
        assertEquals(haupt, verbindungsnummer(), "keine neue Verbindung im Hauptfaden");
        strafen.lege(GEBANNT, Strafart.BANN, "zweite", null, JETZT, Strafdauer.UNBEGRENZT);
        c1.commit();
        assertEquals(2L, bannzeilen(), "beide Zeilen der Transaktion sind festgeschrieben");

        // Die verworfene lesende wird beim naechsten Lesen neu gebaut und sieht beide.
        long nebenNachher = aufNebenfaden(this::verbindungsnummer);
        assertNotEquals(nebenVorher, nebenNachher, "die lesende ist neu gebaut");
        assertNotEquals(haupt, nebenNachher);
        assertEquals(2L, (long) aufNebenfaden(this::bannzeilen));
    }

    @Test
    @DisplayName("F15-4 - nach close() wirft das Lesen auf dem Nebenfaden (IllegalStateException"
            + " 'geschlossen'), statt eine neue Verbindung zu bauen")
    void nachCloseWirftLesen() throws Exception {
        MariaStrafen strafen = new MariaStrafen(db);
        strafen.lege(GEBANNT, Strafart.BANN, "Probe F15", null, JETZT, Strafdauer.UNBEGRENZT);
        // Gegenrichtung: vor close() liest der Nebenfaden.
        assertTrue(aufNebenfaden(() -> bann(strafen, GEBANNT)).isPresent());
        db.close();
        AtomicReference<Throwable> wurf = new AtomicReference<>();
        aufNebenfaden(() -> {
            try {
                bann(strafen, GEBANNT);
            } catch (Throwable fehler) {
                wurf.set(fehler);
            }
            return null;
        });
        Throwable w = wurf.get();
        assertTrue(w instanceof IllegalStateException, "Wurf erwartet, kam: " + w);
        assertTrue(w.getMessage().contains("geschlossen"), w.getMessage());
    }
}
