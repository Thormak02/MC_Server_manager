package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Mitgliedswerte;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Mitglieds-Kosmetik im Plugin [09.12.2026, C11]: der Leser der Leihe, die Neuladezeilen,
 * die EINE Stelle Knoten -> Stufe, und die Verdrahtung (Quelltextzusage - ohne Server ist
 * der Bau im Plugin nicht zu betreten).
 */
@DisplayName("Mitglieds-Kosmetik im Plugin (Bahn C)")
class MitgliedKosmetikBahnCTest {

    private static Mitgliedschaftsliste.Ergebnis lies(String yaml) throws Exception {
        YamlConfiguration datei = new YamlConfiguration();
        datei.loadFromString(yaml);
        return Mitgliedschaftsliste.ausKonfiguration(datei, Kosmetikwerte.VORGABE);
    }

    @Test
    @DisplayName("31qs-01 Leihe und Abzeichen werden gelesen; die Jar-Vorgabe ohne Klage")
    void leiheGelesen() throws Exception {
        var ergebnis = lies("""
                mitgliedschaft:
                  stufen:
                    - { name: foerderer, leihe: [namensfarbe-gruen, laufspur-glut] }
                    - { name: stifter, abzeichen: "<gold>Stifter</gold>", leihe: [namensfarbe-gold] }
                """);
        assertEquals(List.of(), ergebnis.klagen());
        assertEquals(List.of("namensfarbe-gruen", "laufspur-glut"),
                ergebnis.werte().stufe("foerderer").orElseThrow().leihe());
        assertEquals("", ergebnis.werte().stufe("foerderer").orElseThrow().abzeichen());
        assertEquals("<gold>Stifter</gold>",
                ergebnis.werte().stufe("stifter").orElseThrow().abzeichen());

        YamlConfiguration jar = new YamlConfiguration();
        try (var strom = MitgliedKosmetikBahnCTest.class.getResourceAsStream("/config.yml");
             var leser = new java.io.InputStreamReader(strom,
                     java.nio.charset.StandardCharsets.UTF_8)) {
            jar.load(leser);
        }
        var ausJar = Mitgliedschaftsliste.ausKonfiguration(jar, Kosmetikwerte.VORGABE);
        assertEquals(List.of(), ausJar.klagen());
        assertEquals(Mitgliedswerte.VORGABE, ausJar.werte(),
                "Jar-config und Vorgabe im Kern sagen dasselbe");
    }

    @Test
    @DisplayName("31qs-02 Klagen: unbekannter Posten und zweiter derselben Art fallen weg,"
            + " keine Liste und kein Text auch")
    void klagen() throws Exception {
        var ergebnis = lies("""
                mitgliedschaft:
                  stufen:
                    - { name: foerderer, leihe: [gibt-es-nicht, namensfarbe-gruen, namensfarbe-gold] }
                    - { name: stifter, leihe: namensfarbe-gold, abzeichen: 7 }
                """);
        assertEquals(List.of("namensfarbe-gruen"),
                ergebnis.werte().stufe("foerderer").orElseThrow().leihe());
        assertEquals(List.of(), ergebnis.werte().stufe("stifter").orElseThrow().leihe());
        assertEquals(4, ergebnis.klagen().size(), ergebnis.klagen().toString());
        assertTrue(ergebnis.klagen().get(0).startsWith(
                "mitgliedschaft.stufen[1].leihe: den Kosmetikposten gibt-es-nicht gibt es"
                        + " nicht"), ergebnis.klagen().toString());
        assertTrue(ergebnis.klagen().get(1).contains("namensfarbe-gold ist schon die zweite"
                + " namensfarbe (nach namensfarbe-gruen)"), ergebnis.klagen().toString());
        assertTrue(ergebnis.klagen().get(2).startsWith(
                "mitgliedschaft.stufen[2].leihe ist keine Liste"), ergebnis.klagen().toString());
        assertTrue(ergebnis.klagen().get(3).startsWith(
                "mitgliedschaft.stufen[2].abzeichen ist kein Text"),
                ergebnis.klagen().toString());
    }

