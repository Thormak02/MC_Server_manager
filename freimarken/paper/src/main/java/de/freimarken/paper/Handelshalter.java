package de.freimarken.paper;

import de.freimarken.kern.Spielerhandel;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

/**
 * Woran das Plugin ein Handelsfenster erkennt - und wo der offene Handel steht. Ein
 * Verzeichnis offener Handel gibt es nicht: Wer handelt, hat dieses Fenster offen.
 *
 * <p>Warum ein Halter und nicht der Titel, steht bei {@link Menuehalter}.
 */
final class Handelshalter implements InventoryHolder {

    private final Spielerhandel<ItemStack> handel;
    private final UUID wer;
    private final List<Long> tasten;
    private final Inventory inventar;

    /**
     * @param wer    wessen Fenster das ist
     * @param tasten die Betragstasten. Sie stehen fest, solange das Fenster offen ist: Eine
     *               Taste legt den Betrag dazu, den sie zeigt
     * @param bauer  baut das Inventar fuer diesen Halter
     */
    Handelshalter(Spielerhandel<ItemStack> handel, UUID wer, List<Long> tasten,
                  Function<InventoryHolder, Inventory> bauer) {
        this.handel = handel;
        this.wer = wer;
        this.tasten = tasten;
        this.inventar = bauer.apply(this);
    }

    static Optional<Handelshalter> von(Inventory inventar) {
        return inventar != null && inventar.getHolder(false) instanceof Handelshalter halter
                ? Optional.of(halter) : Optional.empty();
    }

    Spielerhandel<ItemStack> handel() {
        return handel;
    }

    UUID wer() {
        return wer;
    }

    List<Long> tasten() {
        return tasten;
    }

    @Override
    public Inventory getInventory() {
        return inventar;
    }
}
