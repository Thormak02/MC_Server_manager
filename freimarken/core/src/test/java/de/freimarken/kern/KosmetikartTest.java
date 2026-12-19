package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Arten der Kosmetik - ihr Wort in der Datenbank und wem sie gehoeren.
 *
 * <p>Die Erwartungen stehen als Woerter da und kommen nicht aus {@link Kosmetikart}
 * selbst: Ein vertauschtes Wort oder ein vertauschter Traeger faellt nur gegen eine
 * zweite, unabhaengige Quelle auf.
 */
@DisplayName("Die Kosmetikart")
class KosmetikartTest {

    @Test
    @DisplayName("1 - jede Art hat ihr Wort, und das Wort passt in die Spalte")
    void woerter() {
        // Das Wort steht in kosmetik_besitz.art und kosmetik_auswahl.art, beide
        // VARCHAR(16). Ein umbenanntes Wort machte jede gekaufte Zeile unsichtbar.
        List<String> woerter = new ArrayList<>();
        for (Kosmetikart art : Kosmetikart.values()) {
            woerter.add(art.schluessel());
            assertTrue(art.schluessel().length() <= 16, art.schluessel());
        }
        assertEquals(List.of("titel", "namensfarbe", "chatfarbe", "laufspur", "feuerwerk",
                "stadtbanner", "kartenfarbe", "pfeilspur", "flugspur", "reitspur",
                // [09.12.2026, C14] die Pferdekosmetik
                "pferdedecke", "pferdename",
                // [09.12.2026, C15] das Haustier
                "haustier",
                // [12.12.2026, I44] der weitere Heimatpunkt
                "heimatplatz",
                // [18.12.2026, R55 A55] die Aura im Stand
                "aura"), woerter);
    }

    @Test
    @DisplayName("2 - Stadtbanner und Kartenfarbe gehoeren der Stadt, alles andere dem Spieler")
    void traeger() {
        // Daran haengt, was beendeStadt raeumt: Eine Spielerart als STADT naehme dem
        // Besitzer beim Aufgeben seinen Titel, eine Stadtart als SPIELER bliebe als
        // Waise an einer Kasse stehen, die nie wiederkommt.
        List<String> stadt = new ArrayList<>();
        for (Kosmetikart art : Kosmetikart.values()) {
            if (art.traeger() == Kosmetikart.Traeger.STADT) {
                stadt.add(art.name());
            } else {
                assertEquals(Kosmetikart.Traeger.SPIELER, art.traeger(), art.name());
            }
        }
        assertEquals(List.of("STADTBANNER", "KARTENFARBE"), stadt);
    }

    @Test
    @DisplayName("3 - aus dem Wort wird die Art, auch mit Rand und gross geschrieben")
    void ausSchluessel() {
        assertEquals(Optional.of(Kosmetikart.TITEL), Kosmetikart.ausSchluessel("titel"));
        assertEquals(Optional.of(Kosmetikart.KARTENFARBE),
                Kosmetikart.ausSchluessel(" Kartenfarbe "));
        assertEquals(Optional.of(Kosmetikart.FEUERWERK),
                Kosmetikart.ausSchluessel("FEUERWERK"));
    }

    @Test
    @DisplayName("4 - ein Wort, das keine Art ist, ergibt nichts - und keinen Wurf")
    void unbekanntIstLeer() {
        // Die Ablage uebergeht damit eine Zeile, die ein neueres Jar geschrieben hat,
        // und der Leser der Datei klagt. Beide brauchen "gibt es nicht".
        assertEquals(Optional.empty(), Kosmetikart.ausSchluessel("zauberstab"));
        assertEquals(Optional.empty(), Kosmetikart.ausSchluessel("titel-baumeister"));
        assertEquals(Optional.empty(), Kosmetikart.ausSchluessel(""));
        assertEquals(Optional.empty(), Kosmetikart.ausSchluessel(null));
    }
}
