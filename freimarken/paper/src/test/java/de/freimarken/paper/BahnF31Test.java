package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Bahn F31 [10.12.2026, Pruefer 29]: sprache-vorlage.yml wird nur ueberschrieben, wenn die
 * Ablage vorgabe-stand.yml steht - sie ist die Saat der Ablage.
 */
@DisplayName("Bahn F31: die Saat der Ablage bleibt, bis die Ablage steht")
class BahnF31Test {

    private static final String CONFIG_1 = "a:\n  wert: 1\n";
    private static final String CONFIG_2 = "a:\n  wert: 2\n";
    private static final String SPRACHE_1 = "s:\n  satz: \"alter Satz\"\n";
    private static final String SPRACHE_2 = "s:\n  satz: \"neuer Satz\"\n";

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static Path ordner(Path wurzel, String name) throws Exception {
        Path o = Files.createDirectories(wurzel.resolve(name));
        Files.writeString(o.resolve("config.yml"), CONFIG_1);
        Files.writeString(o.resolve(Sprachliste.DATEI), "s:\n  satz: \"mein Satz\"\n");
        Files.writeString(o.resolve(Vorgabeabgleich.DATEI_CONFIG_VORLAGE), CONFIG_1);
        Files.writeString(o.resolve(Sprachliste.VORLAGE), SPRACHE_1);
        return o;
    }

    /** Ein nicht leerer Ordner - an seiner Stelle scheitert jedes Schreiben. */
    private static Path sperre(Path ort) throws Exception {
        Files.writeString(Files.createDirectories(ort).resolve("drin.txt"), "x");
        return ort;
    }

    private static void weg(Path sperre) throws Exception {
        Files.delete(sperre.resolve("drin.txt"));
        Files.delete(sperre);
    }

    @Test
    @DisplayName("F31-1 Saeen gescheitert: ablageSteht ist falsch, die alte Vorlage bleibt die"
            + " Saat, und der naechste Start meldet das Update; mit der ueberschriebenen"
            + " Vorlage (der alte Weg) ginge es verloren")
    void saatBleibt(@TempDir Path wurzel) throws Exception {
        Path o = ordner(wurzel, "saat");
        Path sperre = sperre(o.resolve(Vorgabeabgleich.DATEI_STAND_NEU));
        List<String> klagen = Vorgabeabgleich.merkeAlteVorgaben(o, bytes(CONFIG_2),
                bytes(SPRACHE_2));
        assertEquals(1, klagen.size(), klagen.toString());
        assertFalse(Vorgabeabgleich.ablageSteht(o));
        weg(sperre);

        // Der alte Weg: schreibeVorlage ueberschriebe jetzt die Saat. Auf einer KOPIE des
        // Ordners gezeigt - der Start danach saet aus der neuen Vorlage: keine offene Zeile.
        Path kopie = ordner(wurzel, "kopie");
        Files.writeString(kopie.resolve(Sprachliste.VORLAGE), SPRACHE_2);
        assertEquals(List.of(), Vorgabeabgleich.merkeAlteVorgaben(kopie, bytes(CONFIG_2),
                bytes(SPRACHE_2)));
        assertFalse(String.join("\n", Vorgabeabgleich.geaenderteVorgaben(kopie))
                .contains("neuer Satz"), "der Satz ginge verloren");

        // Der neue Weg: die Vorlage blieb liegen (und config-vorlage.yml auch). Der zweite
        // Start - das Merkmal wird neu gebildet - saet aus ihr und meldet beide Aenderungen.
        assertEquals(SPRACHE_1, Files.readString(o.resolve(Sprachliste.VORLAGE)));
        assertEquals(CONFIG_1, Files.readString(o.resolve(
                Vorgabeabgleich.DATEI_CONFIG_VORLAGE)));
        assertEquals(List.of(), Vorgabeabgleich.merkeAlteVorgaben(o, bytes(CONFIG_2),
                bytes(SPRACHE_2)));
        assertTrue(Vorgabeabgleich.ablageSteht(o));
        String gezeigt = String.join("\n", Vorgabeabgleich.zeige(o));
        assertTrue(gezeigt.contains("a.wert 1 -> 2"), gezeigt);
        assertTrue(gezeigt.contains("neuer Satz"), gezeigt);
    }

    @Test
    @DisplayName("F31-2 das Merkmal wird bei jedem Start aus der Ablage neu gebildet: kaputt"
            + " bleibt kaputt, gesund wird gesund; ein unbekannter Ordner gilt als stehend")
    void merkmalNachNeustart(@TempDir Path wurzel) throws Exception {
        assertTrue(Vorgabeabgleich.ablageSteht(wurzel.resolve("nie-gefragt")));
        Path o = ordner(wurzel, "kaputt");
        Files.writeString(o.resolve(Vorgabeabgleich.DATEI_STAND), "config: [\n");
        for (int start = 0; start < 2; start++) {
            Vorgabeabgleich.merkeAlteVorgaben(o, bytes(CONFIG_2), bytes(SPRACHE_2));
            assertFalse(Vorgabeabgleich.ablageSteht(o), "Start " + start);
            assertEquals(2, Vorgabeabgleich.zeige(o).size(), "Kopf und Klage, Start " + start);
        }
        Files.delete(o.resolve(Vorgabeabgleich.DATEI_STAND));
        Vorgabeabgleich.merkeAlteVorgaben(o, bytes(CONFIG_2), bytes(SPRACHE_2));
        assertTrue(Vorgabeabgleich.ablageSteht(o));
    }

    @Test
    @DisplayName("F31-4 Quelltext: schreibeVorlage fragt ablageSteht vor dem Schreiben; das"
            + " Plugin ruft sie weiter genau einmal")
    void quelltextTafel() {
        Path quellen = Quellen.ordner();
        assertNotNull(quellen, "Quellordner nicht gefunden");
        String liste = Quellen.text(quellen.resolve("Sprachliste.java"));
        int anfang = liste.indexOf("static void schreibeVorlage(");
        assertTrue(anfang >= 0);
        String rumpf = liste.substring(anfang, liste.indexOf("\n    }\n", anfang));
        assertEquals(1, Quellen.zaehle(rumpf, "Vorgabeabgleich.ablageSteht("), rumpf);
        assertEquals(1, Quellen.zaehle(rumpf, "plugin.saveResource(VORLAGE, true);"), rumpf);
        assertTrue(rumpf.indexOf("ablageSteht(") < rumpf.indexOf("saveResource("), rumpf);
        assertEquals(1, Quellen.zaehle(liste, "saveResource(VORLAGE, true)"));
    }
}
