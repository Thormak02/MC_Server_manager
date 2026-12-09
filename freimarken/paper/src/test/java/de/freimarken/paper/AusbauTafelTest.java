package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Ausbauwerte;
import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.StringReader;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Ausbaustufen [07.12.2026, C1]: Der Leser der Stufenliste und die Verdrahtung im
 * Plugin. Eine gebaute Regel ohne Anschluss waere unsichtbar wirkungslos.
 */
@DisplayName("Ausbaustufen: Leser und Verdrahtung")
class AusbauTafelTest {

    private static Freistadtliste.Ergebnis lies(String yaml) {
        return Freistadtliste.ausKonfiguration(
                YamlConfiguration.loadConfiguration(new StringReader(yaml)));
    }

    @Test
    @DisplayName("Fehlt der Abschnitt, gilt die Vorgabe 10/12/13/14/16")
    void ohneAbschnittVorgabe() {
        var ergebnis = lies("freistaedte:\n  hoechstzahl: 1\n");
        assertEquals(Ausbauwerte.VORGABE, ergebnis.werte().ausbau());
    }

    @Test
    @DisplayName("schmuck-ab-stufe wird gelesen; eine kaputte Zeile gibt die Vorgabe und eine Klage")
    void schmuckGelesen() {
        var ergebnis = lies("""
                freistaedte:
                  ausbau:
                    schmuck-ab-stufe:
                      stadtbanner: 4
                """);
        assertTrue(ergebnis.klagen().isEmpty(), ergebnis.klagen().toString());
        assertEquals(java.util.Map.of(de.freimarken.kern.Kosmetikart.STADTBANNER, 4),
                ergebnis.werte().ausbau().schmuckAb());
        var kaputt = lies("""
                freistaedte:
                  ausbau:
                    schmuck-ab-stufe:
                      titel: 2
                """);
        assertEquals(Ausbauwerte.VORGABE_SCHMUCK, kaputt.werte().ausbau().schmuckAb());
        assertEquals(1, kaputt.klagen().size(), kaputt.klagen().toString());
    }

    @Test
    @DisplayName("stufen: {} schaltet den Ausbau ab")
    void leerIstAus() {
        var ergebnis = lies("freistaedte:\n  ausbau:\n    stufen: {}\n");
        assertEquals(Ausbauwerte.AUS, ergebnis.werte().ausbau());
        assertTrue(ergebnis.klagen().isEmpty(), ergebnis.klagen().toString());
    }

    @Test
    @DisplayName("Eigene Stufen werden gelesen - Preis, Kante, Hoechstgebuehr, nach Nummer sortiert")
    void eigeneStufen() {
        // 7000 statt 100000 ist ein Sprung - die Bestaetigung steht dabei.
        var ergebnis = lies("""
                wirtschaft:
                  sprung-bestaetigt:
                    freistadt-ausbau-2: "100000 -> 7000"
                freistaedte:
                  ausbau:
                    stufen:
                      "2":
                        preis: 7000
                        kante: 16
                        gebuehr-hoechst-prozent: 9
                      "1":
                        preis: 0
                        kante: 8
                        gebuehr-hoechst-prozent: 0
                """);
        assertTrue(ergebnis.klagen().isEmpty(), ergebnis.klagen().toString());
        assertEquals(List.of(new Ausbauwerte.Stufe(0L, 8, 0),
                new Ausbauwerte.Stufe(7000L, 16, 9)), ergebnis.werte().ausbau().stufen());
    }

    @Test
    @DisplayName("Stufenpreis typgeprueft: Text, Komma, fehlend oder Sprung - Klage und ganze Vorgabe")
    void stufenpreisGeprueft() {
        for (String preis : List.of("preis: \"100000\"", "preis: 1.000.000", "preis: 250.000",
                "pries: 100000", "preis: 300000", "preis: -5")) {
            var ergebnis = lies("""
                    freistaedte:
                      ausbau:
                        stufen:
                          "1":
                            kante: 10
                            gebuehr-hoechst-prozent: 5
                          "2":
                            %s
                            kante: 12
                            gebuehr-hoechst-prozent: 5
                    """.formatted(preis));
            assertEquals(Ausbauwerte.VORGABE, ergebnis.werte().ausbau(), preis);
            assertEquals(1, ergebnis.klagen().size(), preis + " " + ergebnis.klagen());
            assertTrue(ergebnis.klagen().get(0).contains("Stufe 2"), ergebnis.klagen().toString());
        }
        var sprung = lies("""
                freistaedte:
                  ausbau:
                    stufen:
                      "1":
                        kante: 10
                        gebuehr-hoechst-prozent: 5
                      "2":
                        preis: 300000
                        kante: 12
                        gebuehr-hoechst-prozent: 5
                """);
        assertTrue(sprung.klagen().get(0).contains("freistadt-ausbau-2: \"100000 -> 300000\""),
                sprung.klagen().toString());
        var bestaetigt = lies("""
                wirtschaft:
                  sprung-bestaetigt:
                    freistadt-ausbau-2: "100000 -> 300000"
                freistaedte:
                  ausbau:
                    stufen:
                      "1":
                        kante: 10
                        gebuehr-hoechst-prozent: 5
                      "2":
                        preis: 300000
                        kante: 12
                        gebuehr-hoechst-prozent: 5
                """);
        assertTrue(bestaetigt.klagen().isEmpty(), bestaetigt.klagen().toString());
        assertEquals(300_000L, bestaetigt.werte().ausbau().stufe(2).orElseThrow().preis());
        var maessig = lies("""
                freistaedte:
                  ausbau:
                    stufen:
                      "1":
                        kante: 10
                        gebuehr-hoechst-prozent: 5
                      "2":
                        preis: 150000
                        kante: 12
                        gebuehr-hoechst-prozent: 5
                """);
        assertTrue(maessig.klagen().isEmpty(), "unter Faktor 2 ohne Bestaetigung");
        assertEquals(150_000L, maessig.werte().ausbau().stufe(2).orElseThrow().preis());
    }

