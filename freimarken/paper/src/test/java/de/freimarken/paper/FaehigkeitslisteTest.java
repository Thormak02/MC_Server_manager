package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Faehigkeitsart;
import de.freimarken.kern.Faehigkeitswerte;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Leser der Faehigkeiten [08.12.2026, E2, J2]. */
class FaehigkeitslisteTest {

    private final List<String> klagen = new ArrayList<>();
    private final List<String> bericht = new ArrayList<>();

    /** Die Berufe der ausgelieferten config.yml - mit Spezialisierungen. */
    static final de.freimarken.kern.Berufsverzeichnis BERUFE = Berufsliste.listeAus(
            datei().getConfigurationSection("berufe.liste")).verzeichnis();

    static YamlConfiguration datei() {
        return YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(
                Faehigkeitsliste.class.getResourceAsStream("/config.yml"),
                java.nio.charset.StandardCharsets.UTF_8));
    }

    private Faehigkeitswerte lies(String yaml) {
        return Faehigkeitsliste.lies(YamlConfiguration.loadConfiguration(new StringReader(yaml)),
                BERUFE, klagen, bericht);
    }

    @Test
    @DisplayName("1 - Die ausgelieferte Datei ergibt genau die Vorgabe, ohne Klage")
    void ausgeliefert() {
        Faehigkeitswerte w = Faehigkeitsliste.lies(YamlConfiguration.loadConfiguration(
                new java.io.InputStreamReader(
                        Faehigkeitsliste.class.getResourceAsStream("/config.yml"),
                        java.nio.charset.StandardCharsets.UTF_8)), BERUFE, klagen, bericht);
        assertEquals(List.of(), klagen);
        assertEquals(Faehigkeitswerte.VORGABE, w);
    }

    @Test
    @DisplayName("2 - Eigene Werte kommen an; Fehler fallen mit Klage weg")
    void eigeneWerte() {
        Faehigkeitswerte w = lies("""
                berufsstufen:
                  faehigkeiten:
                    bergmann: { 1: erzspuersinn, 2: zauberei, 3: faehrte }
                    jaeger: { 1: faehrte }
                  werkzeug:
                    bergmann: ["*_pickaxe", "Bad Name!"]
                  nur-links: [fischer]
                  werte:
                    erzspuersinn: { dauer: 5, abklingzeit: 0, radius: 99, hoechstens: 3, erze: [gold_ore] }
                    schnellbiss: { warten-von: 200, warten-bis: 100 }
                    unsinn: { dauer: 1 }
                """);
        assertEquals(java.util.Map.of(1, Faehigkeitsart.ERZSPUERSINN, 3,
                Faehigkeitsart.FAEHRTE), w.zuordnung().get("bergmann"));
        assertEquals(java.util.Map.of(), w.zuordnung().get("jaeger"));
        assertEquals(List.of("*_pickaxe"), w.werkzeug().get("bergmann"));
        Faehigkeitswerte.Einstellung e = w.einstellung(Faehigkeitsart.ERZSPUERSINN);
        assertEquals(5, e.dauer());
        assertEquals(0, e.abklingzeit());
        assertEquals(8, e.zahl("radius"));
        assertEquals(3, e.zahl("hoechstens"));
        assertEquals(List.of("gold_ore"), e.liste());
        assertEquals(40, w.einstellung(Faehigkeitsart.SCHNELLBISS).zahl("warten-von"));
        assertEquals(160, w.einstellung(Faehigkeitsart.SCHNELLBISS).zahl("warten-bis"));
        for (String teil : List.of("zauberei", "haengt schon", "Bad Name!", "radius",
                "warten-von 200", "unsinn")) {
            assertTrue(klagen.stream().anyMatch(k -> k.contains(teil)), teil + klagen);
        }
    }
    @Test
    @DisplayName("3 - Zuordnung nur an Grundberufen: Tippfehler und Spezialisierung fallen mit Klage weg")
    void nurGrundberufe() {
        Faehigkeitswerte w = lies("""
                berufsstufen:
                  faehigkeiten:
                    bergman: { 1: erzspuersinn }
                    steinmetz: { 2: aderabbau }
                    bergmann: { 3: grubenlicht }
                """);
        assertEquals(java.util.Set.of("bergmann"), w.zuordnung().keySet());
        assertTrue(klagen.stream().anyMatch(k -> k.contains("\"bergman\" ist kein Grundberuf")),
                klagen.toString());
        assertTrue(klagen.stream().anyMatch(k -> k.contains("\"steinmetz\" ist kein Grundberuf")),
                klagen.toString());
        assertEquals(2, klagen.size(), klagen.toString());
    }

    @Test
    @DisplayName("4 - Fehlt die Zuordnung, geht auch die Vorgabe durch den Grundberuf-Riegel")
    void vorgabeDurchDenRiegel() {
        de.freimarken.kern.Berufsverzeichnis ohneBauer = de.freimarken.kern.Berufsverzeichnis
                .ausAngaben(List.of(new de.freimarken.kern.Berufsangabe("bergmann", null)));
        Faehigkeitswerte w = Faehigkeitsliste.lies(YamlConfiguration.loadConfiguration(
                new StringReader("berufsstufen: {}")), ohneBauer, klagen, bericht);
        assertEquals(java.util.Set.of("bergmann"), w.zuordnung().keySet());
        assertTrue(bericht.stream().anyMatch(k -> k.contains("\"bauer\" ist kein Grundberuf")),
                bericht.toString());
    }

    @Test
    @DisplayName("5 - Weltliste je Art: gelesen, leer = Rahmen, Unsinn faellt mit Klage weg")
    void weltliste() {
        Faehigkeitswerte w = lies("""
                berufsstufen:
                  werte:
                    aderabbau: { welten: [kornmark, "Nicht da!"] }
                    erzspuersinn: { welten: [] }
                """);
        assertEquals(java.util.Set.of("kornmark"),
                w.einstellung(Faehigkeitsart.ADERABBAU).welten());
        assertTrue(w.einstellung(Faehigkeitsart.ERZSPUERSINN).welten().isEmpty());
        assertTrue(klagen.stream().anyMatch(k -> k.contains("Nicht da!")), klagen.toString());
    }

    @Test
    @DisplayName("J4 - Weltliste gegen welten: Tippfehler faellt weg; bleibt nichts, wirkt sie NIRGENDS")
    void weltlisteGegenBekannte() {
        Faehigkeitswerte w = lies("""
                welten:
                  kornmark: {}
                  hochwald: {}
                berufsstufen:
                  werte:
                    erzspuersinn: { welten: [kornmark, kornmrk] }
                    faehrte: { welten: [kornmrk] }
                    aderabbau: { welten: [] }
                """);
        assertEquals(java.util.Set.of("kornmark"),
                w.einstellung(Faehigkeitsart.ERZSPUERSINN).welten());
        assertTrue(klagen.stream().anyMatch(k -> k.contains("\"kornmrk\" steht nicht unter"
                + " welten:")), klagen.toString());
        assertEquals(Faehigkeitswerte.Einstellung.NIRGENDS,
                w.einstellung(Faehigkeitsart.FAEHRTE).welten());
        assertTrue(!w.einstellung(Faehigkeitsart.FAEHRTE).wirktIn("kornmark")
                && !w.einstellung(Faehigkeitsart.FAEHRTE).wirktIn("kornmrk"));
        assertTrue(klagen.stream().anyMatch(k -> k.contains("NIRGENDS")), klagen.toString());
        assertTrue(w.einstellung(Faehigkeitsart.ADERABBAU).wirktIn("hochwald"),
                "leere Liste: ueberall");
    }

    @Test
    @DisplayName("J4a - pflanzen nur Feldfruechte; sofort-Arten ohne Dauer")
    void pflanzenUndSofort() {
        Faehigkeitswerte w = lies("""
                berufsstufen:
                  werte:
                    giesskanne: { dauer: 30, pflanzen: [wheat, melon_stem, sugar_cane, oak_sapling, pitcher_crop] }
                    glueckskoeder: { dauer: 0 }
                """);
        assertEquals(List.of("wheat"), w.einstellung(Faehigkeitsart.GIESSKANNE).liste());
        for (String weg : List.of("melon_stem", "sugar_cane", "oak_sapling", "pitcher_crop")) {
            assertTrue(klagen.stream().anyMatch(k -> k.contains("\"" + weg + "\" ist hier"
                    + " nicht erlaubt (erlaubt: wheat,")), weg + " " + klagen);
        }
        assertEquals(0, w.einstellung(Faehigkeitsart.GIESSKANNE).dauer());
        assertTrue(klagen.stream().anyMatch(k -> k.contains("giesskanne.dauer")), klagen.toString());
        assertEquals(Faehigkeitsart.GLUECKSKOEDER.vorgabeDauer(),
                w.einstellung(Faehigkeitsart.GLUECKSKOEDER).dauer(),
                "Dauer 0 nur fuer sofort-Arten");
    }

    @Test
    @DisplayName("8 - Tiefseefang: Schatztabelle nur nackte, nie verzauberbare Namen; Kraftschlag nimmt Muster, Ganzer Stamm nicht")
    void schaetzeUndMuster() {
        Faehigkeitswerte w = lies("""
                berufsstufen:
                  werte:
                    tiefseefang:
                      chance-prozent: 100
                      schaetze:
                        saddle: 5
                        enchanted_book: 9
                        bow: 9
                        fishing_rod: 9
                        diamond_sword: 9
                        "name_tag[enchantments={mending:1}]": 9
                        stone: 0
                        kein_ding: 3
                    kraftschlag: { holz: ["*_log", "Bad*Name"] }
                    ganzer-stamm: { holz: ["*_log", oak_log] }
                """);
        assertEquals(java.util.Map.of("saddle", 5),
                w.einstellung(Faehigkeitsart.TIEFSEEFANG).tabelle());
        assertEquals(100, w.einstellung(Faehigkeitsart.TIEFSEEFANG).zahl("chance-prozent"));
        for (String teil : List.of("enchanted_book laesst sich verzaubern",
                "bow laesst sich verzaubern", "fishing_rod laesst sich verzaubern",
                "diamond_sword laesst sich verzaubern", "kein nackter Materialname",
                "stone: erwartet wird ein Gewicht", "kein_ding ist kein Material")) {
            assertTrue(klagen.stream().anyMatch(k -> k.contains(teil)), teil + klagen);
        }
        assertEquals(List.of("*_log"), w.einstellung(Faehigkeitsart.KRAFTSCHLAG).liste());
        assertEquals(List.of("oak_log"), w.einstellung(Faehigkeitsart.GANZER_STAMM).liste(),
                "die Kette fragt contains - ein Muster faende dort nie etwas");
        assertTrue(klagen.stream().anyMatch(k -> k.contains("\"*_log\" ist kein Materialname")),
                klagen.toString());
    }
}
