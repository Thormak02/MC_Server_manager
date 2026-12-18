package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Einheit;
import de.freimarken.kern.Weltregel;
import de.freimarken.kern.Weltregelwerte;
import de.freimarken.kern.Zustaendigkeit;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * [R50 G50] Hochwald-Sicherungen gegen Kolben und Fluessigkeit von aussen: die
 * Grenzregeln der Weltwache kennen die gesicherten Felder als zweite Besitzquelle, und das
 * Neuladen sagt, dass das Blockbuch nicht neuladbar ist.
 */
@DisplayName("G50: Hochwald gegen Kolben und Fluessigkeit, Blockbuch nicht neuladbar")
class HochwaldGrenzeBahnG50Test {

    private static final String HOCHWALD = "freimarken:hochwald";
    private static final int FELD = 16;

    private World hochwald;
    private final List<String> gemeldet = new ArrayList<>();
    /** Gesicherte Felder (fx/fz) und ihre Nummer - zwei verschiedene Felder, zwei Einheiten. */
    private final Map<String, Integer> gesichert = new java.util.HashMap<>();
    private boolean gestoert;

    @BeforeEach
    void vorher() {
        Serverprobe.einmalSetzen();
        Serverprobe.keineWeltenMehr();
        gemeldet.clear();
        gesichert.clear();
        gestoert = false;
        hochwald = Serverprobe.welt(HOCHWALD);
        gesichert.put("2/2", 1); // x 32..47, z 32..47
        gesichert.put("3/2", 2); // x 48..63, z 32..47 - Nachbarfeld, anderer Eigentuemer
    }

    private Optional<Einheit> sicherung(String welt, int x, int z) {
        if (!HOCHWALD.equals(welt)) {
            return Optional.empty();
        }
        if (gestoert) {
            throw new IllegalStateException("Die Hochwald-Sicherungen sind nicht geladen");
        }
        Integer nummer = gesichert.get(Math.floorDiv(x, FELD) + "/" + Math.floorDiv(z, FELD));
        return nummer == null ? Optional.empty() : Optional.of(new Einheit("sicherung", nummer));
    }

