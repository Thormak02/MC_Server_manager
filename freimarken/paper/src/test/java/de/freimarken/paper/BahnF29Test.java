package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Bahn F29 [10.12.2026]: die Ablage vorgabe-stand.yml gehaertet. Steht sie nach dem Start
 * nicht (Saeen gescheitert, Ablage oder alte Vorlage kaputt), bleibt config-vorlage.yml -
 * sonst saete der naechste Start aus der neuen Jar, und die Aenderung waere still weg.
 * Geschrieben wird ueber eine Zwischendatei. Dazu die getrennte Zaehlung beim ok und die
 * Ernte der aushang-Leser.
 */
@DisplayName("Bahn F29: Ablage gehaertet, Zaehlung beim ok, aushang-Leser in der Ernte")
class BahnF29Test {

    private static final String CONFIG_1 = String.join("\n",
            "a:",
            "  wert: 1",
            "schmied:",
            "  theke: \"welt,1,2,3\"",
            "");

    /** Das Update: a.wert (gezeigt) und die Theke (Bauseite, still) geaendert. */
    private static final String CONFIG_2 = CONFIG_1.replace("wert: 1", "wert: 2")
            .replace("welt,1,2,3", "welt,4,5,6");

    private static final String SPRACHE_1 = String.join("\n",
            "s:",
            "  satz: \"alter Satz\"",
            "");

    private static final String SPRACHE_2 = SPRACHE_1.replace("alter Satz", "neuer Satz");

    private static final String ZEILE_WERT =
            "Vorgabe geaendert: a.wert 1 -> 2 (deine config.yml hat noch 1)";
    private static final String ZEILE_SATZ = "Vorgabe geaendert: sprache s.satz: \"alter"
            + " Satz\" -> \"neuer Satz\" (deine sprache.yml ueberdeckt ihn)";
    private static final String SAAT_BLEIBT =
            " config-vorlage.yml bleibt, bis die Ablage steht.";
    private static final String OK_WEG = "; /freimarken vorgaben ok schreibt"
            + " vorgabe-stand.yml neu.";

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String md5(Path datei) throws Exception {
        return HexFormat.of().formatHex(
                MessageDigest.getInstance("MD5").digest(Files.readAllBytes(datei)));
    }

    /** Ein Plugin-Ordner: config.yml traegt die alten Werte, sprache.yml den Satz. */
    private static Path ordner(Path wurzel, String name) throws Exception {
        Path o = Files.createDirectories(wurzel.resolve(name));
        Files.writeString(o.resolve("config.yml"), CONFIG_1);
        Files.writeString(o.resolve(Sprachliste.DATEI), "s:\n  satz: \"mein Satz\"\n");
        Files.writeString(o.resolve(Vorgabeabgleich.DATEI_CONFIG_VORLAGE), CONFIG_1);
        Files.writeString(o.resolve(Sprachliste.VORLAGE), SPRACHE_1);
        return o;
    }

    /** Ein nicht leerer Ordner - an seiner Stelle scheitert jedes Schreiben, auf jedem System. */
    private static Path sperre(Path ort) throws Exception {
        Files.writeString(Files.createDirectories(ort).resolve("drin.txt"), "x");
        return ort;
    }

    private static void weg(Path sperre) throws Exception {
        Files.delete(sperre.resolve("drin.txt"));
        Files.delete(sperre);
    }

    private static List<String> mitHinweis(String... zeilen) {
        List<String> liste = new ArrayList<>(List.of(zeilen));
        liste.add(Vorgabeabgleich.HINWEIS);
        return liste;
    }

    private static YamlConfiguration ablage(Path o) throws Exception {
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(Files.readString(o.resolve(Vorgabeabgleich.DATEI_STAND),
                StandardCharsets.UTF_8));
        return y;
    }

