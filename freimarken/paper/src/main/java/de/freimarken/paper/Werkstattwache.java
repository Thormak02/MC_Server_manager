package de.freimarken.paper;

import de.freimarken.kern.Werkstattregel;
import de.freimarken.kern.Werkstattregel.Stueck;
import de.freimarken.kern.Werkstattregel.Weg;
import io.papermc.paper.event.player.PlayerPurchaseEvent;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.NamespacedKey;
import org.bukkit.block.BrushableBlock;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Wolf;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDispenseLootEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerItemMendEvent;
import org.bukkit.event.world.LootGenerateEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Die Werkstatt-Sperren [07.12.2026, E10 und E4] - Reparieren und Verzieren nur beim Schmied
 * in Altfurt, kein neues Mending, keine Verzierungsvorlagen in der Welt.
 *
 * <p><b>Duenn, und das ist Absicht.</b> Jeder Zuhoerer liest aus dem Ereignis die Gegenstaende,
 * laesst sie von der {@link Hand} zu einem {@link Stueck} machen und fragt die
 * {@link Werkstattregel}. Die Hand ist die Naht zu Bukkit: Haltbarkeit, Schaden und
 * Verzauberungen sind ohne Server nicht zu lesen, und so ist jeder Zweig trotzdem in einer
 * Probe durchlaufbar.
 *
 * <p><b>Ganzer Server, keine Weltpruefung.</b> Der Server IST der Citybuild; eine Liste von
 * Welten waere eine zweite Wahrheit neben {@code welten:} und vergaesse die naechste.
 *
 * <p><b>Die Ereignisse je Weg:</b>
 * <ul>
 * <li>Amboss (Reparatur und Mending-Buch): {@link PrepareAnvilEvent}, Ergebnis leer.
 *     Buch auf Werkzeug ohne Mending und Umbenennen bleiben. Reparatur heisst auch der
 *     Uebertrag: ein beschaedigtes Stueck im ZWEITEN Platz. Ein graviertes Stueck [E5]
 *     bekommt keinen anderen Namen.</li>
 * <li>Wolfspanzer: {@link PlayerInteractEntityEvent} - Hornschild auf einen Wolf mit
 *     beschaedigtem Koerperpanzer, fuer beide Haende.</li>
 * <li>Schleifstein: {@link PrepareGrindstoneEvent} - zwei Stuecke mit Haltbarkeit.</li>
 * <li>Werkbank: {@link PrepareItemCraftEvent} - {@code isRepair()} und das Vervielfaeltigen
 *     einer Vorlage (Ergebnis ist eine Vorlage).</li>
 * <li>Crafter: {@link CrafterCraftEvent} - Rezeptschluessel und Ergebnis, wie an der
 *     Werkbank.</li>
 * <li>Wappenbanner [09.12.2026, A11, geld-3], an Werkbank (auch 2x2 im Inventar) und Crafter:
 *     Das Plugin bastelt nie ein Wappenbanner - jedes Rezeptergebnis, das eines ist, ist
 *     eine Kopie (banner_duplicate). Liegt eines im Raster und gibt es ein Ergebnis, ist es
 *     die Schild-Verzierung (shield_decoration) oder ein fremdes Rezept: ebenfalls gesperrt.
 *     OHNE Schalter in {@code werkstatt}: Das ist ein Schutz des Wappenpreises und kein
 *     Spielwert - eine Kopie gaebe jedem das Wappen eines anderen gratis.</li>
 * <li>Mending-Wirkung: {@link PlayerItemMendEvent}, abgebrochen - die Erfahrung geht dann an
 *     den Spieler.</li>
 * <li>Beute in Strukturtruhen: {@link LootGenerateEvent} - Vorlagen heraus, Mending aus
 *     Stuecken und Buechern.</li>
 * <li>Angeln: {@link PlayerFishEvent} auf HIGHEST, NACH der Angelwache (HIGH), die den Fang
 *     selbst tauschen kann.</li>
 * <li>Tresore der Pruefkammern: {@link BlockDispenseLootEvent}.</li>
 * <li>Handel: {@link PlayerPurchaseEvent} - EIN Riegel fuer Dorfbewohner und fahrende
 *     Haendler, alte und neue Angebote. Ein Abfangen beim Entstehen eines Angebots
 *     erreichte die schon vorhandenen nicht.</li>
 * <li>Verzauberungstisch: {@link EnchantItemEvent} - ab Werk nie Mending (Schatz), der
 *     Riegel haelt ein Datapack.</li>
 * <li>Wesen (Grosser Waechter): {@link EntityDeathEvent}.</li>
 * <li>Archaeologie: {@link BlockDropItemEvent}, NUR wenn der Block verdaechtiger Sand oder
 *     Kies war ({@link BrushableBlock}). Paper hat kein Pinsel-Ereignis; der Fund faellt als
 *     Block-Drop eines Spielers. Ohne die Frage nach dem Block traefe es auch den Inhalt
 *     einer abgebauten Kiste. NICHT {@code ItemSpawnEvent}: Das traefe jeden Gegenstand, der
 *     irgendwo in die Welt faellt - Kisteninhalt, die Habe eines Gestorbenen - und naehme
 *     einem Spieler seine alten Vorlagen weg. Am Probeserver zu bestaetigen.</li>
 * <li>Schmiedetisch: {@link PrepareSmithingEvent} - eine Verzierungsvorlage im Platz, Ergebnis
 *     leer. Die Netherit-Aufwertung bleibt. So sind auch ALTE Vorlagen im Besitz
 *     wirkungslos.</li>
 * </ul>
 *
 * <p><b>Bewusst NICHT {@code Bukkit.removeRecipe}:</b> {@code /minecraft:reload} stellte die
 * Rezepte wieder her, und ein zweiter Riegel fuer denselben Fall verdeckte den ersten.
 */
