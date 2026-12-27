package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Der Startlauf nach einem Altfurt-Einspielen [R59]: wann er liest, wann er seinen Stand
 * merkt, und was er sagt, wenn er nicht kann.
 *
 * <p>Der Kern (die Shopwache ohne Spieler) ist hier eine Mitschrift - was er mit einem
 * Schild tut, haelt ShopeinlesungTest. Hier geht es um den Ausloeser und die Zeilen.
 */
@DisplayName("Bundeinlesung: Bundschilder nach einem Altfurt-Einspielen")
class BundeinlesungTest {

    @TempDir
    Path ordner;

    private final List<LogRecord> zeilen = new ArrayList<>();
    private final Logger protokoll = Logger.getAnonymousLogger();
    private final List<String> gelesen = new ArrayList<>();
    private final Set<String> geladen = new HashSet<>();
    private World welt;
    private Shopwache.Einlesung antwort = new Shopwache.Einlesung(3, List.of());
    private int abgebaut;
    private RuntimeException raeumerWirft;
    private String regeln = "r1";
    private int gesichert;

    private static final Bundeinlesung.Ort MARKT =
            new Bundeinlesung.Ort("markt", "altfurt", 0, -53, 28, 60);

    @BeforeEach
    void bauen() {
        protokoll.setUseParentHandlers(false);
        protokoll.addHandler(new Handler() {
            @Override
            public void publish(LogRecord zeile) {
                zeilen.add(zeile);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        welt = (World) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {World.class}, (eigen, methode, werte) ->
                        switch (methode.getName()) {
                            case "isChunkLoaded" -> geladen.contains(werte[0] + "/" + werte[1]);
                            case "loadChunk" -> {
                                assertEquals(false, werte[2],
                                        "der Startlauf erzeugt nie Gelaende");
                                geladen.add(werte[0] + "/" + werte[1]);
                                yield true;
                            }
                            case "save" -> {
                                gesichert++;
                                yield null;
                            }
                            default -> throw new UnsupportedOperationException(
                                    methode.getName());
                        });
    }

    private boolean lauf(List<Bundeinlesung.Ort> orte, List<String> klagen) {
        return Bundeinlesung.beimStart(ordner, orte, klagen, regeln,
                name -> "altfurt".equals(name) ? welt : null,
                (w, x, y, z, r) -> {
                    // Alle Chunks des Kastens muessen VOR dem Lesen geladen sein.
                    for (int cx = (x - r) >> 4; cx <= (x + r) >> 4; cx++) {
                        for (int cz = (z - r) >> 4; cz <= (z + r) >> 4; cz++) {
                            assertTrue(geladen.contains(cx + "/" + cz), cx + "/" + cz);
                        }
                    }
                    gelesen.add(x + " " + y + " " + z + " " + r);
                    return antwort;
                },
                (w, x, y, z, r) -> {
                    // Abgebaut wird VOR dem Lesen und mit geladenen Chunks.
                    assertTrue(geladen.contains((x >> 4) + "/" + (z >> 4)));
                    gelesen.add("raeumen " + x + " " + y + " " + z + " " + r);
                    if (raeumerWirft != null) {
                        throw raeumerWirft;
                    }
                    return abgebaut;
                },
                absage -> "Grund " + absage.anlage().bescheid(), protokoll);
    }

    private void schreibe(String datei, String inhalt) throws Exception {
        Files.writeString(ordner.resolve(datei), inhalt, StandardCharsets.UTF_8);
    }

    private String stand() throws Exception {
        Path datei = ordner.resolve(Bundeinlesung.EIGENER_STAND);
        return Files.isRegularFile(datei)
                ? Files.readString(datei, StandardCharsets.UTF_8).strip() : null;
    }

    private List<String> texte(Level stufe) {
        return zeilen.stream().filter(z -> z.getLevel() == stufe)
                .map(LogRecord::getMessage).toList();
    }

    @Test
    @DisplayName("Neue Bauseite: Chunks geladen, eingelesen, eine Zeile, Stand gemerkt")
    void neueBauseiteWirdEingelesen() throws Exception {
        schreibe(Bundeinlesung.BAUSEITE_STAND, "abc123\n");

        assertTrue(lauf(List.of(MARKT), List.of()));

        assertEquals(List.of("raeumen 0 -53 28 60", "0 -53 28 60"), gelesen);
        assertEquals(64, geladen.size(), "x -4..3 und z -2..5");
        assertEquals(List.of("Bundschilder eingelesen: 3 neu, 0 abgesagt"
                + " (altfurt 0 -53 28 60)"), texte(Level.INFO));
        assertEquals(List.of(), texte(Level.WARNING));
        assertEquals("abc123\nregeln r1", stand());
    }

    @Test
    @DisplayName("Gleicher Stand: nichts gelesen, nichts gesagt")
    void gleicherStandTutNichts() throws Exception {
        schreibe(Bundeinlesung.BAUSEITE_STAND, "abc123\n");
        schreibe(Bundeinlesung.EIGENER_STAND, "abc123\nregeln r1\n");

        assertFalse(lauf(List.of(MARKT), List.of()));

        assertEquals(List.of(), gelesen);
        assertEquals(List.of(), zeilen);
    }

    @Test
    @DisplayName("Ohne bauseite-stand.txt: nichts, auch keine Warnung")
    void ohneBauseiteNichts() throws Exception {
        assertFalse(lauf(List.of(), List.of()));

        assertEquals(List.of(), gelesen);
        assertEquals(List.of(), zeilen);
        assertEquals(null, stand());
    }

    @Test
    @DisplayName("Orte leer bei neuer Bauseite: eine Warnung mit Abhilfe, kein Stand")
    void orteLeerWarnt() throws Exception {
        schreibe(Bundeinlesung.BAUSEITE_STAND, "abc123");

        assertFalse(lauf(List.of(), List.of()));

        List<String> warnungen = texte(Level.WARNING);
        assertEquals(1, warnungen.size(), warnungen.toString());
        assertTrue(warnungen.get(0).contains(Bundeinlesung.PFAD_ORTE)
                && warnungen.get(0).contains("/shop bund einlesen 64"), warnungen.get(0));
        assertEquals(null, stand(), "der naechste Start soll es wieder versuchen");
    }

    @Test
    @DisplayName("Welt fehlt: Warnung, die anderen Orte laufen, aber kein Stand")
    void weltFehlt() throws Exception {
        schreibe(Bundeinlesung.BAUSEITE_STAND, "abc123");

        assertFalse(lauf(List.of(new Bundeinlesung.Ort("weg", "nirgendwo", 0, 0, 0, 8),
                MARKT), List.of()));

        assertEquals(List.of("raeumen 0 -53 28 60", "0 -53 28 60"), gelesen);
        assertTrue(texte(Level.WARNING).get(0).contains("Welt nirgendwo ist nicht geladen"));
        assertEquals(null, stand());
    }

    @Test
    @DisplayName("Absagen: knapp mit Stelle und Grund; eine STOERUNG haelt den Stand zurueck")
    void absagen() throws Exception {
        schreibe(Bundeinlesung.BAUSEITE_STAND, "abc123");
        antwort = new Shopwache.Einlesung(1, List.of(absage(Shopbuch.Bescheid.KEINE_KISTE)));

        assertTrue(lauf(List.of(MARKT), List.of()), "eine gewoehnliche Absage ist ein"
                + " Ergebnis - ein zweiter Lauf saehe dasselbe");
        assertEquals(List.of("Bundschilder eingelesen: 1 neu, 1 abgesagt"
                        + " (altfurt 0 -53 28 60)", "  Absage bei -33/-54/-25: Grund KEINE_KISTE"),
                texte(Level.WARNING));
        assertEquals("abc123\nregeln r1", stand());

        schreibe(Bundeinlesung.BAUSEITE_STAND, "def456");
        antwort = new Shopwache.Einlesung(0, List.of(absage(Shopbuch.Bescheid.GESTOERT)));
        assertFalse(lauf(List.of(MARKT), List.of()));
        assertEquals("abc123\nregeln r1", stand(), "mit stummer Datenbank nichts gemerkt");
    }

    @Test
    @DisplayName("Eine Ruecklieferung aus der Wartungspause loest ebenfalls aus")
    void ruecklieferungLoestAus() throws Exception {
        schreibe(Bundeinlesung.BAUSEITE_STAND, "abc123");
        schreibe(Bundeinlesung.EIGENER_STAND, "abc123");
        schreibe(Bundeinlesung.RUECKGABE_STAND, "rueck1\n");

        assertTrue(lauf(List.of(MARKT), List.of()));
        assertEquals("abc123\nrueck1\nregeln r1", stand());
        assertEquals(2, gelesen.size());

        assertFalse(lauf(List.of(MARKT), List.of()), "dieselbe Ruecklieferung nur einmal");
        assertEquals(2, gelesen.size());
    }

    @Test
    @DisplayName("[26.12.2026] Neue Regeln des Bundesmarkts lesen neu ein - auch vom alten Stand aus")
    void neueRegelnLoesenAus() throws Exception {
        schreibe(Bundeinlesung.BAUSEITE_STAND, "abc123");
        // So steht die Datei auf dem Server: geschrieben, bevor die Regeln dazugehoerten.
        schreibe(Bundeinlesung.EIGENER_STAND, "abc123\n");

        assertTrue(lauf(List.of(MARKT), List.of()));
        assertEquals("abc123\nregeln r1", stand());
        assertFalse(lauf(List.of(MARKT), List.of()), "dieselben Regeln nur einmal");
        assertEquals(2, gelesen.size());

        regeln = "r2";
        assertTrue(lauf(List.of(MARKT), List.of()));
        assertEquals("abc123\nregeln r2", stand());
    }

    @Test
    @DisplayName("[26.12.2026] Gestellte Ankaufpreise stehen in EINER Zeile mit Ware und Preisen")
    void gestelltePreiseStehenDa() throws Exception {
        schreibe(Bundeinlesung.BAUSEITE_STAND, "abc123");
        antwort = new Shopwache.Einlesung(1, List.of(), List.of(
                new Shopwache.Preisstellung("diamond", 24L, 100L),
                new Shopwache.Preisstellung("COAL", 8L, 32L)));

        assertTrue(lauf(List.of(MARKT), List.of()));

        assertEquals("  Ankaufpreise gestellt (2): diamond 24 -> 100, COAL 8 -> 32.",
                texte(Level.INFO).get(1));
        assertEquals(List.of(), texte(Level.WARNING));
        assertEquals(1, gesichert, "sonst zeigte das Schild nach einem Absturz den alten Preis");
    }

    @Test
    @DisplayName("[R59-Pruefung] Ruecklieferung ohne bauseite-stand.txt loest allein aus")
    void ruecklieferungOhneBauseite() throws Exception {
        schreibe(Bundeinlesung.RUECKGABE_STAND, "rueck1\n");

        assertTrue(lauf(List.of(MARKT), List.of()));
        assertEquals("-\nrueck1\nregeln r1", stand());
        assertEquals(2, gelesen.size());

        assertFalse(lauf(List.of(MARKT), List.of()), "dieselbe Ruecklieferung nur einmal");
        assertEquals(2, gelesen.size());
    }

    @Test
    @DisplayName("Eine fehlerhafte Ortszeile: Klage im Protokoll, kein Stand")
    void klageHaeltStandZurueck() throws Exception {
        schreibe(Bundeinlesung.BAUSEITE_STAND, "abc123");

        assertFalse(lauf(List.of(MARKT), List.of("shop.bund-einlesen.orte.b braucht ...")));

        assertEquals(2, gelesen.size(), "die guten Orte laufen trotzdem");
        assertEquals(null, stand());
    }

    @Test
    @DisplayName("Veraltete Bundshops: abgebaut vor dem Lesen, eine Zeile mit der Zahl")
    void veralteteWerdenAbgebaut() throws Exception {
        schreibe(Bundeinlesung.BAUSEITE_STAND, "abc123");
        abgebaut = 2;

        assertTrue(lauf(List.of(MARKT), List.of()));

        assertEquals(List.of("raeumen 0 -53 28 60", "0 -53 28 60"), gelesen);
        assertEquals(List.of("Bundschilder: 2 alte Bundshops abgebaut - ihr Schild fehlt oder"
                        + " lautet anders (altfurt 0 -53 28 60).",
                "Bundschilder eingelesen: 3 neu, 0 abgesagt (altfurt 0 -53 28 60)"),
                texte(Level.INFO));
        assertEquals("abc123\nregeln r1", stand());
    }

    @Test
    @DisplayName("Schweigt die Datenbank beim Abbauen: nicht gelesen, kein Stand")
    void raeumerGestoert() throws Exception {
        schreibe(Bundeinlesung.BAUSEITE_STAND, "abc123");
        raeumerWirft = new IllegalStateException("stumm");

        assertFalse(lauf(List.of(MARKT), List.of()));

        assertEquals(List.of("raeumen 0 -53 28 60"), gelesen,
                "ohne Abbau kein Lesen - sonst behielte ein altes Schild seinen alten Preis");
        assertTrue(texte(Level.WARNING).get(0).contains("Ort markt gescheitert"
                + " (IllegalStateException)"), texte(Level.WARNING).toString());
        assertEquals(null, stand());
    }

    @Test
    @DisplayName("Wirft die Weltsuche: nur dieser Ort faellt aus, kein Absturz des Laufs")
    void weltsucheWirft() throws Exception {
        schreibe(Bundeinlesung.BAUSEITE_STAND, "abc123");

        assertFalse(Bundeinlesung.beimStart(ordner, List.of(
                        new Bundeinlesung.Ort("kaputt", "kaputt", 0, 0, 0, 8), MARKT),
                List.of(), regeln, name -> {
                    if ("kaputt".equals(name)) {
                        throw new IllegalArgumentException("kein Schluessel");
                    }
                    return welt;
                }, (w, x, y, z, r) -> antwort, (w, x, y, z, r) -> 0, absage -> "",
                protokoll));

        assertTrue(texte(Level.WARNING).get(0).contains("Ort kaputt gescheitert"
                + " (IllegalArgumentException)"), texte(Level.WARNING).toString());
        assertEquals(List.of("Bundschilder eingelesen: 3 neu, 0 abgesagt"
                + " (altfurt 0 -53 28 60)"), texte(Level.INFO), "der Markt laeuft trotzdem");
        assertEquals(null, stand());
    }

    @Test
    @DisplayName("Ohne Shops in diesem Lauf: Warnung, kein Stand")
    void ohneShops() throws Exception {
        schreibe(Bundeinlesung.BAUSEITE_STAND, "abc123");

        assertFalse(Bundeinlesung.beimStart(ordner, List.of(MARKT), List.of(), regeln,
                name -> welt, null, null, absage -> "", protokoll));

        assertEquals(1, texte(Level.WARNING).size());
        assertEquals(null, stand());
    }

    @Test
    @DisplayName("Die Orte aus der config.yml: benannt, Radius 1 bis 64, keine Liste")
    void orteLesen() throws Exception {
        YamlConfiguration datei = new YamlConfiguration();
        datei.loadFromString("shop:\n  bund-einlesen:\n    orte:\n"
                + "      markt: {welt: Altfurt, x: 0, y: -53, z: 28, radius: 60}\n"
                + "      zuweit: {welt: altfurt, x: 0, y: 0, z: 0, radius: 65}\n"
                + "      ohnez: {welt: altfurt, x: 0, y: 0, radius: 8}\n"
                + "      leerzeichen: {welt: alt furt, x: 0, y: 0, z: 0, radius: 8}\n"
                + "      doppelpunkt: {welt: 'andere:altfurt', x: 0, y: 0, z: 0, radius: 8}\n"
                + "      lang: {welt: 'freimarken:altfurt', x: 1, y: 2, z: 3, radius: 4}\n");
        List<String> klagen = new ArrayList<>();

        // Ein Weltname, aus dem eigeneWelt keinen NamespacedKey bauen koennte, faellt mit
        // Klage weg - sonst wuerfe der Startlauf; der eigene Namensraum wird abgeschnitten.
        assertEquals(List.of(MARKT, new Bundeinlesung.Ort("lang", "altfurt", 1, 2, 3, 4)),
                Bundeinlesung.orte(datei, klagen));
        assertEquals(4, klagen.size(), klagen.toString());
        assertTrue(klagen.stream().anyMatch(k -> k.contains("orte.leerzeichen.welt 'alt furt'"
                + " ist kein Weltname")), klagen.toString());

        YamlConfiguration liste = new YamlConfiguration();
        liste.loadFromString("shop:\n  bund-einlesen:\n    orte:\n"
                + "      - {welt: altfurt, x: 0, y: -53, z: 28, radius: 60}\n");
        klagen.clear();
        assertEquals(List.of(), Bundeinlesung.orte(liste, klagen));
        assertEquals(1, klagen.size());

        YamlConfiguration leer = new YamlConfiguration();
        leer.loadFromString("shop:\n  bund-einlesen:\n    orte: {}\n");
        klagen.clear();
        assertEquals(List.of(), Bundeinlesung.orte(leer, klagen));
        assertEquals(List.of(), klagen, "die Vorgabe des Jars ist leer und klagt nicht");
    }

    private static Shopwache.Absage absage(Shopbuch.Bescheid bescheid) {
        return new Shopwache.Absage(-33, -54, -25,
                new Shopbuch.Anlage(bescheid, null, null, 0, null, null, 0L), "stone");
    }
}
