package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.event.world.ChunkLoadEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Das Weltschild am Haus [09.12.2026, B6 Block 1]: Text je Lage, gewachst, Chunk-Nachzug. */
class HausBahnBSchildTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    private static final LocalDate TAG0 = LocalDate.of(2026, 12, 7);

    private final Set<String> geladen = new HashSet<>();
    /** Das Schild in der Welt: vier Zeilen (Klartext) und Wachs - erst nach update. */
    private final List<String> schild = new ArrayList<>(List.of("", "", "", ""));
    private final boolean[] gewachst = {false};
    private final int[] updates = {0};
    private final World altfurt = welt();
    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "patrizier", "Zum Anker", "altfurt", List.of(),
                    List.of(new Quader(0, 0, 0, 5, 5, 5)), new Haus.Punkt(40, -60, 40), null,
                    0)), List.of("patrizier"), List.of()).verzeichnis();
    private final Hausbuch buch = new Hausbuch(ablage, kasse, new Speicherzug(),
            HausBahnBSchildTest::werte, () -> verzeichnis,
            () -> TAG0.atTime(12, 0).atZone(ZONE).toInstant(), () -> ZONE);
    private final Hausschildwache wache = new Hausschildwache(altfurt, () -> verzeichnis,
            (wer, haus) -> { }, buch::vertrag, id -> ANNA.equals(id) ? "Anna" : null, SPRACHE,
            Logger.getAnonymousLogger());

    private static Hauswerte werte() {
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        return new Hauswerte(true, 3, 1, 2, 8, stufen);
    }

    private static List<String> klartext(List<Component> zeilen) {
        return zeilen.stream().map(PlainTextComponentSerializer.plainText()::serialize).toList();
    }

    private World welt() {
        return (World) Proxy.newProxyInstance(HausBahnBSchildTest.class.getClassLoader(),
                new Class<?>[] {World.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "isChunkLoaded" -> geladen.contains(a[0] + "/" + a[1]);
                    case "getBlockAt" -> {
                        assertEquals(List.of(40, -60, 40), List.of(a[0], a[1], a[2]));
                        yield block();
                    }
                    case "equals" -> selbst == a[0];
                    case "hashCode" -> System.identityHashCode(selbst);
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    private Block block() {
        return (Block) Proxy.newProxyInstance(HausBahnBSchildTest.class.getClassLoader(),
                new Class<?>[] {Block.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "getState" -> tafel();
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    private Sign tafel() {
        List<String> entwurf = new ArrayList<>(schild);
        boolean[] wachs = {gewachst[0]};
        SignSide vorn = (SignSide) Proxy.newProxyInstance(
                HausBahnBSchildTest.class.getClassLoader(), new Class<?>[] {SignSide.class},
                (selbst, m, a) -> {
                    if (!m.getName().equals("line") || a.length != 2) {
                        throw new UnsupportedOperationException(m.getName());
                    }
                    entwurf.set((Integer) a[0],
                            PlainTextComponentSerializer.plainText().serialize((Component) a[1]));
                    return null;
                });
        return (Sign) Proxy.newProxyInstance(HausBahnBSchildTest.class.getClassLoader(),
                new Class<?>[] {Sign.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "getSide" -> {
                        assertEquals(Side.FRONT, a[0]);
                        yield vorn;
                    }
                    case "setWaxed" -> {
                        wachs[0] = (Boolean) a[0];
                        yield null;
                    }
                    case "update" -> {
                        schild.clear();
                        schild.addAll(entwurf);
                        gewachst[0] = wachs[0];
                        updates[0]++;
                        yield true;
                    }
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    private ChunkLoadEvent laden(int cx, int cz) {
        Chunk chunk = (Chunk) Proxy.newProxyInstance(HausBahnBSchildTest.class.getClassLoader(),
                new Class<?>[] {Chunk.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "getX" -> cx;
                    case "getZ" -> cz;
                    case "getWorld" -> altfurt;
                    default -> throw new UnsupportedOperationException(m.getName());
                });
        return new ChunkLoadEvent(chunk, false);
    }

    private Hausvertrag vertrag(int ausfaelle, String schildtext) {
        return new Hausvertrag("anker", ANNA, 1_000L, 1_000L, TAG0.plusDays(6), ausfaelle,
                false, schildtext, Instant.EPOCH, 0L);
    }

    @Test
    @DisplayName("31ly - Schildtext je Lage: frei, vermietet, gesperrt wie vermietet, Namensschild statt Hausname")
    void textJeLage() {
        Haus h = verzeichnis.mitSchluessel("anker");
        assertEquals(List.of("Zu vermieten", "Rechtsklick", "", ""),
                klartext(Hausschildwache.schildzeilen(SPRACHE, h, null, null)));
        assertEquals(List.of("Zum Anker", "bewohnt von", "Anna", ""),
                klartext(Hausschildwache.schildzeilen(SPRACHE, h, vertrag(0, ""), "Anna")));
        assertEquals(List.of("Zum Anker", "bewohnt von", "Anna", ""),
                klartext(Hausschildwache.schildzeilen(SPRACHE, h, vertrag(2, ""), "Anna")),
                "gesperrt: Gaeste lesen bewohnt, nie die Schuld");
        assertEquals(List.of("Annas Stube", "bewohnt von", "?", ""),
                klartext(Hausschildwache.schildzeilen(SPRACHE, h, vertrag(0, "Annas Stube"),
                        null)));
    }

    @Test
    @DisplayName("31lz - Mieten und Raeumen setzen das Schild gewachst ueber den Nachzug; ungeladen merkt, Chunk-Laden setzt nach")
    void nachzugUndChunk() {
        buch.gibNachzug(wache::setzeSchildtext);
        kasse.gutschreiben(ANNA, 2_000L, Buchungsgrund.TAGESBONUS);
        // Chunk nicht geladen: nichts gesetzt, kein Wurf, aber gemerkt.
        assertEquals(Hausbuch.Bescheid.GUT, buch.miete(ANNA, "anker", 2_000L).bescheid());
        assertEquals(0, updates[0]);
        wache.beimLaden(laden(3, 2));
        assertEquals(0, updates[0], "fremder Chunk: nichts");
        geladen.add("2/2");
        wache.beimLaden(laden(2, 2));
        assertEquals(List.of("Zum Anker", "bewohnt von", "Anna", ""), schild);
        assertTrue(gewachst[0], "gewachst - der Editor bleibt zu");
        assertEquals(Hausbuch.Bescheid.GUT, buch.raeume("anker", "Probe").bescheid());
        assertEquals(List.of("Zu vermieten", "Rechtsklick", "", ""), schild);
        assertEquals(2, updates[0]);
        gewachst[0] = false;
        wache.setzeAlle();
        assertTrue(gewachst[0]);
        assertEquals(3, updates[0]);
    }

    @Test
    @DisplayName("31na - Quelltext: Nachzug beim Start verdrahtet; Hausbuch legt und loescht nur an den gezaehlten Stellen")
    void verdrahtung() {
        String plugin = quelle("FreimarkenPlugin.java");
        int a = plugin.indexOf("private void richteHausmenueEin(");
        String rumpf = plugin.substring(a, plugin.indexOf("\n    }\n", a));
        assertTrue(rumpf.contains("befehle.buch().gibNachzug(hausschildwache::setzeSchildtext);")
                && rumpf.contains("hausschildwache.setzeAlle();")
                && rumpf.contains("registerEvents(hausschildwache, this);"), rumpf);
        assertEquals(1, Quellen.zaehle(plugin, "gibNachzug("));
        String hausbuch = quelle("Hausbuch.java");
        // Jeder Weg, der einen Vertrag anlegt oder loescht, steht hier - ein neuer macht
        // die Tafel rot, und er braucht seinen zieheNach.
        assertEquals(1, Quellen.zaehle(hausbuch, "ablage.lege("));
        assertEquals(3, Quellen.zaehle(hausbuch, "ablage.loesche("));
        assertEquals(1, Quellen.zaehle(hausbuch, "ablage.setzeSchildtext("));
        assertEquals(10, Quellen.zaehle(hausbuch, "zieheNach("),
                "Erklaerung + 7 Rufe (B7: beschrifte) + 2 Entsperren (B17)");
    }

    private static String quelle(String name) {
        for (Path datei : Quellen.alleDateien()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new IllegalStateException(name);
    }
}
