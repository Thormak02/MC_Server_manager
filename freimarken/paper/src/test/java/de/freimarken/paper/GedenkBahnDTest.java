package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gedenkwerte;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Bahn D [09.12.2026, D11]: die Anker, die Haken und der Leser der Gedenktafeln. */
@DisplayName("Gedenktafeln - Anker, Haken und Leser (Bahn D)")
class GedenkBahnDTest {

    /** Je Datei die Zahl der Anker von Bahn C - Bahn D hat genau so viele (Stand Merge 10). */
    private static final Map<String, Integer> ANKER = Map.ofEntries(
            Map.entry("core/src/main/java/de/freimarken/kern/Buchungsgrund.java", 3),
            Map.entry("core/src/main/java/de/freimarken/kern/Wirtschaftsgruppe.java", 2),
            Map.entry("core/src/test/java/de/freimarken/kern/WirtschaftsgruppeTest.java", 1),
            Map.entry("daten/src/main/java/de/freimarken/daten/Datenbank.java", 2),
            Map.entry("daten/src/test/java/de/freimarken/daten/SchemaTest.java", 1),
            Map.entry("paper/src/main/java/de/freimarken/paper/Einzeiler.java", 2),
            Map.entry("paper/src/main/java/de/freimarken/paper/Figurenliste.java", 1),
            // [N49] +6 R49-Anker (Felder, Anmeldung, Leser, Bericht, Beenden, Methoden).
            Map.entry("paper/src/main/java/de/freimarken/paper/FreimarkenPlugin.java", 10),
            Map.entry("paper/src/main/java/de/freimarken/paper/Hilfeplan.java", 7),
            Map.entry("paper/src/main/java/de/freimarken/paper/MarkSatz.java", 1),
            Map.entry("paper/src/main/java/de/freimarken/paper/Sprachschluessel.java", 1),
            // [N49] +1 R49-Anker im Abschnitt farmschutz.
            Map.entry("paper/src/main/resources/config.yml", 2),
            Map.entry("paper/src/main/resources/plugin.yml", 1),
            // [N49] +1 R49-Anker (eigener Satzbereich je Bahn).
            Map.entry("paper/src/main/resources/sprache-vorlage.yml", 3),
            Map.entry("paper/src/test/java/de/freimarken/paper/BildGleichTest.java", 1),
            Map.entry("paper/src/test/java/de/freimarken/paper/GrenzeTest.java", 8),
            Map.entry("paper/src/test/java/de/freimarken/paper/HilfeBefehlTest.java", 3),
            Map.entry("paper/src/test/java/de/freimarken/paper/SprachstandTest.java", 1),
            Map.entry("paper/src/test/java/de/freimarken/paper/VorlageTest.java", 2),
            // [N49] +1 R49-Anker auf der Seite farmschutz.
            Map.entry("../app/assets/freimarken_felder.yml", 15));

    /**
     * Die Ankerworte zusammengesetzt: Stuende das Wort im Klartext hier, faende die
     * Ankersuche (grep) diese Probe als Ankerdatei, und eine naechste Bahn verdoppelte es.
     */
    private static final String ANKERWORT = "BAHN-";
    private static final String C = ANKERWORT + "C";
    private static final String D = ANKERWORT + "D";

    private static Gedenkliste.Ergebnis lies(String yaml) {
        return Gedenkliste.ausKonfiguration(
                YamlConfiguration.loadConfiguration(new StringReader(yaml)));
    }

    /** .../freimarken/paper/src/main/java/de/freimarken/paper -> .../freimarken */
    private static Path wurzel() {
        Path ordner = Quellen.ordner();
        assertTrue(ordner != null, "Quellordner nicht gefunden");
        Path wurzel = ordner;
        for (int schritt = 0; schritt < 7; schritt++) {
            wurzel = wurzel.getParent();
        }
        return wurzel;
    }

    private static int zaehle(String text, String folge) {
        int zahl = 0;
        for (int i = text.indexOf(folge); i >= 0; i = text.indexOf(folge, i + 1)) {
            zahl++;
        }
        return zahl;
    }

    @Test
    @DisplayName("31na-20 - Ankertafel: je Datei so viele Anker der Bahn D wie der Bahn C, D als"
            + " naechster Anker unter C")
    void ankertafel() throws Exception {
        Path wurzel = wurzel();
        List<String> falsch = new ArrayList<>();
        for (var eintrag : ANKER.entrySet()) {
            Path datei = wurzel.resolve(eintrag.getKey()).normalize();
            assertTrue(Files.isRegularFile(datei), "fehlt: " + datei);
            String text = Files.readString(datei, StandardCharsets.UTF_8);
            int c = zaehle(text, C);
            int d = zaehle(text, D);
            if (c != eintrag.getValue() || d != c) {
                falsch.add(eintrag.getKey() + ": C=" + c + " D=" + d + " erwartet "
                        + eintrag.getValue());
            }
            // Je C-Anker ist der naechste Anker darunter sein D-Anker (gleiche Einrueckung);
            // Bahn D baut nur dazwischen.
            String[] zeilen = text.split("\n", -1);
            for (int i = 0; i < zeilen.length; i++) {
                if (!zeilen[i].contains(C)) {
                    continue;
                }
                String erwartet = zeilen[i].replace(C, D);
                int k = i + 1;
                while (k < zeilen.length && !zeilen[k].contains(ANKERWORT)) {
                    k++;
                }
                if (k >= zeilen.length || !zeilen[k].equals(erwartet)) {
                    falsch.add(eintrag.getKey() + ":" + (i + 1) + " ohne D-Anker darunter");
                }
            }
        }
        assertEquals(List.of(), falsch);
    }

