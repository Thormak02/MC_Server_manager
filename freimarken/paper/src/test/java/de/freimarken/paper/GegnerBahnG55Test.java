package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Gegnerbuch;
import de.freimarken.kern.Gegnertopf;
import de.freimarken.kern.Gegnerwerte;
import de.freimarken.kern.SpeicherGegner;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Kleinkram Gegner [18.12.2026, R55 Bahn G55]: Das Ei-Podest wird schon beim Start und bei
 * {@code /freimarken neuladen} geprueft (nicht erst beim Erstsieg), und der Drachen-Merker
 * fuer /termine und die Drachenwartin vergisst einen lebenden Drachen nicht mehr, nur weil
 * niemand im Ende ist (die Arena entladen).
 */
@DisplayName("Kleinkram Gegner (Bahn G55)")
class GegnerBahnG55Test {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    /** Samstag, 19.12.2026, 20:30 Ortszeit - im Fenster (60 Minuten). */
    private static final Instant SAMSTAG_ABEND = Instant.parse("2026-12-19T19:30:00Z");
    private static final Gegnerwerte.Eipodest PODEST =
            new Gegnerwerte.Eipodest("altfurt", -12, -60, -340);

    private static Path resourcen() {
        return Quellen.ordner().getParent().getParent().getParent().getParent()
                .resolve("resources");
    }

    private static YamlConfiguration lade(String name) {
        return YamlConfiguration.loadConfiguration(new File(resourcen().resolve(name).toString()));
    }

    private static Gegnerwerte werte() {
        return Gegnerwerk.lies(Gegnerwerk.weltlage(lade("config.yml")), lade("gegner.yml"))
                .werte();
    }

    private static String quelle(String datei) {
        return Quellen.text(Quellen.ordner().resolve(datei));
    }

    /** Der Rumpf einer Methode (vom Kopf bis zum naechsten Ende). */
    private static String rumpf(String text, String kopf, String naechster) {
        int von = text.indexOf(kopf);
        assertTrue(von >= 0, kopf);
        int bis = text.indexOf(naechster, von + kopf.length());
        assertTrue(bis > von, naechster);
        return text.substring(von, bis);
    }

    /** Die Zeilen des Protokolls, ohne Ausgabe. */
    private static final class Mitschrift extends Handler {
        final List<LogRecord> zeilen = new ArrayList<>();

        @Override
        public void publish(LogRecord r) {
            zeilen.add(r);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }

        List<String> mit(Level stufe) {
            return zeilen.stream().filter(r -> r.getLevel() == stufe).map(LogRecord::getMessage)
                    .toList();
        }
    }

    /** Eine Drachenwache wie im Plugin - echtes Gegnerbuch, stellbare Uhr, Mitschrift. */
    private static Drachenwache wache(Gegnerwerte w, Gegnerbuch buch, Instant[] uhr,
                                      Mitschrift mitschrift) {
        Logger log = Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        log.addHandler(mitschrift);
        return new Drachenwache(null, () -> w, buch, welt -> "end", () -> uhr[0],
                () -> BERLIN, log);
    }

    private static Gegnerbuch buch() {
        return new Gegnerbuch(new SpeicherGegner(), new SpeicherKasse(0L), new Speicherzug());
    }

    @SuppressWarnings("unchecked")
    private static <T> T attrappe(Class<T> typ, java.lang.reflect.InvocationHandler rest) {
        return (T) Proxy.newProxyInstance(typ.getClassLoader(), new Class<?>[] {typ},
                (selbst, m, a) -> switch (m.getName()) {
                    case "hashCode" -> System.identityHashCode(selbst);
                    case "equals" -> selbst == a[0];
                    case "toString" -> typ.getSimpleName();
                    default -> rest.invoke(selbst, m, a);
                });
    }

