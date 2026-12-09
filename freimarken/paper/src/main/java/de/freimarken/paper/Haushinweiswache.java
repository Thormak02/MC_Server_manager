package de.freimarken.paper;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Die Beitrittshinweise der Hausmiete [09.12.2026, B8]: beim Beitritt liest der Mieter
 * Sperre, Raeumung und Vertragsende, die waehrend seiner Abwesenheit geschahen - EINMAL.
 * Lesen, Senden und Vermerken stehen in {@link HausBefehle#liefereHinweise}; diese Wache
 * ruft nur. MONITOR wie die Meldewache: Sie aendert nichts am Ereignis.
 */
final class Haushinweiswache implements Listener {

    private final HausBefehle befehle;

    Haushinweiswache(HausBefehle befehle) {
        if (befehle == null) {
            throw new IllegalArgumentException("Die Haushinweiswache braucht die Hausbefehle");
        }
        this.befehle = befehle;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        befehle.liefereHinweise(ereignis.getPlayer());
    }

    /** Beim Gehen die Merker der Hausbefehle leeren [B12, last-4]. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimGehen(PlayerQuitEvent ereignis) {
        befehle.vergiss(ereignis.getPlayer().getUniqueId());
    }
}
