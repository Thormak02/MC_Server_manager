package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Bahn F30 [10.12.2026, Pruefer 27]: {@code /freimarken vorgaben} sagt, wenn die Ablage
 * vorgabe-stand.yml beim Start nicht stand (kaputt oder nicht geschrieben). Vorher hiess es
 * dort "keine offene Zeile", und wer daraufhin ok tippte, bestaetigte blind.
 */
@DisplayName("Bahn F30: /freimarken vorgaben sagt, wenn die Ablage nicht steht")
class BahnF30Test {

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

    /** Die Kopfzeile im Wortlaut - nicht aus der gepruefen Klasse geholt. */
    private static final String KOPF = "Vorgaben: Die Ablage vorgabe-stand.yml ist nicht"
            + " lesbar oder nicht geschrieben - welche Vorgaben sich geaendert haben, ist"
            + " unbekannt. /freimarken vorgaben ok schreibt sie neu und bestaetigt die"
            + " Vorgaben dieser Jar. Beim Start hiess es:";

    private static final String KEINE = "Vorgaben: keine offene Zeile \"Vorgabe geaendert\".";

    private static final String OK_LEER = "Vorgaben bestaetigt: 0 Zeile(n) \"Vorgabe"
            + " geaendert\" erledigt, 0 stille(r) Unterschied(e) mitbestaetigt -"
            + " vorgabe-stand.yml traegt jetzt die Vorgaben dieser Jar.";

    private static final String ZUSATZ = " Die Ablage stand vorher nicht - sie steht jetzt.";

    private static final String SAAT_BLEIBT =
            " config-vorlage.yml bleibt, bis die Ablage steht.";

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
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