    /** Eine Endwelt: ob der gefragte Chunk geladen ist und seine Wesen - jede Frage gemerkt. */
    private static World ende(boolean chunk, boolean wesen, List<String> fragen) {
        Chunk c = attrappe(Chunk.class, (selbst, m, a) -> {
            if (m.getName().equals("isEntitiesLoaded")) {
                fragen.add("isEntitiesLoaded");
                return wesen;
            }
            return null;
        });
        return attrappe(World.class, (selbst, m, a) -> {
            if (m.getName().equals("isChunkLoaded") && a.length == 2) {
                fragen.add("isChunkLoaded " + a[0] + " " + a[1]);
                return chunk;
            }
            if (m.getName().equals("getChunkAt") && a.length == 2) {
                fragen.add("getChunkAt " + a[0] + " " + a[1]);
                return c;
            }
            return null;
        });
    }

    // ------------------------------------------------------------ 1. das Ei-Podest

    @Test
    @DisplayName("55g-1 - Podest im Bericht: dieselbe Bedingung wie das Ausstellen beim Sieg (ausstellen, Podest, nie besiegt)")
    void podestGefragt() {
        List<Gegnertopf.Anteil> anteile = List.of(
                new Gegnertopf.Anteil(UUID.randomUUID(), 900L, 900, 0L));
        for (Gegnerwerte.Erstsiegei modus : Gegnerwerte.Erstsiegei.values()) {
            for (Gegnerwerte.Eipodest podest : Arrays.asList(PODEST, null)) {
                for (boolean vorher : new boolean[] {false, true}) {
                    assertEquals(Gegnerwache.eiAusstellen(modus, podest, vorher, anteile),
                            Drachenwache.podestGefragt(modus, podest, vorher),
                            modus + " " + podest + " " + vorher);
                }
            }
        }
        assertTrue(Drachenwache.podestGefragt(Gegnerwerte.Erstsiegei.AUSSTELLEN, PODEST, false));
    }

    @Test
    @DisplayName("55g-2 - Podest-Zeile: bereit, Hindernis mit 'Ei bliebe am Portal', fehlende Welt nur als Hinweis")
    void podestZeile() {
        assertEquals("Drachenabend world_the_end: Ei-Podest altfurt -12 -60 -340 bereit",
                Drachenwache.podestZeile("world_the_end", PODEST,
                        new Drachenwache.Podestbefund(null, null, false)));
        assertEquals("Drachenabend world_the_end: Ei-Podest altfurt -12 -60 -340 NICHT bereit"
                        + " (dort steht stone, keine Luft) - beim Erstsieg bliebe das Ei am Portal",
                Drachenwache.podestZeile("world_the_end", PODEST,
                        Drachenwache.Podestbefund.hindernis("dort steht stone, keine Luft")));
        assertEquals("Drachenabend world_the_end: Ei-Podest altfurt -12 -60 -340 - Welt altfurt"
                        + " nicht geladen, geprueft wird beim Erstsieg",
                Drachenwache.podestZeile("world_the_end", PODEST,
                        new Drachenwache.Podestbefund(null, "Welt altfurt nicht geladen", true)));
    }

