package de.freimarken.paper;

import de.freimarken.kern.Handelsrechnung;
import de.freimarken.kern.Handelsrechnung.Stapel;
import de.freimarken.kern.Handelswerte;
import de.freimarken.kern.Spielerhandel.Posten;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * Die Rucksaecke im direkten Handel: 36 Plaetze, ohne Ruestung und zweite Hand.
 *
 * <p>Was Bukkit aus einem Rucksack herausgibt, ist der ECHTE Gegenstand - wer ihn aendert,
 * aendert den Rucksack. Darum entsteht hier jeder Gegenstand als Kopie, und es wird keiner
 * veraendert.
 */
final class Handelsgepaeck implements Handelsvollzug.Gepaeck<ItemStack> {

    private final Function<UUID, Player> spieler;
    private final Supplier<Handelswerte> werte;

    Handelsgepaeck(Function<UUID, Player> spieler, Supplier<Handelswerte> werte) {
        this.spieler = spieler;
        this.werte = werte;
    }

    /** Ob beide da und am Leben sind und nah genug beieinander stehen. */
    static boolean beisammen(Player a, Player b, long reichweite) {
        if (a == null || b == null || a.isDead() || b.isDead()) {
            return false; // Ein Toter verloere, was er bekommt.
        }
        return reichweite == Handelswerte.UEBERALL || a.getWorld().equals(b.getWorld())
                && a.getLocation().distance(b.getLocation()) <= reichweite;
    }

    /**
     * Ob ihm etwas vor die Fuesse fiele, ginge sein Fenster jetzt zu: Was am Mauszeiger haengt
     * oder in einer Werkbank liegt, kommt dann in den Rucksack - und der ist voll.
     */
    static boolean haendeVoll(Player wer) {
        return wer.getInventory().firstEmpty() == -1 && !(wer.getItemOnCursor().isEmpty()
                && wer.getOpenInventory().getTopInventory().isEmpty());
    }

    @Override
    public Optional<HandelSatz> hindernis(UUID a, UUID b) {
        if (!werte.get().an()) {
            return Optional.of(HandelSatz.ABGESCHALTET);
        }
        return beisammen(spieler.apply(a), spieler.apply(b), werte.get().reichweite())
                ? Optional.empty() : Optional.of(HandelSatz.AUSEINANDER);
    }

    @Override
    public SortedMap<Integer, Stapel<ItemStack>> inhalt(UUID wer) {
        return lies(rucksack(wer).getStorageContents());
    }

    @Override
    public Handelsrechnung<ItemStack> rechnung(UUID wer) {
        PlayerInventory rucksack = rucksack(wer);
        return new Handelsrechnung<>(rucksack.getStorageContents().length, ItemStack::isSimilar,
                stueck -> Math.min(stueck.getMaxStackSize(), rucksack.getMaxStackSize()));
    }

    @Override
    public Handelsvollzug.Ladung<ItemStack> baue(UUID wer,
                                                 SortedMap<Integer, Stapel<ItemStack>> inhalt) {
        PlayerInventory rucksack = rucksack(wer);
        ItemStack[] plaetze = new ItemStack[rucksack.getStorageContents().length];
        inhalt.forEach((platz, stapel) ->
                plaetze[platz] = stapel.muster().asQuantity(stapel.menge()));
        return new Handelsvollzug.Ladung<>() {
            @Override
            public SortedMap<Integer, Stapel<ItemStack>> inhalt() {
                return lies(plaetze);
            }

            @Override
            public void setze() {
                rucksack.setStorageContents(plaetze);
            }
        };
    }

    @Override
    public String beschreibe(Posten<ItemStack> posten) {
        return Ladenware.beschriftung(posten.ware().asQuantity(posten.menge()));
    }

    @Override
    public void speichere(UUID wer) {
        spieler.apply(wer).saveData();
    }

    private PlayerInventory rucksack(UUID wer) {
        return spieler.apply(wer).getInventory();
    }

    private static SortedMap<Integer, Stapel<ItemStack>> lies(ItemStack[] plaetze) {
        SortedMap<Integer, Stapel<ItemStack>> inhalt = new TreeMap<>();
        for (int platz = 0; platz < plaetze.length; platz++) {
            ItemStack stueck = plaetze[platz];
            if (stueck != null && !stueck.isEmpty()) {
                inhalt.put(platz, new Stapel<>(stueck.asOne(), stueck.getAmount()));
            }
        }
        return inhalt;
    }
}
