package de.freimarken.paper;

import de.freimarken.kern.Abholablage;
import de.freimarken.kern.Abholgut;
import de.freimarken.kern.Bankfachbuch;
import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Rueckbauablage;
import de.freimarken.kern.Rueckbaujournal;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Nameable;
import org.bukkit.World;
import org.bukkit.block.Banner;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Campfire;
import org.bukkit.block.Chest;
import org.bukkit.block.DecoratedPot;
import org.bukkit.block.Skull;
import org.bukkit.block.data.BlockData;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BannerMeta;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

/**
 * Der Rueckbau der Miethaeuser [09.12.2026, B9] - EINE Regel fuer jedes Vertragsende und den
 * Neustart: Ein Haus mit Journalzeilen und OHNE laufenden Vertrag wird zurueckgebaut.
 * Kuendigung, Raeumung im Lauf, Raeumung durch das Team und ein Neustart mitten im
 * Rueckbau landen alle hier, ohne dass einer von ihnen den Rueckbau ausloest.
 *
 * <p><b>Je Ort, in dieser Reihenfolge</b> (nie verlieren - Platz vor Geld):
 * <ol>
 *   <li>der Ursprung muss lesbar sein, sonst bleibt der Ort stehen und es wird geklagt;</li>
 *   <li>Gut (der Block, der jetzt dort steht, als Gegenstand in seiner Stueckzahl und mit
 *       Mustern/Profil/Scherben/Name, ein Topf mit Pflanze als zwei; zweiteilige Bloecke nur
 *       einmal, ein Kerzenkuchen als Kuchen und Kerze) und Inhalt gesetzter Bloecke mit
 *       Inventar oder Lagerfeuer-Plaetzen ZUERST ins Kaemmerer-Abholfach des
 *       Mieters - scheitert das, geschieht an diesem Ort nichts;</li>
 *   <li>DANN der Ursprung (Behaelter vorher geleert, ohne Physik);</li>
 *   <li>DANN die Journalzeile vergessen (Arbeitsspeicher sofort, Datenbank ueber den
 *       Schreiber).</li>
 * </ol>
 * Bekannte Kante: Stirbt der Server zwischen 2 und 4 oder scheitert das Vergessen in der
 * Datenbank, laeuft dieser EINE Ort nach dem Neustart noch einmal - dann liegt sein Gut
 * doppelt im Fach (ein Ort, nie mehr).
 *
 * <p>Der Takt ist ein EIGENER ({@code runTaskTimer}), nie der Bankfach-Mitlaeufer.
 */
final class Rueckbau {

    /** Die Naht zur Welt - im Spiel {@link ImSpiel}, in den Proben eine Attrappe. */
    interface Welt {
        /** Der BlockData-Text, der jetzt am Ort steht (laedt den Chunk). */
        String jetzt(Haus.Punkt ort);

        /** Ob der Ursprung sich setzen laesst (lesbar, in der Weltgrenze). */
        boolean setzbar(Haus.Punkt ort, String ursprung);

        /** Der Block als Gegenstand und der Inhalt eines Behaelters - ohne etwas zu aendern. */
        List<Abholgut> gut(Haus.Punkt ort);

        /**
         * Wie {@link #gut(Haus.Punkt)}; nennt dazu jeden Materialnamen, der keinen Gegenstand
         * hat und darum nicht ins Gut kommt [B15] - der Rueckbau klagt ihn einmal je Haus.
         */
        default List<Abholgut> gut(Haus.Punkt ort, Consumer<String> ohneGegenstand) {
            return gut(ort);
        }

        /** Leert einen Behaelter und setzt den Ursprung - ohne Physik. */
        void setze(Haus.Punkt ort, String ursprung);
    }

    /** Ein Gegenstand aus einem Block: Bukkit-Materialname und Stueckzahl [B11, geld-1]. */
    record Stueck(String material, int anzahl) {
    }