    @Test
    @DisplayName("55g-3 - Podest-Bericht: Hindernis und Stoerung als WARNING, fehlende Welt ohne; nicht gefragt = nicht geprueft")
    void podestBericht() {
        Mitschrift mitschrift = new Mitschrift();
        Drachenwache dw = wache(werte(), buch(), new Instant[] {SAMSTAG_ABEND}, mitschrift);
        List<Gegnerwerte.Eipodest> geprueft = new ArrayList<>();
        dw.gibPodestpruefer(p -> {
            geprueft.add(p);
            return new Drachenwache.Podestbefund(null, null, false);
        });
        Gegnerwerte.Erstsiegei aus = Gegnerwerte.Erstsiegei.AUSSTELLEN;
        assertNull(dw.podestBericht("e", Gegnerwerte.Erstsiegei.BEZWINGER, PODEST, false));
        assertNull(dw.podestBericht("e", Gegnerwerte.Erstsiegei.VANILLA, PODEST, false));
        assertNull(dw.podestBericht("e", aus, null, false));
        assertNull(dw.podestBericht("e", aus, PODEST, true), "schon besiegt: kein Ei mehr");
        assertEquals(List.of(), geprueft, "nicht gefragt: nicht geprueft");
        assertEquals("Drachenabend e: Ei-Podest altfurt -12 -60 -340 bereit",
                dw.podestBericht("e", aus, PODEST, false));
        assertEquals(List.of(PODEST), geprueft);
        // Die Welt fehlt (noch): neutral, kein Fehlalarm.
        dw.gibPodestpruefer(p -> new Drachenwache.Podestbefund(null,
                "Welt altfurt nicht geladen", true));
        assertEquals("Drachenabend e: Ei-Podest altfurt -12 -60 -340 - Welt altfurt nicht"
                + " geladen, geprueft wird beim Erstsieg", dw.podestBericht("e", aus, PODEST, false));
        assertEquals(List.of(), mitschrift.mit(Level.WARNING));
        // Ein echtes Hindernis und eine Stoerung: Zeile UND WARNING.
        dw.gibPodestpruefer(p -> Drachenwache.Podestbefund.hindernis("darunter water - das Ei"
                + " fiele"));
        String belegt = dw.podestBericht("e", aus, PODEST, false);
        assertEquals("Drachenabend e: Ei-Podest altfurt -12 -60 -340 NICHT bereit (darunter water"
                + " - das Ei fiele) - beim Erstsieg bliebe das Ei am Portal", belegt);
        dw.gibPodestpruefer(p -> {
            throw new IllegalStateException("Chunk");
        });
        String gestoert = dw.podestBericht("e", aus, PODEST, false);
        assertEquals("Drachenabend e: Ei-Podest altfurt -12 -60 -340 NICHT bereit (Stoerung"
                + " IllegalStateException) - beim Erstsieg bliebe das Ei am Portal", gestoert);
        assertEquals(List.of(belegt + " (gegner.yml ei-podest pruefen).",
                gestoert + " (gegner.yml ei-podest pruefen)."), mitschrift.mit(Level.WARNING));
    }

    @Test
    @DisplayName("55g-4 - Verdrahtung: der Bericht prueft das Podest ohne zu setzen - beim Start und nach dem Neuladen von gegner.yml, je einmal")
    void podestVerdrahtet() {
        String dw = quelle("Drachenwache.java");
        String bericht = rumpf(dw, "List<String> bericht() {", "\n    }\n");
        assertTrue(bericht.contains("podestBericht(welt.getName(), a.uebernahme().erstsiegEi(),"),
                bericht);
        assertTrue(bericht.contains("a.uebernahme().eiPodest(), kampf.hasBeenPreviouslyKilled());"),
                bericht);
        assertTrue(bericht.contains("aus.add(podest);"), bericht);
        assertEquals(1, Quellen.zaehle(dw, "Podestpruefer podestpruefer = this::pruefePodest;"));
        String pruefung = rumpf(dw, "Podestbefund pruefePodest(Gegnerwerte.Eipodest p) {",
                "\n    }\n");
        assertFalse(pruefung.contains(".setType("), "die Pruefung setzt nichts");
        assertTrue(rumpf(dw, "private String setzeEiAufPodest(", "\n    }\n")
                .contains("Podestbefund befund = pruefePodest(p);"), "dieselbe Pruefung beim Sieg");
        String plugin = quelle("FreimarkenPlugin.java");
        // Start: der Bericht NACH dem Einrichten der Drachenwache (POSTWORLD, nach dem
        // Weltenbau).
        assertTrue(rumpf(plugin, "private void richteSpielzeitEin() {", "\n    }\n")
                .contains("richteRunde49Ein();"));
        assertTrue(rumpf(plugin, "private void richteRunde49Ein() {", "\n    }\n")
                .contains("richteVanillaEin();"));
        int weltenbau = plugin.indexOf("new Weltenbau(");
        int einrichten = plugin.indexOf("        richteSpielzeitEin();");
        int start = plugin.indexOf("berichtRunde49().forEach(getLogger()::info);");
        assertTrue(weltenbau > 0 && einrichten > weltenbau && start > einrichten);
        // Neuladen: erst gegner.yml neu, dann EINMAL derselbe Bericht (eine WARNING, nicht zwei).
        String antwort = rumpf(plugin, "private void wirtschaftAntwort(", "private void lehneAb(");
        int neu = antwort.indexOf("gegnerwerk.neuladen()");
        int danach = antwort.indexOf("bericht.addAll(berichtRunde49());");
        assertTrue(neu > 0 && danach > neu, antwort);
        assertEquals(1, Quellen.zaehle(antwort, "berichtRunde49()"));
        assertEquals(3, Quellen.zaehle(plugin, "berichtRunde49()"), "Kopf, Start, Neuladen");
        assertTrue(rumpf(plugin, "private List<String> berichtRunde49() {", "\n    }\n")
                .contains("zeilen.addAll(berichtVanilla());"));
        assertTrue(rumpf(plugin, "private java.util.List<String> berichtVanilla() {", "\n    }\n")
                .contains("drachenwache.bericht()"));
        assertTrue(plugin.contains("new Drachenwache(gegnerwache, gegnerwerk::werte,"),
                "die Drachenwache liest die frisch geladene gegner.yml");
    }

