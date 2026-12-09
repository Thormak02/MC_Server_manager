package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bankfachwerte;
import java.io.StringReader;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Der Leser von bankfach: und die Seiten des Kaemmerers [07.12.2026, C3]. */
class BankfachlisteTest {

    private static Bankfachliste.Ergebnis lies(String yaml) {
        return Bankfachliste.ausKonfiguration(
                YamlConfiguration.loadConfiguration(new StringReader(yaml)));
    }

    @Test
    @DisplayName("1 - Die ausgelieferte Datei ergibt genau die Vorgabe, ohne Klage")
    void ausgeliefert() {
        Bankfachliste.Ergebnis e = Bankfachliste.ausKonfiguration(
                YamlConfiguration.loadConfiguration(new java.io.InputStreamReader(
                        Bankfachliste.class.getResourceAsStream("/config.yml"),
                        java.nio.charset.StandardCharsets.UTF_8)));
        assertEquals(List.of(), e.klagen());
        assertEquals(Bankfachwerte.VORGABE, e.werte());
        assertEquals(List.of("klein", "gross"), List.copyOf(e.werte().groessen().keySet()));
    }

    @Test
    @DisplayName("2 - Eigene Werte: Reihen, Hoechstzahl, Raeumung 0, neue Groesse ohne Sprungschutz")
    void eigeneWerte() {
        Bankfachliste.Ergebnis e = lies("""
                bankfach:
                  an: false
                  groessen:
                    klein: { reihen: 2, miete-je-woche: 1000 }
                    riesig: { reihen: 6, miete-je-woche: 50000 }
                  hoechstens-je-spieler: 2
                  raeumung-nach-wochen: 0
                """);
        assertEquals(List.of(), e.klagen());
        Bankfachwerte w = e.werte();
        assertFalse(w.an());
        assertEquals(new Bankfachwerte.Groesse(2, 1_000L), w.groessen().get("klein"));
        assertEquals(54, w.groessen().get("riesig").plaetze());
        assertEquals(2, w.hoechstensJeSpieler());
        assertEquals(0, w.raeumungNachWochen());
    }

    @Test
    @DisplayName("3 - Sprungschutz: klein ueber Faktor 2 nur mit Bestaetigung")
    void sprung() {
        String ohne = """
                bankfach:
                  groessen:
                    klein: { reihen: 3, miete-je-woche: 9000 }
                """;
        Bankfachliste.Ergebnis e = lies(ohne);
        assertEquals(1_500L, e.werte().groessen().get("klein").mieteJeWoche());
        assertTrue(e.klagen().get(0).contains("bankfach-klein"), e.klagen().toString());
        Bankfachliste.Ergebnis mit = lies(ohne + """
                wirtschaft:
                  sprung-bestaetigt:
                    bankfach-klein: "1500 -> 9000"
                """);
        assertEquals(9_000L, mit.werte().groessen().get("klein").mieteJeWoche());
    }

    @Test
    @DisplayName("4 - Falscher Name, zu viele Reihen, fehlende Miete: beklagt, uebersprungen")
    void klagen() {
        Bankfachliste.Ergebnis e = lies("""
                bankfach:
                  groessen:
                    bestaetigen: { reihen: 3, miete-je-woche: 100 }
                    Gross: { reihen: 3, miete-je-woche: 100 }
                    mittel: { reihen: 3 }
                    breit: { reihen: 9, miete-je-woche: 100 }
                """);
        assertEquals(List.of("breit"), List.copyOf(e.werte().groessen().keySet()));
        assertEquals(3, e.werte().groessen().get("breit").reihen(), "Vorgabe 3 statt 9");
        assertEquals(4, e.klagen().size(), e.klagen().toString());
    }

    private static Figurmenue.Kammerlage lage(String schuld) {
        return new Figurmenue.Kammerlage("Kaemmerer Ulrich", List.of(
                new Figurmenue.Fachzeile(1, "klein", 27, "1.500 Mark", "13.12.2026", schuld)),
                List.of(new Figurmenue.Mietgroesse("klein", 27, "1.500 Mark"),
                        new Figurmenue.Mietgroesse("gross", 54, "4.000 Mark")), schuld, 3);
    }

    private static Menuetafel.Eintrag an(Menuetafel t, int fach) {
        return t.eintraege().stream().filter(x -> x.fach() == fach).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("5 - Kaemmerer: Mietknoepfe fuehren zur Bestaetigung, Ja tippt den Befehl")
    void kaemmerer() {
        Menuetafel start = Figurmenue.kaemmerer(lage(null));
        assertEquals(new Menuetafel.Ziel.Seite("ja-mieten:klein"), an(start, 10).ziel());
        assertEquals(new Menuetafel.Ziel.Seite("ja-mieten:gross"), an(start, 11).ziel());
        assertEquals(new Menuetafel.Ziel.Seite("kf-fach:1"), an(start, 27).ziel());
        assertTrue(start.eintraege().stream().noneMatch(x -> x.fach() == 22), "keine Schuld");
        Menuetafel ja = Figurmenue.mietenJa(lage(null), "gross");
        assertEquals(new Menuetafel.Ziel.Befehl("bankfach mieten gross bestaetigen"),
                an(ja, Schmiedmenue.FACH_JA).ziel());
        Menuetafel weg = Figurmenue.kuendigenJa(lage(null), 1);
        assertEquals(new Menuetafel.Ziel.Befehl("bankfach kuendigen 1 bestaetigen"),
                an(weg, Schmiedmenue.FACH_JA).ziel());
    }

    @Test
    @DisplayName("6 - Fachseite: 'Fach oeffnen' oeffnet das Fenster [J5]; gesperrt: kein Oeffnen, Zahlen")
    void fachseite() {
        Menuetafel offen = Figurmenue.fach(lage(null), 1);
        assertEquals(new Menuetafel.Ziel.Seite("kf-oeffnen:1"), an(offen, 20).ziel());
        assertEquals("ender_chest", an(offen, 20).gegenstand());
        assertEquals(new Menuetafel.Ziel.Seite("ja-kuendigen:1"), an(offen, 24).ziel());
        Menuetafel zu = Figurmenue.fach(lage("1.500 Mark"), 1);
        assertTrue(zu.eintraege().stream().noneMatch(x -> x.fach() == 20),
                "gesperrt: kein Oeffnen-Knopf");
        assertEquals(new Menuetafel.Ziel.Befehl("bankfach zahlen"), an(zu, 24).ziel());
        assertEquals(new Menuetafel.Ziel.Befehl("bankfach zahlen"),
                an(Figurmenue.kaemmerer(lage("1.500 Mark")), 22).ziel());
        assertEquals(-1, Ortsmenues.nummer("+1"));
        assertEquals(-1, Ortsmenues.nummer("0"));
        assertEquals(12, Ortsmenues.nummer("12"));
    }
}
