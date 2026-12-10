package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Rueckbaujournal;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Tat;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Innenausbau: alle Wege, Physik-Kanten, kein Lohn, rueckbau-je-tick [09.12.2026, B10]. */
class HausBahnBWegeTest {

    private static final String ALTFURT = "freimarken:altfurt";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final LocalDate TAG = LocalDate.of(2026, 12, 9);
    private static final UUID MIETER = Spielerprobe.kennungAus(51);
    private static final Schutzwache.Ortsregel.Urteil JA = Schutzwache.Ortsregel.Urteil.ERLAUBT;
    private static final Schutzwache.Ortsregel.Urteil NEIN = Schutzwache.Ortsregel.Urteil.VERBOTEN;

    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "patrizier", "Anker", "altfurt",
                    List.of(new Haus.Punkt(2, 60, -1)),
                    List.of(new Quader(0, 60, 0, 5, 65, 5)), null, null, 0)),
            List.of("patrizier"), List.of()).verzeichnis();
    private Hausschutz schutz;
    private Hausbuch buch;
    private Rueckbaujournal journal;
    /** Lose Orte als "x,y,z" - Location vergleicht die Welt, und die Probe baut sie neu. */
    private final Set<String> lose = new HashSet<>();

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
        Serverprobe.nenne(MIETER, "Mira");
    }

    @BeforeEach
    void vorher() {
        Serverprobe.keineWeltenMehr();
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        buch = new Hausbuch(ablage, new SpeicherKasse(0L), new Speicherzug(),
                () -> new Hauswerte(true, 3, 1, 1, 8, stufen, 15, true),
                () -> verzeichnis, () -> TAG.atTime(12, 0).atZone(ZONE).toInstant(),
                () -> ZONE);
        schutz = new Hausschutz(buch, ALTFURT, Sprachprobe.spracheAusDemJar(),
                Logger.getAnonymousLogger());
        journal = new Rueckbaujournal();
        schutz.gibAusbau(journal, ort -> false, l -> lose.contains(
                l.getBlockX() + "," + l.getBlockY() + "," + l.getBlockZ()));
        assertTrue(ablage.lege(new Hausvertrag("anker", MIETER, 1_000L, 1_000L,
                TAG.plusDays(6), 0, false, "", Instant.parse("2026-12-09T09:00:00Z"), 0L)));
    }

    private static Location ort(int x, int y, int z) {
        return new Location(Serverprobe.welt(ALTFURT), x, y, z);
    }

    private Schutzwache.Ortsregel.Urteil bauen(Location wo) {
        return schutz.pruefe(new Spielerprobe("Mira", MIETER).spieler(), Tat.BAUEN, wo);
    }

    @Test
    @DisplayName("31pk - Wege-Regeln rein: Spielerweg im eigenen Bauraum nein, Physik an einem"
            + " Haus nein, sonst ja")
    void wegeRegeln() {
        assertFalse(Ausbauwache.ohneJournalAbweisen(null), "kein eigener Bauraum");
        assertTrue(Ausbauwache.ohneJournalAbweisen(new Ausbauwache.Ziel("anker", MIETER,
                new Haus.Punkt(1, 61, 1))), "Eimer, Feuerzeug, Rahmen im eigenen Bauraum");
        assertFalse(Ausbauwache.beruehrtHaus(List.of("", "")), "Fluss/Kolben draussen");
        assertTrue(Ausbauwache.beruehrtHaus(List.of("", "anker")), "Ziel im Haus");
        assertTrue(Ausbauwache.beruehrtHaus(List.of("anker", "")), "Quelle im Haus");
        assertTrue(Ausbauwache.beruehrtHaus(List.of("anker", "anker")),
                "auch innen: eine Bewegung im Bauraum ist nicht gemerkt");
    }

    @Test
    @DisplayName("31pl - Physik (b): zweite Haelfte von Tuer, hoher Pflanze und Bett; Ursprung"
            + " beim Setzen Luft, wenn dort schon die eigene Haelfte steht")
    void zweiteHaelfte() {
        assertArrayEquals(new int[] {0, 1, 0},
                Ausbauwache.partner("minecraft:oak_door[facing=north,half=lower,hinge=left]"));
        assertArrayEquals(new int[] {0, -1, 0},
                Ausbauwache.partner("minecraft:oak_door[facing=north,half=upper,hinge=left]"));
        assertArrayEquals(new int[] {1, 0, 0},
                Ausbauwache.partner("minecraft:red_bed[facing=east,occupied=false,part=foot]"));
        assertArrayEquals(new int[] {0, 0, 1},
                Ausbauwache.partner("minecraft:red_bed[facing=north,occupied=false,part=head]"));
        assertArrayEquals(new int[] {0, 0, -1},
                Ausbauwache.partner("minecraft:red_bed[facing=north,occupied=false,part=foot]"));
        assertNull(Ausbauwache.partner("minecraft:oak_stairs[facing=east,half=top]"),
                "Treppe: half=top ist keine zweite Haelfte");
        assertNull(Ausbauwache.partner("minecraft:stone"));
        assertEquals("minecraft:air", Ausbauwache.partnerUrsprung(
                "minecraft:oak_door[facing=north,half=lower]",
                "minecraft:oak_door[facing=north,half=upper]"), "Paper legte schon oben");
        assertEquals("minecraft:short_grass", Ausbauwache.partnerUrsprung(
                "minecraft:oak_door[facing=north,half=lower]", "minecraft:short_grass"),
                "oben stand noch der alte Block");
    }

    @Test
    @DisplayName("31pm - Physik (a): Abbau nein, wenn ein NICHT gemerkter loser Block daran"
            + " haengt; gemerkt oder fest gebaut ja")
    void loseNachbarn() {
        Location boden = ort(2, 61, 2);
        assertEquals(JA, bauen(boden), "ohne Nachbarn");
        lose.add("2,62,2");
        assertEquals(NEIN, bauen(boden), "die Fackel der Ausstattung fiele mit");
        String satz = Sprachprobe.bild(schutz.grund(new Spielerprobe("Mira", MIETER).spieler(),
                Tat.BAUEN, boden));
        assertTrue(satz.contains("Das gehoert zum Haus Anker"), satz);
        assertTrue(journal.merke("anker", MIETER, new Haus.Punkt(2, 62, 2), "minecraft:air"));
        assertEquals(JA, bauen(boden), "die Fackel ist gemerkt - sie gehoert dem Mieter");
        lose.clear();
        lose.add("2,61,6");
        assertEquals(JA, bauen(boden), "nicht benachbart");
        assertTrue(Hausschutz.haengtAn("WALL_TORCH"));
        assertTrue(Hausschutz.haengtAn("OAK_WALL_SIGN"));
        assertTrue(Hausschutz.haengtAn("LADDER"));
        assertTrue(Hausschutz.haengtAn("RED_CARPET"));
        assertTrue(Hausschutz.haengtAn("OAK_DOOR"));
        assertTrue(Hausschutz.haengtAn("POPPY"));
        assertTrue(Hausschutz.haengtAn("SNOW"));
        assertFalse(Hausschutz.haengtAn("SNOW_BLOCK"));
        assertFalse(Hausschutz.haengtAn("SEA_LANTERN"));
        assertFalse(Hausschutz.haengtAn("GRASS_BLOCK"));
        assertFalse(Hausschutz.haengtAn("BEDROCK"));
        assertFalse(Hausschutz.haengtAn("STONE_BRICKS"));
        assertFalse(Hausschutz.haengtAn(null));
    }

    private static final Pattern HANDLER = Pattern.compile(
            "public void (\\w+)\\((\\w+) ereignis\\)");

    /** Je Zuhoerer der Ereignistyp und sein Rumpf bis zum naechsten Zuhoerer. */
    private static Map<String, String> zuhoerer(String text) {
        Map<String, String> m = new LinkedHashMap<>();
        Matcher t = HANDLER.matcher(text);
        int letzter = -1;
        String typ = null;
        while (t.find()) {
            if (typ != null) {
                m.merge(typ, text.substring(letzter, t.start()), String::concat);
            }
            typ = t.group(2);
            letzter = t.start();
        }
        if (typ != null) {
            m.merge(typ, text.substring(letzter), String::concat);
        }
        return m;
    }

    @Test
    @DisplayName("31pn - Alle Wege: jeder Zugang der Schutzwache mit BAUEN (ausser Setzen und"
            + " Abbauen) und jede Physik hat einen abweisenden Zuhoerer in der Ausbauwache")
    void alleWegeAngeschlossen() throws Exception {
        String schutzwache = null;
        String wache = null;
        String plugin = null;
        String verdienst = null;
        for (Path datei : Quellen.alle()) {
            String name = datei.getFileName().toString();
            if (name.equals("Schutzwache.java")) {
                schutzwache = Quellen.text(datei);
            } else if (name.equals("Ausbauwache.java")) {
                wache = Quellen.text(datei);
            } else if (name.equals("FreimarkenPlugin.java")) {
                plugin = Quellen.text(datei);
            } else if (name.equals("Verdienstwache.java")) {
                verdienst = Quellen.text(datei);
            }
        }
        assertNotNull(schutzwache);
        assertNotNull(wache);
        assertNotNull(plugin);
        assertNotNull(verdienst);
        Set<String> bauen = new TreeSet<>();
        zuhoerer(schutzwache).forEach((typ, rumpf) -> {
            if (rumpf.contains("Tat.BAUEN") || rumpf.contains("tatAmWesen(")) {
                bauen.add(typ);
            }
        });
        bauen.remove("BlockBreakEvent");
        bauen.remove("BlockPlaceEvent");
        // Geerntet, nicht abgeschrieben - die Zahl haelt, dass die Ernte nicht leer laeuft.
        assertEquals(Set.of("BlockIgniteEvent", "EntityDamageByEntityEvent",
                "HangingBreakByEntityEvent", "HangingPlaceEvent", "PlayerBucketEmptyEvent",
                "PlayerBucketEntityEvent", "PlayerBucketFillEvent", "PlayerInteractEntityEvent",
                "PlayerInteractEvent", "PlayerLeashEntityEvent", "PlayerUnleashEntityEvent",
                "VehicleDamageEvent"), bauen, "die Spielerwege der Schutzwache");
        Map<String, String> weg = zuhoerer(wache);
        Set<String> gefangen = new TreeSet<>(weg.keySet());
        // HangingBreakByEntityEvent erbt von HangingBreakEvent - der Zuhoerer dort faengt beide.
        if (gefangen.contains("HangingBreakEvent")) {
            gefangen.add("HangingBreakByEntityEvent");
        }
        for (String typ : bauen) {
            assertTrue(gefangen.contains(typ), "kein Weg-Zuhoerer fuer " + typ);
        }
        for (String physik : List.of("BlockFromToEvent", "BlockPistonExtendEvent",
                "BlockPistonRetractEvent", "BlockBurnEvent", "BlockSpreadEvent",
                "EntityExplodeEvent", "BlockExplodeEvent", "HangingBreakEvent",
                "PlayerArmorStandManipulateEvent", "EntityPlaceEvent",
                "EntityChangeBlockEvent")) {
            assertTrue(weg.containsKey(physik), "kein Zuhoerer fuer " + physik);
        }
        // Jeder Weg-Zuhoerer weist ab - ueber die eine Regel, auf LOW vor der Schutzwache.
        Matcher m = Pattern.compile("@EventHandler\\(priority = EventPriority\\.(\\w+)[^)]*\\)"
                + "\\s*public void (weg\\w+)\\((\\w+) ereignis\\)").matcher(wache);
        // [B15] Die Typmenge aus den @EventHandler-Treffern, keine feste Zahl: jede Stelle
        // wird gelesen; was nicht Setzen/Abbauen ist, ist ein Weg und muss die strenge Form
        // unten bestehen.
        Matcher treffer = Pattern.compile("@EventHandler[^\\n]*\\s*public void (\\w+)\\((\\w+) ")
                .matcher(wache);
        int stellen = 0;
        Set<String> wegeAusTreffern = new TreeSet<>();
        while (treffer.find()) {
            stellen++;
            if (Set.of("BlockBreakEvent", "BlockPlaceEvent").contains(treffer.group(2))) {
                continue;
            }
            wegeAusTreffern.add(treffer.group(1));
        }
        assertEquals(wache.split("@EventHandler", -1).length - 1, stellen,
                "jede @EventHandler-Stelle der Ausbauwache gelesen");
        Set<String> wege = new TreeSet<>();
        while (m.find()) {
            wege.add(m.group(2));
            // Der Schildtext [B13] steht auf LOWEST vor der Shopwache und fragt den Hausschutz.
            boolean schild = m.group(3).equals("SignChangeEvent");
            assertEquals(schild ? "LOWEST" : "LOW", m.group(1), m.group(2));
            String rumpf = weg.get(m.group(3));
            assertTrue(rumpf.contains("weise(") || rumpf.contains("beruehrtHaus(")
                    || rumpf.contains("Result.DENY")
                    || schild && rumpf.contains("hausfrage.pruefe("), m.group(2));
        }
        assertEquals(wegeAusTreffern, wege, "jeder Weg-Zuhoerer in der strengen Form");
        assertTrue(wege.size() > bauen.size(), "die Ernte laeuft nicht leer: " + wege);
        assertTrue(weg.containsKey("SignChangeEvent"), "kein Zuhoerer fuer den Schildtext");
        int weise = wache.indexOf("private void weise(");
        assertTrue(wache.substring(weise, wache.indexOf("}", weise))
                .contains("ohneJournalAbweisen(ziel(spieler, ort))"));
        // Kein Lohn im Haus, rueckbau-je-tick lebt, Neulade-Antwort traegt die Klagen.
        int abbau = verdienst.indexOf("public void beimAbbauen(BlockBreakEvent");
        assertTrue(verdienst.substring(abbau, verdienst.indexOf("verdiene(", abbau))
                .contains("if (imHaus.test(block.getLocation())) {"));
        assertTrue(plugin.contains("verdienstwache.gibHausfrage(schutz::imHaus);"));
        assertTrue(plugin.contains("rueckbau.schlag(imSpiel, hauswerte.rueckbauJeTick())"));
        assertTrue(plugin.contains("zeilen.addAll(Hausliste.klagezeilen(liste));"));
        assertFalse(plugin.contains("Rueckbau.JE_SCHLAG"));
    }

    private static YamlConfiguration text(String yaml) throws Exception {
        YamlConfiguration c = new YamlConfiguration();
        c.loadFromString(yaml);
        return c;
    }

    @Test
    @DisplayName("31po - rueckbau-je-tick: 0, 2000 und x klagen (Vorgabe 64), 300 gilt; die"
            + " Neulade-Antwort traegt die Klage")
    void rueckbauJeTick() throws Exception {
        for (String falsch : List.of("0", "2000", "x")) {
            Hausliste.Ergebnis e = Hausliste.ausKonfiguration(text(
                    "hausmiete:\n  rueckbau-je-tick: " + falsch + "\n"));
            assertEquals(64, e.werte().rueckbauJeTick(), falsch);
            assertEquals(1, e.klagen().size(), falsch + ": " + e.klagen());
            assertTrue(e.klagen().get(0).contains("hausmiete.rueckbau-je-tick"), e.klagen().get(0));
            assertEquals(List.of(), Hausliste.neuladezeilen(Hauswerte.VORGABE, e.werte()));
            assertEquals(List.of("Klage: " + e.klagen().get(0)), Hausliste.klagezeilen(e),
                    falsch);
        }
        Hausliste.Ergebnis gut = Hausliste.ausKonfiguration(text(
                "hausmiete:\n  rueckbau-je-tick: 300\n"));
        assertEquals(300, gut.werte().rueckbauJeTick());
        assertTrue(Hausliste.neuladezeilen(Hauswerte.VORGABE, gut.werte())
                .contains("hausmiete.rueckbau-je-tick: 64 -> 300"));
    }

    @Test
    @DisplayName("31pp - Neuladezeilen fuer an, Ausfaelle, Kaution, hoechstens, Gaeste, Stufen;"
            + " die Jar-config: innenausbau false, rueckbau-je-tick 64, keine Klage")
    void neuladezeilen() throws Exception {
        Map<String, Long> stufen = new LinkedHashMap<>(Hauswerte.VORGABE.stufen());
        stufen.put("kate", 500L);
        Hauswerte neu = new Hauswerte(false, 4, 2, 3, 9, stufen, 15, false, 64);
        List<String> z = Hausliste.neuladezeilen(Hauswerte.VORGABE, neu);
        int n = Hauswerte.VORGABE.stufen().size();
        assertEquals(List.of("hausmiete.an: true -> false",
                "hausmiete.ausfaelle-bis-raeumung: 3 -> 4",
                "hausmiete.kaution-wochen: 1 -> 2",
                "hausmiete.hoechstens-je-spieler: 1 -> 3",
                "hausmiete.hoechstens-gaeste: 8 -> 9",
                "hausmiete.stufen: " + n + " -> " + (n + 1) + " Zeilen (geaendert)"), z);
        assertEquals(List.of(), Hausliste.neuladezeilen(Hauswerte.VORGABE, Hauswerte.VORGABE));
        try (var strom = HausBahnBWegeTest.class.getResourceAsStream("/config.yml")) {
            assertNotNull(strom);
            Hausliste.Ergebnis jar = Hausliste.ausKonfiguration(YamlConfiguration
                    .loadConfiguration(new InputStreamReader(strom, StandardCharsets.UTF_8)));
            assertEquals(List.of(), jar.klagen());
            assertFalse(jar.werte().innenausbau(), "Schalter bleibt aus (B10: Gegenproben fehlen)");
            assertEquals(64, jar.werte().rueckbauJeTick());
        }
    }

    private static <T> T wesen(Class<T> art, org.bukkit.entity.EntityType typ) {
        return art.cast(java.lang.reflect.Proxy.newProxyInstance(
                HausBahnBWegeTest.class.getClassLoader(), new Class<?>[] {art},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getType" -> typ;
                    case "toString" -> art.getSimpleName();
                    case "hashCode" -> 3;
                    case "equals" -> eigen == werte[0];
                    default -> throw new UnsupportedOperationException(methode.getName());
                }));
    }

    private static org.bukkit.block.Block blockAm(Location wo) {
        return (org.bukkit.block.Block) java.lang.reflect.Proxy.newProxyInstance(
                HausBahnBWegeTest.class.getClassLoader(),
                new Class<?>[] {org.bukkit.block.Block.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getLocation" -> wo;
                    case "toString" -> "Block " + wo;
                    case "hashCode" -> 5;
                    case "equals" -> eigen == werte[0];
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
    }

    private boolean faellt(org.bukkit.entity.Entity wer, Location wo) {
        return faellt(wer, wo, org.bukkit.Material.AIR);
    }

    /** Das Ereignis mit Ziel {@code zu}: Luft = Losfallen, die eigene Art = Landen. */
    private boolean faellt(org.bukkit.entity.Entity wer, Location wo, org.bukkit.Material zu) {
        Ausbauwache wache = new Ausbauwache(buch, ALTFURT, journal,
                new de.freimarken.kern.SpeicherRueckbau(), Runnable::run,
                () -> Instant.parse("2026-12-09T11:00:00Z"), Sprachprobe.spracheAusDemJar(),
                Logger.getAnonymousLogger(), schutz);
        org.bukkit.event.entity.EntityChangeBlockEvent e =
                new org.bukkit.event.entity.EntityChangeBlockEvent(wer, blockAm(wo),
                        blockdaten(zu, new java.util.ArrayList<>()));
        try {
            wache.wegSchwerkraft(e);
        } catch (GegenstandGefragt gefragt) {
            // Die Naht wurde erreicht - weiter ginge es nur mit Server (isItem).
        }
        return e.isCancelled();
    }

    /** Wirft die BlockData-Attrappe, wenn die Naht nach dem Gegenstand fragt. */
    private static final class GegenstandGefragt extends RuntimeException {
        private static final long serialVersionUID = 1L;

        GegenstandGefragt() {
            super("getPlacementMaterial");
        }
    }

    /** BlockData mit Art; getPlacementMaterial schreibt VOR dem Wurf mit. */
    private static org.bukkit.block.data.BlockData blockdaten(org.bukkit.Material art,
                                                              List<String> mitschrift) {
        return (org.bukkit.block.data.BlockData) java.lang.reflect.Proxy.newProxyInstance(
                HausBahnBWegeTest.class.getClassLoader(),
                new Class<?>[] {org.bukkit.block.data.BlockData.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getMaterial" -> art;
                    case "getPlacementMaterial" -> {
                        mitschrift.add("gegenstand " + art);
                        throw new GegenstandGefragt();
                    }
                    case "toString" -> "BlockData " + art;
                    case "hashCode" -> 7;
                    case "equals" -> eigen == werte[0];
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
    }

    /** Ein fallender Block dieser Art; getDropItem nach Wunsch. */
    private static org.bukkit.entity.FallingBlock fallend(org.bukkit.Material art, boolean drop,
                                                          List<String> mitschrift) {
        return (org.bukkit.entity.FallingBlock) java.lang.reflect.Proxy.newProxyInstance(
                HausBahnBWegeTest.class.getClassLoader(),
                new Class<?>[] {org.bukkit.entity.FallingBlock.class},
                (eigen, methode, werte) -> switch (methode.getName()) {
                    case "getType" -> org.bukkit.entity.EntityType.FALLING_BLOCK;
                    case "getBlockData" -> blockdaten(art, mitschrift);
                    case "getDropItem" -> drop;
                    case "toString" -> "Fallend " + art;
                    case "hashCode" -> 9;
                    case "equals" -> eigen == werte[0];
                    default -> throw new UnsupportedOperationException(methode.getName());
                });
    }

    @Test
    @DisplayName("31pv - Gutachten 3: Amboss, Sand, Kies, Betonpulver, Drachenei ueber dem"
            + " abgebauten W fallen im Haus nicht los (Block bleibt, kein Gegenstand); Landen"
            + " im Haus nein, dann als Gegenstand")
    void schwerkraftGutachten() {
        for (org.bukkit.Material art : List.of(org.bukkit.Material.ANVIL,
                org.bukkit.Material.SAND, org.bukkit.Material.GRAVEL,
                org.bukkit.Material.WHITE_CONCRETE_POWDER, org.bukkit.Material.DRAGON_EGG,
                org.bukkit.Material.POINTED_DRIPSTONE)) {
            List<String> mitschrift = new java.util.ArrayList<>();
            assertTrue(faellt(fallend(art, true, mitschrift), ort(2, 62, 2)),
                    art + " faellt los");
            assertEquals(List.of(), mitschrift, art + ": Losfallen gibt keinen Gegenstand");
            assertFalse(faellt(fallend(art, true, mitschrift), ort(20, 62, 20)),
                    art + " draussen");
        }
        // Gewaesserter Tropfstein: das Ziel ist Wasser - Losfallen, nicht Landen.
        List<String> nass = new java.util.ArrayList<>();
        assertTrue(faellt(fallend(org.bukkit.Material.POINTED_DRIPSTONE, true, nass),
                ort(2, 62, 2),
                org.bukkit.Material.WATER));
        assertEquals(List.of(), nass);
        // Landen im Haus (von draussen hereingefallen): nein, und der Block faellt als Gegenstand.
        List<String> landen = new java.util.ArrayList<>();
        assertTrue(faellt(fallend(org.bukkit.Material.SAND, true, landen), ort(1, 61, 1),
                org.bukkit.Material.SAND));
        assertEquals(List.of("gegenstand SAND"), landen, "Landen: Gegenstand an der Landestelle");
        List<String> ohne = new java.util.ArrayList<>();
        assertTrue(faellt(fallend(org.bukkit.Material.SAND, false, ohne), ort(1, 61, 1),
                org.bukkit.Material.SAND));
        assertEquals(List.of(), ohne, "getDropItem false - wie im Spiel kein Gegenstand");
        List<String> draussen = new java.util.ArrayList<>();
        assertFalse(faellt(fallend(org.bukkit.Material.SAND, true, draussen), ort(20, 61, 20),
                org.bukkit.Material.SAND));
        assertEquals(List.of(), draussen, "draussen landet der Block selbst");
        assertTrue(Ausbauwache.landet("SAND", "SAND"));
        assertFalse(Ausbauwache.landet("AIR", "SAND"));
        assertFalse(Ausbauwache.landet("WATER", "POINTED_DRIPSTONE"));
        assertFalse(Ausbauwache.landet(null, "SAND"));
    }

    /** Die Namen aus Gutachten 3, Befund 0 - je einer muss in der paper-api stehen. */
    private static final List<String> GUTACHTEN_LOSE = List.of("COCOA", "NETHER_WART",
            "BIG_DRIPLEAF", "BIG_DRIPLEAF_STEM", "SMALL_DRIPLEAF", "PITCHER_PLANT",
            "PITCHER_CROP", "LEAF_LITTER", "SHORT_DRY_GRASS", "TALL_DRY_GRASS", "RESIN_CLUMP",
            "PALE_HANGING_MOSS", "SCULK_VEIN", "CHORUS_PLANT", "CHORUS_FLOWER", "NETHER_SPROUTS");

    @Test
    @DisplayName("31pw - Gutachten 3: jeder haengende Name der neuesten Version ist lose;"
            + " volle Bloecke mit aehnlichem Namen nicht")
    void haengendeArten() {
        Set<String> imSpiel = new TreeSet<>();
        for (org.bukkit.Material m : org.bukkit.Material.values()) {
            imSpiel.add(m.name());
        }
        int getroffen = 0;
        for (String name : GUTACHTEN_LOSE) {
            assertTrue(imSpiel.contains(name), "paper-api kennt " + name + " nicht");
            assertTrue(Hausschutz.haengtAn(name), name);
            getroffen++;
        }
        assertEquals(16, getroffen, "Zahl der Gutachten-Namen");
        for (String voll : List.of("STONE", "OAK_PLANKS", "SEA_LANTERN", "NETHER_WART_BLOCK",
                "RESIN_BLOCK", "SCULK", "PALE_MOSS_BLOCK", "MOSS_BLOCK", "GRASS_BLOCK")) {
            assertTrue(imSpiel.contains(voll), "paper-api kennt " + voll + " nicht");
            assertFalse(Hausschutz.haengtAn(voll), voll);
        }
    }

    @Test
    @DisplayName("31px - Stapel-Setzen: in einen ungemerkten Ursprung derselben Art nein,"
            + " gemerkter Mieterbau ja; vorDemSetzen fragt die Regel mit dem ersetzten Zustand")
    void stapelInUrsprung() throws Exception {
        for (String art : List.of("OAK_SLAB", "CANDLE", "SEA_PICKLE", "SNOW", "PINK_PETALS",
                "LEAF_LITTER", "TURTLE_EGG")) {
            assertTrue(Ausbauwache.stapeltInUrsprung(false, art, art), art + " in Ursprung");
            assertFalse(Ausbauwache.stapeltInUrsprung(true, art, art), art + " Mieterbau");
        }
        assertFalse(Ausbauwache.stapeltInUrsprung(false, "SHORT_GRASS", "STONE"),
                "Ersetzen einer anderen Art ist Setzen, kein Stapeln");
        assertFalse(Ausbauwache.stapeltInUrsprung(false, "AIR", "AIR"));
        assertFalse(Ausbauwache.stapeltInUrsprung(false, null, "STONE"));
        // Bewusst KEINE Differenz im Rueckbau: abgebaut und neu gefuellt sind beide Stueck
        // des Mieters (gemerkte Stelle, jetzt double -> 2).
        assertEquals(List.of(new Rueckbau.Stueck("OAK_SLAB", 2)), Rueckbau.stuecke(
                "minecraft:oak_slab[type=double,waterlogged=false]", "OAK_SLAB"));
        String wache = null;
        for (Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals("Ausbauwache.java")) {
                wache = Quellen.text(datei);
            }
        }
        assertNotNull(wache);
        int von = wache.indexOf("public void vorDemSetzen(");
        String rumpf = wache.substring(von, wache.indexOf("public void nachDemAbbau(", von));
        int regel = rumpf.indexOf("stapeltInUrsprung(journal.ursprung(");
        assertTrue(regel > 0, rumpf);
        assertTrue(rumpf.indexOf("getBlockReplacedState().getType().name()", regel) > regel,
                rumpf);
        int nein = rumpf.indexOf("boolean nein = stapeltInUrsprung(");
        assertTrue(nein > 0 && rumpf.indexOf("if (nein) {", nein) > nein
                && rumpf.indexOf("ereignis.setCancelled(true);", rumpf.indexOf("if (nein) {"))
                > 0, rumpf);
        assertEquals(1, wache.split("stapeltInUrsprung\\(", -1).length - 2,
                "genau ein Aufruf der Stapelregel (plus die Deklaration)");
    }

    @Test
    @DisplayName("31rc - Physik (b) verdrahtet: vorDemSetzen, nachDemSetzen und nachDemAbbau"
            + " fragen die zweite Haelfte ueber partner")
    void zweiteHaelfteVerdrahtet() throws Exception {
        String wache = null;
        for (Path datei : Quellen.alle()) {
            if (datei.getFileName().toString().equals("Ausbauwache.java")) {
                wache = Quellen.text(datei);
            }
        }
        assertNotNull(wache);
        Map<String, String> rumpf = new LinkedHashMap<>();
        Matcher m = HANDLER.matcher(wache);
        int letzter = -1;
        String name = null;
        while (m.find()) {
            if (name != null) {
                rumpf.put(name, wache.substring(letzter, m.start()));
            }
            name = m.group(1);
            letzter = m.start();
        }
        rumpf.put(name, wache.substring(letzter));
        int gefunden = 0;
        for (String handler : List.of("vorDemSetzen", "nachDemSetzen", "nachDemAbbau")) {
            assertTrue(rumpf.containsKey(handler), handler);
            assertTrue(rumpf.get(handler).contains("int[] d = partner("), handler);
            assertTrue(rumpf.get(handler).contains("getRelative(d[0], d[1], d[2])"), handler);
            gefunden++;
        }
        assertEquals(3, gefunden);
    }

    @Test
    @DisplayName("31pu - Schwerkraft im Haus nein, draussen ja; nur fallende Bloecke;"
            + " wegWesenSchaden: Zombie ja, Rahmen und Staender nein")
    void schwerkraftUndWesen() {
        org.bukkit.entity.FallingBlock sand = fallend(org.bukkit.Material.SAND, true,
                new java.util.ArrayList<>());
        assertTrue(faellt(sand, ort(1, 61, 1)), "Sand im Haus");
        assertTrue(faellt(sand, ort(2, 61, -1)), "Sand an der Tuer (obere Haelfte)");
        assertFalse(faellt(sand, ort(20, 61, 20)), "Sand draussen");
        assertFalse(faellt(wesen(org.bukkit.entity.Enderman.class,
                org.bukkit.entity.EntityType.ENDERMAN), ort(1, 61, 1)),
                "kein fallender Block - die Regel ist nur Schwerkraft");
        assertFalse(Ausbauwache.wesenDesHauses(wesen(org.bukkit.entity.Zombie.class,
                org.bukkit.entity.EntityType.ZOMBIE)), "Zombie schlagen geht");
        assertFalse(Ausbauwache.wesenDesHauses(null));
        assertTrue(Ausbauwache.wesenDesHauses(wesen(org.bukkit.entity.ItemFrame.class,
                org.bukkit.entity.EntityType.ITEM_FRAME)), "Rahmen");
        assertTrue(Ausbauwache.wesenDesHauses(wesen(org.bukkit.entity.Painting.class,
                org.bukkit.entity.EntityType.PAINTING)), "Bild");
        assertTrue(Ausbauwache.wesenDesHauses(wesen(org.bukkit.entity.ArmorStand.class,
                org.bukkit.entity.EntityType.ARMOR_STAND)), "Staender");
    }
}
