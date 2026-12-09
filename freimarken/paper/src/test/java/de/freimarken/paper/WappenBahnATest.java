package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Wappenwerte;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Wappenrolle im Leser und im Plugin [08.12.2026, E6, J6, Bahn A Runde 3]. */
@DisplayName("Wappenrolle - Leser und Verdrahtung (Bahn A)")
class WappenBahnATest {

    private static Wappenliste.Ergebnis lies(String yaml) {
        return Wappenliste.ausKonfiguration(
                YamlConfiguration.loadConfiguration(new StringReader(yaml)));
    }

    @Test
    @DisplayName("31ka-46 - die ausgelieferte config.yml: wappen ohne Klage, gleich der"
            + " Vorgabe")
    void ausgeliefert() throws Exception {
        YamlConfiguration datei;
        try (var strom = getClass().getResourceAsStream("/config.yml")) {
            assertTrue(strom != null, "config.yml liegt nicht im Klassenpfad");
            datei = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
        }
        var ergebnis = Wappenliste.ausKonfiguration(datei);
        assertEquals(List.of(), ergebnis.klagen());
        assertEquals(Wappenwerte.VORGABE, ergebnis.werte());
        assertEquals(List.of("Wappenrolle: an, Eintragen 25 Goldmark, Aendern 10, bis 6"
                + " Zeichen gewoehnlich, hoechstens 12, Prunk je Ebene 5, Banner 1 -"
                + " Rechenprobe: das teuerste Wappen kostet 55 Goldmark."), ergebnis.bericht());
    }

    @Test
    @DisplayName("31ka-47 - Werte ausserhalb des Bereichs: je eine Klage, es gilt die"
            + " Vorgabe; gewoehnlich-bis ueber hoechstens-zeichen wird abgewiesen")
    void ausserhalb() {
        var ergebnis = lies("""
                wappen:
                  eintragen: -1
                  hoechstens-zeichen: 4
                  gewoehnlich-bis: 5
                  banner-stueck: 20000
                """);
        assertEquals(3, ergebnis.klagen().size(), ergebnis.klagen().toString());
        assertTrue(ergebnis.klagen().get(0).startsWith("wappen.eintragen ist -1"),
                ergebnis.klagen().get(0));
        assertTrue(ergebnis.klagen().get(1).startsWith("wappen.gewoehnlich-bis ist 5"),
                ergebnis.klagen().get(1));
        assertTrue(ergebnis.klagen().get(2).startsWith("wappen.banner-stueck ist 20000"),
                ergebnis.klagen().get(2));
        assertEquals(25L, ergebnis.werte().eintragen());
        assertEquals(4, ergebnis.werte().hoechstensZeichen());
        assertEquals(4, ergebnis.werte().gewoehnlichBis(), "Vorgabe 6, gedeckelt auf 4");
        assertEquals(1L, ergebnis.werte().bannerStueck());
    }

    @Test
    @DisplayName("31ka-48 - verdrahtet: Buch in richteBahnAEin mit echter Steuersperre,"
            + " Werte auch beim Neuladen")
    void verdrahtet() {
        String ein = koerper("FreimarkenPlugin.java", "private void richteBahnAEin(");
        assertTrue(ein.contains("richteWappenEin();"), ein);
        String wappen = koerper("FreimarkenPlugin.java",
                "private void richteWappenEin(");
        assertTrue(wappen.contains("wappenbuch.gibSteuersperre(steuerweiche);")
                && wappen.contains("new de.freimarken.daten.MariaWappen(datenbank)")
                && wappen.contains("() -> wappenwerte,"), wappen);
        String neu = koerper("FreimarkenPlugin.java",
                "private List<String> uebernimmBahnA(");
        assertTrue(neu.contains("wappenwerte = wappen.werte();")
                && neu.contains("Wappenliste.ausKonfiguration(datei)"), neu);
    }

