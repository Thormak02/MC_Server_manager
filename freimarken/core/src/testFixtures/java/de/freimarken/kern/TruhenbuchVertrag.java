package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Was JEDE Truhenbuchablage halten muss [12.12.2026, G42]. */
public abstract class TruhenbuchVertrag {

    /** Die gepruefte Ablage - leer zu Beginn jeder Probe. */
    protected abstract Truhenbuchablage ablage();

    private static final UUID ANNA = new UUID(0L, 42L);
    private static final UUID BERT = new UUID(0L, 43L);
    private static final Instant T0 = Instant.parse("2026-12-12T10:00:00Z");
    private static final Blockort TRUHE = new Blockort("freimarken:altfurt", 5, -60, 7);
    private static final Quader KASTEN = new Quader(0, -64, 0, 10, 0, 10);

    private static Truhenzeile zeile(UUID wer, int sekunde, int menge) {
        return Truhenzeile.neu(T0.plusSeconds(sekunde), wer, TRUHE, "minecraft:diamond",
                "R0VTVEFMVA==", menge);
    }

    @Test
    @DisplayName("42g-v1: Schreiben und Lesen am Ort, neueste zuerst, mit Grenze")
    void amOrtNeuesteZuerst() {
        Truhenbuchablage ablage = ablage();
        assertEquals(3, ablage.schreibe(List.of(zeile(ANNA, 1, 5), zeile(BERT, 2, -3),
                zeile(ANNA, 3, 1))));
        List<Truhenzeile> gelesen = ablage.amOrt(TRUHE, 2);
        assertEquals(2, gelesen.size());
        assertEquals(1, gelesen.get(0).menge());
        assertEquals(-3, gelesen.get(1).menge());
        assertEquals("R0VTVEFMVA==", gelesen.get(0).gestalt());
        assertEquals(2, ablage.vonSpieler(ANNA, 10).size());
    }

    @Test
    @DisplayName("42g-v2: Offene aelteste zuerst, nach Spieler gefiltert, jede Zeile nur einmal gemerkt")
    void offeneUndMerken() {
        Truhenbuchablage ablage = ablage();
        ablage.schreibe(List.of(zeile(ANNA, 1, 5), zeile(BERT, 2, -3), zeile(ANNA, 3, -1)));
        List<Truhenzeile> anna = ablage.offene(TRUHE.welt(), KASTEN, T0, T0.plusSeconds(60),
                ANNA, 10);
        assertEquals(2, anna.size());
        assertEquals(5, anna.get(0).menge());
        assertEquals(3, ablage.offene(TRUHE.welt(), KASTEN, T0, T0.plusSeconds(60), null,
                10).size());
        List<Long> nummern = List.of(anna.get(0).id(), anna.get(1).id());
        assertEquals(nummern, ablage.merkeZurueckgenommen(nummern));
        assertTrue(ablage.merkeZurueckgenommen(nummern).isEmpty(),
                "Ein zweites Merken stellt nichts mehr um - sonst rollte die Ware doppelt");
        assertEquals(1, ablage.offene(TRUHE.welt(), KASTEN, T0, T0.plusSeconds(60), null,
                10).size());
        ablage.gibFrei(List.of());
        ablage.gibFrei(List.of(anna.get(0).id()));
        assertEquals(2, ablage.offene(TRUHE.welt(), KASTEN, T0, T0.plusSeconds(60), null,
                10).size());
    }

