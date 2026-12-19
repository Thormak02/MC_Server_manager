package de.freimarken.kern;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntFunction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Werte der Kosmetik - ihre Grenzen, die Form jedes Merkmals und die Vorgabe.
 *
 * <p>Jede Grenze wird an beiden Seiten mit plus und minus eins gemessen: Ein {@code <} statt
 * {@code <=} faellt nur an der Grenze selbst auf. Die Erwartungen stehen als Zahlen und
 * Woerter da und kommen nicht aus den Konstanten, die geprueft werden.
 */
@DisplayName("Die Kosmetikwerte")
class KosmetikwerteTest {

    private static final Set<String> EINE_WELT = Set.of("markstadt");

    private static Kosmetikposten titel(String schluessel) {
        return new Kosmetikposten(schluessel, Kosmetikart.TITEL, 2L, Map.of(),
                new Kosmetikposten.Titel());
    }

    private static Kosmetikwerte mitPosten(List<Kosmetikposten> posten) {
        return Kosmetikwerte.VORGABE.mitPosten(posten);
    }

    // ------------------------------------------------------------------ die Vorgabe

    @Test
    @DisplayName("1 - die Vorgabe: achtzehn Posten bis zum Stadtschmuck, 2 bis 5 Goldmark,"
            + " die zwei Fundtitel und die zwei Renntitel nur als Belohnung")
    void vorgabePosten() {
        // Jede Art kam erst mit dem Bauschritt, der sie ZEIGT - ein Posten davor waere
        // Goldmark fuer etwas, das niemand sieht. Laufspur und Feuerwerk zeigen sich seit
        // K6, Banner und Kartenfarbe einer Freistadt seit K7 (auf der Karte). Die zwei
        // Titel der Fundstuecke [05.12.2026] gibt es nur als Belohnung - ohne Preis und
        // ohne Bedingung, und in keiner Kaufliste. Ebenso die zwei Titel der Rennen.
        assertEquals(List.of("titel-baumeister", "titel-wanderer", "titel-spurensucher",
                "titel-entdecker", "titel-hafenkapitaen", "titel-turmlaeufer",
                "titel-reiter", "titel-himmelsstuermer", "titel-meisterschuetze",
                "titel-faehrtenleser", "titel-goenner", "titel-maezen", "titel-stadtvater",
                // Die Titel der Minibosse [Q45 G3].
                "titel-bezwinger-hochwald", "titel-bezwinger-kornmark",
                "titel-bezwinger-stollenberg", "titel-bezwinger-nether", "titel-bezwinger-end",
                "titel-bezwinger-wolkenwerder", "titel-bezwinger-hafenwerder",
                // Die Stufen 10/50 und der Wochenbeste Bezwinger [B48].
                "titel-held-hochwald", "titel-legende-hochwald", "titel-held-kornmark",
                "titel-legende-kornmark", "titel-held-stollenberg", "titel-legende-stollenberg",
                "titel-held-nether", "titel-legende-nether", "titel-held-end",
                "titel-legende-end", "titel-held-wolkenwerder", "titel-legende-wolkenwerder",
                "titel-held-hafenwerder", "titel-legende-hafenwerder",
                "titel-bezwinger-der-woche",
                // Die Titelleitern der Vanilla-Bosse und der Dorfretter [R49 A].
                "titel-witherbezwinger", "titel-seelenfuerst", "titel-witherlegende",
                "titel-waerterbezwinger", "titel-stille-der-tiefe", "titel-tiefenlegende",
                "titel-drachentoeter", "titel-drachenbann", "titel-herr-des-endes",
                "titel-dorfretter",
                "namensfarbe-gold", "namensfarbe-aqua", "chatfarbe-himmel", "chatfarbe-gold", "laufspur-herzen",
                "laufspur-glut", "feuerwerk-goldstern", "stadtbanner-kreuz",
                "kartenfarbe-forst",
                // Die neuen Posten und die Saisonposten [08.12.2026, A4/E9].
                "titel-zunftbruder", "titel-kaufherr", "titel-seefahrer",
                "titel-weltenbummler", "namensfarbe-gruen", "namensfarbe-purpur",
                "namensfarbe-rot", "chatfarbe-moos", "chatfarbe-rose", "laufspur-noten",
                "laufspur-zauber", "feuerwerk-rotgold", "feuerwerk-blaukugel",
                "stadtbanner-schraegkreuz", "kartenfarbe-meer", "laufspur-schnee",
                "titel-winterwanderer", "feuerwerk-silvester", "laufspur-bluete",
                "titel-maienkoenig", "laufspur-irrlicht", "titel-erntedank",
                // Die Pferdekosmetik [09.12.2026, C14].
                "pferdedecke-weinrot", "pferdename-gold",
                // Die Haustiere [09.12.2026, C15].
                "haustier-ferkel", "haustier-kueken", "haustier-lamm",
                "haustier-fuchswelpe", "haustier-hase",
                // Weitere Heimatpunkte [12.12.2026, I44].
                "heimatplatz-eins", "heimatplatz-zwei",
                // Die Spuren fuer Pfeil, Flug und Ritt [08.12.2026, A2/E7].
                "pfeilspur-funken", "flugspur-wolke", "reitspur-staub",
                "pfeilspur-sternschnuppe",
                // Die Aura im Stand [18.12.2026, R55 A55].
                "aura-funken"),
                Kosmetikwerte.VORGABE.schluessel());
        List<Long> preise = new ArrayList<>();
        List<String> merkmale = new ArrayList<>();
        for (Kosmetikposten posten : Kosmetikwerte.VORGABE.posten()) {
            preise.add(posten.preis());
            merkmale.add(posten.art().schluessel() + "|" + posten.merkmal().text());
        }
        assertEquals(List.of(3L, 2L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L,
                // [Q45 G3] die Titel der Minibosse - nur als Belohnung
                0L, 0L, 0L, 0L, 0L, 0L, 0L,
                // [B48] die Stufen 10/50 und der Wochenbeste - nur als Belohnung
                0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L,
                // [R49 A] die Titelleitern der Vanilla-Bosse und der Dorfretter
                0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L,
                4L, 4L, 3L, 3L, 5L, 5L, 5L, 5L,
                4L,
                // [08.12.2026] die neuen Posten, dann die Saisonposten
                2L, 3L, 2L, 3L, 4L, 4L, 4L, 3L, 3L, 5L, 5L, 5L, 5L, 5L, 4L,
                6L, 5L, 6L, 6L, 5L, 6L, 5L,
                // [09.12.2026, C14] die Pferdekosmetik
                5L, 4L,
                // [09.12.2026, C15] die Haustiere
                3L, 3L, 3L, 3L, 3L,
                // [12.12.2026, I44] weitere Heimatpunkte
                5L, 8L,
                // [08.12.2026, A2] die Spuren
                5L, 6L, 5L, 6L,
                // [R55 A55] die Aura - zum Preis der Laufspuren
                5L),
                preise);
        for (String fundtitel : List.of("titel-spurensucher", "titel-entdecker",
                "titel-hafenkapitaen", "titel-turmlaeufer", "titel-reiter",
                "titel-himmelsstuermer", "titel-meisterschuetze", "titel-faehrtenleser",
                "titel-goenner", "titel-maezen", "titel-stadtvater",
                "titel-bezwinger-hochwald", "titel-bezwinger-hafenwerder",
                "titel-held-hochwald", "titel-legende-end", "titel-bezwinger-der-woche",
                "titel-witherbezwinger", "titel-herr-des-endes", "titel-dorfretter")) {
            Kosmetikposten posten = Kosmetikwerte.VORGABE.posten(fundtitel).orElseThrow();
            assertTrue(posten.nurBelohnung(), fundtitel + " gibt es nur als Belohnung");
            assertEquals(Map.of(), posten.bedingungen(), fundtitel);
        }
        assertEquals(List.of("titel-baumeister", "titel-wanderer", "namensfarbe-gold",
                "namensfarbe-aqua", "chatfarbe-himmel", "chatfarbe-gold", "laufspur-herzen",
                "laufspur-glut", "feuerwerk-goldstern", "stadtbanner-kreuz",
                "kartenfarbe-forst",
                "titel-zunftbruder", "titel-kaufherr", "titel-seefahrer",
                "titel-weltenbummler", "namensfarbe-gruen", "namensfarbe-purpur",
                "namensfarbe-rot", "chatfarbe-moos", "chatfarbe-rose", "laufspur-noten",
                "laufspur-zauber", "feuerwerk-rotgold", "feuerwerk-blaukugel",
                "stadtbanner-schraegkreuz", "kartenfarbe-meer", "laufspur-schnee",
                "titel-winterwanderer", "feuerwerk-silvester", "laufspur-bluete",
                "titel-maienkoenig", "laufspur-irrlicht", "titel-erntedank",
                "pferdedecke-weinrot", "pferdename-gold",
                // Die Haustiere [09.12.2026, C15].
                "haustier-ferkel", "haustier-kueken", "haustier-lamm",
                "haustier-fuchswelpe", "haustier-hase",
                "heimatplatz-eins", "heimatplatz-zwei",
                "pfeilspur-funken", "flugspur-wolke", "reitspur-staub",
                "pfeilspur-sternschnuppe", "aura-funken"),
                Kosmetikwerte.VORGABE.kaeuflicheSchluessel(),
                "verkauft wird alles ausser den Belohnungen");
        assertEquals(List.of("titel|", "titel|", "titel|", "titel|", "titel|", "titel|",
                "titel|", "titel|", "titel|", "titel|", "titel|", "titel|", "titel|",
                // [Q45 G3] die Titel der Minibosse
                "titel|", "titel|", "titel|", "titel|", "titel|", "titel|", "titel|",
                // [B48] die Stufen 10/50 und der Wochenbeste Bezwinger
                "titel|", "titel|", "titel|", "titel|", "titel|", "titel|", "titel|",
                "titel|", "titel|", "titel|", "titel|", "titel|", "titel|", "titel|",
                "titel|",
                // [R49 A] die Titelleitern der Vanilla-Bosse und der Dorfretter
                "titel|", "titel|", "titel|", "titel|", "titel|", "titel|", "titel|",
                "titel|", "titel|", "titel|",
                "namensfarbe|farbe: gold",
                "namensfarbe|farbe: aqua", "chatfarbe|farbe: #9fd3ff",
                "chatfarbe|farbe: gold", "laufspur|partikel: heart",
                "laufspur|partikel: dust, farbe: #ff7a1a",
                "feuerwerk|form: star, farben: [#c6a15b], verblassen: [#ffffff], funkeln:"
                        + " true, schweif: false",
                "stadtbanner|grund: #8c3431, zeichen: [kreuz #c6a15b, rand #2b2b2b]",
                "kartenfarbe|farbe: #395948",
                "titel|", "titel|", "titel|", "titel|",
                "namensfarbe|farbe: green", "namensfarbe|farbe: light_purple",
                "namensfarbe|farbe: red", "chatfarbe|farbe: #8fbf7f",
                "chatfarbe|farbe: #e8a0b4", "laufspur|partikel: note",
                "laufspur|partikel: enchant",
                "feuerwerk|form: burst, farben: [#8c3431, #c6a15b], verblassen: [], funkeln:"
                        + " false, schweif: false",
                "feuerwerk|form: large_ball, farben: [#3b6fb6], verblassen: [], funkeln:"
                        + " false, schweif: false",
                "stadtbanner|grund: #ffffff, zeichen: [schraegkreuz #8c3431]",
                "kartenfarbe|farbe: #2f5d7c",
                "laufspur|partikel: snowflake", "titel|",
                "feuerwerk|form: star, farben: [#ffffff, #c6a15b], verblassen: [], funkeln:"
                        + " true, schweif: false",
                "laufspur|partikel: cherry_leaves", "titel|",
                "laufspur|partikel: soul_fire_flame", "titel|",
                "pferdedecke|farbe: #7b2335", "pferdename|farbe: gold",
                "haustier|tier: pig", "haustier|tier: chicken", "haustier|tier: sheep",
                "haustier|tier: fox", "haustier|tier: rabbit",
                "heimatplatz|", "heimatplatz|",
                "pfeilspur|partikel: crit", "flugspur|partikel: cloud",
                "reitspur|partikel: dust, farbe: #8b6b4a", "pfeilspur|partikel: end_rod",
                "aura|partikel: electric_spark"),
                merkmale);
        assertEquals(Map.of(Bedingungsart.TAETIGE_STUNDEN, 10L),
                Kosmetikwerte.VORGABE.posten("titel-baumeister").orElseThrow().bedingungen());
        assertEquals(List.of(Bedingungsart.TAETIGE_STUNDEN),
                Kosmetikwerte.VORGABE.gebraucht());
    }

