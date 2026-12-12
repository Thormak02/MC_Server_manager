package de.freimarken.paper;

import de.freimarken.kern.Blockort;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Truhenbuchablage;
import de.freimarken.kern.Truhenzeile;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.block.Container;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * Der Rueckweg fuer Behaelterinhalte [12.12.2026, G42] - entnommene Ware zurueck in den
 * Behaelter, eingelegte heraus.
 *
 * <p><b>Dupe-sicher in drei Riegeln:</b>
 * <ol>
 *   <li>Jede Zeile wird ZUERST gemerkt ({@link Truhenbuchablage#merkeZurueckgenommen}) und
 *       nur bearbeitet, wenn GENAU dieser Lauf sie umgestellt hat - zwei Laeufe ueber
 *       dieselbe Zeile wirken also hoechstens einmal. Bricht der Server dazwischen ab,
 *       fehlt Ware, sie verdoppelt sich nie.</li>
 *   <li>Eingelegtes wird nur genommen, soweit es NOCH DA ist, und nur dieselbe Gestalt
 *       (nie "irgendein Diamant").</li>
 *   <li>Entnommenes wird nur ganz zurueckgelegt; passt es nicht (oder fehlt der
 *       Behaelter), wird die Zeile wieder freigegeben und bleibt fuer spaeter offen.</li>
 *   <li>Truhenzeilen (Einlage wie Entnahme) laufen NUR fuer einen ausdruecklich genannten
 *       Spieler zurueck und nie aus einer unsicheren Zeile ({@link Truhenzeile#unsicher()})
 *       [G42-Behebung, Nacharbeit]: Ohne Spielerfilter laege sonst die eigene Entnahme des
 *       Besitzers zurueck oder seine zurueckgelegte eigene Ware ginge heraus, und bei
 *       unsicherer Zuordnung (zweiter Betrachter, Trichter, Kistenshop) stuende dieselbe
 *       Bewegung zweimal im Buch oder gehoerte jemand anderem. Solche Zeilen bleiben offen
 *       und werden nur gemeldet ({@code nurGemeldet}).</li>
 *   <li>Gemerkt und freigegeben wird gebuendelt (je EIN Aufruf), weil der Lauf im
 *       Hauptfaden steht und bis zu {@code hoechstens} Zeilen trifft.</li>
 * </ol>
 * Neueste Zeile zuerst - ein Rueckweg nimmt die juengste Bewegung als erste zurueck.
 */
final class Truhenrueckweg {

    /** Die Naht zur Welt. */
    interface Hand {
        /** Legt die Menge dieser Gestalt ganz in den Behaelter - oder gar nichts. */
        boolean lege(Blockort ort, String gestalt, int menge);

        /** Nimmt bis zu menge Stueck dieser Gestalt heraus; -1, wenn kein Behaelter. */
        int nimm(Blockort ort, String gestalt, int menge);
    }

    /**
     * Der Bericht: ganz zurueck, nur teilweise (Ware nicht mehr da), offen gelassen,
     * zu viele, nur gemeldet (Zeile ohne Spielerfilter oder unsicher zugeordnet).
     */
    record Ergebnis(int zurueck, int teilweise, int offenGelassen, int zuViele,
                    int nurGemeldet) {
        Ergebnis(int zurueck, int teilweise, int offenGelassen, int zuViele) {
            this(zurueck, teilweise, offenGelassen, zuViele, 0);
        }
    }

    private final Truhenbuchablage ablage;
    private final Hand hand;
    private final Logger protokoll;

    Truhenrueckweg(Truhenbuchablage ablage, Hand hand, Logger protokoll) {
        if (ablage == null || hand == null || protokoll == null) {
            throw new IllegalArgumentException("Ablage, Hand und Protokoll sind Pflicht");
        }
        this.ablage = ablage;
        this.hand = hand;
        this.protokoll = protokoll;
    }

    /**
     * Rollt alle offenen Behaelterzeilen im Kasten und Fenster zurueck, {@code spieler}
     * {@code null} heisst alle. Mehr als {@code hoechstens} Zeilen: nichts geschieht,
     * {@code zuViele} sagt es (kein halber Rueckweg).
     */
    Ergebnis fuehre(String welt, Quader kasten, Instant von, Instant bis, UUID spieler,
                    int hoechstens, String wer) {
        List<Truhenzeile> zeilen = ablage.offene(welt, kasten, von, bis, spieler,
                hoechstens + 1);
        if (zeilen.size() > hoechstens) {
            return new Ergebnis(0, 0, 0, zeilen.size());
        }
        List<Truhenzeile> neuesteZuerst = new ArrayList<>(zeilen);
        java.util.Collections.reverse(neuesteZuerst);
        int zurueck = 0;
        int teilweise = 0;
        int offenGelassen = 0;
        int nurGemeldet = 0;
        List<Truhenzeile> kandidaten = new ArrayList<>();
        for (Truhenzeile zeile : neuesteZuerst) {
            if (spieler == null || zeile.unsicher()) {
                nurGemeldet++;
            } else {
                kandidaten.add(zeile);
            }
        }
        List<Long> nummern = new ArrayList<>();
        for (Truhenzeile zeile : kandidaten) {
            nummern.add(zeile.id());
        }
        java.util.Set<Long> gemerkt = new java.util.HashSet<>(
                nummern.isEmpty() ? List.of() : ablage.merkeZurueckgenommen(nummern));
        List<Long> freigeben = new ArrayList<>();
        for (Truhenzeile zeile : kandidaten) {
            if (!gemerkt.contains(zeile.id())) {
                continue;
            }
            if (zeile.eingelegt()) {
                int genommen = hand.nimm(zeile.ort(), zeile.gestalt(), zeile.menge());
                if (genommen < 0) {
                    freigeben.add(zeile.id());
                    offenGelassen++;
                } else if (genommen < zeile.menge()) {
                    teilweise++;
                } else {
                    zurueck++;
                }
            } else if (hand.lege(zeile.ort(), zeile.gestalt(), -zeile.menge())) {
                zurueck++;
            } else {
                freigeben.add(zeile.id());
                offenGelassen++;
            }
        }
        if (!freigeben.isEmpty()) {
            ablage.gibFrei(freigeben);
        }
        protokoll.info("Truhen-Rueckweg von " + wer + " in " + welt + " "
                + kasten.alsText() + ": " + zurueck + " Zeilen zurueck, " + teilweise
                + " nur teilweise (Ware nicht mehr da), " + offenGelassen
                + " offen gelassen (kein Behaelter oder kein Platz), " + nurGemeldet
                + " Zeilen nur gemeldet (ohne Spieler oder unsicher zugeordnet).");
        return new Ergebnis(zurueck, teilweise, offenGelassen, 0, nurGemeldet);
    }

    /** Die Hand ueber Bukkit: Behaelter am Ort, ganze Doppeltruhe. */
    static Hand ueberBukkit(Server server) {
        return new Hand() {
            @Override
            public boolean lege(Blockort ort, String gestalt, int menge) {
                Inventory inventar = inventar(ort);
                if (inventar == null) {
                    return false;
                }
                ItemStack vorlage = Behaelterwache.ausGestalt(gestalt);
                if (platz(inventar, vorlage) < menge) {
                    return false;
                }
                int rest = menge;
                while (rest > 0) {
                    int jetzt = Math.min(rest, vorlage.getMaxStackSize());
                    ItemStack stapel = vorlage.clone();
                    stapel.setAmount(jetzt);
                    inventar.addItem(stapel);
                    rest -= jetzt;
                }
                return true;
            }

            @Override
            public int nimm(Blockort ort, String gestalt, int menge) {
                Inventory inventar = inventar(ort);
                if (inventar == null) {
                    return -1;
                }
                ItemStack vorlage = Behaelterwache.ausGestalt(gestalt);
                int genommen = 0;
                ItemStack[] inhalt = inventar.getContents();
                for (int platz = 0; platz < inhalt.length && genommen < menge; platz++) {
                    ItemStack stapel = inhalt[platz];
                    if (stapel == null || !stapel.isSimilar(vorlage)) {
                        continue;
                    }
                    int weg = Math.min(stapel.getAmount(), menge - genommen);
                    stapel.setAmount(stapel.getAmount() - weg);
                    inventar.setItem(platz, stapel.getAmount() > 0 ? stapel : null);
                    genommen += weg;
                }
                return genommen;
            }

            private Inventory inventar(Blockort ort) {
                for (World welt : server.getWorlds()) {
                    if (welt.key().asString().equals(ort.welt())) {
                        if (welt.getBlockAt(ort.x(), ort.y(), ort.z())
                                .getState(false) instanceof Container behaelter) {
                            return behaelter.getInventory();
                        }
                        return null;
                    }
                }
                return null;
            }

            /** Pessimistisch: nur leere Plaetze und gleiche Stapel (isSimilar) zaehlen. */
            private int platz(Inventory inventar, ItemStack vorlage) {
                int frei = 0;
                for (ItemStack stapel : inventar.getStorageContents()) {
                    if (stapel == null || stapel.getType().isAir()) {
                        frei += vorlage.getMaxStackSize();
                    } else if (stapel.isSimilar(vorlage)) {
                        frei += Math.max(0, stapel.getMaxStackSize() - stapel.getAmount());
                    }
                }
                return frei;
            }
        };
    }
}
