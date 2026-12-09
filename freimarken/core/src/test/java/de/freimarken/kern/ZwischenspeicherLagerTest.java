package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * Der Zwischenspeicher muss zwei Dinge zugleich sein: schnell und ehrlich.
 *
 * <p>Deshalb wird er hier gegen denselben Vertrag geprueft wie jedes andere Lager - und
 * zusaetzlich daraufhin, dass er nach einer Aenderung nichts Altes mehr ausliefert.
 */
class ZwischenspeicherLagerTest {

    /** Eine Uhr, die nur weitergeht, wenn der Test es sagt. */
    private static final class StellUhr extends Clock {
        private Instant jetzt = Instant.parse("2026-10-31T12:00:00Z");

        void weiter(Duration wie) {
            jetzt = jetzt.plus(wie);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return jetzt;
        }
    }

    /** Ein Lager, das mitzaehlt, wie oft wirklich nachgesehen wurde. */
    private static final class ZaehlLager implements BesitzLager {
        private final BesitzLager echt = new SpeicherLager();
        final AtomicInteger abfragen = new AtomicInteger();

        // Zwei Wege, die diese Attrappe nicht verbiegt: Sie prueft die Zahl der Abfragen, und eine
        // Freistadt kommt darin nicht vor. Durchgereicht und nicht geworfen, damit die
        // Attrappe nur das aendert, wofuer sie gebaut ist.
        @Override
        public Parzelle freistadtAnlegen(String welt, int feldX, int feldZ,
                                         UUID eigentuemer, long preis, String name) {
            return echt.freistadtAnlegen(welt, feldX, feldZ, eigentuemer, preis, name);
        }

        @Override
        public Parzelle werderAnlegen(String welt, int feldX, int feldZ,
                                      UUID eigentuemer, long preis) {
            return echt.werderAnlegen(welt, feldX, feldZ, eigentuemer, preis);
        }

        @Override
        public List<Parzelle> besitzIn(String welt, Art art) {
            return echt.besitzIn(welt, art);
        }

        @Override
        public Parzelle wolkeAnlegen(String welt, int feldX, int feldZ,
                                     UUID eigentuemer, long preis) {
            return echt.wolkeAnlegen(welt, feldX, feldZ, eigentuemer, preis);
        }

        @Override
        public Optional<Parzelle> finde(String welt, int x, int z) {
            abfragen.incrementAndGet();
            return echt.finde(welt, x, z);
        }

        @Override
        public List<Parzelle> vonSpieler(String welt, UUID spieler) {
            return echt.vonSpieler(welt, spieler);
        }

        @Override
        public int anzahlVon(String welt, UUID spieler) {
            return echt.anzahlVon(welt, spieler);
        }

        @Override
        public Parzelle anlegen(String welt, int x, int z, UUID eigentuemer, long preis) {
            return echt.anlegen(welt, x, z, eigentuemer, preis);
        }

        @Override
        public void eigentuemerSetzen(long id, UUID neuerEigentuemer) {
            echt.eigentuemerSetzen(id, neuerEigentuemer);
        }

        @Override
        public void mitbauerSetzen(long id, Set<UUID> mitbauer) {
            echt.mitbauerSetzen(id, mitbauer);
        }

        // Zwei Wege, die diese Attrappe nicht verbiegt - durchgereicht wie alles, was
        // sie nicht prueft.
        @Override
        public void buergerrechteSetzen(long id, Set<Tat> rechte) {
            echt.buergerrechteSetzen(id, rechte);
        }

        @Override
        public boolean umbenennen(long id, String alt, String neu) {
            return echt.umbenennen(id, alt, neu);
        }

        @Override
        public void regelnSetzen(long id, String regeln) {
            echt.regelnSetzen(id, regeln);
        }

        @Override
        public void besuchSetzen(long id, java.time.LocalDate tag) {
            echt.besuchSetzen(id, tag);
        }
        @Override
        public void zustandSetzen(long id, de.freimarken.kern.Zustand zustand) {
            echt.zustandSetzen(id, zustand);
        }

        @Override
        public boolean entfernen(long id) {
            return echt.entfernen(id);
        }

        @Override
        public List<Parzelle> kinderVon(long gruppeId) {
            return echt.kinderVon(gruppeId);
        }

        @Override
        public long gruppeSetzen(long gruppeId, String welt, UUID eigentuemer,
                                 Set<UUID> mitbauer, long gebuehr, List<Long> felder) {
            return echt.gruppeSetzen(gruppeId, welt, eigentuemer, mitbauer, gebuehr, felder);
        }

        @Override
        public void auftrennen(long gruppeId) {
            echt.auftrennen(gruppeId);
        }

        @Override
        public void ausGruppeLoesen(long feldId) {
            echt.ausGruppeLoesen(feldId);
        }

    }

    private static final String WELT = "freimarken:marktstadt";

