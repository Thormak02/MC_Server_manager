package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Bahn F40: Kleinfehler - Bauhand ohne doppelte Wesen, Grenzen je Chunk, Bodentexte. */
@DisplayName("Bahn F40: Kleinfehler und Grenzen")
class BahnF40Test {

    @Test
    @DisplayName("40f-3 Bauhand: beim Neusetzen weicht ein altes Wesen derselben Art - nie ein"
            + " Spieler, nie ein Plugin-Wesen, nie eine Art, die die Struktur nicht bringt")
    void bauhandWeicht() {
        Set<String> mit = Set.of("ITEM_FRAME", "ARMOR_STAND");
        assertTrue(Strukturgriff.weicht("ITEM_FRAME", false, false, mit));
        assertTrue(Strukturgriff.weicht("ARMOR_STAND", false, false, mit));
        assertFalse(Strukturgriff.weicht("VILLAGER", false, false, mit));
        assertFalse(Strukturgriff.weicht("ITEM_FRAME", false, true, mit));
        assertFalse(Strukturgriff.weicht("ITEM_FRAME", true, false, mit));
        assertFalse(Strukturgriff.weicht("ITEM_FRAME", false, false, Set.of()));
        assertFalse(Strukturgriff.weicht(null, false, false, mit));
    }

    @Test
    @DisplayName("40f-4 Bauhand: Plugin-Wesen erkennt man am Etikett freimarken-... oder am"
            + " Schluesselraum freimarken - fremde Etiketten und Raeume zaehlen nicht")
    void bauhandVomPlugin() {
        assertTrue(Strukturgriff.vomPlugin(Set.of("freimarken-figur"), Set.of()));
        assertTrue(Strukturgriff.vomPlugin(Set.of("freimarken-jagdtafel"), Set.of()));
        assertTrue(Strukturgriff.vomPlugin(Set.of(), Set.of("minecraft", "freimarken")));
        assertFalse(Strukturgriff.vomPlugin(Set.of("andere-figur"), Set.of("minecraft")));
        assertFalse(Strukturgriff.vomPlugin(Set.of(), Set.of()));
    }

    @Test
    @DisplayName("40f-5 Bauhand verdrahtet: vor dem Setzen raeumen, danach die zweiten"
            + " Fassungen der Plugin-Wesen entfernen - beides in setze, in dieser Reihenfolge")
    void bauhandVerdrahtet() throws Exception {
        String q = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/Strukturgriff.java"));
        int setze = q.indexOf("public int setze(String name, Quader bereich, int grad) {");
        int ende = q.indexOf("public String sichere(", setze);
        assertTrue(setze > 0 && ende > setze, "setze nicht gefunden");
        String rumpf = q.substring(setze, ende);
        int laden = rumpf.indexOf("wesenImKasten(bereich, kasten);");
        int raeume = rumpf.indexOf("raeumeWesen(struktur, vorher);");
        int place = rumpf.indexOf("struktur.place(");
        int zweit = rumpf.indexOf("entferneZweitfassungen(bereich, kasten, vorher);");
        assertTrue(laden > 0 && raeume > laden && place > raeume && zweit > place, rumpf);
        assertFalse(rumpf.contains("getNearbyEntities"), "getNearbyEntities laedt nichts");
    }

    private static final Set<String> WELTEN = Set.of("marktstadt", "altfurt", "kornmark");

    private static Chunkgrenze.Ergebnis lies(String yaml) throws Exception {
        YamlConfiguration y = new YamlConfiguration();
        y.loadFromString(yaml);
        return Chunkgrenze.ausKonfiguration(y, WELTEN, n -> "freimarken:" + n);
    }

