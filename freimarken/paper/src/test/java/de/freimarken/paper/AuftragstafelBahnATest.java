package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Auftragsbuch;
import de.freimarken.kern.Auftragswerte;
import de.freimarken.kern.Rennstrecke;
import de.freimarken.kern.SpeicherAuftraege;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Treuhand;
import de.freimarken.kern.Zug;
import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Die Auftragstafel am Kontorschreiber [10.12.2026, A27]: die neuesten offenen Auftraege,
 * gebremst gelesen, nur bei geladenem Chunk, ohne Doppel nach einem Neustart.
 */
@DisplayName("Auftragstafel - neueste Auftraege, Bremse, Chunk, Klage (Bahn A, A27)")
class AuftragstafelBahnATest {

    private static final UUID GEBER = new UUID(0L, 0xA1L);
    private static final Instant JETZT = Instant.parse("2026-12-10T10:00:00Z");
    private static final Rennstrecke.Punkt ORT = new Rennstrecke.Punkt(21, -52, 41, 0.0F);

    private final Stelluhr zeit = new Stelluhr();
    private final AtomicReference<Instant> uhr = new AtomicReference<>(JETZT);
    private final List<String> mitschrift = new ArrayList<>();
    private final AtomicBoolean geladen = new AtomicBoolean(true);
    private final List<String> protokoll = new ArrayList<>();
    private final Logger logger = Logger.getLogger("A27-Auftragstafel");
    private int gelesen;

    AuftragstafelBahnATest() {
        logger.setUseParentHandlers(false);
        for (Handler h : logger.getHandlers()) {
            logger.removeHandler(h);
        }
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord r) {
                protokoll.add(r.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
    }

    /** Eine Uhr, die die Probe stellt. */
    private static final class Stelluhr extends Clock {
        final AtomicLong ms = new AtomicLong(JETZT.toEpochMilli());

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(ms.get());
        }
    }

    private Auftragsbuch buch(Zug zug) {
        return new Auftragsbuch(new SpeicherAuftraege(), new SpeicherKasse(1_000_000L),
                new Treuhand(new SpeicherKasse(0L)), zug, () -> Auftragswerte.VORGABE,
                () -> 0, uhr::get);
    }