    /** Topfpflanzen, deren Gegenstand anders heisst als das X in potted_X [B11, geld-1]. */
    static final Map<String, String> TOPF_AUSNAHMEN = Map.of(
            "azalea_bush", "azalea",
            "flowering_azalea_bush", "flowering_azalea");

    /** Eigenschaften, deren Zahl die Stueckzahl des gesetzten Blocks ist [B11, geld-1]. */
    static final List<String> STUECK_EIGENSCHAFTEN = List.of("candles", "pickles", "eggs",
            "flower_amount", "segment_amount", "layers");

    /**
     * Was der Rueckbau fuer einen Block zurueckgibt - rein aus dem BlockData-Text und dem
     * Namen des Platzierungsmaterials, ohne Server [B11]. Eine zweite Haelfte (die EINE
     * Regel {@link Ausbauwache#zweiteHaelfte}) gibt nichts; ein Topf mit Pflanze gibt Topf
     * UND Pflanze; sonst das Platzierungsmaterial in der Stueckzahl. Ob ein Name ein
     * Gegenstand ist, fragt erst die Naht.
     */
    static List<Stueck> stuecke(String blockdaten, String platzierung) {
        if (blockdaten == null || Ausbauwache.zweiteHaelfte(blockdaten)) {
            return List.of();
        }
        String art = art(blockdaten);
        List<Stueck> kuchen = kerzenkuchen(art);
        if (!kuchen.isEmpty()) {
            return kuchen;
        }
        if (art.startsWith("potted_")) {
            String pflanze = art.substring("potted_".length());
            pflanze = TOPF_AUSNAHMEN.getOrDefault(pflanze, pflanze);
            return List.of(new Stueck("FLOWER_POT", 1),
                    new Stueck(pflanze.toUpperCase(Locale.ROOT), 1));
        }
        if (platzierung == null || platzierung.isEmpty()) {
            return List.of();
        }
        return List.of(new Stueck(platzierung, stueckzahl(blockdaten)));
    }

    /**
     * Ein Kerzenkuchen gibt einen Kuchen UND seine Kerze [B15] - rein ueber den Blocktyp
     * ({@code red_candle_cake} oder {@code RED_CANDLE_CAKE}, mit oder ohne Namensraum), nie
     * ueber das Platzierungsmaterial (fuer candle_cake ungemessen). Kein Kerzenkuchen: leer.
     */
    static List<Stueck> kerzenkuchen(String blocktyp) {
        if (blocktyp == null) {
            return List.of();
        }
        String name = blocktyp.substring(blocktyp.indexOf(':') + 1).toUpperCase(Locale.ROOT);
        if (!name.equals("CANDLE_CAKE") && !name.endsWith("_CANDLE_CAKE")) {
            return List.of();
        }
        String kerze = name.substring(0, name.length() - "_CAKE".length());
        return List.of(new Stueck("CAKE", 1), new Stueck(kerze, 1));
    }

    /**
     * Die Stueckzahl eines gesetzten Blocks [B11, geld-1]: doppelte Stufe 2, Kerzen, Seegurken,
     * Schildkroeteneier, Blueten, Laub und Schneeschichten nach ihrer Zahl; sonst 1.
     */
    static int stueckzahl(String blockdaten) {
        if ("double".equals(eigenschaft(blockdaten, "type"))) {
            return 2;
        }
        for (String name : STUECK_EIGENSCHAFTEN) {
            String wert = eigenschaft(blockdaten, name);
            if (wert != null && wert.matches("[1-9][0-9]?")) {
                return Integer.parseInt(wert);
            }
        }
        return 1;
    }

    /** Der Wert einer Eigenschaft im BlockData-Text ({@code name=wert}) - oder null. */
    static String eigenschaft(String blockdaten, String name) {
        int auf = blockdaten == null ? -1 : blockdaten.indexOf('[');
        int zu = auf < 0 ? -1 : blockdaten.lastIndexOf(']');
        if (zu < auf + 1) {
            return null;
        }
        for (String paar : blockdaten.substring(auf + 1, zu).split(",")) {
            int gleich = paar.indexOf('=');
            if (gleich > 0 && paar.substring(0, gleich).trim().equals(name)) {
                return paar.substring(gleich + 1).trim();
            }
        }
        return null;
    }

