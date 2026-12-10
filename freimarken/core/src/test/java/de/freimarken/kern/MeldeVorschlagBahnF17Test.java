package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn F17: die Vorschlaege fuer {@code /meldung <nummer>} sind gekappt - an EINER Stelle.
 *
 * <p>{@link Meldebuch#vorschlagsnummern()} fragt nur {@link Meldeablage#offeneNummern},
 * hoechstens {@link Meldebuch#VORSCHLAEGE}, die neuesten (hoechsten Nummern) zuerst. Die
 * Liste {@link Meldebuch#offene()} bleibt, wie sie war. Beobachtet wird der AUFRUF an der
 * Ablage, nicht nur das Ergebnis: Eine Fassung, die ueber die Liste ginge, gaebe bei
 * wenigen Meldungen dasselbe zurueck.
 *
 * <p>Die Zeitpunkte laufen GEGEN die Nummern (hoehere Nummer, frueherer Zeitpunkt): So
 * faellt "neueste Nummer" und "juengster Zeitpunkt" auseinander, und eine Sortierung nach
 * der Zeit waere sichtbar falsch.
 */
@DisplayName("Bahn F17: /meldung-Vorschlaege gekappt")
class MeldeVorschlagBahnF17Test {

    private static final Instant MITTAGS = Instant.parse("2026-12-09T12:00:00Z");

    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-000000001701");

    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-000000001702");

    private static final UUID MODERATOR =
            UUID.fromString("00000000-0000-0000-0000-000000001703");

    private SpeicherMeldungen echt;
    private Mitschrift ablage;

    @BeforeEach
    void frisch() {
        echt = new SpeicherMeldungen();
        ablage = new Mitschrift(echt);
    }

    @Test
    @DisplayName("F17-1 - 50 offene: 20 Vorschlaege, neueste zuerst, nur die Nummernfrage")
    void fuenfzigOffene() {
        lege(50, true);

        List<Long> vorschlaege = buch(Meldewerte.VORGABE).vorschlagsnummern();

        assertEquals(LongStream.rangeClosed(31, 50).map(n -> 81 - n).boxed().toList(),
                vorschlaege, "die Nummern 50 bis 31, absteigend");
        assertEquals(List.of("offeneNummern(20)"), ablage.aufrufe,
                "genau EINE Frage, und zwar die schmale - nie die Liste");
    }

    @Test
    @DisplayName("F17-2 - 3 offene: 3 Vorschlaege")
    void dreiOffene() {
        lege(3, true);

        assertEquals(List.of(3L, 2L, 1L), buch(Meldewerte.VORGABE).vorschlagsnummern());
        assertEquals(List.of("offeneNummern(20)"), ablage.aufrufe);
    }

    @Test
    @DisplayName("F17-3 - eine erledigte unter den neuesten fehlt, eine in Arbeit bleibt")
    void erledigteFehlt() {
        lege(30, true);
        Meldung dreissig = echt.lies(30L).orElseThrow();
        Meldung genommen = dreissig.inArbeitVon(MODERATOR, MITTAGS);
        assertTrue(echt.schreibe(genommen, Meldestand.OFFEN));
        assertTrue(echt.schreibe(genommen.erledigt(Meldestand.ABGESCHLOSSEN, MODERATOR,
                "", MITTAGS), Meldestand.IN_ARBEIT));
        Meldung neunundzwanzig = echt.lies(29L).orElseThrow();
        assertTrue(echt.schreibe(neunundzwanzig.inArbeitVon(MODERATOR, MITTAGS),
                Meldestand.OFFEN));

        List<Long> vorschlaege = buch(Meldewerte.VORGABE).vorschlagsnummern();

        assertFalse(vorschlaege.contains(30L), vorschlaege.toString());
        assertEquals(29L, vorschlaege.get(0), "in Arbeit ist unerledigt und bleibt");
        assertEquals(20, vorschlaege.size());
        assertEquals(10L, vorschlaege.get(19), vorschlaege.toString());
    }

    @Test
    @DisplayName("F17-4 - die Speicherfassung kappt selbst und klagt ueber 0")
    void speicherKappt() {
        lege(50, true);

        assertEquals(20, echt.offeneNummern(20).size());
        assertEquals(List.of(50L), echt.offeneNummern(1));
        assertEquals(50, echt.offeneNummern(Meldewerte.HOECHSTE_ZEILEN + 10).size());
        assertThrows(IllegalArgumentException.class, () -> echt.offeneNummern(0));
    }

    @Test
    @DisplayName("F17-5 - die Liste bleibt: Seitenlaenge, aelteste zuerst, ganze Zeilen")
    void listeUnveraendert() {
        lege(50, false);

        List<Meldung> liste = buch(Meldewerte.VORGABE).offene();

        assertEquals(10, liste.size(), "zeilen-je-seite der Vorgabe");
        assertEquals(1L, liste.get(0).nummer(), "die aelteste zuerst");
        assertEquals(List.of("offene(10)"), ablage.aufrufe,
                "die Liste fragt nicht nach den Vorschlagsnummern");

        ablage.aufrufe.clear();
        List<Meldung> lang = buch(Meldewerte.VORGABE.mitZeilenJeSeite(50)).offene();
        assertEquals(50, lang.size(), "mit Seitenlaenge 50 zeigt die Liste alle 50");
        assertEquals(List.of("offene(50)"), ablage.aufrufe);
    }

    private Meldebuch buch(Meldewerte werte) {
        return new Meldebuch(ablage, () -> werte, "freimarken.meldung.bearbeiten");
    }

    /**
     * Legt {@code anzahl} offene Meldungen mit den Nummern 1 bis anzahl an.
     *
     * @param gegenlaeufig {@code true}: hoehere Nummer, frueherer Zeitpunkt
     */
    private void lege(int anzahl, boolean gegenlaeufig) {
        for (int i = 1; i <= anzahl; i++) {
            Instant wann = gegenlaeufig ? MITTAGS.minusSeconds(60L * i)
                    : MITTAGS.minusSeconds(60L * (anzahl - i + 1));
            Meldung neu = echt.lege(ANNA, BERT, "Vorfall " + i, "altfurt", 0, -60, 0, wann);
            assertEquals(i, neu.nummer(), "Nummern fortlaufend ab 1");
        }
    }

    /** Schreibt jede Frage an die Ablage mit - VOR dem Aufruf, damit ein Wurf zaehlt. */
    private static final class Mitschrift implements Meldeablage {
        private final Meldeablage echt;
        private final List<String> aufrufe = new ArrayList<>();

        Mitschrift(Meldeablage echt) {
            this.echt = echt;
        }

        @Override
        public Meldung lege(UUID melder, UUID betroffener, String grund, String welt,
                            int x, int y, int z, Instant jetzt) {
            aufrufe.add("lege");
            return echt.lege(melder, betroffener, grund, welt, x, y, z, jetzt);
        }

        @Override
        public Optional<Meldung> lies(long nummer) {
            aufrufe.add("lies(" + nummer + ")");
            return echt.lies(nummer);
        }

        @Override
        public boolean schreibe(Meldung geaendert, Meldestand erwartet) {
            aufrufe.add("schreibe");
            return echt.schreibe(geaendert, erwartet);
        }

        @Override
        public List<Meldung> offene(int hoechstens) {
            aufrufe.add("offene(" + hoechstens + ")");
            return echt.offene(hoechstens);
        }

        @Override
        public List<Long> offeneNummern(int hoechstens) {
            aufrufe.add("offeneNummern(" + hoechstens + ")");
            return echt.offeneNummern(hoechstens);
        }

        @Override
        public int offeneVon(UUID melder) {
            aufrufe.add("offeneVon");
            return echt.offeneVon(melder);
        }

        @Override
        public Optional<Instant> letzteVon(UUID melder) {
            aufrufe.add("letzteVon");
            return echt.letzteVon(melder);
        }

        @Override
        public List<Meldung> ungeleseneVon(UUID melder) {
            aufrufe.add("ungeleseneVon");
            return echt.ungeleseneVon(melder);
        }
    }
}
