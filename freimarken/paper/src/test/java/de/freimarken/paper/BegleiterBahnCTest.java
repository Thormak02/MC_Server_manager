package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der gerufene Begleiter [09.12.2026, C7 Teil a]: je Riegel eine Probe - am markierten
 * Wesen abgebrochen oder geleert, am fremden Pferd nicht. Zugestellt wird wie Bukkit
 * (Prioritaet, ignoreCancelled) ueber {@link LeihrennenTest#zustellen}.
 */
@DisplayName("C7: der Begleiter und seine Riegel")
class BegleiterBahnCTest {

    private static final UUID ANNA = UUID.randomUUID();
    private static final UUID BERT = UUID.randomUUID();

    private Instant jetzt = Instant.parse("2026-12-09T12:00:00Z");
    private final Begleiterwache wache = new Begleiterwache(() -> jetzt, () -> 120,
            Logger.getLogger("probe"));

    /** Ein Pferd - mit Marke (Wert) oder ohne ({@code null}); zaehlt seine remove-Aufrufe. */
    static final class Pferd {
        final String marke;
        int entfernt;
        final LivingEntity wesen;

        Pferd(String marke) {
            this.marke = marke;
            UUID kennung = UUID.randomUUID();
            PersistentDataContainer daten = (PersistentDataContainer) Proxy.newProxyInstance(
                    BegleiterBahnCTest.class.getClassLoader(),
                    new Class<?>[] {PersistentDataContainer.class},
                    (eigen, m, a) -> switch (m.getName()) {
                        case "has" -> marke != null && Begleiterwache.MARKE.equals(a[0]);
                        case "get" -> Begleiterwache.MARKE.equals(a[0]) ? marke : null;
                        case "hashCode" -> 7;
                        case "equals" -> eigen == a[0];
                        default -> throw new UnsupportedOperationException("PDC." + m.getName());
                    });
            wesen = (LivingEntity) Proxy.newProxyInstance(
                    BegleiterBahnCTest.class.getClassLoader(),
                    new Class<?>[] {org.bukkit.entity.Horse.class},
                    (eigen, m, a) -> switch (m.getName()) {
                        case "getUniqueId" -> kennung;
                        case "getPersistentDataContainer" -> daten;
                        case "remove" -> {
                            entfernt++;
                            yield null;
                        }
                        case "hashCode" -> kennung.hashCode();
                        case "equals" -> eigen == a[0];
                        case "toString" -> "Pferd " + marke;
                        default -> throw new UnsupportedOperationException(
                                "Horse." + m.getName());
                    });
        }
    }

    private static <T> T attrappe(Class<T> art, java.lang.reflect.InvocationHandler wer) {
        return art.cast(Proxy.newProxyInstance(BegleiterBahnCTest.class.getClassLoader(),
                new Class<?>[] {art}, wer));
    }

    private static Player spieler(UUID kennung) {
        return attrappe(Player.class, (eigen, m, a) -> switch (m.getName()) {
            case "getUniqueId" -> kennung;
            case "getName" -> "Spieler";
            case "hashCode" -> kennung.hashCode();
            case "equals" -> eigen == a[0];
            case "toString" -> "Spieler " + kennung;
            default -> throw new UnsupportedOperationException("Player." + m.getName());
        });
    }

    /** Ein gerufener, eingetragener Begleiter von Anna. */
    private Pferd gerufen(UUID besitzer) {
        String marke = Begleiterwache.marke(besitzer, wache.neueGeneration());
        Pferd p = new Pferd(marke);
        wache.trageEin(besitzer, p.wesen, marke);
        return p;
    }

    private void zu(org.bukkit.event.Event e) {
        LeihrennenTest.zustellen(e, wache);
    }

    private static boolean ab(Cancellable e) {
        return e.isCancelled();
    }

    // --- Riegel 1 bis 18 ----------------------------------------------------------------

    @Test
    @DisplayName("31mn - Riegel 1: Klick (Ausruesten/Fuettern) am Begleiter gesperrt, am fremden Pferd nicht")
    void riegel1Klick() {
        Pferd b = gerufen(ANNA);
        var am = new org.bukkit.event.player.PlayerInteractEntityEvent(spieler(ANNA), b.wesen);
        var fremd = new org.bukkit.event.player.PlayerInteractEntityEvent(spieler(ANNA),
                new Pferd(null).wesen);
        zu(am);
        zu(fremd);
        assertTrue(ab(am));
        assertFalse(ab(fremd));
    }

    private static Inventory inventarVon(Entity halter) {
        return attrappe(Inventory.class, (eigen, m, a) -> switch (m.getName()) {
            case "getHolder" -> halter;
            case "hashCode" -> 3;
            case "equals" -> eigen == a[0];
            default -> null;
        });
    }

    private static org.bukkit.inventory.InventoryView sicht(Player wer, Inventory oben) {
        return attrappe(org.bukkit.inventory.InventoryView.class, (eigen, m, a) -> {
            switch (m.getName()) {
                case "getPlayer": return wer;
                case "getTopInventory": return oben;
                case "getBottomInventory": return oben;
                case "getInventory": return oben;
                case "convertSlot": return a[0];
                case "countSlots": return 1;
                case "hashCode": return 5;
                case "equals": return eigen == a[0];
                default:
                    Class<?> r = m.getReturnType();
                    if (r == boolean.class) {
                        return false;
                    }
                    if (r == int.class) {
                        return 0;
                    }
                    return null;
            }
        });
    }

    @Test
    @DisplayName("31mo - Riegel 2: Inventar oeffnen und klicken (auch beim Reiten) gesperrt")
    void riegel2Inventar() {
        Pferd b = gerufen(ANNA);
        Player anna = spieler(ANNA);
        var oeffnen = new org.bukkit.event.inventory.InventoryOpenEvent(
                sicht(anna, inventarVon(b.wesen)));
        var fremd = new org.bukkit.event.inventory.InventoryOpenEvent(
                sicht(anna, inventarVon(new Pferd(null).wesen)));
        var klick = new org.bukkit.event.inventory.InventoryClickEvent(
                sicht(anna, inventarVon(b.wesen)),
                org.bukkit.event.inventory.InventoryType.SlotType.CONTAINER, 0,
                org.bukkit.event.inventory.ClickType.LEFT,
                org.bukkit.event.inventory.InventoryAction.PICKUP_ALL);
        var fremdKlick = new org.bukkit.event.inventory.InventoryClickEvent(
                sicht(anna, inventarVon(new Pferd(null).wesen)),
                org.bukkit.event.inventory.InventoryType.SlotType.CONTAINER, 0,
                org.bukkit.event.inventory.ClickType.LEFT,
                org.bukkit.event.inventory.InventoryAction.PICKUP_ALL);
        zu(oeffnen);
        zu(fremd);
        zu(klick);
        zu(fremdKlick);
        assertTrue(ab(oeffnen));
        assertFalse(ab(fremd));
        assertTrue(ab(klick));
        assertFalse(ab(fremdKlick));
    }

    @Test
    @DisplayName("31mp - Riegel 3: Schere gesperrt")
    void riegel3Schere() {
        Pferd b = gerufen(ANNA);
        var am = new org.bukkit.event.player.PlayerShearEntityEvent(spieler(BERT), b.wesen,
                null, org.bukkit.inventory.EquipmentSlot.HAND, List.of());
        var fremd = new org.bukkit.event.player.PlayerShearEntityEvent(spieler(BERT),
                new Pferd(null).wesen, null, org.bukkit.inventory.EquipmentSlot.HAND, List.of());
        zu(am);
        zu(fremd);
        assertTrue(ab(am));
        assertFalse(ab(fremd));
    }

    @Test
    @DisplayName("31mq - Riegel 4: Liebe und Zucht gesperrt (Mutter ODER Vater)")
    void riegel4Zucht() {
        Pferd b = gerufen(ANNA);
        LivingEntity fremdA = new Pferd(null).wesen;
        LivingEntity fremdB = new Pferd(null).wesen;
        var liebe = new org.bukkit.event.entity.EntityEnterLoveModeEvent(
                (org.bukkit.entity.Animals) b.wesen, spieler(BERT), 600);
        var fremdeLiebe = new org.bukkit.event.entity.EntityEnterLoveModeEvent(
                (org.bukkit.entity.Animals) fremdA, spieler(BERT), 600);
        var mutter = new org.bukkit.event.entity.EntityBreedEvent(fremdB, b.wesen, fremdA,
                spieler(BERT), null, 1);
        var vater = new org.bukkit.event.entity.EntityBreedEvent(fremdB, fremdA, b.wesen,
                spieler(BERT), null, 1);
        var fremd = new org.bukkit.event.entity.EntityBreedEvent(fremdB, fremdA, fremdA,
                spieler(BERT), null, 1);
        for (var e : List.of(liebe, fremdeLiebe)) {
            zu(e);
        }
        for (var e : List.of(mutter, vater, fremd)) {
            zu(e);
        }
        assertTrue(ab(liebe));
        assertFalse(ab(fremdeLiebe));
        assertTrue(ab(mutter));
        assertTrue(ab(vater));
        assertFalse(ab(fremd));
    }

    @Test
    @DisplayName("31mr - Riegel 5: Tod - Beute und Erfahrung leer, heim, Abklingzeit, Stand unberuehrt")
    void riegel5Tod() throws Exception {
        Pferd b = gerufen(ANNA);
        List<ItemStack> beute = new ArrayList<>(List.of(
                new Wesenprobe.Probestapel(Material.SADDLE, 1)));
        var tod = new org.bukkit.event.entity.EntityDeathEvent(b.wesen, null, beute, 5);
        List<ItemStack> fremdeBeute = new ArrayList<>(List.of(
                new Wesenprobe.Probestapel(Material.LEATHER, 1)));
        Pferd f = new Pferd(null);
        var fremd = new org.bukkit.event.entity.EntityDeathEvent(f.wesen, null, fremdeBeute, 5);
        assertTrue(wache.wartezeit(ANNA).isEmpty());
        zu(tod);
        zu(fremd);
        assertEquals(List.of(), tod.getDrops());
        assertEquals(0, tod.getDroppedExp());
        assertEquals(1, fremd.getDrops().size());
        assertEquals(5, fremd.getDroppedExp());
        assertEquals(0, wache.anzahlAktiv());
        assertEquals(1, b.entfernt);
        assertEquals(0, f.entfernt);
        assertEquals(120, wache.wartezeit(ANNA).orElseThrow().toSeconds());
        jetzt = jetzt.plusSeconds(120);
        assertTrue(wache.wartezeit(ANNA).isEmpty(), "nach 120 s frei");
        // Ohne Anschluss kein "verletzt" - den Stand setzt der Anschluss aus richteBahnCEin
        // (31qe, 31qc).
        String text = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/Begleiterwache.java"));
        // Seit C9 nennt sie "verletzt" (Rufbescheid, Anschluss) - schreiben tut sie weiter nicht.
        assertFalse(text.contains("Pferdeablage") || text.contains("ersetze(")
                        || text.contains("speichere("),
                "die Begleiterwache schreibt keinen Pferdestand");
    }

    // Ohne Server gibt es fuer diese Ereignisse nur die alten Konstruktoren.
    @SuppressWarnings({"deprecation", "removal"})
    private static EntityDamageEvent schaden(Entity schaediger, Entity opfer) {
        Map<EntityDamageEvent.DamageModifier, Double> mod =
                new EnumMap<>(EntityDamageEvent.DamageModifier.class);
        mod.put(EntityDamageEvent.DamageModifier.BASE, 4.0);
        Map<EntityDamageEvent.DamageModifier,
                com.google.common.base.Function<? super Double, Double>> fn =
                new EnumMap<>(EntityDamageEvent.DamageModifier.class);
        fn.put(EntityDamageEvent.DamageModifier.BASE, x -> 0.0);
        org.bukkit.damage.DamageSource quelle = attrappe(org.bukkit.damage.DamageSource.class,
                (eigen, m, a) -> switch (m.getName()) {
                    case "hashCode" -> 9;
                    case "equals" -> eigen == a[0];
                    default -> null;
                });
        return new org.bukkit.event.entity.EntityDamageByEntityEvent(schaediger, opfer,
                EntityDamageEvent.DamageCause.ENTITY_ATTACK, quelle, mod, fn);
    }

    @Test
    @DisplayName("31ms - Riegel 6: kein Schaden durch Spieler oder sein Geschoss; Wildtier darf")
    void riegel6Schaden() {
        Pferd b = gerufen(ANNA);
        Player bert = spieler(BERT);
        Entity pfeil = attrappe(org.bukkit.entity.Arrow.class, (eigen, m, a) -> switch (
                m.getName()) {
            case "getShooter" -> bert;
            case "hashCode" -> 11;
            case "equals" -> eigen == a[0];
            default -> throw new UnsupportedOperationException("Arrow." + m.getName());
        });
        Entity zombie = attrappe(org.bukkit.entity.Zombie.class, (eigen, m, a) -> switch (
                m.getName()) {
            case "hashCode" -> 13;
            case "equals" -> eigen == a[0];
            default -> throw new UnsupportedOperationException("Zombie." + m.getName());
        });
        EntityDamageEvent hieb = schaden(bert, b.wesen);
        EntityDamageEvent schuss = schaden(pfeil, b.wesen);
        EntityDamageEvent wild = schaden(zombie, b.wesen);
        EntityDamageEvent fremd = schaden(bert, new Pferd(null).wesen);
        for (EntityDamageEvent e : List.of(hieb, schuss, wild, fremd)) {
            zu(e);
        }
        assertTrue(hieb.isCancelled());
        assertTrue(schuss.isCancelled());
        assertFalse(wild.isCancelled(), "ein Wildtier darf - so stirbt es (Riegel 5)");
        assertFalse(fremd.isCancelled());
    }

    @Test
    @DisplayName("31mt - Riegel 7: kein Stoss, kein Trank")
    void riegel7StossTrank() {
        Pferd b = gerufen(ANNA);
        LivingEntity f = new Pferd(null).wesen;
        var stoss = new io.papermc.paper.event.entity.EntityKnockbackEvent(b.wesen,
                io.papermc.paper.event.entity.EntityKnockbackEvent.Cause.EXPLOSION,
                new org.bukkit.util.Vector(3, 1, 0));
        var fremdStoss = new io.papermc.paper.event.entity.EntityKnockbackEvent(f,
                io.papermc.paper.event.entity.EntityKnockbackEvent.Cause.EXPLOSION,
                new org.bukkit.util.Vector(3, 1, 0));
        var trank = new org.bukkit.event.entity.EntityPotionEffectEvent(b.wesen, null, null,
                null, org.bukkit.event.entity.EntityPotionEffectEvent.Cause.POTION_SPLASH,
                org.bukkit.event.entity.EntityPotionEffectEvent.Action.ADDED, false);
        var fremdTrank = new org.bukkit.event.entity.EntityPotionEffectEvent(f, null, null,
                null, org.bukkit.event.entity.EntityPotionEffectEvent.Cause.POTION_SPLASH,
                org.bukkit.event.entity.EntityPotionEffectEvent.Action.ADDED, false);
        zu(stoss);
        zu(fremdStoss);
        zu(trank);
        zu(fremdTrank);
        assertTrue(stoss.isCancelled());
        assertFalse(fremdStoss.isCancelled());
        assertTrue(trank.isCancelled());
        assertFalse(fremdTrank.isCancelled());
    }

    @Test
    @DisplayName("31mu - Riegel 8: fremder Reiter gesperrt, der Besitzer sitzt auf")
    void riegel8Reiter() {
        Pferd b = gerufen(ANNA);
        var bert = new org.bukkit.event.entity.EntityMountEvent(spieler(BERT), b.wesen);
        var anna = new org.bukkit.event.entity.EntityMountEvent(spieler(ANNA), b.wesen);
        var fremd = new org.bukkit.event.entity.EntityMountEvent(spieler(BERT),
                new Pferd(null).wesen);
        // Ein liegengebliebenes Wesen Annas mit alter Generation: auch Anna nicht.
        Pferd alt = new Pferd(Begleiterwache.marke(ANNA, "alt-1"));
        var altes = new org.bukkit.event.entity.EntityMountEvent(spieler(ANNA), alt.wesen);
        for (var e : List.of(bert, anna, fremd, altes)) {
            zu(e);
        }
        assertTrue(bert.isCancelled());
        assertFalse(anna.isCancelled());
        assertFalse(fremd.isCancelled());
        assertTrue(altes.isCancelled());
    }

    @Test
    @DisplayName("31mv - Riegel 9 und 10: keine Leine, kein Namensschild")
    // Ohne Server gibt es fuer diese Ereignisse nur die alten Konstruktoren.
    @SuppressWarnings({"deprecation", "removal"})
    void riegel9und10() {
        Pferd b = gerufen(ANNA);
        Player bert = spieler(BERT);
        LivingEntity f = new Pferd(null).wesen;
        var leine = new org.bukkit.event.entity.PlayerLeashEntityEvent(b.wesen, bert, bert);
        var fremdeLeine = new org.bukkit.event.entity.PlayerLeashEntityEvent(f, bert, bert);
        var name = new io.papermc.paper.event.player.PlayerNameEntityEvent(bert, b.wesen,
                Component.text("Klepper"), true);
        var fremderName = new io.papermc.paper.event.player.PlayerNameEntityEvent(bert, f,
                Component.text("Klepper"), true);
        zu(leine);
        zu(fremdeLeine);
        zu(name);
        zu(fremderName);
        assertTrue(leine.isCancelled());
        assertFalse(fremdeLeine.isCancelled());
        assertTrue(name.isCancelled());
        assertFalse(fremderName.isCancelled());
    }

    @Test
    @DisplayName("31mw - Riegel 11 und 12: kein Fahrzeug; Portal gesperrt und heim")
    void riegel11und12() {
        Pferd b = gerufen(ANNA);
        Pferd f = new Pferd(null);
        org.bukkit.entity.Vehicle boot = attrappe(org.bukkit.entity.Boat.class,
                (eigen, m, a) -> switch (m.getName()) {
                    case "hashCode" -> 17;
                    case "equals" -> eigen == a[0];
                    default -> throw new UnsupportedOperationException("Boat." + m.getName());
                });
        var ein = new org.bukkit.event.vehicle.VehicleEnterEvent(boot, b.wesen);
        var fremdEin = new org.bukkit.event.vehicle.VehicleEnterEvent(boot, f.wesen);
        zu(ein);
        zu(fremdEin);
        assertTrue(ein.isCancelled());
        assertFalse(fremdEin.isCancelled());
        Location ort = new Location(null, 0, 0, 0);
        var portal = new org.bukkit.event.entity.EntityPortalEvent(b.wesen, ort, ort.clone());
        var fremdPortal = new org.bukkit.event.entity.EntityPortalEvent(f.wesen, ort,
                ort.clone());
        zu(portal);
        zu(fremdPortal);
        assertTrue(portal.isCancelled());
        assertFalse(fremdPortal.isCancelled());
        assertEquals(1, b.entfernt);
        assertEquals(0, f.entfernt);
        assertEquals(0, wache.anzahlAktiv());
    }

    @Test
    @DisplayName("31mx - Riegel 13: Chunk und Welt entladen -> heim; Entfernen traegt aus")
    void riegel13Entladen() {
        Pferd b = gerufen(ANNA);
        Pferd f = new Pferd(null);
        Chunk chunk = attrappe(Chunk.class, (eigen, m, a) -> switch (m.getName()) {
            case "getWorld" -> null;
            case "hashCode" -> 19;
            case "equals" -> eigen == a[0];
            default -> throw new UnsupportedOperationException("Chunk." + m.getName());
        });
        zu(new org.bukkit.event.world.EntitiesUnloadEvent(chunk, List.of(b.wesen, f.wesen)));
        assertEquals(1, b.entfernt);
        assertEquals(0, f.entfernt);
        assertEquals(0, wache.anzahlAktiv());

        Pferd c = gerufen(BERT);
        World welt = attrappe(World.class, (eigen, m, a) -> switch (m.getName()) {
            case "getEntities" -> List.of(c.wesen, f.wesen);
            case "hashCode" -> 23;
            case "equals" -> eigen == a[0];
            default -> throw new UnsupportedOperationException("World." + m.getName());
        });
        zu(new org.bukkit.event.world.WorldUnloadEvent(welt));
        assertEquals(1, c.entfernt);
        assertEquals(0, f.entfernt);
        assertEquals(0, wache.anzahlAktiv());

        Pferd d = gerufen(ANNA);
        zu(new com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent(d.wesen, welt));
        assertEquals(0, wache.anzahlAktiv(), "auf anderem Weg entfernt -> ausgetragen");
    }

    @Test
    @DisplayName("31my - Riegel 14: geladenes Wesen mit fremder Generation wird entfernt")
    void riegel14Laden() {
        Pferd b = gerufen(ANNA);
        Pferd alt = new Pferd(Begleiterwache.marke(ANNA, "frueher-1"));
        Pferd f = new Pferd(null);
        Chunk chunk = attrappe(Chunk.class, (eigen, m, a) -> switch (m.getName()) {
            case "getWorld" -> null;
            case "hashCode" -> 29;
            case "equals" -> eigen == a[0];
            default -> throw new UnsupportedOperationException("Chunk." + m.getName());
        });
        zu(new org.bukkit.event.world.EntitiesLoadEvent(chunk,
                List.of(b.wesen, alt.wesen, f.wesen)));
        assertEquals(0, b.entfernt, "der aktive bleibt");
        assertEquals(1, alt.entfernt);
        assertEquals(0, f.entfernt);
        assertEquals(1, wache.anzahlAktiv());
    }

    @Test
    @DisplayName("31mz - Riegel 15: Besitzer stirbt, geht oder wechselt die Welt -> heim")
    // Ohne Server gibt es fuer diese Ereignisse nur die alten Konstruktoren.
    @SuppressWarnings({"deprecation", "removal"})
    void riegel15Besitzer() {
        Pferd b = gerufen(ANNA);
        zu(new org.bukkit.event.entity.PlayerDeathEvent(spieler(ANNA), null,
                new ArrayList<>(), 0, Component.empty(), false));
        assertEquals(1, b.entfernt);
        assertTrue(wache.wartezeit(ANNA).isEmpty(), "Tod des Besitzers sperrt nicht");

        Pferd c = gerufen(ANNA);
        zu(new org.bukkit.event.player.PlayerQuitEvent(spieler(ANNA), Component.empty()));
        assertEquals(1, c.entfernt);

        Pferd d = gerufen(ANNA);
        Pferd e = gerufen(BERT);
        zu(new org.bukkit.event.player.PlayerChangedWorldEvent(spieler(ANNA), null));
        assertEquals(1, d.entfernt);
        assertEquals(0, e.entfernt, "Berts Begleiter bleibt");
        assertEquals(1, wache.anzahlAktiv());
    }

    @Test
    @DisplayName("31of - Riegel 5: erst abgestiegen, dann tot - die Abklingzeit gilt trotzdem")
    void riegel5NachAbsteigen() {
        Pferd b = gerufen(ANNA);
        zu(new org.bukkit.event.entity.EntityDismountEvent(spieler(ANNA), b.wesen));
        assertEquals(0, wache.anzahlAktiv());
        zu(new org.bukkit.event.entity.EntityDeathEvent(b.wesen, null, new ArrayList<>(), 0));
        assertEquals(120, wache.wartezeit(ANNA).orElseThrow().toSeconds());
    }

    @Test
    @DisplayName("31qe - Tod [C9]: der Anschluss bekommt den Besitzer (verletzt); sein Fehler haelt das Ereignis nicht")
    void todVerletzt() {
        List<UUID> verletzt = new ArrayList<>();
        wache.gibVerletzung(verletzt::add);
        Pferd b = gerufen(ANNA);
        var tod = new org.bukkit.event.entity.EntityDeathEvent(b.wesen, null,
                new ArrayList<>(List.of(new Wesenprobe.Probestapel(Material.SADDLE, 1))), 5);
        zu(tod);
        zu(new org.bukkit.event.entity.EntityDeathEvent(new Pferd(null).wesen, null,
                new ArrayList<>(), 0));
        assertEquals(List.of(ANNA), verletzt, "nur der markierte Begleiter, genau einmal");
        assertEquals(1, b.entfernt);
        // Wirft der Anschluss (Datenbank weg), bleibt der Tod trotzdem ohne Beute und heim.
        wache.gibVerletzung(wer -> {
            throw new IllegalStateException("Leitung weg");
        });
        Pferd c = gerufen(BERT);
        var tod2 = new org.bukkit.event.entity.EntityDeathEvent(c.wesen, null,
                new ArrayList<>(List.of(new Wesenprobe.Probestapel(Material.SADDLE, 1))), 5);
        zu(tod2);
        assertEquals(List.of(), tod2.getDrops());
        assertEquals(1, c.entfernt);
        assertEquals(0, wache.anzahlAktiv());
    }

    @Test
    @DisplayName("31oa - Riegel 16: Absteigen des Besitzers -> heim; fremdes Absteigen nicht")
    void riegel16Absteigen() {
        Pferd b = gerufen(ANNA);
        Pferd f = new Pferd(null);
        zu(new org.bukkit.event.entity.EntityDismountEvent(spieler(ANNA), f.wesen));
        zu(new org.bukkit.event.entity.EntityDismountEvent(spieler(BERT), b.wesen));
        assertEquals(0, b.entfernt);
        assertEquals(1, wache.anzahlAktiv());
        zu(new org.bukkit.event.entity.EntityDismountEvent(spieler(ANNA), b.wesen));
        assertEquals(1, b.entfernt);
        assertEquals(0, wache.anzahlAktiv());
        assertEquals(0, f.entfernt);
    }

    @Test
    @DisplayName("31ob - Riegel 17: Pluginende -> alle heim, und beendeBahnC ruft es")
    void riegel17Pluginende() throws Exception {
        Pferd b = gerufen(ANNA);
        Pferd c = gerufen(BERT);
        wache.alleHeim(Begleiterwache.Grund.PLUGINENDE);
        assertEquals(1, b.entfernt);
        assertEquals(1, c.entfernt);
        assertEquals(0, wache.anzahlAktiv());
        String plugin = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/FreimarkenPlugin.java"));
        int start = plugin.indexOf("private void beendeBahnC()");
        int ende = plugin.indexOf("\n    }\n", start);
        assertTrue(start > 0 && plugin.substring(start, ende)
                .contains("begleiterwache.alleHeim(Begleiterwache.Grund.PLUGINENDE)"));
        int ein = plugin.indexOf("private void richteBahnCEin()");
        assertTrue(plugin.substring(ein, plugin.indexOf("\n    }\n", ein))
                .contains("registerEvents(begleiterwache, this)"), "die Riegel sind angeschlossen");
    }

    @Test
    @DisplayName("31oc - Riegel 18: Verdienst zahlt nichts - Zucht abgebrochen vor ihm, Toeter nur Spieler")
    void riegel18Verdienst() throws Exception {
        // Die Verdienstwache sieht ein abgebrochenes Zuechten nicht (ignoreCancelled), und
        // die Begleiterwache bricht frueher ab (LOWEST).
        EventHandler zucht = Verdienstwache.class.getMethod("beimZuechten",
                org.bukkit.event.entity.EntityBreedEvent.class).getAnnotation(EventHandler.class);
        EventHandler riegel = Begleiterwache.class.getMethod("beimNachwuchs",
                org.bukkit.event.entity.EntityBreedEvent.class).getAnnotation(EventHandler.class);
        assertTrue(zucht.ignoreCancelled());
        assertTrue(riegel.priority().ordinal() < zucht.priority().ordinal());
        // Getoetet zahlt nur mit Spieler als Toeter - und Spielerschaden ist gesperrt (31ms).
        EventHandler toeten = Verdienstwache.class.getMethod("beimToeten",
                org.bukkit.event.entity.EntityDeathEvent.class).getAnnotation(EventHandler.class);
        assertTrue(toeten.ignoreCancelled());
        assertTrue(Begleiterwache.vonSpieler(spieler(BERT)));
    }

    // --- Speicher ----------------------------------------------------------------------

    @Test
    @DisplayName("31od - zweites Eintragen ersetzt: alte Generation heim, nie zwei")
    void zweitesErsetzt() {
        Pferd b = gerufen(ANNA);
        Pferd c = gerufen(ANNA);
        assertEquals(1, b.entfernt);
        assertEquals(0, c.entfernt);
        assertEquals(1, wache.anzahlAktiv());
        assertFalse(wache.istAktiv(b.wesen));
        assertTrue(wache.istAktiv(c.wesen));
        assertTrue(wache.wartezeit(ANNA).isEmpty(), "Ersetzen sperrt nicht");
    }

    @Test
    @DisplayName("31oe - Quelltext: Verschwinden nur ueber heim (zwei remove, beide in heim/heimFuer), genau ein spawn, nur im Rufen")
    void quelltext() throws Exception {
        String text = Quellen.text(Path.of(
                "src/main/java/de/freimarken/paper/Begleiterwache.java"));
        int remove = text.split("\\.remove\\(\\)", -1).length - 1;
        // [C15] drei: heimTier (das Haustier), heim und heimFuer.
        assertEquals(3, remove);
        int heimTier = text.indexOf("boolean heimTier(UUID besitzer, Grund grund)");
        int tierTakt = text.indexOf("void tierTakt()");
        int heim = text.indexOf("boolean heim(UUID besitzer, Grund grund)");
        int heimFuer = text.indexOf("private void heimFuer(");
        int riegel = text.indexOf("public void beimWesen(");
        int nulltes = text.indexOf(".remove()");
        int erstes = text.indexOf(".remove()", nulltes + 1);
        int zweites = text.indexOf(".remove()", erstes + 1);
        assertTrue(heimTier < nulltes && nulltes < tierTakt && tierTakt < heim,
                "das erste remove steht in heimTier");
        assertTrue(heim < erstes && erstes < heimFuer && heimFuer < zweites && zweites < riegel,
                "die zwei anderen remove stehen in heim und heimFuer");
        // C8: genau EIN spawn - im Abschnitt Rufen (rufe und sein Erscheinen), vor den Riegeln.
        assertEquals(1, text.split("\\.spawn\\(", -1).length - 1);
        int rufe = text.indexOf("Rufantwort rufe(Player spieler)");
        int spawn = text.indexOf(".spawn(");
        assertTrue(rufe > 0 && rufe < spawn && spawn < riegel, "spawn nur im Rufen");
        assertEquals(java.util.Optional.of(ANNA),
                Begleiterwache.besitzerAus(Begleiterwache.marke(ANNA, "x-1")));
        assertTrue(Begleiterwache.besitzerAus("kaputt:1").isEmpty());
        assertTrue(Begleiterwache.besitzerAus(null).isEmpty());
    }
}
