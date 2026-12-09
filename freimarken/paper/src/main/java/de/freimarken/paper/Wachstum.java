package de.freimarken.paper;

import de.freimarken.kern.Kettensuche;
import de.freimarken.kern.Wachstumsregel;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockGrowEvent;

/**
 * Der EINE Wachstumsschub [08.12.2026, J4a] - Giesskanne und Erntesegen rufen beide
 * {@link #schub}. Die Auswahl faellt in {@link Wachstumsregel}; hier wird je Pflanze
 * gefragt und gesetzt.
 *
 * <p>Je Pflanze zuerst die Bauwache (dieselbe Frage wie Setzen und Abbauen: fremde
 * Parzelle, Insel, Freistadt-Grundstueck bleiben unberuehrt), dann ein
 * {@link BlockGrowEvent}; nur wenn es nicht abgebrochen ist, waechst die Pflanze. Geld:
 * Saatgut traegt keine Marke, die reife Ernte zahlt wie nach Knochenmehl - kein neuer Weg.
 * Ausnahme Netherwarze (Knochenmehl wirkt dort nicht): darum nicht in der Vorgabe-Liste,
 * nur wenn der Betreiber sie selbst eintraegt (Wachstumsregel.VORGABE_SCHUB).
 */
final class Wachstum {

    private final BiPredicate<Player, Location> darf;
    private final Predicate<BlockGrowEvent> erlaubt;

    /**
     * @param darf    ob er an diesem Ort BAUEN duerfte (die Schutzwache)
     * @param erlaubt ruft das Ereignis aus und sagt, ob es NICHT abgebrochen wurde
     */
    Wachstum(BiPredicate<Player, Location> darf, Predicate<BlockGrowEvent> erlaubt) {
        if (darf == null || erlaubt == null) {
            throw new IllegalArgumentException("Der Wachstumsschub braucht Bauwache und Ruf");
        }
        this.darf = darf;
        this.erlaubt = erlaubt;
    }

    /**
     * Hebt die Pflanzen um die Mitte - gibt zurueck, wie viele gewachsen sind.
     *
     * @param stufen 0 = reif
     */
    int schub(Player wer, Location mitte, int radius, int stufen, List<String> pflanzen) {
        World welt = mitte.getWorld();
        if (welt == null) {
            return 0;
        }
        List<Wachstumsregel.Schub> ziele = Wachstumsregel.auswahl(
                new Kettensuche.Ort(mitte.getBlockX(), mitte.getBlockY(), mitte.getBlockZ()),
                radius, stufen, feld(welt), new HashSet<>(pflanzen));
        return wende(ziele,
                s -> darf.test(wer, new Location(welt, s.ort().x(), s.ort().y(), s.ort().z())),
                s -> wachse(welt.getBlockAt(s.ort().x(), s.ort().y(), s.ort().z()),
                        s.neuesAlter()));
    }

    /**
     * Die Reihenfolge je Pflanze - pruefbar: erst die Bauwache, dann das Ereignis. Was die
     * Bauwache verbietet, ruft kein Ereignis.
     */
    static int wende(List<Wachstumsregel.Schub> ziele, Predicate<Wachstumsregel.Schub> darf,
                     Predicate<Wachstumsregel.Schub> wachse) {
        int n = 0;
        for (Wachstumsregel.Schub s : ziele) {
            if (darf.test(s) && wachse.test(s)) {
                n++;
            }
        }
        return n;
    }

    /** Ein Block waechst - nur, wenn niemand das Ereignis abbricht. */
    private boolean wachse(Block block, int alter) {
        BlockState neu = block.getState();
        if (!(neu.getBlockData() instanceof Ageable a)) {
            return false;
        }
        a.setAge(alter);
        neu.setBlockData(a);
        if (!erlaubt.test(new BlockGrowEvent(block, neu))) {
            return false;
        }
        neu.update(true, false);
        return true;
    }

    private static Wachstumsregel.Feld feld(World welt) {
        return new Wachstumsregel.Feld() {
            @Override
            public String material(int x, int y, int z) {
                if (y < welt.getMinHeight() || y >= welt.getMaxHeight()) {
                    return "air";
                }
                return welt.getBlockAt(x, y, z).getType().name().toLowerCase(Locale.ROOT);
            }

            @Override
            public int alter(int x, int y, int z) {
                BlockData d = welt.getBlockAt(x, y, z).getBlockData();
                return d instanceof Ageable a ? a.getAge() : 0;
            }

            @Override
            public int hoechstesAlter(int x, int y, int z) {
                BlockData d = welt.getBlockAt(x, y, z).getBlockData();
                return d instanceof Ageable a ? a.getMaximumAge() : 0;
            }
        };
    }
}