    @Nested
    @DisplayName("Haelt den Lagervertrag ein")
    class Vertrag extends BesitzLagerVertrag {
        @Override
        protected BesitzLager lager() {
            return new ZwischenspeicherLager(new SpeicherLager());
        }
    }

    @Test
    @DisplayName("Wiederholtes Nachsehen fragt das echte Lager nur einmal")
    void spartAbfragen() {
        ZaehlLager unten = new ZaehlLager();
        ZwischenspeicherLager speicher = new ZwischenspeicherLager(unten);

        for (int i = 0; i < 50; i++) {
            speicher.finde(WELT, 0, 0);
        }

        assertEquals(1, unten.abfragen.get(),
                "50 Blockpruefungen duerfen nicht 50 Abfragen ausloesen");
    }

    @Test
    @DisplayName("Auch ein leeres Ergebnis wird gemerkt - freie Parzellen sind der Normalfall")
    void merktAuchLeere() {
        ZaehlLager unten = new ZaehlLager();
        ZwischenspeicherLager speicher = new ZwischenspeicherLager(unten);

        assertTrue(speicher.finde(WELT, 5, 5).isEmpty());
        assertTrue(speicher.finde(WELT, 5, 5).isEmpty());

        assertEquals(1, unten.abfragen.get());
    }

    @Test
    @DisplayName("Nach dem Anlegen liefert der Zwischenspeicher sofort den neuen Stand")
    void anlegenLeert() {
        ZaehlLager unten = new ZaehlLager();
        ZwischenspeicherLager speicher = new ZwischenspeicherLager(unten);
        UUID anna = UUID.randomUUID();

        assertTrue(speicher.finde(WELT, 1, 1).isEmpty(), "erst frei");
        speicher.anlegen(WELT, 1, 1, anna, 0L);

        assertEquals(anna, speicher.finde(WELT, 1, 1).orElseThrow().eigentuemer(),
                "Ein veralteter Eintrag hiesse: der Besitzer kann auf seiner eigenen "
                        + "Parzelle nicht bauen");
    }

    @Test
    @DisplayName("Nach Mitbauer-Aenderung und Entfernen ebenso")
    void schreibenLeertImmer() {
        ZwischenspeicherLager speicher = new ZwischenspeicherLager(new SpeicherLager());
        UUID anna = UUID.randomUUID();
        UUID bert = UUID.randomUUID();

        Parzelle parzelle = speicher.anlegen(WELT, 2, 2, anna, 0L);
        speicher.finde(WELT, 2, 2);

        speicher.mitbauerSetzen(parzelle.id(), Set.of(bert));
        assertTrue(speicher.finde(WELT, 2, 2).orElseThrow().darfBauen(bert));

        // UND DER BESITZWECHSEL [Fund 22.11.2026]. Das finde eine Zeile darueber ist
        // dabei die tragende Zeile: Es fuellt die Karte. Die vier Vertragsproben zu
        // eigentuemerSetzen rufen vorher nur Schreibwege, und die leeren schon selbst -
        // dort blieb das Fehlen des leeren() darum unsichtbar.
        //
        // Im Betrieb liest darfBauen bei JEDEM gesetzten Block ueber diese Karte. Fehlt
        // das Leeren, antwortet sie bis zu 30 Sekunden mit dem alten Eigentuemer: Der
        // Vorbesitzer baut weiter, der neue wird auf seiner eigenen Parzelle abgewiesen,
        // und /parzelle liste zeigt schon den Neuen.
        speicher.eigentuemerSetzen(parzelle.id(), bert);
        assertEquals(bert, speicher.finde(WELT, 2, 2).orElseThrow().eigentuemer());

        speicher.entfernen(parzelle.id());
        assertTrue(speicher.finde(WELT, 2, 2).isEmpty());
    }

    @Test
    @DisplayName("Ein Eintrag verfaellt - sonst waere ein zweiter Server dauerhaft falsch")
    void eintragVerfaellt() {
        ZaehlLager unten = new ZaehlLager();
        StellUhr uhr = new StellUhr();
        ZwischenspeicherLager speicher =
                new ZwischenspeicherLager(unten, uhr, Duration.ofSeconds(30));

        speicher.finde(WELT, 3, 3);
        speicher.finde(WELT, 3, 3);
        assertEquals(1, unten.abfragen.get());

        uhr.weiter(Duration.ofSeconds(31));
        speicher.finde(WELT, 3, 3);
        assertEquals(2, unten.abfragen.get(), "nach dem Verfall wird neu gefragt");
    }

    @Test
    @DisplayName("Leeren von aussen vergisst alles")
    void leeren() {
        ZwischenspeicherLager speicher = new ZwischenspeicherLager(new SpeicherLager());
        speicher.finde(WELT, 4, 4);
        assertEquals(1, speicher.eintraege());

        speicher.leeren();
        assertEquals(0, speicher.eintraege());
    }
}
