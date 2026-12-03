package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Handelskasse;
import de.freimarken.kern.Handelskasse.Ergebnis;
import de.freimarken.kern.Kassenattrappe;
import de.freimarken.kern.Zug;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Ein ungewisser Handel wird geklaert")
class HandelsklaerungTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID BEN = new UUID(0L, 2L);

    private final List<LogRecord> protokoll = new ArrayList<>();
    private boolean stumm;
    private final Kassenattrappe kasse = new Kassenattrappe(1_000L) {
        @Override
        public boolean eroeffne(UUID spieler) {
            if (stumm) {
                throw new IllegalStateException("keine Verbindung");
            }
            return super.eroeffne(spieler);
        }
    };
    private boolean reisst;
    private final Zug zug = new Zug() {
        @Override
        public <T> T fuehreAus(Supplier<T> tat) {
            T ergebnis = tat.get();
            if (reisst) {
                reisst = false;
                stumm = true;
                throw new Ungewiss(new IllegalStateException("Verbindung weg"));
            }
            return ergebnis;
        }
    };
    private Handelskasse handelskasse;
    private Handelsklaerung klaerung;

    @BeforeEach
    void aufbau() {
        ungewiss(true);
    }

    private void ungewiss(boolean merkt) {
        stumm = false;
        kasse.eroeffne(ANNA);
        kasse.eroeffne(BEN);
        starte(merkt, Optional.empty());
        reisst = true;
        assertEquals(Ergebnis.UNGEWISS,
                handelskasse.handle(ANNA, 500L, BEN, 20L, 10, () -> { }).ergebnis());
        klaerung.sieheNach();
    }

    private void starte(boolean merkt, Optional<Handelskasse.Fall> gemerkter) {
        handelskasse = new Handelskasse(kasse, zug, Handelsprobe.merker(merkt), gemerkter);
        klaerung = new Handelsklaerung(handelskasse, wer -> wer.equals(ANNA) ? "Anna" : "Ben",
                String::valueOf, Handelsprobe.schreibtIn(protokoll));
    }

    private void eineZeile(Level stufe, String anfang) {
        assertEquals(1, protokoll.size());
        String zeile = protokoll.getFirst().getMessage();
        assertEquals(stufe, protokoll.getFirst().getLevel());
        assertTrue(zeile.startsWith(anfang), zeile);
        assertTrue(zeile.contains("Anna (" + ANNA + ") an Ben (" + BEN + ") 500; Ben (" + BEN
                + ") an Anna (" + ANNA + ") 20"), zeile);
    }

    @Test
    @DisplayName("Der Takt zahlt zurueck, sobald die Datenbank antwortet, und sagt es EINMAL")
    void imTakt() {
        klaerung.imTakt();
        assertEquals(List.of(), protokoll);

        stumm = false;
        klaerung.imTakt();
        klaerung.imTakt();
        assertEquals(List.of(1_000L, 1_000L),
                List.of(kasse.guthaben(ANNA), kasse.guthaben(BEN)));
        eineZeile(Level.INFO, "Der ungewisse Handel ist geklaert");
    }

    @Test
    @DisplayName("Klaert ihn ein anderer Handel, steht es auch da")
    void durchEinenHandel() {
        stumm = false;
        handelskasse.handle(ANNA, 0L, BEN, 5L, 10, () -> { });
        klaerung.sieheNach();

        eineZeile(Level.INFO, "Der ungewisse Handel ist geklaert");
    }

    @Test
    @DisplayName("Nach einem Neustart geht es weiter, und auch das steht da")
    void nachNeustart() {
        starte(true, handelskasse.offen());
        stumm = false;
        klaerung.imTakt();

        assertEquals(1_000L, kasse.guthaben(ANNA));
        eineZeile(Level.INFO, "Der ungewisse Handel ist geklaert");
    }

    @Test
    @DisplayName("Wer das Geld schon ausgegeben hat, steht mit Kennung und Fehlbetrag da - EINMAL")
    void fehlbetrag() {
        kasse.abbuchen(BEN, kasse.guthaben(BEN) - 50L, Buchungsgrund.SHOP_GEKAUFT);
        stumm = false;
        klaerung.imTakt();
        klaerung.imTakt();

        assertEquals(2, protokoll.size());
        assertEquals(Level.WARNING, protokoll.getLast().getLevel());
        String zeile = protokoll.getLast().getMessage();
        assertTrue(zeile.startsWith("Ben (" + BEN + ")") && zeile.endsWith(": 400"), zeile);
    }

    @Test
    @DisplayName("Beim Abschalten: zahlt zurueck, klaert es nach dem Start - oder nennt die Grenze und wer zuerst was abgibt")
    void beimAbschalten() {
        klaerung.beende();
        eineZeile(Level.WARNING, "Ein ungewisser Handel wird nach dem naechsten Start geklaert");

        protokoll.clear();
        ungewiss(false);
        long vorher = handelskasse.offen().orElseThrow().vorher();
        klaerung.beende();
        eineZeile(Level.SEVERE, "EIN HANDEL IST NICHT GEKLAERT");
        String zeile = protokoll.getFirst().getMessage();
        for (String teil : List.of("Steht bei Anna (" + ANNA + ") eine Zeile handel_gezahlt mit id"
                        + " ueber " + vorher + " und keine handel_erstattet mit id ueber " + vorher,
                "ERST bei Ben (" + BEN + ") 450 abziehen, dann Anna (" + ANNA
                        + ") 500 gutschreiben",
                "ERST bei Anna (" + ANNA + ") 18 abziehen, dann Ben (" + BEN
                        + ") 20 gutschreiben")) {
            assertTrue(zeile.contains(teil), zeile);
        }

        protokoll.clear();
        stumm = false;
        klaerung.beende();
        assertEquals(518L, kasse.guthaben(ANNA), "der erste Handel ist noch offen");
        eineZeile(Level.INFO, "Der ungewisse Handel ist geklaert");
    }
}
