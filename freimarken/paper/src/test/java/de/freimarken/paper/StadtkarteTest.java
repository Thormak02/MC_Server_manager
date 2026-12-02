package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flowpowered.math.vector.Vector2d;
import de.bluecolored.bluemap.api.AssetStorage;
import de.bluecolored.bluemap.api.BlueMapAPI;
import de.bluecolored.bluemap.api.BlueMapMap;
import de.bluecolored.bluemap.api.BlueMapWorld;
import de.bluecolored.bluemap.api.RenderManager;
import de.bluecolored.bluemap.api.WebApp;
import de.bluecolored.bluemap.api.markers.MarkerSet;
import de.bluecolored.bluemap.api.markers.POIMarker;
import de.bluecolored.bluemap.api.markers.ShapeMarker;
import de.bluecolored.bluemap.api.math.Color;
import de.bluecolored.bluemap.api.plugin.Plugin;
import de.freimarken.kern.Bannerform;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Stadtmarke;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Freistaedte auf BlueMap - mit den ECHTEN Klassen der Schnittstelle und ohne Server
 * [Plan 15 Zeile 18a, K7].
 *
 * <p>BlueMap selbst laeuft hier nicht: Die Schnittstelle, die es beim Start hereingibt, ist
 * eine Probe, und ihre Karten sind Stellvertreter mit einer echten Ablage fuer Ebenen.
 * Gebaut werden die Marker aber mit den Klassen, die auch der Server benutzt - eine Probe
 * gegen nachgebaute Klassen prueft die Nachbauten.
 *
 * <p><b>Eigene Kartenwerte</b> [R3, K7-Fund 6]: Deckkraft, Linie und Bannergroesse kommen
 * hier aus {@link #KARTE} und nicht aus der ausgelieferten Datei - wer die Vorgabe aendert,
 * aendert nichts an dem, was diese Proben pruefen.
 */
@DisplayName("Die Stadtkarte")
class StadtkarteTest {

    private static final UUID KASSE_A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID KASSE_B = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    /** Die Kartenwerte dieser Probe: Deckkraft 40, Linie 70, Bannergroesse 3. */
    private static final Kosmetikwerte.Kartenwerte KARTE =
            new Kosmetikwerte.Kartenwerte(true, "#123456", 40, 70, 3);

    private static final Kosmetikposten.Stadtbanner KREUZ = new Kosmetikposten.Stadtbanner(
            "#8c3431", List.of(new Kosmetikposten.Zeichen(Bannerform.KREUZ, "#c6a15b"),
                    new Kosmetikposten.Zeichen(Bannerform.RAND, "#2b2b2b")));

    /** Ein zweites Banner - fuer die Probe, in der nur EINES nicht geht. */
    private static final Kosmetikposten.Stadtbanner STERN = new Kosmetikposten.Stadtbanner(
            "#112233", List.of(new Kosmetikposten.Zeichen(Bannerform.KREIS, "#445566")));

    /** Fuer Proben, in denen kein Banner scheitern darf. */
    private static final java.util.function.BiConsumer<Kartenziel.Stadt, Throwable> NIE =
            (stadt, fehler) -> {
                throw new AssertionError("das Banner von " + stadt.marke().name()
                        + " ging nicht", fehler);
            };

    private static Kartenziel.Stadt carastadt() {
        return new Kartenziel.Stadt(new Stadtmarke(KASSE_A, "carastadt", 864, 1152, 1120,
                1408, 991, 1279, "#395948", Optional.of(KREUZ), 2),
                List.of("carastadt - 2 Stadtbuerger"));
    }

    private static Kartenziel.Stadt dorfheim() {
        return new Kartenziel.Stadt(new Stadtmarke(KASSE_B, "dorfheim", -288, -576, -32,
                -320, -161, -449, "#9aa5ab", Optional.empty(), 0),
                List.of("dorfheim - 0 Stadtbuerger"));
    }

    /** Dorfheim MIT Banner - ein zweites, anderes. */
    private static Kartenziel.Stadt dorfheimMitStern() {
        return new Kartenziel.Stadt(new Stadtmarke(KASSE_B, "dorfheim", -288, -576, -32,
                -320, -161, -449, "#9aa5ab", Optional.of(STERN), 0),
                List.of("dorfheim - 0 Stadtbuerger"));
    }

    private static Kartenziel.Stand stand(Kosmetikwerte.Kartenwerte werte,
                                          Kartenziel.Stadt... staedte) {
        return new Kartenziel.Stand(werte, "Freistaedte", List.of(staedte));
    }

    @Test
    @DisplayName("1 - je Stadt eine Flaeche bis zur Feldkante, mit Banner ein Symbol in der Mitte")
    void markerGebaut() {
        MarkerSet ebene = Stadtkarte.ebene(stand(KARTE, carastadt(), dorfheim()),
                banner -> "maps/welt/assets/kreuz.png", NIE);

        assertEquals("Freistaedte", ebene.getLabel());
        assertTrue(ebene.isToggleable(), "die Ebene laesst sich ausschalten");
        assertFalse(ebene.isDefaultHidden(), "und ist zu Beginn zu sehen");
        assertEquals(Set.of("stadt-00000000-0000-0000-0000-00000000000a",
                        "banner-00000000-0000-0000-0000-00000000000a",
                        "stadt-00000000-0000-0000-0000-00000000000b"),
                ebene.getMarkers().keySet());

        ShapeMarker flaeche = (ShapeMarker) ebene.get(
                "stadt-00000000-0000-0000-0000-00000000000a");
        assertEquals(new Vector2d(864, 1152), flaeche.getShape().getMin());
        assertEquals(new Vector2d(1120, 1408), flaeche.getShape().getMax());
        assertEquals(63f, flaeche.getShapeY(), "einen Block ueber dem Boden der Freistaedte");
        assertFalse(flaeche.isDepthTestEnabled(), "kein Haus verdeckt die Flaeche");
        assertEquals(List.of(0x39, 0x59, 0x48), farbe(flaeche.getFillColor()));
        assertEquals(0.40f, flaeche.getFillColor().getAlpha(), 0.0001f, "deckkraft 40");
        assertEquals(List.of(0x39, 0x59, 0x48), farbe(flaeche.getLineColor()));
        assertEquals(0.70f, flaeche.getLineColor().getAlpha(), 0.0001f, "linie 70");
        assertEquals("carastadt", flaeche.getLabel());
        assertEquals("carastadt - 2 Stadtbuerger", flaeche.getDetail());

        POIMarker banner = (POIMarker) ebene.get(
                "banner-00000000-0000-0000-0000-00000000000a");
        assertEquals(991.5, banner.getPosition().getX());
        assertEquals(63.0, banner.getPosition().getY());
        assertEquals(1279.5, banner.getPosition().getZ());
        assertEquals("maps/welt/assets/kreuz.png", banner.getIconAddress());
        assertEquals(30, banner.getAnchor().getX(), "Fusspunkt mittig: 20 * 3 / 2");
        assertEquals(120, banner.getAnchor().getY(), "Fusspunkt unten: 40 * 3");

        ShapeMarker dorf = (ShapeMarker) ebene.get(
                "stadt-00000000-0000-0000-0000-00000000000b");
        assertEquals(new Vector2d(-288, -576), dorf.getShape().getMin());
        assertEquals(new Vector2d(-32, -320), dorf.getShape().getMax());
        assertEquals(List.of(0x9a, 0xa5, 0xab), farbe(dorf.getFillColor()));
    }

    @Test
    @DisplayName("2 - das Detail maskieren wir, jede Zeile fuer sich; die Beschriftung maskiert BlueMap - nicht doppelt")
    void maskiert() {
        // GEMESSEN an bluemap-api 2.8.2: Marker.setLabel ersetzt & < > selbst, das Detail
        // nimmt es, wie es kommt. Die Erwartung der Beschriftung ist darum EINMAL
        // maskiert (die Anfuehrungszeichen laesst BlueMap stehen) - kaeme sie schon
        // maskiert herein, stuende hier &amp;lt;.
        Kartenziel.Stadt boese = new Kartenziel.Stadt(new Stadtmarke(KASSE_A,
                "<b>x</b> & 'y'", 0, 0, 256, 256, 127, 127, "#395948", Optional.of(KREUZ), 0),
                List.of("<i>eins</i>", "zwei & \"drei\""));

        MarkerSet ebene = Stadtkarte.ebene(stand(KARTE, boese), banner -> "bild.png", NIE);

        ShapeMarker flaeche = (ShapeMarker) ebene.get(
                "stadt-00000000-0000-0000-0000-00000000000a");
        assertEquals("&lt;b&gt;x&lt;/b&gt; &amp; 'y'", flaeche.getLabel());
        assertEquals("&lt;i&gt;eins&lt;/i&gt;<br>zwei &amp; &quot;drei&quot;",
                flaeche.getDetail(), "der Umbruch ist der einzige Tag - und den setzt das"
                        + " Programm");
        POIMarker banner = (POIMarker) ebene.get(
                "banner-00000000-0000-0000-0000-00000000000a");
        assertEquals("&lt;b&gt;x&lt;/b&gt; &amp; 'y'", banner.getLabel());
        assertEquals("&lt;i&gt;eins&lt;/i&gt;<br>zwei &amp; &quot;drei&quot;",
                banner.getDetail());
    }

    @Test
    @DisplayName("3 - ohne laufendes BlueMap kein Wurf und nichts geschrieben; der Start erzwingt")
    void ohneBlueMap() {
        List<String> erzwungen = new ArrayList<>();
        Stadtkarte karte = new Stadtkarte("freistaedte", Runnable::run,
                () -> erzwungen.add("jetzt"), protokoll(new ArrayList<>()));
        Kartenprobe probe = new Kartenprobe("freistaedte");

        karte.zeige(stand(KARTE, carastadt()), () -> erzwungen.add("gescheitert"));
        assertEquals(Map.of(), probe.ebenen, "BlueMap laeuft nicht - nichts geschrieben");

        karte.beimStart().accept(probe.api());
        assertEquals(List.of("jetzt"), erzwungen, "der Start von BlueMap ruft den Lauf");
        karte.zeige(stand(KARTE, carastadt()), () -> erzwungen.add("gescheitert"));
        assertEquals(Set.of(Stadtkarte.EBENE), probe.ebenen.keySet());
        assertEquals(Set.of("stadt-00000000-0000-0000-0000-00000000000a",
                        "banner-00000000-0000-0000-0000-00000000000a"),
                probe.ebenen.get(Stadtkarte.EBENE).getMarkers().keySet());

        karte.beimEnde().accept(probe.api());
        karte.zeige(stand(KARTE, dorfheim()), () -> erzwungen.add("gescheitert"));
        assertTrue(probe.ebenen.get(Stadtkarte.EBENE).getMarkers().containsKey(
                        "stadt-00000000-0000-0000-0000-00000000000a"),
                "nach dem Ende von BlueMap wird nicht mehr geschrieben");
        assertEquals(List.of("jetzt"), erzwungen, "und nichts davon ist ein Scheitern");
    }

    @Test
    @DisplayName("4 - karte.an false nimmt die Ebene weg; ein aelterer Stand nach einem neueren gilt nicht")
    void ausUndReihenfolge() {
        Stadtkarte karte = new Stadtkarte("freistaedte", Runnable::run, () -> { },
                protokoll(new ArrayList<>()));
        Kartenprobe probe = new Kartenprobe("freistaedte");
        karte.beimStart().accept(probe.api());

        karte.schreibe(stand(KARTE, carastadt(), dorfheim()), 2L, () -> { });
        karte.schreibe(stand(KARTE, dorfheim()), 1L, () -> { });
        assertEquals(3, probe.ebenen.get(Stadtkarte.EBENE).getMarkers().size(),
                "Stand 1 kam nach Stand 2 an und wurde verworfen");

        karte.schreibe(stand(new Kosmetikwerte.Kartenwerte(false, "#123456", 40, 70, 3),
                carastadt()), 3L, () -> { });
        assertEquals(Map.of(), probe.ebenen, "aus heisst: die Ebene ist weg");
    }

    @Test
    @DisplayName("5 - kennt BlueMap die Welt nicht, bleibt die Ebene leer - und die Klage kommt einmal")
    void weltUnbekannt() {
        List<LogRecord> zeilen = new ArrayList<>();
        Stadtkarte karte = new Stadtkarte("freistaedte", Runnable::run, () -> { },
                protokoll(zeilen));
        Kartenprobe probe = new Kartenprobe("eine-andere-welt");
        karte.beimStart().accept(probe.api());

        karte.zeige(stand(KARTE, carastadt()), () -> { });
        karte.zeige(stand(KARTE, dorfheim()), () -> { });

        assertEquals(Map.of(), probe.ebenen);
        List<String> klagen = klagen(zeilen);
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).contains("kennt die Welt der Freistaedte nicht"),
                klagen.get(0));
    }

    @Test
    @DisplayName("6 - das Bannerbild wird geschrieben, wenn es fehlt, und sonst nur gefunden")
    void bildadresse() {
        Bildablage ablage = new Bildablage();

        assertEquals("assets/freimarken-banner-02e62b95-2.png",
                Stadtkarte.bildadresse(ablage, KREUZ, 2));
        assertEquals(List.of("freimarken-banner-02e62b95-2.png"), ablage.geschrieben);
        byte[] png = ablage.dateien.get("freimarken-banner-02e62b95-2.png");
        assertEquals(List.of(0x89, 0x50, 0x4e, 0x47), List.of(png[0] & 0xff, png[1] & 0xff,
                png[2] & 0xff, png[3] & 0xff), "eine PNG-Datei");

        assertEquals("assets/freimarken-banner-02e62b95-2.png",
                Stadtkarte.bildadresse(ablage, KREUZ, 2));
        assertEquals(List.of("freimarken-banner-02e62b95-2.png"), ablage.geschrieben,
                "ein zweites Mal wird nicht geschrieben");
    }

    @Test
    @DisplayName("7 - beende nimmt die Ebene von jeder Karte")
    void beende() {
        Stadtkarte karte = new Stadtkarte("freistaedte", Runnable::run, () -> { },
                protokoll(new ArrayList<>()));
        Kartenprobe probe = new Kartenprobe("freistaedte");
        karte.beimStart().accept(probe.api());
        karte.zeige(stand(KARTE, carastadt()), () -> { });
        probe.ebenen.put("fremd", new MarkerSet("fremd"));

        karte.beende();

        assertEquals(Set.of("fremd"), probe.ebenen.keySet(), "nur unsere Ebene geht");
        karte.zeige(stand(KARTE, carastadt()), () -> { });
        assertEquals(Set.of("fremd"), probe.ebenen.keySet(), "danach schreibt sie nichts");
    }

    @Test
    @DisplayName("8 - ein Bannerfehler kostet nur das Symbol DIESER Stadt: ihre Flaeche und jede andere Stadt stehen")
    void bannerfehlerJeStadt() {
        // [R3, K7-Fund 2] Bis R3 flog ein unschreibbares Bild aus der ganzen Ebene heraus -
        // auch die Flaechen ohne Banner blieben alt, und eine aufgegebene Stadt stand weiter
        // auf der Karte. Zwei Staedte MIT Banner, und nur eines geht nicht: So zeigt sich,
        // dass der Fang je Stadt sitzt und nicht um die ganze Schleife.
        List<String> gescheitert = new ArrayList<>();
        MarkerSet ebene = Stadtkarte.ebene(stand(KARTE, carastadt(), dorfheimMitStern()),
                banner -> {
                    if (banner.equals(KREUZ)) {
                        throw new java.io.UncheckedIOException(new java.io.IOException(
                                "Ordner nicht beschreibbar"));
                    }
                    return "stern.png";
                },
                (stadt, fehler) -> gescheitert.add(stadt.marke().name() + " "
                        + fehler.getClass().getSimpleName()));

        assertEquals(Set.of("stadt-00000000-0000-0000-0000-00000000000a",
                        "stadt-00000000-0000-0000-0000-00000000000b",
                        "banner-00000000-0000-0000-0000-00000000000b"),
                ebene.getMarkers().keySet(), "carastadt ohne Symbol, sonst alles");
        assertEquals(List.of("carastadt UncheckedIOException"), gescheitert);

        // DIE GEGENRICHTUNG: Geht das Bild, steht das Symbol, und niemand hoert davon.
        MarkerSet ganz = Stadtkarte.ebene(stand(KARTE, carastadt(), dorfheimMitStern()),
                banner -> "bild.png", NIE);
        assertEquals(4, ganz.getMarkers().size(), ganz.getMarkers().keySet().toString());
    }

    @Test
    @DisplayName("9 - scheitert das Schreiben, erfaehrt es der Lauf, und die Klage kommt einmal je Ort und Fehlertyp")
    void scheiternGehtZurueckUndKlagtEinmal() {
        // [R3, K7-Fund 2] Das Schreiben laeuft nebenher; der Lauf hat den Stand schon
        // gemerkt und schriebe bei gleichem Stand nie wieder. Darum meldet die Karte ein
        // Scheitern zurueck - und klagt trotzdem nicht jede Minute.
        List<LogRecord> zeilen = new ArrayList<>();
        Stadtkarte karte = new Stadtkarte("freistaedte", Runnable::run, () -> { },
                protokoll(zeilen));
        Kartenprobe probe = new Kartenprobe("freistaedte");
        karte.beimStart().accept(probe.api());
        probe.bilder.schreibenWirft = new java.io.UncheckedIOException(
                new java.io.IOException("Ordner nicht beschreibbar"));
        List<String> gemeldet = new ArrayList<>();

        karte.zeige(stand(KARTE, carastadt(), dorfheim()), () -> gemeldet.add("1"));
        karte.zeige(stand(KARTE, carastadt(), dorfheim()), () -> gemeldet.add("2"));

        assertEquals(List.of("1", "2"), gemeldet, "jedes Scheitern geht an den Lauf");
        assertEquals(Set.of("stadt-00000000-0000-0000-0000-00000000000a",
                        "stadt-00000000-0000-0000-0000-00000000000b"),
                probe.ebenen.get(Stadtkarte.EBENE).getMarkers().keySet(),
                "die Flaechen stehen trotzdem");
        List<String> klagen = klagen(zeilen);
        assertEquals(1, klagen.size(), "EINE Klage fuer zwei Takte: " + klagen);
        assertTrue(klagen.get(0).contains("das Banner von carastadt")
                        && klagen.get(0).contains("UncheckedIOException"),
                "mit Stadt und Typ: " + klagen.get(0));

        // Es geht wieder: das Symbol steht, nichts wird gemeldet - und ein neuer Fehler
        // danach ist wieder eine Klage wert.
        probe.bilder.schreibenWirft = null;
        karte.zeige(stand(KARTE, carastadt(), dorfheim()), () -> gemeldet.add("3"));
        assertEquals(List.of("1", "2"), gemeldet);
        assertTrue(probe.ebenen.get(Stadtkarte.EBENE).getMarkers().containsKey(
                "banner-00000000-0000-0000-0000-00000000000a"));
        probe.ebenenWirft = new IllegalStateException("Karte gesperrt");
        karte.zeige(stand(KARTE, carastadt(), dorfheim()), () -> gemeldet.add("4"));
        karte.zeige(stand(KARTE, carastadt(), dorfheim()), () -> gemeldet.add("5"));
        assertEquals(List.of("1", "2", "4", "5"), gemeldet);
        klagen = klagen(zeilen);
        assertEquals(2, klagen.size(), klagen.toString());
        assertTrue(klagen.get(1).contains("die Ebene")
                        && klagen.get(1).contains("IllegalStateException: Karte gesperrt"),
                klagen.get(1));
    }

    @Test
    @DisplayName("10 - beende wartet ein laufendes Schreiben ab; danach setzt keines die Ebene wieder")
    void beendeWartetAufDasSchreiben() throws InterruptedException {
        // [R3, K7-Fund 5] Das Schreiben haengt mitten in der Ebene (beim Bild); ein
        // Abschalten in genau diesem Augenblick nahm die Ebene weg, und das Schreiben setzte
        // sie danach wieder ein. Mit EINEM Monitor wartet das Abschalten.
        Stadtkarte karte = new Stadtkarte("freistaedte", Runnable::run, () -> { },
                protokoll(new ArrayList<>()));
        Kartenprobe probe = new Kartenprobe("freistaedte");
        karte.beimStart().accept(probe.api());
        CountDownLatch imBild = new CountDownLatch(1);
        CountDownLatch weiter = new CountDownLatch(1);
        probe.vorDemBild = () -> {
            imBild.countDown();
            try {
                weiter.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException unterbrochen) {
                Thread.currentThread().interrupt();
            }
        };
        Thread schreiber = new Thread(() -> karte.zeige(stand(KARTE, carastadt()), () -> { }));
        schreiber.start();
        assertTrue(imBild.await(5, TimeUnit.SECONDS), "das Schreiben haengt beim Bild");

        Thread abschalten = new Thread(karte::beende);
        abschalten.start();
        abschalten.join(300);
        boolean wartete = abschalten.isAlive();
        weiter.countDown();
        schreiber.join(5_000);
        abschalten.join(5_000);

        assertTrue(wartete, "beende lief am laufenden Schreiben vorbei");
        assertEquals(Map.of(), probe.ebenen, "nach dem Abschalten steht keine Ebene mehr");
    }

    @Test
    @DisplayName("11 - angemeldet ist sie nur, solange BlueMap laeuft und die Welt eine Karte hat")
    void angemeldet() {
        // [R3, K7-Fund 4] Daran haengt, ob Stadtschmuck zu kaufen ist.
        Stadtkarte karte = new Stadtkarte("freistaedte", Runnable::run, () -> { },
                protokoll(new ArrayList<>()));
        Kartenprobe probe = new Kartenprobe("freistaedte");
        assertFalse(karte.angemeldet(), "BlueMap hat noch nicht gestartet");

        karte.beimStart().accept(probe.api());
        assertTrue(karte.angemeldet(), "BlueMap laeuft und kennt die Welt mit einer Karte");

        karte.beimEnde().accept(probe.api());
        assertFalse(karte.angemeldet(), "BlueMap ist gegangen");

        Stadtkarte fremd = new Stadtkarte("freistaedte", Runnable::run, () -> { },
                protokoll(new ArrayList<>()));
        fremd.beimStart().accept(new Kartenprobe("eine-andere-welt").api());
        assertFalse(fremd.angemeldet(), "BlueMap kennt die Welt der Freistaedte nicht");

        Stadtkarte ohneKarte = new Stadtkarte("freistaedte", Runnable::run, () -> { },
                protokoll(new ArrayList<>()));
        Kartenprobe leer = new Kartenprobe("freistaedte");
        leer.ohneKarten = true;
        ohneKarte.beimStart().accept(leer.api());
        assertFalse(ohneKarte.angemeldet(), "die Welt hat keine Karte");

        karte.beimStart().accept(probe.api());
        karte.beende();
        assertFalse(karte.angemeldet(), "abgeschaltet");
    }

    // ------------------------------------------------------------------ die Proben

    private static List<Integer> farbe(Color farbe) {
        return List.of(farbe.getRed(), farbe.getGreen(), farbe.getBlue());
    }

    private static List<String> klagen(List<LogRecord> zeilen) {
        return zeilen.stream().filter(z -> z.getLevel() == Level.WARNING)
                .map(LogRecord::getMessage).toList();
    }

    private static Logger protokoll(List<LogRecord> zeilen) {
        Logger protokoll = Logger.getAnonymousLogger();
        protokoll.setUseParentHandlers(false);
        protokoll.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                zeilen.add(satz);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return protokoll;
    }

    /** Eine Ablage fuer Bilder, die mitschreibt, was geschrieben wurde. */
    private static final class Bildablage implements AssetStorage {

        private final Map<String, byte[]> dateien = new HashMap<>();
        private final List<String> geschrieben = new ArrayList<>();

        /** Was beim Schreiben eines Bildes geworfen wird - {@code null}, wenn nichts. */
        private RuntimeException schreibenWirft;

        @Override
        public OutputStream writeAsset(String name) {
            geschrieben.add(name);
            if (schreibenWirft != null) {
                throw schreibenWirft;
            }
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

    /**
     * BlueMap im Kleinen: eine Welt mit EINER Karte, deren Ebenen in einer echten Karte
     * liegen. Die Welt wird nur unter ihrem Namen gefunden.
     */
    private static final class Kartenprobe {

        private final Map<String, MarkerSet> ebenen = new LinkedHashMap<>();
        private final String weltname;
        private final BlueMapMap karte;
        private final Bildablage bilder = new Bildablage();

        /** Was beim Griff nach den Ebenen geworfen wird - {@code null}, wenn nichts. */
        private RuntimeException ebenenWirft;

        /** Was geschieht, bevor die Ablage der Bilder herausgegeben wird. */
        private Runnable vorDemBild = () -> { };

        /** Ob die Welt OHNE Karte dasteht. */
        private boolean ohneKarten;

        Kartenprobe(String weltname) {
            this.weltname = weltname;
            this.karte = (BlueMapMap) Proxy.newProxyInstance(
                    StadtkarteTest.class.getClassLoader(), new Class<?>[] {BlueMapMap.class},
                    (selbst, methode, argumente) -> switch (methode.getName()) {
                        case "getMarkerSets" -> {
                            if (ebenenWirft != null) {
                                throw ebenenWirft;
                            }
                            yield ebenen;
                        }
                        case "getAssetStorage" -> {
                            vorDemBild.run();
                            yield bilder;
                        }
                        case "getId" -> "probekarte";
                        default -> throw new UnsupportedOperationException(methode.getName());
                    });
        }

        BlueMapAPI api() {
            BlueMapWorld welt = (BlueMapWorld) Proxy.newProxyInstance(
                    StadtkarteTest.class.getClassLoader(), new Class<?>[] {BlueMapWorld.class},
                    (selbst, methode, argumente) -> switch (methode.getName()) {
                        case "getMaps" -> ohneKarten ? List.of() : List.of(karte);
                        case "getId" -> weltname;
                        default -> throw new UnsupportedOperationException(methode.getName());
                    });
            return new BlueMapAPI() {
                @Override
                public RenderManager getRenderManager() {
                    throw new UnsupportedOperationException();
                }

                @Override
                public WebApp getWebApp() {
                    throw new UnsupportedOperationException();
                }

                @Override
                public Plugin getPlugin() {
                    throw new UnsupportedOperationException();
                }

                @Override
                public Collection<BlueMapMap> getMaps() {
                    return ohneKarten ? List.of() : List.of(karte);
                }

                @Override
                public Collection<BlueMapWorld> getWorlds() {
                    return List.of(welt);
                }

                @Override
                public Optional<BlueMapWorld> getWorld(Object gesucht) {
                    return weltname.equals(gesucht) ? Optional.of(welt) : Optional.empty();
                }

                @Override
                public Optional<BlueMapMap> getMap(String id) {
                    return Optional.empty();
                }

                @Override
                public String getBlueMapVersion() {
                    return "5.29";
                }
            };
        }
    }
}
