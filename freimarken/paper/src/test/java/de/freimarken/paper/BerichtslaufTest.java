package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.freimarken.kern.Berichtsablage;
import de.freimarken.kern.Berichtswerte;
import de.freimarken.kern.Kistenshop;
import de.freimarken.kern.Warenpreis;
import de.freimarken.kern.Warenprobe;
import de.freimarken.kern.Wirtschaftsgruppe;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Wirtschaftswoche;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Der Berichtslauf")
class BerichtslaufTest {

    private static final LocalDate SONNTAG = LocalDate.of(2026, 12, 13);

    /** In Berlin Montag 12:00 Uhr: Die Woche bis zum Sonntag ist vorbei. */
    private static final Instant MONTAG = Instant.parse("2026-12-14T11:00:00Z");

    /** Was geschrieben wird, steht als Text da; jede Methode laesst sich stoeren. */
    private static final class Ablage implements Berichtsablage {

        private final List<Zeile> buch = new ArrayList<>();
        private final List<String> geschrieben = new ArrayList<>();
        private Optional<Wirtschaftswoche> letzte = Optional.of(new Wirtschaftswoche(
                SONNTAG.minusDays(7), SONNTAG.minusDays(7), 100L, 1, 0L));
        private boolean stumm;

        private <T> T wenn(T antwort) {
            if (stumm) {
                throw new IllegalStateException("keine Verbindung");
            }
            return antwort;
        }

        @Override
        public Optional<Wirtschaftswoche> letzteWoche() {
            return wenn(letzte);
        }

        @Override
        public List<Zeile> buchungenNach(long id, int hoechstens) {
            return wenn(buch.stream().filter(zeile -> zeile.id() > id).toList());
        }

        @Override
        public long letzteBuchungBis(Instant grenze) {
            return wenn(0L);
        }

        @Override
        public long geldmengeNach(long id) {
            return wenn(1_700L);
        }

        @Override
        public int aktive(LocalDate von, LocalDate bis) {
            return wenn(3);
        }

        @Override
        public void schliesseAb(Wirtschaftswoche woche, Map<Wirtschaftsgruppe, Long> netto) {
            letzte = wenn(Optional.of(woche));
            geschrieben.add(woche.bis() + " " + netto);
        }

        @Override
        public void schreibePreise(LocalDate tag, List<Warenpreis> preise) {
            geschrieben.add(wenn(tag) + " " + preise);
        }
    }

    private final Ablage ablage = new Ablage();
    private final List<Kistenshop> shops = new ArrayList<>();
    private final List<String> protokoll = new ArrayList<>();
    private Instant jetzt = MONTAG;

    private final Berichtslauf lauf = lauf();

    private Berichtslauf lauf() {
        return new Berichtslauf(ablage, () -> shops, ware -> Optional.of(ware.inhalt()),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitBericht(
                        new Berichtswerte(4, Map.of("stone", "Stein")))),
                () -> jetzt, protokoll());
    }

    private Logger protokoll() {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                protokoll.add(satz.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return logger;
    }

    private void buche(int konto, String grund, long betrag) {
        ablage.buch.add(new Berichtsablage.Zeile(ablage.buch.size() + 1L, new UUID(0L, konto),
                MONTAG.minusSeconds(3L * 86_400L), grund, betrag));
    }

    private void biete(int haendler) {
        shops.add(new Kistenshop("altfurt", haendler, 1, 0, haendler, 0, 0,
                new UUID(0L, haendler), 1, 5L, 0L, new Warenprobe("Ware", "stone"), Set.of()));
    }

    @Test
    @DisplayName("Die Woche schliesst ab - aber erst mit der eingestellten Zahl von Konten")
    void woche() {
        for (int konto = 1; konto <= 3; konto++) {
            buche(konto, "beruf_verdienst", 400L);
        }
        lauf.imTakt();
        assertEquals(List.of("2026-12-14 []"), ablage.geschrieben);

        // Ein neuer Lauf liest die Woche von vorn.
        buche(4, "beruf_verdienst", 400L);
        lauf().imTakt();
        assertEquals("2026-12-13 {ARBEIT=1600}", ablage.geschrieben.get(1));
        assertEquals(List.of("Wirtschaftsbericht bis 2026-12-13: abgeschlossen."), protokoll);
    }

    @Test
    @DisplayName("Geld ohne Buchung und ein unbekannter Grund stehen im Protokoll")
    void auffaelliges() {
        for (int konto = 1; konto <= 4; konto++) {
            buche(konto, "beruf_verdienst", 300L);
        }
        buche(5, "gibt_es_noch_nicht", 0L);

        lauf.imTakt();

        assertEquals(List.of("Wirtschaftsbericht bis 2026-12-13: abgeschlossen.",
                "Wirtschaftsbericht bis 2026-12-13: 400 Mark ohne Buchung - jemand hat"
                        + " Kontostaende an der Kasse vorbei geaendert.",
                "Wirtschaftsbericht bis 2026-12-13: den Buchungsgrund \"gibt_es_noch_nicht\""
                        + " kennt dieses Plugin nicht."), protokoll);
    }

    @Test
    @DisplayName("Der Warenkorb kommt einmal am Tag, mit der eingestellten Zahl von Haendlern")
    void warenkorb() {
        for (int haendler = 1; haendler <= 4; haendler++) {
            biete(haendler);
        }
        lauf.imTakt();
        jetzt = MONTAG.plusSeconds(60L);
        lauf.imTakt();
        jetzt = MONTAG.plusSeconds(12L * 3_600L);
        shops.removeFirst();
        lauf.imTakt();

        assertEquals(List.of("2026-12-14 " + List.of(new Warenpreis("Stein", 500L, 4)),
                "2026-12-15 []"), ablage.geschrieben);
    }

    @Test
    @DisplayName("Schweigt die Datenbank, geht der Takt weiter und der naechste holt beides nach")
    void gestoert() {
        ablage.stumm = true;
        lauf.imTakt();
        assertEquals(List.of("Der Wirtschaftsbericht ging nicht: IllegalStateException",
                "Der Warenkorb ging nicht: IllegalStateException"), protokoll);

        ablage.stumm = false;
        lauf.imTakt();
        assertEquals(List.of("2026-12-14 []"), ablage.geschrieben);
    }
}
