package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Blockort;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherTruhenbuch;
import de.freimarken.kern.Truhenzeile;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Truhenbuch: Doppeltruhe am Kastenrand [12.12.2026, A43]. */
@DisplayName("Truhenbuch Bahn A43")
class TruhenBahnA43Test {

    private static final UUID DIEB = new UUID(0L, 7L);
    private static final Instant T0 = Instant.parse("2026-12-12T10:00:00Z");
    private static final Quader KASTEN = new Quader(0, -64, 0, 5, 0, 5);
    /** Linke Haelfte einen Block VOR dem Kasten - die rechte liegt bei x=0 darin. */
    private static final Blockort LINKS_DRAUSSEN = new Blockort("freimarken:altfurt", -1, -60,
            2);
    /** Zwei Bloecke vor dem Kasten - keine Haelfte von irgendwas darin. */
    private static final Blockort WEIT_DRAUSSEN = new Blockort("freimarken:altfurt", -2, -60,
            2);

    /** Eine Welt, die fuer bestimmte Orte sagt: rechte Haelfte liegt im Kasten. */
    private static final class Welt implements Truhenrueckweg.Hand {
        final Map<Blockort, Integer> gelegt = new HashMap<>();
        final List<Blockort> gefragt = new ArrayList<>();
        final Set<Blockort> randhaelften;

        Welt(Set<Blockort> randhaelften) {
            this.randhaelften = randhaelften;
        }

        @Override
        public boolean lege(Blockort ort, String gestalt, int menge) {
            gelegt.merge(ort, menge, Integer::sum);
            return true;
        }

        @Override
        public int nimm(Blockort ort, String gestalt, int menge) {
            return menge;
        }

        @Override
        public boolean randhaelfte(Blockort ort, Quader kasten) {
            gefragt.add(ort);
            return randhaelften.contains(ort);
        }
    }

    private static Truhenrueckweg.Ergebnis lauf(SpeicherTruhenbuch buch, Welt welt) {
        return new Truhenrueckweg(buch, welt, Logger.getAnonymousLogger())
                .fuehre("freimarken:altfurt", KASTEN, T0, T0.plusSeconds(600), DIEB, 100,
                        "Probe");
    }

    @Test
    @DisplayName("43a-1: Doppeltruhe - liegt nur die rechte Haelfte im Kasten, rollt die"
            + " Zeile der linken trotzdem zurueck")
    void rechteHaelfteImKasten() {
        SpeicherTruhenbuch buch = new SpeicherTruhenbuch();
        buch.schreibe(List.of(Truhenzeile.neu(T0.plusSeconds(5), DIEB, LINKS_DRAUSSEN,
                "minecraft:diamond", "DIA", -12)));
        Welt welt = new Welt(Set.of(LINKS_DRAUSSEN));
        assertEquals(new Truhenrueckweg.Ergebnis(1, 0, 0, 0), lauf(buch, welt));
        assertEquals(12, welt.gelegt.get(LINKS_DRAUSSEN));
        assertEquals(new Truhenrueckweg.Ergebnis(0, 0, 0, 0), lauf(buch, welt),
                "Kein Dupe beim zweiten Lauf");
    }

    @Test
    @DisplayName("43a-2: Ein Einzelbehaelter am Rand bleibt draussen - die Zeile bleibt offen")
    void einzelbehaelterAmRandBleibtDraussen() {
        SpeicherTruhenbuch buch = new SpeicherTruhenbuch();
        buch.schreibe(List.of(Truhenzeile.neu(T0.plusSeconds(5), DIEB, LINKS_DRAUSSEN,
                "minecraft:diamond", "DIA", -12)));
        Welt welt = new Welt(Set.of());
        assertEquals(new Truhenrueckweg.Ergebnis(0, 0, 0, 0), lauf(buch, welt));
        assertTrue(welt.gelegt.isEmpty());
        assertEquals(List.of(LINKS_DRAUSSEN), welt.gefragt);
        assertEquals(1, buch.offene("freimarken:altfurt", new Quader(-1, -64, 0, 5, 0, 5), T0,
                T0.plusSeconds(600), null, 10).size(), "Die Zeile bleibt offen");
    }

    @Test
    @DisplayName("43a-4: Anzeige am Ort und Kastenrand fragen DIESELBE Hilfsmethode der Wache")
    void eineHilfsmethodeFuerDieDoppeltruhe() {
        String befehle = Quellen.text(Quellen.ordner().resolve("BlockBefehle.java"));
        String rueckweg = Quellen.text(Quellen.ordner().resolve("Truhenrueckweg.java"));
        assertTrue(befehle.contains("truhen.amOrt(truhenort,"), "Anzeige liest die linke"
                + " Haelfte");
        assertTrue(befehle.contains("Behaelterwache.haelften(block)"));
        assertTrue(rueckweg.contains("Behaelterwache.haelften("), "Kastenrand fragt die"
                + " Wache");
        String wache = Quellen.text(Quellen.ordner().resolve("Behaelterwache.java"));
        assertTrue(wache.contains("Block links = behaelterblock(behaelter.getInventory());"),
                "truhenort nimmt dieselbe Abbildung wie die Wache beim Oeffnen");
    }