    @Test
    @DisplayName("40f-6 Chunkgrenze: die ausgelieferte config.yml liest sich ohne Klage - vier"
            + " Gruppen, Wesen 60, custom nie unter den Gruenden")
    void chunkgrenzeVorlage() throws Exception {
        YamlConfiguration y = YamlConfiguration.loadConfiguration(
                Path.of("src/main/resources/config.yml").toFile());
        var namen = y.getConfigurationSection("welten").getKeys(false);
        Chunkgrenze.Ergebnis e = Chunkgrenze.ausKonfiguration(y, namen,
                n -> "freimarken:" + n);
        assertEquals(List.of(), e.klagen());
        Chunkgrenze.Werte w = e.werte();
        assertTrue(w.an());
        assertEquals(List.of("trichter", "beobachter", "kolben", "redstone"),
                w.gruppen().stream().map(Chunkgrenze.Gruppe::schluessel).toList());
        assertEquals("trichter", w.gruppe("hopper").schluessel());
        assertEquals("kolben", w.gruppe("sticky_piston").schluessel());
        assertEquals("redstone", w.gruppe("redstone_wire").schluessel());
        assertNull(w.gruppe("stone"));
        assertEquals(60, w.wesenHoechstens());
        assertFalse(w.wesenGruende().contains("custom"));
        assertTrue(w.zaehlt("freimarken:marktstadt"));
        assertTrue(w.zaehlt("freimarken:altfurt"), "Altfurt: Mieter bauen dort");
        assertTrue(w.wesenGruende().containsAll(Set.of("village_defense", "nether_portal",
                "slime_split", "duplication", "beehive", "ocelot_baby")));
    }

    @Test
    @DisplayName("40f-7 Chunkgrenze: der hoechstens-te Block geht, der naechste nicht -"
            + " gezaehlt NACH dem Setzen")
    void chunkgrenzeRand() {
        assertFalse(Chunkgrenze.zuViele(31, 32));
        assertFalse(Chunkgrenze.zuViele(32, 32));
        assertTrue(Chunkgrenze.zuViele(33, 32));
        assertFalse(Chunkgrenze.zuViele(1, 1));
        assertTrue(Chunkgrenze.zuViele(2, 1));
    }

    @Test
    @DisplayName("40f-8 Chunkgrenze Wesen: sperrt erst AB der Grenze, nur bei den Gruenden,"
            + " nie bei custom, nie bei Grenze 0 oder aus")
    void chunkgrenzeWesen() throws Exception {
        Chunkgrenze.Werte w = lies("chunkgrenzen:\n  welten: [marktstadt]\n"
                + "  wesen-hoechstens: 10\n  wesen-gruende: [breeding, custom]\n").werte();
        assertFalse(w.wesenGesperrt("breeding", 9));
        assertTrue(w.wesenGesperrt("breeding", 10));
        assertFalse(w.wesenGesperrt("natural", 50));
        assertFalse(w.wesenGesperrt("custom", 50));
        assertFalse(lies("chunkgrenzen:\n  wesen-hoechstens: 0\n"
                + "  wesen-gruende: [breeding]\n").werte().wesenGesperrt("breeding", 500));
        Chunkgrenze.Werte aus = lies("chunkgrenzen:\n  an: false\n  welten: [marktstadt]\n"
                + "  wesen-hoechstens: 1\n  wesen-gruende: [breeding]\n"
                + "  gruppen:\n    t:\n      hoechstens: 1\n      arten: [hopper]\n").werte();
        assertFalse(aus.wesenGesperrt("breeding", 5));
        assertNull(aus.gruppe("hopper"));
        assertFalse(aus.zaehlt("freimarken:marktstadt"));
    }

