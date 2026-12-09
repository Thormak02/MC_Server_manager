package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Fachschreiber [07.12.2026, J5]: die Reihenfolge Datenbank - Inventar - Datenbank, und
 * dass ein Absturz an JEDER Stelle nie etwas verdoppelt.
 */
class FachschreiberTest {

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final Abholgut A = new Abholgut("64x Diamant", "AAA");
    private static final Abholgut B = new Abholgut("1x Elytra", "BBB");

    /** Die Ablage mit Mitschrift VOR dem Aufruf - und einem Wurf auf Wunsch. */
    private static final class Mitschrift implements Bankfachablage {
        final SpeicherBankfaecher echt = new SpeicherBankfaecher();
        final List<String> protokoll;
        int wirfBeiSchreibung = -1;
        /** Die Verbindung reisst NACH dem Festschreiben - die Zeile ist angekommen. */
        boolean wirfNachDemSchreiben;
        int schreibungen;

        Mitschrift(List<String> protokoll) {
            this.protokoll = protokoll;
        }

        @Override
        public Optional<Bankfach> schreibeInhalt(Bankfach alt, String inhalt) {
            protokoll.add("db:" + Bankfachinhalt.lies(inhalt).keySet());
            if (++schreibungen == wirfBeiSchreibung) {
                if (wirfNachDemSchreiben) {
                    echt.schreibeInhalt(alt, inhalt);
                }
                throw new IllegalStateException("Absturz");
            }
            return echt.schreibeInhalt(alt, inhalt);
        }

        @Override
        public List<Bankfach> aktive() {
            return echt.aktive();
        }

        @Override
        public List<Bankfach> vonSpieler(UUID spieler) {
            return echt.vonSpieler(spieler);
        }

        @Override
        public Optional<Bankfach> lege(Bankfach neu) {
            return echt.lege(neu);
        }

        @Override
        public boolean setzeMiete(Bankfach alt, LocalDate bezahltBis, int ausfaelle) {
            return echt.setzeMiete(alt, bezahltBis, ausfaelle);
        }

        @Override
        public boolean raeume(Bankfach alt, Instant am) {
            return echt.raeume(alt, am);
        }

        @Override
        public boolean loesche(Bankfach alt) {
            return echt.loesche(alt);
        }

        @Override
        public boolean vergiss(Bankfach geraeumt) {
            return echt.vergiss(geraeumt);
        }

        @Override
        public long restschuld(UUID spieler) {
            return echt.restschuld(spieler);
        }

        @Override
        public void mehreRestschuld(UUID spieler, long betrag) {
            echt.mehreRestschuld(spieler, betrag);
        }

        @Override
        public boolean tilgeRestschuld(UUID spieler, long gelesen) {
            return echt.tilgeRestschuld(spieler, gelesen);
        }
    }

    private final List<String> protokoll = new ArrayList<>();
    private final Mitschrift ablage = new Mitschrift(protokoll);

    private Bankfach fach(Map<Integer, Abholgut> inhalt) {
        Bankfach f = ablage.echt.lege(new Bankfach(0L, ANNA, 1, "klein", 27, 1_500L,
                LocalDate.of(2026, 12, 13), 0, "", 0L, Instant.EPOCH, null)).orElseThrow();
        ablage.echt.setzeInhalt(f.id(), Bankfachinhalt.text(inhalt));
        return ablage.echt.vonSpieler(ANNA).get(0);
    }

    private Map<Integer, Abholgut> inDb() {
        return Bankfachinhalt.lies(ablage.echt.vonSpieler(ANNA).get(0).inhalt());
    }

