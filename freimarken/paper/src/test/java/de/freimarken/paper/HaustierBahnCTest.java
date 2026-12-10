package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Mitgliedswerte;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das Haustier [09.12.2026, C15]: Erscheinen und Verschwinden nur ueber die Begleiterwache,
 * dieselbe Marke wie das Pferd, eigene Art-Kennung - alle Riegel greifen, der Tod beruehrt
 * keinen Pferdestand.
 */
@DisplayName("C15: das Haustier")
class HaustierBahnCTest {

    private static final UUID ANNA = UUID.randomUUID();
    private static final UUID BERT = UUID.randomUUID();
    private static final org.bukkit.World ALTFURT = Serverprobe.welt("freimarken:altfurt");

    private final Begleiterwache wache = new Begleiterwache(
            () -> Instant.parse("2026-12-09T12:00:00Z"), () -> 120, Logger.getLogger("probe"));

    /** Ein Tier - zaehlt remove, merkt jede Ausstattung. */
    static final class Tier {
        final Map<String, Object> gesetzt = new HashMap<>();
        final Map<Object, Object> daten = new HashMap<>();
        int entfernt;
        final Entity wesen;

        Tier() {
            UUID kennung = UUID.randomUUID();
            PersistentDataContainer pdc = (PersistentDataContainer) Proxy.newProxyInstance(
                    HaustierBahnCTest.class.getClassLoader(),
                    new Class<?>[] {PersistentDataContainer.class},
                    (eigen, m, a) -> switch (m.getName()) {
                        case "has" -> daten.containsKey(a[0]);
                        case "get" -> daten.get(a[0]);
                        case "set" -> {
                            daten.put(a[0], a[2]);
                            yield null;
                        }
                        case "hashCode" -> 7;
                        case "equals" -> eigen == a[0];
                        default -> throw new UnsupportedOperationException("PDC." + m.getName());
                    });
            wesen = (Entity) Proxy.newProxyInstance(HaustierBahnCTest.class.getClassLoader(),
                    new Class<?>[] {org.bukkit.entity.Pig.class},
                    (eigen, m, a) -> switch (m.getName()) {
                        case "getUniqueId" -> kennung;
                        case "getPersistentDataContainer" -> pdc;
                        case "getType" -> EntityType.PIG;
                        case "isValid" -> entfernt == 0;
                        case "remove" -> {
                            entfernt++;
                            yield null;
                        }
                        case "setPersistent", "setInvulnerable", "setAgeLock", "setBreed",
                             "setCanPickupItems" -> {
                            gesetzt.put(m.getName(), a[0]);
                            yield null;
                        }
                        case "setBaby" -> {
                            gesetzt.put("setBaby", true);
                            yield null;
                        }
                        case "hashCode" -> kennung.hashCode();
                        case "equals" -> eigen == a[0];
                        case "toString" -> "Tier";
                        default -> throw new UnsupportedOperationException("Pig." + m.getName());
                    });
        }
    }

    private static Player spieler(UUID kennung) {
        return (Player) Proxy.newProxyInstance(HaustierBahnCTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (eigen, m, a) -> switch (m.getName()) {
                    case "getUniqueId" -> kennung;
                    case "getName" -> "Spieler";
                    // [C17] Die Lage: sichtbar in Altfurt - das Tier darf erscheinen.
                    case "getWorld" -> ALTFURT;
                    case "getGameMode" -> org.bukkit.GameMode.SURVIVAL;
                    case "isInvisible" -> false;
                    case "getMetadata" -> List.of();
                    case "hashCode" -> kennung.hashCode();
                    case "equals" -> eigen == a[0];
                    default -> throw new UnsupportedOperationException("Player." + m.getName());
                });
    }

    /** Was angelegt ist, wer da ist, was erschien und was spaeter laufen soll. */
    private final Map<UUID, String> angelegt = new HashMap<>();
    private final Map<UUID, Player> da = new HashMap<>();
    private final List<Tier> erschienen = new ArrayList<>();
    private final List<String> gerufeneArten = new ArrayList<>();
    private final List<Runnable> spaeter = new ArrayList<>();

    private void schliesseAn() {
        wache.gibHaustier(new Begleiterwache.Tieranschluss(
                wer -> Optional.ofNullable(angelegt.get(wer)), da::get,
                (wer, tier, ausstattung) -> {
                    gerufeneArten.add(tier);
                    Tier neu = new Tier();
                    ausstattung.accept(neu.wesen);
                    erschienen.add(neu);
                    return neu.wesen;
                }, spaeter::add, () -> 16));
        rufeAn(wache);
        da.put(ANNA, spieler(ANNA));
    }

