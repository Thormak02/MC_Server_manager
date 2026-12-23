package de.freimarken.paper;

import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;

/**
 * Die benannten Dorfbewohner an den Orten [07.12.2026, O1] - aus {@code figuren:}.
 *
 * <p>Dieselbe Bauart wie die Tafeln ({@link Schmiedaushang}): NICHT dauerhaft gespeichert,
 * mit Merkzeichen ({@link #MERKZEICHEN} als Scoreboard-Marke, die Kennung in der PDC unter
 * {@link #KENNUNG}), beim Laden ihres Chunks neu gestellt, beim Abschalten entfernt. Ein
 * alter Rest mit Merkzeichen wird beim Laden weggeraeumt.
 *
 * <p>KI aus, unverwundbar, still, kein Handel, nicht schiebbar. Abgefangen auf LOWEST fuer
 * BEIDE Haende: Rechtsklick (kein Vanilla-Handelsfenster, kein Namensschild), Leine. Dazu
 * Schaden (auch aus dem Kreativmodus), Umwandeln (Zombie, Blitz zur Hexe) und Einsteigen
 * (Boot, Lore).
 */
final class Ortsfiguren implements Listener {

    static final String MERKZEICHEN = "freimarken-figur";
    static final NamespacedKey KENNUNG = new NamespacedKey("freimarken", "figur");

    private final Function<String, World> weltVon;
    private final BiConsumer<org.bukkit.entity.Player, Figurenliste.Figur> klick;
    private final Logger protokoll;
    private volatile List<Figurenliste.Figur> figuren = List.of();
    /** Die Ratsherren der Freistaedte [E13] - gestellt wie die Liste. */
    private volatile List<Figurenliste.Figur> stadtfiguren = List.of();
    /** Die Figuren der Ankunftshaeuser [R61b] - fest im Programm, einmal beim Start. */
    private volatile List<Figurenliste.Figur> ankunftsfiguren = List.of();
    private final Map<String, Villager> gestellt = new HashMap<>();
    /** Ratsherren mit belegtem Ort, schon beklagt [E15] - eine Klage je Stadt und Start. */
    private final java.util.Set<String> geklagt =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    Ortsfiguren(Function<String, World> weltVon,
                BiConsumer<org.bukkit.entity.Player, Figurenliste.Figur> klick,
                Logger protokoll) {
        this.weltVon = weltVon;
        this.klick = klick;
        this.protokoll = protokoll;
    }

    /** Die gelesene Liste - fuer den Schmied-Radius und die Menues. */
    List<Figurenliste.Figur> figuren() {
        return figuren;
    }

    /**
     * Die ZWEITE Quelle [09.12.2026, E12]: Figuren, die nicht in {@code figuren:} stehen -
     * die Stadtfiguren der Freistaedte (Kennung aus der Stadtkasse). Gefragt nur, wenn die
     * Liste die Kennung nicht kennt.
     */
    private volatile Function<String, Figurenliste.Figur> zweiteQuelle = id -> null;

    /** Die zweite Quelle hereingeben - einmal beim Start [E12]. */
    void gibZweiteQuelle(Function<String, Figurenliste.Figur> quelle) {
        this.zweiteQuelle = quelle == null ? id -> null : quelle;
    }

    /** Die Figur mit dieser Kennung - oder {@code null}. */
    Figurenliste.Figur figur(String id) {
        for (Figurenliste.Figur f : figuren) {
            if (f.id().equals(id)) {
                return f;
            }
        }
        for (Figurenliste.Figur f : stadtfiguren) {
            if (f.id().equals(id)) {
                return f;
            }
        }
        for (Figurenliste.Figur f : ankunftsfiguren) {
            if (f.id().equals(id)) {
                return f;
            }
        }
        return zweiteQuelle.apply(id);
    }

    /** Nimmt die Figuren der Ankunftshaeuser und stellt sie - einmal beim Start [R61b]. */
    int stelleAnkunftsfiguren(List<Figurenliste.Figur> neu) {
        this.ankunftsfiguren = List.copyOf(neu);
        int gestellt = 0;
        for (Figurenliste.Figur f : ankunftsfiguren) {
            if (stelle(f)) {
                gestellt++;
            }
        }
        return gestellt;
    }

    /** Ob dieses Wesen eine unserer Figuren ist - die eine Frage aller Empfaenger. */
    static boolean istFigur(Entity wesen) {
        return wesen != null && wesen.getScoreboardTags().contains(MERKZEICHEN);
    }

    /** Nimmt eine neue Liste und stellt alle neu - beim Start und bei figuren neu. */
    int stelleNeu(List<Figurenliste.Figur> neu) {
        beende();
        this.figuren = List.copyOf(neu);
        int gestellt = 0;
        for (Figurenliste.Figur f : figuren) {
            if (stelle(f)) {
                gestellt++;
            }
        }
        // Die Ratsherren hat beende() mitgenommen - sie bleiben, also wieder hin [E13].
        for (Figurenliste.Figur f : stadtfiguren) {
            stelle(f);
        }
        for (Figurenliste.Figur f : ankunftsfiguren) {
            stelle(f);
        }
        return gestellt;
    }

