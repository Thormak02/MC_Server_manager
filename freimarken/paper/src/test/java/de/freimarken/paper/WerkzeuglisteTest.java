package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Leser der Spezialwerkzeuge [Gutachten J5a]: ersatz-prozent ist ein Preis. */
class WerkzeuglisteTest {

    private static Werkzeugliste.Ergebnis lies(String ersatz, String bestaetigt)
            throws InvalidConfigurationException {
        YamlConfiguration c = new YamlConfiguration();
        c.loadFromString("spezialwerkzeuge:\n  an: true\n  ersatz-prozent: " + ersatz + "\n"
                + (bestaetigt == null ? "" : "wirtschaft:\n  sprung-bestaetigt:\n"
                + "    werkzeug-ersatz-prozent: \"" + bestaetigt + "\"\n"));
        return Werkzeugliste.ausKonfiguration(c);
    }

    @Test
    @DisplayName("ersatz-prozent: Sprungschutz wie ein Geldwert, Untergrenze 1 mit Klage")
    void ersatzProzent() throws InvalidConfigurationException {
        int vorgabe = de.freimarken.kern.Werkzeugwerte.VORGABE.ersatzProzent();
        Werkzeugliste.Ergebnis klein = lies("2", null);
        assertEquals(vorgabe, klein.werte().ersatzProzent(), "2 ohne Bestaetigung");
        assertTrue(String.join("\n", klein.klagen()).contains(
                "sprung-bestaetigt.werkzeug-ersatz-prozent"), klein.klagen().toString());
        Werkzeugliste.Ergebnis bestaetigt = lies("2", vorgabe + " -> 2");
        assertEquals(2, bestaetigt.werte().ersatzProzent(), bestaetigt.klagen().toString());
        assertTrue(bestaetigt.klagen().isEmpty(), bestaetigt.klagen().toString());
        Werkzeugliste.Ergebnis null0 = lies("0", vorgabe + " -> 0");
        assertEquals(vorgabe, null0.werte().ersatzProzent(), "0 auch mit Bestaetigung nicht");
        assertTrue(String.join("\n", null0.klagen()).contains("Gratis-Neustueck"),
                null0.klagen().toString());
        Werkzeugliste.Ergebnis nah = lies("30", null);
        assertEquals(30, nah.werte().ersatzProzent(), "kleiner Schritt ohne Bestaetigung");
        assertTrue(nah.klagen().isEmpty(), nah.klagen().toString());
    }
}