final class Werkstattwache implements Listener {

    /** So selten kommt ein Handbalken je Spieler und Satz - ein Amboss feuert bei jedem Klick. */
    static final long MELDEPAUSE_MS = 2_000L;

    /** Die Mending-Wirkung feuert bei jeder Erfahrungskugel - der Hinweis kommt selten. */
    static final long MENDING_PAUSE_MS = 10L * 60L * 1_000L;

    /**
     * Die Naht zu Bukkit - was ohne Server nicht zu lesen ist.
     */
    interface Hand {

        /** Was die Regel ueber einen Gegenstand wissen muss; {@code null} und Luft sind leer. */
        Stueck lies(ItemStack stueck);

        /**
         * Derselbe Gegenstand ohne Mending - ein Buch ohne weitere Verzauberung bekommt den
         * Ersatz aus {@code werkstatt.mending-ersatz}.
         *
         * @return der neue Gegenstand, oder {@code null}, wenn er wegfaellt (Buch ohne Ersatz)
         */
        ItemStack ohneMending(ItemStack stueck);

        /** Ob diese Verzauberung Mending ist. */
        boolean istMending(Enchantment verzauberung);

        /** Ob der Gegenstand die Gravurmarke des Schmieds traegt [E5]. */
        boolean graviert(ItemStack stueck);

        /** Der eigene Name des Gegenstands samt Farbe, als Vergleichstext; leer = keiner. */
        String name(ItemStack stueck);

        /** Der Text unter {@link Wappenbanner#MARKE}; {@code null} = keine Marke [A11]. */
        String wappenmarke(ItemStack stueck);

        /** Die Zutaten im Raster eines Crafters, solange er bastelt [A11]. */
        ItemStack[] crafterRaster(org.bukkit.block.Block crafter);
    }

    /** Der Schluessel der Wappenmarke, einmal gebaut [A11]. */
    private static final NamespacedKey WAPPENMARKE =
            java.util.Objects.requireNonNull(NamespacedKey.fromString(Wappenbanner.MARKE));

