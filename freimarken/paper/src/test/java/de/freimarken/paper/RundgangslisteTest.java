package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Leser der Rundgangsstationen - gegen getippte Dateien.
 *
 * <p>Dieselbe Bauart wie {@code LadenlisteTest}: Die Datei wird hier getippt, und zwar
 * so, wie ein Betreiber sie tippt - mit Tippfehlern. Was dabei herauskommen MUSS, ist
 * nicht nur ein Verzeichnis, sondern eine KLAGE, die den Schluessel nennt.
 *
 * <p>Die wichtigste Probe ist die erste: <b>Eine leere Liste ist der ausgelieferte
 * Zustand und keine Klage.</b> Ein Server, dessen Altfurt noch nicht steht, ist nicht
 * kaputt - und wer ihn startet, soll keine rote Zeile lesen, sondern einen Hinweis.
 */
@DisplayName("Die Rundgangsliste")
class RundgangslisteTest {

    /** Altfurt mit einer Kante, die alles aufnimmt, was diese Proben tippen. */
    private static final Map<String, Integer> KANTEN = Map.of("altfurt", 800);

    private static YamlConfiguration datei(String... zeilen) {
        var inhalt = new StringBuilder();
        for (String zeile : zeilen) {
            inhalt.append(zeile).append('\n');
        }
        var gelesen = new YamlConfiguration();
        try {
            gelesen.loadFromString(inhalt.toString());
        } catch (org.bukkit.configuration.InvalidConfigurationException kaputt) {
            throw new IllegalStateException("Die Probe tippt kein gueltiges YAML",
                    kaputt);
        }
        return gelesen;
    }

    @Test
    @DisplayName("1 - eine leere Liste ist der ausgelieferte Zustand und KEINE Klage")
    void leereListeIstKeineKlage() {
        var ergebnis = Rundgangsliste.ausKonfiguration(datei(
                "rundgang:",
                "  welt: altfurt",
                "  stationen: {}"), KANTEN);

        assertEquals(List.of(), ergebnis.klagen(),
                "ein Server ohne gebautes Altfurt ist nicht kaputt");
        assertTrue(ergebnis.verzeichnis().leer());
        assertEquals(1, ergebnis.bericht().size(), ergebnis.bericht().toString());
        assertTrue(ergebnis.bericht().get(0).contains("Kein Rundgang"),
                ergebnis.bericht().get(0));
    }

    @Test
    @DisplayName("2 - zwei Stationen stehen in der Reihenfolge der Datei")
    void zweiStationenInDerReihenfolge() {
        var ergebnis = Rundgangsliste.ausKonfiguration(datei(
                "rundgang:",
                "  welt: altfurt",
                "  stationen:",
                "    stadttor:",
                "      von: [40, -60, 0]",
                "      bis: [42, -58, 2]",
                "    buergeramt:",
                "      von: [10, -60, 10]",
                "      bis: [20, -55, 20]"), KANTEN);

        assertEquals(List.of(), ergebnis.klagen());
        // DIE REIHENFOLGE IST DER WEG - und hier beginnt er am Ausgang. Das ist erlaubt,
        // und genau darum nennt die Berichtzeile sie.
        assertEquals(List.of("stadttor", "buergeramt"), ergebnis.verzeichnis().namen());
        assertEquals("altfurt", ergebnis.welt());
        assertTrue(ergebnis.bericht().get(0).contains("stadttor, buergeramt"),
                ergebnis.bericht().get(0));
    }

    @Test
    @DisplayName("3 - eine fehlende Ecke laesst die Station GANZ wegfallen")
    void fehlendeEckeLaesstSieWegfallen() {
        var ergebnis = Rundgangsliste.ausKonfiguration(datei(
                "rundgang:",
                "  welt: altfurt",
                "  stationen:",
                "    halb:",
                "      von: [10, -60, 10]",
                "    ganz:",
                "      von: [30, -60, 10]",
                "      bis: [32, -58, 12]"), KANTEN);

        assertEquals(List.of("ganz"), ergebnis.verzeichnis().namen(),
                "die halbe Station faellt weg, die ganze gilt weiter");
        assertEquals(1, ergebnis.klagen().size(), ergebnis.klagen().toString());
        assertTrue(ergebnis.klagen().get(0).contains("rundgang.stationen.halb.bis"),
                ergebnis.klagen().get(0));
    }