    @Test
    @DisplayName("31qs-03 Neuladezeilen: Stufen und Erinnerung je eine Zeile, gleich ->"
            + " keine; die Antwort traegt Klagen und fehlt-Zeilen")
    void neuladezeilen() throws Exception {
        var alt = Mitgliedswerte.VORGABE;
        var neu = lies("""
                mitgliedschaft:
                  stufen:
                    - { name: foerderer, leihe: [namensfarbe-aqua, gibt-es-nicht] }
                  erinnerung-tage: 3
                """);
        List<String> zeilen = Mitgliedschaftsliste.neuladezeilen(alt, 7, neu.werte(), 3);
        assertEquals(List.of("Neu geladen: mitgliedschaft.stufen foerderer [namensfarbe-gruen,"
                + " laufspur-glut], stifter [namensfarbe-gold, laufspur-glut, haustier-ferkel]"
                + " \"<gold>Stifter"
                + "</gold>\" -> foerderer [namensfarbe-aqua].",
                "Neu geladen: mitgliedschaft.erinnerung-tage 7 -> 3."), zeilen);
        assertEquals(List.of(), Mitgliedschaftsliste.neuladezeilen(alt, 7, alt, 7));
        List<String> antwort = Mitgliedschaftsliste.antwort(alt, 7, neu);
        assertEquals(3, antwort.size(), antwort.toString());
        assertTrue(antwort.get(2).contains("gibt-es-nicht"), antwort.toString());
        var ohne = lies("andere: 1\n");
        assertTrue(Mitgliedschaftsliste.antwort(alt, 7, ohne).stream().anyMatch(z ->
                z.startsWith("mitgliedschaft.stufen steht nicht in deiner config.yml")));
    }

    @Test
    @DisplayName("31qs-04 Knoten -> Stufe: die HOECHSTE gueltige; ohne Knoten keine (Leihe"
            + " ruht); unbekannte Stufe zaehlt nicht")
    void stufeAusKnoten() {
        var werte = Mitgliedswerte.VORGABE;
        String vor = Mitgliedsfrage.VORSILBE;
        assertEquals(Optional.empty(), Mitgliedsfrage.stufeAus(Set.of(), werte));
        assertEquals(Optional.empty(), Mitgliedsfrage.stufeAus(Set.of(vor + "kaiser",
                "freimarken.welt.vogtei"), werte));
        assertEquals("foerderer", Mitgliedsfrage.stufeAus(Set.of(vor + "foerderer"), werte)
                .orElseThrow().name());
        // Alphabetisch waere foerderer vorne - die Reihenfolge der Werte entscheidet.
        assertEquals("stifter", Mitgliedsfrage.stufeAus(Set.of(vor + "foerderer",
                vor + "stifter"), werte).orElseThrow().name());
        assertEquals(List.of("namensfarbe-gold", "laufspur-glut", "haustier-ferkel"),
                Mitgliedsfrage.stufeAus(
                Set.of(vor + "stifter"), werte).orElseThrow().leihe());
    }

    @Test
    @DisplayName("31qs-05 Verdrahtung: Leihe am Kosmetikstand, Mitgliedsfrage am Kosmetikhaus,"
            + " Neuladezeilen im Plugin")
    void verdrahtet() {
        String plugin = null;
        String stand = null;
        for (Path datei : Quellen.alle()) {
            String name = datei.getFileName().toString();
            if (name.equals("FreimarkenPlugin.java")) {
                plugin = Quellen.text(datei);
            } else if (name.equals("Kosmetikstand.java")) {
                stand = Quellen.text(datei);
            }
        }
        assertTrue(plugin != null && stand != null, "Quellen nicht gefunden");
        assertTrue(plugin.contains("kosmetikstand.gibLeihe(this::mitgliedsstufeVon);"),
                "ohne diese Zeile wirkt keine Leihe am Namen");
        assertTrue(plugin.contains("kosmetikhausFuerAusbau.gibMitgliedschaft(wer ->"
                + " mitgliedsstufeVon(wer).isPresent());"),
                "ohne diese Zeile legt niemand nur-mitglied an");
        assertTrue(plugin.contains("Mitgliedsfrage.stufeAus(stand.knoten(wer), mitgliedswerte)"),
                "die Stufe kommt aus den GUELTIGEN Knoten");
        assertTrue(plugin.contains("mitgliedswerte = liste.werte();"));
        // [C12] Die Stufe wird einmal gefragt - fuer Leihe UND Abzeichen.
        assertTrue(stand.contains("Optional<Mitgliedswerte.Stufe> stufe = leihe.apply(wer);")
                && stand.contains("Namensbild.aus(auswahl, gilt, stufe)"),
                "der Stand fragt die Leihe");
    }