    // ------------------------------------------------------------ 2. der Drachen-Merker

    @Test
    @DisplayName("55g-5 - Sicht: kampffaehig oder Weckablauf = da; sonst nur bei geladener Arena 'keiner', entladen = unbekannt")
    void sicht() {
        // arena, kampffaehig, weckablauf -> Sicht
        Object[][] tafel = {
            {false, false, false, null},
            {true, false, false, Boolean.FALSE},
            {false, true, false, Boolean.TRUE},
            {true, true, false, Boolean.TRUE},
            {false, false, true, Boolean.TRUE},
            {true, false, true, Boolean.TRUE},
            {false, true, true, Boolean.TRUE},
            {true, true, true, Boolean.TRUE},
        };
        for (Object[] z : tafel) {
            assertEquals(z[3], Drachenwache.drachenSicht((boolean) z[0], (boolean) z[1],
                    (boolean) z[2]), Arrays.toString(z));
        }
    }

    @Test
    @DisplayName("55g-6 - Merker: zweiter Drache per Ritual, alle verlassen das Ende - weiter 'laeuft'; Arena geladen ohne Drache loescht, DYING loescht weiter")
    void merker() {
        Gegnerwerte w = werte();
        Gegnerwerte.Auftritt au = w.welten().get("end").get("enderdrache");
        Gegnerwerte.Fenster f = au.takt().termin().fenster(SAMSTAG_ABEND, BERLIN,
                au.kampfHoechstensMinuten());
        assertNotNull(f);
        Gegnerbuch buch = buch();
        Instant[] uhr = {SAMSTAG_ABEND};
        Drachenwache dw = wache(w, buch, uhr, new Mitschrift());
        World welt = attrappe(World.class, (selbst, m, a) -> null);
        // Der erste Drache lebt (Arena geladen), dann faellt er (DYING).
        Drachenwache.merkeDrache(buch, "end", "enderdrache", SAMSTAG_ABEND, f.ende());
        dw.merkeDrachenDa("end", true, true, false, f.ende());
        assertTrue(dw.drachenDa("end", uhr[0]));
        dw.merkeGefallen(welt);
        assertFalse(dw.drachenDa("end", uhr[0]), "DYING loescht weiter");
        assertTrue(dw.heuteVorbei());
        // Arena geladen, nichts zu sehen: bleibt geloescht.
        dw.merkeDrachenDa("end", true, false, false, f.ende());
        assertTrue(dw.heuteVorbei());
        // Arena entladen, nichts zu sehen - von "keiner" aus: bleibt "keiner".
        dw.merkeDrachenDa("end", false, false, false, f.ende());
        assertFalse(dw.drachenDa("end", uhr[0]));
        assertTrue(dw.heuteVorbei());
        // Kristallritual: der Weckablauf, dann der zweite Drache.
        uhr[0] = SAMSTAG_ABEND.plusSeconds(600);
        dw.merkeDrachenDa("end", true, false, true, f.ende());
        assertFalse(dw.heuteVorbei());
        dw.merkeDrachenDa("end", true, true, false, f.ende());
        // Alle verlassen das Ende: die Arena ist entladen, der Takt sieht keinen Drachen -
        // der Merker bleibt, /termine und die Wartin sagen weiter "laeuft".
        uhr[0] = SAMSTAG_ABEND.plusSeconds(900);
        dw.merkeDrachenDa("end", false, false, false, f.ende());
        assertTrue(dw.drachenDa("end", uhr[0]));
        assertFalse(dw.heuteVorbei());
        assertNotNull(dw.abendstand().laeuft());
        // Auch ein kampffaehiger Drache bei "entladener" Arena zaehlt als da.
        dw.merkeDrachenDa("end", false, true, false, f.ende());
        assertTrue(dw.drachenDa("end", uhr[0]));
        // Jemand kommt zurueck, die Arena ist geladen und kein Drache da: geloescht.
        dw.merkeDrachenDa("end", true, false, false, f.ende());
        assertFalse(dw.drachenDa("end", uhr[0]));
        assertTrue(dw.heuteVorbei());
        // Der zweite Drache faellt (DYING): geloescht wie bisher.
        dw.merkeDrachenDa("end", true, true, false, f.ende());
        dw.merkeGefallen(welt);
        assertFalse(dw.drachenDa("end", uhr[0]));
        // null heisst behalten - in beide Richtungen.
        dw.merkeDrachenDa("end", (Boolean) null, f.ende());
        assertFalse(dw.drachenDa("end", uhr[0]));
        dw.merkeDrachenDa("end", Boolean.TRUE, f.ende());
        dw.merkeDrachenDa("end", (Boolean) null, f.ende());
        assertTrue(dw.drachenDa("end", uhr[0]));
    }

