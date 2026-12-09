package de.freimarken.paper;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Hausvertrag;
import de.freimarken.kern.Rueckbauablage;
import de.freimarken.kern.Rueckbaueintrag;
import de.freimarken.kern.Rueckbaujournal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Hanging;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.PlayerLeashEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketEntityEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerUnleashEntityEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;

/**
 * Die Ausbauwache der Miethaeuser [09.12.2026, B9]: schreibt das Rueckbau-Journal, wenn der
 * Mieter in seinem Bauraum baut. OB er bauen darf, sagt der {@link Hausschutz} in der
 * Ortsregel-Kette; diese Wache sieht nur Taten, die schon erlaubt sind.
 *
 * <p><b>Zwei Stufen:</b>
 * <ul>
 *   <li>HIGHEST - die Entscheidung VOR den Drops: Der ERSTE Abbau eines Orts, dessen
 *       Ursprung keine Luft ist, laesst NICHTS fallen (der Block gehoert dem Haus und kommt
 *       beim Rueckbau wieder - sonst waere er doppelt). Shulkerkisten werden abgewiesen.</li>
 *   <li>MONITOR - merken, erst wenn die Tat feststeht. Ein Merken ohne Tat machte aus
 *       Stein->Stein einen Gratis-Stein.</li>
 * </ul>
 *
 * <p><b>Nur der Vertragsmieter</b> schreibt das Journal - ein Teambau in einem leeren Haus
 * gehoert zum Haus und wird nie zurueckgebaut. Die Datenbank schreibt der {@code schreiber}
 * (ein Faden, Reihenfolge erhalten), nie der Hauptfaden.
 */
final class Ausbauwache implements Listener {

    private final Hausbuch buch;
    private final String weltschluessel;
    private final Rueckbaujournal journal;
    private final Rueckbauablage ablage;
    private final Executor schreiber;
    private final Supplier<Instant> uhr;
    private final Sprache sprache;
    private final Logger protokoll;
    /** DIE Hausfrage beim Bauen [B13] - der Hausschutz; der Schild-Zuhoerer fragt sie. */
    private final Schutzwache.Ortsregel hausfrage;

    /** Ein erlaubter Ort im Bauraum des Mieters. */
    record Ziel(String haus, UUID mieter, Haus.Punkt ort) {
    }

    Ausbauwache(Hausbuch buch, String weltschluessel, Rueckbaujournal journal,
                Rueckbauablage ablage, Executor schreiber, Supplier<Instant> uhr,
                Sprache sprache, Logger protokoll, Schutzwache.Ortsregel hausfrage) {
        if (hausfrage == null) {
            throw new IllegalArgumentException("Ohne Hausfrage liesse der Schild-Zuhoerer"
                    + " jeden Text durch");
        }
        this.hausfrage = hausfrage;
        this.buch = buch;
        this.weltschluessel = weltschluessel;
        this.journal = journal;
        this.ablage = ablage;
        this.schreiber = schreiber;
        this.uhr = uhr;
        this.sprache = sprache;
        this.protokoll = protokoll;
    }

    /**
     * DIE Drop-Regel [B8-Bedingung]: nichts fallen lassen genau beim ersten Abbau eines
     * Orts mit einem Ursprung, der keine Luft ist.
     */
    static boolean ohneDrops(boolean schonGemerkt, String ursprung) {
        return !schonGemerkt && !Rueckbaujournal.istLuft(ursprung);
    }

