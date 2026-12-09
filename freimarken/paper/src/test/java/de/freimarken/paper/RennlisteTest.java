package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Rennplan;
import de.freimarken.kern.Rennstrecke;
import de.freimarken.kern.Rennwerte;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Leser des Abschnitts {@code rennen:} - die ausgelieferte Datei, die Form der Bauseite
 * und was nicht taugt.
 */
@DisplayName("Die Rennliste")
class RennlisteTest {

    private static final Map<String, Integer> KANTEN = Map.of("altfurt", 800);

    private static YamlConfiguration datei(String... zeilen) {
        var gelesen = new YamlConfiguration();
        try {
            gelesen.loadFromString(String.join("\n", zeilen) + "\n");
        } catch (org.bukkit.configuration.InvalidConfigurationException kaputt) {
            throw new IllegalStateException("Die Probe tippt kein gueltiges YAML", kaputt);
        }
        return gelesen;
    }

    private static Rennliste.Ergebnis lies(YamlConfiguration datei) {
        return Rennliste.ausKonfiguration(datei, KANTEN, Kosmetikwerte.VORGABE);
    }

    /** Die zwei Strecken in der Form, die einmessen.js aus rennen.json schreibt. */
    private static final String[] STRECKEN = {
        "  strecken:",
        "    regatta:",
        "      art: boot",
        "      titel: \"Regatta im Hafen\"",
        "      start: { von: [10, -58, 158], bis: [32, -55, 163] }",
        "      boote: [[12, -58, 162, 90], [15, -58, 162, 90.5]]",
        "      tore:",
        "        - { von: [40, -59, 150], bis: [40, -55, 156] }",
        "        - { von: [60, -59, 150], bis: [60, -55, 156] }",
        "      ziel: { von: [33, -59, 165], bis: [35, -54, 179] }",
        "      ausstieg: [30, -56, 155, 180]",
        "    turm:",
        "      art: lauf",
        "      titel: \"Gauklerturm\"",
        "      start: { von: [150, -60, 20], bis: [154, -58, 24] }",
        "      tore:",
        "        - { von: [160, -55, 20], bis: [162, -52, 22], zurueck: [161, -55, 21, 90],"
                + " abschnitt: 1 }",
        "        - { von: [170, -50, 20], bis: [172, -47, 22], zurueck: [171, -50, 21, 90],"
                + " abschnitt: 2 }",
        "      ziel: { von: [180, -40, 40], bis: [182, -37, 42] }",
        "      absturz: -56"};

    private static YamlConfiguration mitStrecken(String... davor) {
        String[] alles = new String[1 + davor.length + STRECKEN.length];
        alles[0] = "rennen:";
        System.arraycopy(davor, 0, alles, 1, davor.length);
        System.arraycopy(STRECKEN, 0, alles, 1 + davor.length, STRECKEN.length);
        return datei(alles);
    }

    @Test
    @DisplayName("1 - die AUSGELIEFERTE config.yml ergibt die Vorgabe, klaglos und ohne Strecke")
    void ausgelieferteDatei() throws Exception {
        try (var strom = Rennliste.class.getResourceAsStream("/config.yml")) {
            var gelesen = lies(YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8)));