    @Test
    @DisplayName("4 - eine Kommazahl in einer Ecke ist eine Klage")
    void kommazahlIstEineKlage() {
        // YAML macht aus 1.000 eine 1.0 - gemeint waren 1000. Dieselbe Falle wie bei den
        // Ladeneinheiten, und darum dieselbe Pruefung am TYP.
        var ergebnis = Rundgangsliste.ausKonfiguration(datei(
                "rundgang:",
                "  welt: altfurt",
                "  stationen:",
                "    schief:",
                "      von: [10.5, -60, 10]",
                "      bis: [20, -55, 20]"), KANTEN);

        assertTrue(ergebnis.verzeichnis().leer());
        assertTrue(ergebnis.klagen().get(0).contains("keine ganze Zahl"),
                ergebnis.klagen().get(0));
    }

    @Test
    @DisplayName("5 - zwei Stationen mit gemeinsamen Bloecken werden BEIDE verworfen")
    void ueberschneidungVerwirftBeide() {
        // Welche zaehlt, entschiede sonst die Reihenfolge der Datei - und beide Eintraege
        // sehen fuer sich richtig aus. Ein Spieler bekaeme je nach Sortierung eine andere
        // Station gezaehlt.
        var ergebnis = Rundgangsliste.ausKonfiguration(datei(
                "rundgang:",
                "  welt: altfurt",
                "  stationen:",
                "    eine:",
                "      von: [10, -60, 10]",
                "      bis: [20, -55, 20]",
                "    andere:",
                "      von: [15, -60, 15]",
                "      bis: [25, -55, 25]",
                "    heil:",
                "      von: [40, -60, 40]",
                "      bis: [42, -58, 42]"), KANTEN);

        assertEquals(List.of("heil"), ergebnis.verzeichnis().namen());
        assertEquals(1, ergebnis.klagen().size(), ergebnis.klagen().toString());
        assertTrue(ergebnis.klagen().get(0).contains("BEIDE werden verworfen"),
                ergebnis.klagen().get(0));
    }

    @Test
    @DisplayName("6 - eine Station hinter der Weltgrenze wird verworfen")
    void hinterDerGrenzeWirdVerworfen() {
        var ergebnis = Rundgangsliste.ausKonfiguration(datei(
                "rundgang:",
                "  welt: altfurt",
                "  stationen:",
                "    weitDraussen:",
                "      von: [100000, -60, 100000]",
                "      bis: [100002, -58, 100002]"), KANTEN);

        assertTrue(ergebnis.verzeichnis().leer());
        assertTrue(ergebnis.klagen().get(0).contains("ausserhalb der Weltgrenze"),
                ergebnis.klagen().get(0));
    }

    @Test
    @DisplayName("7 - eine Welt, die nicht in welten: steht, laesst keine Station gelten")
    void unbekannteWeltLaesstKeineGelten() {
        var ergebnis = Rundgangsliste.ausKonfiguration(datei(
                "rundgang:",
                "  welt: gibtsnicht",
                "  stationen:",
                "    eine:",
                "      von: [10, -60, 10]",
                "      bis: [12, -58, 12]"), KANTEN);

        assertTrue(ergebnis.verzeichnis().leer());
        assertTrue(ergebnis.klagen().get(0).contains("steht nicht in welten"),
                ergebnis.klagen().get(0));
    }

    @Test
    @DisplayName("8 - ein unbrauchbarer Stationsname ist eine Klage")
    void unbrauchbarerNameIstEineKlage() {
        // Der Name ist der Schluessel in der Sprachdatei UND in der Ablage. Was an einer
        // der drei Stellen nicht wiederzuerkennen ist, ist ein Fehler, den niemand
        // findet.
        var ergebnis = Rundgangsliste.ausKonfiguration(datei(
                "rundgang:",
                "  welt: altfurt",
                "  stationen:",
                "    \"1stelle\":",
                "      von: [10, -60, 10]",
                "      bis: [12, -58, 12]"), KANTEN);

        assertTrue(ergebnis.verzeichnis().leer());
        assertTrue(ergebnis.klagen().get(0).contains("taugt nicht"),
                ergebnis.klagen().get(0));
    }

    @Test
    @DisplayName("9 - eine zu grosse Station ist eine Klage")
    void zuGrosseStationIstEineKlage() {
        // Eine Station ist ein Gebaeude, kein Stadtteil: Ein Bereich von der Groesse
        // Altfurts waere mit dem ersten Schritt gesehen.
        var ergebnis = Rundgangsliste.ausKonfiguration(datei(
                "rundgang:",
                "  welt: altfurt",
                "  stationen:",
                "    halbaltfurt:",
                "      von: [-200, -61, -200]",
                "      bis: [200, 50, 200]"), KANTEN);

        assertTrue(ergebnis.verzeichnis().leer());
        assertTrue(ergebnis.klagen().get(0).contains("Bloecke"),
                ergebnis.klagen().get(0));
    }

