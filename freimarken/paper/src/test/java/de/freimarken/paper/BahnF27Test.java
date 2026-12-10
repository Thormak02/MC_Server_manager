package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Bahn F27 [10.12.2026]: Der Vorgabeabgleich meldet geaenderte Vorgaben "Vorgabe geaendert:
 * alt -> neu" (Nutzer) - fuer config-Blaetter, die der Betreiber selbst traegt, und fuer
 * Saetze, die seine sprache.yml ueberdeckt. Die alte Vorgabe steht in config-vorlage.yml
 * (neu, bei jedem Start geschrieben) und in der alten sprache-vorlage.yml, die erst danach
 * ueberschrieben wird. An config.yml und sprache.yml aendert sich nichts.
 */
@DisplayName("Bahn F27: Vorgabe geaendert - alt -> neu")
class BahnF27Test {

    /** Die alte Jar-config: was config-vorlage.yml vom letzten Start traegt. */
    private static final String CONFIG_ALT = String.join("\n",
            "a:",
            "  gleich-alt: 1",
            "  fremd: 1",
            "  gleich-neu: 1",
            "  nicht-gesetzt: 1",
            "  unveraendert: 1",
            "  liste: [x, y]",
            "");

    /** Die neue Jar-config. */
    private static final String CONFIG_NEU = String.join("\n",
            "a:",
            "  gleich-alt: 2",
            "  fremd: 2",
            "  gleich-neu: 2",
            "  nicht-gesetzt: 2",
            "  unveraendert: 1",
            "  liste: [x, z]",
            "  ganz-neu: 5",
            "");

    /** Die config.yml des Betreibers. */
    private static final String CONFIG_BETREIBER = String.join("\n",
            "a:",
            "  gleich-alt: 1",
            "  fremd: 7",
            "  gleich-neu: 2",
            "  unveraendert: 9",
            "  liste: [x, y]",
            "");

    /** 81 und 80 Zeichen: der eine wird gekuerzt, der andere nicht. */
    private static final String LANG_81 = "a".repeat(81);
    private static final String LANG_80 = "b".repeat(80);

    private static final String SPRACHE_ALT = String.join("\n",
            "s:",
            "  geaendert: \"alter Satz\"",
            "  nicht-drin: \"a\"",
            "  gleich: \"x\"",
            "  nachgezogen: \"vorher\"",
            "  lang: \"" + LANG_81 + "\"",
            "");

    private static final String SPRACHE_NEU = String.join("\n",
            "s:",
            "  geaendert: \"neuer Satz\"",
            "  nicht-drin: \"b\"",
            "  gleich: \"x\"",
            "  nachgezogen: \"nachher\"",
            "  lang: \"" + LANG_80 + "\"",
            "");

    /** sprache.yml des Betreibers: ueberdeckt geaendert, gleich, nachgezogen und lang. */
    private static final String SPRACHE_BETREIBER = String.join("\n",
            "s:",
            "  geaendert: \"mein Satz\"",
            "  gleich: \"y\"",
            "  nachgezogen: \"nachher\"",
            "  lang: \"meins\"",
            "");

    private static final List<String> CONFIG_ZEILEN = List.of(
            "Vorgabe geaendert: a.gleich-alt 1 -> 2 (deine config.yml hat noch 1)",
            "Vorgabe geaendert: a.fremd 1 -> 2 (dein Wert 7 bleibt)",
            "Vorgabe geaendert: a.liste [x, y] -> [x, z] (deine config.yml hat noch [x, y])");

    private static final List<String> SPRACHE_ZEILEN = List.of(
            "Vorgabe geaendert: sprache s.geaendert: \"alter Satz\" -> \"neuer Satz\""
                    + " (deine sprache.yml ueberdeckt ihn)",
            "Vorgabe geaendert: sprache s.lang: \"" + "a".repeat(80) + "...\" -> \""
                    + LANG_80 + "\" (deine sprache.yml ueberdeckt ihn)");

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String md5(Path datei) throws Exception {
        return HexFormat.of().formatHex(
                MessageDigest.getInstance("MD5").digest(Files.readAllBytes(datei)));
    }

    /** Ein Plugin-Ordner wie nach dem letzten Start: alte Vorlagen und die Dateien des Betreibers. */
    private static Path ordner(Path wurzel, String name, String alteConfig, String alteSprache)
            throws Exception {
        Path o = Files.createDirectories(wurzel.resolve(name));
        Files.writeString(o.resolve("config.yml"), CONFIG_BETREIBER);
        Files.writeString(o.resolve(Sprachliste.DATEI), SPRACHE_BETREIBER);
        if (alteConfig != null) {
            Files.writeString(o.resolve(Vorgabeabgleich.DATEI_CONFIG_VORLAGE), alteConfig);
        }
        if (alteSprache != null) {
            Files.writeString(o.resolve(Sprachliste.VORLAGE), alteSprache);
        }
        return o;
    }

