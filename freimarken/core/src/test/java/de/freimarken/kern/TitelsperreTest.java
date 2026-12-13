package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Titel mit Teamrollen-Woertern [K44]. */
class TitelsperreTest {

    private static final List<String> WOERTER = List.of("Admin", "moderator", "team", "mod",
            "op");

    @Test
    @DisplayName("44k-9 - ganzes Wort trifft, ohne Gross-/Kleinschreibung, im Postennamen und im Titelwort")
    void ganzesWort() {
        assertEquals(Optional.of("Admin"), Titelsperre.trifft(WOERTER, "titel-admin"));
        assertEquals(Optional.of("moderator"), Titelsperre.trifft(WOERTER, "titel-x", "Der Moderator"));
        assertEquals(Optional.of("mod"), Titelsperre.trifft(WOERTER, "titel-x", "MOD"));
        assertEquals(Optional.of("op"), Titelsperre.trifft(WOERTER, "titel-x", "Op"));
    }

    @Test
    @DisplayName("44k-10 - lange Woerter treffen auch als Teil, kurze nur als ganzes Wort")
    void teilwort() {
        assertEquals(Optional.of("Admin"), Titelsperre.trifft(WOERTER, "titel-x", "Oberadmin"));
        assertEquals(Optional.of("team"), Titelsperre.trifft(WOERTER, "titel-x", "Teamleiter"));
        assertEquals(Optional.empty(), Titelsperre.trifft(WOERTER, "titel-x", "Europa"),
                "op nur als ganzes Wort");
        assertEquals(Optional.empty(), Titelsperre.trifft(WOERTER, "titel-x", "Modeschoepfer"),
                "mod nur als ganzes Wort");
        assertEquals(Optional.empty(), Titelsperre.trifft(WOERTER, "titel-wanderer", "Wanderer"));
    }

    @Test
    @DisplayName("44k-11 - leere Liste oder fehlende Texte sperren nichts; Umlaute werden gefaltet")
    void leerUndUmlaut() {
        assertEquals(Optional.empty(), Titelsperre.trifft(List.of(), "titel-admin"));
        assertEquals(Optional.empty(), Titelsperre.trifft(null, "titel-admin"));
        assertEquals(Optional.empty(), Titelsperre.trifft(WOERTER, (String) null));
        assertEquals(Optional.of("buergermeister"), Titelsperre.trifft(
                List.of("buergermeister"), "titel-x", "B\u00fcrgermeister"));
    }

    @Test
    @DisplayName("44k-12 - die Vorgabe sperrt Admin, Moderator, Team und Support")
    void vorgabe() {
        for (String titel : new String[] {"Admin", "Moderator", "Team", "Support"}) {
            assertEquals(true, Titelsperre.trifft(Titelsperre.VORGABE, "titel-x", titel)
                    .isPresent(), titel);
        }
    }

    @Test
    @DisplayName("44k-14 - die Vorgabe sperrt keinen ausgelieferten Titel (titel-baumeister bleibt kaufbar)")
    void vorgabeTrifftKeinenAusgeliefertenTitel() {
        // Ein Sperrwort, das einen verkauften Posten trifft, nimmt bezahlte Ware weg.
        int titel = 0;
        for (Kosmetikposten posten : Kosmetikwerte.VORGABE.posten()) {
            if (posten.art() != Kosmetikart.TITEL) {
                continue;
            }
            titel++;
            assertEquals(Optional.empty(),
                    Titelsperre.trifft(Titelsperre.VORGABE, posten.schluessel()),
                    posten.schluessel());
        }
        assertEquals(true, titel > 1, "die Vorgabe hat Titel - sonst prueft die Probe nichts");
        assertEquals(Optional.empty(),
                Titelsperre.trifft(Titelsperre.VORGABE, "titel-baumeister", "Baumeister"));
    }
}
