package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.freimarken.kern.Blockort;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherTruhenbuch;
import de.freimarken.kern.Truhenzeile;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Truhenbuch des Blockbuchs [12.12.2026, G42]. */
@DisplayName("Truhenbuch Bahn G42")
class TruhenBahnG42Test {

    private static final UUID DIEB = new UUID(0L, 7L);
    private static final Instant T0 = Instant.parse("2026-12-12T10:00:00Z");
    private static final Blockort TRUHE = new Blockort("freimarken:altfurt", 1, -60, 1);
    private static final Quader KASTEN = new Quader(0, -64, 0, 5, 0, 5);

    /** Ein Behaelter je Ort, Inhalt je Gestalt; platz = wie viel hineinpasst. */
    private static final class Welt implements Truhenrueckweg.Hand {
        final Map<String, Integer> inhalt = new HashMap<>();
        boolean behaelterDa = true;
        int platz = 1000;

        @Override
        public boolean lege(Blockort ort, String gestalt, int menge) {
            if (!behaelterDa || platz < menge) {
                return false;
            }
            inhalt.merge(gestalt, menge, Integer::sum);
            platz -= menge;
            return true;
        }

        @Override
        public int nimm(Blockort ort, String gestalt, int menge) {
            if (!behaelterDa) {
                return -1;
            }
            int da = inhalt.getOrDefault(gestalt, 0);
            int weg = Math.min(da, menge);
            inhalt.put(gestalt, da - weg);
            return weg;
        }
    }

    private static Truhenrueckweg.Ergebnis lauf(SpeicherTruhenbuch buch, Welt welt) {
        return new Truhenrueckweg(buch, welt, Logger.getAnonymousLogger())
                .fuehre(TRUHE.welt(), KASTEN, T0, T0.plusSeconds(600), DIEB, 100, "Probe");
    }

    @Test
    @DisplayName("42g-3: Entnommenes kommt genau einmal zurueck - der zweite Lauf ist leer")
    void entnommenEinmal() {
        SpeicherTruhenbuch buch = new SpeicherTruhenbuch();
        buch.schreibe(List.of(Truhenzeile.neu(T0.plusSeconds(5), DIEB, TRUHE,
                "minecraft:diamond", "DIA", -12)));
        Welt welt = new Welt();
        assertEquals(new Truhenrueckweg.Ergebnis(1, 0, 0, 0), lauf(buch, welt));
        assertEquals(12, welt.inhalt.get("DIA"));
        assertEquals(new Truhenrueckweg.Ergebnis(0, 0, 0, 0), lauf(buch, welt));
        assertEquals(12, welt.inhalt.get("DIA"), "Kein Dupe beim zweiten Lauf");
    }

    @Test
    @DisplayName("42g-4: Eingelegtes nur soweit noch da; fehlt der Behaelter, bleibt die Zeile offen")
    void eingelegtNurWasDaIst() {
        SpeicherTruhenbuch buch = new SpeicherTruhenbuch();
        buch.schreibe(List.of(Truhenzeile.neu(T0.plusSeconds(5), DIEB, TRUHE,
                "minecraft:dirt", "ERDE", 20)));
        Welt welt = new Welt();
        welt.behaelterDa = false;
        assertEquals(new Truhenrueckweg.Ergebnis(0, 0, 1, 0), lauf(buch, welt));
        welt.behaelterDa = true;
        welt.inhalt.put("ERDE", 8);
        assertEquals(new Truhenrueckweg.Ergebnis(0, 1, 0, 0), lauf(buch, welt));
        assertEquals(0, welt.inhalt.get("ERDE"));
        assertEquals(new Truhenrueckweg.Ergebnis(0, 0, 0, 0), lauf(buch, welt));
    }

    @Test
    @DisplayName("42g-5: Kein Platz - nichts gelegt, Zeile bleibt offen fuer spaeter")
    void keinPlatz() {
        SpeicherTruhenbuch buch = new SpeicherTruhenbuch();
        buch.schreibe(List.of(Truhenzeile.neu(T0.plusSeconds(5), DIEB, TRUHE,
                "minecraft:diamond", "DIA", -12)));
        Welt welt = new Welt();
        welt.platz = 5;
        assertEquals(new Truhenrueckweg.Ergebnis(0, 0, 1, 0), lauf(buch, welt));
        assertEquals(null, welt.inhalt.get("DIA"));
        welt.platz = 100;
        assertEquals(new Truhenrueckweg.Ergebnis(1, 0, 0, 0), lauf(buch, welt));
    }

