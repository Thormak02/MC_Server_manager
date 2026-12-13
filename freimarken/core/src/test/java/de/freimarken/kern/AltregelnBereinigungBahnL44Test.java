package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Bahn L44: alte Stadtregeln mit unsichtbaren Zeichen werden beim Start bereinigt. */
@DisplayName("Bahn L44: Altregeln-Bereinigung (Sichtbar-Regel)")
class AltregelnBereinigungBahnL44Test {

    private static final String WELT = "freimarken:freistaedte";

    private final UUID anna = new UUID(44L, 1L);
    private final UUID bert = new UUID(44L, 2L);
    private final UUID cora = new UUID(44L, 3L);
    private final SpeicherLager lager = new SpeicherLager();
    private final Freistadtbuch freistaedte = new Freistadtbuch(Feldgrenze.freistaedte(),
            lager, new SpeicherKasse(10_000_000L), new Stadtkasse(new SpeicherKasse(0L)),
            Warpverzeichnis.ausWelten(List.of("kornmark", "altfurt", "freistaedte")),
            new Wirtschaftsstand(Wirtschaftswerte.VORGABE), new Kosmetikattrappe(),
            new Speicherzug());

    private Parzelle stadt(UUID wer, String name, int feld) {
        freistaedte.gruende(WELT, wer, name, feld);
        return freistaedte.staedte(WELT).stream().filter(s -> s.gehoert(wer)).findFirst()
                .orElseThrow();
    }

    private String regelnVon(UUID wer) {
        return freistaedte.staedte(WELT).stream().filter(s -> s.gehoert(wer)).findFirst()
                .orElseThrow().regeln();
    }

    @Test
    @DisplayName("44l-13 Umkehrzeichen fallen weg, nur Unsichtbares wird geloescht, saubere"
            + " Regeln bleiben; ein zweiter Lauf findet nichts")
    void bereinigt() {
        Parzelle a = stadt(anna, "Annastadt", 99);
        Parzelle b = stadt(bert, "Bertburg", 98);
        Parzelle c = stadt(cora, "Coradorf", 97);
        // Direkt in die Ablage - so standen sie vor der Sichtbar-Regel dort.
        lager.regelnSetzen(a.id(), "\u202EBitte gruessen\u2066");
        lager.regelnSetzen(b.id(), "\u200B\u2067\u202C");
        lager.regelnSetzen(c.id(), "Kein Feuer am Markt");

        List<Freistadtbuch.Regelbereinigung> geaendert = freistaedte.bereinigeAlteRegeln(WELT);

        assertEquals(2, geaendert.size(), "zwei alte Texte: " + geaendert);
        assertEquals("Bitte gruessen", regelnVon(anna));
        assertNull(regelnVon(bert), "nichts Sichtbares blieb - die Regel ist weg");
        assertEquals("Kein Feuer am Markt", regelnVon(cora), "die saubere bleibt unberuehrt");
        assertTrue(freistaedte.bereinigeAlteRegeln(WELT).isEmpty(),
                "der zweite Start findet nichts mehr - einmalig ohne Merker");
    }

    @Test
    @DisplayName("44l-14 dieselbe Zeichenregel: was nurSichtbares abweist, entfernt"
            + " ohneUnsichtbare - Akzente und Emoji bleiben")
    void dieselbeZeichenregel() {
        String alt = "Caf\u00e9 \u202E\uD83C\uDF7A\u200D ok\u2028";
        String rein = Klartext.ohneUnsichtbare(alt);
        assertFalse(Klartext.nurSichtbares(alt));
        assertTrue(Klartext.nurSichtbares(rein));
        assertEquals("Caf\u00e9 \uD83C\uDF7A ok", rein);
        assertNull(Klartext.ohneUnsichtbare(null));
    }
}