    /** Der Blockname ohne Namensraum und Eigenschaften ({@code potted_fern}). */
    private static String art(String blockdaten) {
        int klammer = blockdaten.indexOf('[');
        String name = klammer < 0 ? blockdaten : blockdaten.substring(0, klammer);
        return name.substring(name.indexOf(':') + 1);
    }

    private final Rueckbaujournal journal;
    private final Rueckbauablage ablage;
    private final Abholablage fach;
    private final Function<String, Hausvertrag> vertrag;
    private final Supplier<Instant> uhr;
    private final Executor schreiber;
    private final BiConsumer<UUID, String> fertig;
    private final Logger protokoll;
    /** Je Haus im Rueckbau die schon geklagten Materialien ohne Gegenstand [B15]. */
    private final Map<String, Set<String>> ohneGegenstandGeklagt = new HashMap<>();

    /**
     * @param fertig bekommt Mieter und Hausschluessel, wenn ein Haus fertig zurueckgebaut ist
     */
    Rueckbau(Rueckbaujournal journal, Rueckbauablage ablage, Abholablage fach,
             Function<String, Hausvertrag> vertrag, Supplier<Instant> uhr, Executor schreiber,
             BiConsumer<UUID, String> fertig, Logger protokoll) {
        this.journal = journal;
        this.ablage = ablage;
        this.fach = fach;
        this.vertrag = vertrag;
        this.uhr = uhr;
        this.schreiber = schreiber;
        this.fertig = fertig;
        this.protokoll = protokoll;
    }

    /** Ob ein Haus noch zurueckgebaut wird (oder bewohnt Zeilen hat) - die Mietsperre. */
    boolean imRueckbau(String haus) {
        return journal.hatOrte(haus);
    }

    /**
     * Ein Schlag: baut hoechstens {@code hoechstens} Orte in Haeusern ohne Vertrag zurueck.
     *
     * @return wie viele Orte zurueckgebaut wurden
     */
    int schlag(Welt welt, int hoechstens) {
        int getan = 0;
        for (String haus : journal.haeuser()) {
            if (getan >= hoechstens) {
                break;
            }
            Hausvertrag v;
            try {
                v = vertrag.apply(haus);
            } catch (RuntimeException fehler) {
                klage("Vertrag von Haus " + haus + " nicht lesbar", fehler);
                continue;
            }
            if (v != null) {
                continue;
            }
            Optional<UUID> mieter = journal.mieter(haus);
            if (mieter.isEmpty()) {
                klage("Haus " + haus + " hat Journalzeilen ohne Mieter - kein Rueckbau", null);
                continue;
            }
            getan += baueZurueck(welt, haus, mieter.get(), hoechstens - getan);
        }
        return getan;
    }

    private int baueZurueck(Welt welt, String haus, UUID mieter, int rest) {
        int getan = 0;
        for (Rueckbaujournal.Schritt s : journal.rueckbauplan(haus, welt::jetzt)) {
            if (getan >= rest) {
                return getan;
            }
            if (!welt.setzbar(s.ort(), s.ursprung())) {
                klage("Haus " + haus + ", Ort " + s.ort() + ": Ursprung '" + s.ursprung()
                        + "' nicht setzbar - der Ort bleibt", null);
                continue;
            }
            List<String> ohne = new ArrayList<>();
            List<Abholgut> gueter = s.gesetztesGut().isPresent() ? welt.gut(s.ort(), ohne::add)
                    : List.of();
            try {
                fach.lege(mieter, Bankfachbuch.herkunftHausrat(haus), uhr.get(), gueter);
            } catch (RuntimeException fehler) {
                klage("Haus " + haus + ": Hausrat nicht ins Abholfach gelegt - der Rueckbau"
                        + " wartet auf den naechsten Schlag", fehler);
                return getan;
            }
            welt.setze(s.ort(), s.ursprung());
            journal.vergiss(haus, s.ort());
            Haus.Punkt ort = s.ort();
            schreiber.execute(() -> vergiss(haus, ort));
            klageOhneGegenstand(haus, ohne);
            getan++;
        }
        if (!journal.hatOrte(haus)) {
            ohneGegenstandGeklagt.remove(haus);
            fertig.accept(mieter, haus);
        }
        return getan;
    }