    @Test
    @DisplayName("40f-9 Chunkgrenze Klagen: fremde Welt, doppelte Art, Gruppe ohne arten oder"
            + " hoechstens, custom unter den Gruenden - je eine Zeile, der Rest gilt")
    void chunkgrenzeKlagen() throws Exception {
        Chunkgrenze.Ergebnis e = lies("chunkgrenzen:\n  welten: [marktstadt, mond]\n"
                + "  wesen-gruende: [custom, breeding]\n  gruppen:\n"
                + "    a:\n      hoechstens: 4\n      arten: [hopper]\n"
                + "    b:\n      hoechstens: 4\n      arten: [hopper, observer]\n"
                + "    c:\n      hoechstens: 4\n      arten: []\n"
                + "    d:\n      arten: [piston]\n");
        assertEquals(List.of(
                "chunkgrenzen.welten: \"mond\" steht nicht in welten: - sie faellt weg.",
                "chunkgrenzen.gruppen.b.arten: \"hopper\" steht schon in einer Gruppe davor"
                        + " - es zaehlt nur die erste.",
                "chunkgrenzen.gruppen.c hat keine arten - die Gruppe faellt weg.",
                "chunkgrenzen.gruppen.d hat kein gueltiges hoechstens - die Gruppe faellt weg.",
                "chunkgrenzen.wesen-gruende: \"custom\" setzt das Plugin selbst (Figuren,"
                        + " Statuen, Pferde) - es faellt weg."), e.klagen());
        assertEquals(Set.of("freimarken:marktstadt"), e.werte().welten());
        assertEquals("a", e.werte().gruppe("hopper").schluessel());
        assertEquals("b", e.werte().gruppe("observer").schluessel());
        assertNull(e.werte().gruppe("piston"));
        assertEquals(Set.of("breeding"), e.werte().wesenGruende());
    }

    @Test
    @DisplayName("40f-10 Chunkgrenze: Neuladen nennt jeden geaenderten Wert; der Satz an den"
            + " Spieler nennt Grenze und Gruppe")
    void chunkgrenzeNeuladenUndSatz() throws Exception {
        Chunkgrenze.Werte alt = lies("chunkgrenzen:\n  wesen-hoechstens: 10\n").werte();
        Chunkgrenze.Werte neu = lies("chunkgrenzen:\n  an: false\n"
                + "  wesen-hoechstens: 20\n").werte();
        assertEquals(List.of("Neu geladen: chunkgrenzen.an true -> false.",
                "Neu geladen: chunkgrenzen.wesen-hoechstens 10 -> 20."),
                Chunkgrenze.neuladezeilen(alt, neu));
        String satz = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
                .plainText().serialize(Sprachprobe.spracheAusDemJar().eineZeile(
                        ChunkgrenzeSatz.ZU_VIELE, Einsatz.von("gruppe", "Trichter")
                                .mit("hoechstens", 32L)));
        assertEquals("In diesem Chunk stehen schon 32 Trichter - mehr laesst die Stadt nicht"
                + " zu. Bau den Rest im Nachbarchunk.", satz);
    }

    @Test
    @DisplayName("40f-11 Chunkgrenze verdrahtet: Wache angemeldet, Start und Neuladen lesen,"
            + " die Wache bricht nach zuViele ab und fragt wesenGesperrt")
    void chunkgrenzeVerdrahtet() throws Exception {
        String plugin = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        assertTrue(plugin.contains("        richteChunkgrenzeEin();\n"));
        assertTrue(plugin.contains("new Chunkgrenzwache(() -> chunkgrenzwerte, () -> sprache)"));
        assertTrue(plugin.contains("geaendert.addAll(uebernimmChunkgrenze(getConfig(), false));"));
        String wache = Files.readString(Path.of(
                "src/main/java/de/freimarken/paper/Chunkgrenzwache.java"));
        int zu = wache.indexOf("if (Chunkgrenze.zuViele(anzahl, gruppe.hoechstens())) {");
        int ab = wache.indexOf("ereignis.setCancelled(true);", zu);
        assertTrue(zu > 0 && ab > zu, "zuViele bricht nicht ab");
        int ws = wache.indexOf("if (w.wesenGesperrt(grund, anzahl)) {");
        assertTrue(ws > 0 && wache.indexOf("ereignis.setCancelled(true);", ws) > ws);
    }

    // ---- Behebung der Prueferbefunde [12.12.2026] ----

