package de.freimarken.paper;

import de.freimarken.kern.Blockort;
import de.freimarken.kern.Truhenzaehlung;
import de.freimarken.kern.Truhenzeile;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.ChestBoat;
import org.bukkit.entity.ChestedHorse;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.minecart.HopperMinecart;
import org.bukkit.entity.minecart.StorageMinecart;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * Die Wache ueber Behaelterinhalte - das Truhenbuch des Blockbuchs [12.12.2026, G42].
 *
 * <p><b>Gebuendelt je Oeffnen:</b> Beim Oeffnen eines Block-Behaelters (Truhe,
 * Doppeltruhe, Fass, Shulkerkiste, Ofen, Trichter, Spender ...) zaehlt die Wache den
 * Inhalt je Gestalt, beim Schliessen noch einmal; der Unterschied
 * ({@link Truhenzaehlung}) wird je Gestalt EINE Zeile. Kein Hoerer an jedem Klick.
 *
 * <p><b>Nicht doppelt:</b> Kistenshop-Handel und andere Plugin-Buchungen oeffnen keine
 * Behaelteransicht - der Kaeufer klickt das Schild, das Plugin bewegt die Ware und
 * schreibt ins Buchungsbuch. Eigene Menues des Plugins haben keinen Block als Halter
 * und fallen hier heraus. Die Endertruhe gehoert dem Spieler, nicht dem Block.
 *
 * <p><b>Unsichere Zuordnung [G42-Behebung]:</b> Bewegt ausser dem Schliessenden noch
 * etwas anderes Ware, solange die Ansicht offen ist (zweiter Betrachter, Trichter, Ofen
 * oder Braustand im Takt, Kistenshop-Kauf, Werfer), saehe der Unterschied aus wie seine
 * Tat. Darum wird eine Sitzung als unsicher markiert, wenn (a) beim Oeffnen oder
 * Schliessen noch jemand dieselbe Ansicht offen hat, (b) ein Trichter-Umzug
 * (InventoryMoveItemEvent) den Behaelter beruehrt, oder (c) die Aenderung des Behaelters
 * nicht spiegelbildlich im Inventar des Spielers (mit Cursor) auftaucht - (c) faengt
 * auch Ofen, Braustand und Kistenshop, ohne dass sie einzeln bekannt sein muessen. Die
 * Zeilen unsicherer Sitzungen tragen {@link Truhenzeile#UNSICHER} vor der Ware; der
 * Rueckweg legt solche Entnahmen NIE zurueck, er meldet sie nur. Wird der Behaelter
 * waehrend des Oeffnens abgebaut, schreibt die Wache nichts (der Abbau steht im
 * Blockbuch).
 *
 * <p><b>Behaelter-Wesen [A43]:</b> Lore mit Truhe/Trichter, Kiste-Boot und Esel, Maultier
 * oder Lama mit Truhe werden ebenso gezaehlt, am Block, auf dem das Wesen beim Oeffnen
 * stand. Ihre Zeilen sind immer unsicher: Der Rueckweg meldet sie nur, denn das Wesen
 * bewegt sich, und eine Rueckgabe an den alten Ort waere nicht dupe-sicher.
 * [A43-Behebung] Auch ein Wesen, das waehrend der offenen Ansicht verschwindet, schreibt
 * seine Zeilen (unsicher); wer eine Lore oder ein Kiste-Boot zerschlaegt, bekommt den
 * Inhalt als Entnahme (unsicher) - der Inhalt faellt heraus und waere sonst spurlos.
 */
final class Behaelterwache implements Listener {

    /** {@code wesen} ist der Behaelter-Wesen (Lore, Esel ...) oder {@code null} [A43]. */
    private record Sitzung(Blockort ort, Material art, Inventory inventar,
                           Map<String, Integer> vorher, Map<String, String> waren,
                           Map<String, Integer> spielerVorher, Entity wesen) {
    }

    private final Blockbuch buch;
    private final Clock uhr;
    private final Map<UUID, Sitzung> offen = new HashMap<>();
    private final Set<UUID> unsicher = new HashSet<>();

    Behaelterwache(Blockbuch buch, Clock uhr) {
        if (buch == null || uhr == null) {
            throw new IllegalArgumentException("Buch und Uhr sind Pflicht");
        }
        this.buch = buch;
        this.uhr = uhr;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void beimOeffnen(InventoryOpenEvent ereignis) {
        if (!(ereignis.getPlayer() instanceof Player spieler)) {
            return;
        }
        Inventory inventar = ereignis.getInventory();
        Block block = behaelterblock(inventar);
        Entity wesen = block == null ? behaelterwesen(inventar) : null;
        if (block == null && wesen == null) {
            return;
        }
        Block stelle = block != null ? block : wesen.getLocation().getBlock();
        Map<String, String> waren = new HashMap<>();
        Blockort ort = new Blockort(stelle.getWorld().key().asString(), stelle.getX(),
                stelle.getY(), stelle.getZ());
        UUID wer = spieler.getUniqueId();
        unsicher.remove(wer);
        offen.put(wer, new Sitzung(ort, stelle.getType(), inventar, zaehle(inventar, waren),
                waren, zaehleSpieler(spieler, waren), wesen));
        if (andereSehen(inventar, wer) || offen.values().stream()
                .filter(andere -> andere.ort().equals(ort)).count() > 1) {
            markiere(ort);
        }
    }

    /** Ein Trichter (oder Werfer in einen Behaelter) beruehrt eine offene Ansicht. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void beimUmzug(InventoryMoveItemEvent ereignis) {
        if (buch.trichterAn()) {
            saugt(ereignis);
        }
        if (offen.isEmpty()) {
            return;
        }
        markiere(ereignis.getSource());
        markiere(ereignis.getDestination());
    }

    /**
     * Ein Trichter oder eine Trichterlore SAUGT aus einem Lagerbehaelter [A43n, Variante A].
     *
     * <p>Nur das Saugen (der Trichter ist der Ausloeser und das Ziel), nur aus Truhe, Fass
     * und Shulkerkiste - nicht Trichter zu Trichter, nicht Ofen und Werfer, nicht das
     * Einfuellen. Das nimmt den Grossteil der Sortieranlagen heraus. Der Setzer des
     * Trichters steht im Blockbuch; hier steht der Behaelter, die Ware und die Menge,
     * gebuendelt je Fenster ({@link Blockbuch#sammleTrichter}).
     */
    private void saugt(InventoryMoveItemEvent ereignis) {
        Inventory ziel = ereignis.getDestination();
        if (ereignis.getInitiator() != ziel || ziel.getType() != InventoryType.HOPPER) {
            return;
        }
        Inventory quelle = ereignis.getSource();
        if (!LAGER.contains(quelle.getType().name())) {
            return;
        }
        Block block = behaelterblock(quelle);
        if (block == null) {
            return;
        }
        // Das Ereignis kommt VOR dem Einfuegen und bleibt ungebrochen, wenn der Trichter
        // die Ware nicht aufnimmt (voll, fremde Teilstapel) - dann legt der Server sie
        // zurueck. Ohne diesen Riegel zaehlte jeder Versuch als Entnahme [A43n-Behebung].
        ItemStack ware = ereignis.getItem();
        if (!nimmtAuf(ziel.getStorageContents(), ware)) {
            return;
        }
        buch.sammleTrichter(uhr.instant(), new Blockort(block.getWorld().key().asString(),
                block.getX(), block.getY(), block.getZ()), ware);
    }

    /**
     * Ob einer der Plaetze die Ware noch aufnimmt: ein leerer, oder einer mit derselben
     * Ware, der nicht voll ist [A43n-Behebung]. Sonst scheitert das Einfuegen, und es
     * hat nichts den Behaelter verlassen.
     */
    static boolean nimmtAuf(ItemStack[] plaetze, ItemStack ware) {
        for (ItemStack platz : plaetze) {
            if (platz == null || platz.getType().isAir()
                    || platz.getAmount() < platz.getMaxStackSize() && platz.isSimilar(ware)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Die Lagerbehaelter, aus denen ein saugender Trichter erfasst wird [A43n] - als NAMEN:
     * {@code InventoryType} laesst sich ohne Server nicht laden, und ein Feld davon
     * risse die ganze Klasse in jeder Probe mit.
     */
    static final Set<String> LAGER = Set.of("CHEST", "BARREL", "SHULKER_BOX");

    // === Rahmen und Ruestungsstaender [A43n] ===============================
    //
    // Zerstoeren und Entnehmen durch Spieler, als Truhenzeilen am Block des Wesens und
    // IMMER unsicher: Der Gegenstand faellt heraus (Rahmen, Abbau) oder landet in der
    // Hand (Ruestungsstaender) - ein Rueckweg legte ihn ein zweites Mal hin (Dupe). Die
    // Ereignisse sind dieselben wie im Wesenbuch (Serverprotokoll).

    /** Ein Spieler schlaegt einen Gegenstand aus einem Rahmen. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void beimRahmenschlag(EntityDamageByEntityEvent ereignis) {
        if (!(ereignis.getEntity() instanceof ItemFrame rahmen)) {
            return;
        }
        UUID wer = spielerHinter(ereignis.getDamager());
        if (wer != null) {
            merkeWesenware(wer, rahmen, rahmen.getItem(), -1);
        }
    }

    /** Ein Spieler nimmt einen Rahmen oder ein Bild ab - samt Inhalt des Rahmens. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void beimAbhaengen(HangingBreakByEntityEvent ereignis) {
        UUID wer = spielerHinter(ereignis.getRemover());
        if (wer == null) {
            return;
        }
        Hanging ding = ereignis.getEntity();
        if (ding instanceof ItemFrame rahmen) {
            merkeWesenware(wer, ding, rahmen.getItem(), -1);
        }
        Material selbst = Material.matchMaterial(ding.getType().name());
        if (selbst != null && selbst.isItem()) {
            merkeWesenware(wer, ding, new ItemStack(selbst), -1);
        }
    }

    /** Ein Spieler nimmt vom Ruestungsstaender oder legt etwas darauf. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void beimStaendergriff(PlayerArmorStandManipulateEvent ereignis) {
        UUID wer = ereignis.getPlayer().getUniqueId();
        merkeWesenware(wer, ereignis.getRightClicked(), ereignis.getArmorStandItem(), -1);
        merkeWesenware(wer, ereignis.getRightClicked(), ereignis.getPlayerItem(), 1);
    }

    /** Ein Spieler zerschlaegt einen Ruestungsstaender - alles, was herausfaellt. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void beimStaenderende(EntityDeathEvent ereignis) {
        if (!(ereignis.getEntity() instanceof ArmorStand staender)) {
            return;
        }
        Player taeter = Wesenbuch.taeterVon(ereignis);
        if (taeter == null) {
            return;
        }
        for (ItemStack fall : ereignis.getDrops()) {
            merkeWesenware(taeter.getUniqueId(), staender, fall, -1);
        }
    }

    /** Der Spieler hinter einem Schlag - auch hinter einem Pfeil; sonst {@code null}. */
    private static UUID spielerHinter(Entity wer) {
        if (wer instanceof Player spieler) {
            return spieler.getUniqueId();
        }
        if (wer instanceof Projectile geschoss
                && geschoss.getShooter() instanceof Player schuetze) {
            return schuetze.getUniqueId();
        }
        return null;
    }

    /** Eine unsichere Zeile fuer einen Gegenstand an einem Wesen [A43n]. */
    private void merkeWesenware(UUID wer, Entity wesen, ItemStack ware, int richtung) {
        if (ware == null || ware.getType().isAir() || ware.getAmount() < 1) {
            return;
        }
        buch.merke(Truhenzeile.neu(uhr.instant(), wer, wesenort(wesen),
                Truhenzeile.unsicher(ware.getType().getKey().toString()), gestalt(ware),
                richtung * ware.getAmount()));
    }

    private void markiere(Inventory inventar) {
        Block block = behaelterblock(inventar);
        if (block != null) {
            markiere(new Blockort(block.getWorld().key().asString(), block.getX(),
                    block.getY(), block.getZ()));
        }
    }

    /** Jede offene Sitzung an diesem Ort wird unsicher. */
    private void markiere(Blockort ort) {
        for (Map.Entry<UUID, Sitzung> eintrag : offen.entrySet()) {
            if (eintrag.getValue().ort().equals(ort)) {
                unsicher.add(eintrag.getKey());
            }
        }
    }

    private static boolean andereSehen(Inventory inventar, UUID wer) {
        for (HumanEntity betrachter : inventar.getViewers()) {
            if (!betrachter.getUniqueId().equals(wer)) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void beimSchliessen(InventoryCloseEvent ereignis) {
        UUID wer = ereignis.getPlayer().getUniqueId();
        Sitzung sitzung = offen.remove(wer);
        boolean zweifel = unsicher.remove(wer);
        if (sitzung == null || ereignis.getInventory() != sitzung.inventar()) {
            return;
        }
        schreibe(wer, ereignis.getPlayer(), sitzung, zweifel);
    }

    /**
     * Wer eine Lore oder ein Kiste-Boot zerschlaegt, nimmt den ganzen Inhalt [A43-Behebung]:
     * Er faellt heraus. Offene Ansichten auf das Wesen schliesst die Wache vorher ab (ihre
     * Aenderung bis jetzt), damit der herausfallende Inhalt nicht doppelt steht. Ohne
     * Spieler als Verursacher (Lava, Kaktus) gibt es keinen Taeter und keine Zeile.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void beimZerstoeren(VehicleDestroyEvent ereignis) {
        if (!(ereignis.getVehicle() instanceof InventoryHolder halter)) {
            return;
        }
        Inventory inventar = halter.getInventory();
        if (behaelterwesen(inventar) == null) {
            return;
        }
        for (HumanEntity betrachter : new ArrayList<>(inventar.getViewers())) {
            UUID wer = betrachter.getUniqueId();
            Sitzung sitzung = offen.get(wer);
            if (sitzung != null && sitzung.inventar() == inventar) {
                offen.remove(wer);
                schreibe(wer, betrachter, sitzung, unsicher.remove(wer));
            }
        }
        if (!(ereignis.getAttacker() instanceof Player taeter)) {
            return;
        }
        Map<String, String> waren = new HashMap<>();
        Map<String, Integer> inhalt = zaehle(inventar, waren);
        Blockort ort = wesenort(ereignis.getVehicle());
        for (Map.Entry<String, Integer> eintrag : inhalt.entrySet()) {
            buch.merke(Truhenzeile.neu(uhr.instant(), taeter.getUniqueId(), ort,
                    Truhenzeile.unsicher(waren.getOrDefault(eintrag.getKey(), "unbekannt")),
                    eintrag.getKey(), -eintrag.getValue()));
        }
    }

    private static Blockort wesenort(Entity wesen) {
        Block stelle = wesen.getLocation().getBlock();
        return new Blockort(stelle.getWorld().key().asString(), stelle.getX(), stelle.getY(),
                stelle.getZ());
    }

    /** Die Aenderung einer Sitzung als Zeilen - beim Schliessen oder beim Zerschlagen. */
    private void schreibe(UUID wer, HumanEntity spieler, Sitzung sitzung, boolean zweifel) {
        if (sitzung.wesen() != null) {
            // Behaelter-Wesen [A43]: Nur melden, nie zurueckrollen - es faehrt oder laeuft
            // weg, und am alten Ort koennte inzwischen eine fremde Truhe stehen. Darum
            // gilt jede Zeile als unsicher; der Rueckweg meldet unsichere nur. Auch ein
            // verschwundenes Wesen (zerschlagen, gestorben) schreibt [A43-Behebung] -
            // dupe-frei, weil unsichere Zeilen nie zurueckrollen.
            zweifel = true;
        } else {
            Block block = behaelterblock(sitzung.inventar());
            if (block == null || block.getType() != sitzung.art()) {
                return;
            }
        }
        Map<String, Integer> aenderung = Truhenzaehlung.unterschied(sitzung.vorher(),
                zaehle(sitzung.inventar(), sitzung.waren()));
        if (zweifel || andereSehen(sitzung.inventar(), wer)
                || !stimmig(aenderung, sitzung.spielerVorher(),
                        zaehleSpieler(spieler, sitzung.waren()))) {
            markiere(sitzung.ort());
            zweifel = true;
        }
        for (Map.Entry<String, Integer> eintrag : aenderung.entrySet()) {
            String ware = sitzung.waren().getOrDefault(eintrag.getKey(), "unbekannt");
            buch.merke(Truhenzeile.neu(uhr.instant(), wer, sitzung.ort(),
                    zweifel ? Truhenzeile.unsicher(ware) : ware,
                    eintrag.getKey(), eintrag.getValue()));
        }
    }

    /**
     * {@code true}, wenn jede Aenderung des Behaelters spiegelbildlich im Inventar des
     * Spielers steht (was der Truhe fehlt, hat er; was sie mehr hat, fehlt ihm). Sonst
     * hat noch etwas anderes mitgewirkt - die Zuordnung ist unsicher.
     */
    static boolean stimmig(Map<String, Integer> truhenAenderung,
                           Map<String, Integer> spielerVorher,
                           Map<String, Integer> spielerNachher) {
        for (Map.Entry<String, Integer> eintrag : truhenAenderung.entrySet()) {
            int spieler = spielerNachher.getOrDefault(eintrag.getKey(), 0)
                    - spielerVorher.getOrDefault(eintrag.getKey(), 0);
            if (eintrag.getValue() + spieler != 0) {
                return false;
            }
        }
        return true;
    }

    /** Das Inventar des Spielers samt Cursor, je Gestalt. */
    private static Map<String, Integer> zaehleSpieler(HumanEntity spieler,
                                                      Map<String, String> waren) {
        Map<String, Integer> zaehlung = zaehle(spieler.getInventory(), waren);
        ItemStack cursor = spieler.getItemOnCursor();
        if (cursor != null && !cursor.getType().isAir() && cursor.getAmount() > 0) {
            zaehlung.merge(gestalt(cursor), cursor.getAmount(), Integer::sum);
        }
        return zaehlung;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void beimGehen(PlayerQuitEvent ereignis) {
        offen.remove(ereignis.getPlayer().getUniqueId());
        unsicher.remove(ereignis.getPlayer().getUniqueId());
    }

    /**
     * Der Ort, unter dem das Truhenbuch einen Block fuehrt [A43]: bei einer Doppeltruhe
     * die linke Haelfte (wie {@link #behaelterblock}), sonst der Block selbst. EINE
     * Stelle fuer die Wache, die Anzeige am Ort und den Kastenrand des Rueckwegs - wer
     * auf die rechte Haelfte blickt, sieht dieselben Zeilen wie an der linken.
     */
    static Blockort truhenort(Block block) {
        Block halter = block;
        if (block.getState(false) instanceof Container behaelter) {
            Block links = behaelterblock(behaelter.getInventory());
            if (links != null) {
                halter = links;
            }
        }
        return new Blockort(halter.getWorld().key().asString(), halter.getX(),
                halter.getY(), halter.getZ());
    }

    /**
     * Alle Orte, unter denen Truhenzeilen dieses Blocks stehen koennen [A43-Behebung]: der
     * Truhenort (linke Haelfte), der Block selbst und bei einer Doppeltruhe auch die
     * rechte Haelfte. Eine Truhe, die erst NACH einem Diebstahl zur rechten Haelfte wurde,
     * fuehrt ihre alten Zeilen unter dem eigenen Ort - die Anzeige am Ort und der
     * Kastenrand des Rueckwegs fragen darum alle Haelften.
     */
    static List<Blockort> haelften(Block block) {
        List<Blockort> orte = new ArrayList<>();
        orte.add(truhenort(block));
        Blockort selbst = new Blockort(block.getWorld().key().asString(), block.getX(),
                block.getY(), block.getZ());
        if (!orte.contains(selbst)) {
            orte.add(selbst);
        }
        if (block.getState(false) instanceof Container behaelter
                && behaelter.getInventory().getHolder(false) instanceof DoubleChest doppel
                && doppel.getRightSide() instanceof BlockInventoryHolder rechts) {
            Block r = rechts.getBlock();
            Blockort rechtsOrt = new Blockort(r.getWorld().key().asString(), r.getX(),
                    r.getY(), r.getZ());
            if (!orte.contains(rechtsOrt)) {
                orte.add(rechtsOrt);
            }
        }
        return orte;
    }

    /** Die Zeilen mehrerer Orte zusammen, neueste zuerst, hoechstens {@code anzahl}. */
    static List<Truhenzeile> zusammen(List<List<Truhenzeile>> teile, int anzahl) {
        List<Truhenzeile> alle = new ArrayList<>();
        for (List<Truhenzeile> teil : teile) {
            alle.addAll(teil);
        }
        alle.sort(Comparator.comparing(Truhenzeile::zeitpunkt)
                .thenComparingLong(Truhenzeile::id).reversed());
        return alle.size() > anzahl ? List.copyOf(alle.subList(0, anzahl)) : alle;
    }

    /**
     * Spielerzeilen und Trichterzeilen je mit EIGENER Grenze, dann zusammen nach Zeit
     * [A43n-Behebung]: Eine Puffertruhe mit Trichter schreibt laufend Trichterzeilen -
     * mit einer gemeinsamen Grenze fiele die aeltere Zeile des Diebs heraus.
     */
    static List<Truhenzeile> getrennt(List<List<Truhenzeile>> spieler,
                                      List<List<Truhenzeile>> trichter, int anzahl) {
        return zusammen(List.of(zusammen(spieler, anzahl), zusammen(trichter, anzahl)),
                2 * anzahl);
    }

    /**
     * Das Wesen hinter einer Ansicht, wenn es ein Behaelter ist [A43]: Lore mit Truhe oder
     * Trichter, Kiste-Boot, Esel/Maultier/Lama mit Truhe. Sonst {@code null} - Spieler,
     * Haendler und Pferde ohne Truhe fallen heraus.
     */
    static Entity behaelterwesen(Inventory inventar) {
        InventoryHolder halter = inventar.getHolder(false);
        if (halter instanceof StorageMinecart || halter instanceof HopperMinecart
                || halter instanceof ChestBoat
                || halter instanceof ChestedHorse esel && esel.isCarryingChest()) {
            return (Entity) halter;
        }
        return null;
    }

    /** Der Block hinter einer Ansicht - bei der Doppeltruhe die linke Haelfte. */
    static Block behaelterblock(Inventory inventar) {
        InventoryHolder halter = inventar.getHolder(false);
        if (halter instanceof DoubleChest doppel) {
            halter = doppel.getLeftSide();
        }
        if (halter instanceof BlockInventoryHolder behaelter) {
            return behaelter.getBlock();
        }
        return null;
    }

    /** Je Gestalt (ein Exemplar, Base64) die Stueckzahl; merkt nebenbei den Warennamen. */
    static Map<String, Integer> zaehle(Inventory inventar, Map<String, String> waren) {
        Map<String, Integer> zaehlung = new LinkedHashMap<>();
        for (ItemStack stapel : inventar.getContents()) {
            if (stapel == null || stapel.getType().isAir() || stapel.getAmount() < 1) {
                continue;
            }
            String gestalt = gestalt(stapel);
            zaehlung.merge(gestalt, stapel.getAmount(), Integer::sum);
            waren.putIfAbsent(gestalt, stapel.getType().getKey().toString());
        }
        return zaehlung;
    }

    /** Das Exemplar als Text - eine Einheit, damit gleiche Stapel gleich heissen. */
    static String gestalt(ItemStack stapel) {
        return Base64.getEncoder().encodeToString(stapel.asOne().serializeAsBytes());
    }

    /** Die Gestalt zurueck zum Exemplar (eine Einheit). */
    static ItemStack ausGestalt(String gestalt) {
        return ItemStack.deserializeBytes(Base64.getDecoder().decode(gestalt));
    }
}