    /**
     * Nimmt die Ratsherren der Freistaedte und stellt sie neu [09.12.2026, E13] - die
     * Stelle hinter {@code stadtfigurenNeu} im Plugin. Wer nicht mehr in der Liste steht
     * (aufgeloeste Stadt), ist danach weg; die Figuren aus {@code figuren:} bleiben stehen.
     *
     * @return wie viele sofort stehen (die anderen beim Laden ihres Chunks)
     */
    int stelleStadtfiguren(List<Figurenliste.Figur> neu) {
        // NACH KENNUNG ABGLEICHEN [E14, Pruefer-13 Befund 3]: nur, wer wegfaellt oder sich
        // geaendert hat, geht; eine unveraenderte Figur bleibt stehen und flackert nicht.
        for (String weg : wegzunehmen(stadtfiguren, neu)) {
            Villager v = gestellt.remove(weg);
            if (v != null && v.isValid()) {
                v.remove();
            }
        }
        this.stadtfiguren = List.copyOf(neu);
        int gestellt = 0;
        for (Figurenliste.Figur f : stadtfiguren) {
            if (stelle(f)) {
                gestellt++;
            }
        }
        return gestellt;
    }

    /**
     * Die Kennungen der alten Ratsherren, die gehen muessen [E14]: nicht mehr in der neuen
     * Liste oder dort mit anderen Werten (Ort, Name, Beruf). Die anderen bleiben stehen.
     */
    static List<String> wegzunehmen(List<Figurenliste.Figur> alt, List<Figurenliste.Figur> neu) {
        java.util.Set<Figurenliste.Figur> bleibt = new java.util.HashSet<>(neu);
        List<String> weg = new ArrayList<>();
        for (Figurenliste.Figur f : alt) {
            if (!bleibt.contains(f)) {
                weg.add(f.id());
            }
        }
        return weg;
    }

    /**
     * BELEGTER ORT [09.12.2026, E15, Gutachten 6 Befund 0]: ein Ratsherr steht nur, wenn
     * Fuss- und Kopfblock frei sind - sonst sperrte er dem Besitzer zwei Bloecke bzw. steckte
     * im Gebauten. Dann keine Figur und EINE Klage je Stadt und Start; das Menue bleibt
     * ueber {@code /freistadt}. Andere Figuren fragt es nicht.
     */
    static boolean darfStellen(Figurenliste.Figur f, java.util.function.BooleanSupplier frei,
                               java.util.Set<String> geklagt,
                               java.util.function.Consumer<String> klage) {
        if (!f.id().startsWith(Stadtmenue.KENNUNG) || frei.getAsBoolean()) {
            return true;
        }
        if (geklagt.add(f.id())) {
            klage.accept("Ratsherr " + f.id() + ": Fuss- oder Kopfblock bei " + f.x() + " "
                    + f.y() + " " + f.z() + " ist belegt - nicht gestellt. Das Stadtmenue"
                    + " oeffnet /freistadt; der Besitzer kann ihn dort versetzen.");
        }
        return false;
    }

    /** Die Ratsherren, wie zuletzt gesetzt - fuer Proben und Bericht [E13]. */
    List<Figurenliste.Figur> stadtfiguren() {
        return stadtfiguren;
    }

    /** Beide Listen - die Figuren aus der Datei und die Ratsherren [E13]. */
    private List<Figurenliste.Figur> alle() {
        List<Figurenliste.Figur> alle = new ArrayList<>(figuren);
        alle.addAll(stadtfiguren);
        alle.addAll(ankunftsfiguren);
        return alle;
    }

    private boolean stelle(Figurenliste.Figur f) {
        World welt = weltVon.apply(f.welt());
        if (welt == null || !welt.isChunkLoaded(f.x() >> 4, f.z() >> 4)) {
            return false;
        }
        Villager alt = gestellt.get(f.id());
        if (alt != null && alt.isValid()) {
            return true;
        }
        if (!darfStellen(f, () -> Stadtmenue.frei(welt, f.x(), f.y(), f.z()), geklagt,
                zeile -> {
                    if (protokoll != null) {
                        protokoll.warning(zeile);
                    }
                })) {
            return false;
        }
        Location stelle = new Location(welt, f.x() + 0.5, f.y(), f.z() + 0.5, f.blick(), 0.0F);
        Villager v = welt.spawn(stelle, Villager.class, neu -> {
            neu.setPersistent(false);
            neu.addScoreboardTag(MERKZEICHEN);
            neu.getPersistentDataContainer().set(KENNUNG, PersistentDataType.STRING, f.id());
            neu.setAI(false);
            neu.setInvulnerable(true);
            neu.setSilent(true);
            neu.setCollidable(false);
            neu.setRemoveWhenFarAway(false);
            neu.setCanPickupItems(false);
            neu.setRecipes(new ArrayList<>());
            neu.customName(Component.text(f.name()));
            neu.setCustomNameVisible(true);
            beruf(neu, f);
            neu.setRotation(f.blick(), 0.0F);
        });
        gestellt.put(f.id(), v);
        return true;
    }