    @Test
    @DisplayName("F29-1 Saeen-Schreiben scheitert: config-vorlage.yml bleibt md5-gleich, der"
            + " zweite Start (Schreiben geht) meldet die Aenderung")
    void saeenGescheitert(@TempDir Path wurzel) throws Exception {
        Path o = ordner(wurzel, "saat");
        Path vorlage = o.resolve(Vorgabeabgleich.DATEI_CONFIG_VORLAGE);
        String vorlageVorher = md5(vorlage);
        Path sperre = sperre(o.resolve(Vorgabeabgleich.DATEI_STAND_NEU));
        List<String> klagen = Vorgabeabgleich.merkeAlteVorgaben(o, bytes(CONFIG_2),
                bytes(SPRACHE_2));
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).startsWith("Vorgabe geaendert: vorgabe-stand.yml liess sich"
                + " nicht schreiben - "), klagen.get(0));
        assertTrue(klagen.get(0).endsWith("." + SAAT_BLEIBT), klagen.get(0));
        assertEquals(vorlageVorher, md5(vorlage));
        assertFalse(Files.exists(o.resolve(Vorgabeabgleich.DATEI_STAND)));
        // Der Stand gilt fuer diesen Lauf trotzdem (F28).
        assertEquals(mitHinweis(ZEILE_WERT, ZEILE_SATZ), Vorgabeabgleich.geaenderteVorgaben(o));
        // Sprachliste schreibt die Sprachvorlage jeden Start neu - die Kante, die bleibt.
        Files.writeString(o.resolve(Sprachliste.VORLAGE), SPRACHE_2);
        weg(sperre);

        // Zweiter Start: gesaet aus der ALTEN config-vorlage.yml, die Zeile kommt.
        assertEquals(List.of(), Vorgabeabgleich.merkeAlteVorgaben(o, bytes(CONFIG_2),
                bytes(SPRACHE_2)));
        assertEquals(mitHinweis(ZEILE_WERT), Vorgabeabgleich.geaenderteVorgaben(o));
        assertEquals(CONFIG_1, ablage(o).getString("config"));
        assertArrayEquals(bytes(CONFIG_2), Files.readAllBytes(vorlage));
        assertFalse(Files.exists(o.resolve(Vorgabeabgleich.DATEI_STAND_NEU)));
    }

    @Test
    @DisplayName("F29-2 kaputte Ablage und kaputte alte Vorlage: Datei im Wortlaut, Verweis auf"
            + " /freimarken vorgaben ok, config-vorlage.yml bleibt; danach ok - still")
    void kaputt(@TempDir Path wurzel) throws Exception {
        // Die Ablage ist kein YAML.
        Path o = ordner(wurzel, "ablage");
        Path vorlage = o.resolve(Vorgabeabgleich.DATEI_CONFIG_VORLAGE);
        String vorlageVorher = md5(vorlage);
        Files.writeString(o.resolve(Vorgabeabgleich.DATEI_STAND), "config: [\n");
        List<String> klagen = Vorgabeabgleich.merkeAlteVorgaben(o, bytes(CONFIG_2),
                bytes(SPRACHE_2));
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).startsWith("Vorgabe geaendert: vorgabe-stand.yml ist nicht"
                + " lesbar - InvalidConfigurationException: "), klagen.get(0));
        assertTrue(klagen.get(0).endsWith(OK_WEG + SAAT_BLEIBT), klagen.get(0));
        assertEquals(List.of(), Vorgabeabgleich.geaenderteVorgaben(o));
        assertEquals(vorlageVorher, md5(vorlage));
        // ok schreibt die Ablage neu - danach still, und der naechste Start schreibt die
        // Vorlage wieder. [F30] Die Ablage stand nicht: die Zeile traegt den Zusatz.
        assertEquals(List.of("Vorgaben bestaetigt: 0 Zeile(n) \"Vorgabe geaendert\" erledigt,"
                + " 0 stille(r) Unterschied(e) mitbestaetigt - vorgabe-stand.yml traegt jetzt"
                + " die Vorgaben dieser Jar. Die Ablage stand vorher nicht - sie steht jetzt."),
                Vorgabeabgleich.bestaetige(o, bytes(CONFIG_2), bytes(SPRACHE_2)));
        assertEquals(CONFIG_2, ablage(o).getString("config"));
        assertEquals(List.of(), Vorgabeabgleich.merkeAlteVorgaben(o, bytes(CONFIG_2),
                bytes(SPRACHE_2)));
        assertEquals(List.of(), Vorgabeabgleich.geaenderteVorgaben(o));
        assertArrayEquals(bytes(CONFIG_2), Files.readAllBytes(vorlage));

        // Die Ablage ist YAML, aber ihr config-Text nicht.
        Path innen = ordner(wurzel, "innen");
        YamlConfiguration falsch = new YamlConfiguration();
        falsch.set("config", "a: [");
        falsch.set("sprache", SPRACHE_1);
        Files.writeString(innen.resolve(Vorgabeabgleich.DATEI_STAND), falsch.saveToString());
        String innenVorher = md5(innen.resolve(Vorgabeabgleich.DATEI_CONFIG_VORLAGE));
        klagen = Vorgabeabgleich.merkeAlteVorgaben(innen, bytes(CONFIG_2), bytes(SPRACHE_2));
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).startsWith("Vorgabe geaendert: vorgabe-stand.yml ist nicht"
                + " lesbar - InvalidConfigurationException: "), klagen.get(0));
        assertTrue(klagen.get(0).endsWith(OK_WEG + SAAT_BLEIBT), klagen.get(0));
        assertEquals(innenVorher, md5(innen.resolve(Vorgabeabgleich.DATEI_CONFIG_VORLAGE)));

        // Nur ein Teil in der Ablage, und der ist kaputt: geprueft, BEVOR gesaet wird - die
        // Ablage bleibt Byte fuer Byte.
        Path teil = ordner(wurzel, "teil");
        YamlConfiguration halb = new YamlConfiguration();
        halb.set("config", "a: [");
        Files.writeString(teil.resolve(Vorgabeabgleich.DATEI_STAND), halb.saveToString());
        String teilVorher = md5(teil.resolve(Vorgabeabgleich.DATEI_STAND));
        klagen = Vorgabeabgleich.merkeAlteVorgaben(teil, bytes(CONFIG_2), bytes(SPRACHE_2));
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).startsWith("Vorgabe geaendert: vorgabe-stand.yml ist nicht"
                + " lesbar - InvalidConfigurationException: "), klagen.get(0));
        assertEquals(teilVorher, md5(teil.resolve(Vorgabeabgleich.DATEI_STAND)));

        // Die alte Sprachvorlage ist kaputt, die Ablage fehlt: ihr Name steht in der Zeile.
        Path sprache = ordner(wurzel, "sprache");
        Files.writeString(sprache.resolve(Sprachliste.VORLAGE), "s: [\n");
        String spracheVorher = md5(sprache.resolve(Vorgabeabgleich.DATEI_CONFIG_VORLAGE));
        klagen = Vorgabeabgleich.merkeAlteVorgaben(sprache, bytes(CONFIG_2), bytes(SPRACHE_2));
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).startsWith("Vorgabe geaendert: " + Sprachliste.VORLAGE
                + " ist nicht lesbar - InvalidConfigurationException: "), klagen.get(0));
        assertTrue(klagen.get(0).endsWith(OK_WEG + SAAT_BLEIBT), klagen.get(0));
        assertEquals(spracheVorher, md5(sprache.resolve(Vorgabeabgleich.DATEI_CONFIG_VORLAGE)));
        assertFalse(Files.exists(sprache.resolve(Vorgabeabgleich.DATEI_STAND)));
    }

    @Test
    @DisplayName("F29-3 Schreibfehler beim ok: eine Zeile, Ablage md5-gleich, keine .neu liegen"
            + " gelassen - an der Zwischendatei und am Ziel")
    void schreibfehlerBeimOk(@TempDir Path wurzel) throws Exception {
        Path o = ordner(wurzel, "ok");
        assertEquals(List.of(), Vorgabeabgleich.merkeAlteVorgaben(o, bytes(CONFIG_2),
                bytes(SPRACHE_2)));
        Path stand = o.resolve(Vorgabeabgleich.DATEI_STAND);
        String standVorher = md5(stand);
        // Die Zwischendatei laesst sich nicht schreiben.
        Path sperre = sperre(o.resolve(Vorgabeabgleich.DATEI_STAND_NEU));
        List<String> wurf = Vorgabeabgleich.bestaetige(o, bytes(CONFIG_2), bytes(SPRACHE_2));
        assertEquals(1, wurf.size(), wurf.toString());
        assertTrue(wurf.get(0).startsWith("Vorgabe geaendert: vorgabe-stand.yml liess sich"
                + " nicht schreiben - "), wurf.get(0));
        assertTrue(wurf.get(0).endsWith(" Nichts bestaetigt - die Zeilen bleiben."),
                wurf.get(0));
        assertEquals(standVorher, md5(stand));
        assertEquals(mitHinweis(ZEILE_WERT, ZEILE_SATZ), Vorgabeabgleich.geaenderteVorgaben(o));
        weg(sperre);

        // Das Ziel laesst sich nicht ersetzen (ein Ordner): die .neu wurde geschrieben und
        // ist danach wieder weg; der Ordner bleibt, wie er war.
        Path ziel = ordner(wurzel, "ziel");
        Path zielSperre = sperre(ziel.resolve(Vorgabeabgleich.DATEI_STAND));
        String drinVorher = md5(zielSperre.resolve("drin.txt"));
        wurf = Vorgabeabgleich.bestaetige(ziel, bytes(CONFIG_2), bytes(SPRACHE_2));
        assertEquals(1, wurf.size(), wurf.toString());
        assertTrue(wurf.get(0).startsWith("Vorgabe geaendert: vorgabe-stand.yml liess sich"
                + " nicht schreiben - "), wurf.get(0));
        assertTrue(wurf.get(0).endsWith(" Nichts bestaetigt - die Zeilen bleiben."),
                wurf.get(0));
        assertFalse(Files.exists(ziel.resolve(Vorgabeabgleich.DATEI_STAND_NEU)));
        assertEquals(drinVorher, md5(zielSperre.resolve("drin.txt")));
        assertTrue(Files.isDirectory(zielSperre));

        // Und es geht: danach liegt nur die Ablage, keine .neu.
        assertEquals(1, Vorgabeabgleich.bestaetige(o, bytes(CONFIG_2), bytes(SPRACHE_2))
                .size());
        assertEquals(CONFIG_2, ablage(o).getString("config"));
        assertFalse(Files.exists(o.resolve(Vorgabeabgleich.DATEI_STAND_NEU)));
    }

    @Test
    @DisplayName("F29-4 Quelltext: EIN Schreiber der Ablage, er zieht die Zwischendatei hinter"
            + " dem Schreiben an ihren Platz; EINE Stelle haelt config-vorlage.yml zurueck")
    void quelltextTafel() {
        Path quellen = Quellen.ordner();
        assertNotNull(quellen, "Quellordner nicht gefunden");
        String abgleich = Quellen.text(quellen.resolve("Vorgabeabgleich.java"));
        String schreiber = rumpf(abgleich, "private static Optional<String> schreibeStand(");
        // Die Zwischendatei kennt nur ihre Deklaration und der Schreiber.
        assertEquals(2, Quellen.zaehle(abgleich, "DATEI_STAND_NEU"));
        assertEquals(1, Quellen.zaehle(schreiber, "ordner.resolve(DATEI_STAND_NEU)"));
        assertEquals(1, Quellen.zaehle(abgleich, "Files.write(neu, inhalt,"));
        assertEquals(2, Quellen.zaehle(abgleich, "Files.move("));
        assertEquals(2, Quellen.zaehle(schreiber, "Files.move(neu, ziel,"));
        int schreiben = schreiber.indexOf("Files.write(neu, inhalt,");
        int atomar = schreiber.indexOf("StandardCopyOption.ATOMIC_MOVE");
        int rueckfall = schreiber.indexOf("catch (AtomicMoveNotSupportedException");
        assertTrue(schreiben >= 0 && schreiben < atomar && atomar < rueckfall, schreiber);
        // Die Ablage wird nie direkt geschrieben: ziel ist nur Ziel des Ziehens.
        assertEquals(0, Quellen.zaehle(abgleich, "Files.write(ziel"));
        assertEquals(0, Quellen.zaehle(abgleich, "Files.write(ordner.resolve(DATEI_STAND)"));

        // EINE Stelle in merkeAlteVorgaben haelt die Saat zurueck - vor ihrem Schreiben.
        String merke = rumpf(abgleich, "static List<String> merkeAlteVorgaben(Path ordner");
        assertEquals(1, Quellen.zaehle(merke, "if (!ablageSteht)"));
        assertEquals(1, Quellen.zaehle(merke, "ablageSteht = klagen.isEmpty();"));
        // [F30] Die Startzeilen werden dort auch gemerkt: ein Aufruf, dann zurueckgegeben.
        assertEquals(1, Quellen.zaehle(merke, "= saatBleibt(klagen);"));
        assertEquals(1, Quellen.zaehle(merke, "return start;"));
        assertEquals(2, Quellen.zaehle(abgleich, "saatBleibt("));
        assertTrue(merke.indexOf("if (!ablageSteht)")
                < merke.indexOf("Files.write(ordner.resolve(DATEI_CONFIG_VORLAGE)"), merke);
    }

    @Test
    @DisplayName("F29-5 ok zaehlt getrennt: eine gezeigte Zeile, ein stiller Unterschied"
            + " (Bauseite)")
    void zaehlungGetrennt(@TempDir Path wurzel) throws Exception {
        Path o = ordner(wurzel, "zaehlen");
        // Ablage aus der Jar 1 (frisch, ohne Vorlagen).
        Files.delete(o.resolve(Vorgabeabgleich.DATEI_CONFIG_VORLAGE));
        Files.delete(o.resolve(Sprachliste.VORLAGE));
        assertEquals(List.of(), Vorgabeabgleich.merkeAlteVorgaben(o, bytes(CONFIG_1),
                bytes(SPRACHE_1)));
        // Update: a.wert (gezeigt) und schmied.theke (Bauseite, still).
        assertEquals(List.of(), Vorgabeabgleich.merkeAlteVorgaben(o, bytes(CONFIG_2),
                bytes(SPRACHE_1)));
        assertEquals(mitHinweis(ZEILE_WERT), Vorgabeabgleich.geaenderteVorgaben(o));
        assertEquals(List.of("Vorgaben bestaetigt: 1 Zeile(n) \"Vorgabe geaendert\" erledigt,"
                + " 1 stille(r) Unterschied(e) mitbestaetigt - vorgabe-stand.yml traegt jetzt"
                + " die Vorgaben dieser Jar."),
                Vorgabeabgleich.bestaetige(o, bytes(CONFIG_2), bytes(SPRACHE_1)));
        // Ein zweites ok im selben Lauf: nichts mehr offen, nichts mehr still.
        assertEquals(List.of("Vorgaben bestaetigt: 0 Zeile(n) \"Vorgabe geaendert\" erledigt,"
                + " 0 stille(r) Unterschied(e) mitbestaetigt - vorgabe-stand.yml traegt jetzt"
                + " die Vorgaben dieser Jar."),
                Vorgabeabgleich.bestaetige(o, bytes(CONFIG_2), bytes(SPRACHE_1)));
    }

    @Test
    @DisplayName("F29-6 die Ernte sieht aushang-Leser: Jagdliste.aushang(getConfig(),"
            + " Klasse.PFAD_...) und mit Zeichenkette ueber einen Umbruch")
    void ernteSiehtAushang() throws Exception {
        String attrappe = String.join("\n",
                "class Attrappe {",
                "    void richte() {",
                "        ort = Jagdliste.aushang(getConfig(), Schmiedeliste.PFAD_TAFEL, klagen);",
                "        tafel = Jagdliste.aushang(",
                "                getConfig(), \"auftraege.tafel\", klagen);",
                "    }",
                "}",
                "");
        List<String> falsch = new ArrayList<>();
        Map<String, String> ernte = BahnF11Test.helferleser("Attrappe.java", attrappe,
                BahnF11Test.lesehelfer(), falsch);
        assertEquals(List.of(), falsch);
        assertEquals(Map.of(Schmiedeliste.PFAD_TAFEL, "Attrappe.java:3",
                "auftraege.tafel", "Attrappe.java:4"), ernte);
    }

    /** Der Rumpf einer Methode ab ihrer Deklaration bis zur schliessenden Klammer. */
    private static String rumpf(String text, String deklaration) {
        int anfang = text.indexOf(deklaration);
        assertTrue(anfang >= 0, deklaration);
        return text.substring(anfang, text.indexOf("\n    }\n", anfang));
    }
}
