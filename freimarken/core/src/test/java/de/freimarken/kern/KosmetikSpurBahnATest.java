package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pfeil-, Flug- und Reitspur im Kern [08.12.2026, E7, Bahn A Runde 2]: der Vorrang, die
 * Drossel je Art, die Merkliste der Geschosse und die Werte.
 */
@DisplayName("Spuren fuer Pfeil, Flug und Ritt - Kern (Bahn A)")
class KosmetikSpurBahnATest {

    private static final UUID ANNA = UUID.nameUUIDFromBytes("anna".getBytes());
    private static final UUID BERT = UUID.nameUUIDFromBytes("bert".getBytes());
    private static final Kosmetikposten.Laufspur FUNKEN =
            new Kosmetikposten.Laufspur(Kosmetikart.PFEILSPUR, "crit", Optional.empty());

    @Test
    @DisplayName("31ka-26 - je Bewegung genau eine Art: gleiten -> flug, sitzen -> reit,"
            + " sonst lauf; gleiten schlaegt sitzen")
    void vorrang() {
        assertEquals(Kosmetikart.LAUFSPUR, Spurregel.welcheArt(false, false));
        assertEquals(Kosmetikart.FLUGSPUR, Spurregel.welcheArt(true, false));
        assertEquals(Kosmetikart.REITSPUR, Spurregel.welcheArt(false, true));
        assertEquals(Kosmetikart.FLUGSPUR, Spurregel.welcheArt(true, true));
        assertNotEquals(Kosmetikart.LAUFSPUR, Spurregel.welcheArt(true, false),
                "beim Gleiten keine Laufspur");
    }

    @Test
    @DisplayName("31ka-27 - die Drossel nach dem Weg ist je Art getrennt; Weltwechsel ist"
            + " ein erster Punkt; vergiss raeumt")
    void drosselJeArt() {
        var merker = new Spurregel.Wegmerker();
        assertTrue(merker.weiter(ANNA, Kosmetikart.REITSPUR, "w", 0, 0, 0, 0.5));
        assertFalse(merker.weiter(ANNA, Kosmetikart.REITSPUR, "w", 0.3, 0, 0, 0.5),
                "0.3 Bloecke sind unter dem Mindestweg");
        // Dieselbe Stelle, andere Art: eigener erster Punkt.
        assertTrue(merker.weiter(ANNA, Kosmetikart.FLUGSPUR, "w", 0.3, 0, 0, 0.5));
        assertTrue(merker.weiter(ANNA, Kosmetikart.REITSPUR, "w", 0.6, 0, 0, 0.5),
                "0.6 ab dem letzten REIT-Punkt 0");
        assertFalse(merker.weiter(ANNA, Kosmetikart.FLUGSPUR, "w", 0.6, 0, 0, 0.5),
                "0.3 ab dem letzten FLUG-Punkt 0.3");
        assertTrue(merker.weiter(ANNA, Kosmetikart.FLUGSPUR, "anders", 0.6, 0, 0, 0.5));
        assertTrue(merker.weiter(BERT, Kosmetikart.REITSPUR, "w", 0, 0, 0, 0.5));
        assertEquals(2, merker.gemerkt());
        merker.vergiss(ANNA);
        assertEquals(1, merker.gemerkt());
        assertTrue(merker.weiter(ANNA, Kosmetikart.REITSPUR, "w", 0.6, 0, 0, 0.5));
    }

    @Test
    @DisplayName("31ka-28 - Merkliste: nur Spieler mit Pfeilspur; Ablauf nach"
            + " hoechstens-ticks; Treffer und Verlassen raeumen")
    void merkliste() {
        var liste = new Pfeilmerkliste();
        UUID pfeil1 = UUID.randomUUID();
        UUID pfeil2 = UUID.randomUUID();
        UUID pfeil3 = UUID.randomUUID();
        assertFalse(liste.merke(UUID.randomUUID(), Optional.empty(), Optional.of(FUNKEN), 0),
                "kein Spieler-Schuetze");
        assertFalse(liste.merke(UUID.randomUUID(), Optional.of(ANNA), Optional.empty(), 0),
                "Spieler ohne Pfeilspur");
        assertFalse(liste.merke(UUID.randomUUID(), Optional.of(ANNA), Optional.of(
                new Kosmetikposten.Laufspur("heart", Optional.empty())), 0),
                "eine Laufspur ist keine Pfeilspur");
        assertEquals(0, liste.groesse());
        assertTrue(liste.merke(pfeil1, Optional.of(ANNA), Optional.of(FUNKEN), 0));
        assertTrue(liste.merke(pfeil2, Optional.of(ANNA), Optional.of(FUNKEN), 50));
        assertTrue(liste.merke(pfeil3, Optional.of(BERT), Optional.of(FUNKEN), 50));
        assertEquals(3, liste.takt(100, 100).size(), "100 Ticks sind noch nicht zu lang");
        assertEquals(2, liste.takt(101, 100).size(), "pfeil1 ist abgelaufen");
        liste.vergiss(pfeil3);
        assertEquals(List.of(pfeil2), liste.takt(101, 100).stream()
                .map(Pfeilmerkliste.Eintrag::geschoss).toList());
        liste.verlasse(ANNA);
        assertEquals(0, liste.groesse());
    }