    @Test
    @DisplayName("2 - die Vorgabe: Anzeige, Laufspur, Feuerwerk und Karte je Zahl")
    void vorgabeBetrieb() {
        var vorgabe = Kosmetikwerte.VORGABE;
        assertEquals(new Kosmetikwerte.Anzeige(true, true, true), vorgabe.anzeige());
        assertEquals(150, vorgabe.spur().abstandMs());
        assertEquals(32, vorgabe.spur().sichtweite());
        assertEquals(2, vorgabe.spur().anzahl());
        assertEquals(List.of("markstadt", "altfurt", "freistaedte", "hafenwerder",
                "wolkenwerder"), List.copyOf(vorgabe.spur().welten()),
                "die Welten in der Reihenfolge der Datei");
        assertEquals(40, vorgabe.feuerwerk().verzoegerungTicks());
        assertEquals(30, vorgabe.feuerwerk().pauseMinuten());
        assertEquals(5, vorgabe.feuerwerk().abstandSekunden());
        assertEquals(List.of("markstadt", "altfurt", "freistaedte", "hafenwerder",
                "wolkenwerder"), List.copyOf(vorgabe.feuerwerk().welten()));
        assertEquals(new Kosmetikwerte.Kartenwerte(true, "#9aa5ab", 35, 80, 2),
                vorgabe.karte());
    }

