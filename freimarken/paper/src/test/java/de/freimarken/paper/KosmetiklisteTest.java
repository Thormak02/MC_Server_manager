package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bedingungsart;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Wechselwerte;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Leser der Kosmetik im Muenzhaus - was er annimmt, was er verwirft, und was er SAGT.
 *
 * <p>Dieselbe Bauart wie {@code MuenzlisteTest}: Die Datei kommt als Textblock herein, das
 * Ergebnis geht heraus - ohne Server. Je Riegel ein Posten, der an genau diesem Riegel
 * scheitert, neben einem guten, der bleiben muss.
 */
@DisplayName("Der Leser der Kosmetik")
class KosmetiklisteTest {

    /** Zwei Welten, gegen die die Welten der Laufspur und des Feuerwerks geprueft werden. */
    private static final String WELTEN = """
            welten:
              markstadt:
                art: raster
              altfurt:
                art: flach
            """;

    private static Kosmetikliste.Ergebnis lies(String yaml, Set<String> katalog) {
        return Kosmetikliste.ausKonfiguration(
                YamlConfiguration.loadConfiguration(new StringReader(yaml)), katalog,
                Wechselwerte.VORGABE);
    }

    private static Kosmetikliste.Ergebnis lies(String yaml) {
        return lies(yaml, Set.of("kuerbishut"));
    }

    private static boolean klagtUeber(Kosmetikliste.Ergebnis ergebnis, String stueck) {
        return ergebnis.klagen().stream().anyMatch(klage -> klage.contains(stueck));
    }

    private static boolean berichtetUeber(Kosmetikliste.Ergebnis ergebnis, String stueck) {
        return ergebnis.bericht().stream().anyMatch(zeile -> zeile.contains(stueck));
    }

    /** Die ausgelieferte config.yml, gelesen wie beim Start. */
    private YamlConfiguration ausgeliefert() throws Exception {
        try (var strom = getClass().getResourceAsStream("/config.yml")) {
            assertTrue(strom != null, "config.yml liegt nicht im Klassenpfad");
            return YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
        }
    }

    @Test
    @DisplayName("1 - die ausgelieferte config.yml bringt GENAU die Vorgabe des Programms")
    void ausgelieferteDatei() throws Exception {
        // DIE NAHT zwischen Datei und Programm - in beide Richtungen: Die Vorgabe hat ihre
        // eigene Probe in KosmetikwerteTest, hier steht, dass die Datei dasselbe sagt.
        // Mit festem Tag [09.12.2026, A4 Befund 3]: "gerade gueltig" zaehlt am 9. Dezember.
        var ergebnis = Kosmetikliste.ausKonfiguration(ausgeliefert(), Set.of("kuerbishut",
                "blumenkiste", "musikscheibe", "rathausglocke"), Wechselwerte.VORGABE,
                java.time.LocalDate.of(2026, 12, 9));

        assertEquals(List.of(), ergebnis.klagen(), "die ausgelieferte Datei klagt");
        assertEquals(Kosmetikwerte.VORGABE, ergebnis.werte());
        assertEquals(List.of(
                // [09.12.2026, C14] +2 Pferdekosmetik (Decke, Namensfarbe).
                // [08.12.2026] 48 Posten mit den neuen, den Saisonposten (A4/E9) und den
                // Spuren fuer Pfeil, Flug und Ritt (A2/E7).
                // [12.12.2026, I44] +2 weitere Heimatpunkte (5 und 8 Goldmark).
                // [Q45 G3] +7 Titel der Minibosse (Merge 45).
                // [B48] +14 Titelstufen 10/50, +1 Wochenbester Bezwinger: 79, titel 42.
                // [R49 A] +10 Titelleitern der Vanilla-Bosse und Dorfretter: 89, titel 52.
                // [R55 A55] +1 Aura im Stand: 90, aura 1.
                "Kosmetik: 90 Posten (je Art: titel 52, namensfarbe 5, chatfarbe 4, laufspur 7,"
                        + " feuerwerk 4, stadtbanner 2, kartenfarbe 2, pfeilspur 2, flugspur 1,"
                        + " reitspur 1, pferdedecke 1, pferdename 1, haustier 5, heimatplatz 2,"
                        + " aura 1)"
                        + " von 2 Goldmark (2000 Mark) bis 8 Goldmark (8000"
                        + " Mark); der teuerste ist heimatplatz-zwei. Nur als Belohnung:"
                        + " titel-spurensucher, titel-entdecker, titel-hafenkapitaen,"
                        + " titel-turmlaeufer, titel-reiter, titel-himmelsstuermer,"
                        + " titel-meisterschuetze, titel-faehrtenleser, titel-goenner,"
                        + " titel-maezen, titel-stadtvater, titel-bezwinger-hochwald,"
                        + " titel-bezwinger-kornmark, titel-bezwinger-stollenberg,"
                        + " titel-bezwinger-nether, titel-bezwinger-end,"
                        + " titel-bezwinger-wolkenwerder, titel-bezwinger-hafenwerder,"
                        + " titel-held-hochwald, titel-legende-hochwald,"
                        + " titel-held-kornmark, titel-legende-kornmark,"
                        + " titel-held-stollenberg, titel-legende-stollenberg,"
                        + " titel-held-nether, titel-legende-nether, titel-held-end,"
                        + " titel-legende-end, titel-held-wolkenwerder,"
                        + " titel-legende-wolkenwerder, titel-held-hafenwerder,"
                        + " titel-legende-hafenwerder, titel-bezwinger-der-woche,"
                        + " titel-witherbezwinger, titel-seelenfuerst,"
                        + " titel-witherlegende, titel-waerterbezwinger,"
                        + " titel-stille-der-tiefe, titel-tiefenlegende,"
                        + " titel-drachentoeter, titel-drachenbann,"
                        + " titel-herr-des-endes, titel-dorfretter."
                        + " Saison: 8 Posten (laufspur-schnee"
                        + " 12/1, titel-winterwanderer 12, feuerwerk-silvester 12/1,"
                        + " laufspur-bluete 4/5, titel-maienkoenig 5, laufspur-irrlicht 10,"
                        + " titel-erntedank 9/10, pfeilspur-sternschnuppe 8), gerade gueltig: 3.",
                "Kosmetik im Betrieb: Titel und Namensfarbe im Chat ja, in der Tabliste ja,"
                        + " ueber dem Kopf ja; Laufspur alle 150 ms mit 2 Partikeln, sichtbar"
                        + " bis 32 Bloecke, in markstadt, altfurt, freistaedte, hafenwerder,"
                        + " wolkenwerder; Feuerwerk 40 Ticks nach dem Beitritt, je Spieler"
                        + " hoechstens alle 30 Minuten, fuer alle hoechstens alle 5 Sekunden,"
                        + " in markstadt, altfurt, freistaedte, hafenwerder, wolkenwerder;"
                        + " Karte an, Vorgabefarbe #9aa5ab, Flaeche 35 %, Rand 80 %, Banner"
                        + " 2fach; Pfeilspur alle 2 Ticks mit 2 Partikeln, hoechstens 100 Ticks je"
                        + " Pfeil; Flugspur alle 4 Ticks mit 3 Partikeln ab 0.5 Bloecken Weg;"
                        + " Reitspur alle 4 Ticks mit 2 Partikeln ab 0.5 Bloecken Weg, im"
                        + " Rennen ja, auf 9 Reittierarten; Aura alle 10 Ticks mit 4 Partikeln"
                        + " nach 1000 ms Stillstand."),
                ergebnis.bericht(), "nur die zwei Rechenproben - sonst fehlte eine Zeile");
    }