    private final TextDisplay anzeige = (TextDisplay) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {TextDisplay.class}, (eigen, m, a) -> {
                mitschrift.add("anzeige." + m.getName());
                if ("getScoreboardTags".equals(m.getName())) {
                    return Set.of(Auftragstafel.MERKZEICHEN);
                }
                if ("text".equals(m.getName()) && a != null && a.length == 1) {
                    mitschrift.add("bild:" + PlainTextComponentSerializer.plainText()
                            .serialize((Component) a[0]));
                }
                return leer(m.getReturnType(), m.getName());
            });

    private final World welt = (World) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[] {World.class}, (eigen, m, a) -> {
                if (!"isChunkLoaded".equals(m.getName())) {
                    mitschrift.add("welt." + m.getName());
                }
                return switch (m.getName()) {
                    case "spawn" -> anzeige;
                    case "isChunkLoaded" -> geladen.get();
                    case "hashCode" -> 1;
                    case "equals" -> eigen == a[0];
                    default -> leer(m.getReturnType(), m.getName());
                };
            });

    private static Object leer(Class<?> typ, String name) {
        if (typ == boolean.class) {
            return "isValid".equals(name);
        }
        if (typ == int.class) {
            return 0;
        }
        if (typ == long.class) {
            return 0L;
        }
        if (typ == float.class) {
            return 0.0F;
        }
        if (typ == double.class) {
            return 0.0;
        }
        return null;
    }

    private Auftragstafel tafel(Supplier<List<Auftrag>> offene, int zahl) {
        return new Auftragstafel(welt, ORT, () -> {
            gelesen++;
            return offene.get();
        }, () -> zahl, muster -> new Auftragmenue.Bild("Weizen", "wheat"), b -> b + " M",
                Sprachprobe.spracheAusDemJar(), logger, zeit);
    }

    private List<String> bilder() {
        return mitschrift.stream().filter(s -> s.startsWith("bild:")).toList();
    }

    @Test
    @DisplayName("31kc-110 - sieben offene Auftraege, tafel-zeilen 5: Kopf und die FUENF"
            + " neuesten, neueste zuerst (Ware: Menge x Ware, Dienst: Text gekuerzt), kein {")
    void neuesteZuerst() {
        Auftragsbuch buch = buch(new Speicherzug());
        for (int i = 1; i <= 7; i++) {
            Auftragsbuch.Ergebnis r = i % 2 == 0
                    ? buch.einstellenDienst(GEBER, 100L * i, i == 6
                            ? "Den grossen Zaun am Hafen streichen, bitte gruen" : "Dienst " + i)
                    : buch.einstellen(GEBER, "weizen", i, 100L * i, "");
            assertEquals(Auftragsbuch.Bescheid.GUT, r.bescheid(), "Nr. " + i);
        }
        assertEquals(7, buch.offene().size());
        Auftragstafel t = tafel(buch::offene, 5);
        t.schlag();
        assertEquals(1, gelesen);
        assertEquals(List.of("bild:Das Auftragsbrett - die neuesten Auftraege\n"
                + "7x Weizen - 700 M\n"
                + "Dienst: Den grossen Zaun am H... - 600 M\n"
                + "5x Weizen - 500 M\n"
                + "Dienst: Dienst 4 - 400 M\n"
                + "3x Weizen - 300 M"), bilder());
        assertFalse(bilder().get(0).contains("{"));
        assertEquals("Dienst 4", Auftragstafel.kurz("  Dienst 4 "));
        assertEquals(24, Auftragstafel.kurz("x".repeat(40)).length());
    }

    @Test
    @DisplayName("31kc-111 - keine offenen: Kopf und Leerzeile; ein Dienst, dessen Text die"
            + " Dienst-Pruefung nicht besteht, steht nie auf der Tafel")
    void leerUndUngeprueft() {
        Auftragstafel t = tafel(List::of, 5);
        t.schlag();
        assertEquals(List.of("bild:Das Auftragsbrett - die neuesten Auftraege\nGerade ist"
                + " nichts ausgeschrieben - einstellen am Kontorschreiber."), bilder());
        Auftrag schlecht = new Auftrag(9L, GEBER, Auftrag.DIENST, null, 0, 0,
                "Zaun" + (char) 0x200B, 100L, 100L, 0L, Auftrag.Zustand.OFFEN, JETZT, JETZT,
                null, null);
        Auftrag gut = new Auftrag(8L, GEBER, Auftrag.DIENST, null, 0, 0, "Zaun", 100L, 100L, 0L,
                Auftrag.Zustand.OFFEN, JETZT, JETZT, null, null);
        assertEquals(List.of(gut), Auftragstafel.auswahl(List.of(gut, schlecht), 5));
    }

    @Test
    @DisplayName("31kc-112 - tafel-zeilen 0: kein Display, kein Lesen; Ort fehlt: still, kein"
            + " Lesen, keine Welt gefragt")
    void nullUndOhneOrt() {
        Auftragstafel t = tafel(List::of, 0);
        t.schlag();
        t.anstoss();
        t.erneuereJetzt();
        assertEquals(0, gelesen);
        assertFalse(mitschrift.contains("welt.spawn"), mitschrift.toString());
        Auftragstafel ohne = new Auftragstafel(null, null, () -> {
            gelesen++;
            return List.of();
        }, () -> 5, m -> null, b -> "", Sprachprobe.spracheAusDemJar(), logger, zeit);
        assertFalse(ohne.hatTafel());
        ohne.schlag();
        ohne.anstoss();
        ohne.erneuereJetzt();
        assertEquals(0, gelesen);
        assertEquals(List.of(), protokoll);
    }

    @Test
    @DisplayName("31kc-113 - Chunk nicht geladen: kein Lesen, nichts gestellt, nichts geladen;"
            + " geladen liest der naechste Schlag")
    void chunkUngeladen() {
        geladen.set(false);
        Auftragstafel t = tafel(List::of, 5);
        t.schlag();
        t.anstoss();
        t.erneuereJetzt();
        assertEquals(0, gelesen);
        assertEquals(List.of(), mitschrift, "die Welt sah nur isChunkLoaded");
        geladen.set(true);
        t.schlag();
        assertEquals(1, gelesen);
        assertTrue(mitschrift.contains("welt.spawn"), mitschrift.toString());
    }

    @Test
    @DisplayName("31kc-114 - drei Taten am Brett binnen 10 s: genau EIN Lesen (der Zug stoesst"
            + " an), der naechste Schlag liest das Faellige; ein Wurf des Anstosses bricht die"
            + " Tat nicht")
    void dreiTaten() {
        AtomicReference<Auftragstafel> ref = new AtomicReference<>();
        Auftragsbuch buch = buch(Auftragstafel.mitAnstoss(new Speicherzug(),
                () -> ref.get().anstoss(), logger));
        ref.set(tafel(buch::offene, 5));
        for (int i = 0; i < 3; i++) {
            assertEquals(Auftragsbuch.Bescheid.GUT, buch.einstellenDienst(GEBER, 500L,
                    "Dienst " + i).bescheid());
            zeit.ms.addAndGet(3_000L);
        }
        assertEquals(1, gelesen, "drei Taten binnen 10 s");
        ref.get().schlag();
        assertEquals(2, gelesen, "der Schlag liest das Faellige");
        assertTrue(bilder().get(bilder().size() - 1).contains("Dienst 2"), bilder().toString());
        ref.get().schlag();
        assertEquals(2, gelesen);
        // Annehmen ist auch eine Tat des Buchs: der Dienst verschwindet von der Tafel.
        zeit.ms.addAndGet(Auftragstafel.BEFEHL_MS);
        Auftrag oben = buch.offene().get(buch.offene().size() - 1);
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.annehmen(new UUID(0L, 0xB1L), oben.id())
                .bescheid());
        assertEquals(3, gelesen, "annehmen stoesst an");
        assertFalse(bilder().get(bilder().size() - 1).contains("Dienst 2"), bilder().toString());

        Auftragsbuch wirft = buch(Auftragstafel.mitAnstoss(new Speicherzug(), () -> {
            throw new IllegalStateException("Anstoss");
        }, logger));
        assertEquals(Auftragsbuch.Bescheid.GUT, wirft.einstellenDienst(GEBER, 500L, "Dienst")
                .bescheid());
        assertEquals(List.of("Auftragstafel: Anstoss gestoert - IllegalStateException"),
                protokoll);
        int[] angestossen = {0};
        Zug ungewiss = Auftragstafel.mitAnstoss(new Zug() {
            @Override
            public <T> T fuehreAus(Supplier<T> tat) {
                throw new Zug.Ungewiss(new RuntimeException("weg"));
            }
        }, () -> angestossen[0]++, logger);
        assertThrows(Zug.Ungewiss.class, () -> ungewiss.fuehreAus(() -> 1));
        assertEquals(1, angestossen[0], "auch ungewiss stoesst an");
    }

    @Test
    @DisplayName("31kc-115 - ein Wurf beim Lesen: EINE Protokollzeile mit dem Typnamen, die"
            + " alte Tafel bleibt stehen")
    void wurf() {
        boolean[] kaputt = {false};
        Auftragstafel t = tafel(() -> {
            if (kaputt[0]) {
                throw new IllegalStateException("DB weg");
            }
            return List.of();
        }, 5);
        t.schlag();
        assertEquals(1, bilder().size());
        kaputt[0] = true;
        mitschrift.clear();
        t.erneuereJetzt();
        assertEquals(List.of("Auftragstafel nicht lesbar - IllegalStateException"), protokoll);
        assertFalse(mitschrift.contains("anzeige.remove"), mitschrift.toString());
        assertTrue(bilder().stream().allMatch(b -> b.contains("Gerade ist nichts")),
                "die alte Tafel: " + bilder());
    }

    @Test
    @DisplayName("31kc-116 - config auftraege.tafel-zeilen: fehlt = 5; 0 und 10 ohne Klage;"
            + " -1, 11 und Text klagen (es gilt 5); Neuladezeile")
    void konfiguration() {
        List<String> klagen = new ArrayList<>();
        assertEquals(5, Auftragstafel.zeilenzahl(new YamlConfiguration(), klagen));
        for (int gut : new int[] {0, 10, 3}) {
            assertEquals(gut, Auftragstafel.zeilenzahl(datei(String.valueOf(gut)), klagen));
        }
        assertEquals(List.of(), klagen);
        for (String falsch : List.of("-1", "11", "viele")) {
            assertEquals(5, Auftragstafel.zeilenzahl(datei(falsch), klagen), falsch);
        }
        assertEquals(List.of("auftraege.tafel-zeilen ist -1 - erlaubt 0 bis 10, es gilt 5.",
                "auftraege.tafel-zeilen ist 11 - erlaubt 0 bis 10, es gilt 5.",
                "auftraege.tafel-zeilen ist keine ganze Zahl - es gilt 5."), klagen);
        assertEquals(List.of("auftraege.tafel-zeilen: 5 -> 0"),
                Auftragstafel.neuladezeilen(5, 0));
        assertEquals(List.of(), Auftragstafel.neuladezeilen(5, 5));
    }

    private static YamlConfiguration datei(String wert) {
        return YamlConfiguration.loadConfiguration(new StringReader(
                "auftraege:\n  tafel-zeilen: " + wert + "\n"));
    }

    @Test
    @DisplayName("31kc-117 - Neustart: eine alte Anzeige mit dem Merkzeichen geht beim Laden"
            + " weg, die eigene bleibt, gestellt wird genau eine; beende nimmt sie weg")
    void ohneDoppel() {
        Auftragstafel t = tafel(List::of, 5);
        t.schlag();
        List<String> alt = new ArrayList<>();
        Entity reste = (Entity) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {Entity.class}, (eigen, m, a) -> {
                    alt.add(m.getName());
                    return switch (m.getName()) {
                        case "getScoreboardTags" -> Set.of(Auftragstafel.MERKZEICHEN);
                        case "hashCode" -> 2;
                        case "equals" -> eigen == a[0];
                        default -> leer(m.getReturnType(), m.getName());
                    };
                });
        Chunk chunk = (Chunk) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {Chunk.class}, (eigen, m, a) -> switch (m.getName()) {
                    case "getWorld" -> welt;
                    case "getX" -> ORT.x() >> 4;
                    case "getZ" -> ORT.z() >> 4;
                    default -> leer(m.getReturnType(), m.getName());
                });
        mitschrift.clear();
        t.beimLaden(new EntitiesLoadEvent(chunk, List.of(reste, anzeige)));
        assertTrue(alt.contains("remove"), alt.toString());
        assertFalse(mitschrift.contains("anzeige.remove"), "die eigene bleibt");
        assertFalse(mitschrift.contains("welt.spawn"), "keine zweite");
        t.beende();
        assertTrue(mitschrift.contains("anzeige.remove"), mitschrift.toString());
    }

    @Test
    @DisplayName("31kc-118 - Quelltext: in der Auftragstafel liest genau EINE Stelle"
            + " (erneuereJetzt); das Plugin baut das Auftragsbuch mit mitAnstoss (jede Tat), das"
            + " Neuladen stellt sie ungebremst, beendeBahnA raeumt sie")
    void quelltext() throws Exception {
        String tafel = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/Auftragstafel.java"));
        assertEquals(1, zaehle(tafel, "lies();"));
        String jetzt = tafel.substring(tafel.indexOf("void erneuereJetzt() {"));
        jetzt = jetzt.substring(0, jetzt.indexOf("\n    }\n"));
        assertTrue(jetzt.contains("lies();"), jetzt);
        String plugin = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        assertEquals(1, zaehle(plugin, "new de.freimarken.kern.Auftragsbuch("));
        assertEquals(1, zaehle(plugin,
                "Auftragstafel.mitAnstoss(zug, this::stosseAuftragstafelAn, getLogger()),"));
        assertEquals(1, zaehle(plugin, "brettafel.erneuereJetzt();"));
        assertEquals(1, zaehle(plugin, "brettafel.beende();"));
        assertEquals(1, zaehle(plugin, "brettafel.anstoss();"));
        // Jede Tat des Buchs geht durch den Zug - auch annehmen [A27].
        String buch = Files.readString(Path.of(
                "../core/src/main/java/de/freimarken/kern/Auftragsbuch.java"));
        String annehmen = buch.substring(buch.indexOf("public Ergebnis annehmen(UUID nehmer,"));
        annehmen = annehmen.substring(0, annehmen.indexOf("\n    }\n"));
        assertTrue(annehmen.contains("zug.fuehreAus(() -> ablage.nimmAn("), annehmen);
    }

    @Test
    @DisplayName("31kc-125 - Pruefer 26 [A28]: ein Dienst aus 30x 0x3164 + \"Zaun\" steht"
            + " nicht auf der Tafel (das Bild hat keine Dienstzeile); /auftrag entfernen stoesst"
            + " an, danach ist die Zeile eines entfernten Dienstes weg")
    void fuellerUndEntfernen() {
        AtomicReference<Auftragstafel> ref = new AtomicReference<>();
        Auftragsbuch buch = buch(Auftragstafel.mitAnstoss(new Speicherzug(),
                () -> ref.get().anstoss(), logger));
        ref.set(tafel(buch::offene, 5));
        String fuell = String.valueOf((char) 0x3164).repeat(30) + "Zaun";
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.einstellenDienst(GEBER, 500L, fuell)
                .bescheid());
        assertEquals(1, gelesen);
        assertEquals(List.of("bild:Das Auftragsbrett - die neuesten Auftraege\nGerade ist"
                + " nichts ausgeschrieben - einstellen am Kontorschreiber."), bilder());

        zeit.ms.addAndGet(Auftragstafel.BEFEHL_MS);
        Auftrag zaun = buch.einstellenDienst(GEBER, 700L, "Zaun streichen").auftrag();
        assertEquals(2, gelesen);
        assertEquals("bild:Das Auftragsbrett - die neuesten Auftraege\n"
                + "Dienst: Zaun streichen - 700 M", bilder().get(bilder().size() - 1));

        zeit.ms.addAndGet(Auftragstafel.BEFEHL_MS);
        assertEquals(Auftragsbuch.Bescheid.GUT, buch.entferne(null, zaun.id(), "Unfug")
                .bescheid());
        assertEquals(3, gelesen, "entfernen stoesst an");
        assertEquals("bild:Das Auftragsbrett - die neuesten Auftraege\nGerade ist"
                + " nichts ausgeschrieben - einstellen am Kontorschreiber.",
                bilder().get(bilder().size() - 1));
    }

    private static int zaehle(String text, String was) {
        return text.split(Pattern.quote(was), -1).length - 1;
    }
}