    private final Werkstattregel.Werte werte;
    private final Hand hand;
    private final Sprache sprache;
    private final Map<String, Long> letzteMeldung = new HashMap<>();

    Werkstattwache(Werkstattregel.Werte werte, Hand hand, Sprache sprache) {
        if (werte == null || hand == null || sprache == null) {
            throw new IllegalArgumentException("Die Werkstattwache braucht Werte, Hand und"
                    + " Sprache");
        }
        this.werte = werte;
        this.hand = hand;
        this.sprache = sprache;
    }

    /**
     * Liest {@code werkstatt} aus der config.yml. Ohne Abschnitt: aus, nichts gesperrt.
     *
     * <p>{@code an} muss ein echtes true oder false sein: Bukkit liest jedes andere Wort
     * stumm als false. Das waere hier zwar die sichere Seite, aber der Betreiber suchte
     * dann eine Sperre, die nie wirkt - also eine Klage.
     */
    static Werkstattregel.Werte werteAus(ConfigurationSection abschnitt, List<String> klagen) {
        if (abschnitt == null) {
            return new Werkstattregel.Werte(false, java.util.Set.of(), "");
        }
        if (abschnitt.isSet("an") && !abschnitt.isBoolean("an")) {
            klagen.add("werkstatt.an: '" + abschnitt.get("an") + "' ist weder true noch false"
                    + " - die Werkstatt bleibt AUS.");
        }
        return Werkstattregel.Werte.aus(abschnitt.getBoolean("an", false),
                abschnitt.getStringList("sperren"), abschnitt.getString("mending-ersatz"),
                klagen);
    }

    // --- Reparatur ---------------------------------------------------------------

