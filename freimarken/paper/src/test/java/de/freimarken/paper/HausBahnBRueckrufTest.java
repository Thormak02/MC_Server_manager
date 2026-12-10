package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Rueckbaujournal;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Tat;
import de.freimarken.kern.Wappen;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Hauswappen folgt dem Wappen, Wappenplatz gegen Welt-Taten [09.12.2026, B18 Block 1]:
 * der Rueckruf der Wappenrolle ueber setzeSchildtext, die Setz- und Leerregel am Platz
 * (Pruefer 17), die gemeinsame Hausfrage mit Stuetze und kein Gegenstand am Platz.
 */
class HausBahnBRueckrufTest {

    private static final String ALTFURT = "freimarken:altfurt";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID MIETER = Spielerprobe.kennungAus(281);
    private static final UUID OHNE = Spielerprobe.kennungAus(282);
    private static final Sprache SPRACHE = Sprachprobe.spracheAusDemJar();
    /** Ausserhalb des Bauraums, blickt nach Osten: die Stuetze (5,61,2) liegt im Bauraum. */
    private static final Haus.Wappenort AN_ANKER = new Haus.Wappenort(6, 61, 2, 270);
    /** Im Bauraum, blickt nach Sueden: die Stuetze (22,61,21) liegt im Bauraum. */
    private static final Haus.Wappenort IN_KATE = new Haus.Wappenort(22, 61, 22, 0);
    /** Ausserhalb, blickt nach Westen: Platz (47,61,42) UND Stuetze (48,61,42) aussen. */
    private static final Haus.Wappenort AM_TURM = new Haus.Wappenort(47, 61, 42, 90);

    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "patrizier", "Am Anker", "altfurt", List.of(),
                    List.of(new Quader(0, 60, 0, 5, 65, 5)), null, null, 0, AN_ANKER),
            new Haus("kate", "patrizier", "Alte Kate", "altfurt", List.of(),
                    List.of(new Quader(20, 60, 20, 25, 65, 25)), null, null, 0, IN_KATE),
            new Haus("turm", "patrizier", "Turm", "altfurt", List.of(),
                    List.of(new Quader(40, 60, 40, 45, 65, 45)), null, null, 0, AM_TURM)),
            List.of("patrizier"), List.of()).verzeichnis();
    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    private final Map<UUID, Wappen> wappen = new HashMap<>();
    private final List<String> welt = new ArrayList<>();
    private final List<String> klagen = new ArrayList<>();
    private Hauswappen.Platz platz = new Hauswappen.Platz(false, true, true);
    private final Instant jetzt = LocalDate.of(2026, 12, 9).atTime(12, 0).atZone(ZONE)
            .toInstant();
    private boolean innenausbau;
    private Hausbuch buch;
    private Hausschildwache wache;
    private Hauswappen<String> hauswappen;
    private Logger protokoll;
    private World w;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
        Serverprobe.nenne(MIETER, "Mira");
        Serverprobe.nenne(OHNE, "Otto");
    }

    @BeforeEach
    void vorher() {
        Serverprobe.keineWeltenMehr();
        w = Serverprobe.welt(ALTFURT);
        protokoll = Logger.getAnonymousLogger();
        protokoll.setUseParentHandlers(false);
        protokoll.addHandler(new Handler() {
            @Override
            public void publish(LogRecord r) {
                klagen.add(r.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        buch = new Hausbuch(ablage, kasse, new Speicherzug(),
                () -> new Hauswerte(true, 3, 1, 3, 8, stufen, 15, innenausbau),
                () -> verzeichnis, () -> jetzt, () -> ZONE);
        wappen.put(MIETER, Wappen.nurGrund("red"));
        hauswappen = new Hauswappen<>(buch::vertrag,
                wer -> Optional.ofNullable(wappen.get(wer)),
                (x, traeger) -> "bild " + x.grund(),
                new Hauswappen.Welt<>() {
                    @Override
                    public boolean geladen(Haus.Wappenort ort) {
                        return true;
                    }

                    @Override
                    public void setze(Haus.Wappenort ort, String bild) {
                        welt.add("setze " + ort.x() + " " + bild);
                    }

                    @Override
                    public void leere(Haus.Wappenort ort) {
                        welt.add("leere " + ort.x());
                    }

                    @Override
                    public Hauswappen.Platz platz(Haus.Wappenort ort) {
                        return platz;
                    }
                }, protokoll);
        // Der echte Weg: Rueckruf -> setzeSchildtext -> Hauswappen.zeige.
        wache = new Hausschildwache(w, () -> verzeichnis, (p, h) -> { }, buch::vertrag,
                id -> null, SPRACHE, protokoll);
        wache.gibWappen(hauswappen);
        buch.gibNachzug(wache::setzeSchildtext);
    }

    private void miete(UUID wer, String haus) {
        kasse.gutschreiben(wer, 2_000L, Buchungsgrund.TAGESBONUS);
        assertEquals(Hausbuch.Bescheid.GUT, buch.miete(wer, haus, 2_000L).bescheid());
    }

    private List<String> genommen() {
        List<String> l = List.copyOf(welt);
        welt.clear();
        return l;
    }

    // --- Rueckruf -------------------------------------------------------------------------

    @Test
    @DisplayName("31sj - Rueckruf ueber den echten Weg: zwei Haeuser des Traegers -> zwei"
            + " Setzen mit dem NEUEN Bild, je Haus einmal; ohne Vertrag nichts; ein Wurf"
            + " der Ablage klagt und wirft nicht")
    void rueckrufZweiHaeuser() {
        miete(MIETER, "anker");
        miete(MIETER, "kate");
        assertEquals(List.of("setze 6 bild red", "setze 22 bild red"), genommen());
        wappen.put(MIETER, Wappen.nurGrund("blue"));
        java.util.function.Consumer<UUID> rueckruf = Hausschildwache.wappenNeu(
                buch::vertraege, wache::setzeSchildtext, protokoll);
        rueckruf.accept(MIETER);
        assertEquals(List.of("setze 6 bild blue", "setze 22 bild blue"), genommen());
        rueckruf.accept(OHNE);
        assertEquals(List.of(), genommen(), "kein Vertrag: nichts");
        // Doppelte Zeile der Ablage: jedes Haus trotzdem einmal.
        Hausschildwache.wappenNeu(wer -> List.of(buch.vertrag("anker"), buch.vertrag("anker")),
                wache::setzeSchildtext, protokoll).accept(MIETER);
        assertEquals(List.of("setze 6 bild blue"), genommen(), "je Haus einmal");
        klagen.clear();
        Hausschildwache.wappenNeu(wer -> {
            throw new IllegalStateException("Ablage weg");
        }, wache::setzeSchildtext, protokoll).accept(MIETER);
        assertEquals(1, klagen.size(), klagen.toString());
        assertTrue(klagen.get(0).contains("IllegalStateException"), klagen.get(0));
    }

    // --- Setz- und Leerregel (Pruefer 17) -------------------------------------------------

    @Test
    @DisplayName("31sk - Platz: Setzen nur auf Luft oder das eigene Banner vor fester Stuetze;"
            + " Fassade/Truhe oder lose Stuetze: nichts, EINE Klage je Platz; Leeren nur das"
            + " eigene Banner")
    void setzUndLeerregel() {
        assertTrue(Hauswappen.darfSetzen(new Hauswappen.Platz(true, false, true)));
        assertTrue(Hauswappen.darfSetzen(new Hauswappen.Platz(false, true, true)));
        assertFalse(Hauswappen.darfSetzen(new Hauswappen.Platz(false, false, true)), "Fassade");
        assertFalse(Hauswappen.darfSetzen(new Hauswappen.Platz(true, false, false)), "Stuetze");
        assertTrue(Hauswappen.darfLeeren(new Hauswappen.Platz(false, true, true)));
        assertFalse(Hauswappen.darfLeeren(new Hauswappen.Platz(false, false, true)), "Truhe");
        assertFalse(Hauswappen.darfLeeren(new Hauswappen.Platz(true, false, true)), "Luft");
        // Ueber zeige: eine Truhe am Platz wird weder ueberschrieben noch geleert.
        platz = new Hauswappen.Platz(false, false, true);
        klagen.clear();
        miete(MIETER, "anker");
        wache.setzeSchildtext("anker");
        assertEquals(List.of(), genommen(), "fremder Block: kein Setzen");
        assertEquals(1, klagen.size(), "einmal geklagt: " + klagen);
        assertTrue(klagen.get(0).contains("fremder Block"), klagen.get(0));
        assertEquals(Hausbuch.Bescheid.GUT, buch.raeume("anker", "Probe").bescheid());
        assertEquals(List.of(), genommen(), "fremder Block: kein Leeren");
        // Lose Stuetze: auch Luft wird nicht gesetzt.
        platz = new Hauswappen.Platz(true, false, false);
        miete(MIETER, "kate");
        assertEquals(List.of(), genommen());
        assertTrue(klagen.get(klagen.size() - 1).contains("kein fester Block"), klagen.toString());
        // Frei geworden: gesetzt - und eine spaetere Stoerung klagt wieder.
        platz = new Hauswappen.Platz(true, false, true);
        wache.setzeSchildtext("kate");
        assertEquals(List.of("setze 22 bild red"), genommen());
    }

    // --- Hausfrage, Explosion, Kolben -----------------------------------------------------

    private Ausbauwache ausbauwache(Hausschutz schutz) {
        return new Ausbauwache(buch, ALTFURT, new Rueckbaujournal(),
                new de.freimarken.kern.SpeicherRueckbau(), Runnable::run,
                () -> jetzt, SPRACHE, Logger.getAnonymousLogger(), schutz);
    }

    private Block block(int x, int y, int z, Material art) {
        return (Block) Proxy.newProxyInstance(HausBahnBRueckrufTest.class.getClassLoader(),
                new Class<?>[] {Block.class}, (eigen, m, a) -> switch (m.getName()) {
                    case "getX" -> x;
                    case "getY" -> y;
                    case "getZ" -> z;
                    case "getType" -> art;
                    case "getWorld" -> w;
                    case "getLocation" -> new Location(w, x, y, z);
                    case "getRelative" -> {
                        if (a.length != 1) {
                            throw new UnsupportedOperationException("getRelative/" + a.length);
                        }
                        BlockFace f = (BlockFace) a[0];
                        yield block(x + f.getModX(), y + f.getModY(), z + f.getModZ(),
                                Material.STONE);
                    }
                    case "toString" -> "Block " + x + "," + y + "," + z;
                    case "hashCode" -> java.util.Objects.hash(x, y, z);
                    case "equals" -> eigen == a[0];
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    @Test
    @DisplayName("31sl - DIE Hausfrage: Wappenplatz und Stuetze sind Hausbloecke (auch aussen),"
            + " fuer Hausschutz UND Ausbauwache; Explosion behaelt sie, Kolben an der Stuetze"
            + " bricht ab; Nachbarn bleiben frei; Stuetze im Bauraum ist FEST")
    void hausfrage() {
        assertEquals(new Haus.Punkt(6, 61, 1), new Haus.Wappenort(6, 61, 2, 0).stuetze());
        assertEquals(new Haus.Punkt(7, 61, 2), new Haus.Wappenort(6, 61, 2, 90).stuetze());
        assertEquals(new Haus.Punkt(6, 61, 3), new Haus.Wappenort(6, 61, 2, 180).stuetze());
        assertEquals(new Haus.Punkt(5, 61, 2), new Haus.Wappenort(6, 61, 2, 270).stuetze());
        for (int blick : new int[] {0, 90, 180, 270}) {
            BlockFace hinten = BlockFace.valueOf(Hauswappen.seite(blick)).getOppositeFace();
            Haus.Punkt s = new Haus.Wappenort(6, 61, 2, blick).stuetze();
            assertEquals(new Haus.Punkt(6 + hinten.getModX(), 61, 2 + hinten.getModZ()), s,
                    "blick " + blick);
        }
        innenausbau = true;
        miete(MIETER, "kate");
        Hausschutz schutz = new Hausschutz(buch, ALTFURT, SPRACHE, Logger.getAnonymousLogger());
        schutz.gibAusbau(new Rueckbaujournal(), ort -> false);
        Ausbauwache aw = ausbauwache(schutz);
        assertEquals("turm", aw.hausAm(new Location(w, 47, 61, 42)), "Platz aussen");
        assertEquals("turm", aw.hausAm(new Location(w, 48, 61, 42)), "Stuetze aussen");
        assertEquals("anker", aw.hausAm(new Location(w, 6, 61, 2)), "Platz aussen");
        assertEquals(null, aw.hausAm(new Location(w, 49, 61, 42)), "dahinter");
        assertEquals(null, aw.hausAm(new Location(w, 47, 61, 43)), "daneben");
        assertTrue(schutz.zustaendig(new Location(w, 48, 61, 42)), "Hausschutz: Stuetze");
        assertFalse(schutz.zustaendig(new Location(w, 49, 61, 42)));
        var mira = new Spielerprobe("Mira", MIETER).spieler();
        assertEquals(Schutzwache.Ortsregel.Urteil.ERLAUBT,
                schutz.pruefe(mira, Tat.BAUEN, new Location(w, 23, 61, 23)), "Riegelzustand");
        assertEquals(Schutzwache.Ortsregel.Urteil.VERBOTEN,
                schutz.pruefe(mira, Tat.BAUEN, new Location(w, 22, 61, 21)), "Stuetze FEST");
        // Explosion: die Liste ohne Platz und Stuetze, der Nachbar faellt.
        List<Block> liste = new ArrayList<>(List.of(block(47, 61, 42, Material.WHITE_WALL_BANNER),
                block(48, 61, 42, Material.STONE), block(6, 61, 2, Material.WHITE_WALL_BANNER),
                block(49, 61, 42, Material.STONE)));
        org.bukkit.event.entity.EntityExplodeEvent knall =
                new org.bukkit.event.entity.EntityExplodeEvent(null, new Location(w, 48, 61, 42),
                        liste, 1.0f, org.bukkit.ExplosionResult.DESTROY);
        aw.wegSprengen(knall);
        assertEquals(List.of("Block 49,61,42"),
                knall.blockList().stream().map(Object::toString).toList());
        // Kolben: schiebt 49 nach Westen auf die Stuetze 48 - abgebrochen.
        org.bukkit.event.block.BlockPistonExtendEvent schub =
                new org.bukkit.event.block.BlockPistonExtendEvent(block(50, 61, 42,
                        Material.PISTON), List.of(block(49, 61, 42, Material.STONE)),
                        BlockFace.WEST);
        aw.wegKolbenSchieben(schub);
        assertTrue(schub.isCancelled(), "Kolben auf die Stuetze");
        org.bukkit.event.block.BlockPistonExtendEvent weg =
                new org.bukkit.event.block.BlockPistonExtendEvent(block(50, 61, 42,
                        Material.PISTON), List.of(block(51, 61, 42, Material.STONE)),
                        BlockFace.EAST);
        aw.wegKolbenSchieben(weg);
        assertFalse(weg.isCancelled(), "Gegenbeispiel: vom Turm weg");
    }

    // --- Kein Gegenstand ------------------------------------------------------------------

    @Test
    @DisplayName("31sm - Kein Drop am Wappenplatz: Team-Abbau (BlockBreak) und Abfallen"
            + " (BlockDestroy) lassen nichts fallen; Truhe am Platz und Banner daneben fallen"
            + " wie immer")
    void keinDrop() {
        org.bukkit.event.block.BlockBreakEvent abbau = new org.bukkit.event.block.BlockBreakEvent(
                block(47, 61, 42, Material.WHITE_WALL_BANNER), null);
        wache.wappenAbbau(abbau);
        assertFalse(abbau.isDropItems(), "Team-Abbau am Platz");
        org.bukkit.event.block.BlockBreakEvent truhe = new org.bukkit.event.block.BlockBreakEvent(
                block(47, 61, 42, Material.CHEST), null);
        wache.wappenAbbau(truhe);
        assertTrue(truhe.isDropItems(), "Truhe am Platz faellt wie immer");
        org.bukkit.event.block.BlockBreakEvent daneben =
                new org.bukkit.event.block.BlockBreakEvent(
                        block(47, 61, 43, Material.WHITE_WALL_BANNER), null);
        wache.wappenAbbau(daneben);
        assertTrue(daneben.isDropItems(), "Banner daneben");
        com.destroystokyo.paper.event.block.BlockDestroyEvent faellt =
                new com.destroystokyo.paper.event.block.BlockDestroyEvent(
                        block(6, 61, 2, Material.RED_WALL_BANNER), null, null, 0, true);
        wache.wappenFaellt(faellt);
        assertFalse(faellt.willDrop(), "Stuetze weg: nichts faellt");
        com.destroystokyo.paper.event.block.BlockDestroyEvent fern =
                new com.destroystokyo.paper.event.block.BlockDestroyEvent(
                        block(6, 61, 3, Material.RED_WALL_BANNER), null, null, 0, true);
        wache.wappenFaellt(fern);
        assertTrue(fern.willDrop(), "Gegenbeispiel");
    }

    // --- Verdrahtung ----------------------------------------------------------------------

    @Test
    @DisplayName("31sn - Quelltext: Wappenbuch ruft den Rueckruf genau nach EINGETRAGEN und"
            + " ZAHLUNG_UNGEWISS; das Plugin gibt ihn in richteHausmenueEin nach gibWappen und"
            + " vor setzeAlle; Ausbauwache und Hausschutz fragen Haus.hausblock")
    void verdrahtung() {
        String plugin = quelle("FreimarkenPlugin.java");
        int a = plugin.indexOf("private void richteHausmenueEin(");
        String rumpf = plugin.substring(a, plugin.indexOf("\n    }\n", a));
        String zeile = "rolle.gibRueckruf(Hausschildwache.wappenNeu(befehle.buch()::vertraege,"
                + "\n                    hausschildwache::setzeSchildtext, getLogger()));";
        int r = rumpf.indexOf(zeile);
        assertTrue(r > rumpf.indexOf("hausschildwache.gibWappen(")
                && r < rumpf.indexOf("hausschildwache.setzeAlle();"), rumpf);
        assertEquals(1, Quellen.zaehle(plugin, ".gibRueckruf("), "genau ein Rueckruf");
        String buchText = quelle("Wappenbuch.java");
        assertEquals(2, Quellen.zaehle(buchText, "rueckruf.accept(spieler);"));
        int ungewiss = buchText.indexOf("return new Entscheid(Bescheid.ZAHLUNG_UNGEWISS");
        assertEquals(ungewiss, buchText.indexOf("rueckruf.accept(spieler);\n", ungewiss - 60)
                + "rueckruf.accept(spieler);\n".length() + 16, "direkt vor UNGEWISS");
        int gut = buchText.indexOf("return new Entscheid(Bescheid.EINGETRAGEN");
        assertEquals(gut, buchText.indexOf("rueckruf.accept(spieler);\n", gut - 60)
                + "rueckruf.accept(spieler);\n".length() + 8, "direkt vor EINGETRAGEN");
        assertEquals(1, Quellen.zaehle(quelle("Ausbauwache.java"),
                "if (haus.hausblock(x, y, z)) {"));
        assertEquals(0, Quellen.zaehle(quelle("Ausbauwache.java"), "haus.tueren()"),
                "keine zweite Abschrift der Hausfrage");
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
