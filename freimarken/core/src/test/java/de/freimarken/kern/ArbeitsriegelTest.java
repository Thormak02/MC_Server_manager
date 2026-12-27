package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Riegel "der Markt zahlt nie mehr als die Arbeit" [11.12.2026]. */
@DisplayName("Arbeitsriegel")
class ArbeitsriegelTest {

    /** Eigene Zahlen und nicht die Vorgabe: eine Lohnaenderung bricht diese Proben nicht. */
    private static final Lohntafel LOEHNE = Lohntafel.ausLoehnen(List.of(
            new Lohntafel.Lohn("bergmann", Taetigkeit.ABBAUEN, "iron_ore", 260L),
            new Lohntafel.Lohn("bergmann", Taetigkeit.ABBAUEN, "deepslate_iron_ore", 290L),
            new Lohntafel.Lohn("steinmetz", Taetigkeit.ABBAUEN, "stone", 40L),
            // Setzen ist keine Gewinnung: dieser hohe Satz darf NIE zaehlen.
            new Lohntafel.Lohn("baumeister", Taetigkeit.SETZEN, "stone", 9_000L)));

    private static final Marktwerte MARKT = new Marktwerte(0L, 100,
            Map.of("raw_iron", List.of("iron_ore", "deepslate_iron_ore")));

    @Test
    @DisplayName("40b-3 Genau am Lohn erlaubt, eine Mark darueber zu teuer")
    void grenzeBeideSeiten() {
        // 10 Stueck raw_iron, hoechster Lohn 290 Pfennige (deepslate): 29 Mark.
        Arbeitsriegel.Urteil genau = Arbeitsriegel.pruefe(true, "raw_iron", 10, 29L,
                MARKT, LOEHNE);
        Arbeitsriegel.Urteil darueber = Arbeitsriegel.pruefe(true, "raw_iron", 10, 30L,
                MARKT, LOEHNE);

        assertEquals(Arbeitsriegel.Ausgang.ERLAUBT, genau.ausgang());
        assertEquals(29L, genau.hoechsterPreis());
        assertEquals(290L, genau.lohnJeStueck());
        assertEquals(Arbeitsriegel.Ausgang.ZU_TEUER, darueber.ausgang());
        assertFalse(darueber.erlaubt());
    }

    @Test
    @DisplayName("40b-4 Setzen zaehlt nicht als Gewinnung, abgerundet wird nach unten")
    void setzenZaehltNicht() {
        // 64 Stein zu 40 Pfennigen sind 25,60 Mark - erlaubt sind 25, nicht 26 und nicht
        // die 9000 Pfennige des Setzens.
        assertEquals(Arbeitsriegel.Ausgang.ERLAUBT,
                Arbeitsriegel.pruefe(true, "stone", 64, 25L, MARKT, LOEHNE).ausgang());
        assertEquals(Arbeitsriegel.Ausgang.ZU_TEUER,
                Arbeitsriegel.pruefe(true, "stone", 64, 26L, MARKT, LOEHNE).ausgang());
    }

    @Test
    @DisplayName("[26.12.2026] Die Preisliste geht dem Lohn vor - hoeher wie niedriger")
    void preislisteGehtVor() {
        Marktwerte liste = MARKT.mitGrundpreisen(Map.of("raw_iron", 1_000L, "stone", 10L,
                "leather", 500L));
        // 10 Mark je Stueck statt 2,90 Lohn.
        Arbeitsriegel.Urteil eisen = Arbeitsriegel.pruefe(true, "raw_iron", 10, 100L, liste,
                LOEHNE);
        assertEquals(new Arbeitsriegel.Urteil(Arbeitsriegel.Ausgang.ERLAUBT, 100L, 0L), eisen);
        assertEquals(Arbeitsriegel.Ausgang.ZU_TEUER, Arbeitsriegel.pruefe(true, "raw_iron", 10,
                101L, liste, LOEHNE).ausgang());
        // Und niedriger als der Lohn: 6,40 abgerundet auf 6, obwohl der Lohn 25 erlaubte.
        assertEquals(6L, Arbeitsriegel.pruefe(true, "stone", 64, 7L, liste, LOEHNE)
                .hoechsterPreis());
        // Ohne Lohn und ohne Freigabe: Die Liste genuegt.
        assertEquals(Arbeitsriegel.Ausgang.ERLAUBT, Arbeitsriegel.pruefe(true, "leather", 16,
                80L, liste, LOEHNE).ausgang());
        // Riegel aus: Dann ist auch die Liste aus, das Schild sagt den Preis.
        assertEquals(-1L, liste.mitLohnProzent(0).listenpreis("raw_iron", 10));
        assertEquals(-1L, liste.listenpreis(null, 1), "eine Ware mit Besonderheit");
        List<String> bericht = Arbeitsriegel.bericht(List.of(new Arbeitsriegel.Benannt(
                "Schild", Arbeitsriegel.pruefe(true, "raw_iron", 10, 101L, liste, LOEHNE))),
                liste);
        assertTrue(bericht.get(1).contains("mehr als die Preisliste: hoechstens 100"),
                bericht.toString());
    }