    private static Strukturgriff.Wesenbild wb(String id, String typ, int x, String... merk) {
        return new Strukturgriff.Wesenbild(java.util.UUID.nameUUIDFromBytes(id.getBytes()),
                typ, x, 65, 0, Set.of(merk));
    }

    @Test
    @DisplayName("40f-12 Bauhand: eine Zweitfassung geht nur mit Zwilling von vorher (Art,"
            + " Stelle, Merkzeichen) - ein spaet geladenes Original ohne Zwilling bleibt")
    void bauhandNurMitZwilling() {
        var figur = wb("a", "VILLAGER", 1, "freimarken-figur");
        var kopie = wb("b", "VILLAGER", 1, "freimarken-figur");
        var spaet = wb("c", "VILLAGER", 5, "freimarken-figur");
        var tafel = wb("d", "ITEM_FRAME", 2, "freimarken:tafel");
        var rahmen = wb("e", "ITEM_FRAME", 3);
        assertEquals(Set.of(kopie.id()), Strukturgriff.zweitfassungen(
                List.of(figur, tafel), List.of(figur, kopie, spaet, tafel, rahmen)));
        // Nichts vorher gesehen (Chunk war leer geladen): nichts geht.
        assertEquals(Set.of(), Strukturgriff.zweitfassungen(List.of(),
                List.of(figur, kopie, spaet)));
        // Andere Merkzeichen oder andere Art sind kein Zwilling.
        assertEquals(Set.of(), Strukturgriff.zweitfassungen(List.of(figur),
                List.of(figur, wb("f", "VILLAGER", 1, "freimarken-statue"),
                        wb("g", "ARMOR_STAND", 1, "freimarken-figur"))));
    }

    @Test
    @DisplayName("40f-13 Bauhand: die Chunkspanne deckt jeden Block des Quaders, auch negativ")
    void bauhandChunkspanne() {
        assertEquals(List.of(0, 0), arr(Strukturgriff.chunkspanne(0, 15)));
        assertEquals(List.of(0, 1), arr(Strukturgriff.chunkspanne(15, 16)));
        assertEquals(List.of(-1, 0), arr(Strukturgriff.chunkspanne(-1, 0)));
        assertEquals(List.of(-2, -1), arr(Strukturgriff.chunkspanne(-17, -16)));
        assertEquals(List.of(-1, 0), arr(Strukturgriff.chunkspanne(3, -5)));
    }

    private static List<Integer> arr(int[] a) {
        return List.of(a[0], a[1]);
    }

    /** Ein Wesen als Attrappe; entfernt sich aus der Chunkliste. */
    private static org.bukkit.entity.Entity wesen(List<org.bukkit.entity.Entity> chunk,
            org.bukkit.World welt, org.bukkit.entity.EntityType typ, int x, String... tags) {
        java.util.UUID id = java.util.UUID.randomUUID();
        Object pdc = java.lang.reflect.Proxy.newProxyInstance(
                BahnF40Test.class.getClassLoader(),
                new Class<?>[] {org.bukkit.persistence.PersistentDataContainer.class},
                (p, m, a) -> m.getName().equals("getKeys") ? Set.of() : null);
        org.bukkit.entity.Entity[] selbst = new org.bukkit.entity.Entity[1];
        selbst[0] = (org.bukkit.entity.Entity) java.lang.reflect.Proxy.newProxyInstance(
                BahnF40Test.class.getClassLoader(),
                new Class<?>[] {org.bukkit.entity.Entity.class}, (p, m, a) -> switch (
                        m.getName()) {
                    case "getType" -> typ;
                    case "getUniqueId" -> id;
                    case "getLocation" -> new org.bukkit.Location(welt, x + 0.5, 65, 1.5);
                    case "getScoreboardTags" -> Set.of(tags);
                    case "getPersistentDataContainer" -> pdc;
                    case "remove" -> {
                        chunk.remove(selbst[0]);
                        yield null;
                    }
                    case "hashCode" -> id.hashCode();
                    case "equals" -> p == a[0];
                    default -> null;
                });
        chunk.add(selbst[0]);
        return selbst[0];
    }