    @Test
    @DisplayName("31qu-10 Leihe: Stadtschmuck (stadtbanner, kartenfarbe) faellt mit Klage weg,"
            + " die Neuladezeile nennt ihn nicht")
    void stadtschmuckAbgewiesen() throws Exception {
        var ergebnis = lies("""
                mitgliedschaft:
                  stufen:
                    - { name: foerderer, leihe: [stadtbanner-kreuz, namensfarbe-gruen, kartenfarbe-forst] }
                """);
        assertEquals(List.of("namensfarbe-gruen"),
                ergebnis.werte().stufe("foerderer").orElseThrow().leihe());
        assertEquals(List.of(
                "mitgliedschaft.stufen[1].leihe: stadtbanner-kreuz ist Stadtschmuck - er gehoert"
                        + " einer Kasse, nicht einer Stufe. Er faellt weg.",
                "mitgliedschaft.stufen[1].leihe: kartenfarbe-forst ist Stadtschmuck - er gehoert"
                        + " einer Kasse, nicht einer Stufe. Er faellt weg."),
                ergebnis.klagen());
        String zeilen = String.join("|", Mitgliedschaftsliste.neuladezeilen(
                Mitgliedswerte.VORGABE, 7, ergebnis.werte(), 7));
        assertTrue(zeilen.contains("foerderer [namensfarbe-gruen]")
                && !zeilen.contains("stadtbanner") && !zeilen.contains("kartenfarbe"), zeilen);
    }

    @Test
    @DisplayName("31qu-11 Stufe ohne leihe: eine fehlt-Zeile im Bericht und in der Antwort,"
            + " keine Klage; leere Liste ohne Zeile")
    void fehltZeileOhneLeihe() throws Exception {
        var ergebnis = lies("""
                mitgliedschaft:
                  stufen:
                    - { name: foerderer }
                    - { name: stifter, leihe: [] }
                """);
        assertEquals(List.of(), ergebnis.klagen());
        List<String> fehlt = ergebnis.bericht().stream()
                .filter(z -> z.contains(" steht nicht in deiner config.yml")).toList();
        assertEquals(1, fehlt.size(), ergebnis.bericht().toString());
        assertTrue(fehlt.get(0).startsWith("mitgliedschaft.stufen[1].leihe steht nicht in"
                + " deiner config.yml - es gilt keine Leihe."), fehlt.get(0));
        assertTrue(Mitgliedschaftsliste.antwort(Mitgliedswerte.VORGABE, 7, ergebnis)
                .contains(fehlt.get(0)), "die Zeile kommt auch beim Neuladen");
    }

    @Test
    @DisplayName("31qu-12 Abzeichen beim Laden geprueft: offenes und unbekanntes Tag -> Klage,"
            + " kein Abzeichen; ein gutes bleibt")
    void abzeichenBeimLaden() throws Exception {
        var ergebnis = lies("""
                mitgliedschaft:
                  stufen:
                    - { name: foerderer, leihe: [], abzeichen: "<gold>Foerderer" }
                    - { name: stifter, leihe: [], abzeichen: "<goldd>Stifter</goldd>" }
                    - { name: gross, leihe: [], abzeichen: "<gold>Gross</gold>" }
                """);
        assertEquals("", ergebnis.werte().stufe("foerderer").orElseThrow().abzeichen());
        assertEquals("", ergebnis.werte().stufe("stifter").orElseThrow().abzeichen());
        assertEquals("<gold>Gross</gold>",
                ergebnis.werte().stufe("gross").orElseThrow().abzeichen());
        assertEquals(2, ergebnis.klagen().size(), ergebnis.klagen().toString());
        assertTrue(ergebnis.klagen().get(0).startsWith("mitgliedschaft.stufen[1].abzeichen,"
                + " Spalte ") && ergebnis.klagen().get(0).endsWith(" Kein Abzeichen."),
                ergebnis.klagen().get(0));
        assertTrue(ergebnis.klagen().get(1).startsWith("mitgliedschaft.stufen[2].abzeichen,"
                + " Spalte 0: <goldd> versteht das Plugin nicht."), ergebnis.klagen().get(1));
    }
}