    @Test
    @DisplayName("[26.12.2026] Diamant 100 und Smaragd 15 ab Werk; jede Aenderung aendert die Kennung")
    void preislisteAbWerk() {
        assertEquals(100L, Marktwerte.VORGABE.listenpreis("Diamond", 1));
        assertEquals(15L, Marktwerte.VORGABE.listenpreis("emerald", 1),
                "ein Dorfbewohner gibt ihn fuer 32 Stoecke");
        assertEquals(48, Marktwerte.VORGABE_GRUNDPREISE.size());
        assertEquals(Marktwerte.VORGABE.regelkennung(), new Marktwerte(0L).regelkennung());
        assertFalse(Marktwerte.VORGABE.regelkennung().equals(Marktwerte.VORGABE
                .mitGrundpreisen(Map.of("diamond", 10_000L)).regelkennung()));
    }

    @Test
    @DisplayName("40b-5 Prozentsatz wirkt; 0 schaltet den Riegel ab")
    void prozentUndAus() {
        Marktwerte halb = MARKT.mitLohnProzent(50);
        assertEquals(14L, Arbeitsriegel.pruefe(true, "raw_iron", 10, 1L, halb, LOEHNE)
                .hoechsterPreis());
        assertEquals(Arbeitsriegel.Ausgang.NICHT_BETROFFEN, Arbeitsriegel.pruefe(true,
                "raw_iron", 10, 1_000L, MARKT.mitLohnProzent(0), LOEHNE).ausgang());
    }

    @Test
    @DisplayName("40b-6 Spielershops, reine Verkaufsschilder und Ware ohne Lohn")
    void nichtBetroffenUndBlind() {
        assertEquals(Arbeitsriegel.Ausgang.NICHT_BETROFFEN, Arbeitsriegel.pruefe(false,
                "raw_iron", 10, 1_000L, MARKT, LOEHNE).ausgang());
        assertEquals(Arbeitsriegel.Ausgang.NICHT_BETROFFEN, Arbeitsriegel.pruefe(true,
                "raw_iron", 10, 0L, MARKT, LOEHNE).ausgang());
        assertEquals(Arbeitsriegel.Ausgang.NICHT_VERGLEICHBAR, Arbeitsriegel.pruefe(true,
                "elytra", 1, 1_000L, MARKT, LOEHNE).ausgang());
        assertEquals(Arbeitsriegel.Ausgang.NICHT_VERGLEICHBAR, Arbeitsriegel.pruefe(true,
                null, 1, 1_000L, MARKT, LOEHNE).ausgang());
    }

