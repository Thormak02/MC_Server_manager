package de.freimarken.paper;

import com.destroystokyo.paper.entity.villager.Reputation;
import com.destroystokyo.paper.entity.villager.ReputationType;
import de.freimarken.kern.Dorfwerte;
import de.freimarken.kern.Farmregel;
import io.papermc.paper.event.player.PlayerPurchaseEvent;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.entity.ZombieVillager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.event.entity.VillagerAcquireTradeEvent;
import org.bukkit.event.entity.VillagerCareerChangeEvent;
import org.bukkit.event.entity.VillagerReplenishTradeEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.Merchant;
import org.bukkit.inventory.MerchantInventory;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;

/**
 * DIE DORFWACHE [13.12.2026, R49 Bahn D, Plan 2.5]: zucht, rabatt, nachschub, neuwurf,
 * handel, heilen, handels-xp und wanderhaendler.
 *
 * <p>Ab Werk gilt von diesen NUR {@code rabatt} [Nutzerentscheid 13.12.2026]; die uebrigen
 * sind gebaut und stehen nicht in {@code farmschutz.regeln}. Jeder Hoerer fragt ZUERST
 * {@code istFigur} (Altfurt-Figuren und Ratsherren tragen dieselbe Klasse), dann die Welt
 * ({@code gilt}), und greift nur bei {@link Villager} ein - nie beim Wanderhaendler, ausser
 * {@code wanderhaendler} ist gesetzt.
 *
 * <p><b>Rabatt</b> (V49 Punkt 12): Das Plugin setzt am Angebot den Paper-Schalter
 * {@code ignoreDiscounts} (er schaltet Ruf, Heilung und Held des Dorfes ab, aber auch den
 * Aufschlag bei schlechtem Ruf). Beim Oeffnen des Handels traegt es den Aufschlag
 * {@code max(0, -floor(ruf * preisfaktor))} wieder ein - einen Rabatt gibt es nie. Der
 * Dorfbewohner merkt sich mit einer Marke im Raum {@code farmschutz} (NICHT
 * {@code freimarken}: sonst zaehlte er als Plugin-Wesen und fiele aus der Wesengrenze der
 * Chunks), dass ihm der Schalter gesetzt wurde; nur so ist die Regel umkehrbar.
 */
final class Dorfwache implements Listener {

    /** Am Dorfbewohner: das Plugin hat {@code ignoreDiscounts} gesetzt. */
    static final NamespacedKey RABATT_MARKE = new NamespacedKey("farmschutz", "rabatt");

    /**
     * Hat der Spieler gerade "Held des Dorfes"? Ueber den SCHLUESSEL des Effekts und nicht
     * ueber die Konstante - sie steht in einer Registry, die ohne Server nicht lebt. Ein
     * Feld und keine feste Frage, damit die Probe sie setzen kann.
     */
    java.util.function.Predicate<Player> heldFrage = Dorfwache::heldDesDorfes;

    static boolean heldDesDorfes(Player spieler) {
        for (PotionEffect wirkung : spieler.getActivePotionEffects()) {
            if ("hero_of_the_village".equals(wirkung.getType().getKey().getKey())) {
                return true;
            }
        }
        return false;
    }

    private final Supplier<Dorfwerte> werte;
    private final BiPredicate<World, Farmregel> gilt;
    private final Farmmelder melder;
    private final Predicate<Entity> istFigur;

    Dorfwache(Supplier<Dorfwerte> werte, BiPredicate<World, Farmregel> gilt, Farmmelder melder,
            Predicate<Entity> istFigur) {
        if (werte == null || gilt == null || melder == null || istFigur == null) {
            throw new IllegalArgumentException("Ohne Werte, Regelfrage, Melder und"
                    + " Figurenfrage entscheidet die Dorfwache nichts");
        }
        this.werte = werte;
        this.gilt = gilt;
        this.melder = melder;
        this.istFigur = istFigur;
    }

    /** Ein Dorfbewohner, den diese Wache anfassen darf: kein Figur, die Regel gilt. */
    private boolean trifft(Entity wesen, Farmregel regel) {
        return !istFigur.test(wesen) && gilt.test(wesen.getWorld(), regel);
    }

    private void meldeDorf(Farmregel regel, Satz satz, Location ort, Player taeter) {
        melder.melde(regel, satz, Einsatz.keine(), ort, taeter);
    }

    // ------------------------------------------------------------------ zucht

