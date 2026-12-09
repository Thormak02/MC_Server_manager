package de.freimarken.paper;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Hausverzeichnis;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Das Tuerschild eines Miethauses [09.12.2026, B5 Block 2]: Ein Rechtsklick auf
 * {@code schild:} eines Hauses oeffnet das Hausmenue auf der Seite {@code hs:<haus>}.
 *
 * <p>Wie das Lesepult ({@link Meisterbuchpult}): {@link EventPriority#LOWEST}, das Ereignis
 * wird fuer BEIDE Haende abgebrochen (das Schild oeffnet nie den Schildeditor), geantwortet
 * wird nur der Haupthand. Der Klick ist fuer jeden erlaubt - er zeigt nur; gebucht wird im
 * Menue mit Naeheprobe ({@link Hausseiten}). Die Ortsregel-Kette sperrt dadurch nichts Neues.
 *
 * <p><b>Das Weltschild</b> [09.12.2026, B6 Block 1]: Der Text folgt der Ablage - frei
 * "Zu vermieten", vermietet UND gesperrt "bewohnt von" (die Schuld bleibt privat). EINE
 * Stelle setzt ihn: {@link #setzeSchildtext}, gerufen beim Start und vom Nachzug des
 * Hausbuchs nach jedem Anlegen und Loeschen eines Vertrags. Gesetzt wird gewachst (der
 * Editor bleibt zu) und nur in einem geladenen Chunk; beim Laden des Chunks setzt
 * {@link #beimLaden} die gemerkten Zeilen nach, ohne die Ablage zu fragen.
 */
final class Hausschildwache implements Listener {

    /** So viele Zeilen hat ein Schild. */
    static final int SCHILDZEILEN = 4;

    private final World welt;
    private final Supplier<Hausverzeichnis> verzeichnis;
    /** Oeffnet das Hausmenue fuer Spieler und Haus - oder die Chatkarte ohne Figur. */
    private final BiConsumer<Player, String> oeffne;
    /** Der Vertrag eines Hauses aus der Ablage - null, wenn es frei ist. */
    private final Function<String, Hausvertrag> vertragVon;
    /** Kennung auf Spielername - null, wenn unbekannt. */
    private final Function<UUID, String> nameVon;
    private final Sprache sprache;
    private final Logger protokoll;
    /** Die zuletzt gelesenen Zeilen je Haus - fuer das Nachsetzen beim Chunk-Laden. */
    private final Map<String, List<Component>> gemerkt = new ConcurrentHashMap<>();

    Hausschildwache(World welt, Supplier<Hausverzeichnis> verzeichnis,
                    BiConsumer<Player, String> oeffne, Function<String, Hausvertrag> vertragVon,
                    Function<UUID, String> nameVon, Sprache sprache, Logger protokoll) {
        this.welt = welt;
        this.verzeichnis = verzeichnis;
        this.oeffne = oeffne;
        this.vertragVon = vertragVon;
        this.nameVon = nameVon;
        this.sprache = sprache;
        this.protokoll = protokoll;
    }

    /**
     * Die Zeilen des Weltschilds: frei -> {@link HausSatz#SCHILD_FREI}; vermietet oder
     * gesperrt -> {@link HausSatz#SCHILD_BEWOHNT} mit dem Namensschild (leer: Hausname) und
     * dem Mieter. Hoechstens {@link #SCHILDZEILEN}, fehlende bleiben leer.
     */
    static List<Component> schildzeilen(Sprache sprache, Haus h, Hausvertrag v, String spieler) {
        List<Component> zeilen;
        if (v == null) {
            zeilen = sprache.bau(HausSatz.SCHILD_FREI, 1L, Einsatz.keine());
        } else {
            String name = v.schildtext().isBlank() ? h.name() : v.schildtext();
            zeilen = sprache.bau(HausSatz.SCHILD_BEWOHNT, 1L, Einsatz.von("haus", name)
                    .mit("spieler", spieler == null ? "?" : spieler));
        }
        List<Component> vier = new ArrayList<>(zeilen.subList(0,
                Math.min(zeilen.size(), SCHILDZEILEN)));
        while (vier.size() < SCHILDZEILEN) {
            vier.add(Component.empty());
        }
        return List.copyOf(vier);
    }

    /**
     * DIE EINE Stelle fuer den Schildtext: liest den Stand des Hauses, merkt die Zeilen und
     * setzt sie, wenn der Chunk geladen ist. Wirft nie - die Buchung davor steht schon.
     */
    void setzeSchildtext(String haus) {
        try {
            Haus h = verzeichnis.get().mitSchluessel(haus);
            if (h == null || h.schild() == null) {
                return;
            }
            Hausvertrag v = vertragVon.apply(h.schluessel());
            List<Component> zeilen = schildzeilen(sprache, h, v,
                    v == null ? null : nameVon.apply(v.mieter()));
            gemerkt.put(h.schluessel(), zeilen);
            setze(h.schild(), zeilen);
        } catch (RuntimeException fehler) {
            protokoll.warning("Hausmiete: Weltschild von Haus " + haus + " nicht gesetzt ("
                    + fehler.getClass().getSimpleName() + ") - es zieht beim naechsten"
                    + " Chunk-Laden oder Neustart nach.");
        }
    }

    /** Alle Weltschilder - einmal beim Start. */
    void setzeAlle() {
        for (Haus h : verzeichnis.get().alle()) {
            setzeSchildtext(h.schluessel());
        }
    }

    /** Setzt gemerkte Zeilen gewachst - nur in einem geladenen Chunk, nur auf ein Schild. */
    private boolean setze(Haus.Punkt s, List<Component> zeilen) {
        if (!welt.isChunkLoaded(s.x() >> 4, s.z() >> 4)) {
            return false;
        }
        if (!(welt.getBlockAt(s.x(), s.y(), s.z()).getState(false) instanceof Sign schild)) {
            return false;
        }
        SignSide vorn = schild.getSide(Side.FRONT);
        for (int i = 0; i < SCHILDZEILEN; i++) {
            vorn.line(i, zeilen.get(i));
        }
        schild.setWaxed(true);
        schild.update(true, false);
        return true;
    }

    /** Ein Chunk mit Tuerschild laedt: die gemerkten Zeilen nachsetzen (keine Ablage). */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimLaden(ChunkLoadEvent ereignis) {
        if (welt == null || !welt.equals(ereignis.getWorld())) {
            return;
        }
        int cx = ereignis.getChunk().getX();
        int cz = ereignis.getChunk().getZ();
        for (Haus h : verzeichnis.get().alle()) {
            Haus.Punkt s = h.schild();
            List<Component> zeilen = gemerkt.get(h.schluessel());
            if (s != null && zeilen != null && (s.x() >> 4) == cx && (s.z() >> 4) == cz) {
                try {
                    setze(s, zeilen);
                } catch (RuntimeException fehler) {
                    protokoll.warning("Hausmiete: Weltschild von Haus " + h.schluessel()
                            + " beim Laden nicht gesetzt (" + fehler.getClass().getSimpleName()
                            + ").");
                }
            }
        }
    }

    /** Das Haus, dessen Tuerschild auf diesem Block steht - oder {@code null}. */
    static Haus hausAm(Hausverzeichnis v, int x, int y, int z) {
        if (v == null) {
            return null;
        }
        for (Haus h : v.alle()) {
            Haus.Punkt s = h.schild();
            if (s != null && s.x() == x && s.y() == y && s.z() == z) {
                return h;
            }
        }
        return null;
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void beimKlicken(PlayerInteractEvent ereignis) {
        if (ereignis.getAction() != Action.RIGHT_CLICK_BLOCK || welt == null) {
            return;
        }
        Block block = ereignis.getClickedBlock();
        if (block == null || !welt.equals(block.getWorld())) {
            return;
        }
        Haus h = hausAm(verzeichnis.get(), block.getX(), block.getY(), block.getZ());
        if (h == null) {
            return;
        }
        // ZUERST abbrechen, fuer beide Haende: Das Schild oeffnet nie den Editor.
        ereignis.setCancelled(true);
        if (ereignis.getHand() != EquipmentSlot.HAND) {
            return;
        }
        oeffne.accept(ereignis.getPlayer(), h.schluessel());
    }
}
