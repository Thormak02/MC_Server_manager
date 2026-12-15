package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die verlorene Auflage [13.12.2026, N48, Nutzerentscheid]: Verliert eine Freistadt ihr
 * letztes vergebenes Grundstueck - Rueckkauf durch den Besitzer oder Aufloesen durch den
 * letzten Stadtbuerger -, erkennt das Freistadtbuch es an EINER Stelle (die Wache im
 * Grundstuecksbuch) und legt dem Besitzer einen Hinweis hin. Die Tat haengt nie daran.
 */
@DisplayName("48n Stadthinweis: letztes vergebenes Grundstueck weg")
class StadthinweisBahnN48Test {

    private static final String WELT = "freimarken:freistaedte";
    private static final int FELD_X = 2;
    private static final int FELD_Z = 1;
    private static final Instant JETZT = Instant.parse("2026-12-13T12:00:00Z");

    private final UUID anna = UUID.randomUUID();
    private final UUID bert = UUID.randomUUID();
    private final UUID carl = UUID.randomUUID();

    private SpeicherLager lager;
    private SpeicherGrundstuecke grundstuecke;
    private Freistadtbuch freistaedte;
    private Grundstuecksbuch buch;
    private Stadthinweisablage hinweise;
    private Parzelle annastadt;
    private final List<UUID> gelegt = new ArrayList<>();
    private final List<String> protokoll = new ArrayList<>();

    @BeforeEach
    void aufbauen() {
        lager = new SpeicherLager();
        grundstuecke = new SpeicherGrundstuecke();
        SpeicherKasse kasse = new SpeicherKasse(10_000_000L);
        Stadtkasse stadtkasse = new Stadtkasse(new SpeicherKasse(0L));
        Wirtschaftsstand stand = new Wirtschaftsstand(Wirtschaftswerte.VORGABE);
        freistaedte = new Freistadtbuch(Feldgrenze.freistaedte(), lager, kasse, stadtkasse,
                Warpverzeichnis.ausWelten(List.of("freistaedte")), stand,
                new Kosmetikattrappe(), new Speicherzug());
        freistaedte.gibGrundstuecke(grundstuecke);
        buch = new Grundstuecksbuch(Feldgrenze.freistaedte(), lager, grundstuecke, kasse,
                stadtkasse, stand, new Speicherzug());
        buch.gibAuflagenwache(freistaedte.auflagenwache());
        hinweise = new SpeicherStadthinweise();
        freistaedte.gibStadthinweise(hinweise, () -> JETZT, gelegt::add, protokoll::add,
                protokoll::add);
        annastadt = lager.freistadtAnlegen(WELT, FELD_X, FELD_Z, anna, 400_000L,
                "annastadt");
        lager.regelnSetzen(annastadt.id(), "Kein PvP.");
    }

    /** Eine Ecke auf der Zelle (zx|zz) INNERHALB von Annas Feld. */
    private Blockecke ecke(int zx, int zz) {
        Stadtfeldplan plan = buch.plan();
        return new Blockecke(plan.zellenAnfang(plan.ersteZelle(FELD_X) + zx) + 3,
                plan.zellenAnfang(plan.ersteZelle(FELD_Z) + zz) + 3);
    }

    /** Anna schneidet zu, bietet an, {@code wer} kauft - danach ist er Stadtbuerger. */
    private void verkaufe(int zx, UUID wer) {
        Blockecke e = ecke(zx, 0);
        assertEquals(Grundstuecksbuch.Bescheid.ERTEILT,
                buch.schneideZu(WELT, anna, e, e).bescheid());
        buch.biete(WELT, anna, e.x(), e.z(), 1_000L);
        assertEquals(Grundstuecksbuch.Bescheid.GEKAUFT,
                buch.kaufe(WELT, wer, e.x(), e.z()).bescheid());
    }

    private Parzelle stadt() {
        return lager.finde(WELT, FELD_X, FELD_Z).orElseThrow();
    }

    @Test
    @DisplayName("48n-1 Rueckkauf: der Besitzer kauft das letzte Grundstueck zurueck -"
            + " ein Hinweis fuer ihn, mit Stadt, Name und Zeit; Sofortlieferung gefragt")
    void rueckkaufLegtHinweis() {
        verkaufe(0, bert);
        assertTrue(freistaedte.auflage(stadt()).erfuellt());
        assertEquals(List.of(), hinweise.ungelesen(anna), "der erste Verkauf verliert nichts");
        Blockecke e = ecke(0, 0);
        buch.biete(WELT, bert, e.x(), e.z(), 500L);

        assertEquals(Grundstuecksbuch.Bescheid.GEKAUFT,
                buch.kaufe(WELT, anna, e.x(), e.z()).bescheid());

        List<Stadthinweis> seine = hinweise.ungelesen(anna);
        assertEquals(1, seine.size(), seine.toString());
        assertEquals(annastadt.id(), seine.get(0).stadt());
        assertEquals("annastadt", seine.get(0).name());
        assertEquals(Stadthinweis.Art.AUFLAGE, seine.get(0).art());
        assertEquals(JETZT, seine.get(0).am());
        assertEquals(List.of(anna), gelegt, "die Sofortlieferung fragt nach dem Besitzer");
        assertTrue(protokoll.stream().anyMatch(z -> z.contains("Auflage nicht mehr erfuellt")),
                protokoll.toString());
    }

