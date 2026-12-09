package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikhaus;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Wechselwerte;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Saisonkosmetik im Leser und in der Tafel [08.12.2026, E9/A4, Bahn A Runde 1]: der
 * Schluessel {@code monate}, die 22 neuen Posten der ausgelieferten Datei und die Saetze.
 */
@DisplayName("Saisonkosmetik - Leser und Text (Bahn A)")
class KosmetikSaisonBahnATest {

    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();

    private static final String VORLAGE = """
            muenzhaus:
              kosmetik:
                posten:
                  gut:
                    art: titel
                    preis: 2
                  schlecht:
                    art: titel
                    preis: 2
            %s
            """;

    private static Kosmetikliste.Ergebnis lies(String yaml) {
        return Kosmetikliste.ausKonfiguration(
                YamlConfiguration.loadConfiguration(new StringReader(yaml)), Set.of(),
                Wechselwerte.VORGABE);
    }

    private static Set<Integer> monate(Integer... monate) {
        return new LinkedHashSet<>(List.of(monate));
    }

    @Test
    @DisplayName("31ka-20 - monate 0, 13, Wort, leere Liste, doppelt, keine Liste: der Posten"
            + " faellt mit genau einer Klage")
    void kaputteMonate() {
        String[][] wege = {
                {"[0]", "nennt 0 - erlaubt sind die Zahlen 1 bis 12"},
                {"[13]", "nennt 13 - erlaubt sind die Zahlen 1 bis 12"},
                {"[dez]", "nennt \"dez\" - erlaubt sind"},
                {"[]", "ist leer. Das ganze Jahr heisst: die Zeile herausnehmen"},
                {"[5, 5]", "nennt den Monat 5 zweimal"},
                {"12", "und keine Liste"},
        };
        for (String[] weg : wege) {
            var ergebnis = lies(String.format(VORLAGE, "        monate: " + weg[0]));
            assertEquals(List.of("gut"), ergebnis.werte().schluessel(), weg[0]);
            assertEquals(1, ergebnis.klagen().size(), weg[0] + " - " + ergebnis.klagen());
            String klage = ergebnis.klagen().get(0);
            assertTrue(klage.startsWith("muenzhaus.kosmetik.posten.schlecht.monate "),
                    klage);
            assertTrue(klage.contains(weg[1]), "erwartet \"" + weg[1] + "\" in " + klage);
            assertTrue(klage.endsWith("Dieser Posten faellt weg, die uebrigen gelten."), klage);
        }
    }

    @Test
    @DisplayName("31ka-21 - [12, 1] gilt, in der Reihenfolge der Datei; ohne monate das ganze"
            + " Jahr; nur-belohnung mit monate ist eine Klage (wirkt nie) [A2, 08.12.2026]")
    void guteMonate() {
        var ergebnis = lies(String.format(VORLAGE, "        monate: [12, 1]") + """
                      fund:
                        art: titel
                        nur-belohnung: true
                        monate: [5]
                """);
        // Nutzerentscheidung 08.12.2026: monate bei nur-belohnung wirkt nie - Klage, der
        // Posten faellt wie bei preis und bedingungen.
        assertEquals(List.of("muenzhaus.kosmetik.posten.fund.monate wirkt nie: Mit"
                + " nur-belohnung: true wird der Posten nicht verkauft. Nimm die Zeile heraus."
                + " Dieser Posten faellt weg, die uebrigen gelten."), ergebnis.klagen());
        Kosmetikposten schlecht = ergebnis.werte().posten("schlecht").orElseThrow();
        assertEquals(List.of(12, 1), List.copyOf(schlecht.monate()));
        assertTrue(ergebnis.werte().posten("gut").orElseThrow().ganzjaehrig());
        assertTrue(ergebnis.werte().posten("fund").isEmpty());
        assertTrue(Kosmetikliste.erlaubteSchluessel(Kosmetikart.KARTENFARBE)
                .contains("monate"), "monate gilt fuer JEDE Art");
    }