    /** Kein Dorfbewohner-Kind. Tiere und die Gegner-Marken bleiben unberuehrt. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimZuechten(EntityBreedEvent ereignis) {
        if (ereignis.getEntity() instanceof Villager kind && trifft(kind, Farmregel.ZUCHT)) {
            ereignis.setCancelled(true);
            meldeDorf(Farmregel.ZUCHT, DorfschutzSatz.ZUCHT, kind.getLocation(),
                    ereignis.getBreeder() instanceof Player spieler ? spieler : null);
        }
    }

    /** Rueckfall, falls {@code EntityBreedEvent} nicht feuert: das Kind selbst. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimGeboren(CreatureSpawnEvent ereignis) {
        if (ereignis.getSpawnReason() == CreatureSpawnEvent.SpawnReason.BREEDING
                && ereignis.getEntity() instanceof Villager kind
                && trifft(kind, Farmregel.ZUCHT)) {
            ereignis.setCancelled(true);
            meldeDorf(Farmregel.ZUCHT, DorfschutzSatz.ZUCHT, ereignis.getLocation(), null);
        }
    }

    // ------------------------------------------------------------------ heilen, rabatt

    /**
     * Rechtsklick auf einen Zombie-Dorfbewohner mit dem Goldapfel (heilen) oder auf einen
     * Dorfbewohner (rabatt: der Schalter wird VOR dem Handel gesetzt).
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimAnklicken(PlayerInteractEntityEvent ereignis) {
        Entity angeklickt = ereignis.getRightClicked();
        if (angeklickt instanceof ZombieVillager zombie) {
            if (trifft(zombie, Farmregel.HEILEN) && ereignis.getPlayer().getInventory()
                    .getItem(ereignis.getHand()) != null
                    && ereignis.getPlayer().getInventory().getItem(ereignis.getHand())
                            .getType() == Material.GOLDEN_APPLE) {
                ereignis.setCancelled(true);
                meldeDorf(Farmregel.HEILEN, DorfschutzSatz.HEILEN, zombie.getLocation(),
                        ereignis.getPlayer());
            }
            return;
        }
        if (angeklickt instanceof Villager dorfbewohner && !istFigur.test(dorfbewohner)) {
            stelleRabattEin(dorfbewohner);
        }
    }

    /**
     * Setzt {@code ignoreDiscounts} an allen Angeboten, wenn die Regel gilt - oder nimmt es
     * zurueck, wenn das Plugin es gesetzt hatte und die Regel jetzt nicht mehr gilt.
     */
    void stelleRabattEin(Villager dorfbewohner) {
        boolean an = gilt.test(dorfbewohner.getWorld(), Farmregel.RABATT);
        boolean markiert = dorfbewohner.getPersistentDataContainer().has(RABATT_MARKE,
                PersistentDataType.BYTE);
        if (!an && !markiert) {
            return;
        }
        for (int i = 0; i < dorfbewohner.getRecipeCount(); i++) {
            // getRecipe(i) liefert ein LEBENDES Angebot (V49, gemessen) - getRecipes() nicht.
            dorfbewohner.getRecipe(i).setIgnoreDiscounts(an);
        }
        if (an) {
            dorfbewohner.getPersistentDataContainer().set(RABATT_MARKE,
                    PersistentDataType.BYTE, (byte) 1);
        } else {
            dorfbewohner.getPersistentDataContainer().remove(RABATT_MARKE);
        }
    }