    @Test
    @DisplayName("2 - jede Art kommt vollstaendig an, in der Folge der Datei")
    void jedeArt() {
        var ergebnis = lies(WELTEN + """
                muenzhaus:
                  kosmetik:
                    posten:
                      zuerst-titel:
                        art: titel
                        preis: 0
                        bedingungen:
                          parzellen: 2
                      rot:
                        art: namensfarbe
                        preis: 4
                        farbe: Red
                      himmel:
                        art: chatfarbe
                        preis: 3
                        farbe: "#9FD3FF"
                      glut:
                        art: laufspur
                        preis: 5
                        partikel: dust
                        farbe: "#ff7a1a"
                      herzen:
                        art: laufspur
                        preis: 5
                        partikel: heart
                      stern:
                        art: feuerwerk
                        preis: 5
                        form: star
                        farben: ["#c6a15b", "#ffffff"]
                        verblassen: ["#000000"]
                        funkeln: true
                      kreuz:
                        art: stadtbanner
                        preis: 5
                        grund: "#8c3431"
                        zeichen: ["kreuz #c6a15b", "rand #2b2b2b"]
                      forst:
                        art: kartenfarbe
                        preis: 4
                        farbe: "#395948"
                """);

        assertEquals(List.of(), ergebnis.klagen());
        var werte = ergebnis.werte();
        assertEquals(List.of("zuerst-titel", "rot", "himmel", "glut", "herzen", "stern",
                "kreuz", "forst"), werte.schluessel());
        assertEquals(0L, werte.posten("zuerst-titel").orElseThrow().preis());
        assertEquals(Map.of(Bedingungsart.PARZELLEN, 2L),
                werte.posten("zuerst-titel").orElseThrow().bedingungen());
        assertEquals(new Kosmetikposten.Namensfarbe("red"),
                werte.posten("rot").orElseThrow().merkmal());
        assertEquals(new Kosmetikposten.Chatfarbe("#9fd3ff"),
                werte.posten("himmel").orElseThrow().merkmal());
        assertEquals(new Kosmetikposten.Laufspur("dust", Optional.of("#ff7a1a")),
                werte.posten("glut").orElseThrow().merkmal());
        assertEquals(new Kosmetikposten.Laufspur("heart", Optional.empty()),
                werte.posten("herzen").orElseThrow().merkmal());
        assertEquals(new Kosmetikposten.Feuerwerk("star", List.of("#c6a15b", "#ffffff"),
                        List.of("#000000"), true, false),
                werte.posten("stern").orElseThrow().merkmal(),
                "schweif fehlt und heisst darum false");
        assertEquals("grund: #8c3431, zeichen: [kreuz #c6a15b, rand #2b2b2b]",
                werte.posten("kreuz").orElseThrow().merkmal().text());
        assertEquals(Kosmetikart.KARTENFARBE, werte.posten("forst").orElseThrow().art());
    }

