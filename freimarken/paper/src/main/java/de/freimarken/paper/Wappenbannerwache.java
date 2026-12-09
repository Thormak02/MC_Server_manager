package de.freimarken.paper;

import org.bukkit.block.BlockState;
import org.bukkit.block.TileState;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Die Marke eines Wappenbanners ueberlebt Setzen und Abbauen [09.12.2026, A12, Pruefer 11
 * Befund 2]. Vanilla kopiert beim Abbau eines Banners nur feste Komponenten (Muster, Name),
 * custom_data nicht - ohne diese Wache kaeme das Banner ohne Marke zurueck, und die
 * Kopiersperre der Werkstattwache ({@link Wappenbanner#istWappenbanner}) griffe nicht mehr.
 *
 * <p>Beim Setzen geht die Marke ins PDC des Bannerblocks, beim Abbau (BlockDropItemEvent)
 * zurueck an den fallenden Gegenstand. Geschrieben wird nur ueber
 * {@link Wappenbanner#markiere} (eine Stelle). Andere Abbauwege (Explosion, Kolben, Wegfall
 * des Halteblocks) loesen kein BlockDropItemEvent aus - am Probeserver messen (A12 Offen).
 */
final class Wappenbannerwache implements Listener {

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimSetzen(BlockPlaceEvent ereignis) {
        ItemStack hand = ereignis.getItemInHand();
        ItemMeta meta = hand.getItemMeta();
        String marke = meta == null ? null : Wappenbanner.markeAus(
                meta.getPersistentDataContainer());
        if (!Wappenbanner.istWappenbanner(hand.getType().getKey().getKey(), marke)) {
            return;
        }
        if (ereignis.getBlockPlaced().getState() instanceof TileState block) {
            Wappenbanner.markiere(block.getPersistentDataContainer(), marke);
            block.update(true, false);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimAbbau(BlockDropItemEvent ereignis) {
        BlockState zustand = ereignis.getBlockState();
        if (!(zustand instanceof TileState)) {
            return;
        }
        for (Item fallend : ereignis.getItems()) {
            ItemStack stueck = fallend.getItemStack();
            ItemMeta meta = stueck.getItemMeta();
            if (Wappenbanner.markeVomBlock(zustand, stueck.getType().getKey().getKey(), meta)) {
                stueck.setItemMeta(meta);
                fallend.setItemStack(stueck);
            }
        }
    }
}
