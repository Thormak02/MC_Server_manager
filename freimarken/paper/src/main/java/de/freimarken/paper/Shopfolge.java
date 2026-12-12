package de.freimarken.paper;

import de.freimarken.kern.Abholablage;
import de.freimarken.kern.Kistenshop;
import de.freimarken.kern.Shopablage;
import de.freimarken.kern.Shopabbau;
import de.freimarken.kern.Shopschild;
import de.freimarken.kern.Shopumschreibung;
import de.freimarken.kern.Zug;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;

/**
 * Die Folge eines Besitzwechsels im Spiel [I42, Nutzerentscheid 12.12.2026] - die
 * Bukkit-Seite von {@link Shopumschreibung.Folge}.
 *
 * <ul>
 *   <li>Ein umgeschriebener Shop bekommt sein Schild NEU beschriftet: Name des Neuen,
 *       Ankauf aus ({@link Shopschild#schreibe}, aus der Zeile der Ablage). Ist der Chunk
 *       nicht geladen, wird das Schild gemerkt und beim Laden nachgezogen
 *       ({@link #beimLaden}) - nur im Arbeitsspeicher; nach einem Neustart vorher bleibt
 *       der alte Text stehen (Handel und Rechte gehen ohnehin nach der Ablage).</li>
 *   <li>Ein abgebauter reiner Ankaufstand verliert sein Schild.</li>
 *   <li>Shops DRITTER auf dem Grund gehen ab wie beim Mietende ({@link Shopabbau}),
 *       Inhalt ins Abholfach des Dritten.</li>
 * </ul>
 *
 * <p>Nur im Hauptfaden (Befehl). Wirft nie: Der Besitzwechsel ist dann schon geschehen.
 */
final class Shopfolge implements Shopumschreibung.Folge, Listener {

    private final Server server;
    private final Supplier<Shopablage> shops;
    private final Abholablage fach;
    private final Zug zug;
    private final Shopabbau.Welt welt;
    private final Clock uhr;
    private final Logger protokoll;

    /** Schilder, deren Chunk beim Umschreiben nicht geladen war - je Welt und Chunk. */
    private final Map<String, List<Kistenshop>> offen = new HashMap<>();

    Shopfolge(Server server, Supplier<Shopablage> shops, Abholablage fach, Zug zug,
              Shopabbau.Welt welt, Clock uhr, Logger protokoll) {
        this.server = server;
        this.shops = shops;
        this.fach = fach;
        this.zug = zug;
        this.welt = welt;
        this.uhr = uhr;
        this.protokoll = protokoll;
    }

    @Override
    public void umgeschrieben(Kistenshop neu) {
        try {
            World w = weltVon(neu.schildWelt());
            if (w == null) {
                return;
            }
            if (!w.isChunkLoaded(neu.schildX() >> 4, neu.schildZ() >> 4)) {
                offen.computeIfAbsent(chunk(neu.schildWelt(), neu.schildX() >> 4,
                        neu.schildZ() >> 4), k -> new ArrayList<>()).add(neu);
                return;
            }
            beschrifte(w, neu);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Shopfolge: das Schild bei " + neu.schluessel()
                    + " liess sich nicht neu beschriften.", fehler);
        }
    }

    @Override
    public void abgebaut(Kistenshop alt) {
        welt.schildWeg(alt.schildWelt(), alt.schildX(), alt.schildY(), alt.schildZ());
    }

    @Override
    public void dritte(Shopumschreibung.Grund grund, UUID alt, UUID neu) {
        try {
            Shopablage ablage = shops.get();
            if (ablage == null) {
                return;
            }
            Set<UUID> ausser = new HashSet<>();
            if (alt != null) {
                ausser.add(alt);
            }
            if (neu != null) {
                ausser.add(neu);
            }
            Shopabbau.Ergebnis e = Shopabbau.baueAb(ablage, fach, zug, welt,
                    (w, x, y, z) -> grund.traegt(w, x, z), "Besitzwechsel", uhr.instant(),
                    ausser);
            if (e.abgebaut() > 0 || e.stehen() > 0) {
                protokoll.info("Besitzwechsel: " + e.abgebaut() + " Kistenshop(s) Dritter"
                        + " abgebaut, " + e.stapel() + " Stapel im Abholfach"
                        + (e.stehen() > 0 ? ", " + e.stehen() + " NICHT abgebaut" : "")
                        + ".");
            }
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Besitzwechsel: der Abbau der Kistenshops Dritter"
                    + " ist gescheitert - sie bleiben stehen.", fehler);
        }
    }

    /** Ein Chunk laedt: gemerkte Schilder nachziehen - aus der Ablage, nicht aus dem Merker. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimLaden(ChunkLoadEvent ereignis) {
        if (offen.isEmpty()) {
            return;
        }
        World w = ereignis.getWorld();
        List<Kistenshop> dort = offen.remove(chunk(w.key().asString(),
                ereignis.getChunk().getX(), ereignis.getChunk().getZ()));
        if (dort == null) {
            return;
        }
        Shopablage ablage = shops.get();
        for (Kistenshop gemerkt : dort) {
            try {
                // Frisch gelesen: Seit dem Merken kann der Shop abgebaut oder erneut
                // umgeschrieben sein.
                Kistenshop jetzt = ablage == null ? null : ablage.anDemSchild(
                        gemerkt.schildWelt(), gemerkt.schildX(), gemerkt.schildY(),
                        gemerkt.schildZ());
                if (jetzt != null && !jetzt.demBund()) {
                    beschrifte(w, jetzt);
                }
            } catch (RuntimeException fehler) {
                protokoll.log(Level.WARNING, "Shopfolge: das Schild bei "
                        + gemerkt.schluessel() + " liess sich nicht nachziehen.", fehler);
            }
        }
    }

    private void beschrifte(World w, Kistenshop shop) {
        Block block = w.getBlockAt(shop.schildX(), shop.schildY(), shop.schildZ());
        if (!(block.getState(false) instanceof Sign schild)) {
            return;
        }
        String[] zeilen = Shopschild.schreibe(Spielername.von(shop.besitzer()), "", shop);
        SignSide vorn = schild.getSide(Side.FRONT);
        for (int i = 0; i < zeilen.length; i++) {
            vorn.line(i, Component.text(zeilen[i]));
        }
        schild.update(true, false);
    }

    private World weltVon(String schluessel) {
        for (World eine : server.getWorlds()) {
            if (eine.key().asString().equals(schluessel)) {
                return eine;
            }
        }
        return null;
    }

    private static String chunk(String welt, int cx, int cz) {
        return welt + "|" + cx + "|" + cz;
    }
}