    /**
     * Amboss: Ausbessern (auch der Uebertrag eines beschaedigten Stuecks im zweiten Platz),
     * ein Mending-Buch auf ein Stueck ohne Mending und das Umbenennen eines gravierten
     * Stuecks.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void beimAmboss(PrepareAnvilEvent ereignis) {
        ItemStack erster = ereignis.getInventory().getFirstItem();
        Stueck eingang = hand.lies(erster);
        Stueck zweiter = hand.lies(ereignis.getInventory().getSecondItem());
        ItemStack roh = ereignis.getResult();
        Stueck ergebnis = hand.lies(roh);
        if (werte.sperrt(Weg.AMBOSS_REPARATUR)
                && Werkstattregel.istReparatur(eingang, zweiter, ergebnis)) {
            ereignis.setResult(null);
            melde(ereignis.getView().getPlayer(), WacheSatz.WERKSTATT_REPARATUR,
                    MELDEPAUSE_MS);
        } else if (werte.sperrt(Weg.MENDING_AMBOSS)
                && Werkstattregel.bringtMending(eingang, ergebnis)) {
            ereignis.setResult(null);
            melde(ereignis.getView().getPlayer(), WacheSatz.WERKSTATT_MENDING, MELDEPAUSE_MS);
        } else if (werte.sperrt(Weg.GRAVUR_UMBENENNEN) && erster != null
                && Werkstattregel.istGravurUmbenennung(hand.graviert(erster),
                        roh != null && !roh.isEmpty(), hand.name(erster), hand.name(roh))) {
            ereignis.setResult(null);
            melde(ereignis.getView().getPlayer(), WacheSatz.WERKSTATT_GRAVUR, MELDEPAUSE_MS);
        }
    }

    /** Schleifstein: zwei Stuecke mit Haltbarkeit. Ein Stueck allein (Entzaubern) bleibt. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void beimSchleifstein(PrepareGrindstoneEvent ereignis) {
        if (werte.sperrt(Weg.SCHLEIFSTEIN) && Werkstattregel.istSchleifsteinReparatur(
                hand.lies(ereignis.getInventory().getUpperItem()),
                hand.lies(ereignis.getInventory().getLowerItem()))) {
            ereignis.setResult(null);
            melde(ereignis.getView().getPlayer(), WacheSatz.WERKSTATT_REPARATUR,
                    MELDEPAUSE_MS);
        }
    }

    /**
     * Wolf: ein Guerteltier-Hornschild bessert den Koerperpanzer aus - fuer BEIDE Haende,
     * je mit dem Stueck der Hand, die das Ereignis traegt.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimWolf(PlayerInteractEntityEvent ereignis) {
        if (!werte.sperrt(Weg.WOLFSPANZER_SCHUPPE)
                || !(ereignis.getRightClicked() instanceof Wolf wolf)) {
            return;
        }
        EntityEquipment ausruestung = wolf.getEquipment();
        Stueck panzer = ausruestung == null ? Stueck.LEER
                : hand.lies(ausruestung.getItem(EquipmentSlot.BODY));
        String inHand = hand.lies(ereignis.getPlayer().getInventory()
                .getItem(ereignis.getHand())).art();
        if (Werkstattregel.istSchuppenReparatur(true, inHand, panzer)) {
            ereignis.setCancelled(true);
            melde(ereignis.getPlayer(), WacheSatz.WERKSTATT_REPARATUR, MELDEPAUSE_MS);
        }
    }

    /**
     * Werkbank: ein Wappenbanner im Rezept (ohne Schalter), das Reparaturrezept und das
     * Vervielfaeltigen einer Vorlage.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void beimBasteln(PrepareItemCraftEvent ereignis) {
        if (wappenImRezept(ereignis.getInventory().getResult(),
                ereignis.getInventory().getMatrix())) {
            ereignis.getInventory().setResult(null);
            melde(ereignis.getView().getPlayer(), WappenSatz.KOPIE_GESPERRT, MELDEPAUSE_MS);
        } else if (werte.sperrt(Weg.WERKBANK_REPARATUR) && ereignis.isRepair()) {
            ereignis.getInventory().setResult(null);
            melde(ereignis.getView().getPlayer(), WacheSatz.WERKSTATT_REPARATUR,
                    MELDEPAUSE_MS);
        } else if (werte.sperrt(Weg.VORLAGEN_WERKBANK) && Werkstattregel.istVerzierungsvorlage(
                hand.lies(ereignis.getInventory().getResult()).art())) {
            ereignis.getInventory().setResult(null);
            melde(ereignis.getView().getPlayer(), WacheSatz.WERKSTATT_VERZIERUNG,
                    MELDEPAUSE_MS);
        }
    }

    /** Crafter: dieselben drei Faelle, ohne Spieler davor. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimCrafter(CrafterCraftEvent ereignis) {
        if (wappenImRezept(ereignis.getResult(), hand.crafterRaster(ereignis.getBlock()))) {
            ereignis.setCancelled(true);
        } else if (werte.sperrt(Weg.CRAFTER_REPARATUR) && Werkstattregel.istReparaturrezept(
                ereignis.getRecipe().getKey().asString())) {
            ereignis.setCancelled(true);
        } else if (werte.sperrt(Weg.VORLAGEN_CRAFTER) && Werkstattregel.istVerzierungsvorlage(
                hand.lies(ereignis.getResult()).art())) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Ob ein Wappenbanner in diesem Rezept steckt - als Ergebnis (eine Kopie) oder als Zutat
     * (Schild-Verzierung, fremdes Rezept). EINE Frage fuer Werkbank und Crafter. Ohne
     * Ergebnis nie: Ein Wappenbanner allein im Raster loest weder Sperre noch Meldung aus.
     */
    private boolean wappenImRezept(ItemStack ergebnis, ItemStack[] raster) {
        if (hand.lies(ergebnis).art().isEmpty()) {
            return false;
        }
        List<ItemStack> stuecke = new ArrayList<>();
        stuecke.add(ergebnis);
        if (raster != null) {
            stuecke.addAll(java.util.Arrays.asList(raster));
        }
        for (ItemStack stueck : stuecke) {
            if (stueck != null && Wappenbanner.istWappenbanner(hand.lies(stueck).art(),
                    hand.wappenmarke(stueck))) {
                return true;
            }
        }
        return false;
    }