    /** Ein neues Angebot (etwa beim Stufenaufstieg) kommt ohne Rabatt zur Welt. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimNeuenAngebot(VillagerAcquireTradeEvent ereignis) {
        if (ereignis.getEntity() instanceof Villager dorfbewohner
                && trifft(dorfbewohner, Farmregel.RABATT)) {
            MerchantRecipe angebot = ereignis.getRecipe();
            angebot.setIgnoreDiscounts(true);
            ereignis.setRecipe(angebot);
        }
    }

    // ------------------------------------------------------------------ handel, rabatt, wanderhaendler

    /**
     * Das Handelsfenster oeffnet: Bei handel bleibt es zu, beim Wanderhaendler (wanderhaendler)
     * ebenso; sonst traegt rabatt den Aufschlag bei schlechtem Ruf wieder ein.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimOeffnen(InventoryOpenEvent ereignis) {
        if (!(ereignis.getInventory() instanceof MerchantInventory fenster)
                || !(ereignis.getPlayer() instanceof Player spieler)) {
            return;
        }
        Merchant haendler = fenster.getMerchant();
        if (haendler instanceof WanderingTrader fahrender) {
            if (trifft(fahrender, Farmregel.WANDERHAENDLER)) {
                ereignis.setCancelled(true);
                meldeDorf(Farmregel.WANDERHAENDLER, DorfschutzSatz.WANDERHAENDLER,
                        fahrender.getLocation(), spieler);
            }
            return;
        }
        if (!(haendler instanceof Villager dorfbewohner) || istFigur.test(dorfbewohner)) {
            return;
        }
        World welt = dorfbewohner.getWorld();
        if (gilt.test(welt, Farmregel.HANDEL)) {
            ereignis.setCancelled(true);
            meldeDorf(Farmregel.HANDEL, DorfschutzSatz.HANDEL, dorfbewohner.getLocation(),
                    spieler);
            return;
        }
        if (gilt.test(welt, Farmregel.RABATT)) {
            tragAufschlagEin(dorfbewohner, spieler);
        }
    }

    /**
     * Setzt je Angebot den Vanilla-Aufschlag aus dem Ruf - und nur ihn. Der Schalter
     * {@code ignoreDiscounts} hat den Rest (Nachlass aus Ruf, Heilung, Held) schon
     * abgeschaltet. Sagt dem Spieler einen Satz, wenn ihm sonst ein Nachlass zugestanden
     * haette.
     */
    void tragAufschlagEin(Villager dorfbewohner, Player spieler) {
        Dorfwerte w = werte.get();
        int ruf = w.ruf(rohwerte(dorfbewohner.getReputation(spieler.getUniqueId())));
        for (int i = 0; i < dorfbewohner.getRecipeCount(); i++) {
            MerchantRecipe angebot = dorfbewohner.getRecipe(i);
            angebot.setIgnoreDiscounts(true);
            angebot.setSpecialPrice(Dorfwerte.aufschlag(ruf, angebot.getPriceMultiplier()));
        }
        dorfbewohner.getPersistentDataContainer().set(RABATT_MARKE, PersistentDataType.BYTE,
                (byte) 1);
        if (ruf > 0 || heldFrage.test(spieler)) {
            meldeDorf(Farmregel.RABATT, DorfschutzSatz.RABATT, dorfbewohner.getLocation(),
                    spieler);
        }
    }

    /** Die Rohwerte je Rufart, klein benannt - ohne Eintrag ist alles 0. */
    static Map<String, Integer> rohwerte(Reputation ruf) {
        Map<String, Integer> raus = new LinkedHashMap<>();
        if (ruf != null) {
            for (ReputationType art : ReputationType.values()) {
                raus.put(art.name().toLowerCase(Locale.ROOT), ruf.getReputation(art));
            }
        }
        return raus;
    }

    // ------------------------------------------------------------------ nachschub, neuwurf

    /** Ein verbrauchtes Angebot bleibt verbraucht. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimNachfuellen(VillagerReplenishTradeEvent ereignis) {
        if (ereignis.getEntity() instanceof Villager dorfbewohner
                && trifft(dorfbewohner, Farmregel.NACHSCHUB)) {
            ereignis.setCancelled(true);
            meldeDorf(Farmregel.NACHSCHUB, DorfschutzSatz.NACHSCHUB,
                    dorfbewohner.getLocation(), null);
        }
    }

    /**
     * Der Beruf bleibt, auch wenn der Arbeitsblock fehlt. Einmal wird die Erfahrung
     * angehoben, damit Vanilla es nicht in jedem Takt neu versucht - mit Erfahrung gilt der
     * Beruf als fest. {@code EMPLOYED} (ein Arbeitsloser bekommt Beruf) bleibt erlaubt.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimBerufswechsel(VillagerCareerChangeEvent ereignis) {
        if (ereignis.getReason() != VillagerCareerChangeEvent.ChangeReason.LOSING_JOB) {
            return;
        }
        Villager dorfbewohner = ereignis.getEntity();
        if (!trifft(dorfbewohner, Farmregel.NEUWURF)) {
            return;
        }
        ereignis.setCancelled(true);
        int fest = werte.get().neuwurfErfahrung();
        if (dorfbewohner.getVillagerExperience() < fest) {
            dorfbewohner.setVillagerExperience(fest);
        }
        meldeDorf(Farmregel.NEUWURF, DorfschutzSatz.NEUWURF, dorfbewohner.getLocation(), null);
    }

    // ------------------------------------------------------------------ handels-xp

    /**
     * Die Frage aus {@link Werkstattwache#beimHandel}: Gibt dieser Kauf dem Spieler keine
     * Erfahrung? Kein zweiter Hoerer - die Werkstattwache hat den Riegel schon.
     *
     * @return ob die Erfahrung wegfaellt (der Aufrufer setzt {@code setRewardExp(false)})
     */
    boolean sperrtHandelsXp(PlayerPurchaseEvent ereignis) {
        if (!(ereignis.getMerchant() instanceof Villager dorfbewohner)
                || !trifft(dorfbewohner, Farmregel.HANDELS_XP)) {
            return false;
        }
        meldeDorf(Farmregel.HANDELS_XP, DorfschutzSatz.HANDELS_XP, dorfbewohner.getLocation(),
                ereignis.getPlayer());
        return true;
    }
}