    @Test
    @DisplayName("3 - ein kaputter Posten faellt GANZ weg, mit genau einer Klage - je Riegel")
    void eineKlageJeRiegel() {
        // Je Weg: der kaputte Posten, und woran die Klage zu erkennen ist. Ein guter
        // Posten steht daneben und muss bleiben - sonst prueft die Probe nicht den Riegel,
        // sondern nur, dass ueberhaupt etwas wegfaellt.
        String vorlage = """
                muenzhaus:
                  kosmetik:
                    posten:
                      gut:
                        art: titel
                        preis: 2
                      schlecht:
                %s
                """;
        String[][] wege = {
                {"        \"zwei\"", "ist kein Posten"},
                {"        preis: 2", "ist null - erwartet wird eine der Arten"},
                {"        art: krone\n        preis: 2", "\"krone\" - erwartet wird eine der"},
                {"        art: titel\n        preis: 2000000", "GOLDMARK"},
                {"        art: titel\n        preis: 2\n        bedingungen:\n"
                        + "          heimatpunkte: 1", "keine Bedingung, die"},
                {"        art: titel\n        preis: 2\n        farbe: gold",
                        "schlecht.farbe gehoert nicht zu einem Posten der Art titel"},
                {"        art: namensfarbe\n        preis: 2\n        farbe: \"#ffaa00\"",
                        "ist kein Name"},
                {"        art: namensfarbe\n        preis: 2\n        farbe: rosa",
                        "Die Namensfarbe \"rosa\" gibt es nicht"},
                {"        art: namensfarbe\n        preis: 2\n        farbe: #ffaa00",
                        "Anfuehrungszeichen"},
                {"        art: chatfarbe\n        preis: 2\n        farbe: rosa",
                        "Die Chatfarbe \"rosa\" gibt es nicht"},
                {"        art: chatfarbe\n        preis: 2\n        farbe: \"#ffaa0\"",
                        "weder ein Farbname noch"},
                {"        art: laufspur\n        preis: 2\n        partikel: funkenregen",
                        "Den Partikel \"funkenregen\" kennt dieser Server nicht"},
                {"        art: laufspur\n        preis: 2\n        partikel: dust",
                        "Der Partikel dust braucht eine farbe"},
                {"        art: laufspur\n        preis: 2\n        partikel: heart\n"
                        + "        farbe: \"#ff0000\"", "die Zeile farbe wirkte nie"},
                {"        art: laufspur\n        preis: 2\n        partikel: block",
                        "braucht Angaben, die diese Datei nicht beschreiben kann"},
                {"        art: feuerwerk\n        preis: 2\n        form: rakete\n"
                        + "        farben: [\"#ffffff\"]", "Die Feuerwerksform \"rakete\""},
                {"        art: feuerwerk\n        preis: 2\n        form: star\n"
                        + "        farben: []", "0 Farben, erlaubt sind 1 bis 8"},
                {"        art: feuerwerk\n        preis: 2\n        form: star\n"
                        + "        farben: [\"#ffffff\"]\n        funkeln: ja",
                        "funkeln ist \"ja\" und kein Ja oder Nein"},
                {"        art: stadtbanner\n        preis: 2\n        grund: \"#8c3431\"\n"
                        + "        zeichen: [\"stern #ffffff\"]", "Die Bannerform \"stern\""},
                {"        art: stadtbanner\n        preis: 2\n        grund: \"#8c3431\"\n"
                        + "        zeichen: [\"rand #000000\", \"rand #000000\","
                        + " \"rand #000000\", \"rand #000000\", \"rand #000000\","
                        + " \"rand #000000\", \"rand #000000\"]", "1 bis 6 Zeichen, nicht 7"},
                {"        art: kartenfarbe\n        preis: 2\n        farbe: green",
                        "ist keine Farbe wie #9fd3ff"},
        };
        for (String[] weg : wege) {
            var ergebnis = lies(String.format(vorlage, weg[0]));

            assertEquals(List.of("gut"), ergebnis.werte().schluessel(),
                    "der gute Posten muss bleiben bei: " + weg[0]);
            assertEquals(1, ergebnis.klagen().size(),
                    "genau eine Klage bei: " + weg[0] + " - " + ergebnis.klagen());
            assertTrue(klagtUeber(ergebnis, "muenzhaus.kosmetik.posten.schlecht"),
                    ergebnis.klagen().toString());
            assertTrue(klagtUeber(ergebnis, weg[1]),
                    "erwartet \"" + weg[1] + "\" in " + ergebnis.klagen());
            assertTrue(klagtUeber(ergebnis, "die uebrigen gelten"),
                    ergebnis.klagen().toString());
        }
    }

    @Test
    @DisplayName("4 - ein Name, der nicht taugt, nimmt seinen Posten mit")
    void nameTaugtNicht() {
        var ergebnis = lies("""
                muenzhaus:
                  kosmetik:
                    posten:
                      "Mein Titel":
                        art: titel
                        preis: 2
                """);

        assertTrue(klagtUeber(ergebnis, "der Name taugt nicht"), ergebnis.klagen().toString());
        assertEquals(List.of(), ergebnis.werte().posten());
    }

    @Test
    @DisplayName("5 - ein Name, der auch im Katalog steht: Die Klage nennt beide Stellen")
    void schluesselDoppeltImKatalog() {
        // DER GEMEINSAME NAMENSRAUM: /mark muenzhaus kaufen kuerbishut kauft genau eines.
        // Der Katalogposten bleibt, der Kosmetikposten faellt weg.
        var ergebnis = lies("""
                muenzhaus:
                  kosmetik:
                    posten:
                      kuerbishut:
                        art: titel
                        preis: 2
                      titel-gut:
                        art: titel
                        preis: 2
                """, Set.of("kuerbishut"));

        assertEquals(List.of("titel-gut"), ergebnis.werte().schluessel());
        assertEquals(1, ergebnis.klagen().size(), ergebnis.klagen().toString());
        assertTrue(klagtUeber(ergebnis, "muenzhaus.kosmetik.posten.kuerbishut"),
                ergebnis.klagen().toString());
        assertTrue(klagtUeber(ergebnis, "muenzhaus.katalog.kuerbishut"),
                ergebnis.klagen().toString());

        // Die Gegenrichtung: Ohne den Katalogposten geht derselbe Posten durch.
        assertEquals(List.of("kuerbishut", "titel-gut"), lies("""
                muenzhaus:
                  kosmetik:
                    posten:
                      kuerbishut:
                        art: titel
                        preis: 2
                      titel-gut:
                        art: titel
                        preis: 2
                """, Set.of("blumenkiste")).werte().schluessel());
    }