    @Test
    @DisplayName("48n-2 Aufloesen durch den letzten Stadtbuerger - derselbe Hinweis")
    void aufloesenLegtHinweis() {
        verkaufe(0, bert);
        Blockecke e = ecke(0, 0);

        assertEquals(Grundstuecksbuch.Bescheid.ERTEILT,
                buch.loeseAuf(WELT, bert, e.x(), e.z()).bescheid());

        assertEquals(1, hinweise.ungelesen(anna).size());
        assertEquals(List.of(), hinweise.ungelesen(bert), "nur der Stadtbesitzer liest es");
    }

    @Test
    @DisplayName("48n-3 Zwei Stadtbuerger: einer loest auf - die Auflage bleibt, kein Hinweis")
    void zweiBuergerKeinHinweis() {
        verkaufe(0, bert);
        verkaufe(2, carl);
        Blockecke e = ecke(0, 0);

        assertEquals(Grundstuecksbuch.Bescheid.ERTEILT,
                buch.loeseAuf(WELT, bert, e.x(), e.z()).bescheid());

        assertTrue(freistaedte.auflage(stadt()).erfuellt());
        assertEquals(List.of(), hinweise.ungelesen(anna));
        assertEquals(List.of(), gelegt);
    }

    @Test
    @DisplayName("48n-4 Die Ablage wirft: der Rueckkauf gelingt trotzdem, eine Klage steht da")
    void ablageWirftTatBleibt() {
        verkaufe(0, bert);
        freistaedte.gibStadthinweise(new Stadthinweisablage() {
            @Override
            public void lege(UUID spieler, long stadt, String name, Stadthinweis.Art art,
                    Instant am) {
                throw new IllegalStateException("Probe");
            }

            @Override
            public List<Stadthinweis> ungelesen(UUID spieler) {
                return List.of();
            }

            @Override
            public int vermerkeGelesen(UUID spieler, List<Long> ids) {
                return 0;
            }
        }, () -> JETZT, gelegt::add, protokoll::add, protokoll::add);
        Blockecke e = ecke(0, 0);
        buch.biete(WELT, bert, e.x(), e.z(), 500L);

        assertEquals(Grundstuecksbuch.Bescheid.GEKAUFT,
                buch.kaufe(WELT, anna, e.x(), e.z()).bescheid());
        assertEquals(anna, grundstuecke.anZelle(WELT, buch.plan().zelleVon(e.x()),
                buch.plan().zelleVon(e.z())).orElseThrow().eigentuemer());
        assertEquals(List.of(), gelegt, "ohne gelegten Hinweis keine Sofortlieferung");
        assertTrue(protokoll.stream().anyMatch(z -> z.contains("nicht gelegt")),
                protokoll.toString());
    }

    @Test
    @DisplayName("48n-5 Die Wache wirft vor der Tat: Aufloesen gelingt, kein Hinweis")
    void wacheWirftTatBleibt() {
        verkaufe(0, bert);
        buch.gibAuflagenwache(new Grundstuecksbuch.Auflagenwache() {
            @Override
            public java.util.Optional<Parzelle> vorDerTat(String welt, int x, int z) {
                throw new IllegalStateException("Probe");
            }

            @Override
            public void nachDerTat(Parzelle vorher) {
                throw new IllegalStateException("Probe");
            }
        });
        Blockecke e = ecke(0, 0);

        assertEquals(Grundstuecksbuch.Bescheid.ERTEILT,
                buch.loeseAuf(WELT, bert, e.x(), e.z()).bescheid());
        assertEquals(List.of(), hinweise.ungelesen(anna));
    }

    @Test
    @DisplayName("48n-6 Ohne Wache (ab Werk) und ohne Ablage: nichts geschieht, nichts wirft")
    void abWerkNichts() {
        Freistadtbuch ohne = new Freistadtbuch(Feldgrenze.freistaedte(), lager,
                new SpeicherKasse(0L), new Stadtkasse(new SpeicherKasse(0L)),
                Warpverzeichnis.ausWelten(List.of("freistaedte")),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE), new Kosmetikattrappe(),
                new Speicherzug());
        ohne.gibGrundstuecke(grundstuecke);
        assertEquals(List.of(), ohne.stadthinweise(anna));
        assertEquals(0, ohne.vermerkeStadthinweise(anna, List.of(1L)));
        verkaufe(0, bert);
        // Die Stadt ist erfuellt; ohne Ablage meldet das Buch den Grund, legt aber nichts.
        lager.regelnSetzen(annastadt.id(), null);
        assertEquals(java.util.Optional.of(Freistadtbuch.Auflage.OHNE_REGELN),
                ohne.auflageNachDerTat(stadt()));
    }
}