    /**
     * Was keinen Gegenstand hat, faellt nicht still weg [B15]: EINE Zeile je Haus-Rueckbau und
     * Material, erst nachdem der Ort wirklich zurueckgesetzt ist (sonst laeuft er noch einmal).
     */
    private void klageOhneGegenstand(String haus, List<String> materialien) {
        for (String material : materialien) {
            if (ohneGegenstandGeklagt.computeIfAbsent(haus, h -> new HashSet<>()).add(material)) {
                protokoll.log(Level.WARNING, "Rueckbau " + haus + ": " + material
                        + " hat keinen Gegenstand - nicht erstattet.");
            }
        }
    }

    private void vergiss(String haus, Haus.Punkt ort) {
        try {
            ablage.vergiss(haus, ort);
        } catch (RuntimeException fehler) {
            klage("Haus " + haus + ", Ort " + ort + ": Journalzeile nicht geloescht - nach"
                    + " einem Neustart laeuft dieser Ort noch einmal", fehler);
        }
    }

    private void klage(String text, RuntimeException fehler) {
        protokoll.log(Level.SEVERE, "Rueckbau: " + text
                + (fehler == null ? "." : " (" + fehler.getClass().getSimpleName() + ")."),
                fehler);
    }

    /** Die Welt im Spiel. */
    static final class ImSpiel implements Welt {

        private final World welt;

        ImSpiel(World welt) {
            this.welt = welt;
        }

        private Block block(Haus.Punkt ort) {
            welt.getChunkAt(ort.x() >> 4, ort.z() >> 4);
            return welt.getBlockAt(ort.x(), ort.y(), ort.z());
        }

        @Override
        public String jetzt(Haus.Punkt ort) {
            return block(ort).getBlockData().getAsString();
        }

        @Override
        public boolean setzbar(Haus.Punkt ort, String ursprung) {
            if (!welt.getWorldBorder().isInside(block(ort).getLocation())) {
                return false;
            }
            try {
                Bukkit.createBlockData(ursprung);
                return true;
            } catch (IllegalArgumentException unlesbar) {
                return false;
            }
        }

        @Override
        public List<Abholgut> gut(Haus.Punkt ort) {
            return gut(ort, material -> { });
        }

        @Override
        public List<Abholgut> gut(Haus.Punkt ort, Consumer<String> ohneGegenstand) {
            Block block = block(ort);
            List<Abholgut> gueter = new ArrayList<>();
            BlockData daten = block.getBlockData();
            BlockState zustand = block.getState(false);
            for (Stueck s : stuecke(daten.getAsString(), daten.getPlacementMaterial().name())) {
                // Material ist kein Gegenstand: die Frage faellt hier an der Naht.
                Material als = Material.getMaterial(s.material());
                if (als != null && als.isAir()) {
                    // Platzierung AIR heisst bei einem echten Block: er hat keinen Gegenstand.
                    if (!block.getType().isAir()) {
                        ohneGegenstand.accept(block.getType().name());
                    }
                    continue;
                }
                if (als == null || !als.isItem()) {
                    ohneGegenstand.accept(s.material());
                    continue;
                }
                ItemStack stapel = new ItemStack(als, s.anzahl());
                uebernimmTeile(zustand, stapel);
                gueter.add(new Abholgut(Ladenware.beschriftung(stapel),
                        Ladenware.alsText(stapel)));
            }
            for (ItemStack stapel : inhaltStapel(zustand)) {
                if (!stapel.getType().isAir()) {
                    gueter.add(new Abholgut(Ladenware.beschriftung(stapel),
                            Ladenware.alsText(stapel)));
                }
            }
            return gueter;
        }

