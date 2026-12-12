package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bannerform;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Stadtmarke;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Die Freistaedte als neutrale Kartendatei [Plan 15 Zeile 18a, K7; Bahn H42] - ohne
 * Server und ohne Kartenprogramm.
 *
 * <p><b>Der Vertrag mit dem Manager</b> steht in Probe 42h-1 zeichengleich: Dieselbe
 * Datei liest tests/test_bluemap_service.py (42h-Proben) - wer die Form aendert, aendert
 * beide und hebt {@link Stadtkarte#FASSUNG}.
 *
 * <p><b>Eigene Kartenwerte</b> [R3, K7-Fund 6]: Deckkraft, Linie und Bannergroesse kommen
 * aus {@link #KARTE} und nicht aus der ausgelieferten Datei.
 */
@DisplayName("Die Stadtkarte (Datei)")
class StadtkarteTest {

    private static final UUID KASSE_A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID KASSE_B = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    /** Die Kartenwerte dieser Probe: Deckkraft 40, Linie 70, Bannergroesse 3. */
    private static final Kosmetikwerte.Kartenwerte KARTE =
            new Kosmetikwerte.Kartenwerte(true, "#123456", 40, 70, 3);

    private static final Kosmetikwerte.Kartenwerte AUS =
            new Kosmetikwerte.Kartenwerte(false, "#123456", 40, 70, 3);

    private static final Kosmetikposten.Stadtbanner KREUZ = new Kosmetikposten.Stadtbanner(
            "#8c3431", List.of(new Kosmetikposten.Zeichen(Bannerform.KREUZ, "#c6a15b"),
                    new Kosmetikposten.Zeichen(Bannerform.RAND, "#2b2b2b")));

    private static final Kosmetikposten.Stadtbanner STERN = new Kosmetikposten.Stadtbanner(
            "#112233", List.of(new Kosmetikposten.Zeichen(Bannerform.KREIS, "#445566")));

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

    private static Kartenziel.Stadt dorfheim(Optional<Kosmetikposten.Stadtbanner> banner) {
        return new Kartenziel.Stadt(new Stadtmarke(KASSE_B, "dorfheim", -288, -576, -32,
                -320, -161, -449, "#9aa5ab", banner, 0),
                List.of("dorfheim - 0 Stadtbuerger"));
    }

    private static Kartenziel.Stand stand(Kosmetikwerte.Kartenwerte werte,
                                          Kartenziel.Stadt... staedte) {
        return new Kartenziel.Stand(werte, "Freistaedte", List.of(staedte));
    }

    private static String inhalt(Kartenziel.Stand stand) {
        return Stadtkarte.inhalt(stand, "freimarken:freistaedte", banner -> "banner.png",
                wappen -> "wappen.png", NIE);
    }

    /** Eine Karte in einem Probenordner; geschrieben wird sofort, im selben Faden. */
    private static Stadtkarte karte(Path ordner, List<String> klagen, AtomicBoolean laeuft) {
        Logger protokoll = Logger.getAnonymousLogger();
        protokoll.setUseParentHandlers(false);
        protokoll.addHandler(new Handler() {
            @Override
            public void publish(LogRecord satz) {
                klagen.add(satz.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return new Stadtkarte(ordner, "freimarken:freistaedte", Runnable::run, laeuft::get,
                protokoll);
    }

    @Test
    @DisplayName("42h-1 - der Vertrag: je Stadt die Flaeche bis zur Feldkante, mit Banner ein Symbol in der Mitte - zeichengleich")
    void vertrag() {
        String erwartet = "{\n"
                + "  \"fassung\": 1,\n"
                + "  \"dimension\": \"freimarken:freistaedte\",\n"
                + "  \"ebene\": \"freimarken-freistaedte\",\n"
                + "  \"name\": \"Freistaedte\",\n"
                + "  \"an\": true,\n"
                + "  \"hoehe\": 63.0,\n"
                + "  \"deckkraft\": 0.4,\n"
                + "  \"linie\": 0.7,\n"
                + "  \"staedte\": [\n"
                + "    {\"id\": \"stadt-00000000-0000-0000-0000-00000000000a\", \"name\":"
                + " \"carastadt\", \"detail\": \"carastadt - 2 Stadtbuerger\", \"x1\": 864,"
                + " \"z1\": 1152, \"x2\": 1120, \"z2\": 1408, \"farbe\": \"#395948\","
                + " \"symbol\": {\"id\": \"banner-00000000-0000-0000-0000-00000000000a\","
                + " \"bild\": \"banner.png\", \"x\": 991.5, \"z\": 1279.5, \"anker_x\": "
                + (Bannerform.BREITE * 3 / 2) + ", \"anker_y\": " + (Bannerform.HOEHE * 3)
                + "}},\n"
                + "    {\"id\": \"stadt-00000000-0000-0000-0000-00000000000b\", \"name\":"
                + " \"dorfheim\", \"detail\": \"dorfheim - 0 Stadtbuerger\", \"x1\": -288,"
                + " \"z1\": -576, \"x2\": -32, \"z2\": -320, \"farbe\": \"#9aa5ab\"}\n"
                + "  ]\n"
                + "}\n";
        assertEquals(erwartet, inhalt(stand(KARTE, carastadt(), dorfheim(Optional.empty()))));
    }

    @Test
    @DisplayName("42h-2 - das Detail maskieren wir, jede Zeile fuer sich; den Namen roh (der Manager maskiert ihn); JSON-Zeichen maskiert")
    void maskiert() {
        Kartenziel.Stadt boese = new Kartenziel.Stadt(new Stadtmarke(KASSE_A,
                "<b>x</b> & \"y\"", 0, 0, 256, 256, 127, 127, "#395948", Optional.empty(), 0),
                List.of("<i>eins</i>", "zwei & \"drei\""));

        String text = inhalt(stand(KARTE, boese));

        String rueck = String.valueOf((char) 92);
        assertTrue(text.contains("\"name\": \"<b>x</b> & " + rueck + "\"y" + rueck + "\"\""),
                text);
        assertTrue(text.contains("\"detail\": \"&lt;i&gt;eins&lt;/i&gt;<br>zwei &amp;"
                + " &quot;drei&quot;\""), text);
        assertEquals("\"a" + rueck + rueck + "b" + rueck + "u000a" + rueck + "\"\"",
                Stadtkarte.json("a" + rueck + "b\n\""));
    }

    @Test
    @DisplayName("42h-3 - karte.an false: die Datei sagt an false und traegt keine Stadt")
    void aus() {
        String text = inhalt(stand(AUS, carastadt()));
        assertTrue(text.contains("\"an\": false,"), text);
        assertTrue(text.endsWith("\"staedte\": []\n}\n"), text);
        assertFalse(text.contains("carastadt"), text);
    }

    @Test
    @DisplayName("42h-4 - ein Bannerfehler kostet nur das Symbol DIESER Stadt: ihre Flaeche und jede andere Stadt stehen")
    void bannerfehler() {
        List<String> gescheitert = new ArrayList<>();
        String text = Stadtkarte.inhalt(stand(KARTE, carastadt(), dorfheim(Optional.of(STERN))),
                "freimarken:freistaedte", banner -> {
                    if (banner.equals(KREUZ)) {
                        throw new IllegalStateException("kaputt");
                    }
                    return "stern.png";
                }, wappen -> "wappen.png", (stadt, wurf) -> gescheitert.add(stadt.marke().name()));
        assertEquals(List.of("carastadt"), gescheitert);
        assertTrue(text.contains("\"x1\": 864"), "die Flaeche von carastadt steht");
        assertFalse(text.contains("banner-00000000-0000-0000-0000-00000000000a"), text);
        assertTrue(text.contains("\"bild\": \"stern.png\""), "dorfheim behaelt sein Symbol");
    }

    @Test
    @DisplayName("42h-5 - schreiben: Datei und Bannerbild entstehen; gleicher Inhalt wird nicht neu geschrieben; ein aelterer Stand nach einem neueren gilt nicht")
    void schreibt(@TempDir Path ordner) throws Exception {
        List<String> klagen = new ArrayList<>();
        Stadtkarte karte = karte(ordner, klagen, new AtomicBoolean(true));
        AtomicInteger gescheitert = new AtomicInteger();

        karte.schreibe(stand(KARTE, carastadt()), 2, gescheitert::incrementAndGet);
        Path datei = ordner.resolve(Stadtkarte.DATEI);
        String erst = Files.readString(datei, StandardCharsets.UTF_8);
        assertTrue(erst.contains("carastadt"), erst);
        try (var bilder = Files.list(ordner.resolve(Stadtkarte.BILDER))) {
            assertEquals(1, bilder.filter(p -> p.toString().endsWith(".png")).count(),
                    "ein Bannerbild");
        }

        karte.schreibe(stand(KARTE, dorfheim(Optional.empty())), 1,
                gescheitert::incrementAndGet);
        assertEquals(erst, Files.readString(datei, StandardCharsets.UTF_8),
                "der aeltere Stand 1 nach Stand 2 gilt nicht");

        assertFalse(Stadtkarte.schreibeWennAnders(datei, erst), "gleicher Inhalt: nichts");
        assertTrue(Stadtkarte.schreibeWennAnders(datei, erst + " "), "anderer Inhalt: ja");
        assertEquals(0, gescheitert.get());
        assertEquals(List.of(), klagen);
    }

    @Test
    @DisplayName("42h-6 - scheitert das Schreiben, erfaehrt es der Lauf, und die Klage kommt einmal je Ort und Fehlertyp")
    void scheitert(@TempDir Path tmp) throws Exception {
        Path ordner = tmp.resolve("karte");
        Files.writeString(ordner, "eine Datei, kein Ordner");
        List<String> klagen = new ArrayList<>();
        Stadtkarte karte = karte(ordner, klagen, new AtomicBoolean(true));
        AtomicInteger gescheitert = new AtomicInteger();

        karte.schreibe(stand(KARTE, carastadt()), 1, gescheitert::incrementAndGet);
        karte.schreibe(stand(KARTE, carastadt()), 2, gescheitert::incrementAndGet);

        assertEquals(2, gescheitert.get(), "der Lauf erfaehrt es jedes Mal");
        assertEquals(1, klagen.size(), "die Klage kommt einmal: " + klagen);
        assertTrue(klagen.get(0).contains("die Ebene"), klagen.get(0));
    }

    @Test
    @DisplayName("42h-7 - nach beende schreibt keiner mehr")
    void beendet(@TempDir Path ordner) {
        Stadtkarte karte = karte(ordner, new ArrayList<>(), new AtomicBoolean(true));
        karte.beende();
        karte.zeige(stand(KARTE, carastadt()), () -> { });
        assertFalse(Files.exists(ordner.resolve(Stadtkarte.DATEI)));
    }

    @Test
    @DisplayName("42h-8 - angemeldet ist sie, solange das Kartenprogramm auf dem Server laeuft; ein Wurf heisst nein")
    void angemeldet(@TempDir Path ordner) {
        AtomicBoolean laeuft = new AtomicBoolean(false);
        Stadtkarte karte = karte(ordner, new ArrayList<>(), laeuft);
        assertFalse(karte.angemeldet());
        laeuft.set(true);
        assertTrue(karte.angemeldet());
        Stadtkarte wirft = new Stadtkarte(ordner, "x:y", Runnable::run, () -> {
            throw new IllegalStateException("weg");
        }, Logger.getAnonymousLogger());
        assertFalse(wirft.angemeldet());
    }
}
