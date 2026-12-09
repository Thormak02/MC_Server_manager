package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Mitgliedsablage;
import de.freimarken.kern.Mitgliedswerte;
import de.freimarken.kern.SpeicherMitglieder;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import io.papermc.paper.command.brigadier.Commands;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Konsolenzweig {@code /freimarken mitglied setze} und der Leser von
 * {@code mitgliedschaft:} [08.12.2026, Teil 8 M1, Bahn C].
 */
class MitgliedBahnCTest {

    private static final String ANNA = "11111111-2222-3333-4444-555555555555";
    private static final String STIFTER = "freimarken.mitgliedsstufe.stifter";
    private static final Instant JETZT = Instant.parse("2026-12-08T12:00:00Z");
    private static final long BIS = JETZT.getEpochSecond() + 30L * 86400L;

    private final List<String> gerufen = new ArrayList<>();
    private final List<LogRecord> protokoll = Collections.synchronizedList(new ArrayList<>());
    private final SpeicherMitglieder ablage = new SpeicherMitglieder();
    private Logger logger;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        gerufen.clear();
        protokoll.clear();
        logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord eintrag) {
                protokoll.add(eintrag);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
    }

    // === Der Baum ===========================================================

    private BundBefehle bund() {
        return new BundBefehle(Sprachprobe.spracheAusDemJar(),
                new BundBefehle.Stand("0.1.0", "25", "1.21.4", false),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE),
                Commands.literal("spielzeit"), Commands.literal("blockbuch"),
                Commands.literal("chronik"), null, null, null, null, null, null, null,
                null, null, -3, 2, null);
    }

    /** Ein Mitgliedszweig, der nur mitschreibt - VOR jeder Tat. */
    private BundBefehle.Mitgliedszweig mitschrift() {
        return new BundBefehle.Mitgliedszweig() {
            @Override
            public void setze(Audience empfaenger, String wer, String beleg,
                              String spieler, String knoten, long bis) {
                gerufen.add("setze:" + wer + ":" + beleg + ":" + spieler + ":" + knoten
                        + ":" + bis);
            }

            @Override
            public void hilfe(Audience empfaenger) {
                gerufen.add("hilfe");
            }

            @Override
            public void nurKonsole(Audience empfaenger, String wer) {
                gerufen.add("nur-konsole:" + wer);
            }
        };
    }

    private Befehlsprobe baum() {
        return new Befehlsprobe(List.of(bund().mitgliedEinhaengen(mitschrift())
                .freimarken()));
    }

    @Test
    @DisplayName("31ma - die volle Form auf der Konsole landet mit allen vier Werten im Zweig")
    void volleForm() throws CommandSyntaxException {
        baum().tippeAufDerKonsole("freimarken mitglied setze FM-AAAA2222-R " + ANNA + " "
                + STIFTER + " " + BIS);
        assertEquals(List.of("setze:CONSOLE:FM-AAAA2222-R:" + ANNA + ":" + STIFTER + ":"
                + BIS), gerufen);
    }

    @Test
    @DisplayName("31mb - jede unvollstaendige Form zeigt die Benutzung")
    void unvollstaendig() throws CommandSyntaxException {
        Befehlsprobe baum = baum();
        for (String form : List.of("freimarken mitglied", "freimarken mitglied setze",
                "freimarken mitglied setze FM-1", "freimarken mitglied setze FM-1 " + ANNA,
                "freimarken mitglied setze FM-1 " + ANNA + " " + STIFTER)) {
            baum.tippeAufDerKonsole(form);
        }
        assertEquals(Collections.nCopies(5, "hilfe"), gerufen);
    }

    @Test
    @DisplayName("31mc - ein SPIELER mit dem Recht wird in jeder Form abgewiesen, ohne es nie gesehen")
    void nurKonsole() throws CommandSyntaxException {
        Befehlsprobe baum = baum();
        Spielerprobe mitRecht = new Spielerprobe("Cara", Spielerprobe.kennungAus(301),
                BundBefehle.RECHT_FREISCHALTUNG);
        baum.tippe("freimarken mitglied setze FM-1 " + ANNA + " " + STIFTER + " " + BIS,
                mitRecht);
        baum.tippe("freimarken mitglied", mitRecht);
        baum.tippe("freimarken mitglied setze FM-1", mitRecht);
        assertEquals(Collections.nCopies(3, "nur-konsole:Cara"), gerufen);

        Spielerprobe ohneRecht = new Spielerprobe("Dora", Spielerprobe.kennungAus(302));
        assertThrows(CommandSyntaxException.class, () -> baum.tippe(
                "freimarken mitglied setze FM-1 " + ANNA + " " + STIFTER + " " + BIS,
                ohneRecht));
        assertEquals(3, gerufen.size());
    }

    @Test
    @DisplayName("31md - ein Ende ausserhalb 0 bis DATETIME-Ende kommt nie beim Zweig an")
    void grenzenDesEndes() {
        Befehlsprobe baum = baum();
        assertThrows(CommandSyntaxException.class, () -> baum.tippeAufDerKonsole(
                "freimarken mitglied setze FM-1 " + ANNA + " " + STIFTER + " -1"));
        assertThrows(CommandSyntaxException.class, () -> baum.tippeAufDerKonsole(
                "freimarken mitglied setze FM-1 " + ANNA + " " + STIFTER + " "
                        + (BundBefehle.MITGLIED_BIS_HOECHSTENS + 1L)));
        assertEquals(List.of(), gerufen);
    }

    @Test
    @DisplayName("31me - ohne Einhaengen antwortet der Zweig 'nicht bereit' und setzt nichts")
    void nichtBereit() throws CommandSyntaxException {
        Befehlsprobe baum = new Befehlsprobe(List.of(bund().mitgliedEinhaengen(null)
                .freimarken()));
        baum.tippeAufDerKonsole("freimarken mitglied setze FM-1 " + ANNA + " " + STIFTER
                + " " + BIS);
        assertTrue(String.join("|", baum.konsoleBild()).contains("nicht bereit"),
                baum.konsoleBild().toString());
    }

    // === Die Konsole hinter dem Zweig ========================================

    private Mitgliedskonsole konsole() {
        return new Mitgliedskonsole(ablage, () -> Set.of("vogtei"),
                () -> List.of("foerderer", "stifter"), () -> JETZT, logger);
    }

    private List<String> zeilen(Level stufe) {
        List<String> zeilen = new ArrayList<>();
        for (LogRecord eintrag : protokoll) {
            if (eintrag.getLevel() == stufe) {
                zeilen.add(eintrag.getMessage());
            }
        }
        return zeilen;
    }

    @Test
    @DisplayName("31mf - falsche Form oder Knoten: Absage, nichts geschrieben, je Versuch eine Zeile")
    void absagen() {
        Mitgliedskonsole konsole = konsole();
        konsole.setze(Audience.empty(), "CONSOLE", "FM_1", ANNA, STIFTER, BIS);
        konsole.setze(Audience.empty(), "CONSOLE", "FM-1", "1-2-3-4-5", STIFTER, BIS);
        konsole.setze(Audience.empty(), "CONSOLE", "FM-1", ANNA,
                "freimarken.mitgliedsstufe.kaiser", BIS);
        konsole.setze(Audience.empty(), "CONSOLE", "FM-1", ANNA, "freimarken.mitglied", BIS);
        konsole.nurKonsole(Audience.empty(), "Cara");
        assertEquals(List.of(), ablage.alle(UUID.fromString(ANNA)));
        List<String> warnungen = zeilen(Level.WARNING);
        assertEquals(5, warnungen.size(), warnungen.toString());
        assertTrue(warnungen.get(0).contains("FM_1") && warnungen.get(0).contains("Beleg"),
                warnungen.get(0));
        assertTrue(warnungen.get(1).contains("Kennung"), warnungen.get(1));
        assertTrue(warnungen.get(2).contains("kaiser")
                && warnungen.get(2).contains("Weissliste"), warnungen.get(2));
        assertTrue(warnungen.get(4).contains("Cara"), warnungen.get(4));
    }

    @Test
    @DisplayName("31mg - gueltig: NEU, Wiederholung GLEICH, anderes Ende ABWEICHEND - je eine Zeile")
    void setzen() {
        Mitgliedskonsole konsole = konsole();
        konsole.setze(Audience.empty(), "CONSOLE", "FM-1", ANNA, STIFTER, BIS);
        konsole.setze(Audience.empty(), "CONSOLE", "FM-1", ANNA, STIFTER, BIS);
        konsole.setze(Audience.empty(), "CONSOLE", "FM-1", ANNA, STIFTER, BIS + 1L);
        konsole.setze(Audience.empty(), "CONSOLE", "FM-2", ANNA,
                "freimarken.welt.vogtei", BIS);
        List<String> zeilen = zeilen(Level.INFO);
        assertEquals(4, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.get(0).startsWith("Mitglied NEU"), zeilen.get(0));
        assertTrue(zeilen.get(1).startsWith("Mitglied GLEICH"), zeilen.get(1));
        assertTrue(zeilen.get(2).startsWith("Mitglied ABWEICHEND"), zeilen.get(2));
        var rechte = ablage.gueltige(UUID.fromString(ANNA), JETZT);
        assertEquals(2, rechte.size());
        assertEquals(Instant.ofEpochSecond(BIS), rechte.get(1).bis());
    }

    @Test
    @DisplayName("31mh - eine gestoerte Ablage: GESTOERT im Protokoll, kein Wurf aus dem Befehl")
    void gestoert() {
        Mitgliedsablage kaputt = new Mitgliedsablage() {
            @Override
            public Ergebnis setze(de.freimarken.kern.Mitgliedsbeleg beleg) {
                throw new IllegalStateException("weg");
            }

            @Override
            public List<de.freimarken.kern.Mitgliedsrecht> gueltige(UUID spieler,
                                                                   Instant jetzt) {
                return List.of();
            }

            @Override
            public List<de.freimarken.kern.Mitgliedsrecht> alle(UUID spieler) {
                return List.of();
            }
        };
        new Mitgliedskonsole(kaputt, Set::of, List::of, () -> JETZT, logger)
                .setze(Audience.empty(), "CONSOLE", "FM-1", ANNA,
                        "freimarken.extra.parzellen.2", BIS);
        List<String> schwer = zeilen(Level.SEVERE);
        assertEquals(1, schwer.size());
        assertTrue(schwer.get(0).contains("GESTOERT"), schwer.get(0));
    }

    // === Der Leser ============================================================

    private static Mitgliedschaftsliste.Ergebnis lies(String yaml) {
        YamlConfiguration datei = new YamlConfiguration();
        try {
            datei.loadFromString(yaml);
        } catch (org.bukkit.configuration.InvalidConfigurationException fehler) {
            throw new IllegalStateException(fehler);
        }
        return Mitgliedschaftsliste.ausKonfiguration(datei);
    }

    @Test
    @DisplayName("31mi - mitgliedschaft.stufen: gueltig, leer, doppelt, ungueltig, stiftertafel")
    void leser() {
        var gut = lies("mitgliedschaft:\n  stufen:\n    - { name: foerderer }\n"
                + "    - { name: stifter, erinnerung-tage: 7 }\n"
                + "  stiftertafel: { welt: altfurt }\n");
        assertEquals(List.of(), gut.klagen());
        assertEquals(List.of("foerderer", "stifter"), gut.werte().namen());

        var leer = lies("mitgliedschaft:\n  stufen: []\n");
        assertEquals(1, leer.klagen().size(), leer.klagen().toString());
        assertEquals(Mitgliedswerte.VORGABE, leer.werte());

        var doppelt = lies("mitgliedschaft:\n  stufen:\n    - { name: gold }\n"
                + "    - { name: gold }\n    - { name: Gold }\n    - { name: '' }\n"
                + "    - { titel: x }\n");
        assertEquals(4, doppelt.klagen().size(), doppelt.klagen().toString());
        assertTrue(doppelt.klagen().get(0).contains("[2]") && doppelt.klagen().get(0)
                .contains("doppelt"), doppelt.klagen().get(0));
        assertEquals(List.of("gold"), doppelt.werte().namen());

        var fehlt = lies("andere: 1\n");
        assertEquals(List.of(), fehlt.klagen());
        assertEquals(Mitgliedswerte.VORGABE, fehlt.werte());
    }

    @Test
    @DisplayName("31mj - die Vorgabe der Jar liest sich ohne Klage zu foerderer, stifter")
    void vorgabeDerJar() throws Exception {
        YamlConfiguration jar = new YamlConfiguration();
        try (var strom = MitgliedBahnCTest.class.getResourceAsStream("/config.yml");
             var leser = new java.io.InputStreamReader(strom,
                     java.nio.charset.StandardCharsets.UTF_8)) {
            jar.load(leser);
        }
        var ergebnis = Mitgliedschaftsliste.ausKonfiguration(jar);
        assertEquals(List.of(), ergebnis.klagen());
        assertEquals(List.of("foerderer", "stifter"), ergebnis.werte().namen());
    }

    @Test
    @DisplayName("31mk - die Vorsilben der Weissliste sind dieselben wie in Paper")
    void vorsilben() {
        // Die Weissliste bekommt sie hereingereicht; hier haengt die Probe sie an die
        // EINE Stelle, an der Zutritt und Mitgliedsfrage sie lesen.
        assertEquals("freimarken.welt.", Zutrittsregel.VORSILBE_WELT);
        assertEquals("freimarken.mitgliedsstufe.", Mitgliedsfrage.VORSILBE);
        assertEquals(Zutrittsregel.weltrecht("vogtei"), "freimarken.welt.vogtei");
    }
}