    @Test
    @DisplayName("10 - ohne Abschnitt gibt es kein Verzeichnis und keine Klage")
    void ohneAbschnittKeineKlage() {
        var ergebnis = Rundgangsliste.ausKonfiguration(datei("andere: 1"), KANTEN);

        assertEquals(List.of(), ergebnis.klagen());
        assertTrue(ergebnis.verzeichnis().leer());
        assertEquals("", ergebnis.welt(),
                "ohne Stationen braucht es keine Welt - und keine zweite Klage darueber");
        // Ohne Block gilt die Vorgabe der Fuehrung ganz - ohne Klage.
        assertEquals(Fuehrungswerte.VORGABE, ergebnis.fuehrung());
        assertEquals(java.util.Map.of(), ergebnis.wege());
    }

    /** Zwei Stationen und die Zeilen dahinter - fuer die Proben der Wege. */
    private static org.bukkit.configuration.file.YamlConfiguration mitWegen(
            String... wege) {
        List<String> zeilen = new java.util.ArrayList<>(List.of(
                "rundgang:",
                "  welt: altfurt",
                "  stationen:",
                "    buergeramt:",
                "      von: [10, -60, 10]",
                "      bis: [20, -55, 20]",
                "    muenzhaus:",
                "      von: [30, -60, 10]",
                "      bis: [40, -55, 20]"));
        zeilen.addAll(List.of(wege));
        return datei(zeilen.toArray(String[]::new));
    }

    @Test
    @DisplayName("11 - Wege werden je Station gelesen; eine Station ohne Weg ist erlaubt")
    void wegeJeStation() {
        var ergebnis = Rundgangsliste.ausKonfiguration(mitWegen(
                "  wege:",
                "    buergeramt: [[0, -60, 0], [2, -60, 1], [15, -60, 15]]"), KANTEN);

        assertEquals(List.of(), ergebnis.klagen());
        assertEquals(List.of(new de.freimarken.kern.Rundgangsweg.Punkt(0, -60, 0),
                        new de.freimarken.kern.Rundgangsweg.Punkt(2, -60, 1),
                        new de.freimarken.kern.Rundgangsweg.Punkt(15, -60, 15)),
                ergebnis.wege().get("buergeramt").punkte());
        assertEquals(null, ergebnis.wege().get("muenzhaus"),
                "ohne Eintrag kein Weg - die Fuehrung nimmt dann die Luftlinie");
        // DIE BERICHTZEILE nennt, wo die Spur durch Waende zeigt - ohne Nachzaehlen.
        String bericht = ergebnis.bericht().get(0);
        assertTrue(bericht.contains("Wege: 1 von 2 Stationen, 3 Punkte; in Luftlinie"
                + " gefuehrt: muenzhaus"), bericht);
        assertTrue(bericht.contains("Fuehrung: an, dust #c6a15b, alle 10 Ticks"), bericht);
    }

    @Test
    @DisplayName("12 - ein kaputter Punkt verwirft den GANZEN Weg, eine fremde Station wird"
            + " beklagt")
    void kaputterPunktVerwirftDenWeg() {
        var ergebnis = Rundgangsliste.ausKonfiguration(mitWegen(
                "  wege:",
                "    buergeramt: [[0, -60, 0], [2.5, -60, 1]]",
                "    muenzhaus: [[0, -60, 0], [1, 2]]",
                "    kirche: [[0, -60, 0]]"), KANTEN);

        assertTrue(ergebnis.wege().isEmpty(), ergebnis.wege().toString());
        assertEquals(3, ergebnis.klagen().size(), ergebnis.klagen().toString());
        assertTrue(ergebnis.klagen().get(0).startsWith("rundgang.wege.buergeramt: Punkt 2"),
                ergebnis.klagen().get(0));
        assertTrue(ergebnis.klagen().get(1).startsWith("rundgang.wege.muenzhaus: Punkt 2"),
                ergebnis.klagen().get(1));
        assertTrue(ergebnis.klagen().get(2).contains("\"kirche\" steht nicht"),
                ergebnis.klagen().get(2));
        // Die Stationen selbst bleiben - ein kaputter Weg kostet nur die Spur.
        assertEquals(2, ergebnis.verzeichnis().anzahl());
    }

