package de.freimarken.paper;

import de.freimarken.kern.Blockort;
import de.freimarken.kern.Truhenzaehlung;
import de.freimarken.kern.Truhenzeile;
import java.time.Clock;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * Die Wache ueber Behaelterinhalte - das Truhenbuch des Blockbuchs [12.12.2026, G42].
 *
 * <p><b>Gebuendelt je Oeffnen:</b> Beim Oeffnen eines Block-Behaelters (Truhe,
 * Doppeltruhe, Fass, Shulkerkiste, Ofen, Trichter, Spender ...) zaehlt die Wache den
 * Inhalt je Gestalt, beim Schliessen noch einmal; der Unterschied
 * ({@link Truhenzaehlung}) wird je Gestalt EINE Zeile. Kein Hoerer an jedem Klick.
 *
 * <p><b>Nicht doppelt:</b> Kistenshop-Handel und andere Plugin-Buchungen oeffnen keine
 * Behaelteransicht - der Kaeufer klickt das Schild, das Plugin bewegt die Ware und
 * schreibt ins Buchungsbuch. Eigene Menues des Plugins haben keinen Block als Halter
 * und fallen hier heraus. Die Endertruhe gehoert dem Spieler, nicht dem Block.
 *
 * <p><b>Unsichere Zuordnung [G42-Behebung]:</b> Bewegt ausser dem Schliessenden noch
 * etwas anderes Ware, solange die Ansicht offen ist (zweiter Betrachter, Trichter, Ofen
 * oder Braustand im Takt, Kistenshop-Kauf, Werfer), saehe der Unterschied aus wie seine
 * Tat. Darum wird eine Sitzung als unsicher markiert, wenn (a) beim Oeffnen oder
 * Schliessen noch jemand dieselbe Ansicht offen hat, (b) ein Trichter-Umzug
 * (InventoryMoveItemEvent) den Behaelter beruehrt, oder (c) die Aenderung des Behaelters
 * nicht spiegelbildlich im Inventar des Spielers (mit Cursor) auftaucht - (c) faengt
 * auch Ofen, Braustand und Kistenshop, ohne dass sie einzeln bekannt sein muessen. Die
 * Zeilen unsicherer Sitzungen tragen {@link Truhenzeile#UNSICHER} vor der Ware; der
 * Rueckweg legt solche Entnahmen NIE zurueck, er meldet sie nur. Wird der Behaelter
 * waehrend des Oeffnens abgebaut, schreibt die Wache nichts (der Abbau steht im
 * Blockbuch).
 */
final class Behaelterwache implements Listener {

    private record Sitzung(Blockort ort, Material art, Inventory inventar,
                           Map<String, Integer> vorher, Map<String, String> waren,
                           Map<String, Integer> spielerVorher) {
    }

    private final Blockbuch buch;
    private final Clock uhr;
    private final Map<UUID, Sitzung> offen = new HashMap<>();
    private final Set<UUID> unsicher = new HashSet<>();

    Behaelterwache(Blockbuch buch, Clock uhr) {
        if (buch == null || uhr == null) {
            throw new IllegalArgumentException("Buch und Uhr sind Pflicht");
        }
        this.buch = buch;
        this.uhr = uhr;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void beimOeffnen(InventoryOpenEvent ereignis) {
        if (!(ereignis.getPlayer() instanceof Player spieler)) {
            return;
        }
        Inventory inventar = ereignis.getInventory();
        Block block = behaelterblock(inventar);
        if (block == null) {
            return;
        }
        Map<String, String> waren = new HashMap<>();
        Blockort ort = new Blockort(block.getWorld().key().asString(), block.getX(),
                block.getY(), block.getZ());
        UUID wer = spieler.getUniqueId();
        unsicher.remove(wer);
        offen.put(wer, new Sitzung(ort, block.getType(), inventar, zaehle(inventar, waren),
                waren, zaehleSpieler(spieler, waren)));
        if (andereSehen(inventar, wer) || offen.values().stream()
                .filter(andere -> andere.ort().equals(ort)).count() > 1) {
            markiere(ort);
        }
    }

    /** Ein Trichter (oder Werfer in einen Behaelter) beruehrt eine offene Ansicht. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    void beimUmzug(InventoryMoveItemEvent ereignis) {
        if (offen.isEmpty()) {
            return;
        }
        markiere(ereignis.getSource());
        markiere(ereignis.getDestination());
    }

    private void markiere(Inventory inventar) {
        Block block = behaelterblock(inventar);
        if (block != null) {
            markiere(new Blockort(block.getWorld().key().asString(), block.getX(),
                    block.getY(), block.getZ()));
        }
    }

    /** Jede offene Sitzung an diesem Ort wird unsicher. */
    private void markiere(Blockort ort) {
        for (Map.Entry<UUID, Sitzung> eintrag : offen.entrySet()) {
            if (eintrag.getValue().ort().equals(ort)) {
                unsicher.add(eintrag.getKey());
            }
        }
    }

    private static boolean andereSehen(Inventory inventar, UUID wer) {
        for (HumanEntity betrachter : inventar.getViewers()) {
            if (!betrachter.getUniqueId().equals(wer)) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void beimSchliessen(InventoryCloseEvent ereignis) {
        UUID wer = ereignis.getPlayer().getUniqueId();
        Sitzung sitzung = offen.remove(wer);
        boolean zweifel = unsicher.remove(wer);
        if (sitzung == null || ereignis.getInventory() != sitzung.inventar()) {
            return;
        }
        Block block = behaelterblock(sitzung.inventar());
        if (block == null || block.getType() != sitzung.art()) {
            return;
        }
        Map<String, Integer> aenderung = Truhenzaehlung.unterschied(sitzung.vorher(),
                zaehle(sitzung.inventar(), sitzung.waren()));
        if (zweifel || andereSehen(sitzung.inventar(), wer)
                || !stimmig(aenderung, sitzung.spielerVorher(),
                        zaehleSpieler(ereignis.getPlayer(), sitzung.waren()))) {
            markiere(sitzung.ort());
            zweifel = true;
        }
        for (Map.Entry<String, Integer> eintrag : aenderung.entrySet()) {
            String ware = sitzung.waren().getOrDefault(eintrag.getKey(), "unbekannt");
            buch.merke(Truhenzeile.neu(uhr.instant(), wer, sitzung.ort(),
                    zweifel ? Truhenzeile.unsicher(ware) : ware,
                    eintrag.getKey(), eintrag.getValue()));
        }
    }

    /**
     * {@code true}, wenn jede Aenderung des Behaelters spiegelbildlich im Inventar des
     * Spielers steht (was der Truhe fehlt, hat er; was sie mehr hat, fehlt ihm). Sonst
     * hat noch etwas anderes mitgewirkt - die Zuordnung ist unsicher.
     */
    static boolean stimmig(Map<String, Integer> truhenAenderung,
                           Map<String, Integer> spielerVorher,
                           Map<String, Integer> spielerNachher) {
        for (Map.Entry<String, Integer> eintrag : truhenAenderung.entrySet()) {
            int spieler = spielerNachher.getOrDefault(eintrag.getKey(), 0)
                    - spielerVorher.getOrDefault(eintrag.getKey(), 0);
            if (eintrag.getValue() + spieler != 0) {
                return false;
            }
        }
        return true;
    }

    /** Das Inventar des Spielers samt Cursor, je Gestalt. */
    private static Map<String, Integer> zaehleSpieler(HumanEntity spieler,
                                                      Map<String, String> waren) {
        Map<String, Integer> zaehlung = zaehle(spieler.getInventory(), waren);
        ItemStack cursor = spieler.getItemOnCursor();
        if (cursor != null && !cursor.getType().isAir() && cursor.getAmount() > 0) {
            zaehlung.merge(gestalt(cursor), cursor.getAmount(), Integer::sum);
        }
        return zaehlung;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    void beimGehen(PlayerQuitEvent ereignis) {
        offen.remove(ereignis.getPlayer().getUniqueId());
        unsicher.remove(ereignis.getPlayer().getUniqueId());
    }

    /** Der Block hinter einer Ansicht - bei der Doppeltruhe die linke Haelfte. */
    static Block behaelterblock(Inventory inventar) {
        InventoryHolder halter = inventar.getHolder(false);
        if (halter instanceof DoubleChest doppel) {
            halter = doppel.getLeftSide();
        }
        if (halter instanceof BlockInventoryHolder behaelter) {
            return behaelter.getBlock();
        }
        return null;
    }

    /** Je Gestalt (ein Exemplar, Base64) die Stueckzahl; merkt nebenbei den Warennamen. */
    static Map<String, Integer> zaehle(Inventory inventar, Map<String, String> waren) {
        Map<String, Integer> zaehlung = new LinkedHashMap<>();
        for (ItemStack stapel : inventar.getContents()) {
            if (stapel == null || stapel.getType().isAir() || stapel.getAmount() < 1) {
                continue;
            }
            String gestalt = gestalt(stapel);
            zaehlung.merge(gestalt, stapel.getAmount(), Integer::sum);
            waren.putIfAbsent(gestalt, stapel.getType().getKey().toString());
        }
        return zaehlung;
    }

    /** Das Exemplar als Text - eine Einheit, damit gleiche Stapel gleich heissen. */
    static String gestalt(ItemStack stapel) {
        return Base64.getEncoder().encodeToString(stapel.asOne().serializeAsBytes());
    }

    /** Die Gestalt zurueck zum Exemplar (eine Einheit). */
    static ItemStack ausGestalt(String gestalt) {
        return ItemStack.deserializeBytes(Base64.getDecoder().decode(gestalt));
    }
}