    // ------------------------------------------------------------------ die Grenzen

    /** Unter, an, an und ueber der Grenze - die zwei aeusseren werfen, die inneren nicht. */
    private static void grenze(String was, int von, int bis, IntFunction<Object> bau) {
        assertThrows(IllegalArgumentException.class, () -> bau.apply(von - 1),
                was + " " + (von - 1) + " muss abgewiesen werden");
        assertDoesNotThrow(() -> bau.apply(von), was + " " + von + " ist erlaubt");
        assertDoesNotThrow(() -> bau.apply(bis), was + " " + bis + " ist erlaubt");
        assertThrows(IllegalArgumentException.class, () -> bau.apply(bis + 1),
                was + " " + (bis + 1) + " muss abgewiesen werden");
    }

    @Test
    @DisplayName("3 - die Laufspur: abstand-ms 50..2000, sichtweite 8..32, anzahl 1..10")
    void grenzenLaufspur() {
        grenze("abstand-ms", 50, 2000,
                zahl -> new Kosmetikwerte.Spurwerte(zahl, 32, 2, EINE_WELT));
        // [R3, K6-Fund 1] 32 und nicht 64: Ungezwungen zeichnet weder Server noch Client
        // eine Spur weiter weg. 33 geht durch dieselbe Bereichsklage wie jeder andere
        // Wert ausserhalb.
        grenze("sichtweite", 8, 32,
                zahl -> new Kosmetikwerte.Spurwerte(150, zahl, 2, EINE_WELT));
        grenze("anzahl", 1, 10,
                zahl -> new Kosmetikwerte.Spurwerte(150, 32, zahl, EINE_WELT));
    }

