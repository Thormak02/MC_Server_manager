package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Rundgang;
import de.freimarken.kern.Rundgangsweg;
import de.freimarken.kern.SpeicherRundgang;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Spur von {@code /weg} - Start, Takt, Ankunft, und die ruhende Rundgangsspur. */
@DisplayName("Die Wegfuehrung")
class WegfuehrungTest {

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private World altfurt;
    private Rundgang rundgang;
    private Rundgangsprobe.Hand hand;
    private final List<Player> anwesend = new ArrayList<>();
    private final List<Component> annaLas = new ArrayList<>();
    private Spielerprobe anna;
    private Rundgangsfuehrung rundgangsfuehrung;
    private Wegfuehrung weg;

    @BeforeEach
    void aufbauen() {
        altfurt = Serverprobe.welt("freimarken:altfurt");
        rundgang = Rundgangsprobe.rundgang(new SpeicherRundgang());
        hand = new Rundgangsprobe.Hand();
        anwesend.clear();
        annaLas.clear();
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1)).inWelt(altfurt)
                .anOrt(new Location(altfurt, 2.5, -60, 0.5)).schreibtNach(annaLas);
        rundgangsfuehrung = new Rundgangsfuehrung(rundgang, Rundgangsprobe.wege(),
                Fuehrungswerte.VORGABE, () -> anwesend, Rundgangsprobe.sprache(), hand,
                Logger.getLogger("WegfuehrungTest"));
        weg = new Wegfuehrung(WegProbe.ziele(), Fuehrungswerte.VORGABE, () -> anwesend,
                WegProbe.sprache(), hand, rundgangsfuehrung,
                Logger.getLogger("WegfuehrungTest"));
    }

    @Test
    @DisplayName("1 - die Spur kommt in der Zielfarbe, mit Anzeige und Rest entlang des Baums")
    void spurInZielfarbe() {
        anwesend.add(anna.spieler());

        assertEquals(Wegfuehrung.Start.LOS, weg.starte(anna.spieler(), "kornmark"));
        weg.imTakt();

        assertEquals("#ffd84a", hand.farben.get(anna.kennung()));
        assertEquals(new Rundgangsweg.Ort(2.5, -59.7, 0.5),
                hand.spuren.get(anna.kennung()).get(0));
        assertEquals(8, hand.spuren.get(anna.kennung()).size());
        assertEquals("&#c6a15bWeg&#6e7a82 - &#edf1f3Kornmark&#6e7a82 - noch 18 m",
                hand.balkenBild(anna.kennung()));
        // Auch die Anzeige in der Zielfarbe - nicht im Gelb des Rundgangs.
        assertEquals("#ffd84a", hand.balkenfarben.get(anna.kennung()));
    }

    @Test
    @DisplayName("2 - ohne eigene Farbe gilt die Spur der Fuehrung")
    void ohneFarbe() {
        anwesend.add(anna.spieler());

        weg.starte(anna.spieler(), "MARKT");
        weg.imTakt();

        assertFalse(hand.farben.containsKey(anna.kennung()));
        assertFalse(hand.balkenfarben.containsKey(anna.kennung()));
        assertEquals(new Rundgangsweg.Ort(2.5, -59.7, 0.5),
                hand.spuren.get(anna.kennung()).get(0));
        assertEquals(new Rundgangsweg.Ort(0.5, -59.7, 0.5),
                hand.spuren.get(anna.kennung()).get(1));
    }

    @Test
    @DisplayName("3 - waehrend /weg laeuft ruht die Rundgangsspur, danach kommt sie zurueck")
    void rundgangRuht() {
        anwesend.add(anna.spieler());
        rundgangsfuehrung.imTakt();
        assertTrue(hand.balkenBild(anna.kennung()).contains("Rundgang 1/3"));

        weg.starte(anna.spieler(), "kornmark");
        rundgangsfuehrung.imTakt();
        weg.imTakt();
        rundgangsfuehrung.imTakt();

        assertTrue(hand.balkenBild(anna.kennung()).contains("Weg"),
                hand.balkenBild(anna.kennung()));

        assertTrue(weg.beende(anna.spieler()));
        assertNull(hand.balkenBild(anna.kennung()));
        rundgangsfuehrung.imTakt();
        assertTrue(hand.balkenBild(anna.kennung()).contains("Rundgang 1/3"));
        assertFalse(weg.beende(anna.spieler()), "ein zweites Mal lief nichts");
    }

    @Test
    @DisplayName("4 - im Kasten: Angekommen, die Spur endet, der Rundgang kehrt zurueck")
    void angekommen() {
        anwesend.add(anna.spieler());
        weg.starte(anna.spieler(), "kornmark");
        weg.imTakt();

        anna.anOrt(new Location(altfurt, 21.5, -60, 0.5));
        weg.imTakt();

        assertEquals(List.of("Angekommen: Kornmark"),
                annaLas.stream().map(Sprachprobe::nurText).toList());
        assertFalse(weg.geht(anna.spieler()));
        assertNull(hand.balkenBild(anna.kennung()));
        rundgangsfuehrung.imTakt();
        assertTrue(hand.balkenBild(anna.kennung()).contains("Rundgang 1/3"));
    }

    @Test
    @DisplayName("5 - Start: schon da, unbekannt, andere Welt, keine Wege")
    void startFaelle() {
        anwesend.add(anna.spieler());
        anna.anOrt(new Location(altfurt, 21.5, -60, 0.5));
        assertEquals(Wegfuehrung.Start.SCHON_DA, weg.starte(anna.spieler(), "kornmark"));
        assertFalse(weg.geht(anna.spieler()));
        assertEquals(Wegfuehrung.Start.UNBEKANNT, weg.starte(anna.spieler(), "mond"));

        anwesend.clear();
        assertEquals(Wegfuehrung.Start.ANDERE_WELT, weg.starte(anna.spieler(), "markt"));

        var leer = new Wegfuehrung(java.util.Map.of(), Fuehrungswerte.VORGABE,
                () -> anwesend, WegProbe.sprache(), hand, rundgangsfuehrung,
                Logger.getLogger("WegfuehrungTest"));
        assertEquals(Wegfuehrung.Start.KEINE, leer.starte(anna.spieler(), "markt"));
        var ohneWelt = new Wegfuehrung(WegProbe.ziele(), Fuehrungswerte.VORGABE, null,
                WegProbe.sprache(), hand, rundgangsfuehrung,
                Logger.getLogger("WegfuehrungTest"));
        assertEquals(Wegfuehrung.Start.KEINE, ohneWelt.starte(anna.spieler(), "markt"));
    }

    @Test
    @DisplayName("6 - wer Altfurt verlaesst, verliert den Weg still, und der Rundgang kehrt zurueck")
    void weltVerlassen() {
        anwesend.add(anna.spieler());
        weg.starte(anna.spieler(), "kornmark");
        weg.imTakt();

        anwesend.clear();
        weg.imTakt();

        assertFalse(weg.geht(anna.spieler()));
        assertNull(hand.balkenBild(anna.kennung()));
        assertEquals(List.of(), annaLas);
        anwesend.add(anna.spieler());
        rundgangsfuehrung.imTakt();
        assertTrue(hand.balkenBild(anna.kennung()).contains("Rundgang"));
    }

    @Test
    @DisplayName("7 - ein neues Ziel ersetzt das alte; abschalten nimmt jede Anzeige")
    void ersetzenUndAbschalten() {
        anwesend.add(anna.spieler());
        weg.starte(anna.spieler(), "kornmark");
        weg.starte(anna.spieler(), "markt");
        weg.imTakt();
        assertTrue(hand.balkenBild(anna.kennung()).contains("Markt"));

        weg.allesAus();

        assertFalse(weg.geht(anna.spieler()));
        assertNull(hand.balkenBild(anna.kennung()));
    }
}