    private Weltwache wache(Weltregel... fuerDenHochwald) {
        Weltregelwerte werte = new Weltregelwerte(Set.of(), Map.of(HOCHWALD,
                fuerDenHochwald.length == 0 ? Set.of()
                        : EnumSet.of(fuerDenHochwald[0], fuerDenHochwald)));
        Weltwache.Besitzschutz besitz = new Weltwache.Besitzschutz() {
            @Override
            public Set<Weltregel> regeln() {
                return Set.of();
            }

            @Override
            public Zustaendigkeit ausserhalb(String weltschluessel) {
                return HOCHWALD.equals(weltschluessel) ? (w, x, z) -> sicherung(w, x, z)
                        : null;
            }
        };
        Logger protokoll = Logger.getLogger("HochwaldGrenzeG50Probe");
        protokoll.setUseParentHandlers(false);
        for (Handler alter : protokoll.getHandlers()) {
            protokoll.removeHandler(alter);
        }
        protokoll.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                gemeldet.add(satz.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return new Weltwache(() -> werte, Map.of(), besitz, protokoll);
    }

    private Location in(int x, int z) {
        return new Location(hochwald, x, 64, z);
    }

    private Block block(int x, int z) {
        return hochwald.getBlockAt(x, 64, z);
    }

    @Test
    @DisplayName("G50-1 Fluessigkeit von aussen in ein gesichertes Feld wird abgewiesen, hinaus nicht")
    void fluessigkeitVonAussen() {
        Weltwache wache = wache(Weltregel.FLUESSIGKEIT);

        assertTrue(wache.uebergriff(in(10, 40), in(40, 40)), "Freibau -> Sicherung");
        assertFalse(wache.uebergriff(in(40, 40), in(10, 40)), "Sicherung -> Freibau");
        assertFalse(wache.uebergriff(in(40, 40), in(41, 40)), "innerhalb desselben Feldes");
        assertFalse(wache.uebergriff(in(10, 40), in(11, 40)), "Freibau -> Freibau");
        assertTrue(wache.uebergriff(in(50, 40), in(46, 40)),
                "aus dem Nachbarfeld eines ANDEREN Eigentuemers");
    }

    @Test
    @DisplayName("G50-2 Kolben von aussen schiebt in die Sicherung, zieht heraus - abgewiesen")
    void kolbenVonAussen() {
        Weltwache wache = wache(Weltregel.KOLBEN);

        // Kolben im Freibau (x 31), Block auf der Grenze (x 32) ist schon gesichert.
        assertTrue(wache.kolbenUeberschreitet(block(30, 40), List.of(block(31, 40)),
                BlockFace.EAST), "der bewegte Block wandert in das Feld hinein");
        assertTrue(wache.kolbenUeberschreitet(block(30, 40), List.of(block(32, 40)),
                BlockFace.EAST), "der bewegte Block steht schon im Feld");
        // Ziehen: Kolben draussen, der Block im Feld kommt heraus (Richtung = zum Kolben).
        assertTrue(wache.kolbenUeberschreitet(block(30, 40), List.of(block(33, 40)),
                BlockFace.WEST), "ein Block des Feldes wird ueber die Grenze gezogen");
        // Nachbarfeld eines anderen Eigentuemers.
        assertTrue(wache.kolbenUeberschreitet(block(50, 40), List.of(block(47, 40)),
                BlockFace.WEST), "aus Feld 3/2 in Feld 2/2");
    }

    @Test
    @DisplayName("G50-3 Im selben Feld und im Freibau bleibt der Kolben erlaubt")
    void kolbenImSelbenFeld() {
        Weltwache wache = wache(Weltregel.KOLBEN);

        assertFalse(wache.kolbenUeberschreitet(block(40, 40), List.of(block(41, 40),
                block(42, 40)), BlockFace.EAST), "alles im Feld 2/2");
        assertFalse(wache.kolbenUeberschreitet(block(10, 10), List.of(block(11, 10)),
                BlockFace.EAST), "alles im Freibau");
        // Ein Kolben im Feld, dessen Bewegung das Feld nicht verlaesst.
        assertFalse(wache.kolbenUeberschreitet(block(45, 40), List.of(block(46, 40)),
                BlockFace.NORTH), "innerhalb, Richtung bleibt im Feld");
    }

    @Test
    @DisplayName("G50-4 Ohne die Regel in weltregeln fragt die Wache den Hochwald nicht")
    void ohneRegelKeineSperre() {
        Weltwache wache = wache();

        assertFalse(wache.kolbenUeberschreitet(block(30, 40), List.of(block(31, 40)),
                BlockFace.EAST), "hochwald: [] ist der Schalter");
        assertFalse(wache.anGrenzenGreift(in(10, 10), Weltregel.KOLBEN));
        assertFalse(wache.anGrenzenGreift(in(10, 10), Weltregel.FLUESSIGKEIT));
    }

    @Test
    @DisplayName("G50-5 Ablage gestoert: streng abgebrochen, eine gedrosselte Klage mit Fehlertyp")
    void stoerungIstStreng() {
        Weltwache wache = wache(Weltregel.FLUESSIGKEIT);
        gestoert = true;

        for (int i = 0; i < 20; i++) {
            assertTrue(wache.uebergriff(in(10, 40), in(40, 40)));
        }
        assertEquals(1, gemeldet.size(), "gedrosselt: " + gemeldet);
        assertTrue(gemeldet.get(0).contains("IllegalStateException"), gemeldet.get(0));
    }

    @Test
    @DisplayName("G50-6 Hochwaldwache.alsZustaendigkeit ist EIN Objekt - kein Lambda je Ereignis")
    void zustaendigkeitIstEinObjekt() {
        Hochwaldwache wache = new Hochwaldwache(null, HOCHWALD,
                Sprachprobe.spracheAusDemJar());
        assertSame(wache.alsZustaendigkeit(), wache.alsZustaendigkeit());
    }

    @Test
    @DisplayName("G50-7 Die Jar fuehrt hochwald mit kolben und fluessigkeit")
    void jarVorgabe() throws Exception {
        try (InputStream strom = getClass().getClassLoader().getResourceAsStream("config.yml")) {
            assertNotNull(strom);
            YamlConfiguration datei = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(strom, StandardCharsets.UTF_8));
            Set<Weltregel> regeln = EnumSet.noneOf(Weltregel.class);
            for (String name : datei.getStringList("weltregeln.welten.hochwald")) {
                Weltregel regel = Weltregel.ausSchluessel(name);
                assertNotNull(regel, name);
                regeln.add(regel);
            }
            assertEquals(EnumSet.of(Weltregel.KOLBEN, Weltregel.FLUESSIGKEIT), regeln,
                    "nur die zwei Grenzregeln - Explosion, Feuer und Wesen schuetzt"
                            + " weltschutz.besitz");
            // Die Farmwelten daneben bleiben frei.
            for (String welt : List.of("kornmark", "vogtei", "stollenberg")) {
                assertEquals(List.of(), datei.getStringList("weltregeln.welten." + welt), welt);
            }
        }
    }