    @Test
    @DisplayName("4 - das Feuerwerk: verzoegerung 2..200, pause 0..1440, abstand 0..60")
    void grenzenFeuerwerk() {
        // Die 2 ist keine Schoenheit: Die Ankunftswache holt einen Spieler einen Tick nach
        // dem Beitritt heim, und ein Feuerwerk davor zuendete am falschen Ort.
        grenze("verzoegerung-ticks", 2, 200,
                zahl -> new Kosmetikwerte.Feuerwerkwerte(zahl, 30, 5, EINE_WELT));
        grenze("pause-minuten", 0, 1440,
                zahl -> new Kosmetikwerte.Feuerwerkwerte(40, zahl, 5, EINE_WELT));
        grenze("abstand-sekunden", 0, 60,
                zahl -> new Kosmetikwerte.Feuerwerkwerte(40, 30, zahl, EINE_WELT));
    }

    @Test
    @DisplayName("5 - die Karte: deckkraft und linie 0..100, banner-groesse 1..4, Farbe mit Raute")
    void grenzenKarte() {
        grenze("deckkraft", 0, 100,
                zahl -> new Kosmetikwerte.Kartenwerte(true, "#9aa5ab", zahl, 80, 2));
        grenze("linie", 0, 100,
                zahl -> new Kosmetikwerte.Kartenwerte(true, "#9aa5ab", 35, zahl, 2));
        grenze("banner-groesse", 1, 4,
                zahl -> new Kosmetikwerte.Kartenwerte(true, "#9aa5ab", 35, 80, zahl));
        assertEquals("#9aa5ab",
                new Kosmetikwerte.Kartenwerte(true, " #9AA5AB ", 35, 80, 2).vorgabefarbe(),
                "beim Bauen klein und ohne Rand");
        for (String falsch : new String[] {"9aa5ab", "#9aa5a", "#9aa5abb", "grau", ""}) {
            assertThrows(IllegalArgumentException.class,
                    () -> new Kosmetikwerte.Kartenwerte(true, falsch, 35, 80, 2), falsch);
        }
    }