    @Test
    @DisplayName("F27-1 config in allen vier Faellen, sprache, erster Start, Wurf, Kuerzung,"
            + " Betreiberdateien bytegleich")
    void geaenderteVorgaben(@TempDir Path wurzel) throws Exception {
        // Volle Lage: alte config-vorlage.yml und alte sprache-vorlage.yml liegen da.
        Path voll = ordner(wurzel, "voll", CONFIG_ALT, SPRACHE_ALT);
        String configVorher = md5(voll.resolve("config.yml"));
        String spracheVorher = md5(voll.resolve(Sprachliste.DATEI));
        assertEquals(List.of(), Vorgabeabgleich.merkeAlteVorgaben(voll, bytes(CONFIG_NEU),
                bytes(SPRACHE_NEU)));
        List<String> erwartet = new java.util.ArrayList<>(CONFIG_ZEILEN);
        erwartet.addAll(SPRACHE_ZEILEN);
        // F28: die Meldung endet mit dem Hinweis auf /freimarken vorgaben ok.
        erwartet.add(Vorgabeabgleich.HINWEIS);
        // gleich-neu, nicht-gesetzt, unveraendert (alt == neu, Betreiber 9), ganz-neu,
        // nicht-drin, gleich (alt == neu, Betreiber y) und nachgezogen: still.
        assertEquals(erwartet, Vorgabeabgleich.geaenderteVorgaben(voll));
        // Danach traegt config-vorlage.yml die neue Jar-config, Byte fuer Byte.
        assertArrayEquals(bytes(CONFIG_NEU),
                Files.readAllBytes(voll.resolve(Vorgabeabgleich.DATEI_CONFIG_VORLAGE)));
        // Die Dateien des Betreibers bleiben unberuehrt.
        assertEquals(configVorher, md5(voll.resolve("config.yml")));
        assertEquals(spracheVorher, md5(voll.resolve(Sprachliste.DATEI)));

        // Zieht der Betreiber nach, verschwindet die Zeile - frisch gegen die Platte.
        Files.writeString(voll.resolve("config.yml"),
                CONFIG_BETREIBER.replace("gleich-alt: 1", "gleich-alt: 2"));
        Files.writeString(voll.resolve(Sprachliste.DATEI),
                SPRACHE_BETREIBER.replace("  lang: \"meins\"\n", ""));
        assertEquals(List.of(CONFIG_ZEILEN.get(1), CONFIG_ZEILEN.get(2), SPRACHE_ZEILEN.get(0),
                Vorgabeabgleich.HINWEIS), Vorgabeabgleich.geaenderteVorgaben(voll));

        // Erster Start mit F27: keine config-vorlage.yml - der config-Teil ist still, die
        // Datei steht danach mit der Jar-config da; der Sprachteil meldet weiter.
        Path erster = ordner(wurzel, "erster", null, SPRACHE_ALT);
        assertEquals(List.of(), Vorgabeabgleich.merkeAlteVorgaben(erster, bytes(CONFIG_NEU),
                bytes(SPRACHE_NEU)));
        List<String> mitHinweis = new java.util.ArrayList<>(SPRACHE_ZEILEN);
        mitHinweis.add(Vorgabeabgleich.HINWEIS);
        assertEquals(mitHinweis, Vorgabeabgleich.geaenderteVorgaben(erster));
        assertArrayEquals(bytes(CONFIG_NEU),
                Files.readAllBytes(erster.resolve(Vorgabeabgleich.DATEI_CONFIG_VORLAGE)));

        // Ganz neu installiert: keine alte Vorlage - nichts.
        Path neu = ordner(wurzel, "neu", null, null);
        assertEquals(List.of(), Vorgabeabgleich.merkeAlteVorgaben(neu, bytes(CONFIG_NEU),
                bytes(SPRACHE_NEU)));
        assertEquals(List.of(), Vorgabeabgleich.geaenderteVorgaben(neu));

        // Wurf beim Lesen: EINE Zeile mit Typname und Dateiname, nichts gemerkt. [F29] Die
        // kaputte Vorlage BLEIBT - sie ist die Saat, bis die Ablage steht.
        Path kaputt = ordner(wurzel, "kaputt", "a: [\n", SPRACHE_ALT);
        String kaputtVorher = md5(kaputt.resolve("config.yml"));
        String vorlageVorher = md5(kaputt.resolve(Vorgabeabgleich.DATEI_CONFIG_VORLAGE));
        List<String> klagen = Vorgabeabgleich.merkeAlteVorgaben(kaputt, bytes(CONFIG_NEU),
                bytes(SPRACHE_NEU));
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).startsWith("Vorgabe geaendert: config-vorlage.yml ist nicht"
                + " lesbar - InvalidConfigurationException: "), klagen.get(0));
        assertTrue(klagen.get(0).endsWith("; /freimarken vorgaben ok schreibt"
                + " vorgabe-stand.yml neu. config-vorlage.yml bleibt, bis die Ablage steht."),
                klagen.get(0));
        assertEquals(List.of(), Vorgabeabgleich.geaenderteVorgaben(kaputt));
        assertEquals(vorlageVorher,
                md5(kaputt.resolve(Vorgabeabgleich.DATEI_CONFIG_VORLAGE)));
        assertEquals(kaputtVorher, md5(kaputt.resolve("config.yml")));

        // Kuerzung an der Grenze: 80 bleibt, 81 wird nach 80 Zeichen abgeschnitten.
        assertEquals(LANG_80, Vorgabeabgleich.kurz(LANG_80));
        assertEquals("a".repeat(80) + "...", Vorgabeabgleich.kurz(LANG_81));
    }

    @Test
    @DisplayName("F27-2 genau eine Zeile vor schreibeVorlage ruft den Abgleich; kein"
            + " Schreibaufruf auf config.yml oder sprache.yml")
    void quelltextTafel() throws Exception {
        Path quellen = Quellen.ordner();
        assertNotNull(quellen, "Quellordner nicht gefunden");
        String plugin = Quellen.text(quellen.resolve("FreimarkenPlugin.java"));
        assertEquals(1, Quellen.zaehle(plugin, "Sprachliste.schreibeVorlage(this);"));
        assertEquals(1, Quellen.zaehle(plugin, "Vorgabeabgleich.merkeAlteVorgaben("));
        // Die Codezeile direkt davor (Leerzeilen und Kommentarreste uebersprungen).
        String[] zeilen = plugin.split("\n", -1);
        int stelle = -1;
        for (int i = 0; i < zeilen.length; i++) {
            if (zeilen[i].contains("Sprachliste.schreibeVorlage(this);")) {
                stelle = i;
            }
        }
        int davor = stelle - 1;
        while (davor >= 0 && zeilen[davor].isBlank()) {
            davor--;
        }
        assertEquals("Vorgabeabgleich.merkeAlteVorgaben(this);", zeilen[davor].strip());

        // Vorgabeabgleich schreibt genau zwei Dateien: config-vorlage.yml und [F28]
        // vorgabe-stand.yml - je einen Aufruf; wer die Ablage schreibt, haelt BahnF28Test.
        String abgleich = Quellen.text(quellen.resolve("Vorgabeabgleich.java"));
        assertEquals(2, Quellen.zaehle(abgleich, "Files.write("));
        assertTrue(abgleich.contains(
                "Files.write(ordner.resolve(DATEI_CONFIG_VORLAGE), jarConfig);"));
        assertTrue(abgleich.contains("Files.write(neu, inhalt,"));
        for (String schreiber : List.of("Files.writeString(", "Files.copy(", "saveResource(",
                ".save(", "FileWriter", "FileOutputStream", "newOutputStream",
                "newBufferedWriter", "Files.move(", "Files.delete")) {
            assertEquals(0, Quellen.zaehle(ohneSchreibeStand(abgleich), schreiber), schreiber);
        }
        // [F29] Ziehen und Aufraeumen nur im EINEN Schreiber der Ablage.
        int anfangSchreiber = abgleich.indexOf("private static Optional<String> schreibeStand(");
        assertTrue(anfangSchreiber >= 0);
        String schreibeStand = abgleich.substring(anfangSchreiber,
                abgleich.indexOf("\n    }\n", anfangSchreiber));
        assertEquals(2, Quellen.zaehle(schreibeStand, "Files.move(neu, ziel,"));
        assertEquals(1, Quellen.zaehle(schreibeStand, "Files.deleteIfExists(neu);"));
        // vorgabeluecken() schreibt nichts.
        int anfang = plugin.indexOf("private java.util.Optional<String> vorgabeluecken()");
        assertTrue(anfang >= 0, "vorgabeluecken nicht gefunden");
        String rumpf = plugin.substring(anfang, plugin.indexOf("\n    }\n", anfang));
        for (String schreiber : List.of("Files.", "saveResource(", ".save(", "Writer",
                "OutputStream")) {
            assertEquals(0, Quellen.zaehle(rumpf, schreiber), schreiber);
        }
        assertEquals(1, Quellen.zaehle(rumpf, "Vorgabeabgleich.geaenderteVorgaben("));
    }

    /** Der Quelltext ohne den Rumpf von schreibeStand [F29]. */
    private static String ohneSchreibeStand(String abgleich) {
        int anfang = abgleich.indexOf("private static Optional<String> schreibeStand(");
        assertTrue(anfang >= 0);
        return abgleich.substring(0, anfang)
                + abgleich.substring(abgleich.indexOf("\n    }\n", anfang));
    }
}