    @Test
    @DisplayName("40f-14 Bauhand am Griff: ungeladene Wesen (getNearbyEntities leer) werden"
            + " ueber den Chunk geladen - der alte Rahmen weicht, die Kopie der Figur geht,"
            + " das Original und der neue Rahmen bleiben")
    void bauhandLaedtDenChunk(@org.junit.jupiter.api.io.TempDir Path ordner) throws Exception {
        Files.writeString(ordner.resolve("haus.nbt"), "x");
        List<org.bukkit.entity.Entity> chunk = new java.util.ArrayList<>();
        org.bukkit.World[] welt = new org.bukkit.World[1];
        org.bukkit.Chunk ch = (org.bukkit.Chunk) java.lang.reflect.Proxy.newProxyInstance(
                BahnF40Test.class.getClassLoader(), new Class<?>[] {org.bukkit.Chunk.class},
                (p, m, a) -> switch (m.getName()) {
                    case "getEntities" -> chunk.toArray(new org.bukkit.entity.Entity[0]);
                    case "isEntitiesLoaded" -> true;
                    default -> null;
                });
        welt[0] = (org.bukkit.World) java.lang.reflect.Proxy.newProxyInstance(
                BahnF40Test.class.getClassLoader(), new Class<?>[] {org.bukkit.World.class},
                (p, m, a) -> switch (m.getName()) {
                    case "getChunkAt" -> ch;
                    case "getNearbyEntities" -> List.of();
                    default -> null;
                });
        var alterRahmen = wesen(chunk, welt[0], org.bukkit.entity.EntityType.ITEM_FRAME, 1);
        var figur = wesen(chunk, welt[0], org.bukkit.entity.EntityType.VILLAGER, 2,
                "freimarken-figur");
        List<org.bukkit.entity.Entity> gesetzt = new java.util.ArrayList<>();
        org.bukkit.structure.Structure struktur = (org.bukkit.structure.Structure)
                java.lang.reflect.Proxy.newProxyInstance(BahnF40Test.class.getClassLoader(),
                        new Class<?>[] {org.bukkit.structure.Structure.class},
                        (p, m, a) -> switch (m.getName()) {
                            case "getSize" -> new org.bukkit.util.BlockVector(4, 4, 4);
                            case "getEntities" -> List.of(alterRahmen);
                            case "place" -> {
                                gesetzt.add(wesen(chunk, welt[0],
                                        org.bukkit.entity.EntityType.ITEM_FRAME, 1));
                                gesetzt.add(wesen(chunk, welt[0],
                                        org.bukkit.entity.EntityType.VILLAGER, 2,
                                        "freimarken-figur"));
                                yield null;
                            }
                            default -> null;
                        });
        org.bukkit.structure.StructureManager verwaltung =
                (org.bukkit.structure.StructureManager) java.lang.reflect.Proxy
                        .newProxyInstance(BahnF40Test.class.getClassLoader(),
                                new Class<?>[] {org.bukkit.structure.StructureManager.class},
                                (p, m, a) -> m.getName().equals("loadStructure")
                                        ? struktur : null);
        var griff = new Strukturgriff.AufDerWelt(welt[0], verwaltung, ordner.toFile());
        assertEquals(64, griff.setze("haus", new de.freimarken.kern.Quader(0, 64, 0, 3, 67,
                3), 0));
        assertFalse(chunk.contains(alterRahmen), "alter Rahmen blieb - Chunk nicht geladen");
        assertTrue(chunk.contains(figur), "Original-Figur ging");
        assertTrue(chunk.contains(gesetzt.get(0)), "neuer Rahmen fehlt");
        assertFalse(chunk.contains(gesetzt.get(1)), "Kopie der Figur blieb");
        assertEquals(2, chunk.size());
    }