    @Test
    @DisplayName("6 - hoechstens 200 Posten im record (R49: die Datei sagt 100), kein"
            + " Schluessel zweimal, keine leere Zeile")
    void grenzenPosten() {
        assertEquals(200, Kosmetikwerte.HOECHSTE_POSTENZAHL, "der Riegel ueber der Datei");
        assertEquals(100, Kosmetikwerte.POSTENGRENZE_VORGABE, "die Grenze ab Werk [R49]");
        assertEquals(80, Muenzwerte.HOECHSTE_POSTENZAHL, "der Katalog bleibt bei 80");
        assertTrue(Kosmetikwerte.VORGABE_POSTEN.size() <= Kosmetikwerte.POSTENGRENZE_VORGABE,
                "die Vorgabe passt unter ihre eigene Grenze");
        List<Kosmetikposten> viele = new ArrayList<>();
        for (int nummer = 0; nummer < 200; nummer++) {
            viele.add(titel("titel-" + nummer));
        }
        assertDoesNotThrow(() -> mitPosten(viele), "200 Posten sind erlaubt");
        viele.add(titel("titel-200"));
        assertThrows(IllegalArgumentException.class, () -> mitPosten(viele),
                "201 Posten sind zu viele");

        var doppelt = assertThrows(IllegalArgumentException.class,
                () -> mitPosten(List.of(titel("titel-a"), titel("Titel-A"))));
        assertTrue(doppelt.getMessage().contains("zweimal"), doppelt.getMessage());
        List<Kosmetikposten> mitLuecke = new ArrayList<>();
        mitLuecke.add(null);
        assertThrows(IllegalArgumentException.class, () -> mitPosten(mitLuecke));
        assertThrows(IllegalArgumentException.class, () -> mitPosten(null));
    }

    @Test
    @DisplayName("7 - der Schluessel: hoechstens 32 Zeichen, das Muster des Katalogs")
    void grenzenSchluessel() {
        String zweiunddreissig = "t" + "a".repeat(31);
        assertEquals(zweiunddreissig, titel(zweiunddreissig).schluessel());
        assertThrows(IllegalArgumentException.class, () -> titel(zweiunddreissig + "a"));
        assertEquals("titel-x", titel("  Titel-X ").schluessel(), "klein und ohne Rand");
        for (String falsch : new String[] {"1titel", "mein titel", "titel.x", "", " "}) {
            assertThrows(IllegalArgumentException.class, () -> titel(falsch), falsch);
        }
        assertThrows(IllegalArgumentException.class, () -> titel(null));
    }

