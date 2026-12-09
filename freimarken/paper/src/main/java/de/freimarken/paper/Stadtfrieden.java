package de.freimarken.paper;

import de.freimarken.kern.Tat;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.vehicle.VehicleDamageEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Der Stadtfrieden [06.12.2026] - der Spawn ist ein Ort ohne Gefahr und ohne Eingriff.
 *
 * <p><b>Eine eigene Wache und keine Ortsregel der Schutzwache</b>, und das ist entschieden,
 * nicht bequem: Die Schutzwache fragt ihre Ortsregel nur an Bloecken, die sie selbst fuer
 * heikel haelt ({@link Schutzwache#tatAn} ungleich {@code null}), und nur an Wesen, die zu
 * einem Grundstueck gehoeren. Werkbank, Amboss, Steinsaege, ein Wurf in die Luft, ein
 * Spieler als Wesen und das Wegwerfen kaemen bei ihr nie an - eine Ortsregel haette also
 * die Haelfte gehalten, und die andere Haelfte stuende hier. Das waeren zwei Stellen fuer
 * EINE Regel. Hier steht sie einmal: {@link #imFrieden} sagt, WO sie gilt,
 * {@link #darfAnfassen} sagt, WER ausgenommen ist, {@link #erlaubt} sagt, WAS anklickbar
 * bleibt - und jeder Zugang unten fragt nur diese drei.
 *
 * <p><b>Die Reihenfolge der Zuhoerer ist der Durchlass</b>, darum steht sie an jedem:
 * Der Blockklick laeuft auf HIGHEST und mit ignoreCancelled - NACH dem Shopklick (HIGH,
 * er setzt nach einem Handel selbst DENY), nach Fundwache und Rennleitung (LOWEST, sie
 * brechen ihren Klick selbst ab, das Startschild und die Fundstelle wirken also schon).
 * Behaelter ({@link Container}) laesst er durch; ob eine Kiste aufgeht, entscheiden
 * Einrichtungswache, Truhenwache und Shopwache am Oeffnen. Der Schaden laeuft auf LOW
 * (LOWEST gehoert der Feuerwerkwache): Aufwaermzeit.beiSchaden sieht ihn nicht mehr.
 *
 * <p><b>Nicht belauscht</b> - und das ist der Durchlass fuer die Rennen: VehicleEnter und
 * EntityMount (die Rennleitung setzt per addPassenger ins Regattaboot und aufs Leihpferd),
 * PlayerSwapHandItems (F-Taste im Ringflug), PlayerMove (Rundgang, Tore, Fundschritte),
 * Portale und Befehle (/weg, /warp).
 */
final class Stadtfrieden implements Listener {

    /** So selten kommt die Absage je Spieler - wie beim Bauschutz. */
    private static final long MELDEPAUSE_MS = 2_000L;

    /**
     * Was die config.yml unter {@code frieden} sagt - roh, als Namen.
     *
     * <p>Als Namen und nicht als Bukkit-Werte: So ist der Leser ohne Server zu pruefen, und
     * aufgeloest wird an EINER Stelle ({@link #baue}), die jedes unbekannte Wort beklagt.
     */
    record Werte(List<String> welten, List<String> erlaubt, List<String> schadenErlaubt,
                 List<String> werkbaenke, List<String> wesenGesperrt, List<String> rueckstoss,
                 boolean wegwerfenGesperrt, Map<String, Object> spielregeln) {

        static Werte aus(ConfigurationSection abschnitt) {
            if (abschnitt == null) {
                return new Werte(List.of(), List.of(), List.of(), List.of(), List.of(),
                        List.of(), false, Map.of());
            }
            Map<String, Object> regeln = new LinkedHashMap<>();
            ConfigurationSection spiel = abschnitt.getConfigurationSection("spielregeln");
            if ((spiel == null || spiel.getKeys(false).isEmpty())
                    && abschnitt.getRoot() != null
                    && abschnitt.getRoot().getDefaults() != null) {
                // Alte config.yml ohne frieden [06.12.2026]: Die Listen fallen von selbst
                // auf die Jar-Vorgabe zurueck, die Schluessel eines Abschnitts nicht.
                spiel = abschnitt.getRoot().getDefaults()
                        .getConfigurationSection("frieden.spielregeln");
            }
            if (spiel != null) {
                for (String name : spiel.getKeys(false)) {
                    regeln.put(name, spiel.get(name));
                }
            }
            return new Werte(klein(abschnitt.getStringList("welten")),
                    klein(abschnitt.getStringList("erlaubt")),
                    klein(abschnitt.getStringList("schaden-erlaubt")),
                    klein(abschnitt.getStringList("werkbaenke")),
                    klein(abschnitt.getStringList("wesen-gesperrt")),
                    klein(abschnitt.getStringList("rueckstoss")),
                    abschnitt.getBoolean("wegwerfen-gesperrt", true), Map.copyOf(regeln));
        }

        private static List<String> klein(List<String> namen) {
            List<String> aus = new ArrayList<>();
            for (String name : namen) {
                if (name != null && !name.isBlank()) {
                    aus.add(name.trim().toLowerCase(Locale.ROOT));
                }
            }
            return List.copyOf(aus);
        }
    }

    /**
     * Namen in Werte einer Aufzaehlung - was nicht passt, landet in {@code unbekannt}.
     *
     * <p>Gross oder klein ist gleich: In der Datei steht {@code kill}, Paper heisst es
     * {@code KILL}.
     */
    static <E extends Enum<E>> Set<E> namen(Class<E> art, List<String> namen,
            List<String> unbekannt) {
        if (namen.isEmpty()) {
            // Ohne Namen keine Aufzaehlung anfassen: InventoryType geht ueber MenuType an
            // die Registry und wirft ohne Server.
            return Set.of();
        }
        Set<E> aus = EnumSet.noneOf(art);
        for (String name : namen) {
            try {
                aus.add(Enum.valueOf(art, name.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException falsch) {
                unbekannt.add(name);
            }
        }
        return aus;
    }

    /**
     * Ob ein Rechtsklick an diesem Block durchgeht - die reine Regel, ohne Server.
     *
     * <p>Erlaubt (Tuer, Zauntor) oder ein Behaelter: durch. Ein Behaelter, weil die Kiste
     * selbst beim Oeffnen gefragt wird - ein DENY hier liesse die Freie Truhe und jede
     * Ladenkiste gar nicht erst aufgehen.
     */
    static boolean blockDurch(boolean erlaubt, boolean behaelter) {
        return erlaubt || behaelter;
    }

    /** Ob Schaden an einem Spieler ausbleibt - jede Ursache ausser der Ausnahmeliste. */
    static boolean schadenFaellt(EntityDamageEvent.DamageCause ursache,
            Set<EntityDamageEvent.DamageCause> erlaubt) {
        return !erlaubt.contains(ursache);
    }

    /**
     * Ob ein Geschoss durchgeht - die reine Regel. Die Angel (Fang!) und jede Leihgabe:
     * Leihbogen, Leihpfeil, Feuerwerk mit der Leih-Elytra am Leib (der Schub im Ringflug).
     */
    static boolean geschossDurch(boolean angel, boolean leihgabeBeteiligt) {
        return angel || leihgabeBeteiligt;
    }

    private final Set<String> welten;
    private final Set<Material> erlaubt;
    private final Set<EntityDamageEvent.DamageCause> schadenErlaubt;
    private final Set<InventoryType> werkbaenke;
    private final Set<CreatureSpawnEvent.SpawnReason> wesenGesperrt;
    private final Set<io.papermc.paper.event.entity.EntityKnockbackEvent.Cause> rueckstoss;
    private final boolean wegwerfenGesperrt;
    private final Sprache sprache;
    /** Die Ortsregel-Kette [B3] - was sie ERLAUBT, sperrt der Frieden nicht. */
    private final Schutzwache.Ortsregel ortsregel;
    private final Map<UUID, Long> letzteMeldung = new HashMap<>();

    private Stadtfrieden(Set<String> welten, Set<Material> erlaubt,
            Set<EntityDamageEvent.DamageCause> schadenErlaubt, Set<InventoryType> werkbaenke,
            Set<CreatureSpawnEvent.SpawnReason> wesenGesperrt,
            Set<io.papermc.paper.event.entity.EntityKnockbackEvent.Cause> rueckstoss,
            boolean wegwerfenGesperrt, Sprache sprache, Schutzwache.Ortsregel ortsregel) {
        if (ortsregel == null) {
            throw new IllegalArgumentException("Ohne Ortsregel-Kette waere der Mieter im"
                    + " eigenen Haus gesperrt - KEINE_ORTSREGEL ist die leere Kette");
        }
        this.ortsregel = ortsregel;
        this.welten = Set.copyOf(welten);
        this.erlaubt = erlaubt;
        this.schadenErlaubt = schadenErlaubt;
        this.werkbaenke = werkbaenke;
        this.wesenGesperrt = wesenGesperrt;
        this.rueckstoss = rueckstoss;
        this.wegwerfenGesperrt = wegwerfenGesperrt;
        this.sprache = sprache;
    }

    /**
     * Baut die Wache aus den Werten, beklagt jedes unbekannte Wort und schreibt die
     * Spielregeln in jede Friedenswelt, die es schon gibt. Je Welt eine Berichtszeile.
     *
     * @param schluessel kurzer Weltname zu {@code freimarken:name}
     * @param welt kurzer Weltname zur geladenen Welt oder {@code null}
     */
    static Stadtfrieden baue(Werte werte, Function<String, String> schluessel,
            Function<String, World> welt, Sprache sprache, Logger protokoll,
            Schutzwache.Ortsregel ortsregel) {
        List<String> unbekannt = new ArrayList<>();
        Set<Material> erlaubt = EnumSet.noneOf(Material.class);
        for (String name : werte.erlaubt()) {
            NamespacedKey gruppenname = NamespacedKey.fromString(name);
            Tag<Material> gruppe = gruppenname == null ? null
                    : Bukkit.getTag(Tag.REGISTRY_BLOCKS, gruppenname, Material.class);
            if (gruppe != null) {
                erlaubt.addAll(gruppe.getValues());
                continue;
            }
            Material einzeln = Material.matchMaterial(name);
            if (einzeln != null && einzeln.isBlock()) {
                erlaubt.add(einzeln);
            } else {
                unbekannt.add("erlaubt:" + name);
            }
        }
        Stadtfrieden frieden = new Stadtfrieden(
                new java.util.HashSet<>(werte.welten().stream().map(schluessel).toList()),
                erlaubt,
                namen(EntityDamageEvent.DamageCause.class, werte.schadenErlaubt(), unbekannt),
                namen(InventoryType.class, werte.werkbaenke(), unbekannt),
                namen(CreatureSpawnEvent.SpawnReason.class, werte.wesenGesperrt(), unbekannt),
                namen(io.papermc.paper.event.entity.EntityKnockbackEvent.Cause.class,
                        werte.rueckstoss(), unbekannt),
                werte.wegwerfenGesperrt(), sprache, ortsregel);
        if (!unbekannt.isEmpty()) {
            protokoll.warning("[Stadtfrieden] Unbekannte Namen in frieden, sie wirken nicht: "
                    + unbekannt);
        }
        for (String name : werte.welten()) {
            World geladen = welt.apply(name);
            if (geladen == null) {
                protokoll.warning("[Stadtfrieden] Welt " + name + " ist nicht geladen -"
                        + " der Frieden greift, sobald sie da ist, die Spielregeln erst"
                        + " beim naechsten Start.");
                continue;
            }
            List<String> gesetzt = setzeSpielregeln(geladen, werte.spielregeln(), protokoll);
            protokoll.info("Stadtfrieden in " + name + ": kein Schaden (ausser "
                    + werte.schadenErlaubt() + "), kein Hunger, kein PvP; anklickbar nur "
                    + werte.erlaubt() + " (" + erlaubt.size() + " Bloecke), Werkbaenke zu "
                    + werte.werkbaenke() + ", Wegwerfen "
                    + (werte.wegwerfenGesperrt() ? "gesperrt" : "frei")
                    + "; Spielregeln " + gesetzt + ". Team mit " + Schutzwache.UEBERALL
                    + " darf anfassen.");
        }
        return frieden;
    }

    /** Schreibt die Spielregeln in eine Welt und gibt "name=wert" je gesetzter Regel. */
    private static List<String> setzeSpielregeln(World welt, Map<String, Object> regeln,
            Logger protokoll) {
        List<String> gesetzt = new ArrayList<>();
        for (Map.Entry<String, Object> eintrag : regeln.entrySet()) {
            NamespacedKey schluessel = NamespacedKey.fromString(
                    eintrag.getKey().toLowerCase(Locale.ROOT));
            GameRule<?> regel = schluessel == null ? null : Registry.GAME_RULE.get(schluessel);
            if (regel == null || !setze(welt, regel, eintrag.getValue())) {
                protokoll.warning("[Stadtfrieden] Spielregel " + eintrag.getKey() + "="
                        + eintrag.getValue() + " nicht gesetzt (unbekannt oder falscher"
                        + " Wert).");
                continue;
            }
            gesetzt.add(eintrag.getKey() + "=" + eintrag.getValue());
        }
        return gesetzt;
    }

    @SuppressWarnings("unchecked")
    private static boolean setze(World welt, GameRule<?> regel, Object wert) {
        if (regel.getType() == Boolean.class && wert instanceof Boolean ja) {
            return welt.setGameRule((GameRule<Boolean>) regel, ja);
        }
        if (regel.getType() == Integer.class && wert instanceof Number zahl) {
            return welt.setGameRule((GameRule<Integer>) regel, zahl.intValue());
        }
        return false;
    }

    // --- Die eine Regel ---------------------------------------------------------

    /** WO: Steht diese Welt unter dem Frieden? */
    boolean imFrieden(World welt) {
        return welt != null && welten.contains(welt.key().asString());
    }

    /** WER: Das Team mit dem Bau-ueberall-Recht fasst an - Schaden bleibt ihm verwehrt. */
    private static boolean darfAnfassen(Player spieler) {
        return spieler.hasPermission(Schutzwache.UEBERALL);
    }

    /** Ob dieser Spieler hier gesperrt ist - Ort und Person in einer Frage. */
    private boolean gesperrt(Player spieler, World welt) {
        return imFrieden(welt) && !darfAnfassen(spieler);
    }

    /**
     * Wie {@link #gesperrt(Player, World)}, aber an einem ORT mit einer {@link Tat}: Was
     * die Ortsregel-Kette dort ERLAUBT (der Mieter in seinem Haus, im Stand), sperrt der
     * Frieden nicht [B3]. Die Kette erst nach den billigen Fragen.
     */
    private boolean gesperrt(Player spieler, Location ort, Tat tat) {
        return gesperrt(spieler, ort.getWorld()) && !kettenErlaubnis(ortsregel, spieler, tat,
                ort);
    }

    /** Ob die Kette hier ausdruecklich ERLAUBT - die reine Frage, ohne Server pruefbar. */
    static boolean kettenErlaubnis(Schutzwache.Ortsregel kette, Player spieler, Tat tat,
            Location ort) {
        return kette.pruefe(spieler, tat, ort) == Schutzwache.Ortsregel.Urteil.ERLAUBT;
    }

    private void melde(Player spieler) {
        long jetzt = System.nanoTime();
        Long zuletzt = letzteMeldung.get(spieler.getUniqueId());
        if (zuletzt != null && (jetzt - zuletzt) / 1_000_000L < MELDEPAUSE_MS) {
            return;
        }
        letzteMeldung.put(spieler.getUniqueId(), jetzt);
        spieler.sendActionBar(sprache.eineZeile(WacheSatz.FRIEDEN_GESPERRT,
                Einsatz.keine()));
    }

    /** Der Spieler hinter einem Schlag - direkt oder als Schuetze. */
    private static Player urheber(Entity schlaeger) {
        if (schlaeger instanceof Player spieler) {
            return spieler;
        }
        if (schlaeger instanceof Projectile geschoss
                && geschoss.getShooter() instanceof Player schuetze) {
            return schuetze;
        }
        return null;
    }

    // --- Schaden, Hunger, Rueckstoss: fuer ALLE, auch das Team ---------------------

    /**
     * Kein Schaden an Spielern - jede Ursache ausser {@code schaden-erlaubt}. Faengt auch
     * {@link EntityDamageByEntityEvent} (gleiche Handlerliste): PvP, Pfeil, Dreizack.
     * Die Leere setzt an den Weltspawn, sonst fiele der Spieler endlos.
     *
     * <p>LOW wie beim Wesenschaden (31eu). Rennleitung und Leihgaben (auch LOW, frueher
     * angemeldet) sehen den Schaden noch - sie brechen selbst nur ab; Aufwaermzeit
     * (NORMAL) sieht ihn nicht mehr, gewollt.
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimSchaden(EntityDamageEvent ereignis) {
        if (!(ereignis.getEntity() instanceof Player spieler)
                || !imFrieden(spieler.getWorld())
                || !schadenFaellt(ereignis.getCause(), schadenErlaubt)) {
            return;
        }
        ereignis.setCancelled(true);
        if (ereignis.getCause() == EntityDamageEvent.DamageCause.VOID) {
            spieler.setFallDistance(0f);
            spieler.teleport(spieler.getWorld().getSpawnLocation());
        }
    }

    /** Kein Hunger - Essen (ein steigender Wert) bleibt. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimHunger(FoodLevelChangeEvent ereignis) {
        if (ereignis.getEntity() instanceof Player spieler && imFrieden(spieler.getWorld())
                && ereignis.getFoodLevel() < spieler.getFoodLevel()) {
            ereignis.setCancelled(true);
        }
    }

    /** Kein Schubsen vom Turm - Schlag, Geschoss, Windladung. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimStoss(io.papermc.paper.event.entity.EntityKnockbackEvent ereignis) {
        if (ereignis.getEntity() instanceof Player spieler && imFrieden(spieler.getWorld())
                && rueckstoss.contains(ereignis.getCause())) {
            ereignis.setCancelled(true);
        }
    }

    // --- Schaden an Wesen, Rahmen, Fahrzeugen: BAUEN, das Team darf ---------------

    /**
     * Ein Spieler schlaegt kein Wesen, keinen Rahmen, keinen Ruestungsstaender - auch das
     * Team nicht: Schaden ist kein Anfassen. Auch kein Leihpfeil [06.12.2026] - sonst
     * traefe der Leihbogen die Haustiere anderer; die Strafzeit fuer einen Treffer auf
     * ein Wesen haengt am ProjectileHitEvent und bleibt.
     *
     * <p>LOW und nicht LOWEST: Die Feuerwerkwache bricht den Schaden des Kosmetik-
     * feuerwerks auf LOWEST ab, und danach soll keine Wache ihn noch sehen (31eu).
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void beimWesenSchaden(EntityDamageByEntityEvent ereignis) {
        if (ereignis.getEntity() instanceof Player) {
            return;
        }
        Player taeter = urheber(ereignis.getDamager());
        if (taeter == null || !imFrieden(ereignis.getEntity().getWorld())) {
            return;
        }
        ereignis.setCancelled(true);
    }

    /** Fahrzeug und Bild abraeumen ist BAUEN - das Team darf, wie beim Abbauen. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimFahrzeugSchaden(VehicleDamageEvent ereignis) {
        Player taeter = urheber(ereignis.getAttacker());
        if (taeter != null && gesperrt(taeter, ereignis.getVehicle().getLocation(),
                Tat.BAUEN)) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimBildAbnehmen(HangingBreakByEntityEvent ereignis) {
        Player taeter = urheber(ereignis.getRemover());
        if (taeter != null && gesperrt(taeter, ereignis.getEntity().getLocation(),
                Tat.BAUEN)) {
            ereignis.setCancelled(true);
        }
    }

    // --- Anfassen: nur erlaubt, das Team darf -------------------------------------

    /**
     * Bloecke: nur {@code erlaubt} und Behaelter. HIGHEST und ignoreCancelled, siehe
     * Klassenkopf - Shopklick, Fundwache und Rennleitung sind dann schon durch.
     *
     * <p>Nur der BLOCK wird abgesagt, nicht die Hand: Essen, Angeln und der Leihbogen gehen
     * weiter, auch wenn der Blick auf einen Block faellt. Druckplatten (PHYSICAL) still,
     * Schilder still (ein misslungener Handel hat seine Zeile schon geschrieben).
     */
    @SuppressWarnings("deprecation") // isInteractable: Vanillas eigene Liste, nur fuer die Meldung
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void beimKlicken(PlayerInteractEvent ereignis) {
        Block block = ereignis.getClickedBlock();
        if (block == null || ereignis.useInteractedBlock() == Event.Result.DENY
                || !gesperrt(ereignis.getPlayer(), block.getWorld())) {
            return;
        }
        // Ohne benannte Tat (Werkbank, Gegenstand in der Hand) fragt der Frieden nach
        // BAUEN - die sichere Richtung: Eine Besichtigung oeffnet keine Werkstatt.
        Tat tat = Schutzwache.tatAn(block);
        if (kettenErlaubnis(ortsregel, ereignis.getPlayer(), tat == null ? Tat.BAUEN : tat,
                block.getLocation())) {
            return;
        }
        if (blockDurch(erlaubt.contains(block.getType()),
                block.getState(false) instanceof Container)) {
            return;
        }
        ereignis.setUseInteractedBlock(Event.Result.DENY);
        if (ereignis.getAction() == Action.RIGHT_CLICK_BLOCK
                && ereignis.getHand() == EquipmentSlot.HAND
                && !Tag.ALL_SIGNS.isTagged(block.getType())
                && (Schutzwache.tatAn(block) != null || block.getType().isInteractable())) {
            melde(ereignis.getPlayer());
        }
    }

    /**
     * Werkbank-Oberflaechen ({@code werkbaenke}) - der zweite Riegel hinter dem Blockklick.
     * Nur an einem Block ({@code getLocation} gesetzt): Menues, die das Plugin selbst
     * oeffnet, haben keinen Ort und bleiben offen.
     */
    @EventHandler(ignoreCancelled = true)
    public void beimOeffnen(InventoryOpenEvent ereignis) {
        if (ereignis.getPlayer() instanceof Player spieler
                && ereignis.getInventory().getLocation() != null
                && werkbaenke.contains(ereignis.getInventory().getType())
                && gesperrt(spieler, ereignis.getInventory().getLocation(), Tat.BAUEN)) {
            ereignis.setCancelled(true);
            melde(spieler);
        }
    }

    /** Wesen anklicken - auch Spieler, Tiere, Rahmen. Faengt PlayerInteractAtEntityEvent. */
    @EventHandler(ignoreCancelled = true)
    public void beimWesenKlick(PlayerInteractEntityEvent ereignis) {
        if (gesperrt(ereignis.getPlayer(), ereignis.getRightClicked().getLocation(),
                Tat.BAUEN)) {
            ereignis.setCancelled(true);
            if (ereignis.getHand() == EquipmentSlot.HAND) {
                melde(ereignis.getPlayer());
            }
        }
    }

    /** Eigene Handlerliste - darum ein eigener Zugang. */
    @EventHandler(ignoreCancelled = true)
    public void beimStaender(PlayerArmorStandManipulateEvent ereignis) {
        if (gesperrt(ereignis.getPlayer(), ereignis.getRightClicked().getLocation(),
                Tat.BAUEN)) {
            ereignis.setCancelled(true);
            melde(ereignis.getPlayer());
        }
    }

    /**
     * Werfen ohne Verbrauch (Perle, Schneeball, Ei, Windladung, Trank, Feuerwerk). Der
     * Paper-Weg zuerst, damit der Gegenstand bleibt; {@link #beimAbschuss} faengt den Rest.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimWerfen(com.destroystokyo.paper.event.player.PlayerLaunchProjectileEvent
                                   ereignis) {
        Player spieler = ereignis.getPlayer();
        if (gesperrt(spieler, spieler.getWorld())
                && !geschossDurch(ereignis.getProjectile() instanceof FishHook,
                        Leihgaben.istLeihgabe(ereignis.getItemStack()))) {
            ereignis.setShouldConsume(false);
            ereignis.setCancelled(true);
            melde(spieler);
        }
    }

    /** Jeder Abschuss eines Spielers - Bogen, Armbrust, Dreizack, was der Paper-Weg nicht sieht. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimAbschuss(ProjectileLaunchEvent ereignis) {
        Projectile geschoss = ereignis.getEntity();
        if (geschoss.getShooter() instanceof Player spieler
                && gesperrt(spieler, geschoss.getWorld())
                && !geschossDurch(geschoss instanceof FishHook,
                        Leihgaben.istLeihgabe(geschoss))) {
            ereignis.setCancelled(true);
            melde(spieler);
        }
    }

    /** Boote, Loren, Ruestungsstaender setzen. Die Regattaboote setzt das Plugin selbst. */
    @EventHandler(ignoreCancelled = true)
    public void beimPlatzieren(EntityPlaceEvent ereignis) {
        Player spieler = ereignis.getPlayer();
        if (spieler != null && gesperrt(spieler, ereignis.getEntity().getLocation(),
                Tat.BAUEN)) {
            ereignis.setCancelled(true);
            melde(spieler);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void beimWegwerfen(PlayerDropItemEvent ereignis) {
        Player spieler = ereignis.getPlayer();
        if (wegwerfenGesperrt && gesperrt(spieler, spieler.getWorld())) {
            ereignis.setCancelled(true);
            melde(spieler);
        }
    }

    /**
     * Die Angel zieht kein Wesen heran - einen Spieler auch fuer das Team nicht. Der Fang
     * (CAUGHT_FISH) bleibt unberuehrt, ebenso das Aufheben.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void beimAngeln(PlayerFishEvent ereignis) {
        if (ereignis.getState() != PlayerFishEvent.State.CAUGHT_ENTITY
                || !imFrieden(ereignis.getPlayer().getWorld())) {
            return;
        }
        if (ereignis.getCaught() instanceof Player
                || !darfAnfassen(ereignis.getPlayer())) {
            ereignis.setCancelled(true);
        }
    }

    /** Kein Wesen aus Spawn-Ei oder geworfenem Ei ({@code wesen-gesperrt}). */
    @EventHandler(ignoreCancelled = true)
    public void beimEntstehen(CreatureSpawnEvent ereignis) {
        if (wesenGesperrt.contains(ereignis.getSpawnReason())
                && imFrieden(ereignis.getEntity().getWorld())) {
            ereignis.setCancelled(true);
        }
    }

    @EventHandler
    public void beimVerlassen(PlayerQuitEvent ereignis) {
        letzteMeldung.remove(ereignis.getPlayer().getUniqueId());
    }
}
