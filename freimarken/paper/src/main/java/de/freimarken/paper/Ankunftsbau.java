package de.freimarken.paper;

import de.freimarken.kern.Blockmarken;
import de.freimarken.kern.Blockort;
import de.freimarken.kern.Quader;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.Minecart;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.structure.Structure;
import org.bukkit.structure.StructureManager;

/**
 * Setzt die Ankunftshaeuser [R61a] - beim Start, je Welt hoechstens eines, und nur, wenn es
 * fehlt.
 *
 * <p><b>Der Merker</b> steht im Datenbehaelter der WELT und nicht in einer Datei des
 * Plugins: Wird eine Welt zurueckgesetzt, geht er mit ihr, und die frische Welt bekommt Haus
 * und Erscheinungspunkt neu. Er haelt auch fest, dass der Erscheinungspunkt schon einmal
 * angepasst wurde - was der Betreiber danach mit {@code /setworldspawn} einstellt, bleibt.
 *
 * <p><b>Gebaut wird nie ueber fremdem Besitz und nie ueber einem Spielerbau.</b> Dann steht
 * eine Zeile mit den Koordinaten im Protokoll, und die Welt verhaelt sich wie vorher.
 *
 * <p>{@link #entscheide} ist ohne Server pruefbar; alles darunter ist die Kante zu Bukkit.
 */
final class Ankunftsbau {

    /** Was der Bau von einer Welt sonst noch wissen muss. */
    interface Umgebung {

        /** Ob diese Stelle zum Bereich gehoert, der fuer die Ankunft gedacht ist. */
        boolean imBereich(int x, int z);

        /** Ob diese Stelle jemandem gehoert. Darf werfen - dann wird nicht gebaut. */
        boolean vergeben(int x, int z);
    }

    /** Was mit einer Welt geschieht. */
    enum Schritt {
        /** Das Haus steht - nichts zu tun. */
        STEHT,
        /** Es wird gesetzt. */
        SETZEN,
        /** Es wird nicht gebaut; der Grund steht dabei. */
        NICHT
    }

    /**
     * Die Entscheidung fuer eine Welt.
     *
     * @param ort       wo das Haus steht oder hinkommt; bei {@code NICHT} {@code null}
     * @param erstmals  ob der Erscheinungspunkt jetzt angepasst wird
     * @param grund     warum nicht gebaut wird, sonst leer
     */
    record Entscheid(Schritt schritt, Ankunftsort ort, boolean erstmals, String grund) {

        static Entscheid nicht(String grund) {
            return new Entscheid(Schritt.NICHT, null, false, grund);
        }
    }

    /** Ein geladenes Bauwerk: die Struktur und ihre Bloecke. */
    private record Vorlage(Structure struktur,
                           Map<Ankunftsplatz.Zelle, Material> bauplan) {
    }

    /** So viele Fundstellen nennt die Zeile im Protokoll. */
    private static final int GENANNT = 5;

    private final NamespacedKey merker;
    private final StructureManager verwaltung;
    private final Function<String, InputStream> dateien;
    private final Blockmarken marken;
    private final Logger protokoll;
    private final Map<Ankunftshaus, Vorlage> vorlagen = new HashMap<>();

    Ankunftsbau(NamespacedKey merker, StructureManager verwaltung,
                Function<String, InputStream> dateien, Blockmarken marken,
                Logger protokoll) {
        this.merker = merker;
        this.verwaltung = verwaltung;
        this.dateien = dateien;
        this.marken = marken;
        this.protokoll = protokoll;
    }

    // === Die Entscheidung ===================================================