    /**
     * Die Rufwelten [C17] - das Tier fragt dieselben wie das Pferd: in der Datei der NAME
     * altfurt, an der Welt der Schluessel. Ohne Rufanschluss erscheint es nirgends.
     */
    static void rufeAn(Begleiterwache wache) {
        wache.gibRuf(new Begleiterwache.Rufanschluss(wer -> Optional.empty(),
                () -> de.freimarken.kern.Pferdewerte.VORGABE,
                () -> new Begleiterwache.Rufwerte(50L, 120L, List.of("altfurt")),
                n -> "freimarken:" + n, wer -> false, new de.freimarken.kern.SpeicherKasse(0L),
                new de.freimarken.kern.Speicherzug(), (s, ausstattung) -> null));
    }

    private void zu(org.bukkit.event.Event e) {
        LeihrennenTest.zustellen(e, wache);
    }

    private Tier ferkel() {
        angelegt.put(ANNA, "pig");
        wache.zeichneTier(ANNA);
        return erschienen.get(erschienen.size() - 1);
    }

    @Test
    @DisplayName("31qu-23 Anlegen ruft das Tier: Jungtier, AgeLock, keine Zucht, unverwundbar,"
            + " nicht persistent, Marke mit Art-Kennung; gleiche Art bleibt stehen")
    void anlegenRuft() {
        schliesseAn();
        Tier t = ferkel();
        assertEquals(List.of("pig"), gerufeneArten);
        assertEquals(Map.of("setPersistent", false, "setInvulnerable", true, "setBaby", true,
                "setAgeLock", true, "setBreed", false, "setCanPickupItems", false), t.gesetzt);
        String marke = (String) t.daten.get(Begleiterwache.MARKE);
        assertTrue(marke.startsWith(ANNA + ":" + Begleiterwache.TIERKENNUNG), marke);
        assertTrue(Begleiterwache.istTier(t.wesen));
        assertTrue(wache.istAktiv(t.wesen));
        assertEquals(Optional.of(t.wesen), wache.tierVon(ANNA));
        assertEquals(0, wache.anzahlAktiv(), "das Pferd bleibt unberuehrt");
        wache.zeichneTier(ANNA);
        assertEquals(1, erschienen.size(), "dieselbe Art erscheint nicht zweimal");
        angelegt.put(ANNA, "rabbit");
        wache.zeichneTier(ANNA);
        assertEquals(List.of("pig", "rabbit"), gerufeneArten, "andere Art: neu");
        assertEquals(1, t.entfernt, "das alte ging heim");
    }

    @Test
    @DisplayName("31qu-24 Ablegen, Weltwechsel, Gehen, Tod des Besitzers -> weg; Weltwechsel"
            + " und Wiederbeleben rufen spaeter neu")
    @SuppressWarnings({"deprecation", "removal"})
    void wegeHeim() {
        schliesseAn();
        Tier a = ferkel();
        angelegt.remove(ANNA);
        wache.zeichneTier(ANNA);
        assertEquals(1, a.entfernt, "Ablegen");
        assertTrue(wache.tierVon(ANNA).isEmpty());

        Tier b = ferkel();
        zu(new org.bukkit.event.player.PlayerChangedWorldEvent(spieler(ANNA), null));
        assertEquals(1, b.entfernt, "Weltwechsel");
        assertEquals(1, spaeter.size(), "in der neuen Welt neu - einen Takt spaeter");
        spaeter.remove(0).run();
        Tier c = erschienen.get(erschienen.size() - 1);
        assertTrue(c != b && wache.istAktiv(c.wesen), "neu gerufen");

        zu(new org.bukkit.event.player.PlayerQuitEvent(spieler(ANNA), Component.empty()));
        assertEquals(1, c.entfernt, "Gehen");

        Tier d = ferkel();
        zu(new org.bukkit.event.entity.PlayerDeathEvent(spieler(ANNA), null,
                new ArrayList<>(), 0, Component.empty(), false));
        assertEquals(1, d.entfernt, "Tod des Besitzers");
        zu(new org.bukkit.event.player.PlayerRespawnEvent(spieler(ANNA), null, false));
        assertEquals(1, spaeter.size(), "nach dem Wiederbeleben neu");

        // Abwesend heisst weg, auch wenn angelegt.
        Tier e = ferkel();
        da.remove(ANNA);
        wache.zeichneTier(ANNA);
        assertEquals(1, e.entfernt);
    }

