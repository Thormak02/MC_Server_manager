package de.freimarken.paper;

import de.freimarken.kern.Abholgut;
import de.freimarken.kern.Shopabbau;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.Server;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * Die Bukkit-Naht fuer {@link Shopabbau} - Kiste lesen, gelesene Plaetze leeren, Schild
 * entfernen. Nur im Hauptfaden (Spielzeittakt, Befehl).
 *
 * <p>Dieselbe Umwandlung wie {@link Ladenware} ({@link Ladenware#alsText}) und dieselbe
 * Frage "ist das ein Behaelter" ({@link Ladenware#inventarAn}): Ein Stapel im Fach sieht
 * gleich aus, ob er aus der Ladentruhe oder aus einer Shopkiste kam.
 *
 * <p><b>Geleert werden nur die gelesenen Plaetze</b>, und nur, wenn dort noch derselbe
 * Stapel liegt. Ein Stapel, der sich nicht fassen liess, bleibt liegen und steht im
 * Protokoll - er verschwindet nicht.
 */
final class Shopabbauwelt implements Shopabbau.Welt {

    private final Server server;
    private final Logger protokoll;

    Shopabbauwelt(Server server, Logger protokoll) {
        this.server = server;
        this.protokoll = protokoll;
    }

    @Override
    public Shopabbau.Kiste kiste(String welt, int x, int y, int z) {
        Block block = blockAn(welt, x, y, z);
        Inventory inventar = block == null ? null : Ladenware.inventarAn(block);
        if (inventar == null) {
            protokoll.warning("Shopabbau: bei " + welt + " " + x + "/" + y + "/" + z
                    + " ist keine Kiste zu erreichen - der Shop bleibt stehen. Ist die"
                    + " Kiste weg: /shop loesen " + x + " " + y + " " + z + " (Team).");
            return null;
        }
        List<Abholgut> inhalt = new ArrayList<>();
        List<Integer> plaetze = new ArrayList<>();
        List<ItemStack> gelesen = new ArrayList<>();
        ItemStack[] alle = inventar.getContents();
        for (int i = 0; i < alle.length; i++) {
            ItemStack stapel = alle[i];
            if (stapel == null || stapel.getType().isAir()) {
                continue;
            }
            try {
                inhalt.add(new Abholgut(Ladenware.beschriftung(stapel),
                        Ladenware.alsText(stapel)));
                plaetze.add(i);
                gelesen.add(stapel.clone());
            } catch (RuntimeException fehler) {
                protokoll.log(Level.WARNING, "Shopabbau: ein Stapel bei " + welt + " "
                        + x + "/" + y + "/" + z + " (" + stapel.getType() + " x"
                        + stapel.getAmount() + ") liess sich nicht ins Abholfach fassen"
                        + " und bleibt in der Kiste.", fehler);
            }
        }
        List<Abholgut> fest = List.copyOf(inhalt);
        return new Shopabbau.Kiste() {
            @Override
            public List<Abholgut> inhalt() {
                return fest;
            }

            @Override
            public void leere() {
                try {
                    for (int n = 0; n < plaetze.size(); n++) {
                        int platz = plaetze.get(n);
                        if (gelesen.get(n).equals(inventar.getItem(platz))) {
                            inventar.setItem(platz, null);
                        }
                    }
                } catch (RuntimeException fehler) {
                    protokoll.log(Level.SEVERE, "Shopabbau: die Kiste bei " + welt + " "
                            + x + "/" + y + "/" + z + " liess sich nicht leeren - der"
                            + " Inhalt liegt schon im Abholfach.", fehler);
                }
            }
        };
    }

    @Override
    public void schildWeg(String welt, int x, int y, int z) {
        try {
            Block block = blockAn(welt, x, y, z);
            if (block != null && Tag.ALL_SIGNS.isTagged(block.getType())) {
                block.setType(Material.AIR, false);
            }
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Shopabbau: das Schild bei " + welt + " " + x
                    + "/" + y + "/" + z + " liess sich nicht entfernen.", fehler);
        }
    }

    private Block blockAn(String welt, int x, int y, int z) {
        for (World eine : server.getWorlds()) {
            if (eine.key().asString().equals(welt)) {
                return eine.getBlockAt(x, y, z);
            }
        }
        return null;
    }
}
