package de.freimarken.paper;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;

/**
 * Das Wesenbuch [D40, Teil 12c Rollback]: WESEN, die das Blockbuch nicht kennt, werden
 * PROTOKOLLIERT - ein zahmes Tier, das ein Fremder toetet, ein Ruestungsstaender, den ein
 * Spieler zerschlaegt, ein Rahmen oder Gemaelde, das ein Spieler abnimmt.
 *
 * <p><b>Nur protokolliert, nicht zurueckgerollt</b>, und das ist die Entscheidung: Ein Wesen
 * traegt Inhalt (Rahmen mit Karte, Staender mit Ruestung, Tier mit Namen, Zustand und
 * Besitzer). Es wiederzubeleben hiesse, diesen Inhalt zu erfinden oder zu verdoppeln - der
 * fallengelassene Gegenstand liegt ja schon in der Welt. Der Moderator liest die Zeile im
 * Serverprotokoll und entscheidet.
 *
 * <p>MONITOR, ignoreCancelled: Nur was wirklich geschah, steht im Protokoll.
 */
final class Wesenbuch implements Listener {

    private final Logger protokoll;
    private final Function<UUID, String> namen;

    Wesenbuch(Logger protokoll, Function<UUID, String> namen) {
        if (protokoll == null || namen == null) {
            throw new IllegalArgumentException("Das Wesenbuch braucht Protokoll und Namen");
        }
        this.protokoll = protokoll;
        this.namen = namen;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimTod(EntityDeathEvent ereignis) {
        LivingEntity wesen = ereignis.getEntity();
        Player taeter = taeterVon(ereignis);
        if (taeter == null) {
            return;
        }
        UUID besitzer = null;
        if (wesen instanceof Tameable zahm && zahm.isTamed()) {
            besitzer = zahm.getOwnerUniqueId();
        } else if (!(wesen instanceof ArmorStand)) {
            return;
        }
        zeile(taeter.getName(), taeter.getUniqueId(), wesen.getType().name().toLowerCase(java.util.Locale.ROOT),
                besitzer, ort(wesen.getLocation())).ifPresent(protokoll::info);
    }

    /**
     * Wer getoetet hat: zuerst die Ursache des Schadens, dann {@code getKiller()}.
     *
     * <p>Die Ursache zuerst, denn ein Ruestungsstaender setzt beim Zerschlagen keinen
     * "zuletzt verletzt von"-Spieler - {@code getKiller()} ist dort leer, und ohne diese
     * Reihenfolge stuende kein zerschlagener Staender im Protokoll. Der Rueckfall bleibt
     * fuer den Wolf, der fuer seinen Besitzer toetet (Ursache ist dann der Wolf).
     */
    static Player taeterVon(EntityDeathEvent ereignis) {
        org.bukkit.damage.DamageSource quelle = ereignis.getDamageSource();
        if (quelle != null && quelle.getCausingEntity() instanceof Player spieler) {
            return spieler;
        }
        return ereignis.getEntity().getKiller();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimAbnehmen(HangingBreakByEntityEvent ereignis) {
        Entity wer = ereignis.getRemover();
        if (!(wer instanceof Player spieler)) {
            return;
        }
        Hanging ding = ereignis.getEntity();
        zeile(spieler.getName(), spieler.getUniqueId(), ding.getType().name().toLowerCase(java.util.Locale.ROOT),
                null, ort(ding.getLocation())).ifPresent(protokoll::info);
    }

    /**
     * Die Protokollzeile - oder leer, wenn der Besitzer sein eigenes Tier toetet.
     *
     * @param besitzer der Besitzer eines zahmen Tiers, sonst {@code null}
     */
    Optional<String> zeile(String taeter, UUID taeterKennung, String art, UUID besitzer,
                           String ort) {
        if (besitzer != null && besitzer.equals(taeterKennung)) {
            return Optional.empty();
        }
        String wem = besitzer == null ? "" : " (zahm, Besitzer " + namen.apply(besitzer) + ")";
        return Optional.of("Wesenbuch: " + taeter + " (" + taeterKennung + ") - " + art + wem
                + " bei " + ort + ".");
    }

    private static String ort(Location wo) {
        return (wo.getWorld() == null ? "?" : wo.getWorld().getName()) + " " + wo.getBlockX()
                + " " + wo.getBlockY() + " " + wo.getBlockZ();
    }
}
