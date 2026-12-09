package de.freimarken.paper;

import de.freimarken.kern.Bundesprojekt;
import de.freimarken.kern.Bundesprojektbuch;
import java.time.Clock;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Logger;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Der Spendenstock und die Bossbar der Spendenhalle [07.12.2026, B2 F1/F2].
 *
 * <p><b>Der Klick</b> auf den Spendenstock (ein Fass): {@link EventPriority#LOWEST}, und das
 * Ereignis wird fuer BEIDE Haende ABGEBROCHEN - wie bei der {@link Jagdwache}. Das Fass
 * oeffnet sich fuer niemanden, auch nicht fuer das Team; der {@link Stadtfrieden} uebergeht
 * ein abgebrochenes Ereignis. Geantwortet wird nur der Haupthand: die Projekte, unter jedem
 * eine Zeile mit Knoepfen fuer {@code /spenden <betrag> <projekt>}.
 *
 * <p><b>Die Bossbar</b>: je Projekt, das Spenden nimmt, EINE geteilte Leiste. Ein Takt je
 * Sekunde ({@link #takt}) zeigt sie den Spielern der Welt im Umkreis um den Spendenstock und
 * nimmt sie allen anderen. Die Projekte liest NICHT der Takt - die Ablage ist die Datenbank -,
 * sondern {@link #erneuere} nach jeder Spende und jedem Zustandswechsel und sonst alle
 * {@link Spendenaushang#ERNEUERN_MS} Millisekunden. Ueber 100 % ist die Leiste voll, die Zahl
 * steht im Titel. Abbau beim Ausloggen, beim Weltwechsel und im onDisable ({@link #beende}).
 */
final class Spendenhalle implements Listener {

    /** Der Takt der Bossbar in Ticks - eine Sekunde. */
    static final long TAKT = 20L;

    private final World welt;
    private final Jagdliste.Knopf stock;
    private final int radius;
    private final Bundesprojektbuch buch;
    private final Sprache sprache;
    private final Consumer<Player> klick;
    private final Function<UUID, Player> spieler;
    private final Logger protokoll;
    private final Clock uhr;
    /** Je Projekt-id die geteilte Leiste, in der Reihenfolge der Projekte. */
    private final Map<Long, BossBar> balken = new LinkedHashMap<>();
    /** Wer die Leisten gerade sieht. */
    private final Set<UUID> sehende = new HashSet<>();
    private boolean gelesen;
    private long zuletztMs;

    /**
     * @param welt        die Welt der Halle - darf {@code null} sein, dann gibt es nichts
     * @param stock       der Spendenstock - darf {@code null} sein, dann gibt es nichts
     * @param radius      der Umkreis der Bossbar in Bloecken; 0 = keine Bossbar
     * @param klick       sendet dem Spieler die Projekte mit Knoepfen - die Sendestelle
     *                    bleibt in {@link SpendenBefehle}
     */
    Spendenhalle(World welt, Jagdliste.Knopf stock, int radius, Bundesprojektbuch buch,
                 Sprache sprache, Consumer<Player> klick,
                 Function<UUID, Player> spieler, Logger protokoll, Clock uhr) {
        if (buch == null || sprache == null || klick == null || spieler == null
                || protokoll == null || uhr == null) {
            throw new IllegalArgumentException("Die Spendenhalle braucht Buch, Sprache,"
                    + " Klickzeilen, Spieler, Protokoll und Uhr");
        }
        this.welt = welt;
        this.stock = stock;
        this.radius = radius;
        this.buch = buch;
        this.sprache = sprache;
        this.klick = klick;
        this.spieler = spieler;
        this.protokoll = protokoll;
        this.uhr = uhr;
    }

    /** Ob es einen Spendenstock gibt - sonst wird die Halle nicht angemeldet. */
    boolean hatStock() {
        return welt != null && stock != null;
    }

    /** Ob es eine Bossbar gibt - sonst laeuft kein Takt. */
    boolean hatBalken() {
        return hatStock() && radius > 0;
    }

    // --- Rechnungen ohne Server ----------------------------------------------------------

    /** Ob ein Ort im Umkreis um die Mitte des Spendenstocks liegt - der Rand zaehlt mit. */
    static boolean imUmkreis(double x, double y, double z, Jagdliste.Knopf stock, int radius) {
        double dx = x - (stock.x() + 0.5);
        double dy = y - (stock.y() + 0.5);
        double dz = z - (stock.z() + 0.5);
        return dx * dx + dy * dy + dz * dz <= (double) radius * radius;
    }

    /** Der Fuellstand der Leiste von 0 bis 1 - ueber dem Ziel voll. */
    static float anteil(long stand, long ziel) {
        if (ziel <= 0L || stand <= 0L) {
            return 0.0F;
        }
        if (stand >= ziel) {
            return 1.0F;
        }
        return (float) Math.min(1.0, Math.max(0.0, (double) stand / (double) ziel));
    }

    /** Der Titel der Leiste - mit der Zahl, auch ueber 100 %. */
    static Component titel(Sprache sprache, Bundesprojekt projekt) {
        return sprache.eineZeile(SpendenSatz.BOSSBAR, Einsatz.von("name", projekt.name())
                .mit("prozent", projekt.prozent()));
    }

    // --- Der Klick ---------------------------------------------------------------------

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void beimKlicken(PlayerInteractEvent ereignis) {
        if (ereignis.getAction() != Action.RIGHT_CLICK_BLOCK || !hatStock()) {
            return;
        }
        Block block = ereignis.getClickedBlock();
        if (block == null || !welt.equals(block.getWorld())
                || !stock.liegtAuf(block.getX(), block.getY(), block.getZ())) {
            return;
        }
        // ZUERST abbrechen, fuer beide Haende und unabhaengig von allem anderen: Das Fass
        // oeffnet sich nie, auch wenn die Ablage gerade nicht antwortet.
        ereignis.setCancelled(true);
        if (ereignis.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Player wer = ereignis.getPlayer();
        if (!wer.hasPermission(SpendenBefehle.RECHT)) {
            return;
        }
        klick.accept(wer);
    }

    // --- Die Bossbar ---------------------------------------------------------------------

    /** Ein Schlag je Sekunde: zeigen, wer im Umkreis ist, nehmen, wer es nicht mehr ist. */
    void takt() {
        if (!hatBalken()) {
            return;
        }
        if (!gelesen || uhr.millis() - zuletztMs >= Spendenaushang.ERNEUERN_MS) {
            erneuere();
        }
        Set<UUID> drin = new HashSet<>();
        for (Player wer : welt.getPlayers()) {
            Location ort = wer.getLocation();
            if (imUmkreis(ort.getX(), ort.getY(), ort.getZ(), stock, radius)) {
                drin.add(wer.getUniqueId());
                if (sehende.add(wer.getUniqueId())) {
                    balken.values().forEach(wer::showBossBar);
                }
            }
        }
        for (Iterator<UUID> it = sehende.iterator(); it.hasNext(); ) {
            UUID kennung = it.next();
            if (!drin.contains(kennung)) {
                it.remove();
                verstecke(spieler.apply(kennung));
            }
        }
    }

    /** Die Projekte neu lesen - nach jeder Spende und jedem Zustandswechsel. */
    void erneuere() {
        if (!hatBalken()) {
            return;
        }
        gelesen = true;
        zuletztMs = uhr.millis();
        List<Bundesprojekt> nehmende;
        try {
            nehmende = buch.nehmende();
        } catch (RuntimeException fehler) {
            // Die alten Leisten bleiben stehen; der naechste Lauf versucht es erneut.
            protokoll.warning("Bundesprojekte: Bossbar nicht lesbar - "
                    + fehler.getClass().getSimpleName());
            return;
        }
        Set<Long> noch = new HashSet<>();
        for (Bundesprojekt p : nehmende) {
            noch.add(p.id());
            Component name = titel(sprache, p);
            float wert = anteil(p.stand(), p.ziel());
            BossBar vorhanden = balken.get(p.id());
            if (vorhanden != null) {
                vorhanden.name(name);
                vorhanden.progress(wert);
                continue;
            }
            BossBar neu = BossBar.bossBar(name, wert, BossBar.Color.YELLOW,
                    BossBar.Overlay.PROGRESS);
            balken.put(p.id(), neu);
            for (UUID kennung : sehende) {
                Player wer = spieler.apply(kennung);
                if (wer != null) {
                    wer.showBossBar(neu);
                }
            }
        }
        for (Iterator<Map.Entry<Long, BossBar>> it = balken.entrySet().iterator();
                it.hasNext(); ) {
            Map.Entry<Long, BossBar> eintrag = it.next();
            if (!noch.contains(eintrag.getKey())) {
                it.remove();
                for (UUID kennung : sehende) {
                    Player wer = spieler.apply(kennung);
                    if (wer != null) {
                        wer.hideBossBar(eintrag.getValue());
                    }
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimGehen(PlayerQuitEvent ereignis) {
        // Aus der Menge, nicht nur versteckt: sonst gilt er nach dem Wiederkommen als
        // "sieht schon" und bekaeme nie wieder eine Leiste.
        if (sehende.remove(ereignis.getPlayer().getUniqueId())) {
            verstecke(ereignis.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimWeltwechsel(PlayerChangedWorldEvent ereignis) {
        if (sehende.remove(ereignis.getPlayer().getUniqueId())) {
            verstecke(ereignis.getPlayer());
        }
    }

    /** Beim Abschalten: allen die Leisten weg. */
    void beende() {
        for (UUID kennung : sehende) {
            verstecke(spieler.apply(kennung));
        }
        sehende.clear();
        balken.clear();
    }

    private void verstecke(Player wer) {
        if (wer != null) {
            balken.values().forEach(wer::hideBossBar);
        }
    }
}
