package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Shop folgt dem Grund [B41, Nutzerentscheid 12.12.2026] - die Anschlusstafel.
 *
 * <p>Die Regel steht in {@code Shopumschreibung}; ohne Aufruf aus jedem Besitzwechsel
 * waere sie gebaut, gruen geprueft und im Spiel wirkungslos. Die Tafel haelt beide
 * Richtungen: Jeder bekannte Weg ruft die Regel, und es gibt keinen Weg, der den
 * Eigentuemer schreibt und hier nicht steht.
 */
class ShopfolgeTafelTest {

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

    private static String ohneKommentare(String relativ) throws Exception {
        Path datei = wurzel().resolve(relativ).normalize();
        assertTrue(Files.isRegularFile(datei), "fehlt: " + datei);
        return Quellen.ohneKommentare(Quellen.text(datei));
    }

    @Test
    @DisplayName("41b-8: Jeder Besitzwechsel ruft die Shopumschreibung")
    void jederWegRuftDieRegel() throws Exception {
        String besitz = ohneKommentare(
                "paper/src/main/java/de/freimarken/paper/Betreiberbesitz.java");
        assertTrue(besitz.contains("buch.betreiberUebertragen(")
                && besitz.contains("Shopumschreibung.uebertrage("),
                "Parzelle von Hand: Betreiberbesitz.uebertrage muss die Shops mitnehmen");
        String freistadt = ohneKommentare(
                "paper/src/main/java/de/freimarken/paper/FreistadtBefehle.java");
        assertTrue(freistadt.contains("grundstuecksbuch.kaufe(")
                && freistadt.contains("Shopumschreibung.nachGrundstueckskauf("),
                "Grundstueckskauf: FreistadtBefehle muss die Shops mitnehmen");
        String plugin = ohneKommentare(
                "paper/src/main/java/de/freimarken/paper/FreimarkenPlugin.java");
        assertTrue(plugin.contains(".mitShopablage(() -> shopablage)"),
                "die Shopablage muss bei FreistadtBefehle ankommen");
        assertTrue(plugin.contains("Betreiberbesitz.uebertrage(buch, shopablage,"),
                "die Shopablage muss bei Betreiberbesitz ankommen");
    }

    @Test
    @DisplayName("41b-14: Der Kaeufer erfaehrt die gefolgten Shops [Prueferbefund B41]")
    void kaeuferErfaehrtEs() throws Exception {
        String freistadt = ohneKommentare(
                "paper/src/main/java/de/freimarken/paper/FreistadtBefehle.java");
        int folgen = freistadt.indexOf("gefolgt = shopsFolgen(");
        int meldung = freistadt.indexOf(
                "sende(kaeufer, Freistadttext.shopsGefolgtZeilen(sprache, gefolgt));");
        assertTrue(folgen >= 0 && meldung > folgen,
                "nach dem Umschreiben muss der Kaeufer die Zahl der Shops lesen");
    }

    @Test
    @DisplayName("41b-9: Kein unbekannter Weg schreibt den Eigentuemer")
    void keinUnbekannterWeg() throws Exception {
        // Wer eigentuemerSetzen ruft, wechselt den Besitz. Kommt ein Aufrufer dazu, muss
        // er hier eingetragen werden - und dabei die Shopumschreibung rufen.
        Map<String, Integer> gefunden = new TreeMap<>();
        for (String modul : List.of("core", "paper")) {
            Path quellen = wurzel().resolve(modul + "/src/main/java");
            try (Stream<Path> dateien = Files.walk(quellen)) {
                for (Path datei : (Iterable<Path>) dateien
                        .filter(p -> p.toString().endsWith(".java"))::iterator) {
                    String text = Quellen.ohneKommentare(Quellen.text(datei));
                    int zahl = 0;
                    for (int i = text.indexOf(".eigentuemerSetzen("); i >= 0;
                            i = text.indexOf(".eigentuemerSetzen(", i + 1)) {
                        zahl++;
                    }
                    if (zahl > 0) {
                        gefunden.put(datei.getFileName().toString(), zahl);
                    }
                }
            }
        }
        List<String> erwartet = new ArrayList<>(List.of("Besitzbuch.java=1",
                "Grundstuecksbuch.java=1", "ZwischenspeicherGrundstuecke.java=1",
                "ZwischenspeicherLager.java=1"));
        List<String> ist = new ArrayList<>();
        gefunden.forEach((datei, zahl) -> ist.add(datei + "=" + zahl));
        assertEquals(erwartet, ist);
    }
}
