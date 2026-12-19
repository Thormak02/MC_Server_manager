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

    // ------------------------------------------------------------ die Aura [R55 A55]

    @Test
    @DisplayName("55a-1 - der Vorrang mit dem Stand: still zu Fuss -> Aura; gehen -> Laufspur;"
            + " still im Sattel oder im Gleitflug -> deren Spur, nie die Aura")
    void auraVorrang() {
        assertEquals(Kosmetikart.AURA, Spurregel.welcheArt(false, false, true));
        assertEquals(Kosmetikart.LAUFSPUR, Spurregel.welcheArt(false, false, false));
        // DIE GEGENRICHTUNG: Wer sitzt oder gleitet, bekommt auch still keine Aura.
        assertEquals(Kosmetikart.REITSPUR, Spurregel.welcheArt(false, true, true));
        assertEquals(Kosmetikart.FLUGSPUR, Spurregel.welcheArt(true, false, true));
        assertEquals(Kosmetikart.FLUGSPUR, Spurregel.welcheArt(true, true, true));
        // Die alte Frage ohne Stand bleibt, wie sie war - die Spurwache stellt sie.
        assertEquals(Kosmetikart.LAUFSPUR, Spurregel.welcheArt(false, false));
        assertTrue(Kosmetikart.AURA.istSpur(), "die Aura beschreibt Partikel und Farbe");
        assertEquals(Kosmetikart.Traeger.SPIELER, Kosmetikart.AURA.traeger());
        assertFalse(Kosmetikart.AURA.wirktDurchBesitz(), "sie wirkt durch Anlegen");
    }

    @Test
    @DisplayName("55a-2 - der Stillstand: erst der zweite Takt am selben Ort zaehlt, die Zeit"
            + " ab Ankunft; ein Schritt, ein Weltwechsel beginnen neu, ein Wackeln nicht")
    void stillstand() {
        var merker = new Spurregel.Stillstandmerker();
        assertFalse(merker.stehtStill(ANNA, "w", 0, 64, 0, 1_000L, 1_000L),
                "der erste Blick ist kein Stillstand");
        assertFalse(merker.stehtStill(ANNA, "w", 0, 64, 0, 1_999L, 1_000L), "999 ms");
        assertTrue(merker.stehtStill(ANNA, "w", 0, 64, 0, 2_000L, 1_000L), "1000 ms");
        assertTrue(merker.stehtStill(ANNA, "w", 0.05, 64, 0.05, 2_500L, 1_000L),
                "ein Wackeln unter einem Zehntel Block ist Stillstand");
        // EIN SCHRITT beginnt neu - auch nach oben (Springen).
        assertFalse(merker.stehtStill(ANNA, "w", 0, 64.5, 0, 3_000L, 1_000L));
        assertFalse(merker.stehtStill(ANNA, "w", 0, 64.5, 0, 3_999L, 1_000L));
        assertTrue(merker.stehtStill(ANNA, "w", 0, 64.5, 0, 4_000L, 1_000L));
        // EIN WELTWECHSEL an dieselben Zahlen beginnt ebenso neu.
        assertFalse(merker.stehtStill(ANNA, "v", 0, 64.5, 0, 9_000L, 1_000L));
        // Schleichendes Wandern zaehlt am Ende doch: gemessen wird ab dem Ort der Ankunft.
        assertTrue(merker.stehtStill(ANNA, "v", 0.08, 64.5, 0, 9_500L, 0L),
                "0,08 vom Ankunftsort ist noch Stillstand");
        assertFalse(merker.stehtStill(ANNA, "v", 0.16, 64.5, 0, 9_600L, 0L),
                "0,16 vom Ankunftsort ist ein Schritt, auch in kleinen Stuecken");
        // stillstand-ms 0: der erste Takt, der ihn still sieht.
        assertTrue(merker.stehtStill(ANNA, "v", 0.16, 64.5, 0, 9_600L, 0L));
        // Je Spieler getrennt, und wer geht, wird vergessen.
        assertFalse(merker.stehtStill(BERT, "w", 0, 64, 0, 9_600L, 0L));
        assertEquals(2, merker.gemerkt());
        merker.vergiss(ANNA);
        assertEquals(1, merker.gemerkt());
        assertFalse(merker.stehtStill(ANNA, "v", 0.16, 64.5, 0, 9_700L, 0L),
                "nach dem Vergessen wieder der erste Blick");
    }

    @Test
    @DisplayName("55a-3 - die Aurawerte: anzahl 1..10, takt-ticks 1..20, stillstand-ms"
            + " 0..10000; ab Werk 4, 10, 1000; die Klage nennt den Pfad")
    void aurawerte() {
        assertEquals(new Kosmetikwerte.Aurawerte(4, 10, 1000), Kosmetikwerte.VORGABE_AURA);
        assertEquals(Kosmetikwerte.VORGABE_AURA, Kosmetikwerte.VORGABE.aura());
        for (int[] gut : new int[][] {{1, 1, 0}, {10, 20, 10_000}}) {
            new Kosmetikwerte.Aurawerte(gut[0], gut[1], gut[2]);
        }
        for (int[] falsch : new int[][] {{0, 10, 1000}, {11, 10, 1000}, {4, 0, 1000},
                {4, 21, 1000}, {4, 10, -1}, {4, 10, 10_001}}) {
            var wurf = assertThrows(IllegalArgumentException.class,
                    () -> new Kosmetikwerte.Aurawerte(falsch[0], falsch[1], falsch[2]));
            assertTrue(wurf.getMessage().startsWith(Kosmetikwerte.PFAD_KOSMETIK + ".aura."),
                    wurf.getMessage());
        }
        assertEquals("muenzhaus.kosmetik.aura.stillstand-ms",
                Kosmetikwerte.PFAD_AURA_STILLSTAND);
        // Wer nur die drei Spuren kennt, bekommt die Aura ab Werk dazu.
        var ohneAura = new Kosmetikwerte(List.of(), Kosmetikwerte.VORGABE.anzeige(),
                Kosmetikwerte.VORGABE.spur(), Kosmetikwerte.VORGABE.feuerwerk(),
                Kosmetikwerte.VORGABE.karte(), Kosmetikwerte.VORGABE_PFEILSPUR,
                Kosmetikwerte.VORGABE_FLUGSPUR, Kosmetikwerte.VORGABE_REITSPUR);
        assertEquals(Kosmetikwerte.VORGABE_AURA, ohneAura.aura());
        assertEquals(Kosmetikwerte.VORGABE_AURA, ohneAura.mitPosten(List.of()).aura());
    }

    @Test
    @DisplayName("55a-4 - der Kreis: gleich verteilt im Halbmesser, je Takt ein Sechzehntel"
            + " weiter; einen Partikel ausserhalb gibt es nicht")
    void kreis() {
        double[][] erwartet = {{0.6, 0}, {0, 0.6}, {-0.6, 0}, {0, -0.6}};
        for (int nummer = 0; nummer < 4; nummer++) {
            double[] punkt = Spurregel.auraVersatz(nummer, 4, 0);
            assertEquals(erwartet[nummer][0], punkt[0], 1e-9, "x von " + nummer);
            assertEquals(erwartet[nummer][1], punkt[1], 1e-9, "z von " + nummer);
        }
        double[] gedreht = Spurregel.auraVersatz(0, 4, 1);
        assertEquals(0.6 * Math.cos(Math.PI / 8), gedreht[0], 1e-9);
        assertEquals(0.6 * Math.sin(Math.PI / 8), gedreht[1], 1e-9);
        for (int nummer = 0; nummer < 7; nummer++) {
            double[] punkt = Spurregel.auraVersatz(nummer, 7, 5);
            assertEquals(0.6, Math.hypot(punkt[0], punkt[1]), 1e-9, "auf dem Kreis");
        }
        assertEquals(1.0, Spurregel.AURA_HOEHE, "auf Hoehe des Rumpfes");
        assertThrows(IllegalArgumentException.class, () -> Spurregel.auraVersatz(4, 4, 0));
        assertThrows(IllegalArgumentException.class, () -> Spurregel.auraVersatz(0, 0, 0));
    }

    @Test
    @DisplayName("55a-5 - der Posten aura-funken: Aura, 5 Goldmark wie die Laufspur, kaeuflich,"
            + " in KEINER Leihe; im Namensbild allein nicht leer")
    void auraPosten() {
        Kosmetikposten funken = Kosmetikwerte.VORGABE.posten("aura-funken").orElseThrow();
        assertEquals(Kosmetikart.AURA, funken.art());
        assertEquals(Kosmetikwerte.VORGABE.posten("laufspur-herzen").orElseThrow().preis(),
                funken.preis(), "zum Preis der Laufspur");
        assertEquals(5L, funken.preis());
        assertTrue(funken.kaeuflich() && funken.ganzjaehrig() && !funken.nurMitglied());
        assertEquals(new Kosmetikposten.Laufspur(Kosmetikart.AURA, "electric_spark",
                Optional.empty()), funken.merkmal());
        for (Mitgliedswerte.Stufe stufe : Mitgliedswerte.VORGABE.stufen()) {
            assertFalse(stufe.leihe().contains("aura-funken"),
                    "nicht automatisch im Buendel " + stufe.name());
        }
        Namensbild bild = Namensbild.aus(Map.of(Kosmetikart.AURA, "aura-funken"),
                Kosmetikwerte.VORGABE);
        assertFalse(bild.leer());
        assertEquals("electric_spark", bild.merkmalDerSpur(Kosmetikart.AURA).orElseThrow()
                .partikel());
        assertTrue(bild.merkmalDerSpur().isEmpty(), "keine Laufspur dazu");
        // Unter der falschen Art angelegt: nicht gezeigt.
        assertTrue(Namensbild.aus(Map.of(Kosmetikart.LAUFSPUR, "aura-funken"),
                Kosmetikwerte.VORGABE).leer());
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikposten("aura-x",
                Kosmetikart.AURA, 5L, Map.of(), FUNKEN), "Art und Merkmal passen nicht");
    }
}
