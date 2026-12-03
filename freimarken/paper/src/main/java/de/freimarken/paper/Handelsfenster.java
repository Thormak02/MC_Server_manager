package de.freimarken.paper;

import de.freimarken.kern.Spielerhandel;
import de.freimarken.kern.Spielerhandel.Posten;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongSupplier;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * Die zwei Fenster eines Handels: oeffnen, zeichnen, schliessen. Darin liegen nur KOPIEN; was
 * ein Klick bewirkt, entscheidet die {@link Handelswache}.
 */
final class Handelsfenster implements Handelsvollzug.Tisch<ItemStack> {

    /** Was nur ein laufender Server bauen kann. */
    interface Hand {

        Inventory inventar(InventoryHolder halter, int faecher, Component titel);

        ItemStack knopf(Material art, Component name, List<Component> zeilen);

        static Hand ueberBukkit() {
            return new Hand() {
                @Override
                public Inventory inventar(InventoryHolder halter, int faecher,
                                          Component titel) {
                    return Bukkit.createInventory(halter, faecher, titel);
                }

                @Override
                public ItemStack knopf(Material art, Component name, List<Component> zeilen) {
                    return Menuehand.knopf(art, name, zeilen);
                }
            };
        }
    }

    /**
     * So oft wird ein offenes Fenster neu gezeichnet. Ohne Klick aendert sich nur eines: Die
     * Sperre laeuft ab, und "Bestaetigen" geht auf.
     */
    private static final long TAKTE = 10L;

    private final Hand hand;
    private final Function<UUID, Player> spieler;
    private final Sprache sprache;
    private final Spaeter spaeter;
    private final LongSupplier uhr;

    Handelsfenster(Hand hand, Function<UUID, Player> spieler, Sprache sprache, Spaeter spaeter,
                   LongSupplier uhr) {
        this.hand = hand;
        this.spieler = spieler;
        this.sprache = sprache;
        this.spaeter = spaeter;
        this.uhr = uhr;
    }

    /** Das Handelsfenster, das er gerade offen hat. */
    static Optional<Handelshalter> offenBei(Player wer) {
        return Handelshalter.von(wer.getOpenInventory().getTopInventory());
    }

    void oeffne(Spielerhandel<ItemStack> handel, Player a, Player b, List<Long> tasten) {
        List<Player> beide = List.of(a, b);
        // Erst bei BEIDEN zu: Was einer am Mauszeiger haelt, kommt damit in den Rucksack
        // zurueck und fehlt nicht in der Platzrechnung. Dass dort Platz ist, hat der Befehl
        // gefragt.
        beide.forEach(Player::closeInventory);
        for (Player wer : beide) {
            UUID kennung = wer.getUniqueId();
            Handelshalter halter = new Handelshalter(handel, kennung, tasten,
                    neu -> hand.inventar(neu, Handelsfach.FAECHER, sprache.eineZeile(
                            HandelSatz.TITEL, name(handel.andere(kennung)))));
            zeichne(halter);
            if (wer.openInventory(halter.getInventory()) == null) {
                beende(handel, HandelSatz.ABGEBROCHEN);
                return;
            }
        }
        schlage(handel);
    }

    private void schlage(Spielerhandel<ItemStack> handel) {
        if (handel.zustand() != Spielerhandel.Zustand.ZU) {
            zeichne(handel);
            spaeter.in(TAKTE, () -> schlage(handel));
        }
    }

    void zeichne(Spielerhandel<ItemStack> handel) {
        fenster(handel).forEach(this::zeichne);
    }

    private void zeichne(Handelshalter halter) {
        Spielerhandel<ItemStack> handel = halter.handel();
        Handelsbild<ItemStack> bild = Handelsbild.von(handel, halter.wer(),
                Spielername.von(handel.andere(halter.wer())), halter.tasten(), sprache::betrag,
                uhr.getAsLong());
        for (int fach = 0; fach < Handelsfach.FAECHER; fach++) {
            Posten<ItemStack> posten = bild.ware().get(fach);
            Handelsbild.Knopf knopf = bild.knoepfe().get(fach);
            halter.getInventory().setItem(fach, posten != null
                    ? posten.ware().asQuantity(posten.menge())
                    : knopf != null ? baue(knopf) : null);
        }
    }

    private ItemStack baue(Handelsbild.Knopf knopf) {
        return hand.knopf(knopf.art(), sprache.eineZeile(knopf.name(), knopf.werte()),
                knopf.hinweise().stream()
                        .map(hinweis -> sprache.eineZeile(hinweis, knopf.werte())).toList());
    }

    /**
     * Beendet den Handel. Der Zustand wechselt sofort, die Fenster gehen im naechsten Takt zu:
     * Gerufen wird auch aus einem Klick heraus, und dort darf keines zugehen.
     */
    @Override
    public void beende(Spielerhandel<ItemStack> handel, HandelSatz satz) {
        if (!handel.schliesse()) {
            return;
        }
        spaeter.in(1L, () -> fenster(handel)
                .forEach(halter -> spieler.apply(halter.wer()).closeInventory()));
        sende(handel, satz, Einsatz.keine());
    }

    @Override
    public void sage(Spielerhandel<ItemStack> handel, HandelSatz satz, UUID wen) {
        sende(handel, satz, name(wen));
    }

    /**
     * Beim Abschalten: Danach hoert niemand mehr auf Klicks, und die Kopien in den Fenstern
     * waeren Gegenstaende zum Mitnehmen.
     */
    void brichAllesAb(Collection<? extends Player> anwesende) {
        for (Player wer : anwesende) {
            offenBei(wer).ifPresent(halter -> {
                if (halter.handel().schliesse()) {
                    sende(halter.handel(), HandelSatz.ABGEBROCHEN, Einsatz.keine());
                }
                wer.closeInventory();
            });
        }
    }

    /** Die noch offenen Fenster dieses Handels, hoechstens zwei. */
    private List<Handelshalter> fenster(Spielerhandel<ItemStack> handel) {
        return beide(handel).stream().flatMap(wer -> offenBei(wer).stream())
                .filter(halter -> halter.handel() == handel).toList();
    }

    private List<Player> beide(Spielerhandel<ItemStack> handel) {
        return List.of(handel.a(), handel.b()).stream().map(spieler)
                .filter(wer -> wer != null).toList();
    }

    private void sende(Spielerhandel<ItemStack> handel, HandelSatz satz, Einsatz werte) {
        beide(handel).forEach(wer -> sprache.sende(wer, satz, werte));
    }

    private static Einsatz name(UUID wer) {
        return Einsatz.von("name", Spielername.von(wer));
    }
}
