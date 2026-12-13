package de.freimarken.paper;

import de.freimarken.kern.Abholablage;
import de.freimarken.kern.Kistenshop;
import de.freimarken.kern.Schildnachzug;
import de.freimarken.kern.Shopablage;
import de.freimarken.kern.Shopabbau;
import de.freimarken.kern.Shopschild;
import de.freimarken.kern.Shopumschreibung;
import de.freimarken.kern.Zug;
import java.time.Clock;
import java.util.HashSet;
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
 *       nicht geladen, wird das Schild in {@link Schildnachzug} gemerkt (Datei, ueber
 *       einen Neustart hinweg) und beim Laden des Chunks oder beim Start nachgezogen
 *       ({@link #beimLaden}, {@link #beimStart}) [B43].</li>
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

    /** Schildstellen, die noch nachzuziehen sind - in einer Datei, neustartfest [B43]. */
    private final Schildnachzug nachzug;

    Shopfolge(Server server, Supplier<Shopablage> shops, Abholablage fach, Zug zug,
              Shopabbau.Welt welt, Clock uhr, Logger protokoll, Schildnachzug nachzug) {
        this.server = server;
        this.shops = shops;
        this.fach = fach;
        this.zug = zug;
        this.welt = welt;
        this.uhr = uhr;
        this.protokoll = protokoll;
        this.nachzug = nachzug;
    }

    @Override
    public void umgeschrieben(Kistenshop neu) {
        nachziehen(neu);
    }

    /**
     * Das Schild dieses Shops soll zur Ablage passen [B43]: Stelle merken (Datei) und,
     * wenn der Chunk schon geladen ist, sofort abarbeiten - ein ChunkLoadEvent kaeme dafuer
     * nicht. Gerufen beim Umschreiben und vom Tagesgebuehr-Lauf nach einem Abbau nur in
     * der Ablage. Wirft nie.
     */
    void nachziehen(Kistenshop shop) {
        try {
            Schildnachzug.Stelle stelle = new Schildnachzug.Stelle(shop.schildWelt(),
                    shop.schildX(), shop.schildY(), shop.schildZ());
            nachzug.merke(stelle);
            World w = weltVon(stelle.welt());
            if (w != null && w.isChunkLoaded(stelle.chunkX(), stelle.chunkZ())) {
                arbeite(w, stelle);
            }
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Shopfolge: das Schild bei " + shop.schluessel()
                    + " liess sich nicht nachziehen (" + fehler.getClass().getSimpleName()
                    + ").", fehler);
        }
    }

    /** Beim Start: offene Stellen in schon geladenen Chunks abarbeiten [B43]. */
    void beimStart() {
        for (Schildnachzug.Stelle stelle : nachzug.alle()) {
            World w = weltVon(stelle.welt());
            if (w != null && w.isChunkLoaded(stelle.chunkX(), stelle.chunkZ())) {
                arbeite(w, stelle);
            }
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
        if (nachzug.leer()) {
            return;
        }
        World w = ereignis.getWorld();
        for (Schildnachzug.Stelle stelle : nachzug.imChunk(w.key().asString(),
                ereignis.getChunk().getX(), ereignis.getChunk().getZ())) {
            arbeite(w, stelle);
        }
    }

    /**
     * Arbeitet eine Stelle ab nach der EINEN Regel {@link Schildnachzug#tat}: Eintrag
     * frisch aus der Ablage (seit dem Merken kann der Shop abgebaut, umgeschrieben oder
     * neu gebaut sein). Ist die Ablage nicht lesbar, bleibt die Zeile stehen.
     */
    private void arbeite(World w, Schildnachzug.Stelle stelle) {
        try {
            Shopablage ablage = shops.get();
            if (ablage == null) {
                return;
            }
            Kistenshop jetzt = ablage.anDemSchild(stelle.welt(), stelle.x(), stelle.y(),
                    stelle.z());
            Block block = w.getBlockAt(stelle.x(), stelle.y(), stelle.z());
            boolean schildDa = block.getState(false) instanceof Sign;
            switch (Schildnachzug.tat(jetzt != null, schildDa)) {
                case SCHREIBEN -> {
                    if (!jetzt.demBund()) {
                        beschrifte(block, jetzt);
                    }
                }
                case WEG -> welt.schildWeg(stelle.welt(), stelle.x(), stelle.y(),
                        stelle.z());
                case STREICHEN -> { }
            }
            nachzug.streiche(stelle);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Shopfolge: das Schild bei " + stelle.welt() + " "
                    + stelle.x() + "/" + stelle.y() + "/" + stelle.z() + " liess sich nicht"
                    + " nachziehen (" + fehler.getClass().getSimpleName() + ").", fehler);
        }
    }

    private void beschrifte(Block block, Kistenshop shop) {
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
}