    @Test
    @DisplayName("31qu-25 Riegel am Tier: Fuettern/Klick, Leine, Liebe, Zucht, Aufsitzen und"
            + " Fallenlassen abgewiesen")
    void riegelGreifen() {
        schliesseAn();
        Tier t = ferkel();
        Player bert = spieler(BERT);
        var klick = new org.bukkit.event.player.PlayerInteractEntityEvent(bert, t.wesen);
        var leine = new org.bukkit.event.entity.PlayerLeashEntityEvent(t.wesen, bert, bert,
                org.bukkit.inventory.EquipmentSlot.HAND);
        var liebe = new org.bukkit.event.entity.EntityEnterLoveModeEvent(
                (org.bukkit.entity.Animals) t.wesen, bert, 600);
        var zucht = new org.bukkit.event.entity.EntityBreedEvent(
                (org.bukkit.entity.LivingEntity) new Tier().wesen,
                (org.bukkit.entity.LivingEntity) t.wesen,
                (org.bukkit.entity.LivingEntity) new Tier().wesen, bert, null, 1);
        var aufsitzen = new org.bukkit.event.entity.EntityMountEvent(spieler(ANNA), t.wesen);
        org.bukkit.entity.Item ei = (org.bukkit.entity.Item) Proxy.newProxyInstance(
                HaustierBahnCTest.class.getClassLoader(),
                new Class<?>[] {org.bukkit.entity.Item.class}, (eigen, m, a) -> null);
        var fallen = new org.bukkit.event.entity.EntityDropItemEvent(t.wesen, ei);
        for (var e : List.of(klick, leine, liebe, zucht, aufsitzen, fallen)) {
            zu(e);
        }
        assertTrue(klick.isCancelled(), "Fuettern");
        assertTrue(leine.isCancelled(), "Leine");
        assertTrue(liebe.isCancelled(), "Liebe");
        assertTrue(zucht.isCancelled(), "Zucht");
        assertTrue(aufsitzen.isCancelled(), "Aufsitzen - auch der Besitzer nicht");
        assertTrue(fallen.isCancelled(), "nichts fallen lassen");
    }

    @Test
    @DisplayName("31qu-26 Tod des Tiers: keine Beute, keine Erfahrung, nur heim - kein Stand"
            + " verletzt, keine Abklingzeit, das Pferd bleibt")
    void todOhneStand() {
        schliesseAn();
        int[] verletzt = {0};
        wache.gibVerletzung(wer -> verletzt[0]++);
        String pferdmarke = Begleiterwache.marke(ANNA, wache.neueGeneration());
        BegleiterBahnCTest.Pferd pferd = new BegleiterBahnCTest.Pferd(pferdmarke);
        wache.trageEin(ANNA, pferd.wesen, pferdmarke);
        Tier t = ferkel();
        assertEquals(1, wache.anzahlAktiv(), "Pferd und Tier nebeneinander");
        List<ItemStack> beute = new ArrayList<>(List.of(
                new Wesenprobe.Probestapel(Material.PORKCHOP, 1)));
        var tod = new org.bukkit.event.entity.EntityDeathEvent(
                (org.bukkit.entity.LivingEntity) t.wesen, null, beute, 3);
        zu(tod);
        assertEquals(List.of(), tod.getDrops());
        assertEquals(0, tod.getDroppedExp());
        assertEquals(1, t.entfernt);
        assertTrue(wache.tierVon(ANNA).isEmpty());
        assertEquals(0, verletzt[0], "kein Pferdestand beruehrt");
        assertTrue(wache.wartezeit(ANNA).isEmpty(), "keine Abklingzeit");
        assertEquals(1, wache.anzahlAktiv(), "das Pferd bleibt");
        assertEquals(0, pferd.entfernt);
    }

    @Test
    @DisplayName("31qu-27 Unbekanntes Tier: Klage beim Posten (Katze, Wolf, Papagei), nichts"
            + " erscheint; die fuenf erlaubten gehen durch den Riegel")
    void unbekanntesTier() {
        for (String tier : List.of("cat", "wolf", "parrot", "creeper")) {
            assertThrows(IllegalArgumentException.class,
                    () -> new Kosmetikposten.Haustierart(tier), tier);
        }
        for (String tier : Kosmetikposten.HAUSTIERE) {
            assertNull(Kosmetikliste.imSpielUnbrauchbar(new Kosmetikposten.Haustierart(tier)),
                    tier);
            assertTrue(Haustier.typ(tier).isPresent(), tier);
        }
        assertEquals(List.of("tier"),
                Kosmetikliste.erlaubteSchluessel(Kosmetikart.HAUSTIER).subList(6, 7));
        schliesseAn();
        angelegt.put(ANNA, "cat");
        wache.zeichneTier(ANNA);
        assertTrue(erschienen.isEmpty(), "ein unbekanntes Tier erscheint nicht");
    }