    @Test
    @DisplayName("F30-1 kaputte Ablage: zeige nennt sie samt Startklage; ein gescheitertes ok"
            + " aendert nichts; das gelungene traegt den Zusatz, danach keine offene Zeile")
    void kaputteAblage(@TempDir Path wurzel) throws Exception {
        Path o = ordner(wurzel, "kaputt");
        Files.writeString(o.resolve(Vorgabeabgleich.DATEI_STAND), "config: [\n");
        List<String> klagen = Vorgabeabgleich.merkeAlteVorgaben(o, bytes(CONFIG_2),
                bytes(SPRACHE_2));
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).startsWith("Vorgabe geaendert: vorgabe-stand.yml ist nicht"
                + " lesbar - InvalidConfigurationException: "), klagen.get(0));
        assertTrue(klagen.get(0).endsWith(SAAT_BLEIBT), klagen.get(0));
        // Offene Zeilen gibt es keine - das war vorher "keine offene Zeile".
        assertEquals(List.of(), Vorgabeabgleich.geaenderteVorgaben(o));
        List<String> gezeigt = Vorgabeabgleich.zeige(o);
        assertEquals(List.of(KOPF, klagen.get(0)), gezeigt);
        assertFalse(String.join("\n", gezeigt).contains("keine offene Zeile"), gezeigt.toString());

        // Das ok scheitert (Zwischendatei gesperrt): Merkmal bleibt, kein Zusatz.
        Path sperre = sperre(o.resolve(Vorgabeabgleich.DATEI_STAND_NEU));
        List<String> wurf = Vorgabeabgleich.bestaetige(o, bytes(CONFIG_2), bytes(SPRACHE_2));
        assertEquals(1, wurf.size(), wurf.toString());
        assertTrue(wurf.get(0).endsWith(" Nichts bestaetigt - die Zeilen bleiben."),
                wurf.get(0));
        assertEquals(List.of(KOPF, klagen.get(0)), Vorgabeabgleich.zeige(o));
        weg(sperre);

        // Das ok gelingt: EINE Zeile mit Zusatz, danach still.
        assertEquals(List.of(OK_LEER + ZUSATZ),
                Vorgabeabgleich.bestaetige(o, bytes(CONFIG_2), bytes(SPRACHE_2)));
        assertEquals(List.of(KEINE), Vorgabeabgleich.zeige(o));
        // Ein zweites ok im selben Lauf: kein Zusatz mehr.
        assertEquals(List.of(OK_LEER),
                Vorgabeabgleich.bestaetige(o, bytes(CONFIG_2), bytes(SPRACHE_2)));
    }

    @Test
    @DisplayName("F30-2 Saeen-Schreiben scheitert: zeige nennt die Schreibklage; der naechste"
            + " Start mit gesunder Ablage nimmt das Merkmal weg")
    void saeenGescheitert(@TempDir Path wurzel) throws Exception {
        Path o = ordner(wurzel, "saat");
        Path sperre = sperre(o.resolve(Vorgabeabgleich.DATEI_STAND_NEU));
        // Jar gleich der alten Vorlage: KEINE offene Zeile - zeigen kann nur das Merkmal.
        List<String> klagen = Vorgabeabgleich.merkeAlteVorgaben(o, bytes(CONFIG_1),
                bytes(SPRACHE_1));
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).startsWith("Vorgabe geaendert: vorgabe-stand.yml liess sich"
                + " nicht schreiben - "), klagen.get(0));
        assertEquals(List.of(), Vorgabeabgleich.geaenderteVorgaben(o));
        assertEquals(List.of(KOPF, klagen.get(0)), Vorgabeabgleich.zeige(o));
        weg(sperre);

        // Zweiter Start, Sperre weg: die Ablage wird gesaet und steht - Merkmal weg.
        assertEquals(List.of(), Vorgabeabgleich.merkeAlteVorgaben(o, bytes(CONFIG_1),
                bytes(SPRACHE_1)));
        assertTrue(Files.isRegularFile(o.resolve(Vorgabeabgleich.DATEI_STAND)));
        assertEquals(List.of(KEINE), Vorgabeabgleich.zeige(o));

        // Dritter Start mit Update: die offene Zeile wie bisher, und ok ohne Zusatz.
        assertEquals(List.of(), Vorgabeabgleich.merkeAlteVorgaben(o, bytes(CONFIG_2),
                bytes(SPRACHE_1)));
        assertEquals(mitHinweis(ZEILE_WERT), Vorgabeabgleich.zeige(o));
        assertEquals(List.of("Vorgaben bestaetigt: 1 Zeile(n) \"Vorgabe geaendert\" erledigt,"
                + " 1 stille(r) Unterschied(e) mitbestaetigt - vorgabe-stand.yml traegt jetzt"
                + " die Vorgaben dieser Jar."),
                Vorgabeabgleich.bestaetige(o, bytes(CONFIG_2), bytes(SPRACHE_1)));
    }

    @Test
    @DisplayName("F30-3 gesunde Ablage mit geaendertem Wert: zeige = die Zeilen und HINWEIS,"
            + " kein Kopf; ok ohne Zusatz")
    void gesund(@TempDir Path wurzel) throws Exception {
        Path o = ordner(wurzel, "gesund");
        assertEquals(List.of(), Vorgabeabgleich.merkeAlteVorgaben(o, bytes(CONFIG_1),
                bytes(SPRACHE_1)));
        assertEquals(List.of(), Vorgabeabgleich.merkeAlteVorgaben(o, bytes(CONFIG_2),
                bytes(SPRACHE_1)));
        List<String> gezeigt = Vorgabeabgleich.zeige(o);
        assertEquals(mitHinweis(ZEILE_WERT), gezeigt);
        assertFalse(gezeigt.contains(KOPF), gezeigt.toString());
        assertEquals(List.of("Vorgaben bestaetigt: 1 Zeile(n) \"Vorgabe geaendert\" erledigt,"
                + " 1 stille(r) Unterschied(e) mitbestaetigt - vorgabe-stand.yml traegt jetzt"
                + " die Vorgaben dieser Jar."),
                Vorgabeabgleich.bestaetige(o, bytes(CONFIG_2), bytes(SPRACHE_1)));
        assertEquals(List.of(KEINE), Vorgabeabgleich.zeige(o));
    }

    @Test
    @DisplayName("F30-4 Quelltext: Merkmal EINMAL gesetzt (Entscheidungsstelle), entfernt nur"
            + " dort und im ok; zeigezweig ruft zeige; \"keine offene Zeile\" genau einmal")
    void quelltextTafel() {
        Path quellen = Quellen.ordner();
        assertNotNull(quellen, "Quellordner nicht gefunden");
        String abgleich = Quellen.text(quellen.resolve("Vorgabeabgleich.java"));
        String merke = rumpf(abgleich, "static List<String> merkeAlteVorgaben(Path ordner");
        String ok = rumpf(abgleich, "static List<String> bestaetige(");
        String zweig = rumpf(abgleich, "static BundBefehle.Betreiberzweig zeigezweig(");
        String zeige = rumpf(abgleich, "static List<String> zeige(");

        // Gesetzt genau einmal, in merkeAlteVorgaben, im Zweig "Ablage steht nicht".
        assertEquals(1, Quellen.zaehle(abgleich, "ABLAGE_KLAGEN.put("));
        assertEquals(1, Quellen.zaehle(merke, "ABLAGE_KLAGEN.put("));
        int riegel = merke.indexOf("if (!ablageSteht)");
        int setzen = merke.indexOf("ABLAGE_KLAGEN.put(");
        int entfernen = merke.indexOf("ABLAGE_KLAGEN.remove(");
        assertTrue(riegel >= 0 && riegel < setzen && setzen < entfernen
                && entfernen < merke.indexOf("Files.write(ordner.resolve(DATEI_CONFIG_VORLAGE)"),
                merke);
        // Entfernt nur dort und im gelungenen ok (hinter dem Schreiben der Ablage).
        assertEquals(2, Quellen.zaehle(abgleich, "ABLAGE_KLAGEN.remove("));
        assertEquals(1, Quellen.zaehle(merke, "ABLAGE_KLAGEN.remove("));
        assertEquals(1, Quellen.zaehle(ok, "ABLAGE_KLAGEN.remove("));
        assertTrue(ok.indexOf("schreibeStand(") < ok.indexOf("ABLAGE_KLAGEN.remove("), ok);
        // Gelesen nur in zeige.
        assertEquals(1, Quellen.zaehle(zeige, "ABLAGE_KLAGEN.get("));
        assertEquals(5, Quellen.zaehle(abgleich, "ABLAGE_KLAGEN"));

        // Der Zeigezweig fragt nur zeige; der Satz "keine offene Zeile" steht einmal, in zeige.
        assertEquals(1, Quellen.zaehle(zweig, "zeige("), zweig);
        assertEquals(0, Quellen.zaehle(zweig, "geaenderteVorgaben("), zweig);
        assertEquals(1, Quellen.zaehle(abgleich, "keine offene Zeile"));
        assertEquals(1, Quellen.zaehle(zeige, "keine offene Zeile"));

        // Die neuen Teile stehen hinter dem F29-Abschnitt am Dateiende.
        int f29 = abgleich.indexOf("private static List<String> saatBleibt(");
        assertTrue(f29 >= 0, "saatBleibt fehlt");
        assertTrue(abgleich.indexOf("Map<Path, List<String>> ABLAGE_KLAGEN") > f29);
        assertTrue(abgleich.indexOf("static List<String> zeige(") > f29);
        assertTrue(abgleich.indexOf("static final String ABLAGE_STEHT_NICHT") > f29);
        assertTrue(abgleich.indexOf("static final String STAND_JETZT") > f29);
    }

    /** Der Rumpf einer Methode ab ihrer Deklaration bis zur schliessenden Klammer. */
    private static String rumpf(String text, String deklaration) {
        int anfang = text.indexOf(deklaration);
        assertTrue(anfang >= 0, deklaration);
        return text.substring(anfang, text.indexOf("\n    }\n", anfang));
    }
}