    @Test
    @DisplayName("6 - die AUSGELIEFERTEN Posten gehen durch denselben Riegel, gemeldet im Bericht")
    void vorgabeDurchDenselbenRiegel() {
        // Werkswert durch dieselben Riegel: Fehlt der Unterabschnitt, gelten die
        // ausgelieferten Posten - und einer davon kann einen Namen tragen, den der
        // Betreiber im Katalog vergeben hat. Getippt hat ihn niemand, darum BERICHT und
        // keine Klage: Eine Klage verhinderte jedes Neuladen.
        var ergebnis = lies("wirtschaft:\n  grundpreis: 25000\n", Set.of("titel-wanderer"));

        assertEquals(List.of(), ergebnis.klagen());
        assertFalse(ergebnis.werte().schluessel().contains("titel-wanderer"),
                ergebnis.werte().schluessel().toString());
        assertEquals(89, ergebnis.werte().posten().size()); // [B48] 63 + 15, [R49] + 10, [R55] + 1
        assertTrue(berichtetUeber(ergebnis, "muenzhaus.kosmetik.posten.titel-wanderer"
                + " steht auch unter muenzhaus.katalog.titel-wanderer"),
                ergebnis.bericht().toString());
    }

    @Test
    @DisplayName("7 - fehlt der Unterabschnitt, gilt die Vorgabe ohne eine Zeile je Schluessel")
    void fehlenderUnterabschnitt() {
        // Jeder Server mit einer config.yml von vor der Kosmetik. Die Sammelzeile von
        // Muenzliste nennt den Unterabschnitt; hier stehen nur die zwei Rechenproben.
        var ergebnis = lies("wirtschaft:\n  grundpreis: 25000\n");

        assertEquals(Kosmetikwerte.VORGABE, ergebnis.werte());
        assertEquals(List.of(), ergebnis.klagen());
        assertEquals(2, ergebnis.bericht().size(), ergebnis.bericht().toString());
    }

    @Test
    @DisplayName("8 - ein LEERER Postenabschnitt gilt, und eine Liste, die keine ist, wird beklagt")
    void leerUndKeineListe() {
        var leer = lies("muenzhaus:\n  kosmetik:\n    posten: {}\n");
        assertEquals(List.of(), leer.klagen());
        assertEquals(List.of(), leer.werte().posten(),
                "wer alles herausnimmt, will keine Kosmetik - nicht die Vorgabe zurueck");
        assertTrue(berichtetUeber(leer, "Kosmetik: keine Posten"), leer.bericht().toString());

        var keine = lies("muenzhaus:\n  kosmetik:\n    posten: \"sechs\"\n");
        assertTrue(klagtUeber(keine, "keine Liste von Posten"), keine.klagen().toString());
        assertEquals(Kosmetikwerte.VORGABE_POSTEN, keine.werte().posten());
    }

    @Test
    @DisplayName("9 - zu viele Posten: die letzten fallen weg (R49), nie die ganze Liste;"
            + " die Betriebswerte bleiben")
    void zuVielePosten() {
        StringBuilder datei = new StringBuilder("muenzhaus:\n  kosmetik:\n"
                + "    laufspur:\n      anzahl: 7\n    posten:\n");
        // Eine Zeile ueber der Grenze ab Werk (R49: 100 aus der Datei, frueher fest 80).
        for (int nummer = 0; nummer <= Kosmetikwerte.POSTENGRENZE_VORGABE; nummer++) {
            datei.append("      titel-").append(nummer)
                    .append(":\n        art: titel\n        preis: 2\n");
        }

        var ergebnis = lies(datei.toString());

        assertTrue(klagtUeber(ergebnis, "Es fallen die letzten 1 weg: titel-100"),
                ergebnis.klagen().toString());
        assertFalse(klagtUeber(ergebnis, "Die ganze Postenliste ist verworfen"),
                ergebnis.klagen().toString());
        assertEquals(Kosmetikwerte.POSTENGRENZE_VORGABE, ergebnis.werte().posten().size());
        assertEquals("titel-99", ergebnis.werte().posten().getLast().schluessel());
        assertEquals(7, ergebnis.werte().spur().anzahl(), "die Laufspur stand ja richtig da");
    }

    @Test
    @DisplayName("9b - die Postengrenze steht in der Datei (R49): hoechstens-posten 3 laesst"
            + " drei Posten, ein Wert ueber 200 klagt und es gilt 100")
    void postengrenzeAusDerDatei() {
        StringBuilder datei = new StringBuilder("muenzhaus:\n  kosmetik:\n"
                + "    hoechstens-posten: 3\n    posten:\n");
        for (int nummer = 0; nummer < 5; nummer++) {
            datei.append("      titel-").append(nummer)
                    .append(":\n        art: titel\n        preis: 2\n");
        }
        var ergebnis = lies(datei.toString());
        assertEquals(List.of("titel-0", "titel-1", "titel-2"), ergebnis.werte().posten()
                .stream().map(Kosmetikposten::schluessel).toList());
        assertTrue(klagtUeber(ergebnis, "titel-3, titel-4"), ergebnis.klagen().toString());

        var zuHoch = lies("muenzhaus:\n  kosmetik:\n    hoechstens-posten: 1000\n"
                + "    posten:\n      titel-a:\n        art: titel\n        preis: 2\n");
        assertTrue(klagtUeber(zuHoch, "muenzhaus.kosmetik.hoechstens-posten ist 1000"),
                zuHoch.klagen().toString());
        assertEquals(1, zuHoch.werte().posten().size());
    }

