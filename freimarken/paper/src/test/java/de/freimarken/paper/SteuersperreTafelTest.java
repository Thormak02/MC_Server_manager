package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Neukaufsperre der Grundsteuer ist ANGESCHLOSSEN [06.12.2026, B1]: Jedes Buch mit
 * {@code gibSteuersperre} bekommt im Plugin die echte Sperre. Ohne diese Zeilen bliebe die
 * Vorgabe "nie gesperrt" - gruen geprueft und im Spiel wirkungslos.
 */
@DisplayName("Die Steuersperre ist an jedem Kaufweg angeschlossen")
class SteuersperreTafelTest {

    /** Buch -> Feld im Plugin. Ein neues Buch mit gibSteuersperre braucht hier eine Zeile. */
    private static final Map<String, String> BUECHER = Map.ofEntries(
            Map.entry("Besitzbuch", "buch"),
            Map.entry("Inselbuch", "inselbuch"),
            Map.entry("Wolkenbuch", "wolkenbuch"),
            Map.entry("Freistadtbuch", "freistadtbuch"),
            // Die Buendnisse [A39] - Gruenden und Umbenennen sind Kaeufe.
            Map.entry("Buendnisbuch", "neu"),
            // Die Drachenfluege [E40, Merge 40] - die Freischaltung ist ein Goldmark-Kauf.
            Map.entry("Drachenbuch", "drachenbuch"),
            Map.entry("Grundstuecksbuch", "grundstuecksbuch"),
            // Die Kaeufe beim Bund [08.12.2026, E3] - ueber die Steuerweiche, weil diese
            // Buecher vor oder ohne das Steuerbuch entstehen.
            Map.entry("Bankfachbuch", "bankfachbuch"),
            Map.entry("Hausbuch", "hausbuch"),
            Map.entry("Berufsstufenbuch", "berufsstufenbuch"),
            Map.entry("Heimatbuch", "heimatbuch"),
            // [V45] Die Hochwald-Sicherung - ein Kauf im Freibau.
            Map.entry("Hochwaldbuch", "hochwaldbuch"),
            Map.entry("Stallbuch", "stallbuch"),
            Map.entry("Auftragsbuch", "auftragsbuch"),
            Map.entry("Werkzeugbuch", "werkzeugbuch"),
            Map.entry("Werbebuch", "werbebuch"),
            Map.entry("Umbenennung", "umbenennung"),
            Map.entry("Schmiedebuch", "schmiedebuch"),
            Map.entry("Verzierungsbuch", "verzierungsbuch"),
            Map.entry("Gravurbuch", "gravurbuch"),
            Map.entry("Kosmetikhaus", "kosmetikhaus"),
            Map.entry("Wappenbuch", "wappenbuch"),
            // Die Verbrauchsware [A31] - ein Kauf beim Bund in Goldmark.
            Map.entry("Vorratskauf", "vorratskaufNeu"),
            // Der Rest der Bundkaeufe [08.12.2026, F3, Nutzer].
            Map.entry("Lotteriebuch", "lotteriebuch"),
            Map.entry("Muenzhaus", "muenzhaus"),
            Map.entry("Biombuch", "biombuch"),
            Map.entry("Mietbuch", "mietbuch"),
            Map.entry("Mietlauf", "mietlauf"),
            Map.entry("Shophandel", "shophandel"),
            // Die Gedenktafel [09.12.2026, D11] - Nutzerregel: alle Bundkaeufe ausser Rennstart.
            Map.entry("Gedenkbuch", "gedenkbuch"),
            // Das Stadtfest [09.12.2026, E17] - die Steuerschuld der STADT sperrt es.
            Map.entry("Festbuch", "festbuch"),
            // Die Heirat [11.12.2026, B39] - die Trauung je Zahler, nicht die Scheidung.
            Map.entry("Ehebuch", "ehebuch"));

    @Test
    @DisplayName("Jedes Buch mit gibSteuersperre steht in der Tafel - aus dem Quelltext geerntet")
    void ernte() {
        Set<String> gefunden = new TreeSet<>();
        for (Path datei : Quellen.alleDateien()) {
            String name = datei.getFileName().toString();
            if (Quellen.text(datei).contains("public void gibSteuersperre(Steuersperre ")) {
                gefunden.add(name.substring(0, name.length() - ".java".length()));
            }
        }
        assertFalse(gefunden.isEmpty(), "der Quelltext wurde gefunden");
        assertEquals(new TreeSet<>(BUECHER.keySet()), gefunden);
    }

    @Test
    @DisplayName("Das Plugin gibt jedem Buch die echte Sperre und meldet die Schuld beim Einloggen")
    void verdrahtung() {
        String plugin = quelle("FreimarkenPlugin.java");
        for (String feld : BUECHER.values()) {
            assertTrue(plugin.contains(feld + ".gibSteuersperre(steuerbuch);")
                    || plugin.contains(feld + ".gibSteuersperre(steuerweiche);"), feld);
        }
        assertTrue(plugin.contains("new Steuerwache(steuerbuch, sprache, getLogger())"));
        assertEquals(1, Quellen.zaehle(plugin, "richteSteuerEin();"), "und gerufen");
    }

    @Test
    @DisplayName("Beim Einloggen: mit Schuld eine Zeile, ohne Schuld keine")
    void beitrittZeilen() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        assertTrue(Steuerwache.beitrittZeilen(sprache, 0L).isEmpty());
        assertFalse(Steuerwache.beitrittZeilen(sprache, 1_500L).isEmpty());
    }

    private static String quelle(String name) {
        for (Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new AssertionError(name + " nicht gefunden");
    }
}
