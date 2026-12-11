package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Meldeablage;
import de.freimarken.kern.Meldebuch;
import de.freimarken.kern.Meldewerte;
import de.freimarken.kern.Meldung;
import de.freimarken.kern.SpeicherMeldungen;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn F17: das Vorschlagsfenster von {@code /meldung <nummer>} GETIPPT.
 *
 * <p>Brigadier ordnet die Vorschlaege beim Bauen nach dem Text; die Reihenfolge sagt
 * hier also nichts, darum wird die MENGE geprueft (die neuesten 20 drin, die aelteren
 * nicht) - die Reihenfolge haelt {@code MeldeVorschlagBahnF17Test} im Kern. Dazu der
 * AUFRUF an der Ablage: Das Fenster fragt nur die Nummern, nie die Liste.
 */
@DisplayName("Bahn F17: /meldung-Vorschlaege getippt")
class MeldungVorschlagBahnF17Test {

    private static final Instant MITTAGS = Instant.parse("2026-12-09T12:00:00Z");

    private static final UUID ANNA = Spielerprobe.kennungAus(1701);

    private static final UUID BERT = Spielerprobe.kennungAus(1702);

    private SpeicherMeldungen echt;
    private List<String> aufrufe;
    private Sprache sprache;
    private Spielerprobe moderator;

    @BeforeAll
    static void server() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void frisch() {
        echt = new SpeicherMeldungen();
        aufrufe = new ArrayList<>();
        sprache = Sprachprobe.spracheAusDemJar();
        moderator = new Spielerprobe("Chef", Spielerprobe.kennungAus(1703),
                MeldungBefehle.RECHT);
    }

    @Test
    @DisplayName("F17-6 - 50 offene: Fenster zeigt die neuesten 20, fragt nur Nummern")
    void fuenfzigOffene() {
        lege(50);

        List<String> fenster = baum(Meldewerte.VORGABE).vorschlaege("meldung ", moderator);

        assertEquals(nummern(31, 50), Set.copyOf(fenster), fenster.toString());
        assertEquals(20, fenster.size(), fenster.toString());
        assertEquals(List.of("offeneNummern(" + Meldebuch.VORSCHLAEGE + ")"), aufrufe,
                "eine schmale Frage je Tastendruck - die Liste wird nicht gelesen");
    }

    @Test
    @DisplayName("F17-7 - 3 offene: das Fenster zeigt 3")
    void dreiOffene() {
        lege(3);

        List<String> fenster = baum(Meldewerte.VORGABE).vorschlaege("meldung ", moderator);

        assertEquals(nummern(1, 3), Set.copyOf(fenster), fenster.toString());
        assertEquals(List.of("offeneNummern(20)"), aufrufe);
    }

    @Test
    @DisplayName("F17-8 - die getippte Liste zeigt weiter so viele, wie die Seite lang ist")
    void listeUnveraendert() throws CommandSyntaxException {
        lege(50);

        baum(Meldewerte.VORGABE.mitZeilenJeSeite(50)).tippe("meldung", moderator);
        List<String> zeilen = moderator.chatBild();

        // Kopf, 50 Zeilen, Hinweis - die Kappung der Vorschlaege erreicht die Liste nicht.
        assertEquals(52, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.get(1).contains(": Vorfall 1 "),
                "die aelteste zuerst: " + zeilen.get(1));
        assertTrue(zeilen.get(50).contains(": Vorfall 50 "), zeilen.get(50));
        assertEquals(List.of("offene(50)"), aufrufe);
    }

    private static Set<String> nummern(long von, long bis) {
        return LongStream.rangeClosed(von, bis).mapToObj(String::valueOf)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private void lege(int anzahl) {
        for (int i = 1; i <= anzahl; i++) {
            echt.lege(ANNA, BERT, "Vorfall " + i, "altfurt", 0, -60, 0,
                    MITTAGS.minusSeconds(60L * (anzahl - i + 1)));
        }
    }

    private Befehlsprobe baum(Meldewerte werte) {
        return new Befehlsprobe(List.of(new MeldungBefehle(
                new Meldebuch(new Mitschrift(echt, aufrufe), () -> werte,
                        MeldungBefehle.RECHT),
                sprache,
                wer -> ANNA.equals(wer) ? "Anna" : "Bert",
                (wer, welt, x, y, z, ziel) -> true,
                () -> MITTAGS,
                // Die Teamnaht wird von der Vervollstaendigung nie gefragt - ein Wurf
                // macht das sichtbar, falls sie es je tut.
                wer -> {
                    throw new AssertionError("die Vervollstaendigung fragt kein Team");
                },
                Logger.getLogger("MeldungVorschlagF17-" + UUID.randomUUID())).meldung()));
    }

    /** Schreibt jede Frage mit - VOR dem Aufruf, damit ein Wurf zaehlt. */
    private record Mitschrift(Meldeablage echt, List<String> aufrufe)
            implements Meldeablage {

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
        public boolean schreibe(Meldung geaendert, Meldung gelesen) {
            aufrufe.add("schreibe");
            return echt.schreibe(geaendert, gelesen);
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