    @Test
    @DisplayName("40b-16 Ohne Lohn zum Vergleichen abgewiesen - ausser ausdruecklich freigegeben")
    void ohneLohnAbgewiesen() {
        // B40: Vorher war NICHT_VERGLEICHBAR erlaubt, und jede Ware ohne Lohn - auch
        // eine umbenannte (null) - trug jeden Preis.
        assertFalse(Arbeitsriegel.pruefe(true, "elytra", 1, 1_000L, MARKT, LOEHNE)
                .erlaubt());
        assertFalse(Arbeitsriegel.pruefe(true, null, 1, 1_000L, MARKT, LOEHNE).erlaubt());
        Marktwerte frei = MARKT.mitOhneLohn(Set.of("Elytra"));
        Arbeitsriegel.Urteil freigegeben = Arbeitsriegel.pruefe(true, "elytra", 1, 1_000L,
                frei, LOEHNE);
        assertEquals(Arbeitsriegel.Ausgang.FREIGEGEBEN, freigegeben.ausgang());
        assertTrue(freigegeben.erlaubt());
        // Eine Ware mit Besonderheit ist nie freigegeben, auch nicht ueber die Liste.
        assertFalse(Arbeitsriegel.pruefe(true, null, 1, 1_000L, frei, LOEHNE).erlaubt());
        // Steht ein Lohn, zaehlt die Freigabe nicht: der Vergleich geht vor.
        assertEquals(Arbeitsriegel.Ausgang.ZU_TEUER, Arbeitsriegel.pruefe(true, "raw_iron",
                10, 30L, MARKT.mitOhneLohn(Set.of("raw_iron")), LOEHNE).ausgang());
    }

    @Test
    @DisplayName("40b-17 Feldfruechte ab Werk: carrot kommt aus carrots, ein Wucherpreis faellt")
    void feldfruechteAbWerk() {
        Lohntafel bauer = Lohntafel.ausLoehnen(List.of(
                new Lohntafel.Lohn("bauer", Taetigkeit.ERNTEN, "carrots", 30L)));
        assertEquals(List.of("carrots"), Marktwerte.VORGABE.herkunft().get("carrot"));
        assertEquals(List.of("potatoes"), Marktwerte.VORGABE.herkunft().get("potato"));
        assertEquals(List.of("beetroots"), Marktwerte.VORGABE.herkunft().get("beetroot"));
        assertEquals(List.of("melon"), Marktwerte.VORGABE.herkunft().get("melon_slice"));
        assertEquals(List.of("cocoa"), Marktwerte.VORGABE.herkunft().get("cocoa_beans"));
        assertEquals(List.of("sweet_berry_bush"),
                Marktwerte.VORGABE.herkunft().get("sweet_berries"));
        // "64 carrot S 5000" aus dem Befund: 64 mal 30 Pfennige sind 19 Mark.
        Arbeitsriegel.Urteil wucher = Arbeitsriegel.pruefe(true, "carrot", 64, 5_000L,
                Marktwerte.VORGABE.mitGrundpreisen(Map.of()), bauer);
        assertEquals(Arbeitsriegel.Ausgang.ZU_TEUER, wucher.ausgang());
        assertEquals(19L, wucher.hoechsterPreis());
    }

    @Test
    @DisplayName("40b-7 Der Bericht zaehlt verglichene, blinde und nennt jeden Verstoss")
    void bericht() {
        List<String> zeilen = Arbeitsriegel.bericht(List.of(
                new Arbeitsriegel.Benannt("A", Arbeitsriegel.pruefe(true, "raw_iron", 10,
                        29L, MARKT, LOEHNE)),
                new Arbeitsriegel.Benannt("B", Arbeitsriegel.pruefe(true, "raw_iron", 10,
                        99L, MARKT, LOEHNE)),
                new Arbeitsriegel.Benannt("C", Arbeitsriegel.pruefe(true, "elytra", 1,
                        99L, MARKT, LOEHNE))), MARKT);

        assertEquals(3, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.get(0).contains("2 Ankaufschilder verglichen, 1 darueber, 1 ohne"
                + " Lohn"), zeilen.get(0));
        assertTrue(zeilen.get(1).startsWith("B zahlt mehr als die Arbeit: hoechstens 29"),
                zeilen.get(1));
        // B40: das blinde Schild steht mit Namen da, nicht nur als Zahl.
        assertTrue(zeilen.get(2).startsWith("C hat keinen Lohn zum Vergleichen"),
                zeilen.get(2));
    }

    @Test
    @DisplayName("40b-8 Die Herkunftstafel ab Werk nennt nur Gewinnungsquellen")
    void vorgabeHerkunft() {
        assertEquals(List.of("iron_ore", "deepslate_iron_ore"),
                Marktwerte.VORGABE.herkunft().get("raw_iron"));
        assertEquals(Marktwerte.VORGABE_LOHN_PROZENT, Marktwerte.VORGABE.lohnProzent());
    }
}