    @Test
    @DisplayName("G50-8 Beide Zuhoerer fragen die Grenzregel - und nur die Weltwache entscheidet")
    void zuhoererSindAngeschlossen() {
        // QUELLTEXTZUSAGE ([[regel-ohne-anschluss]]): die Rechnung ist ohne Server gepruefte,
        // ihre Aufrufer sind Bukkit-Ereignisse - fehlt der Aufruf, ist alles gruen und tot.
        String wache = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("Weltwache.java"))
                .findFirst().orElseThrow(() -> new AssertionError("Weltwache.java fehlt")));
        assertTrue(wache.contains("wer = besitz.ausserhalb(schluessel);"),
                "uebergriff kennt die zweite Besitzquelle nicht - Hochwald ist wieder offen");
        assertTrue(wache.contains("kolbenUeberschreitet(ereignis.getBlock(), ereignis.getBlocks(),"),
                "der Kolbenzuhoerer ruft die Rechnung nicht");
        assertTrue(wache.contains("uebergriff(ereignis.getBlock().getLocation(),"),
                "der Fliesszuhoerer ruft den Uebergriff nicht");
    }

    @Test
    @DisplayName("G50-11 Der Leser nimmt kolben/fluessigkeit im Hochwald nur heraus, wenn er ihn nicht kennt")
    void leserKenntDenHochwald() {
        YamlConfiguration datei = yaml("hochwald:\n  sicherung:\n    welt: hochwald\n"
                + "weltregeln:\n  regeln: []\n  welten:\n"
                + "    hochwald: [kolben, fluessigkeit]\n    kornmark: [kolben]\n");
        Set<String> namen = Set.of("hochwald", "kornmark", "markstadt");
        Blockbuchliste.Schluesselmacher macher = name -> "freimarken:" + name;
        Set<String> bauwelten = Set.of("freimarken:markstadt");

        // OHNE den Zusatz: die alte Gestalt - die Zeile klagt und wirkt nie.
        var alt = Weltregelliste.ausKonfiguration(datei, namen, macher, bauwelten);
        assertFalse(alt.werte().greift("freimarken:hochwald", Weltregel.KOLBEN));
        assertEquals(2, alt.klagen().size(), alt.klagen().toString());

        // MIT dem Zusatz: der Hochwald behaelt beide, die Farmwelt daneben verliert ihre.
        Set<String> mit = Weltregelliste.mitHochwald(bauwelten, datei, macher);
        assertTrue(mit.contains("freimarken:hochwald") && mit.contains("freimarken:markstadt"),
                mit.toString());
        var neu = Weltregelliste.ausKonfiguration(datei, namen, macher, mit);
        assertTrue(neu.werte().greift("freimarken:hochwald", Weltregel.KOLBEN));
        assertTrue(neu.werte().greift("freimarken:hochwald", Weltregel.FLUESSIGKEIT));
        assertFalse(neu.werte().greift("freimarken:kornmark", Weltregel.KOLBEN),
                "eine Farmwelt ohne Besitz bleibt wirkungslos und wird beklagt");
        assertEquals(1, neu.klagen().size(), neu.klagen().toString());
        // Eine LEERE Menge heisst "nicht bekannt": nichts erfinden.
        assertEquals(Set.of(), Weltregelliste.mitHochwald(Set.of(), datei, macher));
        // Der Hochwald in der Datei umbenannt: der Zusatz folgt hochwald.sicherung.welt.
        YamlConfiguration anders = yaml("hochwald:\n  sicherung:\n    welt: urwald\n");
        assertTrue(Weltregelliste.mitHochwald(bauwelten, anders, macher)
                .contains("freimarken:urwald"));
    }

    @Test
    @DisplayName("G50-12 Das Plugin gibt dem Leser die Bauwelten MIT dem Hochwald")
    void pluginRuftMitHochwald() {
        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow(() -> new AssertionError("FreimarkenPlugin.java fehlt")));
        assertTrue(plugin.contains("Weltregelliste.mitHochwald(bauwelten, getConfig(),"
                        + " this::weltschluessel)"),
                "ohne den Zusatz klagt der Leser ueber hochwald und nimmt kolben und"
                        + " fluessigkeit heraus - die Weltwache bekaeme sie nie");
    }

    // === Blockbuch: nicht neuladbar =========================================

    private static YamlConfiguration yaml(String text) {
        YamlConfiguration datei = new YamlConfiguration();
        try {
            datei.loadFromString(text);
        } catch (org.bukkit.configuration.InvalidConfigurationException fehler) {
            throw new AssertionError(fehler);
        }
        return datei;
    }

    @Test
    @DisplayName("G50-9 Blockbuch: gleicher Stand schweigt, Aenderung nennt 'nicht neuladbar: blockbuch'")
    void blockbuchHinweis() {
        YamlConfiguration start = yaml("blockbuch:\n  aufbewahrung-tage: 30\n"
                + "  taten: [setzen, abbauen]\n  welten:\n    markstadt: [setzen]\n"
                + "wirtschaft:\n  x: 1\n");
        Map<String, Object> stand = Blockbuchstand.abbild(start);
        assertFalse(stand.isEmpty());

        // Ein anderer Abschnitt aendert sich: keine Zeile.
        assertEquals(List.of(), Blockbuchstand.hinweis(stand, yaml(
                "blockbuch:\n  aufbewahrung-tage: 30\n  taten: [setzen, abbauen]\n"
                        + "  welten:\n    markstadt: [setzen]\nwirtschaft:\n  x: 2\n")));
        // Gleiche Datei: keine Zeile.
        assertEquals(List.of(), Blockbuchstand.hinweis(stand, start));

        // Frist geaendert, Liste erweitert, Schluessel entfernt: eine Zeile je Neuladen.
        List<String> zeile = Blockbuchstand.hinweis(stand, yaml(
                "blockbuch:\n  aufbewahrung-tage: 60\n  taten: [setzen, abbauen, benutzen]\n"
                        + "  welten:\n    markstadt: [setzen]\n"));
        assertEquals(1, zeile.size());
        assertTrue(zeile.get(0).startsWith("nicht neuladbar: blockbuch - 2 Schluessel"),
                zeile.get(0));
        assertTrue(zeile.get(0).contains("Neustart"), zeile.get(0));
        // Der Abschnitt faellt ganz weg: jeder Schluessel zaehlt als abweichend.
        List<String> weg = Blockbuchstand.hinweis(stand, yaml("wirtschaft:\n  x: 1\n"));
        assertEquals(1, weg.size());
        assertTrue(weg.get(0).contains("3 Schluessel"), weg.get(0));
    }

    @Test
    @DisplayName("G50-10 Blockbuch: Stand beim Start wird gemerkt, das Neuladen fragt ihn")
    void blockbuchVerdrahtet() {
        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow(() -> new AssertionError("FreimarkenPlugin.java fehlt")));
        assertTrue(plugin.contains("blockbuchstart = Blockbuchstand.abbild(getConfig());"),
                "beim Start wird der Stand nicht gemerkt - das Neuladen verglich mit nichts");
        assertTrue(plugin.contains("geaendert.addAll(Blockbuchstand.hinweis(blockbuchstart,"
                        + " getConfig()));"),
                "das Neuladen fragt den Stand nicht - die Aenderung bliebe stumm");
    }

    @Test
    @DisplayName("G50-14 Ein Werfer mit Eimer an der Feldgrenze wird abgewiesen - kein Eimer und eigenes Feld nicht")
    void werferMitEimer() {
        Weltwache wache = wache(Weltregel.FLUESSIGKEIT);

        // Werfer im Freibau (x 31), Ziel x 32 liegt schon im gesicherten Feld.
        assertTrue(wache.eimerUeberschreitet(block(31, 40), Material.LAVA_BUCKET,
                BlockFace.EAST), "Lava in das Feld");
        assertTrue(wache.eimerUeberschreitet(block(31, 40), Material.WATER_BUCKET,
                BlockFace.EAST), "Wasser in das Feld");
        assertTrue(wache.eimerUeberschreitet(block(31, 40), Material.BUCKET,
                BlockFace.EAST), "Abschoepfen im Feld");
        assertTrue(wache.eimerUeberschreitet(block(31, 40), Material.COD_BUCKET,
                BlockFace.EAST), "Fischeimer setzt Wasser in das Feld");
        assertTrue(wache.eimerUeberschreitet(block(31, 40), Material.AXOLOTL_BUCKET,
                BlockFace.EAST), "Axolotleimer setzt Wasser in das Feld");
        assertFalse(wache.eimerUeberschreitet(block(31, 40), Material.MILK_BUCKET,
                BlockFace.EAST), "Milch setzt nichts");
        assertFalse(wache.eimerUeberschreitet(block(31, 40), Material.STONE,
                BlockFace.EAST), "kein Eimer");
        assertFalse(wache.eimerUeberschreitet(block(40, 40), Material.LAVA_BUCKET,
                BlockFace.EAST), "im selben Feld");
        assertFalse(wache.eimerUeberschreitet(block(32, 40), Material.LAVA_BUCKET,
                BlockFace.WEST), "aus dem Feld hinaus");
        assertFalse(wache().eimerUeberschreitet(block(31, 40), Material.LAVA_BUCKET,
                BlockFace.EAST), "ohne die Regel in weltregeln");
        String quelle = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("Weltwache.java"))
                .findFirst().orElseThrow(() -> new AssertionError("Weltwache.java fehlt")));
        assertTrue(quelle.contains("public void beimAusgeben(BlockDispenseEvent ereignis)")
                        && quelle.contains("eimerUeberschreitet(ereignis.getBlock()"),
                "der Werferzuhoerer ruft die Rechnung nicht");
    }

    @Test
    @DisplayName("G50-13 Zwei Felder EINES Eigentuemers sind keine Grenze - das Feld eines anderen schon")
    void zweiFelderEinEigentuemer() {
        de.freimarken.kern.SpeicherKasse kasse = new de.freimarken.kern.SpeicherKasse(100_000L);
        java.util.UUID anna = Spielerprobe.kennungAus(1);
        java.util.UUID bert = Spielerprobe.kennungAus(2);
        kasse.eroeffne(anna);
        kasse.eroeffne(bert);
        de.freimarken.kern.Hochwaldbuch buch = new de.freimarken.kern.Hochwaldbuch(
                new de.freimarken.kern.SpeicherSicherungen(), kasse,
                new de.freimarken.kern.Speicherzug(),
                () -> new de.freimarken.kern.Hochwaldwerte(true, 5_000L, 3, 16, 0), 16);
        buch.lade();
        assertTrue(buch.sichern(HOCHWALD, anna, 5, 5, 1_000, 1_000).erteilt());
        assertTrue(buch.sichern(HOCHWALD, anna, 21, 5, 1_000, 1_000).erteilt());
        assertTrue(buch.sichern(HOCHWALD, bert, 37, 5, 1_000, 1_000).erteilt());
        Hochwaldwache hw = new Hochwaldwache(buch, HOCHWALD, Sprachprobe.spracheAusDemJar());
        Weltwache.Besitzschutz besitz = new Weltwache.Besitzschutz() {
            @Override
            public Set<Weltregel> regeln() {
                return Set.of();
            }

            @Override
            public Zustaendigkeit ausserhalb(String weltschluessel) {
                return HOCHWALD.equals(weltschluessel) ? hw.alsZustaendigkeit() : null;
            }
        };
        Weltwache wache = new Weltwache(() -> new Weltregelwerte(Set.of(), Map.of(HOCHWALD,
                EnumSet.of(Weltregel.FLUESSIGKEIT, Weltregel.KOLBEN))), Map.of(), besitz,
                Logger.getLogger("HochwaldGrenzeG50Probe13"));

        assertFalse(wache.uebergriff(in(15, 5), in(16, 5)),
                "Annas Feld 0 -> Annas Feld 1: ihr eigener Wasserlauf");
        assertFalse(wache.uebergriff(in(16, 5), in(15, 5)));
        assertFalse(wache.kolbenUeberschreitet(block(15, 5), List.of(block(16, 5)),
                BlockFace.EAST), "und ihre Kolbentuer");
        assertTrue(wache.uebergriff(in(31, 5), in(32, 5)), "Annas Feld -> Berts Feld");
        assertTrue(wache.uebergriff(in(100, 5), in(20, 5)), "Freibau -> Annas Feld");
    }
}