    private void beruf(Villager v, Figurenliste.Figur f) {
        try {
            Villager.Profession beruf = RegistryAccess.registryAccess()
                    .getRegistry(RegistryKey.VILLAGER_PROFESSION)
                    .get(NamespacedKey.minecraft(f.beruf()));
            Villager.Type typ = RegistryAccess.registryAccess()
                    .getRegistry(RegistryKey.VILLAGER_TYPE)
                    .get(NamespacedKey.minecraft(f.typ()));
            if (beruf != null) {
                v.setProfession(beruf);
                // Ohne Stufe verliert ein Dorfbewohner seinen Beruf wieder.
                v.setVillagerLevel(Math.max(1, v.getVillagerLevel()));
                v.setVillagerExperience(1);
            } else {
                protokoll.warning("Figur " + f.id() + ": Beruf " + f.beruf()
                        + " gibt es im Spiel nicht.");
            }
            if (typ != null) {
                v.setVillagerType(typ);
            } else {
                protokoll.warning("Figur " + f.id() + ": Typ " + f.typ()
                        + " gibt es im Spiel nicht.");
            }
        } catch (RuntimeException fehler) {
            protokoll.warning("Figur " + f.id() + ": Beruf/Typ nicht gesetzt - "
                    + fehler.getClass().getSimpleName());
        }
    }

    /** Beim Abschalten (und vor dem Neustellen): alle weg. */
    void beende() {
        for (Villager v : gestellt.values()) {
            if (v != null && v.isValid()) {
                v.remove();
            }
        }
        gestellt.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimLaden(EntitiesLoadEvent ereignis) {
        for (Entity wesen : ereignis.getEntities()) {
            if (istFigur(wesen) && !gestellt.containsValue(wesen)) {
                wesen.remove();
            }
        }
        for (Figurenliste.Figur f : alle()) {
            if ((f.x() >> 4) == ereignis.getChunk().getX()
                    && (f.z() >> 4) == ereignis.getChunk().getZ()
                    && ereignis.getWorld().equals(weltVon.apply(f.welt()))) {
                stelle(f);
            }
        }
    }

    /** Rechtsklick - BEIDE Haende abgebrochen, geoeffnet nur fuer die Haupthand. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void beimKlicken(PlayerInteractEntityEvent ereignis) {
        if (!istFigur(ereignis.getRightClicked())) {
            return;
        }
        ereignis.setCancelled(true);
        if (ereignis.getHand() != EquipmentSlot.HAND) {
            return;
        }
        String id = ereignis.getRightClicked().getPersistentDataContainer()
                .get(KENNUNG, PersistentDataType.STRING);
        Figurenliste.Figur f = id == null ? null : figur(id);
        if (f != null) {
            klick.accept(ereignis.getPlayer(), f);
        }
    }

    /** Der Klick "an" eine Stelle des Wesens - abgebrochen, geoeffnet wird oben. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void beimKlickenAn(PlayerInteractAtEntityEvent ereignis) {
        if (istFigur(ereignis.getRightClicked())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void beimAnleinen(PlayerLeashEntityEvent ereignis) {
        if (istFigur(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimSchaden(EntityDamageEvent ereignis) {
        if (istFigur(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * DIE ZIELSPERRE [13.12.2026, R49 Bahn B]: Kein Wesen nimmt eine Figur ins Ziel -
     * Pluenderer und Verwuester eines Ueberfalls, Gefolge eines Bosses, kuenftige Gegner.
     * Die Unverwundbarkeit ({@link #beimSchaden}) bleibt der Grundschutz; diese Sperre
     * nimmt ihr den Anlass. Auf HIGHEST: gefragt wird das Ziel, das nach allen anderen
     * Zuhoerern steht. Die Unterart fuer lebende Ziele teilt die Hoererliste.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimZielen(EntityTargetEvent ereignis) {
        if (zielIstFigur(ereignis.getTarget())) {
            ereignis.setCancelled(true);
        }
    }

    /** Ob dieses Ziel eine Figur ist - null (kein Ziel, Ziel verloren) ist keine. */
    static boolean zielIstFigur(Entity ziel) {
        return ziel != null && istFigur(ziel);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void beimUmwandeln(EntityTransformEvent ereignis) {
        if (istFigur(ereignis.getEntity())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void beimEinsteigen(VehicleEnterEvent ereignis) {
        if (istFigur(ereignis.getEntered())) {
            ereignis.setCancelled(true);
        }
    }
}
