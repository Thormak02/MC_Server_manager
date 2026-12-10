package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Haushinweis;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausverzeichnis;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Rueckbaujournal;
import de.freimarken.kern.SpeicherHaushinweise;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Tat;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Haus-Reste live [09.12.2026, B13]: Teilabbau Schildkroetenei, Wappenmarke im Rueckbau,
 * Schildtext im Haus, Rueckbau fertig an Abwesende, Warnzeile, Drachenei.
 */
class HausBahnBLueckenTest {

    private static final String ALTFURT = "freimarken:altfurt";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final LocalDate TAG = LocalDate.of(2026, 12, 9);
    private static final UUID MIETER = Spielerprobe.kennungAus(61);
    private static final UUID GAST = Spielerprobe.kennungAus(62);
    private static final UUID FREMD = Spielerprobe.kennungAus(63);
    private static final UUID TEAM = Spielerprobe.kennungAus(64);

    private final SpeicherHausmiete ablage = new SpeicherHausmiete();
    private final SpeicherKasse kasse = new SpeicherKasse(0L);
    /** Das Tuerschild steht vor dem Haus bei 2/62/-2 - ausserhalb des Bauraums. */
    private final Hausverzeichnis verzeichnis = Hausverzeichnis.pruefe(List.of(
            new Haus("anker", "patrizier", "Am Anker", "altfurt",
                    List.of(new Haus.Punkt(2, 60, -1)),
                    List.of(new Quader(0, 60, 0, 5, 65, 5)), new Haus.Punkt(2, 62, -2),
                    null, 0)),
            List.of("patrizier"), List.of()).verzeichnis();
    private Hausbuch buch;
    private Hausschutz schutz;
    private Rueckbaujournal journal;
    private Ausbauwache wache;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
        Serverprobe.nenne(MIETER, "Mira");
        Serverprobe.nenne(GAST, "Gero");
        Serverprobe.nenne(FREMD, "Fritz");
        Serverprobe.nenne(TEAM, "Tia");
    }

    @BeforeEach
    void vorher() {
        Serverprobe.keineWeltenMehr();
        Map<String, Long> stufen = new LinkedHashMap<>();
        stufen.put("patrizier", 1_000L);
        buch = new Hausbuch(ablage, kasse, new Speicherzug(),
                () -> new Hauswerte(true, 3, 1, 1, 8, stufen, 15, true),
                () -> verzeichnis, () -> TAG.atTime(12, 0).atZone(ZONE).toInstant(),
                () -> ZONE);
        schutz = new Hausschutz(buch, ALTFURT, Sprachprobe.spracheAusDemJar(),
                Logger.getAnonymousLogger());
        journal = new Rueckbaujournal();
        // Jeder Ort traegt Inhalt (ein Schild ist ein TileState), nichts haengt lose.
        schutz.gibAusbau(journal, ort -> true, ort -> false);
        wache = new Ausbauwache(buch, ALTFURT, journal,
                new de.freimarken.kern.SpeicherRueckbau(), Runnable::run,
                () -> Instant.parse("2026-12-09T11:00:00Z"), Sprachprobe.spracheAusDemJar(),
                Logger.getAnonymousLogger(), schutz);
        assertTrue(ablage.lege(new Hausvertrag("anker", MIETER, 1_000L, 1_000L,
                TAG.plusDays(6), 0, false, "", Instant.parse("2026-12-09T09:00:00Z"), 0L)));
        assertEquals(Hausbuch.Bescheid.GUT, buch.ladeEin(MIETER, "anker", GAST).bescheid());
    }

    private static Location ort(int x, int y, int z) {
        return new Location(Serverprobe.welt(ALTFURT), x, y, z);
    }

    /** Ein Block mit Art und BlockData-Text; Zustand ohne Inventar. */
    private static Block block(Location wo, Material art, String daten) {
        org.bukkit.block.data.BlockData bd = (org.bukkit.block.data.BlockData)
                Proxy.newProxyInstance(HausBahnBLueckenTest.class.getClassLoader(),
                        new Class<?>[] {org.bukkit.block.data.BlockData.class},
                        (eigen, m, a) -> switch (m.getName()) {
                            case "getAsString" -> daten;
                            case "getMaterial" -> art;
                            case "toString" -> daten;
                            case "hashCode" -> 3;
                            case "equals" -> eigen == a[0];
                            default -> throw new UnsupportedOperationException(m.getName());
                        });
        return (Block) Proxy.newProxyInstance(HausBahnBLueckenTest.class.getClassLoader(),
                new Class<?>[] {Block.class}, (eigen, m, a) -> switch (m.getName()) {
                    case "getLocation" -> wo;
                    case "getType" -> art;
                    case "getBlockData" -> bd;
                    case "getState" -> null;
                    case "getWorld" -> wo.getWorld();
                    case "toString" -> "Block " + wo;
                    case "hashCode" -> 5;
                    case "equals" -> eigen == a[0];
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    private static String quelle(String name) {
        for (Path datei : Quellen.alleDateien()) {
            if (datei.getFileName().toString().equals(name)) {
                return Quellen.text(datei);
            }
        }
        throw new AssertionError(name + " nicht gefunden");
    }

    private static int zaehle(String text, String stueck) {
        int n = 0;
        for (int i = text.indexOf(stueck); i >= 0; i = text.indexOf(stueck, i + 1)) {
            n++;
        }
        return n;
    }

    // --- Pruefer 12 Befund 0: Teilabbau ------------------------------------------------

    private BlockBreakEvent abbau(Spielerprobe wer, Location wo, String daten) {
        BlockBreakEvent e = new BlockBreakEvent(block(wo, Material.TURTLE_EGG, daten),
                wer.spieler());
        wache.vorDemAbbau(e);
        return e;
    }

    @Test
    @DisplayName("31re - Teilabbau: ungemerktes Schildkroetenei mit eggs>1 nein (Wegsatz),"
            + " eggs=1 ja ohne Drops, gemerkt ja; die Regel rein in beiden Richtungen")
    void teilabbauSchildkroetenei() {
        assertTrue(Ausbauwache.teilabbauImUrsprung(false, "minecraft:turtle_egg[eggs=4,hatch=0]"));
        assertTrue(Ausbauwache.teilabbauImUrsprung(false, "minecraft:turtle_egg[hatch=0,eggs=2]"));
        assertFalse(Ausbauwache.teilabbauImUrsprung(false, "minecraft:turtle_egg[eggs=1,hatch=0]"));
        assertFalse(Ausbauwache.teilabbauImUrsprung(true, "minecraft:turtle_egg[eggs=4,hatch=0]"),
                "gemerkt ist Mieterbau");
        assertFalse(Ausbauwache.teilabbauImUrsprung(false, "minecraft:candle[candles=4,lit=false"
                + ",waterlogged=false]"), "Kerzen fallen ganz");
        assertFalse(Ausbauwache.teilabbauImUrsprung(false, "minecraft:stone"));
        assertTrue(Ausbauwache.teilabbauImUrsprung(false, "minecraft:turtle_egg"),
                "ohne lesbare Zahl im Zweifel nein");
        Spielerprobe mira = new Spielerprobe("Mira", MIETER);
        Location wo = ort(1, 61, 1);
        BlockBreakEvent vier = abbau(mira, wo, "minecraft:turtle_egg[eggs=4,hatch=0]");
        assertTrue(vier.isCancelled(), "vier Eier des Hauses");
        assertEquals(1, mira.handbalkenBild().size(), mira.handbalkenBild().toString());
        BlockBreakEvent eins = abbau(mira, wo, "minecraft:turtle_egg[eggs=1,hatch=0]");
        assertFalse(eins.isCancelled(), "das letzte Ei geht ganz");
        assertFalse(eins.isDropItems(), "erster Abbau eines Ursprungs: nichts faellt");
        assertTrue(journal.merke("anker", MIETER, new Haus.Punkt(1, 61, 1), "minecraft:air"));
        BlockBreakEvent gemerkt = abbau(mira, wo, "minecraft:turtle_egg[eggs=4,hatch=0]");
        assertFalse(gemerkt.isCancelled(), "seine eigenen Eier");
    }

    // --- Block 1 a: Wappenmarke im Rueckbau --------------------------------------------

    @Test
    @DisplayName("31rf - Rueckbau.uebernimmTeile: markeVomBlock genau einmal, im Banner-Zweig"
            + " nach setPatterns")
    void wappenmarkeImRueckbau() {
        String rueckbau = quelle("Rueckbau.java");
        String zeile = "Wappenbanner.markeVomBlock(zustand, stapel.getType().getKey().getKey(),"
                + " meta);";
        assertEquals(1, zaehle(rueckbau, zeile), "genau ein Aufruf");
        assertEquals(1, zaehle(rueckbau, "markeVomBlock("), "kein zweiter Weg");
        int zweig = rueckbau.indexOf("if (zustand instanceof Banner banner");
        int muster = rueckbau.indexOf("bild.setPatterns(banner.getPatterns());", zweig);
        int kopf = rueckbau.indexOf("if (zustand instanceof Skull", zweig);
        int marke = rueckbau.indexOf(zeile);
        assertTrue(zweig > 0 && muster > zweig && marke > muster && marke < kopf,
                "im Banner-Zweig nach dem Muster");
    }

    // --- Block 1 b: Schildtext im Haus -------------------------------------------------

    // Der Konstruktor mit der Seite - der ohne ist zum Entfernen markiert [B26].
    private boolean schreibt(Spielerprobe wer, Location wo) {
        SignChangeEvent e = new SignChangeEvent(block(wo, Material.OAK_SIGN,
                "minecraft:oak_sign[rotation=0,waterlogged=false]"), wer.spieler(),
                new ArrayList<>(List.of(Component.text("a"), Component.empty(),
                        Component.empty(), Component.empty())), Side.FRONT);
        wache.wegSchildText(e);
        return !e.isCancelled();
    }

    @Test
    @DisplayName("31rg - Schildtext im Haus: Fremder und Gast nein, Mieter am eigenen Schild"
            + " ja, am Hausschild nein, Tuerschild fuer jeden nein, draussen ja")
    void schildtextImHaus() {
        Spielerprobe mira = new Spielerprobe("Mira", MIETER);
        Spielerprobe gero = new Spielerprobe("Gero", GAST);
        Spielerprobe fritz = new Spielerprobe("Fritz", FREMD);
        // [B15] Die Welt STARK halten wie in 31rl: Location merkt sie nur schwach.
        org.bukkit.World welt = Serverprobe.welt(ALTFURT);
        Location eigen = new Location(welt, 1, 61, 1);
        Location hausschild = new Location(welt, 3, 61, 3);
        assertTrue(journal.merke("anker", MIETER, new Haus.Punkt(1, 61, 1), "minecraft:air"));
        assertFalse(schreibt(fritz, eigen), "Fremder");
        assertEquals(1, fritz.handbalkenBild().size(), fritz.handbalkenBild().toString());
        assertFalse(schreibt(gero, eigen), "Gast");
        assertTrue(schreibt(mira, eigen), "Mieter an seinem Schild");
        assertFalse(schreibt(mira, hausschild), "Schild der Ausstattung ist fest");
        assertFalse(schreibt(mira, new Location(welt, 2, 62, -2)), "Tuerschild - auch der Mieter");
        assertFalse(schreibt(fritz, new Location(welt, 2, 62, -2)),
                "Tuerschild - auch ein Fremder");
        assertTrue(schreibt(fritz, new Location(welt, 40, 61, 40)), "draussen nichts");
        java.lang.ref.Reference.reachabilityFence(welt);
        assertTrue(Ausbauwache.schildAbweisen(true, false,
                Schutzwache.Ortsregel.Urteil.NICHT_ZUSTAENDIG));
        assertFalse(Ausbauwache.schildAbweisen(false, false,
                Schutzwache.Ortsregel.Urteil.ERLAUBT));
    }

    @Test
    @DisplayName("31rl - Schildtext im Haus [B14, Pruefer 13 Befund 0]: das Team"
            + " (bauen.ueberall) schreibt im Haus wie beim Bauen, am Tuerschild nein; ohne"
            + " das Recht dieselbe Person nein")
    void schildtextTeam() {
        Spielerprobe tia = new Spielerprobe("Tia", TEAM, Schutzwache.UEBERALL);
        Spielerprobe ohne = new Spielerprobe("Tia", TEAM);
        // Die Welt STARK halten: Location merkt sie nur schwach - im vollen Lauf raeumte der
        // Sammler sie zwischen zwei Schreibversuchen weg ("World unloaded").
        org.bukkit.World welt = Serverprobe.welt(ALTFURT);
        Location eigen = new Location(welt, 1, 61, 1);
        Location hausschild = new Location(welt, 3, 61, 3);
        assertTrue(journal.merke("anker", MIETER, new Haus.Punkt(1, 61, 1), "minecraft:air"));
        assertTrue(schreibt(tia, hausschild), "Team am Schild der Ausstattung");
        assertTrue(schreibt(tia, eigen), "Team am Schild des Mieters");
        assertEquals(0, tia.handbalkenBild().size(), tia.handbalkenBild().toString());
        assertFalse(schreibt(tia, new Location(welt, 2, 62, -2)), "Tuerschild - auch das Team");
        assertFalse(schreibt(ohne, hausschild), "ohne Recht wie ein Fremder");
        java.lang.ref.Reference.reachabilityFence(welt);
        assertTrue(Ausbauwache.schildAbweisen(true, true,
                Schutzwache.Ortsregel.Urteil.ERLAUBT), "Tuerschild vor dem Teamrecht");
        assertFalse(Ausbauwache.schildAbweisen(false, true,
                Schutzwache.Ortsregel.Urteil.VERBOTEN), "Teamrecht vor der Hausfrage");
    }

    // --- Block 1 c/d: Rueckbau fertig an Abwesende, Warnzeile --------------------------

    private final List<String> gesendet = new ArrayList<>();

    private Player anna() {
        return (Player) Proxy.newProxyInstance(HausBahnBLueckenTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (selbst, m, a) -> switch (m.getName()) {
                    case "isOnline" -> true;
                    case "getUniqueId" -> MIETER;
                    case "getName" -> "Mira";
                    case "sendMessage" -> {
                        if (a != null && a.length == 1 && a[0] instanceof Component c) {
                            gesendet.add(Sprachprobe.bild(c));
                        }
                        yield null;
                    }
                    case "equals" -> selbst == a[0];
                    case "hashCode" -> System.identityHashCode(selbst);
                    case "toString" -> "Mira";
                    default -> m.getReturnType() == boolean.class ? Boolean.FALSE : null;
                });
    }

    private HausBefehle befehle() {
        return new HausBefehle(buch, Sprachprobe.spracheAusDemJar(),
                Logger.getAnonymousLogger(), name -> null, id -> null, id -> null);
    }

    @Test
    @DisplayName("31rh - Rueckbau fertig: offline liegt der Hinweis, der Beitritt sendet ihn"
            + " EINMAL mit Anzeigename; online die Zeile jetzt, Hinweis gelesen, Beitritt"
            + " nichts")
    void rueckbauFertigAnAbwesende() {
        SpeicherHaushinweise hinweise = new SpeicherHaushinweise();
        buch.gibHinweise(hinweise);
        HausBefehle befehle = befehle();
        befehle.rueckbauFertig(MIETER, "anker", null);
        assertEquals(1, hinweise.ungelesen(MIETER).size());
        assertEquals(Haushinweis.Art.RUECKBAU, hinweise.ungelesen(MIETER).get(0).art());
        Player mira = anna();
        befehle.liefereHinweise(mira);
        assertEquals(1, gesendet.size(), gesendet.toString());
        // Beim Beitritt ohne Ort [B14]: den nennt die Kaemmerer-Zeile der Mietwache (31rp).
        assertTrue(gesendet.get(0).contains("wurde Haus Am Anker zurueckgebaut."),
                gesendet.get(0));
        assertFalse(gesendet.get(0).contains("Kaemmerer"), gesendet.get(0));
        befehle.liefereHinweise(mira);
        assertEquals(1, gesendet.size(), "zweiter Beitritt: nichts");
        // Online: die Zeile jetzt, der Hinweis gelesen.
        gesendet.clear();
        befehle.rueckbauFertig(MIETER, "anker", mira);
        assertEquals(1, gesendet.size(), gesendet.toString());
        assertTrue(gesendet.get(0).contains("Am Anker"), gesendet.get(0));
        assertEquals(0, hinweise.ungelesen(MIETER).size(), "gelesen vermerkt");
        befehle.liefereHinweise(mira);
        assertEquals(1, gesendet.size(), "kein Doppel beim Beitritt");
    }

    @Test
    @DisplayName("31ri - Faden: der Rueckruf laeuft im Rueckbau-Takt (runTaskTimer), nie im"
            + " Schreiber; das Plugin ruft rueckbauFertig und steckt die Warnung ein")
    void fadenTafel() {
        String rueckbau = quelle("Rueckbau.java");
        assertEquals(1, zaehle(rueckbau, "fertig.accept("));
        int ruf = rueckbau.indexOf("fertig.accept(mieter, haus);");
        int schreiber = rueckbau.lastIndexOf("schreiber.execute(", ruf);
        assertTrue(ruf > 0 && rueckbau.indexOf(";", schreiber) < ruf,
                "fertig.accept steht nicht im Schreiber");
        String plugin = quelle("FreimarkenPlugin.java");
        assertEquals(1, zaehle(plugin, "befehle.rueckbauFertig(mieter, haus,"
                + " getServer().getPlayer(mieter));"));
        assertTrue(plugin.contains("ausbauTakt = getServer().getScheduler().runTaskTimer(this,"));
        assertFalse(plugin.contains("runTaskTimerAsynchronously(this,\n"
                + "                () -> rueckbau.schlag"));
        assertEquals(1, zaehle(plugin, "hausbuch.gibWarnung(getLogger()::warning);"));
    }

    @Test
    @DisplayName("31rj - merkeHinweis: ein Wurf der Ablage geht als Warnzeile hinaus, nicht"
            + " als Wurf")
    void hinweisWurfWarnt() {
        List<String> warnungen = new ArrayList<>();
        buch.gibWarnung(warnungen::add);
        buch.gibHinweise(new de.freimarken.kern.Haushinweisablage() {
            @Override
            public void lege(UUID spieler, String haus, Haushinweis.Art art, Instant am) {
                throw new IllegalStateException("Ablage weg");
            }

            @Override
            public List<Haushinweis> ungelesen(UUID spieler) {
                return List.of();
            }

            @Override
            public int vermerkeGelesen(UUID spieler, List<Long> ids) {
                return 0;
            }
        });
        buch.merkeRueckbau(MIETER, "anker");
        assertEquals(1, warnungen.size(), warnungen.toString());
        assertTrue(warnungen.get(0).contains("'rueckbau'"), warnungen.get(0));
        assertTrue(warnungen.get(0).contains("IllegalStateException"), warnungen.get(0));
        assertTrue(warnungen.get(0).contains("anker"), warnungen.get(0));
    }

    // --- Block 1 e: Drachenei ----------------------------------------------------------

    @Test
    @DisplayName("31rk - Drachenei im Haus: Fremder ueber die Klickfrage nein (BAUEN, Hausschutz"
            + " verboten), der Mieter beim Linksklick nein (springt am Journal vorbei)")
    void dracheneiImHaus() {
        Location wo = ort(2, 61, 2);
        Block ei = block(wo, Material.DRAGON_EGG, "minecraft:dragon_egg");
        assertEquals(Tat.BAUEN, Schutzwache.tatAn(ei), "die bestehende Klickfrage");
        assertEquals(Schutzwache.Ortsregel.Urteil.VERBOTEN, schutz.pruefe(
                new Spielerprobe("Fritz", FREMD).spieler(), Tat.BAUEN, wo), "Fremder");
        assertEquals(Schutzwache.Ortsregel.Urteil.VERBOTEN, schutz.pruefe(
                new Spielerprobe("Gero", GAST).spieler(), Tat.BAUEN, wo), "Gast");
        Spielerprobe mira = new Spielerprobe("Mira", MIETER);
        PlayerInteractEvent links = new PlayerInteractEvent(mira.spieler(),
                Action.LEFT_CLICK_BLOCK, null, ei, null, EquipmentSlot.HAND);
        wache.wegKlicken(links);
        assertEquals(Event.Result.DENY, links.useInteractedBlock(),
                "der Mieter versetzt das Ei nicht");
        assertTrue(Ausbauwache.springtWeg("DRAGON_EGG"));
        assertFalse(Ausbauwache.springtWeg("NOTE_BLOCK"), "Notenblock: Linksklick ist Abbau");
    }
}