    @Test
    @DisplayName("31ka-50 - Neuladezeile: je geaendertem Wert genau EINE Zeile mit Pfad, alt"
            + " und neu; gleiche Werte ergeben keine")
    void neuladezeileJeWert() {
        Wappenwerte v = Wappenwerte.VORGABE;
        assertEquals(List.of(), Wappenliste.neuladezeilen(v, v));
        assertEquals(List.of(), Wappenliste.neuladezeilen(v,
                new Wappenwerte(true, 25L, 10L, 6, 12, 5L, 1L, 50L, 25L)),
                "gleicher Inhalt, anderes Exemplar");
        assertEquals(List.of(), Wappenliste.neuladezeilen(null, v), "vor dem Start");
        List<Wappenwerte> je = List.of(
                new Wappenwerte(false, 25L, 10L, 6, 12, 5L, 1L, 50L, 25L),
                new Wappenwerte(true, 26L, 10L, 6, 12, 5L, 1L, 50L, 25L),
                new Wappenwerte(true, 25L, 11L, 6, 12, 5L, 1L, 50L, 25L),
                new Wappenwerte(true, 25L, 10L, 5, 12, 5L, 1L, 50L, 25L),
                new Wappenwerte(true, 25L, 10L, 6, 13, 5L, 1L, 50L, 25L),
                new Wappenwerte(true, 25L, 10L, 6, 12, 6L, 1L, 50L, 25L),
                new Wappenwerte(true, 25L, 10L, 6, 12, 5L, 2L, 50L, 25L),
                new Wappenwerte(true, 25L, 10L, 6, 12, 5L, 1L, 51L, 25L),
                new Wappenwerte(true, 25L, 10L, 6, 12, 5L, 1L, 50L, 26L));
        List<String> erwartet = List.of(
                "wappen.an: true -> false",
                "wappen.eintragen: 25 -> 26",
                "wappen.aendern: 10 -> 11",
                "wappen.gewoehnlich-bis: 6 -> 5",
                "wappen.hoechstens-zeichen: 12 -> 13",
                "wappen.prunk-je-ebene: 5 -> 6",
                "wappen.banner-stueck: 1 -> 2",
                "wappen.stadt.eintragen: 50 -> 51",
                "wappen.stadt.aendern: 25 -> 26");
        for (int i = 0; i < je.size(); i++) {
            assertEquals(List.of(erwartet.get(i)), Wappenliste.neuladezeilen(v, je.get(i)));
        }
        assertEquals(List.of("wappen.eintragen: 25 -> 30", "wappen.banner-stueck: 1 -> 3"),
                Wappenliste.neuladezeilen(v,
                        new Wappenwerte(true, 30L, 10L, 6, 12, 5L, 3L, 50L, 25L)));
    }

    @Test
    @DisplayName("31ka-51 - die Neuladezeilen der Wappenrolle kommen in der Antwort an und"
            + " heben \"nichts geaendert\" auf")
    void neuladezeileKommtAn() {
        String neu = koerper("FreimarkenPlugin.java",
                "private List<String> uebernimmBahnA(");
        assertTrue(neu.contains("Wappenliste.neuladezeilen(wappenwerte, wappen.werte());")
                && neu.indexOf("neuladezeilen(") < neu.indexOf("wappenwerte = wappen.werte();")
                && neu.contains("return zeilen;"), neu);
        String roh = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow());
        String antwort = String.join(" ", roh.split("\\s+"));
        int hinzu = antwort.indexOf("geaendert.addAll(uebernimmBahnA(getConfig()));");
        assertTrue(hinzu >= 0, "uebernimmBahnA muss seine Zeilen in die Antwort geben");
        assertTrue(antwort.indexOf("if (geaendert.isEmpty()) {", hinzu) > hinzu
                && antwort.indexOf("for (String zeile : geaendert) {", hinzu) > hinzu,
                "die Antwort fragt und nennt die zusammengefuehrte Liste");
        assertEquals(1, antwort.split("uebernimmBahnA\\(getConfig\\(\\)\\)", -1).length - 1,
                "genau ein Aufruf beim Neuladen");
    }

    /** Der Koerper einer Methode bis zur schliessenden Klammer auf Ebene 4. */
    private static String koerper(String name, String kopf) {
        String roh = Quellen.text(Quellen.alle().stream()
                .filter(datei -> datei.getFileName().toString().equals(name))
                .findFirst().orElseThrow());
        int anfang = roh.indexOf(kopf);
        assertTrue(anfang >= 0, kopf + " fehlt in " + name);
        int ende = roh.indexOf("\n    }\n", anfang);
        return String.join(" ", roh.substring(anfang, ende).split("\\s+"));
    }
}