    @Test
    @DisplayName("31na-21 - die drei Haken der Bahn D werden je genau einmal aufgerufen")
    void hakenEinmal() {
        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(p -> p.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow());
        assertEquals(1, Quellen.zaehle(plugin, "richteBahnDEin();"));
        assertEquals(1, Quellen.zaehle(plugin, "geaendert.addAll(uebernimmBahnD(getConfig()));"));
        assertEquals(1, Quellen.zaehle(plugin, "this::beendeBahnD"));
        assertEquals(1, Quellen.zaehle(plugin, "gedenkbuch.gibSteuersperre(steuerweiche);"));
    }

    @Test
    @DisplayName("31na-22 - die ausgelieferte config.yml: Werte der Vorgabe, ohne Bauseite eine"
            + " Klage 'keine Plaetze'")
    void ausgeliefert() throws Exception {
        YamlConfiguration datei;
        try (var strom = getClass().getResourceAsStream("/config.yml")) {
            assertTrue(strom != null, "config.yml liegt nicht im Klassenpfad");
            datei = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
        }
        var ergebnis = Gedenkliste.ausKonfiguration(datei);
        assertEquals(Gedenkwerte.VORGABE, ergebnis.werte());
        assertEquals(List.of("gedenken.tafeln fehlt (Bauseite, Installer) - es gibt keine"
                + " Plaetze, Gedenktafeln koennen nicht gestiftet werden."), ergebnis.klagen());
        assertEquals(List.of("Gedenktafeln: an, Preis 50000 Mark, Ablehnung erstattet,"
                + " Entfernung ohne Erstattung, 0 Plaetze - Rechenprobe: alle Plaetze bringen"
                + " 0 Mark."), ergebnis.bericht());
    }

    @Test
    @DisplayName("31na-23 - Plaetze aus den Schluesseln der Bauseite in ihrer Reihenfolge;"
            + " falsche Werte klagen, es gilt die Vorgabe")
    void leserKlagt() {
        var gut = lies("""
                wirtschaft:
                  sprung-bestaetigt:
                    gedenken-tafel: "50000 -> 120000"
                gedenken:
                  an: false
                  tafel-preis: 120000
                  erstatten-bei-ablehnung: false
                  erstatten-bei-entfernung: true
                  tafeln:
                    t2: [1, 2, 3, 90]
                    t1: [1, 2, 4, 90]
                    Gross: [1, 2, 5, 90]
                """);
        assertEquals(new Gedenkwerte(false, 120_000L, false, true, List.of("t2", "t1")),
                gut.werte());
        assertEquals(1, gut.klagen().size(), gut.klagen().toString());
        assertTrue(gut.klagen().get(0).startsWith("gedenken.tafeln.Gross ist kein Platzname"),
                gut.klagen().get(0));
        var falsch = lies("""
                gedenken:
                  an: vielleicht
                  tafel-preis: -5
                  tafeln: keine
                """);
        assertEquals(Gedenkwerte.VORGABE, falsch.werte());
        assertEquals(3, falsch.klagen().size(), falsch.klagen().toString());
        assertTrue(falsch.klagen().get(0).startsWith("gedenken.an ist"), falsch.klagen().get(0));
        assertTrue(falsch.klagen().get(1).startsWith("gedenken.tafel-preis ist"),
                falsch.klagen().get(1));
        assertTrue(falsch.klagen().get(2).startsWith("gedenken.tafeln ist"),
                falsch.klagen().get(2));
    }

    @Test
    @DisplayName("31na-24 - Sprungschutz: ohne Bestaetigung gilt fuer 120000 die Vorgabe")
    void sprungschutz() {
        var ohne = lies("""
                gedenken:
                  tafel-preis: 120000
                  tafeln:
                    t1: [1, 2, 3, 90]
                """);
        assertEquals(50_000L, ohne.werte().tafelPreis());
        assertEquals(1, ohne.klagen().size(), ohne.klagen().toString());
    }

    @Test
    @DisplayName("31na-25 - Neuladezeilen: je geaendertem Wert eine, die Plaetze nie")
    void neuladezeilen() {
        Gedenkwerte alt = new Gedenkwerte(true, 50_000L, true, false, List.of("t1"));
        assertEquals(List.of(), Gedenkliste.neuladezeilen(alt, alt.mitBauseite(Gedenkwerte.VORGABE)));
        assertEquals(List.of("gedenken.an: true -> false", "gedenken.tafel-preis: 50000 -> 60000",
                        "gedenken.erstatten-bei-entfernung: false -> true"),
                Gedenkliste.neuladezeilen(alt, new Gedenkwerte(false, 60_000L, true, true,
                        List.of("t1"))));
    }
}
