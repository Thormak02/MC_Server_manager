package de.freimarken.paper;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Beitritt und Verlassen fuer die Anzeige am Namen (Plan 15 Zeile 18a).
 *
 * <p>Beim Beitritt liest der {@link Kosmetikstand}, was der Spieler traegt, und setzt es;
 * beim Verlassen nimmt er es zurueck - das Team auf dem Haupt-Scoreboard wird gespeichert
 * und muss mit dem Spieler gehen. Beides auf MONITOR: Diese Wache entscheidet nichts,
 * sie zeigt nur, und andere sollen vorher abweisen koennen.
 *
 * <p>Ein eigener Name, denn {@code Namenswache} ist schon vergeben - sie schreibt die
 * Spielernamen fuer die Spielerseite.
 */
final class Kosmetikwache implements Listener {

    private final Kosmetikstand stand;

    Kosmetikwache(Kosmetikstand stand) {
        if (stand == null) {
            throw new IllegalArgumentException("Die Kosmetikwache braucht den Stand");
        }
        this.stand = stand;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        stand.erneuere(ereignis.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimVerlassen(PlayerQuitEvent ereignis) {
        stand.verlasse(ereignis.getPlayer());
    }
}
