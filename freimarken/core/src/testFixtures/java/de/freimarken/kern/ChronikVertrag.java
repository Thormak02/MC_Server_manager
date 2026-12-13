package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Was jede {@link Chronikablage} einhalten muss - im Speicher und in MariaDB. */
public abstract class ChronikVertrag {

    protected static final Instant MITTAGS = Instant.parse("2026-12-03T12:00:00.123Z");
    protected static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    /** Eine frische, leere Ablage. */
    protected abstract Chronikablage ablage();

    private static final String WELT = "freimarken:freistaedte";

    private static Chronikzeile stadt(String bezug) {
        return Chronikzeile.mitName(Chronikart.STADT_GEGRUENDET, bezug, MITTAGS, "lindau", WELT);
    }

    private static Chronikzeile sieger(String bezug) {
        return Chronikzeile.mitPerson(Chronikart.ANGELSIEGER, bezug, MITTAGS, ANNA, 70L);
    }

    private static Chronikzeile zu(Chronikablage ablage, String bezug) {
        return ablage.alle().stream().filter(zeile -> zeile.bezug().equals(bezug)).findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("Jede Art kommt heraus, wie sie hineinging - mit eigener Nummer")
    void hinUndZurueck() {
        Chronikablage ablage = ablage();
        assertEquals(List.of(), ablage.alle());
        Set<Long> nummern = new HashSet<>();

        for (Chronikart art : Chronikart.values()) {
            for (Chronikzeile neue : List.of(
                    Chronikzeile.mitName(art, "n-" + art, MITTAGS, "lindau", WELT),
                    Chronikzeile.mitPerson(art, "p-" + art, MITTAGS, ANNA, 70L))) {
                assertTrue(ablage.merke(neue));
                Chronikzeile da = zu(ablage, neue.bezug());
                nummern.add(da.nummer());
                assertEquals(new Chronikzeile(da.nummer(), art, neue.bezug(), MITTAGS,
                        neue.name(), neue.welt(), neue.spieler(), neue.wert(), false), da);
            }
        }

        assertEquals(2 * Chronikart.values().length, nummern.size());
        assertFalse(nummern.contains(Chronikzeile.KEINE_NUMMER));
    }

    @Test
    @DisplayName("47y Ein besiegter Gegner: Name, Welt und Spieler zugleich, ohne Wert - kommt so heraus")
    void gegnerSiegHinUndZurueck() {
        Chronikablage ablage = ablage();
        String kampf = "4700000a-0000-0000-0000-000000000001";
        Chronikzeile neue = new Chronikzeile(Chronikzeile.KEINE_NUMMER, Chronikart.GEGNER_SIEG,
                kampf, MITTAGS, "Grauschatten, der Rudelfuehrer (Hochwald)", "hochwald", ANNA,
                null, false);
        assertTrue(ablage.merke(neue));
        assertFalse(ablage.merke(neue), "derselbe Kampf nie zweimal");
        Chronikzeile da = zu(ablage, kampf);
        assertEquals(new Chronikzeile(da.nummer(), Chronikart.GEGNER_SIEG, kampf, MITTAGS,
                neue.name(), "hochwald", ANNA, null, false), da);
    }

    @Test
    @DisplayName("DER RIEGEL: Dieselbe Art mit demselben Bezug steht nur einmal da")
    void nurEinmal() {
        Chronikablage ablage = ablage();
        assertTrue(ablage.merke(stadt("7")));
        List<Chronikzeile> vorher = ablage.alle();

        assertFalse(ablage.merke(Chronikzeile.mitName(Chronikart.STADT_GEGRUENDET, "7",
                MITTAGS.plusSeconds(1L), "anders", "anders")));
        assertEquals(vorher, ablage.alle());

        assertTrue(ablage.merke(Chronikzeile.mitName(Chronikart.TERMIN, "7", MITTAGS,
                "Adventsbauen", null)), "dieselbe Nummer in einer anderen Art");
        assertTrue(ablage.merke(stadt("8")));
    }

    @Test
    @DisplayName("Verbergen leert Name und Kennung und behaelt, was der Abgleich braucht")
    void verbergen() {
        Chronikablage ablage = ablage();
        ablage.merke(stadt("7"));
        ablage.merke(sieger("2026-12-01"));
        ablage.merke(sieger("2026-12-02"));
        Chronikzeile stadt = zu(ablage, "7");
        Chronikzeile sieger = zu(ablage, "2026-12-01");
        Chronikzeile andere = zu(ablage, "2026-12-02");

        for (int mal = 1; mal <= 2; mal++) {
            assertTrue(ablage.verbirg(stadt.nummer()), "Mal " + mal);
            assertTrue(ablage.verbirg(sieger.nummer()), "Mal " + mal);
        }

        assertEquals(new Chronikzeile(stadt.nummer(), stadt.art(), "7", MITTAGS, "",
                WELT, null, null, true), zu(ablage, "7"));
        assertEquals(new Chronikzeile(sieger.nummer(), sieger.art(), "2026-12-01", MITTAGS, "",
                null, null, 70L, true), zu(ablage, "2026-12-01"));
        assertEquals(andere, zu(ablage, "2026-12-02"));
        assertFalse(ablage.merke(stadt("7")), "die leere Zeile bleibt der Riegel");
    }

    @Test
    @DisplayName("Ueber den Bezug trifft das Verbergen nur die genannte Art")
    void verbergenUeberDenBezug() {
        Chronikablage ablage = ablage();
        ablage.merke(stadt("7"));
        ablage.merke(Chronikzeile.mitName(Chronikart.TERMIN, "7", MITTAGS, "Titel", null));
        ablage.merke(Chronikzeile.mitName(Chronikart.TERMIN, "8", MITTAGS, "Titel", null));

        assertTrue(ablage.verbirg(Chronikart.TERMIN, "7"));
        assertTrue(ablage.verbirg(Chronikart.TERMIN, "7"), "mehrfach ausfuehrbar");

        for (Chronikzeile zeile : ablage.alle()) {
            boolean gemeint = zeile.art() == Chronikart.TERMIN && zeile.bezug().equals("7");
            assertEquals(gemeint, zeile.verborgen(), zeile.toString());
            assertEquals(gemeint, zeile.name().isEmpty(), zeile.toString());
        }
    }

    @Test
    @DisplayName("Ueber die Nummer verschwindet jede Zeile mit demselben Namen, sonst keine")
    void verbergenUeberDieNummer() {
        Chronikablage ablage = ablage();
        for (Chronikart sache : Chronikart.values()) {
            for (Chronikart art : Chronikart.values()) {
                ablage.merke(Chronikzeile.mitName(art, "zu-" + sache, MITTAGS, "lindau", null));
            }
        }

        Set<String> erwartet = new HashSet<>();
        for (Set<Chronikart> gemeinsam : List.of(
                Set.of(Chronikart.STADT_GEGRUENDET, Chronikart.STADT_AUFGELOEST),
                Set.of(Chronikart.ANGELSIEGER, Chronikart.ANGELREKORD),
                Set.of(Chronikart.TERMIN), Set.of(Chronikart.INSELSPITZE),
                Set.of(Chronikart.GEGNER_SIEG))) {
            for (Chronikart genannt : gemeinsam) {
                String bezug = "zu-" + genannt;
                assertTrue(ablage.verbirg(ablage.alle().stream()
                        .filter(zeile -> zeile.art() == genannt && zeile.bezug().equals(bezug))
                        .findFirst().orElseThrow().nummer()));
                gemeinsam.forEach(art -> erwartet.add(art + " " + bezug));
                assertEquals(erwartet, ablage.alle().stream().filter(Chronikzeile::verborgen)
                        .map(zeile -> zeile.art() + " " + zeile.bezug())
                        .collect(Collectors.toSet()));
            }
        }
    }

    @Test
    @DisplayName("Was es nicht gibt, laesst sich nicht verbergen - ohne Wurf")
    void verbergenOhneZeile() {
        Chronikablage ablage = ablage();
        ablage.merke(stadt("7"));

        assertFalse(ablage.verbirg(zu(ablage, "7").nummer() + 1L));
        assertFalse(ablage.verbirg(Chronikart.TERMIN, "7"));
        assertFalse(zu(ablage, "7").verborgen());
    }
}