    @Test
    @DisplayName("1 - Hin und zurueck: der Inhalt kommt an, die Version zaehlt hoch")
    void hinUndZurueck() {
        Bankfach f = fach(Map.of());
        Fachschreiber.Schritt s = Fachschreiber.schreibe(ablage, f, Map.of(0, A, 26, B),
                () -> protokoll.add("sichere"));
        assertEquals(Fachschreiber.Ausgang.GESCHRIEBEN, s.ausgang());
        assertEquals(Map.of(0, A, 26, B), inDb());
        assertEquals(f.version() + 1L, s.fach().version());
        // Unveraendert: nichts geschrieben, nichts gesichert.
        protokoll.clear();
        Fachschreiber.Schritt nochmal = Fachschreiber.schreibe(ablage, s.fach(),
                Map.of(0, A, 26, B), () -> protokoll.add("sichere"));
        assertEquals(Fachschreiber.Ausgang.UNVERAENDERT, nochmal.ausgang());
        assertEquals(List.of(), protokoll);
    }

    @Test
    @DisplayName("2 - Hineinlegen: erst sichern, dann Datenbank; Herausnehmen: erst Datenbank, dann sichern")
    void reihenfolgeJeRichtung() {
        Bankfach f = fach(Map.of(0, A));
        Fachschreiber.Schritt hinein = Fachschreiber.schreibe(ablage, f, Map.of(0, A, 1, B),
                () -> protokoll.add("sichere"));
        assertEquals(List.of("sichere", "db:[0, 1]"), protokoll);
        protokoll.clear();
        Fachschreiber.schreibe(ablage, hinein.fach(), Map.of(1, B),
                () -> protokoll.add("sichere"));
        assertEquals(List.of("db:[1]", "sichere"), protokoll);
    }

    @Test
    @DisplayName("3 - Tausch im selben Tick: Datenbank ohne Herausgenommenes, sichern, Datenbank mit Neuem")
    void tausch() {
        Bankfach f = fach(Map.of(0, A));
        Fachschreiber.schreibe(ablage, f, Map.of(1, B), () -> protokoll.add("sichere"));
        assertEquals(List.of("db:[]", "sichere", "db:[1]"), protokoll);
        assertEquals(Map.of(1, B), inDb());
    }

    /**
     * Absturz an jeder Stelle des Tauschs (A heraus, B hinein): Datenbank plus gesichertes
     * Inventar haben nie MEHR als vorher - hoechstens eines fehlt.
     */
    @Test
    @DisplayName("4 - Absturz zwischen Inventar und Datenbank: an keiner Stelle doppelt")
    void absturzNieDoppelt() {
        for (int stelle = 1; stelle <= 3; stelle++) {
            Mitschrift a = new Mitschrift(new ArrayList<>());
            Bankfach f = a.echt.lege(new Bankfach(0L, ANNA, 1, "klein", 27, 1_500L,
                    LocalDate.of(2026, 12, 13), 0, "", 0L, Instant.EPOCH, null)).orElseThrow();
            a.echt.setzeInhalt(f.id(), Bankfachinhalt.text(Map.of(0, A)));
            f = a.echt.vonSpieler(ANNA).get(0);
            // Gesichert ist das Inventar VOR dem Klick (B), im Spiel schon NACH ihm (A).
            List<Abholgut> gesichert = new ArrayList<>(List.of(B));
            List<Abholgut> imSpiel = List.of(A);
            int s = stelle;
            Runnable sichere = () -> {
                if (s == 2) {
                    throw new IllegalStateException("Absturz beim Sichern");
                }
                gesichert.clear();
                gesichert.addAll(imSpiel);
            };
            a.wirfBeiSchreibung = stelle == 1 ? 1 : stelle == 3 ? 2 : -1;
            Fachschreiber.Schritt schritt = Fachschreiber.schreibe(a, f, Map.of(1, B), sichere);
            assertEquals(Fachschreiber.Ausgang.GESTOERT, schritt.ausgang(), "Stelle " + stelle);
            Map<Abholgut, Integer> zaehler = new HashMap<>();
            Bankfachinhalt.lies(a.echt.vonSpieler(ANNA).get(0).inhalt()).values()
                    .forEach(g -> zaehler.merge(g, 1, Integer::sum));
            gesichert.forEach(g -> zaehler.merge(g, 1, Integer::sum));
            assertTrue(zaehler.getOrDefault(A, 0) <= 1 && zaehler.getOrDefault(B, 0) <= 1,
                    "Stelle " + stelle + ": doppelt " + zaehler);
        }
    }