    /**
     * Was mit dieser Welt geschieht.
     *
     * @param merker  wo das Haus nach dem Merker steht - leer in einer Welt ohne Merker
     * @param spawnX  der Erscheinungspunkt; X und Z bleiben, ausser im Ende
     * @param bewohnt ob hier je ein Spieler war - nur dann wird nach Spielerbauten gesucht,
     *                sonst hielte die Truhe eines Dorfes den Bau auf
     */
    static Entscheid entscheide(Ankunftsplatz.Grund grund, Ankunftshaus haus,
                                Ankunftshaus.Lage lage, Optional<Ankunftsort> merker,
                                int spawnX, int spawnZ,
                                Map<Ankunftsplatz.Zelle, Material> bauplan,
                                Umgebung umgebung, Predicate<Ankunftsort> bewohnt) {
        if (merker.isPresent() && Ankunftsplatz.vorhanden(grund, merker.get(), bauplan)
                >= Ankunftsplatz.STEHT_AB) {
            return new Entscheid(Schritt.STEHT, merker.get(), false, "");
        }
        // Das Haus fehlt, und hier war noch nie jemand: Die Chunks sind neu erzeugt, die Welt
        // wurde also zurueckgesetzt. Der gemerkte Ort gehoert zum alten Gelaende - er laege im
        // Berg oder in der Luft. Wer das Haus abreisst, war dagegen da: Dann gilt er weiter.
        boolean frisch = merker.isEmpty() || !bewohnt.test(merker.get());
        Ankunftsort ort;
        if (!frisch) {
            ort = merker.get();
        } else {
            Optional<Ankunftsort> stehendes = ohneMerker(grund, lage, spawnX, spawnZ, bauplan);
            if (stehendes.isPresent()) {
                return new Entscheid(Schritt.STEHT, stehendes.get(), true, "");
            }
            Optional<Ankunftsort> platz = platz(grund, lage, spawnX, spawnZ);
            if (platz.isEmpty()) {
                return Entscheid.nicht(lage == Ankunftshaus.Lage.NETHER
                        ? "im Umkreis von " + Ankunftsplatz.NETHER_UMKREIS + " Bloecken um "
                                + spawnX + "/" + spawnZ + " kommt man nirgends zu Fuss ins Freie"
                        : "auf der Hauptinsel traegt kein Platz ausserhalb der Saeulen");
            }
            ort = platz.get();
        }
        Quader flaeche = ort.grundflaeche();
        // Jede vierte Stelle und die Raender: Keine Besitzeinheit ist schmaler.
        for (int x = flaeche.vonX(); x <= flaeche.bisX(); x = weiter(x, flaeche.bisX())) {
            for (int z = flaeche.vonZ(); z <= flaeche.bisZ(); z = weiter(z, flaeche.bisZ())) {
                if (!umgebung.imBereich(x, z)) {
                    return Entscheid.nicht("bei " + x + "/" + z + " endet der Bereich fuer"
                            + " die Ankunft - der Erscheinungspunkt liegt woanders");
                }
                if (umgebung.vergeben(x, z)) {
                    return Entscheid.nicht("bei " + x + "/" + z
                            + " gehoert der Boden schon jemandem");
                }
            }
        }
        if (bewohnt.test(ort)) {
            List<String> fremdes = Ankunftsplatz.fremdes(grund, ort,
                    Ankunftsplatz.suchraum(grund, ort, haus, lage), bauplan);
            if (!fremdes.isEmpty()) {
                return Entscheid.nicht("hier hat jemand gebaut: " + gekuerzt(fremdes));
            }
        }
        return new Entscheid(Schritt.SETZEN, ort, frisch, "");
    }

    private static int weiter(int stelle, int ende) {
        return stelle == ende ? ende + 1 : Math.min(stelle + 4, ende);
    }

    private static String gekuerzt(List<String> fundstellen) {
        String text = String.join(", ",
                fundstellen.subList(0, Math.min(GENANNT, fundstellen.size())));
        return fundstellen.size() <= GENANNT ? text
                : text + " und " + (fundstellen.size() - GENANNT) + " weitere";
    }

    private static Optional<Ankunftsort> ohneMerker(Ankunftsplatz.Grund grund,
            Ankunftshaus.Lage lage, int spawnX, int spawnZ,
            Map<Ankunftsplatz.Zelle, Material> bauplan) {
        if (lage != Ankunftshaus.Lage.ENDE) {
            return Ankunftsplatz.stehendes(grund, spawnX, spawnZ, bauplan);
        }
        for (Ankunftsort ort : Ankunftsplatz.plaetzeImEnde()) {
            Optional<Ankunftsort> da = Ankunftsplatz.stehendes(grund, ort.ankunftX(),
                    ort.ankunftZ(), bauplan);
            if (da.isPresent()) {
                return da;
            }
        }
        return Optional.empty();
    }