    // --- Mending -----------------------------------------------------------------

    /** Mending wirkt nicht - die Erfahrung geht an den Spieler. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimAusbessern(PlayerItemMendEvent ereignis) {
        if (werte.sperrt(Weg.MENDING_WIRKUNG)) {
            ereignis.setCancelled(true);
            melde(ereignis.getPlayer(), WacheSatz.WERKSTATT_MENDING, MENDING_PAUSE_MS);
        }
    }

    /**
     * Die Frage der Dorfwache [13.12.2026, R49 Bahn D]: Gibt dieser Kauf dem Spieler keine
     * Erfahrung (Regel handels-xp)? Gesetzt bei der Anmeldung der Runde 49, geleert beim
     * Beenden; ohne sie bleibt der Handel, wie er war. Eine Naht und kein zweiter Hoerer:
     * Dieser Riegel ist der eine am Handel.
     */
    static volatile java.util.function.Predicate<PlayerPurchaseEvent> handelsXpSperre;

    /**
     * Handel: ein Angebot mit Mending wird nicht verkauft. Dazu, wenn die Dorfwache es
     * verlangt (handels-xp), faellt die Erfahrung des Kaufs weg.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimHandel(PlayerPurchaseEvent ereignis) {
        if (werte.sperrt(Weg.MENDING_HANDEL)
                && hand.lies(ereignis.getTrade().getResult()).mending()) {
            ereignis.setCancelled(true);
            melde(ereignis.getPlayer(), WacheSatz.WERKSTATT_MENDING, MELDEPAUSE_MS);
            return;
        }
        java.util.function.Predicate<PlayerPurchaseEvent> ohneErfahrung = handelsXpSperre;
        if (ohneErfahrung != null && ohneErfahrung.test(ereignis)) {
            ereignis.setRewardExp(false);
        }
    }

    /** Verzauberungstisch: Mending faellt aus dem Angebot; bleibt nichts, kein Zauber. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimVerzaubern(EnchantItemEvent ereignis) {
        if (werte.sperrt(Weg.MENDING_VERZAUBERUNGSTISCH)
                && ereignis.getEnchantsToAdd().keySet().removeIf(hand::istMending)
                && ereignis.getEnchantsToAdd().isEmpty()) {
            ereignis.setCancelled(true);
        }
    }

    /** Angeln: NACH der Angelwache, die den Fang selbst tauschen kann. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimAngeln(PlayerFishEvent ereignis) {
        if (ereignis.getState() != PlayerFishEvent.State.CAUGHT_FISH
                || !(ereignis.getCaught() instanceof Item fang)
                || !werte.sperrt(Weg.MENDING_ANGELN)
                || !hand.lies(fang.getItemStack()).mending()) {
            return;
        }
        ItemStack ohne = hand.ohneMending(fang.getItemStack());
        if (ohne == null) {
            fang.remove();
        } else {
            fang.setItemStack(ohne);
        }
    }

    // --- Beute: Mending und Vorlagen ----------------------------------------------

    /** Truhen, Faesser und Lorenkisten in Strukturen. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimBeutefuellen(LootGenerateEvent ereignis) {
        List<ItemStack> neu = bereinige(ereignis.getLoot(), Weg.VORLAGEN_BEUTE,
                Weg.MENDING_BEUTE);
        if (neu != null) {
            ereignis.setLoot(neu);
        }
    }

    /** Tresore der Pruefkammern. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimTresor(BlockDispenseLootEvent ereignis) {
        List<ItemStack> neu = bereinige(ereignis.getDispensedLoot(), Weg.VORLAGEN_TRESOR,
                Weg.MENDING_TRESOR);
        if (neu != null) {
            ereignis.setDispensedLoot(neu);
        }
    }

    /** Wesen - der Grosse Waechter laesst eine Vorlage fallen. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimTod(EntityDeathEvent ereignis) {
        // NUR der Grosse Waechter [08.12.2026, Gesamtgutachten]: PlayerDeathEvent teilt die
        // HandlerList - ohne diese Zeile verloere ein Gestorbener seine alten Vorlagen.
        if (!nurGrosserWaechter(ereignis.getEntity())) {
            return;
        }
        if (werte.sperrt(Weg.VORLAGEN_MOBS)) {
            ereignis.getDrops().removeIf(stueck ->
                    Werkstattregel.istVerzierungsvorlage(hand.lies(stueck).art()));
        }
    }

    /** Ob ein Tod die Vorlagen-Sperre angeht - nur der Grosse Waechter, nie ein Spieler. */
    static boolean nurGrosserWaechter(org.bukkit.entity.Entity wer) {
        return wer instanceof org.bukkit.entity.ElderGuardian;
    }