    @Test
    @DisplayName("42g-6: Ueber der Grenze geschieht nichts")
    void zuViele() {
        SpeicherTruhenbuch buch = new SpeicherTruhenbuch();
        buch.schreibe(List.of(
                Truhenzeile.neu(T0.plusSeconds(1), DIEB, TRUHE, "minecraft:a", "A", -1),
                Truhenzeile.neu(T0.plusSeconds(2), DIEB, TRUHE, "minecraft:b", "B", -1)));
        Welt welt = new Welt();
        Truhenrueckweg.Ergebnis ergebnis = new Truhenrueckweg(buch, welt,
                Logger.getAnonymousLogger()).fuehre(TRUHE.welt(), KASTEN, T0,
                T0.plusSeconds(600), null, 1, "Probe");
        assertEquals(2, ergebnis.zuViele());
        assertEquals(0, welt.inhalt.size());
    }

    @Test
    @DisplayName("42g-7: Das Blockbuch sammelt Truhenzeilen und gibt sie im selben Takt ab")
    void sammeltImTakt() {
        SpeicherTruhenbuch truhen = new SpeicherTruhenbuch();
        Blockbuch buch = new Blockbuch(new de.freimarken.kern.SpeicherBlockbuch(), truhen,
                Logger.getAnonymousLogger());
        buch.merke(Truhenzeile.neu(T0, DIEB, TRUHE, "minecraft:diamond", "DIA", -3));
        assertEquals(0, truhen.amOrt(TRUHE, 10).size());
        buch.gibAb();
        assertEquals(1, truhen.amOrt(TRUHE, 10).size());
    }

    @Test
    @DisplayName("42g-8: Ohne Spielerfilter nichts zurueck, auch keine Einlage - nur Meldung")
    void ohneSpielerKeineEntnahme() {
        SpeicherTruhenbuch buch = new SpeicherTruhenbuch();
        buch.schreibe(List.of(
                Truhenzeile.neu(T0.plusSeconds(5), DIEB, TRUHE, "minecraft:diamond", "DIA",
                        -64),
                Truhenzeile.neu(T0.plusSeconds(6), DIEB, TRUHE, "minecraft:dirt", "ERDE", 3)));
        Welt welt = new Welt();
        welt.inhalt.put("ERDE", 3);
        Truhenrueckweg.Ergebnis ergebnis = new Truhenrueckweg(buch, welt,
                Logger.getAnonymousLogger()).fuehre(TRUHE.welt(), KASTEN, T0,
                T0.plusSeconds(600), null, 100, "Probe");
        assertEquals(new Truhenrueckweg.Ergebnis(0, 0, 0, 0, 2), ergebnis);
        assertEquals(null, welt.inhalt.get("DIA"), "Eigene Entnahme - kein Dupe");
        assertEquals(3, welt.inhalt.get("ERDE"),
                "Ohne Spieler bleibt auch die Einlage - sie kann zurueckgelegte eigene Ware sein");
        assertEquals(new Truhenrueckweg.Ergebnis(2, 0, 0, 0), lauf(buch, welt),
                "Beide blieben offen - mit Spieler laufen sie spaeter");
        assertEquals(64, welt.inhalt.get("DIA"));
        assertEquals(0, welt.inhalt.get("ERDE"));
    }

    @Test
    @DisplayName("42g-9: Unsichere Entnahme (zweiter Betrachter) nie zurueck")
    void unsicherNieZurueck() {
        UUID zweiter = new UUID(0L, 8L);
        String ware = Truhenzeile.unsicher("minecraft:diamond");
        SpeicherTruhenbuch buch = new SpeicherTruhenbuch();
        buch.schreibe(List.of(
                Truhenzeile.neu(T0.plusSeconds(5), zweiter, TRUHE, ware, "DIA", -64),
                Truhenzeile.neu(T0.plusSeconds(6), DIEB, TRUHE, ware, "DIA", -64)));
        Welt welt = new Welt();
        assertEquals(new Truhenrueckweg.Ergebnis(0, 0, 0, 0, 1), lauf(buch, welt));
        assertEquals(null, welt.inhalt.get("DIA"), "Keine 128 statt 64");
        assertEquals(ware, Truhenzeile.unsicher(ware), "Die Marke steht nur einmal");
    }

