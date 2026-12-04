package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchung;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Handelskasse;
import de.freimarken.kern.Handelskasse.Ergebnis;
import de.freimarken.kern.Handelskasse.Fall;
import de.freimarken.kern.Handelskasse.Weg;
import de.freimarken.kern.Zug;
import de.freimarken.kern.ZwischenspeicherGrundstuecke;
import de.freimarken.kern.ZwischenspeicherLager;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die echte Handelskasse im echten Zug gegen die echte Datenbank. */
@DisplayName("Handelskasse im Zug gegen MariaDB")
class HandelszugTest {

    private static final long START = 1_000L;
    private static final int PROZENT = 10;

    private static Datenbank datenbank;

    private final UUID anna = UUID.randomUUID();
    private final UUID bert = UUID.randomUUID();
    private final MariaKasse kasse = new MariaKasse(datenbank, START);
    private int uebergaben;

    @BeforeAll
    static void verbinden() throws SQLException {
        Assumptions.assumeFalse(System.getProperty("freimarken.db.url", "").isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(System.getProperty("freimarken.db.url"),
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
    void konten() throws SQLException {
        datenbank.leereAlles();
        kasse.eroeffne(anna);
        kasse.eroeffne(bert);
    }

    private static Datenbankzug zug(UnaryOperator<Connection> huelle) {
        return new Datenbankzug(datenbank, new ZwischenspeicherLager(new MariaLager(datenbank)),
                new ZwischenspeicherGrundstuecke(new MariaGrundstuecke(datenbank)), huelle);
    }

    private Handelskasse kasse(Zug zug, Optional<Fall> gemerkter) {
        return new Handelskasse(kasse, zug, Handelskasse.Merker.keiner(), gemerkter);
    }

    private Handelskasse.Ausgang handle(Handelskasse handelskasse) {
        return handelskasse.handle(anna, 500L, bert, 100L, PROZENT, () -> uebergaben++);
    }

    private List<Long> geld() {
        return List.of(kasse.guthaben(anna), kasse.guthaben(bert));
    }

    /** Wofuer gebucht wurde, in der Reihenfolge der Buchungen. */
    private List<Buchungsgrund> gruende(UUID spieler) {
        return kasse.verlauf(spieler, 50).stream()
                .sorted(Comparator.comparingLong(Buchung::id)).map(Buchung::grund).toList();
    }

    @Test
    @DisplayName("Beide zahlen: Jeder hat, was er bekam, weniger die Gebuehr - und sonst fehlt nichts")
    void beideZahlen() {
        assertEquals(Ergebnis.VOLLZOGEN,
                handle(kasse(zug(UnaryOperator.identity()), Optional.empty())).ergebnis());

        assertEquals(List.of(590L, 1_350L), geld());
        assertEquals(2L * START - 10L - 50L, geld().stream().mapToLong(Long::longValue).sum());
        assertEquals(1, uebergaben);
        for (UUID spieler : List.of(anna, bert)) {
            assertEquals(List.of(Buchungsgrund.EROEFFNUNG, Buchungsgrund.HANDEL_GEZAHLT,
                    Buchungsgrund.HANDEL_ERHALTEN, Buchungsgrund.HANDEL_GEBUEHR),
                    gruende(spieler));
        }
    }

    @Test
    @DisplayName("Ein gemerkter Fall wird auch hinter Hunderten spaeterer Buchungen gefunden")
    void vieleBuchungen() {
        Zug zug = zug(UnaryOperator.identity());
        long vorher = kasse.verlauf(anna, 1).getFirst().id();
        handle(kasse(zug, Optional.empty()));
        for (int i = 0; i < 210; i++) {
            kasse.abbuchen(anna, 1L, Buchungsgrund.SHOP_GEKAUFT);
        }

        assertTrue(kasse(zug, Optional.of(new Fall(Handelskasse.Sorte.HANDEL, List.of(new Weg(anna, bert, 500L, 50L),
                new Weg(bert, anna, 100L, 10L)), vorher))).klaere());
        assertEquals(List.of(START - 210L, START), geld());
    }

    /**
     * Der erste Zug ist ungewiss, waehrend sein Ende auf dem Server noch aussteht. Alle
     * weiteren sind gewoehnlich.
     */
    private static final class Unterwegs implements Zug {

        private final long verzug;
        private final boolean kommtAn;
        private final AtomicBoolean beendet = new AtomicBoolean();
        private Thread server;

        private Unterwegs(long verzug, boolean kommtAn) {
            this.verzug = verzug;
            this.kommtAn = kommtAn;
        }

        @Override
        public <T> T fuehreAus(Supplier<T> tat) {
            if (server != null) {
                return zug(UnaryOperator.identity()).fuehreAus(tat);
            }
            CountDownLatch geschrieben = new CountDownLatch(1);
            // Auf einem eigenen Faden: Der Zug haelt seine Verbindung, bis er zurueckkehrt.
            server = new Thread(() -> zug(echte -> haengt(echte, geschrieben)).fuehreAus(tat));
            server.start();
            try {
                assertTrue(geschrieben.await(20L, TimeUnit.SECONDS), "der Zug schrieb nichts");
                if (verzug == 0L) {
                    server.join();
                }
            } catch (InterruptedException fehler) {
                throw new IllegalStateException(fehler);
            }
            throw new Ungewiss(new SQLException("die Antwort kam nicht an"));
        }

        private Connection haengt(Connection echte, CountDownLatch geschrieben) {
            return (Connection) Proxy.newProxyInstance(HandelszugTest.class.getClassLoader(),
                    new Class<?>[] {Connection.class}, (sicht, methode, werte) -> {
                        if (!methode.getName().equals("commit")) {
                            return methode.invoke(echte, werte);
                        }
                        geschrieben.countDown();
                        Thread.sleep(verzug);
                        beendet.set(true);
                        if (kommtAn) {
                            echte.commit();
                        } else {
                            echte.rollback();
                        }
                        return null;
                    });
        }
    }

    @Test
    @DisplayName("Ist das Festschreiben noch unterwegs, wartet die Nachfrage darauf - und zahlt genau einmal zurueck")
    void ungewissUndNochUnterwegs() throws Exception {
        for (boolean kommtAn : List.of(true, false)) {
            for (long verzug : List.of(700L, 0L)) {
                String wo = verzug + " ms, " + (kommtAn ? "kommt an" : "verfaellt");
                konten();
                Unterwegs zug = new Unterwegs(verzug, kommtAn);
                Handelskasse handelskasse = kasse(zug, Optional.empty());

                assertEquals(Ergebnis.GESTOERT, handle(handelskasse).ergebnis(), wo);

                assertTrue(zug.beendet.get(), "gewartet: " + wo);
                zug.server.join();
                assertTrue(handelskasse.klaere(), wo);
                assertEquals(List.of(START, START), geld(), wo);
                assertEquals(0, uebergaben, wo);
                for (UUID spieler : List.of(anna, bert)) {
                    assertEquals(kommtAn
                            ? List.of(Buchungsgrund.EROEFFNUNG, Buchungsgrund.HANDEL_GEZAHLT,
                                    Buchungsgrund.HANDEL_ERHALTEN, Buchungsgrund.HANDEL_GEBUEHR,
                                    Buchungsgrund.HANDEL_ZURUECK, Buchungsgrund.HANDEL_ERSTATTET)
                            : List.of(Buchungsgrund.EROEFFNUNG), gruende(spieler), wo);
                }
            }
        }
    }
}