            assertEquals(List.of(), gelesen.klagen());
            assertEquals(Rennwerte.VORGABE, gelesen.werte());
            assertEquals(Rennplan.VORGABE, gelesen.plan());
            assertEquals("altfurt", gelesen.welt());
            assertTrue(gelesen.verzeichnis().leer(), "ab Werk keine Strecke");
            assertEquals(List.of("Rennen: keine Strecke - rennen.strecken ist leer. Die"
                    + " Bauseite traegt sie ein, sobald die Kurse stehen. boot: erstes Ziel"
                    + " 500 Mark, Wochenbester 1500 Mark + titel-hafenkapitaen; lauf: erstes"
                    + " Ziel 750 Mark, Wochenbester 1500 Mark + titel-turmlaeufer; pferd: erstes"
                    + " Ziel 500 Mark, Wochenbester 1500 Mark + titel-reiter; flug: erstes Ziel"
                    + " 750 Mark, Wochenbester 1500 Mark + titel-himmelsstuermer; schiessen:"
                    + " erstes Ziel 500 Mark, Wochenbester 1500 Mark + titel-meisterschuetze;"
                    + " Bootsrennen auf regatta um 19:00 an 1 Wochentag(en), Startgeld 250, Zuschuss 0,"
                    + " Verteilung [50, 30, 20] Prozent. NUR BEIM START gelesen."),
                    gelesen.bericht());
        }
    }

    @Test
    @DisplayName("2 - die Form der Bauseite: beide Strecken, mit Liegeplaetzen und Kontrollpunkten")
    void formDerBauseite() {
        var gelesen = lies(mitStrecken());

        assertEquals(List.of(), gelesen.klagen());
        Rennstrecke regatta = gelesen.verzeichnis().mitNamen("regatta");
        assertEquals(Rennstrecke.Art.BOOT, regatta.art());
        assertEquals("Regatta im Hafen", regatta.titel());
        assertEquals(new Quader(10, -58, 158, 32, -55, 163), regatta.start());
        assertEquals(List.of(new Rennstrecke.Punkt(12, -58, 162, 90f),
                new Rennstrecke.Punkt(15, -58, 162, 90.5f)), regatta.boote());
        assertEquals(2, regatta.anzahlTore());
        assertEquals(Optional.of(new Rennstrecke.Punkt(30, -56, 155, 180f)), regatta.ausstieg(),
                "der Oststeg: Bretter auf y -57, man steht auf -56");
        assertTrue(gelesen.bericht().stream().noneMatch(zeile -> zeile.contains("ausstieg")),
                gelesen.bericht().toString());
        assertEquals(new Quader(60, -59, 150, 60, -55, 156), regatta.tore().get(1).bereich());
        Rennstrecke turm = gelesen.verzeichnis().mitNamen("turm");
        assertEquals(OptionalInt.of(-56), turm.absturz());
        assertEquals(Optional.of(new Rennstrecke.Punkt(171, -50, 21, 90f)),
                turm.tore().get(1).zurueck());
        assertEquals(2, turm.tore().get(1).abschnitt());
        assertEquals(List.of("regatta", "turm"), gelesen.verzeichnis().alle().stream()
                .map(Rennstrecke::schluessel).toList(), "die Reihenfolge der Datei");
    }

    @Test
    @DisplayName("3 - je-strecke: eine fehlende Zeile gilt wie bei der Art der Strecke")
    void jeStrecke() {
        var gelesen = lies(mitStrecken(
                "  belohnung:",
                "    lauf:",
                "      erstes-ziel: { mark: 7 }",
                "      wochenbester: { mark: 8, kosmetik: titel-wanderer }",
                "    je-strecke:",
                "      turm: { erstes-ziel: { mark: 99 } }"));

        Rennwerte.Paar turm = gelesen.werte().fuer(gelesen.verzeichnis().mitNamen("turm"));

        assertEquals(new Rennwerte.Belohnung(99L), turm.erstesZiel());
        assertEquals(new Rennwerte.Belohnung(8L, Optional.of("titel-wanderer")),
                turm.wochenbester(), "die fehlende Zeile kommt von der Art lauf");
    }

    @Test
    @DisplayName("4 - eine Kosmetik, die es nicht gibt, faellt mit einer Klage weg; die Mark bleiben")
    void unbekannteKosmetik() {
        var gelesen = lies(datei(
                "rennen:",
                "  belohnung:",
                "    boot:",
                "      wochenbester: { mark: 30, kosmetik: titel-gibtsnicht }"));

        assertEquals(new Rennwerte.Belohnung(30L),
                gelesen.werte().jeArt().get(Rennstrecke.Art.BOOT).wochenbester());
        assertEquals(1, gelesen.klagen().size(), gelesen.klagen().toString());
        assertTrue(gelesen.klagen().getFirst().startsWith("rennen.belohnung.boot.wochenbester"
                + ".kosmetik ist \"titel-gibtsnicht\""), gelesen.klagen().getFirst());
    }

    @Test
    @DisplayName("5 - eine Strecke ohne Tor faellt GANZ weg, die andere bleibt")
    void ohneTor() {
        var gelesen = lies(datei(
                "rennen:",
                "  strecken:",
                "    leer:",
                "      art: boot",
                "      titel: Leer",
                "      start: { von: [0, -60, 0], bis: [2, -58, 2] }",
                "      boote: [[1, -59, 1, 0]]",
                "      tore: []",
                "      ziel: { von: [0, -60, 0], bis: [2, -58, 2] }"));

        assertTrue(gelesen.verzeichnis().leer());
        assertEquals(1, gelesen.klagen().size());
        assertTrue(gelesen.klagen().getFirst().startsWith("rennen.strecken.leer: Die Strecke"
                + " \"leer\" hat kein Tor."), gelesen.klagen().getFirst());
    }

    @Test
    @DisplayName("6 - ein Lauf-Tor ohne zurueck-Punkt, eine falsche Zahl: Klage und weg")
    void kaputteTore() {
        var gelesen = lies(datei(
                "rennen:",
                "  strecken:",
                "    turm:",
                "      art: lauf",
                "      titel: Turm",
                "      start: { von: [0, -60, 0], bis: [2, -58, 2] }",
                "      tore:",
                "        - { von: [5, -60, 0], bis: [5, -58, 2], abschnitt: 1 }",
                "      ziel: { von: [9, -60, 0], bis: [9, -58, 2] }",
                "    boot:",
                "      art: boot",
                "      titel: Boot",
                "      start: { von: [20, -60, 0], bis: [22, -58, 2] }",
                "      boote: [[21, -59, 1, 0]]",
                "      tore:",
                "        - { von: [25, -60.5, 0], bis: [25, -58, 2] }",
                "      ziel: { von: [20, -60, 0], bis: [22, -58, 2] }"));

        assertTrue(gelesen.verzeichnis().leer());
        assertEquals(List.of(
                "rennen.strecken.turm.tore[1].zurueck fehlt - erwartet werden vier Zahlen wie"
                        + " [12, -58, 162, 90]: x, y, z und die Blickrichtung. Die Strecke wird"
                        + " uebersprungen.",
                "rennen.strecken.boot.tore[1].von hat an Stelle 2 keine ganze Zahl (-60.5) -"
                        + " die Strecke wird uebersprungen."), gelesen.klagen());
    }

    @Test
    @DisplayName("7 - das Bootsrennen nennt eine Strecke, die es nicht gibt: Klage")
    void planOhneStrecke() {
        var gelesen = lies(mitStrecken(
                "  bootsrennen:",
                "    strecke: hafenrunde"));

        assertEquals(List.of("rennen.bootsrennen.strecke ist \"hafenrunde\", aber diese"
                + " Strecke gibt es nicht - es finden keine geplanten Bootsrennen statt."),
                gelesen.klagen());
    }

    @Test
    @DisplayName("8 - eine Strecke ueber die Weltgrenze faellt weg")
    void ausserhalb() {
        var gelesen = Rennliste.ausKonfiguration(mitStrecken(), Map.of("altfurt", 100),
                Kosmetikwerte.VORGABE);

        assertTrue(gelesen.verzeichnis().mitNamen("turm") == null);
        assertTrue(gelesen.verzeichnis().mitNamen("regatta") == null);
        assertEquals(2, gelesen.klagen().size(), gelesen.klagen().toString());
    }

    /** Die Strecken der Bauseite vom 05.12.2026 - so, wie einmessen.js sie schreibt. */
    private static final String[] BAUSEITE = {
        "rennen:",
        "  strecken:",
        "    regatta:",
        "      art: boot",
        "      titel: \"Regatta im Hafen\"",
        "      start: { von: [10, -59, 158], bis: [32, -54, 180] }",
        "      boote: [[31, -57, 162, 0], [27, -57, 162, 0], [23, -57, 162, 0], [19, -57, 162, 0], [15, -57, 162, 0], [11, -57, 162, 0]]",
        "      tore:",
        "        - { von: [91, -59, 200], bis: [93, -54, 212] }",
        "        - { von: [116, -59, 269], bis: [128, -54, 271] }",
        "        - { von: [94, -59, 329], bis: [106, -54, 331] }",
        "        - { von: [51, -59, 386], bis: [53, -54, 398] }",
        "        - { von: [-15, -59, 392], bis: [-13, -54, 404] }",
        "        - { von: [-85, -59, 370], bis: [-83, -54, 382] }",
        "        - { von: [-134, -59, 321], bis: [-122, -54, 323] }",
        "        - { von: [-118, -59, 267], bis: [-106, -54, 269] }",
        "        - { von: [-72, -59, 231], bis: [-60, -54, 233] }",
        "        - { von: [-35, -59, 180], bis: [-33, -54, 192] }",
        "      ziel: { von: [33, -59, 166], bis: [35, -54, 178] }",
        "    turm:",
        "      art: lauf",
        "      titel: \"Gauklerturm\"",
        "      start: { von: [150, -51, 17], bis: [153, -48, 20] }",
        "      tore:",
        "        - { von: [160, -50, 34], bis: [163, -48, 38], zurueck: [162, -50, 35, 0], abschnitt: 1 }",
        "        - { von: [171, -48, 45], bis: [174, -46, 48], zurueck: [172, -48, 46, 270], abschnitt: 1 }",
        "        - { von: [170, -44, 40], bis: [172, -42, 42], zurueck: [171, -44, 41, 180], abschnitt: 2 }",
        "        - { von: [173, -38, 35], bis: [175, -36, 37], zurueck: [174, -38, 36, 180], abschnitt: 2 }",
        "        - { von: [174, -38, 26], bis: [175, -36, 27], zurueck: [175, -38, 27, 270], abschnitt: 3 }",
        "        - { von: [181, -37, 28], bis: [182, -35, 29], zurueck: [182, -37, 28, 0], abschnitt: 3 }",
        "      ziel: { von: [174, -28, 28], bis: [180, -26, 34] }",
        "      absturz: -52"};

    @Test
    @DisplayName("10 - das Startgeld ist ein Geldwert mit Sprungschutz, auch je Strecke")
    void startgeldSprungschutz() {
        var ohne = lies(mitStrecken("  startgeld: 1000", "  startgeld-je-strecke:",
                "    turm: 250"));
        assertEquals(Rennwerte.VORGABE_STARTGELD, ohne.werte().startgeld(),
                "ohne Bestaetigung bleibt die Vorgabe");
        assertTrue(ohne.klagen().stream().anyMatch(klage -> klage.startsWith(
                "rennen.startgeld ist 1000, ausgeliefert sind 100")), ohne.klagen().toString());
        assertTrue(ohne.klagen().stream().anyMatch(klage -> klage.contains(
                "wirtschaft.sprung-bestaetigt.rennen-wertung-turm: \"100 -> 250\"")),
                ohne.klagen().toString());
        Rennstrecke turm = ohne.verzeichnis().mitNamen("turm");
        assertEquals(100L, ohne.werte().startgeldFuer(turm), "turm faellt auf das allgemeine");

        YamlConfiguration bestaetigt = mitStrecken("  startgeld: 1000",
                "  startgeld-je-strecke:", "    turm: 1500");
        bestaetigt.set("wirtschaft.sprung-bestaetigt.rennen-wertung", "100 -> 1000");
        var mit = lies(bestaetigt);
        assertEquals(1000L, mit.werte().startgeld());
        assertEquals(1500L, mit.werte().startgeldFuer(mit.verzeichnis().mitNamen("turm")),
                "1,5fach neben dem allgemeinen braucht keine Bestaetigung");
        assertEquals(List.of(), mit.klagen());
    }

    @Test
    @DisplayName("9 - die echten Strecken der Bauseite lesen sich klaglos")
    void echteStrecken() {
        // Die Kante, die der Installer fuer Altfurt eintraegt (welten.altfurt.kante).
        var gelesen = Rennliste.ausKonfiguration(datei(BAUSEITE), Map.of("altfurt", 1600),
                Kosmetikwerte.VORGABE);

        assertEquals(List.of(), gelesen.klagen());
        Rennstrecke regatta = gelesen.verzeichnis().mitNamen("regatta");
        assertEquals(10, regatta.anzahlTore());
        assertEquals(6, regatta.boote().size());
        assertEquals(new Rennstrecke.Punkt(31, -57, 162, 0f), regatta.boote().getFirst(),
                "das Boot steht genau auf dem Punkt der Bauseite");
        Rennstrecke turm = gelesen.verzeichnis().mitNamen("turm");
        assertEquals(6, turm.anzahlTore());
        assertEquals(OptionalInt.of(-52), turm.absturz());
        assertEquals(List.of(1, 1, 2, 2, 3, 3), turm.tore().stream()
                .map(Rennstrecke.Tor::abschnitt).toList());
        assertTrue(regatta.boote().stream().allMatch(platz -> regatta.imStart(platz.x(),
                platz.y(), platz.z())), "jeder Liegeplatz liegt im Startbereich");
        // Ohne ausstieg: eine Berichtzeile und keine Klage - der Startbereich gilt.
        assertTrue(gelesen.bericht().contains("rennen.strecken.regatta.ausstieg fehlt - wer"
                + " aus dem Boot kommt, steht am Startbereich auf dem ersten festen Block"
                + " ueber dem Wasser."), gelesen.bericht().toString());
    }
}