    /** Archaeologie - der Fund aus verdaechtigem Sand und Kies (siehe Klassenkopf). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimBlockfund(BlockDropItemEvent ereignis) {
        if (werte.sperrt(Weg.VORLAGEN_ARCHAEOLOGIE)
                && ereignis.getBlockState() instanceof BrushableBlock) {
            ereignis.getItems().removeIf(fund ->
                    Werkstattregel.istVerzierungsvorlage(hand.lies(fund.getItemStack()).art()));
        }
    }

    // --- Verzieren ---------------------------------------------------------------

    /** Schmiedetisch: eine Verzierungsvorlage im Platz - die Netherit-Aufwertung bleibt. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void beimSchmiedetisch(PrepareSmithingEvent ereignis) {
        if (werte.sperrt(Weg.SCHMIEDETISCH_VERZIERUNG) && Werkstattregel.istVerzierungsvorlage(
                hand.lies(ereignis.getInventory().getInputTemplate()).art())) {
            ereignis.setResult(null);
            melde(ereignis.getView().getPlayer(), WacheSatz.WERKSTATT_VERZIERUNG,
                    MELDEPAUSE_MS);
        }
    }

    /**
     * Eine Beuteliste ohne Vorlagen und ohne Mending.
     *
     * @return die neue Liste, oder {@code null}, wenn nichts zu aendern war
     */
    List<ItemStack> bereinige(List<ItemStack> beute, Weg vorlagen, Weg mending) {
        boolean ohneVorlagen = werte.sperrt(vorlagen);
        boolean ohneMending = werte.sperrt(mending);
        if (!ohneVorlagen && !ohneMending) {
            return null;
        }
        List<ItemStack> neu = new ArrayList<>();
        boolean geaendert = false;
        for (ItemStack stueck : beute) {
            Stueck gelesen = hand.lies(stueck);
            if (ohneVorlagen && Werkstattregel.istVerzierungsvorlage(gelesen.art())) {
                geaendert = true;
            } else if (ohneMending && gelesen.mending()) {
                geaendert = true;
                ItemStack ohne = hand.ohneMending(stueck);
                if (ohne != null) {
                    neu.add(ohne);
                }
            } else {
                neu.add(stueck);
            }
        }
        return geaendert ? neu : null;
    }

    /** EIN Handbalken, gedrosselt je Spieler und Satz. */
    private void melde(HumanEntity wer, Satz satz, long pauseMs) {
        if (!(wer instanceof Player spieler)) {
            return;
        }
        String schluessel = spieler.getUniqueId() + "|" + satz.pfad();
        long jetzt = System.nanoTime();
        Long zuletzt = letzteMeldung.get(schluessel);
        if (zuletzt != null && (jetzt - zuletzt) / 1_000_000L < pauseMs) {
            return;
        }
        letzteMeldung.put(schluessel, jetzt);
        spieler.sendActionBar(sprache.eineZeile(satz, Einsatz.keine()));
    }

