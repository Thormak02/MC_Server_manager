package de.freimarken.paper;

import de.freimarken.kern.Spielerhandel;
import de.freimarken.kern.Spielerhandel.Bescheid;
import de.freimarken.kern.Spielerhandel.Posten;
import java.util.List;
import java.util.UUID;
import java.util.function.LongSupplier;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Der Klick im Handelsfenster: ERST absagen, dann auswerten. Abgesagt wird jeder, auch der in
 * den eigenen Rucksack - im Fenster liegen Kopien, und aus ihm darf nichts heraus.
 *
 * <p>{@code LOW}: nach der {@link Einsichtswache} (wer einsieht, handelt nicht), vor allen
 * anderen - ein fremdes Plugin, das Inventare sortiert, soll den Klick schon abgesagt sehen.
 */
final class Handelswache implements Listener {

    private final Handelsfenster fenster;
    private final Handelsvollzug<ItemStack> vollzug;
    private final Anfragen anfragen;
    private final Spaeter spaeter;
    private final LongSupplier uhr;

    Handelswache(Handelsfenster fenster, Handelsvollzug<ItemStack> vollzug, Anfragen anfragen,
                 Spaeter spaeter, LongSupplier uhr) {
        this.fenster = fenster;
        this.vollzug = vollzug;
        this.anfragen = anfragen;
        this.spaeter = spaeter;
        this.uhr = uhr;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimKlicken(InventoryClickEvent ereignis) {
        Handelshalter halter = Handelshalter.von(ereignis.getInventory()).orElse(null);
        if (halter == null) {
            return;
        }
        ereignis.setCancelled(true);
        if (!(ereignis.getWhoClicked() instanceof Player wer)
                || !wer.getUniqueId().equals(halter.wer())) {
            return;
        }
        // Genau diese vier: Ein schneller Doppelklick kommt als ZWEI Klicks und danach noch
        // einmal als Doppelklick.
        switch (ereignis.getClick()) {
            case LEFT, SHIFT_LEFT -> klicke(halter, wer, ereignis.getRawSlot(), true);
            case RIGHT, SHIFT_RIGHT -> klicke(halter, wer, ereignis.getRawSlot(), false);
            default -> { }
        }
    }

    private void klicke(Handelshalter halter, Player wer, int rohesFach, boolean links) {
        Spielerhandel<ItemStack> handel = halter.handel();
        UUID ich = halter.wer();
        long jetzt = uhr.getAsLong();
        Handelsfach fach = Handelsfach.von(rohesFach);
        switch (fach.art()) {
            case RUCKSACK -> {
                ItemStack stueck = wer.getInventory().getItem(fach.nummer());
                if (stueck != null && !stueck.isEmpty()) {
                    handel.lege(ich, fach.nummer(), stueck.asOne(), stueck.getAmount(), links,
                            jetzt);
                }
            }
            case POSTEN -> {
                List<Posten<ItemStack>> meine = handel.posten(ich);
                if (fach.nummer() < meine.size()) {
                    handel.nimmWeg(ich, meine.get(fach.nummer()).platz(), jetzt);
                }
            }
            case MARK -> {
                if (fach.nummer() < halter.tasten().size()) {
                    long betrag = halter.tasten().get(fach.nummer());
                    handel.mark(ich, links ? betrag : -betrag, jetzt);
                }
            }
            case BESTAETIGEN -> {
                if (handel.bestaetige(ich, jetzt) == Bescheid.BESIEGELT) {
                    // Nicht hier: Aus einem Klick heraus baut man keinen Rucksack um.
                    spaeter.in(1L, () -> vollzug.vollziehe(handel));
                }
            }
            case ABBRECHEN -> fenster.beende(handel, HandelSatz.ABGEBROCHEN);
            case NICHTS -> { }
        }
        fenster.zeichne(handel);
    }

    /** Das Ziehen ueber mehrere Faecher ist ein eigenes Ereignis. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimZiehen(InventoryDragEvent ereignis) {
        if (Handelshalter.von(ereignis.getInventory()).isPresent()) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Wer sein Fenster schliesst, bricht ab. Hier kommen auch Tod, Abmelden, Rauswurf,
     * Weltwechsel und jedes andere Fenster vorbei.
     */
    @EventHandler
    public void beimSchliessen(InventoryCloseEvent ereignis) {
        Handelshalter.von(ereignis.getInventory())
                .ifPresent(halter -> fenster.beende(halter.handel(), HandelSatz.ABGEBROCHEN));
    }

    @EventHandler
    public void beimAbmelden(PlayerQuitEvent ereignis) {
        anfragen.vergessen(ereignis.getPlayer().getUniqueId());
    }
}