    @Test
    @DisplayName("10 - eine unbekannte Welt wird beklagt und uebersprungen, die uebrigen bleiben")
    void unbekannteWelt() {
        var ergebnis = lies(WELTEN + """
                muenzhaus:
                  kosmetik:
                    laufspur:
                      welten: [markstadt, Altfurt, mondbasis]
                    feuerwerk:
                      welten: []
                """);

        assertEquals(1, ergebnis.klagen().size(), ergebnis.klagen().toString());
        assertTrue(klagtUeber(ergebnis, "muenzhaus.kosmetik.laufspur.welten: Die Welt"
                + " \"mondbasis\" steht nicht in welten:"), ergebnis.klagen().toString());
        assertEquals(List.of("markstadt", "altfurt"),
                List.copyOf(ergebnis.werte().spur().welten()));
        assertEquals(Set.of(), ergebnis.werte().feuerwerk().welten(),
                "eine leere Liste GILT - in keiner Welt");
        assertTrue(berichtetUeber(ergebnis, "muenzhaus.kosmetik.feuerwerk.welten nennt keine"
                + " Welt - das Feuerwerk erscheint damit in KEINER Welt"),
                ergebnis.bericht().toString());
    }

    @Test
    @DisplayName("11 - die Welten ab Werk: eine, die es nicht gibt, faellt weg - im Bericht")
    void vorgabeweltenGeprueft() {
        // Der Abschnitt welten: kennt nur markstadt und altfurt; die Vorgabe nennt fuenf.
        var ergebnis = lies(WELTEN + "muenzhaus:\n  kosmetik:\n    anzeige:\n"
                + "      chat: true\n");

        assertEquals(List.of(), ergebnis.klagen());
        assertEquals(List.of("markstadt", "altfurt"),
                List.copyOf(ergebnis.werte().spur().welten()));
        assertTrue(berichtetUeber(ergebnis, "muenzhaus.kosmetik.laufspur.welten: Die"
                + " ausgelieferte Welt \"hafenwerder\" steht nicht in welten: - sie faellt"
                + " weg."), ergebnis.bericht().toString());
    }

    @Test
    @DisplayName("12 - jede Betriebszahl ausserhalb ihres Bereichs: Klage, und die Vorgabe gilt")
    void betriebszahlenAusserhalb() {
        String[][] wege = {
                {"laufspur:\n      abstand-ms: 49", "abstand-ms ist 49"},
                {"laufspur:\n      abstand-ms: 2001", "abstand-ms ist 2001"},
                {"laufspur:\n      sichtweite: 7", "sichtweite ist 7"},
                {"laufspur:\n      sichtweite: 33", "sichtweite ist 33"},
                {"laufspur:\n      anzahl: 0", "anzahl ist 0"},
                {"laufspur:\n      anzahl: 11", "anzahl ist 11"},
                {"feuerwerk:\n      verzoegerung-ticks: 1", "verzoegerung-ticks ist 1"},
                {"feuerwerk:\n      verzoegerung-ticks: 201", "verzoegerung-ticks ist 201"},
                {"feuerwerk:\n      pause-minuten: -1", "pause-minuten ist -1"},
                {"feuerwerk:\n      pause-minuten: 1441", "pause-minuten ist 1441"},
                {"feuerwerk:\n      abstand-sekunden: -1", "abstand-sekunden ist -1"},
                {"feuerwerk:\n      abstand-sekunden: 61", "abstand-sekunden ist 61"},
                {"karte:\n      deckkraft: -1", "deckkraft ist -1"},
                {"karte:\n      deckkraft: 101", "deckkraft ist 101"},
                {"karte:\n      linie: 101", "linie ist 101"},
                {"karte:\n      banner-groesse: 0", "banner-groesse ist 0"},
                {"karte:\n      banner-groesse: 5", "banner-groesse ist 5"},
                {"karte:\n      vorgabe-farbe: grau", "vorgabe-farbe ist \"grau\""},
                {"karte:\n      an: ja", "karte.an ist kein Ja oder Nein"},
                {"anzeige:\n      kopf: 1", "anzeige.kopf ist kein Ja oder Nein"},
                {"laufspur:\n      anzahl: 2.5", "anzahl ist keine ganze Zahl"},
        };
        for (String[] weg : wege) {
            var ergebnis = lies("muenzhaus:\n  kosmetik:\n    " + weg[0] + "\n");

            assertEquals(1, ergebnis.klagen().size(),
                    "genau eine Klage bei " + weg[0] + ": " + ergebnis.klagen());
            assertTrue(klagtUeber(ergebnis, weg[1]),
                    "erwartet \"" + weg[1] + "\" in " + ergebnis.klagen());
            // DAS GANZE ist die Vorgabe: Die Datei enthaelt sonst nichts. Ein Leser, der
            // auf die Grenze klemmt statt die Vorgabe zu nehmen (sichtweite 65 -> 64),
            // faellt nur so auf - und zwar bei jeder Zahl, nicht nur bei dreien.
            assertEquals(Kosmetikwerte.VORGABE, ergebnis.werte(), weg[0]);
        }
    }

