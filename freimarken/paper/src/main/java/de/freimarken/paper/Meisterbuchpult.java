package de.freimarken.paper;

import de.freimarken.kern.Rennstrecke;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Das Lesepult im Zunfthaus [08.12.2026, J1-Rest]: Ein Rechtsklick auf
 * {@code berufsstufen.meisterbuch} oeffnet dasselbe Meisterbuch wie der Zunftmeister.
 *
 * <p>Wie die Schmiedtheke: {@link EventPriority#LOWEST}, das Ereignis wird fuer BEIDE Haende
 * abgebrochen (das Pult oeffnet nie ein Buch, nimmt keins an), geantwortet wird nur der
 * Haupthand. Die Orte kommen aus der Welt ({@code config-altfurt.yml}) und werden NUR beim
 * Start gelesen.
 */
final class Meisterbuchpult implements Listener {

    static final String ABSCHNITT = "berufsstufen";

    /** Was der Start gelesen hat: Welt, Pult und Aushang - jedes darf fehlen. */
    record Orte(String welt, Optional<Jagdliste.Knopf> pult,
                Optional<Rennstrecke.Punkt> aushang, int kaufRadius, List<String> klagen) {
    }

    /** {@code berufsstufen.kauf-radius}: so weit vom Zunftmeister wird gekauft. */
    static final String PFAD_KAUF_RADIUS = ABSCHNITT + ".kauf-radius";
    /** Die Vorgabe des Kaufradius in Bloecken. */
    static final int VORGABE_KAUF_RADIUS = 8;

    /** Ein Ort, an dem gekauft werden darf: Weltname der config.yml und Mitte. */
    record Kaufort(String welt, int x, int y, int z) {
    }

    /**
     * Ob er nah genug an einem Kaufort steht [J2-Nachzug] - rein. Abstand in Bloecken
     * (euklidisch, bis zur Blockmitte), {@code radius} einschliesslich. KEIN Kaufort
     * (weder Zunftmeister noch Pult eingetragen): ueberall - der Startbericht sagt es.
     *
     * @param welt der Weltname der config.yml, in der er steht; {@code null} = fremde Welt
     */
    static boolean inReichweite(List<Kaufort> orte, String welt, double x, double y, double z,
                                int radius) {
        if (orte.isEmpty()) {
            return true;
        }
        for (Kaufort o : orte) {
            if (o.welt().equals(welt)) {
                double dx = x - (o.x() + 0.5);
                double dy = y - o.y();
                double dz = z - (o.z() + 0.5);
                if (dx * dx + dy * dy + dz * dz <= (double) radius * radius) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Liest {@code berufsstufen.welt}, {@code .meisterbuch} und {@code .aushang}. */
    static Orte ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        String welt = Jagdliste.welt(wurzel, ABSCHNITT + ".welt", klagen, bericht);
        Optional<Jagdliste.Knopf> pult = Optional.empty();
        ConfigurationSection block = wurzel.getConfigurationSection(ABSCHNITT);
        if (block != null && block.contains("meisterbuch", true)) {
            int[] ort = Fundliste.drei(block, ABSCHNITT, "meisterbuch", klagen);
            if (ort != null) {
                pult = Optional.of(new Jagdliste.Knopf(ort[0], ort[1], ort[2]));
            }
        }
        Optional<Rennstrecke.Punkt> aushang = Jagdliste.aushang(wurzel,
                ABSCHNITT + ".aushang", klagen);
        int radius = Jagdliste.ganz(wurzel, PFAD_KAUF_RADIUS, VORGABE_KAUF_RADIUS, 1, 64,
                klagen, bericht);
        return new Orte(welt, pult, aushang, radius, List.copyOf(klagen));
    }

    private final World welt;
    private final Jagdliste.Knopf pult;
    private final Consumer<Player> oeffne;

    /** @param pult das Pult - darf {@code null} sein, dann hoert niemand zu */
    Meisterbuchpult(World welt, Jagdliste.Knopf pult, Consumer<Player> oeffne) {
        this.welt = welt;
        this.pult = pult;
        this.oeffne = oeffne;
    }

    boolean hatPult() {
        return welt != null && pult != null;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void beimKlicken(PlayerInteractEvent ereignis) {
        if (ereignis.getAction() != Action.RIGHT_CLICK_BLOCK || !hatPult()) {
            return;
        }
        Block block = ereignis.getClickedBlock();
        if (block == null || !welt.equals(block.getWorld())
                || !pult.liegtAuf(block.getX(), block.getY(), block.getZ())) {
            return;
        }
        // ZUERST abbrechen, fuer beide Haende: Das Pult oeffnet nie ein Buch.
        ereignis.setCancelled(true);
        if (ereignis.getHand() != EquipmentSlot.HAND) {
            return;
        }
        oeffne.accept(ereignis.getPlayer());
    }
}