        @Override
        public void setze(Haus.Punkt ort, String ursprung) {
            Block block = block(ort);
            // Erst leeren: sonst liesse das Ersetzen den Inhalt womoeglich fallen.
            leere(block.getState(false));
            block.setBlockData(Bukkit.createBlockData(ursprung), false);
        }

        /**
         * Die EINE Sammelstelle fuer den Inhalt eines gesetzten Blocks [B15]: Behaelter (nur
         * dieser Block) und Lagerfeuer (kein Inventar - je Platz {@code getItem}). Leere Plaetze
         * (null) fehlen; ob ein Stapel Luft ist, fragt erst der Aufrufer an der Naht.
         */
        static List<ItemStack> inhaltStapel(BlockState zustand) {
            List<ItemStack> stapel = new ArrayList<>();
            Inventory inhalt = inhalt(zustand);
            if (inhalt != null) {
                for (ItemStack s : inhalt.getContents()) {
                    if (s != null) {
                        stapel.add(s);
                    }
                }
            }
            if (zustand instanceof Campfire feuer) {
                for (int platz = 0; platz < feuer.getSize(); platz++) {
                    ItemStack s = feuer.getItem(platz);
                    if (s != null) {
                        stapel.add(s);
                    }
                }
            }
            return stapel;
        }

        /** Leert, was {@link #inhaltStapel} gesammelt hat - vor dem Setzen des Ursprungs. */
        static void leere(BlockState zustand) {
            Inventory inhalt = inhalt(zustand);
            if (inhalt != null) {
                inhalt.clear();
            }
            if (zustand instanceof Campfire feuer) {
                for (int platz = 0; platz < feuer.getSize(); platz++) {
                    feuer.setItem(platz, null);
                }
            }
        }

        /**
         * Was der gesetzte Block am Gegenstand traegt [B11, geld-1]: Bannermuster, Kopf-Profil
         * und Notenblock-Klang, Krug-Scherben, Name. NICHT der Inhalt (der kommt einzeln ins
         * Fach) - darum keine Kopie des ganzen Zustands.
         */
        private static void uebernimmTeile(BlockState zustand, ItemStack stapel) {
            ItemMeta meta = stapel.getItemMeta();
            if (meta == null) {
                return;
            }
            ResolvableProfile profil = null;
            if (zustand instanceof Banner banner && meta instanceof BannerMeta bild) {
                bild.setPatterns(banner.getPatterns());
                Wappenbanner.markeVomBlock(zustand, stapel.getType().getKey().getKey(), meta);
            }
            if (zustand instanceof Skull kopf && meta instanceof SkullMeta kopfbild) {
                profil = kopf.getProfile();
                if (kopf.getNoteBlockSound() != null) {
                    kopfbild.setNoteBlockSound(kopf.getNoteBlockSound());
                }
            }
            if (zustand instanceof DecoratedPot krug && meta instanceof BlockStateMeta stand
                    && stand.getBlockState() instanceof DecoratedPot neu) {
                krug.getSherds().forEach(neu::setSherd);
                stand.setBlockState(neu);
            }
            if (zustand instanceof Nameable benannt && benannt.customName() != null) {
                meta.customName(benannt.customName());
            }
            stapel.setItemMeta(meta);
            // Das Kopf-Profil NACH setItemMeta [B16]: SkullMeta nimmt kein ResolvableProfile,
            // und setItemMeta wuerde eine vorher gesetzte Komponente ueberschreiben.
            if (profil != null) {
                stapel.setData(DataComponentTypes.PROFILE, profil);
            }
        }

        /**
         * NUR dieser Block - bei einer Doppelkiste nicht die andere Haelfte. Jeder Block mit
         * Inventar [B11]: Behaelter, Lesepult, Plattenspieler, Buecherregal, Krug.
         */
        static Inventory inhalt(BlockState zustand) {
            if (zustand instanceof Chest kiste) {
                return kiste.getBlockInventory();
            }
            return zustand instanceof BlockInventoryHolder halter ? halter.getInventory() : null;
        }
    }
}