    /**
     * DIE Stapelregel [B12, Gutachten 3 Befund 1, Pruefer 11 Befund 0]: Setzen IN einen
     * Block derselben Art (Stufe auf Stufe, Kerze, Seegurke, Schneeschicht, Blueten, Laub,
     * Schildkroetenei), der noch nicht gemerkt ist, stockt einen Ursprungsblock auf - beim
     * Abbau (gemerkt, also mit Drops) wie beim Rueckbau (jetzt-Stueckzahl) kaeme der
     * Ursprungsanteil mit heraus. Darum nein. Ein gemerkter Ort ist Mieterbau und darf
     * weiter gestapelt werden. Bewusst NICHT im Rueckbau als Differenz: der kann
     * "aufgestockt" nicht von "abgebaut und neu gesetzt" unterscheiden.
     */
    static boolean stapeltInUrsprung(boolean schonGemerkt, String ersetztArt,
                                     String gesetztArt) {
        return !schonGemerkt && ersetztArt != null && ersetztArt.equals(gesetztArt)
                && !Rueckbaujournal.istLuft(ersetztArt.toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * Arten, von denen ein Abbau nur EIN Stueck nimmt und den Rest stehen laesst [B13,
     * Pruefer 12 Befund 0] - mit der Eigenschaft, die die Stueckzahl traegt. Kerzen,
     * Seegurken, Blueten, Laubstreu, Schnee und Doppelstufen fallen beim Abbau ganz.
     */
    private static final java.util.Map<String, String> STEHENBLEIBER =
            java.util.Map.of("minecraft:turtle_egg", "eggs");

    /**
     * DIE Teilabbau-Regel [B13, Pruefer 12 Befund 0]: Ein NICHT gemerkter Ursprung mit
     * mehr als einem Stueck einer Art aus {@link #STEHENBLEIBER} wird nicht abgebaut. Sonst
     * stuende danach an einem gemerkten Ort ein Rest des Hausbestands, und Abbau oder
     * Rueckbau gaeben ihn als Mieterbau heraus. Ein gemerkter Ort ist Mieterbau.
     */
    static boolean teilabbauImUrsprung(boolean schonGemerkt, String blockdaten) {
        if (schonGemerkt || blockdaten == null) {
            return false;
        }
        int klammer = blockdaten.indexOf('[');
        String art = klammer < 0 ? blockdaten : blockdaten.substring(0, klammer);
        String eigenschaft = STEHENBLEIBER.get(art);
        if (eigenschaft == null) {
            return false;
        }
        Matcher m = Pattern.compile("[\\[,]" + eigenschaft + "=(\\d+)").matcher(blockdaten);
        // Ohne lesbare Zahl im Zweifel nein: ein Abbau zu wenig ist harmlos.
        return !m.find() || Integer.parseInt(m.group(1)) > 1;
    }

    /**
     * DIE Festschild-Regel [B13]: das Tuerschild aus dem Hausverzeichnis schreibt nur das
     * Hausmenue (per API, ohne Ereignis) - ein Schildtext-Ereignis dort ist fuer JEDEN nein.
     * Sonst in der Reihenfolge von Schutzwache.darfHandeln [B14, Pruefer 13 Befund 0]: das
     * Teamrecht (freimarken.bauen.ueberall) ja, dann nein, wenn die Hausfrage beim Bauen
     * nein sagt; NICHT_ZUSTAENDIG (draussen) ja.
     */
    static boolean schildAbweisen(boolean festesSchild, boolean team,
                                  Schutzwache.Ortsregel.Urteil urteil) {
        return festesSchild || (!team && urteil == Schutzwache.Ortsregel.Urteil.VERBOTEN);
    }

    /**
     * Ein Linksklick, der den Block versetzt statt ihn abzubauen [B13]: das Drachenei
     * springt - ein Weg am Journal vorbei. Fuer Fremde sagt die Schutzwache nein.
     */
    static boolean springtWeg(String materialname) {
        return "DRAGON_EGG".equals(materialname);
    }

    /** Ob ein Material eine Shulkerkiste ist - in v1 nie im Haus. */
    static boolean istShulker(String materialname) {
        return materialname != null && materialname.endsWith("SHULKER_BOX");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void vorDemAbbau(BlockBreakEvent ereignis) {
        Ziel z = ziel(ereignis.getPlayer(), ereignis.getBlock().getLocation());
        if (z == null) {
            return;
        }
        boolean gemerkt = journal.ursprung(z.haus(), z.ort()).isPresent();
        String daten = ereignis.getBlock().getBlockData().getAsString();
        // Teilabbau eines Ursprungs [B13] - DIE Teilabbau-Regel, vor der Drop-Regel.
        if (teilabbauImUrsprung(gemerkt, daten)) {
            nein(ereignis.getPlayer(), ereignis);
            return;
        }
        if (ohneDrops(gemerkt, daten)) {
            ereignis.setDropItems(false);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void vorDemSetzen(BlockPlaceEvent ereignis) {
        if (istShulker(ereignis.getBlockPlaced().getType().name())
                && ziel(ereignis.getPlayer(), ereignis.getBlockPlaced().getLocation()) != null) {
            ereignis.setCancelled(true);
            ereignis.getPlayer().sendActionBar(
                    sprache.eineZeile(HausSatz.SCHUTZ_SHULKER, Einsatz.keine()));
            return;
        }
        Block gesetzt = ereignis.getBlockPlaced();
        Ziel hier = ziel(ereignis.getPlayer(), gesetzt.getLocation());
        if (hier == null) {
            return;
        }
        // Aufstocken eines Ursprungsblocks [B12] - DIE Stapelregel.
        boolean nein = stapeltInUrsprung(journal.ursprung(hier.haus(), hier.ort()).isPresent(),
                ereignis.getBlockReplacedState().getType().name(), gesetzt.getType().name());
        // Die zweite Haelfte (Tuer oben, Bettkopf) muss im selben Bauraum liegen [B10 (b)].
        int[] d = partner(gesetzt.getBlockData().getAsString());
        if (d != null && ziel(ereignis.getPlayer(),
                gesetzt.getRelative(d[0], d[1], d[2]).getLocation()) == null) {
            nein = true;
        }
        if (nein) {
            ereignis.setCancelled(true);
            ereignis.getPlayer().sendActionBar(
                    sprache.eineZeile(HausSatz.SCHUTZ_WEG, Einsatz.keine()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void nachDemAbbau(BlockBreakEvent ereignis) {
        // Der Block steht waehrend des Ereignisses noch - er ist der Ursprung.
        merke(ziel(ereignis.getPlayer(), ereignis.getBlock().getLocation()),
                ereignis.getBlock().getBlockData().getAsString());
        // Die zweite Haelfte faellt mit - ihr Zustand von jetzt ist ihr Ursprung [B10 (b)].
        int[] d = partner(ereignis.getBlock().getBlockData().getAsString());
        if (d != null) {
            Block zweite = ereignis.getBlock().getRelative(d[0], d[1], d[2]);
            merke(ziel(ereignis.getPlayer(), zweite.getLocation()),
                    zweite.getBlockData().getAsString());
        }
    }

    /** Faengt auch {@link BlockMultiPlaceEvent} - jeder ersetzte Block ist ein Ursprung. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void nachDemSetzen(BlockPlaceEvent ereignis) {
        if (ereignis instanceof BlockMultiPlaceEvent mehrere) {
            for (BlockState ersetzt : mehrere.getReplacedBlockStates()) {
                merke(ziel(ereignis.getPlayer(), ersetzt.getLocation()),
                        ersetzt.getBlockData().getAsString());
            }
            return;
        }
        merke(ziel(ereignis.getPlayer(), ereignis.getBlock().getLocation()),
                ereignis.getBlockReplacedState().getBlockData().getAsString());
        // Einfaches Setzen einer Tuer oder eines Betts: die zweite Haelfte mitmerken [B10 (b)].
        String gesetzt = ereignis.getBlockPlaced().getBlockData().getAsString();
        int[] d = partner(gesetzt);
        if (d != null) {
            Block zweite = ereignis.getBlockPlaced().getRelative(d[0], d[1], d[2]);
            merke(ziel(ereignis.getPlayer(), zweite.getLocation()),
                    partnerUrsprung(gesetzt, zweite.getBlockData().getAsString()));
        }
    }

    // === Alle Wege zur selben Tat [09.12.2026, B10] ==========================
    //
    // Der Hausschutz sagt dem Mieter im Bauraum JA zu BAUEN - und er sieht nur die Tat,
    // nicht den Weg. Journalisiert sind genau BlockPlace, MultiPlace und BlockBreak; jeder
    // andere Weg, der in der Schutzwache BAUEN fragt, wird hier VORHER (LOW) abgewiesen.
    // Physik ohne Spieler (Fluss, Kolben, Feuer, Explosion) beruehrt ein Haus gar nicht -
    // vermietet oder frei, Schalter an oder aus: das erlaubt nie etwas Neues.

    /** DIE Regel der Spielerwege: im eigenen Bauraum nur Setzen und Abbauen. */
    static boolean ohneJournalAbweisen(Ziel z) {
        return z != null;
    }

    /** DIE Regel der Physik: ein Ort in einem Haus (Bauraum, Tuer) - nein; "" = keins. */
    static boolean beruehrtHaus(List<String> haeuser) {
        for (String haus : haeuser) {
            if (haus != null && !haus.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Welche Wesen zum Haus gehoeren [B11]: Rahmen, Bilder, Leinenknoten und
     * Ruestungsstaender. Einen Zombie im Haus darf der Mieter schlagen.
     */
    static boolean wesenDesHauses(Entity wesen) {
        return wesen instanceof Hanging || wesen instanceof ArmorStand;
    }

    /**
     * DIE Regel "zweite Haelfte" [B11, geld-0]: die obere Haelfte einer Tuer oder hohen
     * Pflanze und der Kopf eines Betts - die, deren {@link #partner} nach unten bzw. zum
     * Fuss zeigt. Treppe und Falltuer ({@code half=top}) sind keine. Der Rueckbau gibt fuer
     * eine zweite Haelfte keinen Gegenstand (sonst zwei Betten aus einem).
     */
    static boolean zweiteHaelfte(String blockdaten) {
        return partner(blockdaten) != null
                && (blockdaten.contains("half=upper") || blockdaten.contains("part=head"));
    }

    /**
     * Die zweite Haelfte zu diesem Block [B10, Physik (b)]: Tuer und hohe Pflanze
     * ({@code half=lower|upper}), Bett ({@code part=foot|head} mit {@code facing}). Sonst
     * null. Rein aus dem BlockData-Text, ohne Server.
     */
    static int[] partner(String blockdaten) {
        if (blockdaten == null) {
            return null;
        }
        if (blockdaten.contains("half=lower")) {
            return new int[] {0, 1, 0};
        }
        if (blockdaten.contains("half=upper")) {
            return new int[] {0, -1, 0};
        }
        boolean fuss = blockdaten.contains("part=foot");
        if (!fuss && !blockdaten.contains("part=head")) {
            return null;
        }
        int r = fuss ? 1 : -1;
        if (blockdaten.contains("facing=north")) {
            return new int[] {0, 0, -r};
        }
        if (blockdaten.contains("facing=south")) {
            return new int[] {0, 0, r};
        }
        if (blockdaten.contains("facing=east")) {
            return new int[] {r, 0, 0};
        }
        if (blockdaten.contains("facing=west")) {
            return new int[] {-r, 0, 0};
        }
        return null;
    }

    /**
     * Der Ursprung der zweiten Haelfte beim Setzen: steht dort schon die Haelfte des eben
     * gesetzten Blocks, war es Luft - sonst der Zustand von jetzt. Gilt in beiden
     * Reihenfolgen, in denen Paper die Haelften legen koennte.
     */
    static String partnerUrsprung(String gesetzt, String jetzt) {
        int klammer = gesetzt.indexOf('[');
        String art = klammer < 0 ? gesetzt : gesetzt.substring(0, klammer);
        return jetzt.startsWith(art) ? "minecraft:air" : jetzt;
    }

    /** Das Haus an diesem Ort (Bauraum oder Tuer mit oberer Haelfte) - oder null. */
    String hausAm(Location ort) {
        World welt = ort == null ? null : ort.getWorld();
        if (welt == null || !weltschluessel.equals(welt.key().asString())) {
            return null;
        }
        int x = ort.getBlockX();
        int y = ort.getBlockY();
        int z = ort.getBlockZ();
        for (Haus haus : buch.verzeichnis().alle()) {
            if (haus.enthaelt(x, y, z)) {
                return haus.schluessel();
            }
            for (Haus.Punkt tuer : haus.tueren()) {
                if (tuer.x() == x && tuer.z() == z && (tuer.y() == y || tuer.y() + 1 == y)) {
                    return haus.schluessel();
                }
            }
        }
        return null;
    }

    private void weise(Player spieler, Location ort, Cancellable ereignis) {
        if (ohneJournalAbweisen(ziel(spieler, ort))) {
            ereignis.setCancelled(true);
            spieler.sendActionBar(sprache.eineZeile(HausSatz.SCHUTZ_WEG, Einsatz.keine()));
        }
    }

    /** Abweisen mit dem Satz der Wege [B13] - fuer Teilabbau, Schildtext und Drachenei. */
    private void nein(Player spieler, Cancellable ereignis) {
        ereignis.setCancelled(true);
        if (spieler != null) {
            spieler.sendActionBar(sprache.eineZeile(HausSatz.SCHUTZ_WEG, Einsatz.keine()));
        }
    }

    /** Ob am Ort das Tuerschild eines Hauses steht [B13] - aus dem Hausverzeichnis. */
    boolean festesSchild(Location ort) {
        World welt = ort == null ? null : ort.getWorld();
        if (welt == null || !weltschluessel.equals(welt.key().asString())) {
            return false;
        }
        for (Haus haus : buch.verzeichnis().alle()) {
            Haus.Punkt s = haus.schild();
            if (s != null && s.x() == ort.getBlockX() && s.y() == ort.getBlockY()
                    && s.z() == ort.getBlockZ()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Schildtext im Haus [B13]: dieselbe Frage wie beim Bauen - das Teamrecht VOR dem
     * Hausschutz wie in Schutzwache.darfHandeln [B14] -, das Tuerschild fuer jeden nein.
     * LOWEST, damit die Shopwache (NORMAL) ein abgewiesenes Schild als abgebrochen sieht
     * und keinen Laden anlegt.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void wegSchildText(SignChangeEvent ereignis) {
        Location ort = ereignis.getBlock().getLocation();
        Player wer = ereignis.getPlayer();
        boolean team = wer != null && wer.hasPermission(Schutzwache.UEBERALL);
        if (schildAbweisen(festesSchild(ort), team,
                hausfrage.pruefe(wer, de.freimarken.kern.Tat.BAUEN, ort))) {
            nein(ereignis.getPlayer(), ereignis);
        }
    }

    private static Player spielerHinter(Entity wer) {
        if (wer instanceof Player p) {
            return p;
        }
        if (wer instanceof Projectile geschoss && geschoss.getShooter() instanceof Player p) {
            return p;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegEimerLeeren(PlayerBucketEmptyEvent ereignis) {
        weise(ereignis.getPlayer(), ereignis.getBlock().getLocation(), ereignis);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegEimerFuellen(PlayerBucketFillEvent ereignis) {
        weise(ereignis.getPlayer(), ereignis.getBlock().getLocation(), ereignis);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegWesenSchoepfen(PlayerBucketEntityEvent ereignis) {
        weise(ereignis.getPlayer(), ereignis.getEntity().getLocation(), ereignis);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegAnzuenden(BlockIgniteEvent ereignis) {
        // Jedes Anzuenden im Haus, mit oder ohne Spieler: Feuer ist kein Journalweg.
        if (beruehrtHaus(List.of(nichts(hausAm(ereignis.getBlock().getLocation()))))) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegBildAufhaengen(HangingPlaceEvent ereignis) {
        if (ereignis.getPlayer() != null) {
            weise(ereignis.getPlayer(), ereignis.getEntity().getLocation(), ereignis);
        }
    }

    /**
     * Haengendes faellt ab: durch einen Spieler (Ursache ENTITY, dann der Weg oben) oder
     * durch Physik/Sprengung - im Haus nie, sonst fiele ein Rahmen der Ausstattung herunter.
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegHaengendesAb(HangingBreakEvent ereignis) {
        Location ort = ereignis.getEntity().getLocation();
        if (ereignis instanceof org.bukkit.event.hanging.HangingBreakByEntityEvent durch
                && spielerHinter(durch.getRemover()) != null) {
            weise(spielerHinter(durch.getRemover()), ort, ereignis);
            return;
        }
        if (beruehrtHaus(List.of(nichts(hausAm(ort))))) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegWesenAnklicken(PlayerInteractEntityEvent ereignis) {
        if (Schutzwache.tatAmWesen(ereignis.getRightClicked()) == de.freimarken.kern.Tat.BAUEN) {
            weise(ereignis.getPlayer(), ereignis.getRightClicked().getLocation(), ereignis);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegStaender(PlayerArmorStandManipulateEvent ereignis) {
        weise(ereignis.getPlayer(), ereignis.getRightClicked().getLocation(), ereignis);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegWesenSetzen(EntityPlaceEvent ereignis) {
        if (ereignis.getPlayer() != null) {
            weise(ereignis.getPlayer(), ereignis.getEntity().getLocation(), ereignis);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegWesenSchaden(EntityDamageByEntityEvent ereignis) {
        Player wer = spielerHinter(ereignis.getDamager());
        if (wer != null && wesenDesHauses(ereignis.getEntity())) {
            weise(wer, ereignis.getEntity().getLocation(), ereignis);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegFahrzeugSchaden(VehicleDamageEvent ereignis) {
        Player wer = spielerHinter(ereignis.getAttacker());
        if (wer != null) {
            weise(wer, ereignis.getVehicle().getLocation(), ereignis);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegLeinen(PlayerLeashEntityEvent ereignis) {
        weise(ereignis.getPlayer(), ereignis.getEntity().getLocation(), ereignis);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegEntleinen(PlayerUnleashEntityEvent ereignis) {
        weise(ereignis.getPlayer(), ereignis.getEntity().getLocation(), ereignis);
    }

    /**
     * Klicken: ein Werkzeug, das den Block aendert, ohne ihn zu setzen (Axt, Hacke, Schaufel,
     * Farbe, Knochenmehl, Feuerzeug, Eimer), ein heikler Block (BAUEN) und Treten. Ein
     * Block in der Hand geht weiter - er wird ueber BlockPlace gemerkt.
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegKlicken(PlayerInteractEvent ereignis) {
        Block block = ereignis.getClickedBlock();
        if (block == null || ziel(ereignis.getPlayer(), block.getLocation()) == null) {
            return;
        }
        boolean heikel = Schutzwache.tatAn(block) == de.freimarken.kern.Tat.BAUEN;
        if (ereignis.getAction() == Action.PHYSICAL) {
            if (heikel) {
                ereignis.setCancelled(true);
            }
            return;
        }
        if (ereignis.getAction() == Action.LEFT_CLICK_BLOCK) {
            // Das Drachenei springt beim Linksklick [B13] - auch der Mieter nicht.
            if (springtWeg(block.getType().name())) {
                nein(ereignis.getPlayer(), ereignis);
                ereignis.setUseInteractedBlock(Event.Result.DENY);
            }
            return;
        }
        if (ereignis.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        boolean hand = ereignis.getItem() != null && !ereignis.getItem().getType().isBlock()
                && Schutzwache.aendertBlock(ereignis.getItem());
        if (heikel) {
            ereignis.setUseInteractedBlock(Event.Result.DENY);
        }
        if (hand) {
            ereignis.setUseItemInHand(Event.Result.DENY);
        }
        if (heikel || hand) {
            ereignis.getPlayer().sendActionBar(
                    sprache.eineZeile(HausSatz.SCHUTZ_WEG, Einsatz.keine()));
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegFliessen(BlockFromToEvent ereignis) {
        if (beruehrtHaus(List.of(nichts(hausAm(ereignis.getBlock().getLocation())),
                nichts(hausAm(ereignis.getToBlock().getLocation()))))) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegKolbenSchieben(BlockPistonExtendEvent ereignis) {
        if (beruehrtHaus(kolbenorte(ereignis.getBlock(), ereignis.getBlocks(),
                ereignis.getDirection()))) {
            ereignis.setCancelled(true);
        }
    }

    /** Beim Ziehen zeigt getDirection() vom Kolben WEG - darum die Gegenrichtung. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegKolbenZiehen(BlockPistonRetractEvent ereignis) {
        if (beruehrtHaus(kolbenorte(ereignis.getBlock(), ereignis.getBlocks(),
                ereignis.getDirection().getOppositeFace()))) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegAbbrennen(BlockBurnEvent ereignis) {
        if (beruehrtHaus(List.of(nichts(hausAm(ereignis.getBlock().getLocation()))))) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegAusbreiten(BlockSpreadEvent ereignis) {
        if (beruehrtHaus(List.of(nichts(hausAm(ereignis.getBlock().getLocation())),
                nichts(hausAm(ereignis.getSource().getLocation()))))) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Sand, Kies, Amboss, Drachenei [B11, geld-2; B12]: im Haus weder losfallen noch landen -
     * ein gefallener Block steht an einem Ort, den das Journal nie gesehen hat. Das Losfallen
     * abbrechen laesst den Block stehen (Gutachten 3: Amboss ueber dem abgebauten W). Ein
     * abgebrochenes LANDEN verwirft das Wesen ohne Gegenstand - darum faellt der Block dann
     * als Gegenstand an der Landestelle [B12, Pruefer 11 Befund 4].
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegSchwerkraft(EntityChangeBlockEvent ereignis) {
        // Nur der fallende Block - Enderman und Zombie sind nicht dieser Weg.
        if (ereignis.getEntityType() != EntityType.FALLING_BLOCK
                || !beruehrtHaus(List.of(nichts(hausAm(ereignis.getBlock().getLocation()))))) {
            return;
        }
        ereignis.setCancelled(true);
        if (ereignis.getEntity() instanceof org.bukkit.entity.FallingBlock fallend
                && landet(ereignis.getTo().name(), fallend.getBlockData().getMaterial().name())
                && fallend.getDropItem()) {
            alsGegenstand(ereignis.getBlock().getLocation(), fallend.getBlockData());
        }
    }

    /**
     * Landet der fallende Block (das Ziel ist seine eigene Art) oder faellt er los (das Ziel
     * ist Luft oder Wasser, etwa beim gewaesserten Tropfstein)? Rein aus den Namen [B12].
     */
    static boolean landet(String zielArt, String fallendArt) {
        return zielArt != null && zielArt.equals(fallendArt);
    }

    /** Die Naht: der Block als Gegenstand in die Welt (Material ist kein Gegenstand). */
    private static void alsGegenstand(Location ort, org.bukkit.block.data.BlockData daten) {
        org.bukkit.Material als = daten.getPlacementMaterial();
        if (ort.getWorld() != null && als.isItem() && !als.isAir()) {
            ort.getWorld().dropItemNaturally(ort, new org.bukkit.inventory.ItemStack(als));
        }
    }

    /** Die Liste wird nur um die Hausbloecke gekuerzt - der Knall bleibt (Weltwache). */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegSprengen(EntityExplodeEvent ereignis) {
        ereignis.blockList().removeIf(b -> beruehrtHaus(List.of(nichts(hausAm(b.getLocation())))));
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void wegBlockSprengen(BlockExplodeEvent ereignis) {
        ereignis.blockList().removeIf(b -> beruehrtHaus(List.of(nichts(hausAm(b.getLocation())))));
    }

    /** Kolben, jeder bewegte Block, sein Zielort und der Kopf - als Haeuser (null = keins). */
    private List<String> kolbenorte(Block kolben, List<Block> bewegte,
                                    org.bukkit.block.BlockFace richtung) {
        List<String> orte = new java.util.ArrayList<>();
        orte.add(nichts(hausAm(kolben.getLocation())));
        orte.add(nichts(hausAm(kolben.getRelative(richtung).getLocation())));
        for (Block b : bewegte) {
            orte.add(nichts(hausAm(b.getLocation())));
            orte.add(nichts(hausAm(b.getRelative(richtung).getLocation())));
        }
        return orte;
    }

    /** List.of nimmt kein null - "kein Haus" ist hier der leere Text. */
    private static String nichts(String haus) {
        return haus == null ? "" : haus;
    }

    /** Merkt im Arbeitsspeicher und gibt die Zeile dem Schreiber - nur beim ersten Mal. */
    void merke(Ziel z, String ursprung) {
        if (z == null) {
            return;
        }
        try {
            if (!journal.merke(z.haus(), z.mieter(), z.ort(), ursprung)) {
                return;
            }
            Rueckbaueintrag zeile = new Rueckbaueintrag(z.haus(), z.ort(), ursprung,
                    uhr.get().truncatedTo(ChronoUnit.MILLIS), z.mieter());
            schreiber.execute(() -> schreibe(zeile));
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Rueckbau-Journal: Ort " + z.ort() + " in Haus "
                    + z.haus() + " nicht gemerkt (" + fehler.getClass().getSimpleName()
                    + ") - der Block bleibt beim Auszug stehen.", fehler);
        }
    }

    private void schreibe(Rueckbaueintrag zeile) {
        try {
            ablage.merke(zeile);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.SEVERE, "Rueckbau-Journal: Zeile " + zeile.ort() + " in Haus "
                    + zeile.haus() + " nicht gespeichert (" + fehler.getClass().getSimpleName()
                    + ") - nach einem Neustart fehlt sie.", fehler);
        }
    }

    /**
     * Der Ort im Bauraum des Hauses, dessen Vertragsmieter dieser Spieler ist - sonst null.
     * Schalter aus heisst: nichts merken (der Hausschutz liess dann auch nichts bauen).
     */
    Ziel ziel(Player spieler, Location ort) {
        World welt = ort.getWorld();
        if (spieler == null || welt == null || !weltschluessel.equals(welt.key().asString())
                || !buch.werte().innenausbau()) {
            return null;
        }
        int x = ort.getBlockX();
        int y = ort.getBlockY();
        int z = ort.getBlockZ();
        for (Haus haus : buch.verzeichnis().alle()) {
            if (!haus.enthaelt(x, y, z)) {
                continue;
            }
            Hausvertrag v = buch.vertragImSpeicher(haus.schluessel());
            if (v == null || v.gesperrt() || !spieler.getUniqueId().equals(v.mieter())) {
                return null;
            }
            return new Ziel(haus.schluessel(), v.mieter(), new Haus.Punkt(x, y, z));
        }
        return null;
    }
}
