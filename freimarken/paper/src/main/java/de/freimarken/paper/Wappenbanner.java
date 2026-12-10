package de.freimarken.paper;

import de.freimarken.kern.Bannerform;
import de.freimarken.kern.Wappen;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * Das Banner zu einem Wappen [09.12.2026, E6, A6]: je Zeichen ein Bannermuster, unten
 * zuerst (Reihenfolge = Ebene). Die Muster kommen aus EINER einsetzbaren Funktion - im
 * Spiel die Registry ({@link #ausRegistry}), in den Proben ein Text. Befragt wird sie nur
 * beim Bau (Start); fehlt ein Muster, gibt es je Form eine Klage, und das Menue blendet
 * die Form aus.
 *
 * @param <T> das Muster - {@code PatternType} im Spiel
 */
final class Wappenbanner<T> {

    /** Die Marke am Banner: die UUID des Traegers (PDC, Text). */
    static final String MARKE = "freimarken:wappen";

    /**
     * Ob ein Gegenstand ein Wappenbanner ist [09.12.2026, A11, geld-3]: ein Banner UND die
     * Marke. Die Marke allein reicht nicht - traegt sie einmal ein anderer Gegenstand, ist er
     * kein Banner. Rein auf gelesenen Werten; das Lesen bleibt in der Hand der Wache, weil
     * ein Gegenstand ohne Server nicht zu bauen ist.
     *
     * @param art   der Minecraft-Name des Materials ohne Namensraum, etwa {@code red_banner}
     * @param marke der Text unter {@link #MARKE}, {@code null} = keine Marke
     */
    static boolean istWappenbanner(String art, String marke) {
        return art != null && art.endsWith("_banner") && marke != null && !marke.isBlank();
    }

    /** Der Schluessel der Marke - EIN Exemplar fuer Lesen und Schreiben [A12]. */
    private static final org.bukkit.NamespacedKey SCHLUESSEL =
            java.util.Objects.requireNonNull(org.bukkit.NamespacedKey.fromString(MARKE));

    /**
     * Die Marke fuer einen Gegenstand, der aus einem Bannerblock faellt [A12, Pruefer 11
     * Befund 2]: die Marke des Blocks, wenn der Gegenstand ein Banner ist - dieselbe Regel wie
     * {@link #istWappenbanner}. Rein auf gelesenen Werten.
     *
     * @param art        Material des Gegenstands ohne Namensraum, etwa {@code red_banner}
     * @param blockMarke die Marke im PDC des Blocks, {@code null} = keine
     * @return die Marke, die der Gegenstand bekommt; {@code null} = keine
     */
    static String markeFuerAbwurf(String art, String blockMarke) {
        return istWappenbanner(art, blockMarke) ? blockMarke : null;
    }

    /** Die Marke in einem PDC (Gegenstand oder Block); {@code null} = keine. */
    static String markeAus(org.bukkit.persistence.PersistentDataContainer pdc) {
        return pdc == null ? null
                : pdc.get(SCHLUESSEL, org.bukkit.persistence.PersistentDataType.STRING);
    }

    /**
     * Die EINE Stelle, die die Marke schreibt [A12] - an den neuen Gegenstand
     * ({@link #gegenstand}), an den gesetzten Bannerblock (Wappenbannerwache) und zurueck an
     * den Gegenstand, der beim Abbau faellt ({@link #markeVomBlock}).
     */
    static void markiere(org.bukkit.persistence.PersistentDataContainer pdc, String marke) {
        pdc.set(SCHLUESSEL, org.bukkit.persistence.PersistentDataType.STRING, marke);
    }

    /**
     * Haengt die Marke eines abgebauten Bannerblocks wieder an den Gegenstand [A12]: Vanilla
     * kopiert beim Abbau nur feste Komponenten, custom_data (die Marke) nicht. Fuer den Abbau
     * (Wappenbannerwache) und den Rueckbau (Rueckbau.uebernimmTeile, Bahn B).
     *
     * @param zustand der Block VOR dem Abbau
     * @param art     Material des Gegenstands ohne Namensraum
     * @param meta    die Meta des Gegenstands - der Aufrufer setzt sie danach zurueck
     * @return ob eine Marke geschrieben wurde
     */
    static boolean markeVomBlock(org.bukkit.block.BlockState zustand, String art,
                                 org.bukkit.inventory.meta.ItemMeta meta) {
        if (!(zustand instanceof org.bukkit.block.TileState block) || meta == null) {
            return false;
        }
        String marke = markeFuerAbwurf(art, markeAus(block.getPersistentDataContainer()));
        if (marke == null) {
            return false;
        }
        markiere(meta.getPersistentDataContainer(), marke);
        return true;
    }

    /** Eine Ebene: Muster und Farbe (Minecraft-Name). */
    record Ebene<T>(T muster, String farbe) {
    }

    private final Map<Bannerform, T> muster = new EnumMap<>(Bannerform.class);
    private final List<String> klagen = new ArrayList<>();

    Wappenbanner(Function<String, T> quelle) {
        for (Bannerform form : Bannerform.values()) {
            T gefunden;
            try {
                gefunden = quelle.apply(form.muster());
            } catch (RuntimeException fehler) {
                gefunden = null;
            }
            if (gefunden == null) {
                klagen.add("Wappenrolle: Bannermuster minecraft:" + form.muster()
                        + " fehlt - die Form " + form.schluessel()
                        + " ist im Menue ausgeblendet.");
            } else {
                muster.put(form, gefunden);
            }
        }
    }

    /** Die Registry des Servers als Quelle - braucht einen laufenden Server. */
    static Wappenbanner<org.bukkit.block.banner.PatternType> ausRegistry() {
        return new Wappenbanner<>(schluessel -> io.papermc.paper.registry.RegistryAccess
                .registryAccess()
                .getRegistry(io.papermc.paper.registry.RegistryKey.BANNER_PATTERN)
                .get(org.bukkit.NamespacedKey.minecraft(schluessel)));
    }

    /** Je fehlendem Muster eine Zeile - leer, wenn alle da sind. */
    List<String> klagen() {
        return List.copyOf(klagen);
    }

    /** Ob diese Form im Spiel zu legen ist. */
    boolean verfuegbar(Bannerform form) {
        return muster.containsKey(form);
    }

    /** Ob jedes Zeichen dieses Wappens zu legen ist. */
    boolean legbar(Wappen wappen) {
        return ebenen(wappen).isPresent();
    }

    /** Die Ebenen eines Wappens, unten zuerst - leer, wenn ein Muster fehlt. */
    Optional<List<Ebene<T>>> ebenen(Wappen wappen) {
        List<Ebene<T>> ebenen = new ArrayList<>();
        for (Wappen.Zeichen z : wappen.zeichen()) {
            T m = muster.get(z.form());
            if (m == null) {
                return Optional.empty();
            }
            ebenen.add(new Ebene<>(m, z.farbe()));
        }
        return Optional.of(List.copyOf(ebenen));
    }

    /**
     * Die Bukkit-Naht: das Banner als Gegenstand mit Mustern, Marke (Traeger) und Lore.
     * Nur im Spiel - {@code new ItemStack} braucht einen Server.
     */
    static org.bukkit.inventory.ItemStack gegenstand(
            Wappenbanner<org.bukkit.block.banner.PatternType> banner, Wappen wappen,
            UUID traeger, List<net.kyori.adventure.text.Component> lore) {
        org.bukkit.Material art = org.bukkit.Material.matchMaterial(wappen.grund() + "_banner");
        if (art == null) {
            throw new IllegalStateException("Kein Banner zur Grundfarbe " + wappen.grund());
        }
        org.bukkit.inventory.ItemStack stueck = new org.bukkit.inventory.ItemStack(art);
        org.bukkit.inventory.meta.BannerMeta meta =
                (org.bukkit.inventory.meta.BannerMeta) stueck.getItemMeta();
        legeMuster(meta, banner, wappen);
        markiere(meta.getPersistentDataContainer(), traeger.toString());
        meta.lore(lore);
        stueck.setItemMeta(meta);
        return stueck;
    }

    /**
     * Die EINE Muster-Rechnung [09.12.2026, A18]: die Zeichen eines Wappens als Bannermuster,
     * unten zuerst - fuer das Banner ({@link #gegenstand}) UND den Schild beim
     * Ruestungsschmied ({@code ShieldMeta} ist ein {@code BannerMeta}). Setzt die Liste
     * ganz; was vorher dort lag, ist weg. Nur im Spiel.
     */
    static void legeMuster(org.bukkit.inventory.meta.BannerMeta meta,
                           Wappenbanner<org.bukkit.block.banner.PatternType> banner,
                           Wappen wappen) {
        List<org.bukkit.block.banner.Pattern> liste = new ArrayList<>();
        for (Ebene<org.bukkit.block.banner.PatternType> e : banner.ebenen(wappen)
                .orElseThrow()) {
            liste.add(new org.bukkit.block.banner.Pattern(org.bukkit.DyeColor.valueOf(
                    e.farbe().toUpperCase(Locale.ROOT)), e.muster()));
        }
        meta.setPatterns(liste);
    }
}
