package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.freimarken.kern.Handelswerte;
import de.freimarken.kern.Spielerhandel;
import de.freimarken.paper.Handelsfach.Art;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Die Faecher im Handelsfenster")
class HandelsfachTest {

    @Test
    @DisplayName("Jedes rohe Fach ist genau das, was dort gezeichnet wird")
    void jedesFach() {
        Map<Integer, Handelsfach> erwartet = new HashMap<>();
        for (int posten = 0; posten < Spielerhandel.FAECHER; posten++) {
            erwartet.put(Handelsfach.meinPosten(posten), new Handelsfach(Art.POSTEN, posten));
        }
        for (int taste = 0; taste < Handelswerte.HOECHSTENS_TASTEN; taste++) {
            erwartet.put(Handelsfach.marktaste(taste), new Handelsfach(Art.MARK, taste));
        }
        erwartet.put(Handelsfach.BESTAETIGEN, new Handelsfach(Art.BESTAETIGEN, 0));
        erwartet.put(Handelsfach.ABBRECHEN, new Handelsfach(Art.ABBRECHEN, 0));
        // Bukkit zaehlt den Rucksack hinter dem Fenster weiter, die Schnellleiste zuletzt.
        for (int platz = 9; platz < 36; platz++) {
            erwartet.put(54 + platz - 9, new Handelsfach(Art.RUCKSACK, platz));
        }
        for (int platz = 0; platz < 9; platz++) {
            erwartet.put(81 + platz, new Handelsfach(Art.RUCKSACK, platz));
        }
        assertEquals(12 + 8 + 2 + 36, erwartet.size(), "kein Fach ist doppelt vergeben");

        for (int roh = -999; roh < 200; roh++) {
            assertEquals(erwartet.getOrDefault(roh, new Handelsfach(Art.NICHTS, 0)),
                    Handelsfach.von(roh), "Fach " + roh);
        }
    }

    @Test
    @DisplayName("Das Angebot des anderen liegt neben dem eigenen, hinter der Trennspalte")
    void rechteSeite() {
        assertEquals(5, Handelsfach.seinPosten(0));
        assertEquals(26, Handelsfach.seinPosten(Spielerhandel.FAECHER - 1));
        assertEquals(22, Handelsfach.trenner(2));
    }
}