    @Test
    @DisplayName("40f-15 Chunkgrenze Klagen: ein unbekannter Spawngrund und ein unbekannter"
            + " Blockname fallen mit Klage weg")
    void chunkgrenzeTippfehler() throws Exception {
        Chunkgrenze.Ergebnis e = lies("chunkgrenzen:\n"
                + "  wesen-gruende: [villages_defense, village_defense]\n  gruppen:\n"
                + "    a:\n      hoechstens: 4\n      arten: [hoper, hopper]\n");
        assertEquals(List.of(
                "chunkgrenzen.gruppen.a.arten: \"hoper\" ist keine Blockart von Minecraft"
                        + " - sie faellt weg.",
                "chunkgrenzen.wesen-gruende: \"villages_defense\" ist kein Spawngrund von"
                        + " Minecraft - er faellt weg."), e.klagen());
        assertEquals(Set.of("village_defense"), e.werte().wesenGruende());
        assertEquals(Set.of("hopper"), e.werte().gruppe("hopper").arten());
    }

    @Test
    @DisplayName("40f-16 Chunkgrenze zaehlt: leere Abschnitte uebersprungen, Abbruch bei genug;"
            + " der hoechstens-te geht, hoechstens+1 nicht")
    void chunkgrenzeZaehlt() {
        // 48 Trichter in Abschnitt y 0..15 (x 0..2, alle z bei y 0); alles andere leer.
        int[] gefragt = new int[1];
        org.bukkit.ChunkSnapshot bild = (org.bukkit.ChunkSnapshot) java.lang.reflect.Proxy
                .newProxyInstance(BahnF40Test.class.getClassLoader(),
                        new Class<?>[] {org.bukkit.ChunkSnapshot.class},
                        (p, m, a) -> switch (m.getName()) {
                            case "isSectionEmpty" -> (int) a[0] != 4;
                            case "getBlockType" -> {
                                gefragt[0]++;
                                yield (int) a[0] < 3 && (int) a[1] == 0
                                        ? org.bukkit.Material.HOPPER : org.bukkit.Material.AIR;
                            }
                            default -> null;
                        });
        Set<org.bukkit.Material> t = java.util.EnumSet.of(org.bukkit.Material.HOPPER);
        assertEquals(48, Chunkgrenzwache.zaehle(bild, -64, 320, t, 1000));
        assertEquals(16 * 16 * 16, gefragt[0], "nur der eine volle Abschnitt");
        int hoechstens = 48;
        int n = Chunkgrenzwache.zaehle(bild, -64, 320, t, hoechstens + 1);
        assertFalse(Chunkgrenze.zuViele(n, hoechstens));
        hoechstens = 47;
        n = Chunkgrenzwache.zaehle(bild, -64, 320, t, hoechstens + 1);
        assertEquals(48, n);
        assertTrue(Chunkgrenze.zuViele(n, hoechstens));
        assertEquals(0, Chunkgrenzwache.zaehle(bild, -64, 320, Set.of(), 5));
    }

    @Test
    @DisplayName("40f-17 Plugin-Wesen: Haustiere, Begleitpferde und Rennpferde tragen einen"
            + " Schluessel im Raum freimarken - sie zaehlen nie und weichen nie")
    void pluginWesenMarken() {
        assertTrue(Strukturgriff.vomPlugin(Set.of(),
                Set.of(Begleiterwache.MARKE.getNamespace())));
        assertTrue(Strukturgriff.vomPlugin(Set.of(), Set.of(Leihgaben.MARKE.getNamespace())));
    }

    @Test
    @DisplayName("40f-18 Spielerwiki regeln.md: Umlaute im Abschnitt Grenzen je Chunk")
    void regelnUmlaut() throws Exception {
        String r = Files.readString(Path.of("../../spielerseite/wiki/regeln.md"));
        assertTrue(r.contains("die ganze H\u00f6he"));
        assertFalse(r.contains("Hoehe"));
    }
}
