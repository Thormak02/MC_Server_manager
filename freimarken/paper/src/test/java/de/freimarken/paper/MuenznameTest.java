package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Muenzwerte;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Welche Posten des Muenzhauses beim Start als "ohne Wort" genannt werden.
 *
 * <p>Die Startpruefung selbst steht im Plugin und ist ohne Server nicht zu betreten; dass
 * sie gerufen wird, haelt GrenzeTest 31ab, dass sie {@link Muenzname#ohneWort} benutzt,
 * 31eq. Hier steht, WAS sie nennt.
 */
@DisplayName("Der Name eines Muenzhauspostens")
class MuenznameTest {

    private static Muenzwerte mitTitel(String schluessel) {
        return Muenzwerte.VORGABE.mitKosmetik(Kosmetikwerte.VORGABE.mitPosten(List.of(
                new Kosmetikposten(schluessel, Kosmetikart.TITEL, 2L, Map.of(),
                        new Kosmetikposten.Titel()))));
    }

    @Test
    @DisplayName("1 - auch ein Kosmetikposten ohne Zeile wird genannt - nach dem Katalog")
    void kosmetikOhneWort() {
        // Beim Titel ist das Wort der Titel: Fehlte die Kosmetik in der Startpruefung,
        // stuende am Namen eines Spielers ein Pfad, und niemand haette es beim Start
        // gelesen.
        Set<String> vorhanden = Set.of("muenzhaus.posten.kuerbishut",
                "muenzhaus.posten.musikscheibe");

        assertEquals(List.of("blumenkiste", "rathausglocke", "titel-ritter"),
                Muenzname.ohneWort(mitTitel("titel-ritter"), vorhanden::contains));
    }

    @Test
    @DisplayName("2 - wer seine Zeile hat, wird nicht genannt - im Katalog wie in der Kosmetik")
    void mitWortSchweigt() {
        Set<String> vorhanden = Set.of("muenzhaus.posten.kuerbishut",
                "muenzhaus.posten.blumenkiste", "muenzhaus.posten.musikscheibe",
                "muenzhaus.posten.rathausglocke", "muenzhaus.posten.titel-ritter");

        assertEquals(List.of(),
                Muenzname.ohneWort(mitTitel("titel-ritter"), vorhanden::contains));
    }

    @Test
    @DisplayName("3 - die ausgelieferte sprache-vorlage.yml hat ein Wort fuer JEDEN ausgelieferten Posten")
    void vorlageDecktDieAusgeliefertenPosten() {
        // DIE NAHT zwischen den zwei ausgelieferten Dateien: Die Proben oben geben ihre
        // Mengen von Hand herein, KosmetiklisteTest 1 liest nur die config.yml. Fehlte
        // "titel-baumeister" in der Vorlage, blieben alle Suiten gruen - und beim Titel
        // stuende der Pfad am Namen eines Spielers. Katalog UND Kosmetik, ueber die
        // Vorgabe des Programms, die gleich der ausgelieferten config.yml ist.
        assertFalse(Muenzwerte.VORGABE.kosmetik().schluessel().isEmpty(),
                "die Vorgabe hat keine Kosmetikposten - dann prueft diese Probe die Haelfte"
                        + " nicht, um die es geht");
        var vorlage = Sprachprobe.ausDemJar().saetze();

        assertEquals(List.of(), Muenzname.ohneWort(Muenzwerte.VORGABE, vorlage::containsKey),
                "zu diesen ausgelieferten Posten fehlt in sprache-vorlage.yml die Zeile unter "
                        + Muenzname.VORSILBE);
    }
}