    @Test
    @DisplayName("42g-10: Ohne Spiegel im Spielerinventar unsicher")
    void spiegel() {
        Map<String, Integer> truhe = Map.of("DIA", -64);
        assertEquals(true, Behaelterwache.stimmig(truhe, Map.of(), Map.of("DIA", 64)));
        assertEquals(false, Behaelterwache.stimmig(truhe, Map.of(), Map.of()),
                "Ein anderer hat genommen - nicht diesem Spieler zurechnen");
        assertEquals(false, Behaelterwache.stimmig(truhe, Map.of(), Map.of("DIA", 32)),
                "Halb Trichter, halb Spieler");
        assertEquals(true, Behaelterwache.stimmig(Map.of("ERDE", 5),
                Map.of("ERDE", 9), Map.of("ERDE", 4)));
    }

    @Test
    @DisplayName("42g-n7: Unsichere Einlage bleibt auch mit Spieler liegen - nur Meldung")
    void unsichereEinlageBleibt() {
        String ware = Truhenzeile.unsicher("minecraft:diamond");
        SpeicherTruhenbuch buch = new SpeicherTruhenbuch();
        buch.schreibe(List.of(Truhenzeile.neu(T0.plusSeconds(5), DIEB, TRUHE, ware, "DIA",
                5)));
        Welt welt = new Welt();
        welt.inhalt.put("DIA", 5);
        assertEquals(new Truhenrueckweg.Ergebnis(0, 0, 0, 0, 1), lauf(buch, welt));
        assertEquals(5, welt.inhalt.get("DIA"), "Trichterware gehoert nicht sicher dem Spieler");
    }

    /** Zaehlt die Ablage-Aufrufe; sonst wie das Speicherbuch. */
    private static final class Zaehlbuch implements de.freimarken.kern.Truhenbuchablage {
        final SpeicherTruhenbuch innen = new SpeicherTruhenbuch();
        int merken;
        int freigeben;

        @Override
        public int schreibe(List<Truhenzeile> zeilen) {
            return innen.schreibe(zeilen);
        }

        @Override
        public List<Truhenzeile> amOrt(Blockort ort, int hoechstens) {
            return innen.amOrt(ort, hoechstens);
        }

        @Override
        public List<Truhenzeile> vonSpieler(UUID spieler, int hoechstens) {
            return innen.vonSpieler(spieler, hoechstens);
        }

        @Override
        public int raeumeAuf(Instant aelterAls, int hoechstens) {
            return innen.raeumeAuf(aelterAls, hoechstens);
        }

        @Override
        public List<Truhenzeile> offene(String welt, Quader kasten, Instant von, Instant bis,
                                        UUID spieler, int hoechstens) {
            return innen.offene(welt, kasten, von, bis, spieler, hoechstens);
        }

        @Override
        public List<Long> merkeZurueckgenommen(List<Long> nummern) {
            merken++;
            return innen.merkeZurueckgenommen(nummern);
        }

        @Override
        public void gibFrei(List<Long> nummern) {
            freigeben++;
            innen.gibFrei(nummern);
        }
    }

    @Test
    @DisplayName("42g-n8: Ein Merk- und ein Freigabeaufruf je Lauf, nicht je Zeile")
    void gebuendelt() {
        Zaehlbuch buch = new Zaehlbuch();
        buch.schreibe(List.of(
                Truhenzeile.neu(T0.plusSeconds(1), DIEB, TRUHE, "minecraft:a", "A", -1),
                Truhenzeile.neu(T0.plusSeconds(2), DIEB, TRUHE, "minecraft:b", "B", -1),
                Truhenzeile.neu(T0.plusSeconds(3), DIEB, TRUHE, "minecraft:c", "C", 1)));
        Welt welt = new Welt();
        welt.behaelterDa = false;
        Truhenrueckweg.Ergebnis ergebnis = new Truhenrueckweg(buch, welt,
                Logger.getAnonymousLogger()).fuehre(TRUHE.welt(), KASTEN, T0,
                T0.plusSeconds(600), DIEB, 100, "Probe");
        assertEquals(new Truhenrueckweg.Ergebnis(0, 0, 3, 0), ergebnis);
        assertEquals(1, buch.merken, "alle Kandidaten in EINEM Aufruf gemerkt");
        assertEquals(1, buch.freigeben, "alle Fehlschlaege in EINEM Aufruf freigegeben");
        assertEquals(3, buch.offene(TRUHE.welt(), KASTEN, T0, T0.plusSeconds(600), null, 10)
                .size(), "alle wieder offen");
    }
}