    @Test
    @DisplayName("43a-v1: Viele Nummern auf einmal - jede genau einmal, in Anfragereihenfolge")
    void merktVieleAufEinmal() {
        Truhenbuchablage ablage = ablage();
        java.util.ArrayList<Truhenzeile> neu = new java.util.ArrayList<>();
        for (int i = 0; i < 1100; i++) {
            neu.add(zeile(ANNA, i, 1));
        }
        assertEquals(1100, ablage.schreibe(neu));
        List<Truhenzeile> offen = ablage.offene(TRUHE.welt(), KASTEN, T0,
                T0.plusSeconds(2000), null, 2000);
        assertEquals(1100, offen.size());
        java.util.ArrayList<Long> alle = new java.util.ArrayList<>();
        for (int i = offen.size() - 1; i >= 0; i--) {
            alle.add(offen.get(i).id());
        }
        // Ein Teil ist schon gemerkt: der zweite Lauf darf ihn nicht noch einmal melden.
        List<Long> vorab = List.copyOf(alle.subList(300, 700));
        assertEquals(vorab, ablage.merkeZurueckgenommen(vorab));
        java.util.ArrayList<Long> anfrage = new java.util.ArrayList<>(alle);
        anfrage.add(alle.get(0));
        anfrage.add(Long.MAX_VALUE - 7);
        java.util.ArrayList<Long> erwartet = new java.util.ArrayList<>(alle.subList(0, 300));
        erwartet.addAll(alle.subList(700, 1100));
        assertEquals(erwartet, ablage.merkeZurueckgenommen(anfrage),
                "Nur die von diesem Aufruf umgestellten Nummern, jede einmal, in Reihenfolge");
        assertTrue(ablage.offene(TRUHE.welt(), KASTEN, T0, T0.plusSeconds(2000), null,
                10).isEmpty());
    }

    @Test
    @DisplayName("42g-v3: Aufraeumen loescht nur Altes und hoechstens den Happen")
    void raeumtAuf() {
        Truhenbuchablage ablage = ablage();
        ablage.schreibe(List.of(zeile(ANNA, 1, 5), zeile(ANNA, 2, 5), zeile(ANNA, 100, 5)));
        assertEquals(1, ablage.raeumeAuf(T0.plusSeconds(50), 1));
        assertEquals(1, ablage.raeumeAuf(T0.plusSeconds(50), 10));
        assertEquals(0, ablage.raeumeAuf(T0.plusSeconds(50), 10));
        assertEquals(1, ablage.amOrt(TRUHE, 10).size());
    }

    @Test
    @DisplayName("43a-n13v: Am Ort getrennt nach Taeter - Trichterzeilen (NIEMAND) und"
            + " Spielerzeilen je mit eigener Grenze, neueste zuerst")
    void amOrtGetrennt() {
        Truhenbuchablage ablage = ablage();
        Truhenzeile dieb = zeile(ANNA, 1, -64);
        List<Truhenzeile> neu = new java.util.ArrayList<>();
        neu.add(dieb);
        for (int i = 0; i < 12; i++) {
            neu.add(Truhenzeile.neu(T0.plusSeconds(10 + i), Blockzeile.NIEMAND, TRUHE,
                    Truhenzeile.unsicher("trichter/minecraft:diamond"), "R0VTVEFMVA==", -3));
        }
        neu.add(Truhenzeile.neu(T0.plusSeconds(5), BERT,
                new Blockort("freimarken:altfurt", 6, -60, 7), "minecraft:dirt", "R0VTVEFMVA==", -1));
        ablage.schreibe(neu);
        List<Truhenzeile> spieler = ablage.amOrt(TRUHE, 10, false);
        assertEquals(1, spieler.size(), "nur der Dieb, nicht der Nachbarort");
        assertEquals(ANNA, spieler.get(0).spieler());
        assertEquals(-64, spieler.get(0).menge());
        List<Truhenzeile> trichter = ablage.amOrt(TRUHE, 10, true);
        assertEquals(10, trichter.size(), "eigene Grenze");
        assertTrue(trichter.stream().allMatch(z -> z.spieler().equals(Blockzeile.NIEMAND)));
        assertEquals(T0.plusSeconds(21), trichter.get(0).zeitpunkt(), "neueste zuerst");
        assertEquals(10, ablage.amOrt(TRUHE, 10).size());
        assertTrue(ablage.amOrt(TRUHE, 10).stream().noneMatch(z -> z.spieler().equals(ANNA)),
                "gemeinsam faellt der Dieb heraus - darum getrennt");
    }
}