    @Test
    @DisplayName("12b - steht ein WERT, wo ein Abschnitt hingehoert: Klage, und die Vorgabe gilt")
    void keinAbschnitt() {
        // Wer die Kosmetik mit "kosmetik: false" abschalten will, verkaufte sonst weiter -
        // ohne eine Zeile Klage, nur mit Berichtzeilen "steht nicht in deiner config.yml".
        // Abgelehnt wird am TYP, wie beim Katalog.
        var ganz = lies("muenzhaus:\n  kosmetik: false\n");
        assertEquals(1, ganz.klagen().size(), ganz.klagen().toString());
        assertTrue(klagtUeber(ganz, "muenzhaus.kosmetik ist kein Abschnitt (false)"),
                ganz.klagen().toString());
        assertTrue(klagtUeber(ganz, "posten: {}"), "die Klage sagt, wie es richtig geht: "
                + ganz.klagen());
        assertEquals(Kosmetikwerte.VORGABE, ganz.werte());

        for (String teil : List.of("anzeige", "laufspur", "feuerwerk", "karte")) {
            var ergebnis = lies("muenzhaus:\n  kosmetik:\n    " + teil + ": aus\n");

            assertEquals(1, ergebnis.klagen().size(), teil + ": " + ergebnis.klagen());
            assertTrue(klagtUeber(ergebnis, "muenzhaus.kosmetik." + teil
                    + " ist kein Abschnitt (\"aus\")"), ergebnis.klagen().toString());
            assertEquals(Kosmetikwerte.VORGABE, ergebnis.werte(), teil);
        }

        // Die Gegenrichtung: Ein Abschnitt ist keine Klage, auch ein knapper nicht.
        var abschnitt = lies("muenzhaus:\n  kosmetik:\n    laufspur:\n      anzahl: 3\n");
        assertEquals(List.of(), abschnitt.klagen());
        assertEquals(3, abschnitt.werte().spur().anzahl());
    }

    @Test
    @DisplayName("13 - die Grenzen selbst gehen durch, und gelesen wird, was dasteht")
    void betriebszahlenAufDerGrenze() {
        var ergebnis = lies(WELTEN + """
                muenzhaus:
                  kosmetik:
                    anzeige:
                      chat: false
                      tabliste: true
                      kopf: false
                    laufspur:
                      abstand-ms: 50
                      sichtweite: 32
                      anzahl: 10
                      welten: [altfurt]
                    feuerwerk:
                      verzoegerung-ticks: 2
                      pause-minuten: 1440
                      abstand-sekunden: 0
                      welten: [markstadt]
                    karte:
                      an: false
                      vorgabe-farbe: "#ABCDEF"
                      deckkraft: 0
                      linie: 100
                      banner-groesse: 4
                """);

        assertEquals(List.of(), ergebnis.klagen());
        var werte = ergebnis.werte();
        assertEquals(new Kosmetikwerte.Anzeige(false, true, false), werte.anzeige());
        assertEquals(new Kosmetikwerte.Spurwerte(50, 32, 10, Set.of("altfurt")), werte.spur());
        assertEquals(new Kosmetikwerte.Feuerwerkwerte(2, 1440, 0, Set.of("markstadt")),
                werte.feuerwerk());
        assertEquals(new Kosmetikwerte.Kartenwerte(false, "#abcdef", 0, 100, 4),
                werte.karte());
        assertTrue(berichtetUeber(ergebnis, "Laufspur alle 50 ms mit 10 Partikeln, sichtbar"
                + " bis 32 Bloecke, in altfurt; Feuerwerk 2 Ticks nach dem Beitritt, je"
                + " Spieler hoechstens alle 1440 Minuten, fuer alle hoechstens alle 0"
                + " Sekunden, in markstadt; Karte AUS (Stadtschmuck ist nicht zu kaufen),"
                + " Vorgabefarbe #abcdef, Flaeche 0 %, Rand 100 %, Banner 4fach; Pfeilspur"),
                ergebnis.bericht().toString());
    }

    @Test
    @DisplayName("14 - eine fehlende Zeile im vorhandenen Unterabschnitt wird gemeldet")
    void fehlendeZeileGemeldet() {
        var ergebnis = lies("muenzhaus:\n  kosmetik:\n    anzeige:\n      chat: false\n");

        assertEquals(List.of(), ergebnis.klagen());
        assertTrue(berichtetUeber(ergebnis, "muenzhaus.kosmetik.anzeige.kopf steht nicht in"
                + " deiner config.yml - es gilt true."), ergebnis.bericht().toString());
        assertTrue(berichtetUeber(ergebnis, "muenzhaus.kosmetik.posten steht nicht in deiner"
                + " config.yml - es gilt 90 Posten."), ergebnis.bericht().toString());
        assertEquals(Kosmetikwerte.VORGABE_POSTEN, ergebnis.werte().posten());
    }