    @Test
    @DisplayName("31ka-22 - die ausgelieferte config.yml bringt die 22 neuen Posten ohne Klage")
    void ausgelieferteNeuePosten() throws Exception {
        YamlConfiguration datei;
        try (var strom = getClass().getResourceAsStream("/config.yml")) {
            assertTrue(strom != null, "config.yml liegt nicht im Klassenpfad");
            datei = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
        }
        var ergebnis = Kosmetikliste.ausKonfiguration(datei, Set.of("kuerbishut",
                "blumenkiste", "musikscheibe", "rathausglocke"), Wechselwerte.VORGABE);
        assertEquals(List.of(), ergebnis.klagen());
        List<String> neu = List.of("titel-zunftbruder", "titel-kaufherr", "titel-seefahrer",
                "titel-weltenbummler", "namensfarbe-gruen", "namensfarbe-purpur",
                "namensfarbe-rot", "chatfarbe-moos", "chatfarbe-rose", "laufspur-noten",
                "laufspur-zauber", "feuerwerk-rotgold", "feuerwerk-blaukugel",
                "stadtbanner-schraegkreuz", "kartenfarbe-meer", "laufspur-schnee",
                "titel-winterwanderer", "feuerwerk-silvester", "laufspur-bluete",
                "titel-maienkoenig", "laufspur-irrlicht", "titel-erntedank");
        List<String> alle = ergebnis.werte().schluessel();
        // [08.12.2026, A2] dahinter stehen die vier Spuren fuer Pfeil, Flug und Ritt.
        int ende = alle.indexOf("titel-erntedank") + 1;
        assertEquals(neu, alle.subList(ende - neu.size(), ende));
        Map<String, String> saison = new java.util.LinkedHashMap<>();
        for (Kosmetikposten posten : ergebnis.werte().posten()) {
            if (!posten.ganzjaehrig()) {
                saison.put(posten.schluessel(), posten.monateText());
            }
            if (neu.contains(posten.schluessel())) {
                assertTrue(posten.kaeuflich() && posten.preis() >= 2L && posten.preis() <= 6L,
                        posten.schluessel() + " ist kaeuflich, 2 bis 6 Goldmark");
            }
        }
        assertEquals(Map.of("laufspur-schnee", "[12, 1]", "titel-winterwanderer", "[12]",
                "feuerwerk-silvester", "[12, 1]", "laufspur-bluete", "[4, 5]",
                "titel-maienkoenig", "[5]", "laufspur-irrlicht", "[10]",
                "titel-erntedank", "[9, 10]",
                // [08.12.2026, A2] die Sternschnuppe der Pfeilspur
                "pfeilspur-sternschnuppe", "[8]"), saison);
        // Jeder neue Posten hat seinen Namen in der Vorlage - sonst zeigte er seinen Pfad.
        for (String name : neu) {
            String wort = SPRACHE.wort(new Muenzname(name), Einsatz.keine());
            assertFalse(wort.contains("muenzhaus.posten"), name + " hat keinen Namen: " + wort);
        }
    }

    @Test
    @DisplayName("31ka-23 - die Tafel: ausser der Saison grau mit Monaten und Wiederkehr,"
            + " besessen weiter als gekauft")
    void tafelzeile() {
        Kosmetikposten winter = new Kosmetikposten("titel-winterwanderer", Kosmetikart.TITEL,
                5L, Map.of(), new Kosmetikposten.Titel(), false, monate(12, 1));
        Kosmetikposten bluete = new Kosmetikposten("titel-maienkoenig", Kosmetikart.TITEL,
                5L, Map.of(), new Kosmetikposten.Titel(), false, monate(4, 5, 6));
        var tafel = new Kosmetikhaus.Kosmetiktafel(20L, List.of(
                new Kosmetikhaus.Zeile(winter, false, false, false, true, true,
                        Optional.empty(), false, OptionalInt.of(12)),
                new Kosmetikhaus.Zeile(bluete, false, false, false, true, true,
                        Optional.empty(), false, OptionalInt.of(4))), Optional.empty());
        String bild = Sprachprobe.bild(Kosmetiktext.tafelZeilen(SPRACHE, tafel, true));
        assertTrue(bild.contains("Winterwanderer fuer 5 Goldmark (nur im Dezember und Januar"
                + " - wieder ab 1. Dezember)"), bild);
        assertTrue(bild.contains("Maienkoenig fuer 5 Goldmark (nur im April, Mai und Juni"
                + " - wieder ab 1. April)"), bild);

        var besessen = new Kosmetikhaus.Kosmetiktafel(20L, List.of(
                new Kosmetikhaus.Zeile(winter, true, true, false, true, true,
                        Optional.empty(), false, OptionalInt.of(12))), Optional.empty());
        String gekauft = Sprachprobe.bild(Kosmetiktext.tafelZeilen(SPRACHE, besessen, true));
        assertFalse(gekauft.contains("nur im"), gekauft);
        assertTrue(gekauft.contains("(gekauft)"), gekauft);
    }

    @Test
    @DisplayName("31ka-24 - die Absage AUSSER_SAISON nennt Namen und Monate")
    void absage() {
        Kosmetikposten winter = new Kosmetikposten("titel-winterwanderer", Kosmetikart.TITEL,
                5L, Map.of(), new Kosmetikposten.Titel(), false, monate(12));
        var entscheid = new Kosmetikhaus.Entscheid(Kosmetikhaus.Bescheid.AUSSER_SAISON,
                Optional.of(winter), 5L, 20L, List.of(), Optional.empty(), Optional.empty());
        String bild = Sprachprobe.bild(Kosmetiktext.entscheidZeilen(SPRACHE, "x", entscheid));
        assertTrue(bild.contains("Winterwanderer gibt es nur im Dezember. Was du schon"
                + " besitzt, legst du das ganze Jahr an."), bild);
    }

    @Test
    @DisplayName("31ka-25 - jeder Monat hat sein Wort, unter seinem eigenen Pfad")
    void monatsworte() {
        List<String> worte = List.of("Januar", "Februar", "Maerz", "April", "Mai", "Juni",
                "Juli", "August", "September", "Oktober", "November", "Dezember");
        for (int monat = 1; monat <= 12; monat++) {
            assertEquals(worte.get(monat - 1), SPRACHE.wort(Kosmetiktext.monat(monat),
                    Einsatz.keine()), "Monat " + monat);
            assertEquals("MONAT_" + monat, Kosmetiktext.monat(monat).name());
        }
    }
}
