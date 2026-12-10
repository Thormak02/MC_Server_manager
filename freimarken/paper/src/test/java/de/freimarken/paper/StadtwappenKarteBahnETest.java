package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.bluecolored.bluemap.api.AssetStorage;
import de.bluecolored.bluemap.api.markers.MarkerSet;
import de.bluecolored.bluemap.api.markers.POIMarker;
import de.freimarken.kern.Bannerform;
import de.freimarken.kern.Feldgrenze;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikattrappe;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.SpeicherGrundstuecke;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtkasse;
import de.freimarken.kern.Stadtmarke;
import de.freimarken.kern.Wappen;
import de.freimarken.kern.Warpverzeichnis;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das Stadtwappen auf der Karte [09.12.2026, E16]: Vorrang vor dem Stadtbanner an der EINEN
 * Stelle in {@link Stadtkarte#ebene}, der Zwischenspeicher je Kasse im {@link Kartenlauf}
 * (einmal gelesen, ueber wappenNeu erneuert, ueber wappenWeg weg) und der Anschluss im Plugin.
 */
@DisplayName("Stadtwappen auf der Karte (Bahn E16)")
class StadtwappenKarteBahnETest {

    private static final String STADTWELT = "freimarken:freistaedte";
    private static final UUID ANNA = Spielerprobe.kennungAus(1);
    private static final UUID BERT = Spielerprobe.kennungAus(2);
    private static final UUID KASSE = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    private static final Kosmetikwerte.Kartenwerte KARTE =
            new Kosmetikwerte.Kartenwerte(true, "#123456", 40, 70, 3);

    private static final Kosmetikwerte WERTE = new Kosmetikwerte(List.of(
            new Kosmetikposten("kartenfarbe-probe", Kosmetikart.KARTENFARBE, 4L,
                    Map.of(), new Kosmetikposten.Kartenfarbe("#2a4b6c"))),
            Kosmetikwerte.VORGABE.anzeige(), Kosmetikwerte.VORGABE.spur(),
            Kosmetikwerte.VORGABE.feuerwerk(), KARTE);

    private static final Kosmetikposten.Stadtbanner KREUZ = new Kosmetikposten.Stadtbanner(
            "#8c3431", List.of(new Kosmetikposten.Zeichen(Bannerform.KREUZ, "#c6a15b")));

    private static final Wappen ROT = Wappen.nurGrund("red");
    private static final Wappen ROT_KREUZ = Wappen.nurGrund("red")
            .mitZeichen(Bannerform.KREUZ, "yellow");

    private static final BiConsumer<Kartenziel.Stadt, Throwable> NIE = (stadt, fehler) -> {
        throw new AssertionError("das Symbol von " + stadt.marke().name() + " ging nicht",
                fehler);
    };

    /** Ein Ziel, das jeden Stand mitschreibt. */
    private static final class Zielprobe implements Kartenziel {

        private final List<Stand> gezeigt = new ArrayList<>();

        @Override
        public void zeige(Stand stand, Runnable gescheitert) {
            gezeigt.add(stand);
        }

        @Override
        public void beende() {
        }

        @Override
        public boolean angemeldet() {
            return true;
        }
    }

    private Freistadtbuch buch;
    private Zielprobe ziel;
    private Kartenlauf lauf;
    private List<LogRecord> protokolliert;
    /** Das Stadtwappen je Kasse, wie die Wappenrolle es fuehrte. */
    private Map<UUID, Wappen> rolle;
    /** Jede Lesung des Lesers, in Reihenfolge. */
    private List<UUID> gelesen;
    private RuntimeException leserWirft;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        buch = new Freistadtbuch(Feldgrenze.freistaedte(), new SpeicherLager(),
                new SpeicherKasse(10_000_000L), new Stadtkasse(new SpeicherKasse(0L)),
                Warpverzeichnis.ausWelten(List.of("altfurt", "freistaedte")),
                new Wirtschaftsstand(Wirtschaftswerte.VORGABE), new Kosmetikattrappe(),
                new Speicherzug());
        buch.gibGrundstuecke(new SpeicherGrundstuecke());
        ziel = new Zielprobe();
        protokolliert = new ArrayList<>();
        Logger protokoll = Logger.getAnonymousLogger();
        protokoll.setUseParentHandlers(false);
        protokoll.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                protokolliert.add(satz);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        lauf = new Kartenlauf(buch, new Kosmetikattrappe(), () -> WERTE,
                Sprachprobe.spracheAusDemJar(), ziel, STADTWELT, protokoll);
        rolle = new HashMap<>();
        gelesen = new ArrayList<>();
        leserWirft = null;
        lauf.gibWappen(kasse -> {
            gelesen.add(kasse);
            if (leserWirft != null) {
                throw leserWirft;
            }
            return Optional.ofNullable(rolle.get(kasse));
        });
    }

    private Parzelle gegruendet(String name, UUID wer) {
        return buch.gruende(STADTWELT, wer, name, 99).stadt().orElseThrow();
    }

    private Optional<Wappen> zuletzt(int stadt) {
        return ziel.gezeigt.get(ziel.gezeigt.size() - 1).staedte().get(stadt).wappen();
    }

    private static Kartenziel.Stadt stadt(Optional<Kosmetikposten.Stadtbanner> banner,
                                          Optional<Wappen> wappen) {
        return new Kartenziel.Stadt(new Stadtmarke(KASSE, "carastadt", 864, 1152, 1120, 1408,
                991, 1279, "#395948", banner, 2), List.of("carastadt"), wappen);
    }

    private static MarkerSet ebene(Kartenziel.Stadt stadt) {
        return Stadtkarte.ebene(new Kartenziel.Stand(KARTE, "Freistaedte", List.of(stadt)),
                banner -> "banner.png", wappen -> "wappen-" + wappen.normalform() + ".png",
                NIE);
    }

    @Test
    @DisplayName("31ua-30 - Karte: Stadtwappen VOR Stadtbanner unter derselben Kennung; ohne"
            + " Wappen das Banner, ohne beides nur die Flaeche")
    void vorrang() {
        String symbol = "banner-" + KASSE;

        MarkerSet beides = ebene(stadt(Optional.of(KREUZ), Optional.of(ROT)));
        assertEquals(2, beides.getMarkers().size(), "Flaeche und EIN Symbol");
        assertEquals("wappen-red|.png", ((POIMarker) beides.get(symbol)).getIconAddress());

        MarkerSet nurWappen = ebene(stadt(Optional.empty(), Optional.of(ROT)));
        assertEquals("wappen-red|.png", ((POIMarker) nurWappen.get(symbol)).getIconAddress());

        MarkerSet nurBanner = ebene(stadt(Optional.of(KREUZ), Optional.empty()));
        assertEquals("banner.png", ((POIMarker) nurBanner.get(symbol)).getIconAddress());

        MarkerSet leer = ebene(stadt(Optional.empty(), Optional.empty()));
        assertEquals(1, leer.getMarkers().size(), "nur die Flaeche");
        assertFalse(leer.getMarkers().containsKey(symbol));
    }

    @Test
    @DisplayName("31ua-31 - das Wappenbild heisst nach Fingerabdruck und Groesse, wird einmal"
            + " geschrieben und ist ein PNG")
    void wappenbild() {
        Bildablage ablage = new Bildablage();
        String name = "freimarken-wappen-" + ROT_KREUZ.fingerabdruck() + "-2.png";

        assertEquals("assets/" + name, Stadtkarte.bildadresse(ablage, ROT_KREUZ, 2));
        assertEquals("assets/" + name, Stadtkarte.bildadresse(ablage, ROT_KREUZ, 2));
        assertEquals(List.of(name), ablage.geschrieben, "ein zweites Mal nicht geschrieben");
        byte[] png = ablage.dateien.get(name);
        assertEquals(List.of(0x89, 0x50, 0x4e, 0x47), List.of(png[0] & 0xff, png[1] & 0xff,
                png[2] & 0xff, png[3] & 0xff), "eine PNG-Datei");
    }

    @Test
    @DisplayName("31ua-32 - Stand: das Wappen steht im Stand; ein neues Wappen ueber wappenNeu"
            + " aendert ihn, und der Takt schreibt")
    void neuesWappenAendertDenStand() {
        Parzelle anna = gegruendet("annastadt", ANNA);
        assertTrue(lauf.jetzt(false));
        assertEquals(Optional.empty(), zuletzt(0));

        // Die Rolle traegt ein - ohne Erneuerung sieht der Takt es nicht (Zwischenspeicher).
        rolle.put(anna.kasse(), ROT);
        assertFalse(lauf.imTakt(), "gemerkt ist: kein Wappen");

        lauf.wappenNeu(anna.kasse());
        assertTrue(lauf.imTakt(), "das neue Wappen aendert den Stand");
        assertEquals(Optional.of(ROT), zuletzt(0));

        rolle.put(anna.kasse(), ROT_KREUZ);
        lauf.wappenNeu(anna.kasse());
        assertTrue(lauf.imTakt(), "ein geaendertes Wappen ebenso");
        assertEquals(Optional.of(ROT_KREUZ), zuletzt(0));
    }

    @Test
    @DisplayName("31ua-33 - Stadtende/Verfall ueber wappenWeg: das Wappen geht von der Karte,"
            + " dort steht wieder Banner bzw. nichts")
    void wappenWeg() {
        Parzelle anna = gegruendet("annastadt", ANNA);
        rolle.put(anna.kasse(), ROT);
        assertTrue(lauf.jetzt(false));
        assertEquals(Optional.of(ROT), zuletzt(0));

        lauf.wappenWeg(anna.kasse());
        assertTrue(lauf.imTakt(), "ohne Wappen ein anderer Stand");
        assertEquals(Optional.empty(), zuletzt(0));
        assertEquals(1, gelesen.size(), "wappenWeg liest nicht nach");
    }

    @Test
    @DisplayName("31ua-34 - 100 Kartenlaeufe (Takt und erzwungen) = EINE Lesung je Kasse, auch"
            + " fuer die Stadt OHNE Wappen")
    void einmalJeKasse() {
        Parzelle anna = gegruendet("annastadt", ANNA);
        Parzelle bert = gegruendet("bertstadt", BERT);
        rolle.put(anna.kasse(), ROT);

        for (int i = 0; i < 100; i++) {
            lauf.jetzt(i % 10 == 0);
        }

        assertEquals(2, gelesen.size(), gelesen.toString());
        assertEquals(java.util.Set.of(anna.kasse(), bert.kasse()), java.util.Set.copyOf(gelesen));
        assertEquals(Optional.of(ROT), zuletzt(0));
        assertEquals(Optional.empty(), zuletzt(1));
    }

    @Test
    @DisplayName("31ua-35 - wirft der Leser: kein Wurf, das Banner bleibt, EINE Klage mit Typ,"
            + " und der naechste Lauf liest erneut")
    void leserWirft() {
        Parzelle anna = gegruendet("annastadt", ANNA);
        rolle.put(anna.kasse(), ROT);
        leserWirft = new IllegalStateException("Datenbank weg");

        assertTrue(lauf.jetzt(false), "die Karte geht trotzdem hinaus");
        assertEquals(Optional.empty(), zuletzt(0));
        lauf.jetzt(true);
        List<String> klagen = protokolliert.stream().map(LogRecord::getMessage)
                .filter(satz -> satz.contains("Stadtwappen")).toList();
        assertEquals(1, klagen.size(), "eine Klage");
        assertTrue(klagen.get(0).contains("IllegalStateException"), klagen.get(0));

        leserWirft = null;
        assertTrue(lauf.imTakt(), "nichts gemerkt - jetzt gelesen");
        assertEquals(Optional.of(ROT), zuletzt(0));
        assertEquals(3, gelesen.size());
    }

    @Test
    @DisplayName("31ua-36 - Anschluss: das Plugin gibt dem Kartenlauf den Leser, erneuert nach"
            + " dem Eintrag und nimmt das Wappen beim Stadtende weg")
    void anschluss() {
        String plugin = Quellen.text(Quellen.alle().stream()
                .filter(d -> d.getFileName().toString().equals("FreimarkenPlugin.java"))
                .findFirst().orElseThrow());
        assertEquals(1, Quellen.zaehle(plugin, "kartenlauf.gibWappen(kasse -> rolle.eingetragen("
                + "kasse)"));
        assertEquals(1, Quellen.zaehle(plugin, ".filter(eintrag -> \"stadt\".equals("
                + "eintrag.art()))"));
        assertEquals(1, Quellen.zaehle(plugin, "stadtmenue.gibWappen(wappenbuch,"
                + " sprache::goldmark, this::stadtwappenNeu,"));
        assertEquals(1, Quellen.zaehle(plugin, "lauf.wappenNeu(kasse);"));
        assertEquals(1, Quellen.zaehle(plugin, "lauf.wappenWeg(kasse);"));
        assertEquals(0, Quellen.zaehle(plugin, "stadtmenue.gibWappen(wappenbuch,"
                + " sprache::goldmark, kasse -> { },"));
    }

    /** Eine Bildablage im Speicher. */
    private static final class Bildablage implements AssetStorage {

        private final Map<String, byte[]> dateien = new HashMap<>();
        private final List<String> geschrieben = new ArrayList<>();

        @Override
        public OutputStream writeAsset(String name) {
            geschrieben.add(name);
            return new ByteArrayOutputStream() {
                @Override
                public void close() {
                    dateien.put(name, toByteArray());
                }
            };
        }

        @Override
        public Optional<InputStream> readAsset(String name) {
            return Optional.empty();
        }

        @Override
        public boolean assetExists(String name) {
            return dateien.containsKey(name);
        }

        @Override
        public String getAssetUrl(String name) {
            return "assets/" + name;
        }

        @Override
        public void deleteAsset(String name) {
            dateien.remove(name);
        }
    }
}