    @Test
    @DisplayName("55g-7 - Arena geladen: Portal-Chunk UND seine Wesen; getChunkAt erst nach isChunkLoaded (laedt nichts)")
    void arena() {
        List<String> fragen = new ArrayList<>();
        Location portal = new Location(null, 100.5, 60, -3.2);
        assertFalse(Drachenwache.arenaGeladen(ende(false, true, fragen), portal));
        assertEquals(List.of("isChunkLoaded 6 -1"), fragen, "kein getChunkAt - es luede");
        fragen.clear();
        assertFalse(Drachenwache.arenaGeladen(ende(true, false, fragen), portal));
        assertEquals(List.of("isChunkLoaded 6 -1", "getChunkAt 6 -1", "isEntitiesLoaded"),
                fragen);
        fragen.clear();
        assertTrue(Drachenwache.arenaGeladen(ende(true, true, fragen), portal));
        fragen.clear();
        assertTrue(Drachenwache.arenaGeladen(ende(true, true, fragen), null));
        assertEquals(List.of("isChunkLoaded 0 0", "getChunkAt 0 0", "isEntitiesLoaded"), fragen,
                "ohne Portal: Chunk 0,0");
    }

    @Test
    @DisplayName("55g-8 - Verdrahtung: der Takt gibt Arena, Drache und Weckablauf in den Merker; null behaelt, DYING loescht")
    void merkerVerdrahtet() {
        String dw = quelle("Drachenwache.java");
        String takt = rumpf(dw, "private void taktWelt(", "private static boolean"
                + " spielerImKampfgebiet(");
        assertTrue(takt.contains("merkeDrachenDa(name, arenaGeladen(welt,"
                + " kampf.getEndPortalLocation()), kampffaehig,"), takt);
        assertEquals(1, Quellen.zaehle(takt, "merkeDrachenDa("), takt);
        String fuenf = rumpf(dw, "void merkeDrachenDa(String welt, boolean arenaGeladen,",
                "\n    }\n");
        assertTrue(fuenf.contains("drachenSicht(arenaGeladen, kampffaehig, weckablauf)"), fuenf);
        String merk = rumpf(dw, "void merkeDrachenDa(String welt, Boolean da, Instant fensterEnde)",
                "\n    }\n");
        assertTrue(merk.contains("if (welt == null || da == null) {\n            return;"), merk);
        assertTrue(rumpf(dw, "void merkeGefallen(World welt) {", "\n    }\n")
                .contains("drachenDaBis.remove(name);"));
    }
}