    @Test
    @DisplayName("43a-5: Behaelter-Wesen (Lore, Esel, Kiste-Boot) - gezaehlt, aber immer"
            + " unsicher, also nur gemeldet")
    void wesenNurGemeldet() {
        String wache = Quellen.text(Quellen.ordner().resolve("Behaelterwache.java"));
        assertTrue(wache.contains("Entity wesen = block == null ? behaelterwesen(inventar)"
                + " : null;"), "Die Wache nimmt Wesen-Behaelter mit");
        int zweig = wache.indexOf("if (sitzung.wesen() != null) {");
        assertTrue(zweig > 0);
        String wesenZweig = wache.substring(zweig, wache.indexOf("} else {", zweig));
        assertTrue(wesenZweig.contains("zweifel = true;"), "Wesen-Zeilen sind unsicher - der"
                + " Rueckweg legt nichts an einen Ort, an dem das Wesen nicht mehr steht");
        for (String art : List.of("StorageMinecart", "HopperMinecart", "ChestBoat",
                "ChestedHorse")) {
            assertTrue(wache.contains("halter instanceof " + art), art);
        }
    }

    @Test
    @DisplayName("43a-3: Zwei Bloecke draussen wird gar nicht erst gelesen oder gefragt")
    void weitDraussenNieGefragt() {
        SpeicherTruhenbuch buch = new SpeicherTruhenbuch();
        buch.schreibe(List.of(Truhenzeile.neu(T0.plusSeconds(5), DIEB, WEIT_DRAUSSEN,
                "minecraft:diamond", "DIA", -12)));
        Welt welt = new Welt(Set.of(WEIT_DRAUSSEN));
        assertEquals(new Truhenrueckweg.Ergebnis(0, 0, 0, 0), lauf(buch, welt));
        assertTrue(welt.gefragt.isEmpty());
        assertTrue(welt.gelegt.isEmpty());
    }

    @Test
    @DisplayName("43a-6: Anzeige am Ort liest ALLE Haelften - Zeilen einer Truhe, die erst"
            + " spaeter zur rechten Haelfte wurde, bleiben sichtbar; neueste zuerst")
    void alleHaelftenZusammen() {
        Blockort links = new Blockort("freimarken:altfurt", 0, -60, 2);
        Blockort rechts = new Blockort("freimarken:altfurt", 1, -60, 2);
        Truhenzeile alt = Truhenzeile.neu(T0, DIEB, rechts, "minecraft:diamond", "DIA", -12);
        Truhenzeile mitte = Truhenzeile.neu(T0.plusSeconds(10), DIEB, links,
                "minecraft:dirt", "ERDE", 3);
        Truhenzeile neu = Truhenzeile.neu(T0.plusSeconds(20), DIEB, rechts,
                "minecraft:dirt", "ERDE", -1);
        assertEquals(List.of(neu, mitte, alt), Behaelterwache.zusammen(
                List.of(List.of(mitte), List.of(neu, alt)), 10));
        assertEquals(List.of(neu, mitte), Behaelterwache.zusammen(
                List.of(List.of(mitte), List.of(neu, alt)), 2), "Grenze je Abfrage gilt");
        String befehle = Quellen.text(Quellen.ordner().resolve("BlockBefehle.java"));
        assertTrue(befehle.contains("for (Blockort truhenort : Behaelterwache.haelften(block))"),
                "zeigeOrt liest jede Haelfte, nicht nur die linke");
        String wache = Quellen.text(Quellen.ordner().resolve("Behaelterwache.java"));
        int start = wache.indexOf("static List<Blockort> haelften(Block block)");
        String haelften = wache.substring(start, wache.indexOf("static List<Truhenzeile>"
                + " zusammen", start));
        assertTrue(haelften.contains("orte.add(selbst);"), "der eigene Ort zaehlt mit");
        assertTrue(haelften.contains("doppel.getRightSide()"), "die rechte Haelfte auch");
    }

    @Test
    @DisplayName("43a-7: Lore/Kiste-Boot zerschlagen oder verschwunden - die Wache schreibt"
            + " trotzdem, immer unsicher")
    void zerschlagenesWesenSchreibt() {
        String wache = Quellen.text(Quellen.ordner().resolve("Behaelterwache.java"));
        assertTrue(!wache.contains("if (!sitzung.wesen().isValid()) {"),
                "Ein verschwundenes Wesen bricht nicht mehr ohne Zeile ab");
        int start = wache.indexOf("void beimZerstoeren(VehicleDestroyEvent ereignis)");
        assertTrue(start > 0, "Zerschlagen einer Lore/eines Kiste-Boots wird erfasst");
        String zweig = wache.substring(start, wache.indexOf("private static Blockort"
                + " wesenort", start));
        assertTrue(zweig.contains("behaelterwesen(inventar) == null"),
                "nur Behaelter-Wesen (Lore mit Truhe/Trichter, Kiste-Boot)");
        assertTrue(zweig.contains("getAttacker() instanceof Player taeter"),
                "Taeter ist der Spieler, der zerschlaegt");
        assertTrue(zweig.contains("Truhenzeile.unsicher("), "immer unsicher - nur gemeldet");
        assertTrue(zweig.contains("-eintrag.getValue()"), "als Entnahme");
        assertTrue(zweig.indexOf("schreibe(wer, betrachter") < zweig.indexOf("getAttacker()"),
                "offene Ansichten werden vorher abgeschlossen - nichts doppelt");
        assertTrue(wache.contains("ignoreCancelled = true)\n    void beimZerstoeren"),
                "abgesagtes Zerschlagen schreibt nichts");
    }
}
