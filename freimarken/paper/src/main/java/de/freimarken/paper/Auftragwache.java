package de.freimarken.paper;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Der Beitrittshinweis des Auftragsbretts [09.12.2026, A10]: beim Beitritt liest der Geber,
 * was waehrend seiner Abwesenheit geliefert wurde oder ablief - EINMAL. Lesen, Senden und
 * Vermerken stehen in {@link Auftragmenue#liefereHinweise}; diese Wache ruft nur. MONITOR
 * wie die Haushinweiswache: Sie aendert nichts am Ereignis.
 *
 * <p>Beim Verlassen [A11, last-4] vergisst das Menue den halben Entwurf des Spielers.
 */
final class Auftragwache implements Listener {

    private final Auftragmenue menue;

    Auftragwache(Auftragmenue menue) {
        if (menue == null) {
            throw new IllegalArgumentException("Die Auftragwache braucht das Auftragmenue");
        }
        this.menue = menue;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        menue.liefereHinweise(ereignis.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimVerlassen(PlayerQuitEvent ereignis) {
        menue.vergiss(ereignis.getPlayer().getUniqueId());
    }
}