    /** Der Platz fuer ein neues Haus. */
    static Optional<Ankunftsort> platz(Ankunftsplatz.Grund grund, Ankunftshaus.Lage lage,
                                       int spawnX, int spawnZ) {
        Ankunftsort ort = Ankunftsort.umAnkunft(spawnX, 0, spawnZ);
        return switch (lage) {
            case RASTER, INSEL, WOLKE, STADTFELD ->
                    Optional.of(ort.aufHoehe(Ankunftshaus.bodenhoehe(lage)));
            case GELAENDE -> Optional.of(
                    ort.aufHoehe(Ankunftsplatz.hoeheImGelaende(grund, ort)));
            case NETHER -> Ankunftsplatz.platzImNether(grund, spawnX, spawnZ);
            case ENDE -> Ankunftsplatz.platzImEnde(grund);
        };
    }

    // === Die Kante zu Bukkit ================================================

    /**
     * Richtet das Haus einer Welt ein und sagt, wo es steht - leer, wenn keines steht.
     *
     * <p>Faengt alles: Ein Fehler in einer Welt darf den Start der anderen nicht abbrechen.
     */
    Optional<Ankunftsort> richteEin(World welt, Ankunftshaus haus, Ankunftshaus.Lage lage,
                                    Umgebung umgebung) {
        long anfang = System.nanoTime();
        try {
            Vorlage vorlage = vorlage(haus);
            Location spawn = welt.getSpawnLocation();
            Optional<Ankunftsort> gemerkt = gemerkt(welt);
            // Im Ende wuerfelt der Generator nichts, was wie ein Spielerbau aussieht.
            Predicate<Ankunftsort> bewohnt = ort -> lage == Ankunftshaus.Lage.ENDE
                    && gemerkt.isEmpty() || bewohnt(welt, ort);
            Entscheid entscheid = entscheide(new Welt(welt, marken), haus, lage, gemerkt,
                    spawn.getBlockX(), spawn.getBlockZ(), vorlage.bauplan(), umgebung,
                    bewohnt);
            // Wie bei den Bloecken nur, wo je ein Spieler war: Auch ein Dorf stellt
            // Ruestungsstaender auf.
            if (entscheid.schritt() == Schritt.SETZEN && bewohnt.test(entscheid.ort())) {
                Ankunftsort platz = entscheid.ort();
                Optional<List<String>> wesen = fremdeWesen(chunks(welt, platz),
                        Ankunftsplatz.suchraum(new Welt(welt, marken), platz, haus, lage));
                if (wesen.isEmpty()) {
                    entscheid = Entscheid.nicht("die Wesen an dieser Stelle sind nicht"
                            + " geladen - ob dort Rahmen oder Ruestungsstaender stehen, ist"
                            + " nicht zu sehen. Ein Neustart versucht es noch einmal");
                } else if (!wesen.get().isEmpty()) {
                    entscheid = Entscheid.nicht("hier haengt oder steht etwas: "
                            + gekuerzt(wesen.get()));
                }
            }
            if (entscheid.schritt() == Schritt.NICHT) {
                protokoll.warning("Ankunftshaus " + haus.welt() + " NICHT gebaut: "
                        + entscheid.grund() + ". Es wurde nichts veraendert; angekommen wird"
                        + " wie bisher am Erscheinungspunkt.");
                return Optional.empty();
            }
            Ankunftsort ort = entscheid.ort();
            int vorbereitet = 0;
            if (entscheid.schritt() == Schritt.SETZEN) {
                vorbereitet = Ankunftsplatz.bereite(new Welt(welt, marken), ort, haus, lage);
                vorlage.struktur().place(new Location(welt, ort.x(), ort.y(), ort.z()), false,
                        StructureRotation.NONE, Mirror.NONE, 0, 1.0F, new Random());
            }
            if (entscheid.erstmals()) {
                welt.setSpawnLocation(ort.ankunftX(), ort.ankunftY(), ort.ankunftZ(),
                        Ankunftsort.BLICK);
                welt.getPersistentDataContainer().set(merker, PersistentDataType.STRING,
                        ort.alsText());
            }
            melde(welt, haus, entscheid, vorbereitet, (System.nanoTime() - anfang) / 1_000_000L);
            return Optional.of(ort);
        } catch (IOException | RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Ankunftshaus " + haus.welt() + " NICHT gebaut - der"
                    + " Start geht ohne es weiter.", fehler);
            return Optional.empty();
        }
    }

    private void melde(World welt, Ankunftshaus haus, Entscheid entscheid, int vorbereitet,
                       long millisekunden) {
        Ankunftsort ort = entscheid.ort();
        String stelle = ort.haus().alsText() + ", Ankunft " + ort.ankunftX() + "/"
                + ort.ankunftY() + "/" + ort.ankunftZ();
        String getan = entscheid.schritt() == Schritt.STEHT ? " steht: "
                : " gesetzt (" + vorbereitet + " Bloecke Boden und Platz vorbereitet): ";
        protokoll.info("Ankunftshaus " + haus.welt() + getan + stelle
                + (entscheid.erstmals() ? ", Erscheinungspunkt angepasst" : "") + " ("
                + millisekunden + " ms).");
        if (!Ankunftspunkt.genauTaugt(Ankunftspunkt.griffAuf(welt), ort.ankunftX(),
                ort.ankunftY(), ort.ankunftZ())) {
            protokoll.severe("Im Ankunftshaus " + haus.welt() + " kann bei " + ort.ankunftX()
                    + "/" + ort.ankunftY() + "/" + ort.ankunftZ() + " niemand stehen - wer"
                    + " reist, landet daneben. Haus abreissen und neu starten setzt es"
                    + " neu.");
        }
    }

    /**
     * Ob das Haus dieser Welt schon steht - fuer Aufrufer, die vor dem Bau an derselben
     * Stelle setzen wuerden. Im Zweifel ja: Nichts zu setzen ist die rueckholbare Antwort.
     */
    boolean steht(World welt, Ankunftshaus haus) {
        Optional<Ankunftsort> gemerkt = gemerkt(welt);
        if (gemerkt.isEmpty()) {
            return false;
        }
        try {
            return Ankunftsplatz.vorhanden(new Welt(welt, marken), gemerkt.get(),
                    vorlage(haus).bauplan()) >= Ankunftsplatz.STEHT_AB;
        } catch (IOException | RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Ob das Ankunftshaus " + haus.welt()
                    + " steht, liess sich nicht nachsehen.", fehler);
            return true;
        }
    }

    private Optional<Ankunftsort> gemerkt(World welt) {
        return Ankunftsort.ausText(welt.getPersistentDataContainer()
                .get(merker, PersistentDataType.STRING));
    }

    private Vorlage vorlage(Ankunftshaus haus) throws IOException {
        Vorlage da = vorlagen.get(haus);
        if (da != null) {
            return da;
        }
        try (InputStream strom = dateien.apply(haus.datei())) {
            if (strom == null) {
                throw new IOException(haus.datei() + " fehlt im Plugin");
            }
            Structure struktur = verwaltung.loadStructure(strom);
            Map<Ankunftsplatz.Zelle, Material> bauplan = new HashMap<>();
            for (BlockState block : struktur.getPalettes().get(0).getBlocks()) {
                bauplan.put(new Ankunftsplatz.Zelle(block.getX(), block.getY(),
                        block.getZ()), block.getType());
            }
            Vorlage neu = new Vorlage(struktur, Map.copyOf(bauplan));
            vorlagen.put(haus, neu);
            return neu;
        }
    }

    /**
     * Ob an der Stelle je ein Spieler war - Minecraft zaehlt das je Chunk. Laedt dabei die
     * Chunks, die der Bau braucht.
     */
    private static boolean bewohnt(World welt, Ankunftsort ort) {
        for (Chunk chunk : chunks(welt, ort)) {
            if (chunk.getInhabitedTime() > 0L) {
                return true;
            }
        }
        return false;
    }

    private static List<Chunk> chunks(World welt, Ankunftsort ort) {
        Quader flaeche = ort.grundflaeche();
        int[] xs = Strukturgriff.chunkspanne(flaeche.vonX() - 1, flaeche.bisX() + 1);
        int[] zs = Strukturgriff.chunkspanne(flaeche.vonZ() - 1,
                flaeche.bisZ() + Ankunftsplatz.RAMPE + 1);
        List<Chunk> alle = new ArrayList<>();
        for (int x = xs[0]; x <= xs[1]; x++) {
            for (int z = zs[0]; z <= zs[1]; z++) {
                alle.add(welt.getChunkAt(x, z));
            }
        }
        return alle;
    }

    /**
     * Rahmen, Bilder, Ruestungsstaender, Kistenloren und Truhenboote im Suchraum - was einem
     * Spieler gehoert und kein Block ist.
     *
     * @return leer, wenn die Wesen eines Chunks nicht geladen sind - dann ist nichts bewiesen
     */
    static Optional<List<String>> fremdeWesen(List<Chunk> chunks,
                                              Set<Ankunftsplatz.Stelle> suchraum) {
        List<String> gefunden = new ArrayList<>();
        for (Chunk chunk : chunks) {
            Entity[] da = chunk.getEntities();
            if (!chunk.isEntitiesLoaded()) {
                return Optional.empty();
            }
            for (Entity wesen : da) {
                int x = Location.locToBlock(wesen.getX());
                int y = Location.locToBlock(wesen.getY());
                int z = Location.locToBlock(wesen.getZ());
                boolean betroffen = suchraum.contains(new Ankunftsplatz.Stelle(x, y, z));
                if (!betroffen && wesen instanceof Hanging bild) {
                    // Es faellt auch, wenn nur der Block dahinter verschwindet.
                    BlockFace wand = bild.getAttachedFace();
                    betroffen = suchraum.contains(new Ankunftsplatz.Stelle(
                            x + wand.getModX(), y + wand.getModY(), z + wand.getModZ()));
                }
                if (betroffen && gehoertJemandem(wesen)) {
                    gefunden.add(wesen.getType().name().toLowerCase(java.util.Locale.ROOT)
                            + " bei " + x + "/" + y + "/" + z);
                }
            }
        }
        return Optional.of(gefunden);
    }

    private static boolean gehoertJemandem(Entity wesen) {
        return wesen instanceof Hanging || wesen instanceof ArmorStand
                || (wesen instanceof Minecart || wesen instanceof Boat)
                && wesen instanceof InventoryHolder;
    }

    /** Der Griff auf die echte Welt. */
    private record Welt(World welt, Weltgriff griff, Ankunftspunkt.Weltgriff boden,
                        String schluessel, Blockmarken marken)
            implements Ankunftsplatz.Grund {

        Welt(World welt, Blockmarken marken) {
            this(welt, new Weltgriff.AufDerWelt(welt), Ankunftspunkt.griffAuf(welt),
                    welt.key().asString(), marken);
        }

        @Override
        public int unten() {
            return griff.unten();
        }

        @Override
        public int oben(int x, int z) {
            return griff.oben(x, z);
        }

        @Override
        public Material bei(int x, int y, int z) {
            return griff.bei(x, y, z);
        }

        @Override
        public void setze(int x, int y, int z, Material block) {
            griff.setze(x, y, z, block);
        }

        @Override
        public boolean fest(int x, int y, int z) {
            return boden.fest(x, y, z);
        }

        @Override
        public int meeresspiegel() {
            return welt.getSeaLevel();
        }

        @Override
        public boolean vonHand(int x, int y, int z) {
            return marken.istMarkiert(new Blockort(schluessel, x, y, z));
        }
    }
}