    @Test
    @DisplayName("13 - die Fuehrung wird gelesen, eine kaputte Zeile kostet nur sich selbst")
    void fuehrungZeileFuerZeile() {
        var gelesen = Rundgangsliste.ausKonfiguration(mitWegen(
                "  fuehrung:",
                "    an: false",
                "    partikel: end_rod",
                "    takt-ticks: 4",
                "    vorschau-punkte: 12",
                "    abstand-hoehe: 1",
                "    abweichung: 40"), KANTEN);

        assertEquals(List.of(), gelesen.klagen());
        assertEquals(new Fuehrungswerte(false, new de.freimarken.kern.Kosmetikposten.Laufspur(
                "end_rod", java.util.Optional.empty()), 4, 12, 1.0, 40), gelesen.fuehrung());

        var kaputt = Rundgangsliste.ausKonfiguration(mitWegen(
                "  fuehrung:",
                "    an: ja",
                "    partikel: dust",
                "    farbe: gold",
                "    takt-ticks: 1",
                "    vorschau-punkte: 2.0",
                "    abstand-hoehe: 5",
                "    abweichung: 30"), KANTEN);

        assertEquals(5, kaputt.klagen().size(), kaputt.klagen().toString());
        // Die eine gute Zeile gilt, fuer jede kaputte die Vorgabe.
        assertEquals(new Fuehrungswerte(true, Fuehrungswerte.VORGABE.spur(), 10, 8, 0.3, 30),
                kaputt.fuehrung());
        assertTrue(kaputt.klagen().stream().anyMatch(klage -> klage.startsWith(
                "rundgang.fuehrung.takt-ticks ist keine ganze Zahl zwischen 2 und 100 (1)")),
                kaputt.klagen().toString());
    }

    @Test
    @DisplayName("14 - ein Partikel, den der Server nicht kennt oder der eine Farbe braucht,"
            + " ist eine Klage")
    void partikelGeprueft() {
        var unbekannt = Rundgangsliste.ausKonfiguration(mitWegen(
                "  fuehrung:",
                "    partikel: glitzer"), KANTEN);
        var ohneFarbe = Rundgangsliste.ausKonfiguration(mitWegen(
                "  fuehrung:",
                "    partikel: dust",
                "    farbe: null"), KANTEN);

        assertEquals(1, unbekannt.klagen().size(), unbekannt.klagen().toString());
        assertTrue(unbekannt.klagen().get(0).contains("glitzer"), unbekannt.klagen().get(0));
        assertEquals(Fuehrungswerte.VORGABE.spur(), unbekannt.fuehrung().spur());
        assertEquals(1, ohneFarbe.klagen().size(), ohneFarbe.klagen().toString());
        assertTrue(ohneFarbe.klagen().get(0).contains("dust braucht"),
                ohneFarbe.klagen().get(0));
    }

    @Test
    @DisplayName("15 - dreizehn Stationen gelten - der Weg mit allen Portalen")
    void dreizehnStationen() {
        // Die alte Grenze (zwoelf) liess den GANZEN Rundgang fallen: "Es gilt kein
        // Rundgang". Diese Probe haelt, dass der gebaute Weg durch den Leser kommt.
        List<String> zeilen = new java.util.ArrayList<>(List.of(
                "rundgang:", "  welt: altfurt", "  stationen:"));
        for (int i = 0; i < 13; i++) {
            zeilen.add("    s" + i + ":");
            zeilen.add("      von: [" + (i * 10) + ", -60, 0]");
            zeilen.add("      bis: [" + (i * 10 + 2) + ", -58, 2]");
        }
        var ergebnis = Rundgangsliste.ausKonfiguration(
                datei(zeilen.toArray(String[]::new)), KANTEN);

        assertEquals(List.of(), ergebnis.klagen());
        assertEquals(13, ergebnis.verzeichnis().anzahl());
    }

    @Test
    @DisplayName("16 - 'fuehrung: false' statt eines Blocks ist eine Klage, nicht stumm die"
            + " Vorgabe")
    void fuehrungAlsEinzelwert() {
        var einzeln = Rundgangsliste.ausKonfiguration(mitWegen(
                "  fuehrung: false"), KANTEN);

        assertEquals(1, einzeln.klagen().size(), einzeln.klagen().toString());
        assertTrue(einzeln.klagen().get(0).startsWith("rundgang.fuehrung ist kein Block"),
                einzeln.klagen().get(0));
        assertTrue(einzeln.klagen().get(0).contains("an: false"), einzeln.klagen().get(0));
        assertEquals(Fuehrungswerte.VORGABE, einzeln.fuehrung());

        // OHNE die Zeile bleibt es still - ein alter Server ist nicht kaputt.
        assertEquals(List.of(), Rundgangsliste.ausKonfiguration(mitWegen(), KANTEN).klagen());
    }
}
