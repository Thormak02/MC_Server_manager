package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.freimarken.kern.Spielerhandel;
import de.freimarken.kern.Spielerhandel.Posten;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Was im Handelsfenster steht")
class HandelsbildTest {

    private static final UUID ANNA = new UUID(0L, 1L);
    private static final UUID BEN = new UUID(0L, 2L);
    private static final long SPERRE = 10L;

    private final Spielerhandel<String> handel = handel(true);

    private static Spielerhandel<String> handel(boolean mitMark) {
        return new Spielerhandel<>(ANNA, BEN, mitMark
                ? Optional.of(new Spielerhandel.Geldstand(1_000L, 1_000L)) : Optional.empty(),
                10, SPERRE, 0L);
    }

    private static Handelsbild<String> bild(Spielerhandel<String> handel, UUID wer, long jetzt) {
        return Handelsbild.von(handel, wer, wer.equals(ANNA) ? "Ben" : "Anna", List.of(1L, 100L),
                String::valueOf, jetzt);
    }

    private HandelSatz knopf(UUID wer, long jetzt) {
        return bild(handel, wer, jetzt).knoepfe().get(Handelsfach.BESTAETIGEN).name();
    }

    /** Jeder Satz, der auf einem Knopf oder darunter stehen kann - fuer Tafel 10j. */
    static Set<HandelSatz> knoepfe() {
        Set<HandelSatz> saetze = EnumSet.noneOf(HandelSatz.class);
        HandelsbildTest lage = new HandelsbildTest();
        sammle(saetze, handel(false), 0L);
        sammle(saetze, lage.handel, 0L);
        lage.handel.mark(ANNA, 100L, 0L);
        sammle(saetze, lage.handel, 0L);
        sammle(saetze, lage.handel, SPERRE);
        lage.handel.bestaetige(ANNA, SPERRE);
        sammle(saetze, lage.handel, SPERRE);
        return saetze;
    }

    private static void sammle(Set<HandelSatz> saetze, Spielerhandel<String> handel, long jetzt) {
        for (UUID wer : List.of(ANNA, BEN)) {
            bild(handel, wer, jetzt).knoepfe().values().forEach(knopf -> {
                saetze.add(knopf.name());
                saetze.addAll(knopf.hinweise());
            });
        }
    }

    @Test
    @DisplayName("Beide sehen dieselben Posten - jeder die eigenen links")
    void gespiegelt() {
        handel.lege(ANNA, 3, "Gold", 5, true, 0L);
        handel.lege(BEN, 7, "Holz", 8, true, 0L);
        Posten<String> gold = new Posten<>(3, 5, "Gold");
        Posten<String> holz = new Posten<>(7, 8, "Holz");

        assertEquals(Map.of(Handelsfach.meinPosten(0), gold, Handelsfach.seinPosten(0), holz),
                bild(handel, ANNA, 0L).ware());
        assertEquals(Map.of(Handelsfach.meinPosten(0), holz, Handelsfach.seinPosten(0), gold),
                bild(handel, BEN, 0L).ware());
    }

    @Test
    @DisplayName("Der Knopf sagt, was gerade gilt - und wer nichts bekommt, liest genau das")
    void meinKnopf() {
        assertEquals(HandelSatz.LEER, knopf(ANNA, SPERRE));

        handel.lege(ANNA, 3, "Gold", 5, true, SPERRE);
        assertEquals(HandelSatz.WARTEN, knopf(ANNA, 2 * SPERRE - 1));
        assertEquals(HandelSatz.BESTAETIGEN_NICHTS, knopf(ANNA, 2 * SPERRE));
        assertEquals(HandelSatz.BESTAETIGEN, knopf(BEN, 2 * SPERRE));

        handel.mark(BEN, 1L, 2 * SPERRE);
        assertEquals(HandelSatz.BESTAETIGEN, knopf(ANNA, 3 * SPERRE));

        handel.bestaetige(ANNA, 3 * SPERRE);
        assertEquals(HandelSatz.BESTAETIGT, knopf(ANNA, 3 * SPERRE));
        assertEquals(HandelSatz.ER_BESTAETIGT, bild(handel, BEN, 3 * SPERRE).knoepfe()
                .get(Handelsfach.SEIN_STAND).name());
        assertEquals(HandelSatz.ER_WARTET, bild(handel, ANNA, 3 * SPERRE).knoepfe()
                .get(Handelsfach.SEIN_STAND).name());
    }

    @Test
    @DisplayName("Beide lesen, was geboten ist und was nach der Gebuehr ankommt")
    void geld() {
        handel.mark(ANNA, 500L, 0L);

        assertEquals(Einsatz.von("betrag", "500").mit("netto", "450"),
                bild(handel, ANNA, 0L).knoepfe().get(Handelsfach.MEIN_GELD).werte());
        assertEquals(Einsatz.von("name", "Anna").mit("betrag", "500").mit("netto", "450"),
                bild(handel, BEN, 0L).knoepfe().get(Handelsfach.SEIN_GELD).werte());
    }

    @Test
    @DisplayName("Unter dem Knopf steht in JEDER Lage die echte Summe, auch bei null")
    void summe() {
        Set<HandelSatz> lagen = EnumSet.noneOf(HandelSatz.class);
        lagen.add(summeBei(ANNA, 0L, "0", "0"));
        handel.lege(ANNA, 3, "Gold", 5, true, 0L);
        lagen.add(summeBei(ANNA, 0L, "0", "0"));
        lagen.add(summeBei(ANNA, SPERRE, "0", "0"));
        handel.lege(BEN, 7, "Barren", 1, true, 0L);
        lagen.add(summeBei(ANNA, SPERRE, "0", "0"));
        handel.mark(ANNA, 500L, 0L);
        handel.mark(BEN, 100L, 0L);
        handel.bestaetige(ANNA, SPERRE);
        lagen.add(summeBei(ANNA, SPERRE, "90", "500"));
        summeBei(BEN, SPERRE, "450", "100");

        assertEquals(EnumSet.of(HandelSatz.LEER, HandelSatz.WARTEN, HandelSatz.BESTAETIGEN_NICHTS,
                HandelSatz.BESTAETIGEN, HandelSatz.BESTAETIGT), lagen);
    }

    private HandelSatz summeBei(UUID wer, long jetzt, String netto, String betrag) {
        Handelsbild.Knopf knopf = bild(handel, wer, jetzt).knoepfe().get(Handelsfach.BESTAETIGEN);
        assertEquals(List.of(HandelSatz.SUMME), knopf.hinweise());
        assertEquals(Einsatz.von("netto", netto).mit("betrag", betrag), knopf.werte());
        return knopf.name();
    }

    @Test
    @DisplayName("Jede Taste zeigt ihren Betrag - oder dass Geld gerade nicht geht")
    void tasten() {
        assertEquals(Einsatz.von("betrag", "100"), bild(handel, ANNA, 0L).knoepfe()
                .get(Handelsfach.marktaste(1)).werte());
        assertEquals(HandelSatz.TASTE_GESTOERT, bild(handel(false), ANNA, 0L).knoepfe()
                .get(Handelsfach.marktaste(1)).name());
    }
}