    /**
     * Die Hand ueber Bukkit.
     *
     * @param ersatzName der Name aus {@code werkstatt.mending-ersatz}, leer = keiner
     * @param klagen     ein unbekannter Name landet hier, und das Buch faellt dann weg
     */
    static Hand ueberBukkit(String ersatzName, List<String> klagen) {
        Enchantment ersatz = null;
        if (ersatzName != null && !ersatzName.isEmpty()) {
            NamespacedKey schluessel = NamespacedKey.fromString(ersatzName);
            ersatz = schluessel == null ? null : RegistryAccess.registryAccess()
                    .getRegistry(RegistryKey.ENCHANTMENT).get(schluessel);
            if (ersatz == null) {
                klagen.add("werkstatt.mending-ersatz: '" + ersatzName + "' ist keine"
                        + " Verzauberung - ein Mending-Buch ohne weitere Verzauberung faellt"
                        + " weg.");
            }
        }
        Enchantment imBuch = ersatz;
        return new Hand() {
            @Override
            public Stueck lies(ItemStack stueck) {
                if (stueck == null || stueck.isEmpty()) {
                    return Stueck.LEER;
                }
                ItemMeta bauplan = stueck.getItemMeta();
                int schaden = bauplan instanceof Damageable teil ? teil.getDamage() : 0;
                boolean mending = stueck.containsEnchantment(Enchantment.MENDING)
                        || (bauplan instanceof EnchantmentStorageMeta buch
                                && buch.hasStoredEnchant(Enchantment.MENDING));
                return new Stueck(stueck.getType().getKey().getKey(),
                        stueck.getType().getMaxDurability() > 0, schaden, mending);
            }

            @Override
            public ItemStack ohneMending(ItemStack stueck) {
                ItemStack neu = stueck.clone();
                neu.removeEnchantment(Enchantment.MENDING);
                if (neu.getItemMeta() instanceof EnchantmentStorageMeta buch) {
                    buch.removeStoredEnchant(Enchantment.MENDING);
                    if (!buch.hasStoredEnchants()) {
                        if (imBuch == null) {
                            return null;
                        }
                        buch.addStoredEnchant(imBuch, imBuch.getMaxLevel(), true);
                    }
                    neu.setItemMeta(buch);
                }
                return neu;
            }

            @Override
            public boolean istMending(Enchantment verzauberung) {
                return Enchantment.MENDING.equals(verzauberung);
            }

            @Override
            public boolean graviert(ItemStack stueck) {
                return stueck != null && !stueck.isEmpty() && stueck.getItemMeta() != null
                        && stueck.getItemMeta().getPersistentDataContainer()
                                .has(SchmiedBefehle.GRAVURMARKE);
            }

            @Override
            public String name(ItemStack stueck) {
                if (stueck == null || stueck.isEmpty() || stueck.getItemMeta() == null
                        || !stueck.getItemMeta().hasCustomName()) {
                    return "";
                }
                return String.valueOf(stueck.getItemMeta().customName());
            }

            @Override
            public String wappenmarke(ItemStack stueck) {
                if (stueck == null || stueck.isEmpty() || !stueck.hasItemMeta()) {
                    return null;
                }
                var daten = stueck.getItemMeta().getPersistentDataContainer();
                return daten.has(WAPPENMARKE, org.bukkit.persistence.PersistentDataType.STRING)
                        ? daten.get(WAPPENMARKE, org.bukkit.persistence.PersistentDataType.STRING)
                        : null;
            }

            @Override
            public ItemStack[] crafterRaster(org.bukkit.block.Block crafter) {
                return crafter != null && crafter.getState() instanceof org.bukkit.block.Crafter
                        kasten ? kasten.getInventory().getContents() : new ItemStack[0];
            }
        };
    }
}
