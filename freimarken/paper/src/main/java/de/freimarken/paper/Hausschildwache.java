package de.freimarken.paper;

import com.destroystokyo.paper.event.block.BlockDestroyEvent;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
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
import org.bukkit.event.block.BlockBreakEvent;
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
    /** Das Hauswappen [B17] - null heisst keins (ohne Welt oder vor dem Start). */
    private volatile Hauswappen<?> wappen;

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
            // Ein gespeichertes Schild, das nichts zeigt (Fueller von vor B28), gilt wie
            // keins [B31] - dieselbe Frage wie die Eingabe, Hausbuch.schildtextZeigt.
            boolean zeigt = Hausbuch.schildtextZeigt(v.schildtext());
            String name = zeigt ? v.schildtext() : h.anzeigename();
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
            if (h == null) {
                return;
            }
            // Das Hauswappen [B17] an derselben Stelle - es wirft nie.
            Hauswappen<?> w = wappen;
            if (w != null) {
                w.zeige(h);
            }
            if (h.schild() == null) {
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

    /** Das Hauswappen hereingeben [B17] - einmal beim Start, VOR {@link #setzeAlle}. */
    void gibWappen(Hauswappen<?> wappen) {
        this.wappen = wappen;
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
            Haus.Wappenort wo = h.wappen();
            Hauswappen<?> w = wappen;
            if (w != null && wo != null && (wo.x() >> 4) == cx && (wo.z() >> 4) == cz) {
                w.nachLaden(h);
            }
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

    /**
     * Der Rueckruf der Wappenrolle [09.12.2026, B18]: nach einem neuen oder geaenderten Wappen
     * jedes Haus des Traegers EINMAL ueber {@code setze} (im Spiel {@link #setzeSchildtext},
     * dieselbe Stelle wie Einzug und Sperre). Kein Vertrag: nichts. Wirft nie.
     */
    static java.util.function.Consumer<UUID> wappenNeu(
            Function<UUID, List<Hausvertrag>> vertraegeVon,
            java.util.function.Consumer<String> setze, Logger protokoll) {
        return traeger -> {
            try {
                java.util.Set<String> haeuser = new java.util.LinkedHashSet<>();
                List<Hausvertrag> liste = vertraegeVon.apply(traeger);
                if (liste != null) {
                    liste.forEach(v -> haeuser.add(v.haus()));
                }
                haeuser.forEach(setze);
            } catch (RuntimeException fehler) {
                protokoll.warning("Hausmiete: Hauswappen von " + traeger + " nicht nachgezogen ("
                        + fehler.getClass().getSimpleName() + ") - es zieht beim naechsten"
                        + " Anlass nach.");
            }
        };
    }

    /**
     * Kein Gegenstand am Wappenplatz [09.12.2026, B18]: das Banner dort gehoert dem Haus,
     * die Welt setzt es beim naechsten Anlass neu. Nur ein Wandbanner - eine Truhe oder
     * Fassade, die dort statt des Wappens steht, faellt wie immer.
     */
    static boolean ohneDrop(Hausverzeichnis v, int x, int y, int z, String art) {
        if (v == null || art == null || !art.endsWith("_WALL_BANNER")) {
            return false;
        }
        for (Haus h : v.alle()) {
            if (h.wappen() != null && h.wappen().ist(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    private boolean amWappenplatz(Block block) {
        return welt != null && welt.equals(block.getWorld()) && ohneDrop(verzeichnis.get(),
                block.getX(), block.getY(), block.getZ(), block.getType().name());
    }

    /** Abbau durch das Team (der Hausschutz laesst sonst niemanden): nichts faellt. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void wappenAbbau(BlockBreakEvent ereignis) {
        if (amWappenplatz(ereignis.getBlock())) {
            ereignis.setDropItems(false);
        }
    }

    /** Abfallen (Stuetze weg, Physik): nichts faellt - gemessen: setWillDrop in paper-api. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void wappenFaellt(BlockDestroyEvent ereignis) {
        if (amWappenplatz(ereignis.getBlock())) {
            ereignis.setWillDrop(false);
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