    @Test
    @DisplayName("Fehlt gebuehr-hoechst-prozent, gilt die Vorgabe derselben Stufe mit Klage;"
            + " der alte Nachlass-Schluessel wird beklagt")
    void hoechstFehltUndAlterSchluessel() {
        var ergebnis = lies("""
                freistaedte:
                  ausbau:
                    stufen:
                      "1":
                        kante: 10
                        gebuehr-hoechst-prozent: 5
                      "2":
                        preis: 100000
                        kante: 12
                      "3":
                        preis: 250000
                        kante: 13
                        gebuehr-hoechst-prozent: 10
                        gebuehr-nachlass-prozent: 2
                """);
        assertEquals(List.of(new Ausbauwerte.Stufe(0L, 10, 5),
                new Ausbauwerte.Stufe(100_000L, 12, 8),
                new Ausbauwerte.Stufe(250_000L, 13, 10)), ergebnis.werte().ausbau().stufen());
        assertEquals(List.of("freistaedte.ausbau.stufen.2.gebuehr-hoechst-prozent fehlt - es"
                        + " gilt die Vorgabe 8.",
                "freistaedte.ausbau.stufen.3.gebuehr-nachlass-prozent wirkt nicht mehr - die"
                        + " Stadt setzt ihre Gebuehr selbst, bis gebuehr-hoechst-prozent."
                        + " Zeile loeschen."), ergebnis.klagen());
        assertEquals(15, Freistadtliste.vorgabeHoechst(9), "ab Stufe 6 die letzte");
    }

    @Test
    @DisplayName("Eine fallende Kante wird beklagt - es gilt die ganze Vorgabe")
    void fallendeKanteVerworfen() {
        var ergebnis = lies("""
                freistaedte:
                  ausbau:
                    stufen:
                      "1":
                        kante: 12
                        gebuehr-hoechst-prozent: 5
                      "2":
                        preis: 100000
                        kante: 10
                        gebuehr-hoechst-prozent: 5
                """);
        assertEquals(Ausbauwerte.VORGABE, ergebnis.werte().ausbau());
        assertTrue(ergebnis.klagen().stream().anyMatch(k -> k.contains(
                Ausbauwerte.PFAD_STUFEN)), ergebnis.klagen().toString());
    }

    @Test
    @DisplayName("Die ausgelieferte config.yml traegt genau die Vorgabe")
    void auslieferungIstVorgabe() throws Exception {
        try (var strom = getClass().getClassLoader().getResourceAsStream("config.yml")) {
            var datei = YamlConfiguration.loadConfiguration(
                    new java.io.InputStreamReader(strom, UTF_8));
            var ergebnis = Freistadtliste.ausKonfiguration(datei);
            assertEquals(Ausbauwerte.VORGABE, ergebnis.werte().ausbau());
            assertTrue(ergebnis.klagen().isEmpty(), ergebnis.klagen().toString());
        }
    }

    @Test
    @DisplayName("Jedes Buch mit gibAusbau bekommt im Plugin denselben Stadtausbau")
    void verdrahtung() {
        Set<String> gefunden = new TreeSet<>();
        String plugin = null;
        for (Path datei : Quellen.alleDateien()) {
            String name = datei.getFileName().toString();
            String text = Quellen.text(datei);
            if (text.contains("public void gibAusbau(Stadtausbau ")) {
                gefunden.add(name);
            }
            if (name.equals("FreimarkenPlugin.java")) {
                plugin = text;
            }
        }
        assertEquals(new TreeSet<>(Set.of("Freistadtbuch.java", "Grundstuecksbuch.java")),
                gefunden);
        assertTrue(plugin != null);
        assertTrue(plugin.contains("freistadtbuch.gibAusbau(ausbau);"));
        assertTrue(plugin.contains("grundstuecksbuch.gibAusbau(ausbau);"));
        // Stadtschmuck je Stufe [C1 Vorteil b]: in BEIDEN Reihenfolgen verbunden.
        assertTrue(plugin.contains("kosmetikhausFuerAusbau.gibStufenregel(ausbau::schmuckErlaubt);"));
        assertTrue(plugin.contains(
                "kosmetikhaus.gibStufenregel(ausbauFuerKosmetik::schmuckErlaubt);"));
        assertTrue(plugin.contains("ausbauablage = new de.freimarken.kern.SpeicherAusbau();"));
        assertTrue(plugin.contains(
                "ausbauablage = new de.freimarken.daten.MariaAusbau(datenbank);"));
    }
}