    @Test
    @DisplayName("31qu-28 Stifter-Leihe zeigt das Ferkel; Ablauf -> ruht; Besitz geht vor")
    void stifterLeihe() {
        Optional<Mitgliedswerte.Stufe> stifter = Mitgliedswerte.VORGABE.stufen().stream()
                .filter(s -> s.name().equals("stifter")).findFirst();
        assertTrue(stifter.isPresent());
        assertEquals(Optional.of("pig"), Haustier.aus(Map.of(), Kosmetikwerte.VORGABE,
                stifter));
        assertEquals(Optional.empty(), Haustier.aus(Map.of(), Kosmetikwerte.VORGABE,
                Optional.empty()), "nach dem Ablauf ruht die Leihe");
        assertEquals(Optional.of("rabbit"), Haustier.aus(Map.of(Kosmetikart.HAUSTIER,
                "haustier-hase"), Kosmetikwerte.VORGABE, stifter), "Besitz vor Leihe");
        assertEquals(Optional.of("rabbit"), Haustier.aus(Map.of(Kosmetikart.HAUSTIER,
                "haustier-hase"), Kosmetikwerte.VORGABE, Optional.empty()));
    }

    @Test
    @DisplayName("31qu-29 Tafel: Erscheinen nur ueber die Begleiterwache - ein spawn in"
            + " Haustier, ein Anschluss im Plugin, der Neuzeichenweg ruft zeichneTier")
    void tafel() throws Exception {
        String haustier = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/Haustier.java"));
        String wache = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/Begleiterwache.java"));
        String plugin = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        assertEquals(1, zaehle(haustier, ".spawn("));
        assertTrue(haustier.indexOf(".spawn(") > haustier.indexOf("static Entity erscheineNeben("));
        assertEquals(1, zaehle(plugin, "Haustier::erscheineNeben"));
        assertEquals(0, zaehle(plugin, "Haustier.erscheineNeben("));
        // Im Plugin genau ein Weg: nach schmuecke (Anlegen/Ablegen/Beitritt) zeichneTier.
        assertEquals(1, zaehle(plugin, "wache.zeichneTier(wer);"));
        int schmuck = plugin.indexOf("wache.schmuecke(wer);");
        assertTrue(schmuck > 0 && plugin.indexOf("wache.zeichneTier(wer);") > schmuck);
        // In der Wache: das Tier erscheint nur in rufeTier, und rufeTier nur aus zeichneTier.
        int rufeTier = wache.indexOf("private void rufeTier(");
        int erscheine = wache.indexOf("a.erscheinen().erscheine(spieler, tier,");
        assertTrue(rufeTier > 0 && erscheine > rufeTier);
        assertEquals(2, zaehle(wache, "rufeTier("), "Definition und EIN Aufruf");
        assertEquals(1, zaehle(plugin, "runTaskTimer(this, tierwache::tierTakt"),
                "der Takt laeuft");
        // [C17] Jede Erscheinen-Stelle fragt die Lage: in zeichneTier VOR dem einen rufeTier,
        // im Takt vor dem Folgen und vor der Rueckkehr (die nur ueber zeichneTier laeuft).
        int zeichne = wache.indexOf("void zeichneTier(UUID wer) {");
        int zeichneEnde = wache.indexOf("private void rufeTier(", zeichne);
        String zeichneRumpf = wache.substring(zeichne, zeichneEnde);
        int darf = zeichneRumpf.indexOf("if (!tierDarf(spieler)) {");
        assertTrue(darf > 0 && darf < zeichneRumpf.indexOf("rufeTier(spieler, tier.get());"),
                "zeichneTier fragt tierDarf vor rufeTier");
        int takt = wache.indexOf("void tierTakt() {");
        String taktRumpf = wache.substring(takt, wache.indexOf("static String marke(", takt));
        assertEquals(2, zaehle(taktRumpf, "tierDarf(spieler)"), "Folgen und Rueckkehr");
        assertEquals(1, zaehle(taktRumpf, "zeichneTier(wer);"), "Rueckkehr nur ueber zeichneTier");
        // EINE Umrechnung Name -> Schluessel fuer Pferd und Tier, keine zweite.
        assertEquals(1, zaehle(wache, ".weltschluessel()"));
        assertEquals(2, zaehle(wache, "rufschluessel()") - 1, "rufe und tierDarf");
        assertEquals(1, zaehle(wache, "Effekthand.lage(spieler).erlaubtIn(rufschluessel())"));
    }

    private static int zaehle(String text, String muster) {
        int n = 0;
        for (int i = text.indexOf(muster); i >= 0; i = text.indexOf(muster, i + 1)) {
            n++;
        }
        return n;
    }
}