    @Test
    @DisplayName("15 - die Pruefung im SPIEL: jeder Zweig mit einem guten und einem schlechten Namen")
    void imSpiel() {
        assertNull(Kosmetikliste.imSpielUnbrauchbar(new Kosmetikposten.Namensfarbe("aqua")));
        assertTrue(Kosmetikliste.imSpielUnbrauchbar(new Kosmetikposten.Namensfarbe("orange"))
                .contains("sechzehn"));
        assertNull(Kosmetikliste.imSpielUnbrauchbar(new Kosmetikposten.Chatfarbe("#123456")));
        assertNull(Kosmetikliste.imSpielUnbrauchbar(new Kosmetikposten.Chatfarbe("gold")));
        assertTrue(Kosmetikliste.imSpielUnbrauchbar(new Kosmetikposten.Chatfarbe("orange"))
                .contains("gibt es nicht"));
        assertNull(Kosmetikliste.imSpielUnbrauchbar(
                new Kosmetikposten.Laufspur("dust", Optional.of("#ff7a1a"))));
        assertNull(Kosmetikliste.imSpielUnbrauchbar(
                new Kosmetikposten.Laufspur("heart", Optional.empty())));
        for (String form : List.of("small_ball", "large_ball", "star", "burst", "creeper")) {
            assertNull(Kosmetikliste.imSpielUnbrauchbar(new Kosmetikposten.Feuerwerk(form,
                    List.of("#ffffff"), List.of(), false, false)), form);
        }
        assertEquals(List.of("small_ball", "large_ball", "star", "burst", "creeper"),
                List.copyOf(Kosmetikliste.FEUERWERKSFORMEN.keySet()));
        assertEquals(org.bukkit.FireworkEffect.Type.BALL_LARGE,
                Kosmetikliste.FEUERWERKSFORMEN.get("large_ball"));
    }

    @Test
    @DisplayName("16 - was nur gelesen wird, sagt die Datei - und die Marke geht, sobald es wirkt")
    void nochOhneWirkungStehtInDerDatei() throws Exception {
        // HALB IN KRAFT, und zwar in BEIDEN Richtungen: Solange im Plugin niemand einen
        // Teil LIEST (ausser diesem Leser fuer seinen Bericht), muss die Marke in der
        // config.yml stehen - der Betreiber stellt sonst eine Laufspur ein und wundert
        // sich. Liest ihn jemand, muss die Marke weg, sonst warnt die Datei vor etwas,
        // das laengst wirkt. Die Muster sind die Zugriffe auf die Werte des Teils.
        //
        // "kauf" steht im KOPF des Muenzhauses und nicht im Unterabschnitt [K2-F6]: Wer
        // dort liest, was die Kosmetik ist, liest auch, dass sie sich noch nicht kaufen
        // laesst. Gelesen ist sie, sobald das Plugin das Kosmetikhaus kennt.
        //
        // [K6] Laufspur und Feuerwerk: Die Muster sind die Zahlen der Werte und der Ruf der
        // Regel - nicht mehr ".spur()" und ".feuerwerk()". So heissen auch die Teile des
        // Namensbilds, und ein Blick auf das, was ein Spieler TRAEGT, ist kein Leser der
        // Werte: Ohne die Wachen stuende die Marke sonst nicht wieder in der Datei.
        Map<String, List<String>> teile = Map.of(
                "kauf", List.of("Kosmetikhaus"),
                "anzeige", List.of(".chat()", ".tabliste()", ".kopf()",
                        "kosmetik().anzeige()"),
                "laufspur", List.of(".abstandMs()", ".sichtweite()", "Spurregel.zeichne("),
                "feuerwerk", List.of(".verzoegerungTicks()", ".pauseMinuten()",
                        ".abstandSekunden()", "Feuerwerkregel.zuende("),
                "karte", List.of(".karte()", ".vorgabefarbe()", ".deckkraftProzent()",
                        ".linieProzent()", ".bannerGroesse()"));
        String datei;
        try (var strom = getClass().getResourceAsStream("/config.yml")) {
            assertTrue(strom != null, "config.yml liegt nicht im Klassenpfad");
            datei = new String(strom.readAllBytes(), StandardCharsets.UTF_8);
        }
        List<String> texte = new java.util.ArrayList<>();
        for (var quelle : Quellen.alle()) {
            if (!quelle.getFileName().toString().equals("Kosmetikliste.java")) {
                texte.add(Quellen.text(quelle));
            }
        }
        assertTrue(texte.size() > 200, "nur " + texte.size() + " Quelldateien gesehen - die"
                + " Suche laeuft leer, und dann ist diese Probe blind");
        for (var teil : teile.entrySet()) {
            int leser = 0;
            for (String text : texte) {
                for (String muster : teil.getValue()) {
                    leser += Quellen.zaehle(text, muster);
                }
            }
            String marke = "NOCH OHNE WIRKUNG (" + teil.getKey() + "):";
            if (leser == 0) {
                assertTrue(datei.contains(marke), "Niemand liest " + teil.getKey()
                        + " - dann muss die config.yml es sagen: " + marke);
            } else {
                assertFalse(datei.contains(marke), teil.getKey() + " wird an " + leser
                        + " Stellen gelesen - die Marke " + marke + " muss aus der"
                        + " config.yml heraus, samt ihrem Satz.");
            }
        }
    }

