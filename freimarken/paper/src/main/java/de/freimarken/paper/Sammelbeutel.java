package de.freimarken.paper;

import de.freimarken.kern.Werkzeugart;
import de.freimarken.kern.Werkzeugbuch;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Der Sammelbeutel [08.12.2026, E3, J6]: Solange er im Rucksack liegt, gehen die Drops aus
 * EIGENEM Abbau und EIGENER Jagd (nur Tiere und Monster, NIE ein getoeteter Spieler) direkt
 * in den Rucksack; was nicht passt, faellt wie immer. Die Erfahrung der Jagd geht direkt an
 * ihn.
 *
 * <p><b>Dupe-Schutz</b>: Kein Lager (das Stueck ist Papier mit Aussehen, kein Buendel - es
 * hat keinen Inhalt), kein Magnet (fremde Trichterstrassen bleiben unberuehrt). Je Drop
 * entscheidet die EINE Naht {@link #verteile}: Was in den Rucksack ging, verschwindet aus der
 * Dropliste, der Rest bleibt darin - im Rucksack plus am Boden ist nie mehr als vorher.
 * Leihgaben und Werkzeuge ruehrt er nicht an (ihr Rueckhalt am Erscheinen muss greifen).
 * HIGHEST und nur, wenn niemand abgebrochen hat; das Ereignis selbst bricht er nie ab.
 *
 * <p><b>Abnutzung</b>: 1 Nutzung je {@code spezialwerkzeuge.sammelbeutel.gegenstaende-je-nutzung}
 * Gegenstaende, durch das EINE Tor
 * {@link Werkzeugbuch#nutze} - abgerechnet VOR dem Umleiten. Stumpf, erloschen oder fremd:
 * alles faellt normal. Der Zaehler lebt im Speicher bis zum Neustart - auch ueber das
 * Abmelden, sonst waeren je Beitritt 127 Gegenstaende umsonst.
 */
final class Sammelbeutel implements Listener {

    private final Supplier<Werkzeugbuch> buch;
    private final Map<UUID, Integer> gezaehlt = new HashMap<>();
    /** Wer den Stumpf-Satz schon hat [F5] - faellt bei Reparatur und Abmelden. */
    private final java.util.Set<UUID> stumpfGesagt = new java.util.HashSet<>();
    /** Die Sprache fuer den Stumpf-Satz [F5] - ohne sie bleibt der Beutel still. */
    private final Supplier<Sprache> sprache;

    Sammelbeutel(Supplier<Werkzeugbuch> buch) {
        this(buch, () -> null);
    }

    Sammelbeutel(Supplier<Werkzeugbuch> buch, Supplier<Sprache> sprache) {
        this.buch = buch;
        this.sprache = sprache == null ? () -> null : sprache;
    }

    /** Die Marke eines Sammelbeutels im Rucksack - oder {@code null}. */
    static Werkzeugbuch.Marke imRucksack(Player p) {
        for (ItemStack s : p.getInventory().getContents()) {
            Werkzeugbuch.Marke m = Werkzeughand.marke(s);
            if (m != null && m.art() == Werkzeugart.SAMMELBEUTEL) {
                return m;
            }
        }
        return null;
    }

    /**
     * Die EINE Teilung: {@code lege} legt einen Stapel in den Rucksack und gibt zurueck, was
     * NICHT passte ({@code null} = alles passte). Ergebnis: der Rest, der fallen soll -
     * {@code null}, wenn nichts mehr faellt. Nie mehr als der Ursprung.
     */
    static ItemStack verteile(ItemStack stapel, UnaryOperator<ItemStack> lege) {
        if (stapel == null || stapel.getAmount() <= 0) {
            return stapel;
        }
        ItemStack rest = lege.apply(stapel.clone());
        if (rest == null || rest.getAmount() <= 0) {
            return null;
        }
        if (rest.getAmount() > stapel.getAmount()) {
            // Nie mehr fallen lassen, als da war.
            rest.setAmount(stapel.getAmount());
        }
        return rest;
    }

    /** Was er nie anfasst: Leihgaben und Werkzeuge. */
    static boolean unberuehrbar(ItemStack s) {
        return s == null || s.isEmpty() || Leihgaben.istLeihgabe(s)
                || Werkzeughand.marke(s) != null;
    }

    private static ItemStack inDenRucksack(Player p, ItemStack s) {
        Map<Integer, ItemStack> rest = p.getInventory().addItem(s);
        if (rest.isEmpty()) {
            return null;
        }
        int zahl = 0;
        for (ItemStack r : rest.values()) {
            zahl += r.getAmount();
        }
        ItemStack r = s.clone();
        r.setAmount(zahl);
        return r;
    }

    /**
     * Ob der Beutel jetzt umleiten darf: gueltig, und je {@code gegenstaende-je-nutzung} schon
     * umgeleitete Gegenstaende eine Nutzung - VOR dem Umleiten abgerechnet.
     */
    private boolean bereit(Player p) {
        Werkzeugbuch b = buch.get();
        Werkzeugbuch.Marke m = b == null ? null : imRucksack(p);
        if (m == null || b.pruefe(p.getUniqueId(), m) != Werkzeugbuch.Gueltigkeit.GUELTIG) {
            return false;
        }
        int je = b.werte().beutel().jeNutzung();
        int z = gezaehlt.getOrDefault(p.getUniqueId(), 0);
        if (z >= je) {
            Werkzeugbuch.Nutzung n = b.nutze(p.getUniqueId(), m, 1);
            if (Werkzeughand.stumpfEinmal(stumpfGesagt, p.getUniqueId(), n)) {
                Werkzeughand.sagStumpf(p, sprache);
            }
            if (n != Werkzeugbuch.Nutzung.GENUTZT) {
                return false;
            }
            gezaehlt.put(p.getUniqueId(), z - je);
        }
        return true;
    }

    private void zaehle(Player p, int menge) {
        if (menge > 0) {
            gezaehlt.merge(p.getUniqueId(), menge, Integer::sum);
        }
    }

    /** Abmelden nimmt den Stumpf-Merker [08.12.2026, F5]. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimAbmelden(org.bukkit.event.player.PlayerQuitEvent ereignis) {
        stumpfGesagt.remove(ereignis.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimAbbau(BlockDropItemEvent ereignis) {
        Player p = ereignis.getPlayer();
        if (p == null || ereignis.getItems().isEmpty() || !bereit(p)) {
            return;
        }
        int bewegt = 0;
        Iterator<Item> it = ereignis.getItems().iterator();
        while (it.hasNext()) {
            Item fund = it.next();
            ItemStack s = fund.getItemStack();
            if (unberuehrbar(s)) {
                continue;
            }
            ItemStack rest = verteile(s, x -> inDenRucksack(p, x));
            if (rest == null) {
                bewegt += s.getAmount();
                it.remove();
            } else {
                bewegt += s.getAmount() - rest.getAmount();
                fund.setItemStack(rest);
            }
        }
        zaehle(p, bewegt);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimJagen(EntityDeathEvent ereignis) {
        if (ereignis.getEntity() instanceof Player) {
            return;
        }
        Player p = ereignis.getEntity().getKiller();
        if (p == null || !bereit(p)) {
            return;
        }
        int bewegt = 0;
        List<ItemStack> drops = ereignis.getDrops();
        for (int i = drops.size() - 1; i >= 0; i--) {
            ItemStack s = drops.get(i);
            if (unberuehrbar(s)) {
                continue;
            }
            ItemStack rest = verteile(s, x -> inDenRucksack(p, x));
            if (rest == null) {
                bewegt += s.getAmount();
                drops.remove(i);
            } else {
                bewegt += s.getAmount() - rest.getAmount();
                drops.set(i, rest);
            }
        }
        int xp = ereignis.getDroppedExp();
        if (xp > 0) {
            ereignis.setDroppedExp(0);
            p.giveExp(xp);
        }
        zaehle(p, bewegt);
    }
}