    @Test
    @DisplayName("8 - der Preis: 0 bis 1000000 Goldmark, und eine Bedingung von 0 gibt es nicht")
    void grenzenPreisUndBedingung() {
        for (long erlaubt : new long[] {0L, 1_000_000L}) {
            assertEquals(erlaubt, new Kosmetikposten("titel-x", Kosmetikart.TITEL, erlaubt,
                    Map.of(), new Kosmetikposten.Titel()).preis());
        }
        for (long falsch : new long[] {-1L, 1_000_001L}) {
            assertThrows(IllegalArgumentException.class, () -> new Kosmetikposten("titel-x",
                    Kosmetikart.TITEL, falsch, Map.of(), new Kosmetikposten.Titel()),
                    String.valueOf(falsch));
        }
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikposten("titel-x",
                Kosmetikart.TITEL, 2L, Map.of(Bedingungsart.TAETIGE_STUNDEN, 0L),
                new Kosmetikposten.Titel()), "eine 0 ist keine Bedingung");
        assertEquals(Map.of(Bedingungsart.TAETIGE_STUNDEN, 1L), new Kosmetikposten("titel-x",
                Kosmetikart.TITEL, 2L, Map.of(Bedingungsart.TAETIGE_STUNDEN, 1L),
                new Kosmetikposten.Titel()).bedingungen());
        assertTrue(titel("titel-x").ohneBedingung());
    }

    // ------------------------------------------------------------------ die Merkmale

    /** Je Art ein brauchbares Merkmal - in der Reihenfolge der Aufzaehlung. */
    private static Kosmetikposten.Merkmal beispiel(Kosmetikart art) {
        return switch (art) {
            case TITEL -> new Kosmetikposten.Titel();
            case NAMENSFARBE -> new Kosmetikposten.Namensfarbe("gold");
            case CHATFARBE -> new Kosmetikposten.Chatfarbe("#9fd3ff");
            case LAUFSPUR -> new Kosmetikposten.Laufspur("heart", Optional.empty());
            case FEUERWERK -> new Kosmetikposten.Feuerwerk("star", List.of("#c6a15b"),
                    List.of(), true, false);
            case STADTBANNER -> new Kosmetikposten.Stadtbanner("#8c3431",
                    List.of(Kosmetikposten.Zeichen.ausText("kreuz #c6a15b")));
            case KARTENFARBE -> new Kosmetikposten.Kartenfarbe("#395948");
            case PFEILSPUR, FLUGSPUR, REITSPUR, AURA -> new Kosmetikposten.Laufspur(art, "crit",
                    Optional.empty());
            case PFERDEDECKE, PFERDENAMENSFARBE -> new Kosmetikposten.Pferdefarbe(art, "#7b2335");
            case HAUSTIER -> new Kosmetikposten.Haustierart("pig");
            case HEIMATPLATZ -> new Kosmetikposten.Heimatplatz();
        };
    }

    @Test
    @DisplayName("9 - die Art muss zum Merkmal passen, je Art in beide Richtungen")
    void artPasstZumMerkmal() {
        for (Kosmetikart art : Kosmetikart.values()) {
            for (Kosmetikart merkmal : Kosmetikart.values()) {
                if (art == merkmal) {
                    assertDoesNotThrow(() -> new Kosmetikposten("posten", art, 2L, Map.of(),
                            beispiel(merkmal)), art.schluessel());
                } else {
                    var fehler = assertThrows(IllegalArgumentException.class,
                            () -> new Kosmetikposten("posten", art, 2L, Map.of(),
                                    beispiel(merkmal)),
                            art.schluessel() + " mit dem Merkmal " + merkmal.schluessel());
                    assertTrue(fehler.getMessage().contains("beschreibt aber"),
                            fehler.getMessage());
                }
            }
        }
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikposten("posten",
                null, 2L, Map.of(), new Kosmetikposten.Titel()));
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikposten("posten",
                Kosmetikart.TITEL, 2L, Map.of(), null));
    }

    @Test
    @DisplayName("10 - Namen und Farben: die Form, klein abgelegt")
    void formDerNamenUndFarben() {
        assertEquals("gold", new Kosmetikposten.Namensfarbe(" Gold ").name());
        assertEquals("light_purple", new Kosmetikposten.Namensfarbe("light_purple").name());
        for (String falsch : new String[] {"#ffaa00", "gold1", "dark-blue", ""}) {
            assertThrows(IllegalArgumentException.class,
                    () -> new Kosmetikposten.Namensfarbe(falsch), "Namensfarbe " + falsch);
        }
        assertEquals("#9fd3ff", new Kosmetikposten.Chatfarbe("#9FD3FF").farbe());
        assertEquals("gold", new Kosmetikposten.Chatfarbe("GOLD").farbe());
        for (String falsch : new String[] {"#9fd3f", "#9fd3fff", "9fd3ff", "gold!", ""}) {
            assertThrows(IllegalArgumentException.class,
                    () -> new Kosmetikposten.Chatfarbe(falsch), "Chatfarbe " + falsch);
        }
        assertEquals("#395948", new Kosmetikposten.Kartenfarbe("#395948").farbe());
        assertThrows(IllegalArgumentException.class,
                () -> new Kosmetikposten.Kartenfarbe("gruen"), "Kartenfarbe nur mit Raute");
        assertThrows(IllegalArgumentException.class,
                () -> new Kosmetikposten.Namensfarbe(null));
    }

    @Test
    @DisplayName("11 - die Laufspur: ein Name ohne minecraft:, eine Farbe nur mit Raute")
    void formDerLaufspur() {
        var spur = new Kosmetikposten.Laufspur("Dust", Optional.of("#FF7A1A"));
        assertEquals("dust", spur.partikel());
        assertEquals(Optional.of("#ff7a1a"), spur.farbe());
        assertThrows(IllegalArgumentException.class,
                () -> new Kosmetikposten.Laufspur("minecraft:heart", Optional.empty()));
        assertThrows(IllegalArgumentException.class,
                () -> new Kosmetikposten.Laufspur("dust", Optional.of("orange")));
        assertThrows(IllegalArgumentException.class,
                () -> new Kosmetikposten.Laufspur("heart", null));
    }

    @Test
    @DisplayName("12 - das Feuerwerk: 1 bis 8 Farben, 0 bis 8 zum Verblassen")
    void formDesFeuerwerks() {
        IntFunction<List<String>> farben = zahl -> {
            List<String> liste = new ArrayList<>();
            for (int nummer = 0; nummer < zahl; nummer++) {
                liste.add("#c6a15b");
            }
            return liste;
        };
        grenze("farben", 1, 8, zahl -> new Kosmetikposten.Feuerwerk("star",
                farben.apply(zahl), List.of(), false, false));
        assertDoesNotThrow(() -> new Kosmetikposten.Feuerwerk("star", List.of("#c6a15b"),
                farben.apply(0), false, false), "verblassen darf leer sein");
        assertDoesNotThrow(() -> new Kosmetikposten.Feuerwerk("star", List.of("#c6a15b"),
                farben.apply(8), false, false), "8 zum Verblassen sind erlaubt");
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikposten.Feuerwerk(
                "star", List.of("#c6a15b"), farben.apply(9), false, false),
                "9 zum Verblassen sind zu viele");
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikposten.Feuerwerk(
                "star", List.of("gold"), List.of(), false, false), "nur Farben mit Raute");
        assertThrows(IllegalArgumentException.class, () -> new Kosmetikposten.Feuerwerk(
                "star", null, List.of(), false, false));
        assertEquals("small_ball", new Kosmetikposten.Feuerwerk("Small_Ball",
                List.of("#C6A15B"), List.of(), false, false).form());
    }

    @Test
    @DisplayName("13 - das Banner: 1 bis 6 Zeichen, jedes als Form und Farbe")
    void formDesBanners() {
        var kreuz = Kosmetikposten.Zeichen.ausText("  Kreuz   #C6A15B ");
        assertEquals(Bannerform.KREUZ, kreuz.form());
        assertEquals("#c6a15b", kreuz.farbe());
        grenze("zeichen", 1, 6, zahl -> {
            List<Kosmetikposten.Zeichen> zeichen = new ArrayList<>();
            for (int nummer = 0; nummer < zahl; nummer++) {
                zeichen.add(kreuz);
            }
            return new Kosmetikposten.Stadtbanner("#8c3431", zeichen);
        });
        for (String falsch : new String[] {"kreuz", "kreuz #c6a15b rand", "stern #c6a15b",
                "kreuz gold", ""}) {
            assertThrows(IllegalArgumentException.class,
                    () -> Kosmetikposten.Zeichen.ausText(falsch), falsch);
        }
        assertThrows(IllegalArgumentException.class,
                () -> new Kosmetikposten.Stadtbanner("rot", List.of(kreuz)));
    }

    @Test
    @DisplayName("14 - die Zeile fuer das Neuladen nennt jedes Merkmal mit den Woertern der Datei")
    void textDerMerkmale() {
        assertEquals("", new Kosmetikposten.Titel().text());
        assertEquals("farbe: gold", new Kosmetikposten.Namensfarbe("gold").text());
        assertEquals("farbe: #9fd3ff", new Kosmetikposten.Chatfarbe("#9fd3ff").text());
        assertEquals("partikel: heart",
                new Kosmetikposten.Laufspur("heart", Optional.empty()).text());
        assertEquals("partikel: dust, farbe: #ff7a1a",
                new Kosmetikposten.Laufspur("dust", Optional.of("#ff7a1a")).text());
        assertEquals("form: star, farben: [#c6a15b], verblassen: [#ffffff], funkeln: true,"
                        + " schweif: false",
                new Kosmetikposten.Feuerwerk("star", List.of("#c6a15b"), List.of("#ffffff"),
                        true, false).text());
        assertEquals("grund: #8c3431, zeichen: [kreuz #c6a15b, rand #2b2b2b]",
                new Kosmetikposten.Stadtbanner("#8c3431", List.of(
                        Kosmetikposten.Zeichen.ausText("kreuz #c6a15b"),
                        Kosmetikposten.Zeichen.ausText("rand #2b2b2b"))).text());
        assertEquals("farbe: #395948", new Kosmetikposten.Kartenfarbe("#395948").text());
    }

    @Test
    @DisplayName("15 - Welten: klein, in der Reihenfolge der Datei, ohne leere Namen")
    void welten() {
        Set<String> roh = new LinkedHashSet<>(List.of("Wolkenwerder", " markstadt "));
        var spur = new Kosmetikwerte.Spurwerte(150, 32, 2, roh);
        assertEquals(List.of("wolkenwerder", "markstadt"), List.copyOf(spur.welten()));
        assertEquals(Set.of(), new Kosmetikwerte.Spurwerte(150, 32, 2, Set.of()).welten(),
                "leer heisst in keiner Welt - und ist erlaubt");
        assertThrows(IllegalArgumentException.class,
                () -> new Kosmetikwerte.Spurwerte(150, 32, 2, null));
        assertThrows(IllegalArgumentException.class,
                () -> new Kosmetikwerte.Feuerwerkwerte(40, 30, 5, Set.of(" ")));
    }

    @Test
    @DisplayName("16 - ein Posten wird klein gesucht, die Schluessel stehen in der Folge der Datei")
    void suchenUndFolge() {
        var werte = mitPosten(List.of(titel("titel-z"), titel("titel-a")));
        assertEquals(List.of("titel-z", "titel-a"), werte.schluessel());
        assertEquals("titel-a", werte.posten(" TITEL-A ").orElseThrow().schluessel());
        assertTrue(werte.posten("titel-b").isEmpty());
        assertTrue(werte.posten(null).isEmpty());
        assertEquals(List.of(), werte.gebraucht());
        assertEquals(Kosmetikwerte.VORGABE.spur(), werte.spur(), "mitPosten laesst den Rest");
    }

    @Test
    @DisplayName("17 - die Klassen laden in JEDER Reihenfolge - kein Kreis in der Vorbereitung")
    void klassenvorbereitungOhneKreis() throws Exception {
        // Muenzwerte.VORGABE braucht Kosmetikwerte.VORGABE, und die baut Kosmetikposten.
        // Riefe deren Konstruktor eine Methode von Muenzwerte, liefe die Vorbereitung im
        // Kreis: Wer zuerst die Kosmetik anfasst, bekaeme eine Muenzwerte-Vorgabe mit
        // null - und danach jede Probe nur noch NoClassDefFoundError. In der gemeinsamen
        // Probenmaschine ist die Reihenfolge Zufall; darum hier je ein FRISCHER Lader.
        URL ort = Kosmetikwerte.class.getProtectionDomain().getCodeSource().getLocation();
        for (String zuerst : List.of("Kosmetikwerte", "Kosmetikposten", "Muenzwerte")) {
            try (URLClassLoader frisch = new URLClassLoader(new URL[] {ort},
                    ClassLoader.getPlatformClassLoader())) {
                Class<?> erste = Class.forName("de.freimarken.kern." + zuerst, true, frisch);
                assertTrue(erste.getClassLoader() == frisch,
                        "die Klasse kam nicht aus dem frischen Lader - die Probe misst nichts");
                Class<?> muenz = Class.forName("de.freimarken.kern.Muenzwerte", true, frisch);
                Class<?> kosmetik = Class.forName("de.freimarken.kern.Kosmetikwerte", true,
                        frisch);
                Object muenzVorgabe = muenz.getField("VORGABE").get(null);
                Object kosmetikVorgabe = kosmetik.getField("VORGABE").get(null);
                assertNotNull(muenzVorgabe, "zuerst " + zuerst);
                assertNotNull(kosmetikVorgabe, "zuerst " + zuerst);
                assertEquals(kosmetikVorgabe, muenz.getMethod("kosmetik").invoke(muenzVorgabe),
                        "zuerst " + zuerst + ": die Muenzwerte-Vorgabe traegt die Kosmetik");
            }
        }
    }
}