    @Test
    @DisplayName("5 - Veraltete Version: nichts ueberschrieben, nicht gesichert")
    void veraltet() {
        Bankfach f = fach(Map.of(0, A));
        ablage.echt.setzeInhalt(f.id(), Bankfachinhalt.text(Map.of(0, A, 1, B)));
        Fachschreiber.Schritt s = Fachschreiber.schreibe(ablage, f, Map.of(),
                () -> protokoll.add("sichere"));
        assertEquals(Fachschreiber.Ausgang.VERALTET, s.ausgang());
        assertEquals(Map.of(0, A, 1, B), inDb());
        assertEquals(List.of("db:[]"), protokoll, "nach dem Versuch kein Sichern");
    }

    @Test
    @DisplayName("6 - Ein geraeumtes Fach nimmt nichts mehr an")
    void geraeumtNimmtNichts() {
        Bankfach f = fach(Map.of(0, A));
        assertTrue(ablage.echt.raeume(f, Instant.EPOCH));
        Fachschreiber.Schritt s = Fachschreiber.schreibe(ablage, f, Map.of(0, A, 1, B),
                () -> protokoll.add("sichere"));
        assertEquals(Fachschreiber.Ausgang.VERALTET, s.ausgang());
        assertEquals(Map.of(), inDb());
    }

    // --- Rueckgabe nach dem Scheitern [Gutachten J5] -------------------------------------

    private static final Abholgut A_HALB = new Abholgut("32x Diamant", "AAA/2");

    /** Scheitert mit dem Wurf an Schreibung {@code wurf}; gibt die Rueckgabe zurueck. */
    private java.util.SortedSet<Integer> gescheitert(Map<Integer, Abholgut> alt,
                                                     Map<Integer, Abholgut> neu, int wurf) {
        Bankfach f = fach(alt);
        ablage.wirfBeiSchreibung = wurf;
        Fachschreiber.Schritt s = Fachschreiber.schreibe(ablage, f, neu,
                () -> protokoll.add("sichere"));
        assertEquals(Fachschreiber.Ausgang.GESTOERT, s.ausgang());
        return Fachschreiber.rueckgabe(inDb(), neu);
    }

    @Test
    @DisplayName("7 - Wurf in Schritt 3: das Hineingelegte geht an den Spieler zurueck")
    void rueckgabeNachSchritt3() {
        // A heraus, B hinein: Schritt 1 schreibt {}, Schritt 3 wirft.
        assertEquals(java.util.Set.of(1), gescheitert(Map.of(0, A), Map.of(1, B), 2));
        assertEquals(Map.of(), inDb(), "B steht nicht in der Zeile");
        // Nur hinein: Schritt 1 entfaellt, die erste Schreibung ist Schritt 3.
        protokoll.clear();
        assertEquals(java.util.Set.of(1), Fachschreiber.rueckgabe(Map.of(0, A),
                Map.of(0, A, 1, B)));
    }

    @Test
    @DisplayName("8 - Wurf in Schritt 1 nach Verschiebung oder Teilung: nichts zurueck")
    void keineRueckgabeNachSchritt1() {
        // Verschoben: A liegt in der Zeile auf 0 und im Fenster auf 1.
        assertEquals(java.util.Set.of(), gescheitert(Map.of(0, A), Map.of(1, A), 1));
        assertEquals(Map.of(0, A), inDb());
        // Geteilt: die Zeile traegt noch den vollen Stapel.
        assertEquals(java.util.Set.of(), Fachschreiber.rueckgabe(Map.of(0, A),
                Map.of(0, A_HALB, 1, A_HALB)));
    }

    @Test
    @DisplayName("9 - Wurf NACH dem Festschreiben von Schritt 3: die Zeile hat B, nichts zurueck")
    void keineRueckgabeWennAngekommen() {
        ablage.wirfNachDemSchreiben = true;
        assertEquals(java.util.Set.of(), gescheitert(Map.of(0, A), Map.of(1, B), 2));
        assertEquals(Map.of(1, B), inDb());
    }
}
