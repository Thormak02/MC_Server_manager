package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Fundstelle;
import de.freimarken.kern.Fundverzeichnis;
import de.freimarken.kern.Jagdplan;
import de.freimarken.kern.Jagdstation;
import de.freimarken.kern.Jagdwerte;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Quader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Abschnitt {@code jagd:} - Werte aus der Jar-Datei, Stationen in der Form der Bauseite
 * ({@code config-altfurt.yml}) und die Klagen [06.12.2026].
 */
@DisplayName("Die Jagdliste")
class JagdlisteTest {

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

    private static Jagdliste.Ergebnis lies(YamlConfiguration datei) {
        return Jagdliste.ausKonfiguration(datei, KANTEN, Kosmetikwerte.VORGABE,
                Fundverzeichnis.ohneStellen());
    }

    /**
     * Ein Ausschnitt so GEFORMT wie die Bauseite: Umlaute, ein Raetsel mit drei Zeilen und
     * ein Tipp mit mehr als 120 Zeichen. Orte, Bloecke, Verse und Tipps sind ERFUNDEN - die
     * echten Stationen stehen nur in data/altfurt und nie im oeffentlichen Repo (Probe 8).
     */
    private static final String[] BAUSEITE = {
        "jagd:",
        "  welt: altfurt",
        "  aushang: [-142, 72, 95, 180]",
        "  startknopf: [-142, 71, 95]",
        "  stationen:",
        "    eckstein:",
        "      ort: \"Eckstein der Probe, nirgends\"",
        "      bereich: stadt",
        "      block: [123, 64, -177]",
        "      raetsel: \"Ich bin nur eine Probe, keine Spur,|ich stehe nirgends auf der"
                + " Weltenflur.|Wer mich hier sucht, der findet gar nichts f\u00fcr.\"",
        "      tipp: \"Diesen Ort gibt es nicht: ein erfundener Probenstein f\u00fcr die Tafel,"
                + " weit weg von jeder Gasse, jedem Markt und jedem \u00e4hnlichen Haus.\"",
        "    muehlstein:",
        "      ort: \"Alte M\u00fchle am Bach\"",
        "      bereich: umland",
        "      block: [-310, -60, 140]",
        "      raetsel: \"Ich drehe mich, solang das Wasser flie\u00dft.|Wer Mehl will, wei\u00df,"
                + " wo er mich gr\u00fc\u00dft.\"",
        "      tipp: \"Westlich der Stadt am Bach.\""};

    @Test
    @DisplayName("1 - die AUSGELIEFERTE config.yml ergibt die Vorgabe, klaglos und ohne Station")
    void ausgelieferteDatei() throws Exception {
        try (var strom = Jagdliste.class.getResourceAsStream("/config.yml")) {
            var gelesen = lies(YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8)));

