package de.freimarken.paper;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Mitgliedswerte;
import de.freimarken.kern.Namensbild;
import java.util.Map;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.Style;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.entity.Horse;
import org.bukkit.inventory.HorseInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;

/**
 * Die Kosmetik am eigenen Pferd [09.12.2026, C14, Teil 7 D5]: Decke (Farbe der
 * LEDER-Pferderuestung) und Namensfarbe. Traeger ist der SPIELER - die Auswahl haengt am
 * Besitzer, ein neues oder gestorbenes Pferd aendert nichts. Das Fell bleibt Zuchtwahl beim
 * Kauf im Stall.
 *
 * <p>DIE EINE Stelle der Wirkung ist {@link #trageAuf}: Die Begleiterwache ruft sie beim
 * Erscheinen und beim Anlegen/Ablegen, die Rennleitung am Rennpferd.
 */
final class Pferdekosmetik {

    private Pferdekosmetik() {
    }

    /**
     * Was der Besitzer an seinem Pferd traegt - je Art eine Farbe (Name oder
     * {@code #rrggbb}), leer ohne.
     */
    record Stand(Optional<String> decke, Optional<String> namensfarbe) {

        /** Nichts angelegt. */
        static final Stand KEINE = new Stand(Optional.empty(), Optional.empty());

        Stand {
            if (decke == null || namensfarbe == null) {
                throw new IllegalArgumentException("Nichts ist Optional.empty(), null nicht");
            }
        }
    }

    /**
     * Der Stand aus Auswahl, Werten und Stufe - dieselbe Regel wie am Namen (Besitz vor
     * Leihe, nur-mitglied nur mit Stufe).
     */
    static Stand aus(Map<Kosmetikart, String> auswahl, Kosmetikwerte werte,
                     Optional<Mitgliedswerte.Stufe> stufe) {
        return new Stand(farbe(auswahl, werte, stufe, Kosmetikart.PFERDEDECKE),
                farbe(auswahl, werte, stufe, Kosmetikart.PFERDENAMENSFARBE));
    }

    private static Optional<String> farbe(Map<Kosmetikart, String> auswahl,
                                          Kosmetikwerte werte,
                                          Optional<Mitgliedswerte.Stufe> stufe,
                                          Kosmetikart art) {
        return Namensbild.getragen(auswahl, werte, stufe, art)
                .flatMap(posten -> posten.merkmal() instanceof Kosmetikposten.Pferdefarbe f
                        ? Optional.of(f.farbe()) : Optional.empty());
    }

    /** Die Decke wirkt NUR auf Lederruestung - Eisen, Gold und Diamant sind nicht faerbbar. */
    static boolean deckeWirkt(Material ruestung) {
        return ruestung == Material.LEATHER_HORSE_ARMOR;
    }

    /**
     * Ob das eigene Pferd laut Stall Lederruestung traegt [09.12.2026, C16] - DIESELBE Frage
     * wie am Pferd ({@link #deckeWirkt}), nur aus dem Stand. Kein Pferd, keine oder eine
     * andere Ruestung: nein.
     */
    static boolean traegtLeder(Optional<de.freimarken.kern.Pferdestand> stand) {
        return stand != null && stand.map(de.freimarken.kern.Pferdestand::ruestung)
                .map(name -> Material.getMaterial(name.toUpperCase(java.util.Locale.ROOT)))
                .filter(Pferdekosmetik::deckeWirkt).isPresent();
    }

    /**
     * DIE EINE Stelle [C14]: Decke und Namensfarbe auf ein Pferd. Abgelegt heisst: zurueck
     * zur Grundfarbe - so zeichnet derselbe Aufruf Anlegen und Ablegen.
     */
    static void trageAuf(Horse pferd, Stand stand) {
        if (pferd == null || stand == null) {
            return;
        }
        HorseInventory inventar = pferd.getInventory();
        ItemStack ruestung = inventar == null ? null : inventar.getArmor();
        if (ruestung != null && deckeWirkt(ruestung.getType())
                && ruestung.getItemMeta() instanceof LeatherArmorMeta leder) {
            leder.setColor(stand.decke().map(Pferdekosmetik::rgb).orElse(null));
            ruestung.setItemMeta(leder);
            inventar.setArmor(ruestung);
        }
        Component name = pferd.customName();
        if (name != null) {
            Optional<Style> stil = stand.namensfarbe().flatMap(Pferdekosmetik::stil);
            pferd.customName(name.color(stil.isPresent() ? stil.get().color() : null));
        }
    }

    /** Ein Farbname oder {@code #rrggbb} als Stil (Farbtafel) - leer, wenn unbekannt. */
    static Optional<Style> stil(String farbe) {
        try {
            return Optional.of(Farbtafel.farbstil(farbe));
        } catch (IllegalArgumentException unbekannt) {
            return Optional.empty();
        }
    }

    /** Dieselbe Farbe fuer das Leder - null, wenn unbekannt (dann Grundfarbe). */
    static Color rgb(String farbe) {
        return stil(farbe).map(Style::color).map(text -> Color.fromRGB(text.value()))
                .orElse(null);
    }
}