    @Test
    @DisplayName("31ka-29 - die Spur traegt ihre Art; eine Nicht-Spur-Art wirft; Werte"
            + " ausserhalb des Bereichs werfen mit dem Pfad")
    void werte() {
        assertEquals(Kosmetikart.LAUFSPUR,
                new Kosmetikposten.Laufspur("heart", Optional.empty()).art());
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikposten.Laufspur(
                Kosmetikart.TITEL, "heart", Optional.empty()));
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikposten("x",
                Kosmetikart.LAUFSPUR, 1L, Map.of(), FUNKEN), "Art und Merkmal passen nicht");
        var wurf = assertThrows(IllegalArgumentException.class,
                () -> new Kosmetikwerte.Pfeilspurwerte(2, 21, 100));
        assertTrue(wurf.getMessage().startsWith(Kosmetikwerte.PFAD_PFEILSPUR_TAKT),
                wurf.getMessage());
        assertThrows(IllegalArgumentException.class,
                () -> new Kosmetikwerte.Flugspurwerte(3, 4, 5.5));
        assertThrows(IllegalArgumentException.class,
                () -> new Kosmetikwerte.Reitspurwerte(2, 4, -0.1, true, Set.of()));
        assertTrue(Kosmetikart.PFEILSPUR.schluessel().length() <= 16);
        assertTrue(Kosmetikart.FLUGSPUR.istSpur() && Kosmetikart.REITSPUR.istSpur()
                && !Kosmetikart.FEUERWERK.istSpur());
    }

    @Test
    @DisplayName("31ka-30 - die Sternschnuppe: im Juli nicht kaufbar, im August schon;"
            + " alle vier neuen Posten in Goldmark und kaeuflich")
    void sternschnuppe() {
        Kosmetikposten stern = Kosmetikwerte.VORGABE.posten("pfeilspur-sternschnuppe")
                .orElseThrow();
        assertFalse(stern.kaufbarAm(LocalDate.of(2026, 7, 15)));
        assertEquals(OptionalInt.of(8), stern.wiederAb(LocalDate.of(2026, 7, 15)));
        assertTrue(stern.kaufbarAm(LocalDate.of(2026, 8, 1)));
        for (String name : List.of("pfeilspur-funken", "flugspur-wolke", "reitspur-staub",
                "pfeilspur-sternschnuppe")) {
            Kosmetikposten posten = Kosmetikwerte.VORGABE.posten(name).orElseThrow();
            assertTrue(posten.kaeuflich() && posten.preis() >= 5L, name);
            assertTrue(posten.art().istSpur() && posten.art() != Kosmetikart.LAUFSPUR, name);
        }
    }

    @Test
    @DisplayName("31ka-31 - das Namensbild: eine Spur allein ist nicht leer; alle vier"
            + " Spuren zusammen tragbar")
    void namensbild() {
        var auswahl = Map.of(Kosmetikart.PFEILSPUR, "pfeilspur-funken",
                Kosmetikart.FLUGSPUR, "flugspur-wolke", Kosmetikart.REITSPUR, "reitspur-staub",
                Kosmetikart.LAUFSPUR, "laufspur-herzen");
        Namensbild bild = Namensbild.aus(auswahl, Kosmetikwerte.VORGABE);
        assertEquals("crit", bild.merkmalDerSpur(Kosmetikart.PFEILSPUR).orElseThrow()
                .partikel());
        assertEquals("cloud", bild.merkmalDerSpur(Kosmetikart.FLUGSPUR).orElseThrow()
                .partikel());
        assertEquals(Optional.of("#8b6b4a"), bild.merkmalDerSpur(Kosmetikart.REITSPUR)
                .orElseThrow().farbe());
        assertEquals("heart", bild.merkmalDerSpur().orElseThrow().partikel());
        Namensbild nurPfeil = Namensbild.aus(Map.of(Kosmetikart.PFEILSPUR,
                "pfeilspur-funken"), Kosmetikwerte.VORGABE);
        assertFalse(nurPfeil.leer());
        // Unter der falschen Art angelegt: nicht gezeigt.
        assertTrue(Namensbild.aus(Map.of(Kosmetikart.FLUGSPUR, "pfeilspur-funken"),
                Kosmetikwerte.VORGABE).leer());
    }
}