            assertEquals(List.of(), gelesen.klagen());
            assertEquals(Jagdwerte.VORGABE, gelesen.werte());
            assertEquals(3, gelesen.werte().umlandMindestens(), "mehr im Umland (6.12.2026)");
            assertTrue(gelesen.plan().leer());
            assertEquals(Optional.empty(), gelesen.startknopf());
        }
    }

    @Test
    @DisplayName("2 - die Form der Bauseite: Umlaute, drei Raetselzeilen, langer Tipp - klaglos")
    void formDerBauseite() {
        var gelesen = lies(datei(BAUSEITE));

        assertEquals(List.of(), gelesen.klagen());
        assertEquals(2, gelesen.plan().anzahl());
        Jagdstation stein = gelesen.plan().mitNamen("eckstein");
        assertEquals(List.of("Ich bin nur eine Probe, keine Spur,",
                "ich stehe nirgends auf der Weltenflur.",
                "Wer mich hier sucht, der findet gar nichts f\u00fcr."), stein.raetsel());
        assertTrue(stein.tipp().length() > 120, "der Tipp ist lang wie auf der Bauseite");
        assertEquals(Fundstelle.Bereich.UMLAND, gelesen.plan().mitNamen("muehlstein").bereich());
        assertEquals(stein, gelesen.plan().klickAm(123, 64, -177));
        assertEquals(Optional.of(new Jagdliste.Knopf(-142, 71, 95)), gelesen.startknopf());
        assertEquals(-142, gelesen.aushang().orElseThrow().x());
        assertEquals(180.0f, gelesen.aushang().orElseThrow().blick());
        assertEquals(Jagdwerte.VORGABE, gelesen.werte(), "fehlende Werte: die Vorgabe");
    }

    @Test
    @DisplayName("3 - die ECHTE config-altfurt.yml der Bauseite: alle Stationen, keine Klage"
            + " (nur, wenn FREIMARKEN_ALTFURT_CONFIG auf sie zeigt)")
    void echteBauseite() {
        String pfad = System.getenv("FREIMARKEN_ALTFURT_CONFIG");
        Assumptions.assumeTrue(pfad != null && new File(pfad).isFile(),
                "FREIMARKEN_ALTFURT_CONFIG nicht gesetzt");
        var datei = YamlConfiguration.loadConfiguration(new File(pfad));
        var gelesen = Jagdliste.ausKonfiguration(datei, Map.of("altfurt", 0),
                Kosmetikwerte.VORGABE, Fundverzeichnis.ohneStellen());

        assertEquals(List.of(), gelesen.klagen());
        assertEquals(datei.getConfigurationSection("jagd.stationen").getKeys(false).size(),
                gelesen.plan().anzahl(), "jede Station der Datei kommt an");
        assertTrue(gelesen.startknopf().isPresent());
        assertTrue(gelesen.aushang().isPresent());
    }

    @Test
    @DisplayName("4 - eine Station auf einem Fundstueck oder auf dem Startschild wird verworfen")
    void fundstueckUndStartschild() {
        var funde = Fundverzeichnis.ausStellen(List.of(new Fundstelle("ei", Fundstelle.Art.KLICK,
                Fundstelle.Stufe.LEICHT, Fundstelle.Bereich.STADT,
                new Quader(123, 64, -177, 123, 64, -177), "Ein Ei")));
        var gelesen = Jagdliste.ausKonfiguration(datei(BAUSEITE), KANTEN,
                Kosmetikwerte.VORGABE, funde);

        assertEquals(List.of("Die Station eckstein liegt auf dem Fundstueck ei (123 64 -177)"
                + " - ein Klick faende und stempelte zugleich. Die Station wird verworfen."),
                gelesen.klagen());
        assertEquals(1, gelesen.plan().anzahl());

        String[] aufSchild = BAUSEITE.clone();
        aufSchild[3] = "  startknopf: [-310, -60, 140]";
        var schild = lies(datei(aufSchild));
        assertEquals(List.of("Die Station muehlstein liegt auf dem Startschild (-310 -60 140)"
                + " - die Station wird verworfen."), schild.klagen());
    }

    @Test
    @DisplayName("5 - umland-mindestens ueber stationen-je-woche wird begrenzt, mit Klage")
    void umlandBegrenzt() {
        var gelesen = lies(datei("jagd:", "  stationen-je-woche: 2", "  umland-mindestens: 4",
                "  stationen: {}"));

        assertEquals(2, gelesen.werte().umlandMindestens());
        assertEquals(List.of("jagd.umland-mindestens ist 4 und damit mehr als"
                + " jagd.stationen-je-woche (2) - es gilt 2."), gelesen.klagen());
    }

    @Test
    @DisplayName("6 - zwei Stationen auf einem Block: beide verworfen")
    void doppelterBlock() {
        String[] doppelt = BAUSEITE.clone();
        doppelt[14] = "      block: [123, 64, -177]";
        var gelesen = lies(datei(doppelt));

        assertTrue(gelesen.plan().leer());
        assertTrue(gelesen.klagen().get(0).startsWith("Die Stationen eckstein und muehlstein"
                + " liegen auf demselben Block"), gelesen.klagen().toString());
    }

    @Test
    @DisplayName("7 - eine gespeicherte Ziehung mit einer Station, die im Plan fehlt, klagt")
    void ziehungMitFehlender() {
        Jagdplan plan = lies(datei(BAUSEITE)).plan();

        assertEquals(Optional.empty(), Jagdliste.fehltInZiehung(List.of("muehlstein",
                "eckstein"), plan));
        assertTrue(Jagdliste.fehltInZiehung(List.of("muehlstein", "weg"), plan).orElseThrow()
                .contains("[weg]"));
    }

    @Test
    @DisplayName("8 - keine Quelle und keine Probe nennt den Block oder einen Vers einer ECHTEN"
            + " Station (nur, wo data/altfurt/config-altfurt.yml liegt)")
    void keineEchteStationImRepo() throws Exception {
        // Das Repo ist OEFFENTLICH [06.12.2026]: Ein abgeschriebener Stationsblock samt
        // Raetsel verriete die Station, und die Zeit des Wochenbesten waere geschenkt. Die
        // Bauseite liegt nur in data/ (gitignored) - also nur dort, wo sie liegt, pruefbar.
        Path paper = Quellen.ordner();
        Assumptions.assumeTrue(paper != null, "Quellordner nicht gefunden");
        Path wurzel = paper;
        for (int schritt = 0; schritt < 7 && wurzel != null; schritt++) {
            wurzel = wurzel.getParent();
        }
        Assumptions.assumeTrue(wurzel != null && wurzel.getParent() != null);
        String umwelt = System.getenv("FREIMARKEN_ALTFURT_CONFIG");
        Path bauseite = umwelt != null && !umwelt.isBlank() ? Path.of(umwelt)
                : wurzel.getParent().resolve("data/altfurt/config-altfurt.yml");
        Assumptions.assumeTrue(Files.isRegularFile(bauseite), "keine Bauseite hier");

        var datei = YamlConfiguration.loadConfiguration(bauseite.toFile());
        var stationen = datei.getConfigurationSection("jagd.stationen");
        Assumptions.assumeTrue(stationen != null, "die Bauseite hat keine Stationen");
        Map<String, java.util.regex.Pattern> verraeter = new java.util.LinkedHashMap<>();
        for (String name : stationen.getKeys(false)) {
            List<Integer> block = stationen.getIntegerList(name + ".block");
            if (block.size() == 3) {
                verraeter.put(name + ".block", java.util.regex.Pattern.compile("(?<![0-9-])"
                        + block.get(0) + "[,\\s]+" + block.get(1) + "[,\\s]+" + block.get(2)
                        + "(?![0-9])"));
            }
            List<String> stuecke = new ArrayList<>(List.of(stationen.getString(name
                    + ".raetsel", "").split("\\|")));
            stuecke.add(stationen.getString(name + ".tipp", ""));
            for (String stueck : stuecke) {
                if (stueck.strip().length() >= 20) {
                    verraeter.put(name + ": " + stueck.strip(), java.util.regex.Pattern.compile(
                            java.util.regex.Pattern.quote(stueck.strip())));
                }
            }
        }
        assertTrue(verraeter.size() > 10, "die Bauseite wurde nicht gelesen");

        List<String> funde = new ArrayList<>();
        for (String modul : List.of("core", "daten", "paper")) {
            Path quellen = wurzel.resolve(modul).resolve("src");
            if (!Files.isDirectory(quellen)) {
                continue;
            }
            List<Path> dateien;
            try (Stream<Path> lauf = Files.walk(quellen)) {
                dateien = lauf.filter(Files::isRegularFile).filter(pfad -> {
                    String n = pfad.getFileName().toString();
                    return n.endsWith(".java") || n.endsWith(".yml");
                }).toList();
            }
            for (Path pfad : dateien) {
                String text = lesbar(Files.readString(pfad, StandardCharsets.UTF_8));
                for (Map.Entry<String, java.util.regex.Pattern> eintrag : verraeter.entrySet()) {
                    if (eintrag.getValue().matcher(text).find()) {
                        funde.add(pfad.getFileName() + " <- " + eintrag.getKey());
                    }
                }
            }
        }
        assertEquals(List.of(), funde, "Diese Dateien tragen eine echte Station der Bauseite"
                + " ins oeffentliche Repo - erfundene Werte einsetzen.");
    }

    /** Quelltext, wie er gelesen wird: Escapes aufgeloest, getrennte Literale verbunden. */
    private static String lesbar(String quelle) {
        var escape = java.util.regex.Pattern.compile("\\\\u([0-9a-fA-F]{4})").matcher(quelle);
        StringBuilder text = new StringBuilder();
        while (escape.find()) {
            escape.appendReplacement(text, java.util.regex.Matcher.quoteReplacement(
                    String.valueOf((char) Integer.parseInt(escape.group(1), 16))));
        }
        escape.appendTail(text);
        return text.toString().replaceAll("\"\\s*\\+\\s*\"", "");
    }
}