    @Test
    @DisplayName("17 - die Datei nennt fuer sichtweite den Bereich des Lesers - und warum nicht mehr als 32, solange die Spur ungezwungen ist")
    void sichtweiteInDerDatei() throws Exception {
        // [R3, K6-Fund 1] Bis R3 erlaubte die Datei 8 bis 64 Bloecke und sagte "wer weiter
        // weg steht, sieht sie nicht" - jenseits von 32 sah sie aber niemand, weil die Spur
        // ungezwungen ist. Der Bereich in der Datei ist der des Lesers, und der Grund steht
        // dabei, solange die Hand nicht erzwingt (beide Richtungen).
        String datei;
        try (var strom = getClass().getResourceAsStream("/config.yml")) {
            assertTrue(strom != null, "config.yml liegt nicht im Klassenpfad");
            datei = new String(strom.readAllBytes(), StandardCharsets.UTF_8);
        }
        int anfang = datei.indexOf("    # DIE LAUFSPUR");
        int ende = datei.indexOf("    laufspur:", anfang);
        assertTrue(anfang >= 0 && ende > anfang, "der Kopf von laufspur ist nicht zu finden -"
                + " dann prueft diese Probe nichts");
        String kopf = String.join(" ", datei.substring(anfang, ende).replace("#", " ")
                .split("\\s+"));
        assertTrue(kopf.contains("sichtweite: " + Kosmetikwerte.SPUR_SICHTWEITE_VON + " bis "
                        + Kosmetikwerte.SPUR_SICHTWEITE_BIS + " Bloecke"),
                "die Datei nennt einen anderen Bereich als der Leser: " + kopf);

        String hand = String.join(" ", Quellen.text(Quellen.ordner()
                .resolve("Effekthand.java")).split("\\s+"));
        boolean ungezwungen = hand.contains(".force(false)");
        boolean sagtWarum = kopf.contains("Mehr als 32 geht technisch nicht")
                && kopf.contains("reduzierte Partikel eingestellt hat, sieht weniger");
        assertEquals(ungezwungen, sagtWarum, ungezwungen
                ? "Die Spur ist ungezwungen - die Datei muss sagen, dass mehr als 32 Bloecke"
                        + " technisch nicht gehen und reduzierte Partikel weniger zeigen: "
                        + kopf
                : "Die Spur wird erzwungen - der Satz ueber die 32 Bloecke muss heraus");
    }

    @Test
    @DisplayName("nur-belohnung: true gilt ohne Preis; Preis, Bedingung oder kein Ja/Nein daneben ist eine Klage")
    void nurAlsBelohnung() {
        // [05.12.2026] Ein Posten NUR ALS BELOHNUNG wird nie verkauft - ein Preis oder
        // eine Bedingung daneben wirkte nie, und eine Zeile, die nie wirkt, faellt mit
        // ihrem Posten weg, wie jeder fremde Schluessel.
        var ergebnis = lies("""
                muenzhaus:
                  kosmetik:
                    posten:
                      titel-fund:
                        art: titel
                        nur-belohnung: true
                      titel-preis:
                        art: titel
                        nur-belohnung: true
                        preis: 2
                      titel-bedingung:
                        art: titel
                        nur-belohnung: true
                        bedingungen:
                          taetige-stunden: 1
                      titel-text:
                        art: titel
                        nur-belohnung: "ja"
                      titel-normal:
                        art: titel
                        preis: 2
                        nur-belohnung: false
                """, Set.of());

        assertEquals(List.of("titel-fund", "titel-normal"), ergebnis.werte().schluessel());
        assertEquals(Kosmetikposten.nurAlsBelohnung("titel-fund", Kosmetikart.TITEL,
                new Kosmetikposten.Titel()), ergebnis.werte().posten("titel-fund").orElseThrow());
        assertFalse(ergebnis.werte().posten("titel-normal").orElseThrow().nurBelohnung());
        List<String> anfaenge = List.of(
                "muenzhaus.kosmetik.posten.titel-preis.preis wirkt nie",
                "muenzhaus.kosmetik.posten.titel-bedingung.bedingungen wirkt nie",
                "muenzhaus.kosmetik.posten.titel-text.nur-belohnung ist \"ja\"");
        assertEquals(anfaenge.size(), ergebnis.klagen().size(), ergebnis.klagen().toString());
        for (int i = 0; i < anfaenge.size(); i++) {
            assertTrue(ergebnis.klagen().get(i).startsWith(anfaenge.get(i)),
                    ergebnis.klagen().toString());
        }
        assertTrue(ergebnis.bericht().stream().anyMatch(zeile -> zeile.contains(
                "Nur als Belohnung: titel-fund.")), ergebnis.bericht().toString());
    }

    @Test
    @DisplayName("31ka-52 - Saisonteil der Rechenprobe: mehrere Saisonposten mit Monaten und"
            + " der Zahl, die am Tag gilt; ohne Saisonposten ein eigener Satz")
    void saisonteil() {
        Kosmetikwerte v = Kosmetikwerte.VORGABE;
        String dezember = Kosmetikliste.saison(v, java.time.LocalDate.of(2026, 12, 31));
        String juli = Kosmetikliste.saison(v, java.time.LocalDate.of(2026, 7, 1));
        String mai = Kosmetikliste.saison(v, java.time.LocalDate.of(2026, 5, 1));
        assertTrue(dezember.startsWith(" Saison: 8 Posten (laufspur-schnee 12/1,"), dezember);
        assertTrue(dezember.endsWith("), gerade gueltig: 3."), dezember);
        assertTrue(juli.endsWith("), gerade gueltig: 0."), juli);
        // Mai: laufspur-bluete [4, 5] und titel-maienkoenig [5].
        assertTrue(mai.endsWith("), gerade gueltig: 2."), mai);

        var ganzjaehrig = v.posten().stream().filter(Kosmetikposten::ganzjaehrig).toList();
        var ohneSaison = new Kosmetikwerte(ganzjaehrig, v.anzeige(), v.spur(), v.feuerwerk(),
                v.karte(), v.pfeilspur(), v.flugspur(), v.reitspur());
        assertEquals(" Saison: keine Posten, alle das ganze Jahr.",
                Kosmetikliste.saison(ohneSaison, java.time.LocalDate.of(2026, 12, 31)));
        var leer = new Kosmetikwerte(List.of(), v.anzeige(), v.spur(), v.feuerwerk(),
                v.karte(), v.pfeilspur(), v.flugspur(), v.reitspur());
        assertEquals("", Kosmetikliste.saison(leer, java.time.LocalDate.of(2026, 12, 31)),
                "ohne Posten sagt die Zeile schon \"keine Posten\"");
    }
}
