package de.freimarken.paper;

import de.freimarken.kern.Angelwerte;
import de.freimarken.kern.Faehigkeitsart;
import de.freimarken.kern.Faehigkeitswerte;
import de.freimarken.kern.Fangregel;
import de.freimarken.kern.Kettensuche;
import de.freimarken.kern.Lockregel;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiPredicate;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.FishHook;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.MenuType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.inventory.view.builder.LocationInventoryViewBuilder;
import org.bukkit.scheduler.BukkitTask;

/**
 * Sechs Wirkungen der Stufen 2 und 3 [08.12.2026, E2, J4]: Grubenlicht (Bergmann), Kraftschlag
 * (Holzfaeller), Tiefseefang (Fischer), Messband (Baumeister), Lockruf (Jaeger) und
 * Feldwerkbank (Baumeister). Entschieden wird nichts hier, nur gewirkt - der Riegel ist
 * {@link Faehigkeiten#aktiviere}.
 *
 * <p><b>Nie einen Trank nehmen.</b> Grubenlicht und Kraftschlag setzen Wirkungen nur in
 * KURZEN Dauern nach; das Ende stoppt den Takt, der Rest laeuft von selbst aus. Ein eigener
 * Trank oder ein Leuchtfeuer des Spielers bleibt unberuehrt (Minecraft ersetzt beim Hinzufuegen
 * nur eine schwaechere oder kuerzere Wirkung).
 */
final class Faehigkeitswirkung implements Listener {

    /**
     * Grubenlicht: alle 3 Sekunden nachsetzen - Nachtsicht hat dann vor jedem Nachsetzen
     * noch 12 s, deutlich ueber der Flackergrenze von 10 s (auch mit Paketlaufzeit).
     */
    static final long TAKT = 60L;
    /** Nachtsicht 15 s - immer mehr als 10 s Rest, sonst flackert der Bildschirm. */
    static final int NACHTSICHT_TICKS = 300;
    /** Eile 8 s - laenger als der Takt, also ohne Luecke. */
    static final int EILE_TICKS = 160;
    /** Kraftschlag: Eile fuer 2 Sekunden je angeschlagenem Holz. */
    static final int KRAFTSCHLAG_TICKS = 40;
    /** Hoechstens so viele Punkte je Messband-Kasten und Zeichnung. */
    static final int KASTEN_PUNKTE = 400;

    /** Eine Wirkung im Takt - Name der Wirkung, Stufe (0 = I), Dauer in Ticks. */
    record Effekt(String art, int stufe, int ticks) {
    }

    private record Messung(Kettensuche.Ort a, Kettensuche.Ort b, UUID welt, BukkitTask kasten) {
    }

    /** Ein laufender Lockruf: der Takt und die Tiere, die noch laufen. */
    private record Ruf(BukkitTask takt, List<Mob> tiere) {
    }

    /**
     * Die Naht zu {@code MenuType} [J4b, Feldwerkbank]: Die Oberflaeche ohne Block bauen.
     * MenuType geht an die Registry und wirft ohne Server - darum hier herein.
     */
    interface Oberflaeche {
        /** Die gebaute (noch nicht geoeffnete) Ansicht - oder {@code null} fuer eine fremde Art. */
        InventoryView baue(Player wer, String art, Component titel);
    }

    /** Der Ort des Wahlmenues im Halter - daran erkennt der Ende-Haken es wieder. */
    static final String WAHLMENUE = "feldwerkbank";

    private final Plugin plugin;
    /** Ob er an diesem Ort BAUEN duerfte - dieselbe Frage wie die Schutzwache. */
    private final BiPredicate<Player, Location> darf;
    private volatile Faehigkeiten faehigkeiten;
    private final Map<UUID, BukkitTask> grubenlicht = new ConcurrentHashMap<>();
    private final Map<UUID, Messung> messungen = new ConcurrentHashMap<>();
    /** Lockruf: was {@link #vorab} ausgewaehlt hat, bis {@link #starte} es nimmt. */
    private final Map<UUID, List<Mob>> vorgemerkt = new ConcurrentHashMap<>();
    private final Map<UUID, Ruf> rufe = new ConcurrentHashMap<>();
    /** Feldwerkbank: die offene Ansicht je Spieler - der Ende-Haken schliesst sie. */
    private final Map<UUID, InventoryView> offen = new ConcurrentHashMap<>();
    private volatile Menuehand menuehand;
    private volatile Sprache sprache;
    private Oberflaeche oberflaeche = Faehigkeitswirkung::ueberBukkit;

    Faehigkeitswirkung(Plugin plugin, BiPredicate<Player, Location> darf) {
        this.plugin = plugin;
        this.darf = darf;
    }

    void setzeFaehigkeiten(Faehigkeiten f) {
        this.faehigkeiten = f;
    }

    /** Die Hand fuer das Wahlmenue der Feldwerkbank und die Sprache - einmal beim Start. */
    void setzeMenue(Menuehand hand, Sprache s) {
        this.menuehand = hand;
        this.sprache = s;
    }

    /** Fuer Proben: eine Oberflaeche ohne Server. */
    void setzeOberflaeche(Oberflaeche o) {
        this.oberflaeche = o;
    }

    /** Die Wirkung beginnt (aus {@link Faehigkeitshand#starte}). */
    void starte(Player wer, Faehigkeitsart art, Faehigkeitswerte.Einstellung e) {
        UUID id = wer.getUniqueId();
        if (art == Faehigkeitsart.GRUBENLICHT) {
            List<Effekt> plan = grubenlichtPlan(e.zahl("nachtsicht"), e.zahl("eile"));
            BukkitTask alt = grubenlicht.put(id, plugin.getServer().getScheduler()
                    .runTaskTimer(plugin, () -> {
                        // Das Ende folgt der UHR wie bei den anderen Arten [Gutachten J4b]:
                        // Der Ablauf nach Ticks kommt bei wenig TPS zu spaet.
                        if (!taktLaeuft(wer.isOnline(), faehigkeiten, id)) {
                            beende(wer, Faehigkeitsart.GRUBENLICHT);
                            return;
                        }
                        plan.forEach(x -> setze(wer, x));
                    }, 0L, TAKT));
            if (alt != null) {
                alt.cancel();
            }
        } else if (art == Faehigkeitsart.MESSBAND) {
            raeume(id);
        } else if (art == Faehigkeitsart.LOCKRUF) {
            rufe(wer, e);
        } else if (art == Faehigkeitsart.FELDWERKBANK) {
            Menuehand h = menuehand;
            if (h != null) {
                h.oeffne(wer, wahltafel(e.liste()), id, WAHLMENUE, "");
            }
        }
    }

    /**
     * Ob der Grubenlicht-Takt weiter nachsetzt - pruefbar: nur, solange er da ist UND die
     * Art nach der Uhr noch wirkt. Ohne Faehigkeiten (Probe, Abschalten) endet er.
     */
    static boolean taktLaeuft(boolean online, Faehigkeiten f, UUID id) {
        return online && f != null && f.wirkt(id, Faehigkeitsart.GRUBENLICHT);
    }

    /** Der Ende-Haken: Takt, Kasten, Ruf stoppen, Ansicht schliessen - nie eine Wirkung entfernen. */
    void beende(Player wer, Faehigkeitsart art) {
        UUID id = wer.getUniqueId();
        if (art == Faehigkeitsart.GRUBENLICHT) {
            BukkitTask t = grubenlicht.remove(id);
            if (t != null) {
                t.cancel();
            }
        } else if (art == Faehigkeitsart.MESSBAND) {
            raeume(id);
        } else if (art == Faehigkeitsart.LOCKRUF) {
            vorgemerkt.remove(id);
            stoppeRuf(id);
        } else if (art == Faehigkeitsart.FELDWERKBANK) {
            // Die Oberflaeche hat keinen Ort, also haelt sie kein Abstand und kein Frieden
            // (Stadtfrieden laesst ortlose Ansichten offen) - nur dieser Haken. Ebenso ein
            // noch offenes Wahlmenue.
            InventoryView v = offen.remove(id);
            boolean wahl = Menuehalter.von(wer.getOpenInventory().getTopInventory())
                    .map(h -> WAHLMENUE.equals(h.ort())).orElse(false);
            if (v != null || wahl) {
                wer.closeInventory();
            }
        }
    }

    /**
     * Lockruf, die Frage VOR dem Start [J4b]: Er muss auf Grund stehen, auf dem er bauen
     * darf (sonst lockt er Tiere zum Nachbarn), auf ein Tier der Liste schauen, und es muss
     * eins kommen duerfen. Je Tier dieselbe Frage wie beim Anleinen: bauen an SEINEM Ort.
     *
     * @return der Satz der Absage - oder {@code null}, dann ist die Auswahl vorgemerkt
     */
    BerufSatz vorab(Player wer, Faehigkeitswerte.Einstellung e) {
        UUID id = wer.getUniqueId();
        vorgemerkt.remove(id);
        if (!darf.test(wer, wer.getLocation())) {
            return BerufSatz.FAEHIGKEIT_LOCKRUF_ORT;
        }
        Entity ziel = wer.getTargetEntity(e.zahl("reichweite"));
        if (!(ziel instanceof Mob) || !e.liste().contains(name(ziel.getType()))) {
            return BerufSatz.FAEHIGKEIT_LOCKRUF_ZIEL;
        }
        int r = e.zahl("radius");
        Location hier = wer.getLocation();
        List<Lockregel.Tier<Mob>> tiere = new ArrayList<>();
        for (Entity x : wer.getNearbyEntities(r, r, r)) {
            if (x instanceof Mob m) {
                tiere.add(new Lockregel.Tier<>(m, name(m.getType()),
                        Verdienstwache.istHaustier(m), m.isInsideVehicle(),
                        Leihgaben.istLeihgabe(m), Ortsfiguren.istFigur(m),
                        m.getLocation().distanceSquared(hier)));
            }
        }
        List<Mob> gerufen = Lockregel.auswahl(tiere, name(ziel.getType()), e.liste(),
                e.zahl("hoechstens"), t -> darf.test(wer, t.wesen().getLocation()));
        if (gerufen.isEmpty()) {
            return BerufSatz.FAEHIGKEIT_LOCKRUF_KEINE;
        }
        vorgemerkt.put(id, gerufen);
        return null;
    }

    /**
     * Lockruf: Je Sekunde laufen die Tiere per Pfadsuche zu ihm - NIE versetzt, Zaeune und
     * Tore halten. Steht er auf fremdem Grund, bleiben sie stehen; wird eins zum Haustier
     * oder steigt es ein, ebenso. Angekommen (3 Bloecke) bleibt es stehen.
     */
    private void rufe(Player wer, Faehigkeitswerte.Einstellung e) {
        UUID id = wer.getUniqueId();
        List<Mob> tiere = vorgemerkt.remove(id);
        stoppeRuf(id);
        if (tiere == null) {
            return;
        }
        List<Mob> laufend = new ArrayList<>(tiere);
        double tempo = Lockregel.tempo(e.zahl("tempo-prozent"));
        BukkitTask takt = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!wer.isOnline()) {
                return;
            }
            Location hier = wer.getLocation();
            boolean ortGut = darf.test(wer, hier);
            laufend.removeIf(m -> {
                if (!m.isValid() || !m.getWorld().equals(hier.getWorld())) {
                    return true;
                }
                if (m.getLocation().distanceSquared(hier) <= Lockregel.ANGEKOMMEN) {
                    m.getPathfinder().stopPathfinding();
                    return true;
                }
                if (!ortGut || Verdienstwache.istHaustier(m) || m.isInsideVehicle()) {
                    m.getPathfinder().stopPathfinding();
                } else {
                    m.getPathfinder().moveTo(wer, tempo);
                }
                return false;
            });
        }, 0L, 20L);
        rufe.put(id, new Ruf(takt, laufend));
    }

    private void stoppeRuf(UUID id) {
        Ruf r = rufe.remove(id);
        if (r == null) {
            return;
        }
        r.takt().cancel();
        for (Mob m : r.tiere()) {
            if (m.isValid()) {
                m.getPathfinder().stopPathfinding();
            }
        }
    }

    /** Die Knoepfe der Feldwerkbank in fester Reihenfolge - nur die Arten der Liste. Pruefbar. */
    static Menuetafel wahltafel(List<String> arten) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        int fach = 2;
        for (String a : Faehigkeitsart.WERKBANKARTEN) {
            if (arten.contains(a)) {
                e.add(new Menuetafel.Eintrag(fach, knopf(a),
                        BerufSatz.FAEHIGKEIT_FELDWERKBANK_ERKLAERUNG, gegenstand(a),
                        "beruf faehigkeit " + Faehigkeitsart.FELDWERKBANK.schluessel() + " "
                                + a));
            }
            fach += 2;
        }
        return new Menuetafel(BerufSatz.FAEHIGKEIT_FELDWERKBANK_TITEL, 1, e);
    }

    /** Der Satz zu einer Oberflaeche. */
    static BerufSatz knopf(String art) {
        return switch (art) {
            case "steinsaege" -> BerufSatz.FAEHIGKEIT_FELDWERKBANK_STEINSAEGE;
            case "webstuhl" -> BerufSatz.FAEHIGKEIT_FELDWERKBANK_WEBSTUHL;
            default -> BerufSatz.FAEHIGKEIT_FELDWERKBANK_WERKBANK;
        };
    }

    /** Der Gegenstand zu einer Oberflaeche. */
    static String gegenstand(String art) {
        return switch (art) {
            case "steinsaege" -> "stonecutter";
            case "webstuhl" -> "loom";
            default -> "crafting_table";
        };
    }

    /**
     * Feldwerkbank, die Wahl [J4b]: Nur waehrend der Wirkung und nur eine Art der Liste.
     * Die Ansicht wird gemerkt - Weltwechsel, Abmelden, Tod und Ablauf schliessen sie.
     * Die Werkbank-Reparatursperre der Werkstatt haengt am Bastel-Ereignis OHNE Ortsfrage
     * und gilt darum auch hier.
     */
    void waehle(Player wer, String art) {
        Faehigkeiten f = faehigkeiten;
        if (f == null || !f.wirkt(wer.getUniqueId(), Faehigkeitsart.FELDWERKBANK)
                || !f.faehigkeiten().einstellung(Faehigkeitsart.FELDWERKBANK).liste()
                        .contains(art)) {
            return;
        }
        Sprache s = sprache;
        Component titel = s == null ? Component.empty() : s.eineZeile(knopf(art),
                Einsatz.keine());
        InventoryView v = oberflaeche.baue(wer, art, titel);
        if (v == null) {
            return;
        }
        wer.openInventory(v);
        offen.put(wer.getUniqueId(), v);
    }

    /** Die Feldwerkbank-Ansicht ist zu (von ihm oder durch eine andere) - vergessen. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimSchliessen(InventoryCloseEvent ereignis) {
        UUID id = ereignis.getPlayer().getUniqueId();
        InventoryView v = offen.get(id);
        if (v != null && (ereignis.getView() == v
                || ereignis.getView().getTopInventory().equals(v.getTopInventory()))) {
            offen.remove(id, v);
        }
    }

    /** Die echte Oberflaeche ueber MenuType - ohne Ort, ohne Reichweitenpruefung. */
    static InventoryView ueberBukkit(Player wer, String art, Component titel) {
        return switch (art) {
            case "werkbank" -> baue(MenuType.CRAFTING.builder(), wer, titel);
            case "steinsaege" -> baue(MenuType.STONECUTTER.builder(), wer, titel);
            case "webstuhl" -> baue(MenuType.LOOM.builder(), wer, titel);
            default -> null;
        };
    }

    private static InventoryView baue(LocationInventoryViewBuilder<? extends InventoryView> b,
                                      Player wer, Component titel) {
        return b.checkReachable(false).title(titel).build(wer);
    }

    private void raeume(UUID id) {
        Messung m = messungen.remove(id);
        if (m != null && m.kasten() != null) {
            m.kasten().cancel();
        }
    }

    /**
     * Was Grubenlicht je Takt setzt - pruefbar. Stufe 0 heisst aus. Nachtsicht 15 s, Eile
     * 8 s: beide laenger als der Takt, also ohne Luecke, und nach dem Ende hoechstens 15 s Rest.
     */
    static List<Effekt> grubenlichtPlan(int nachtsicht, int eile) {
        List<Effekt> plan = new ArrayList<>();
        if (nachtsicht > 0) {
            plan.add(new Effekt("night_vision", nachtsicht - 1, NACHTSICHT_TICKS));
        }
        if (eile > 0) {
            plan.add(new Effekt("haste", eile - 1, EILE_TICKS));
        }
        return List.copyOf(plan);
    }

    private static void setze(Player wer, Effekt x) {
        PotionEffectType typ = x.art().equals("night_vision") ? PotionEffectType.NIGHT_VISION
                : PotionEffectType.HASTE;
        // Ohne force: Eine staerkere oder laengere Wirkung des Spielers bleibt.
        wer.addPotionEffect(new PotionEffect(typ, x.ticks(), x.stufe(), true, false, true));
    }

    /**
     * Kraftschlag trifft - pruefbar: Er haelt das Werkzeug seines Berufs (die Axt) und der
     * Block passt auf ein Muster der Holzliste.
     */
    static boolean kraftschlagTrifft(Faehigkeitswerte w, String beruf, String hand,
                                     List<String> holz, String block) {
        return beruf != null && w.passtWerkzeug(beruf, hand)
                && Faehigkeitswerte.passtMuster(holz, block);
    }

    /**
     * Kraftschlag [J4b]: Er schlaegt mit der Axt einen Holzblock an - Eile fuer 2 Sekunden.
     * MONITOR mit ignoreCancelled: ein verbotenes Anschlagen zaehlt nicht; dazu die
     * Bauwache am Block (auf fremdem Grund kein Tempo). Ketten-Bloecke werden nicht
     * angeschlagen - Kraftschlag wirkt nur auf den Schlag von Hand.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimAnschlagen(BlockDamageEvent ereignis) {
        Faehigkeiten f = faehigkeiten;
        Player wer = ereignis.getPlayer();
        if (f == null || !f.wirkt(wer.getUniqueId(), Faehigkeitsart.KRAFTSCHLAG)) {
            return;
        }
        Faehigkeitswerte w = f.faehigkeiten();
        Faehigkeitswerte.Einstellung e = w.einstellung(Faehigkeitsart.KRAFTSCHLAG);
        Block b = ereignis.getBlock();
        String beruf = w.stelle(Faehigkeitsart.KRAFTSCHLAG).map(Faehigkeitswerte.Stelle::beruf)
                .orElse(null);
        if (!kraftschlagTrifft(w, beruf, name(ereignis.getItemInHand().getType()), e.liste(),
                name(b.getType())) || !darf.test(wer, b.getLocation())) {
            return;
        }
        setze(wer, new Effekt("haste", e.zahl("eile") - 1, KRAFTSCHLAG_TICKS));
    }

    /** Die eigene Schatztabelle als Angeltabelle - EINE Rechnung mit Hafenwerder. */
    static Angelwerte schatztafel(Faehigkeitswerte.Einstellung e) {
        return new Angelwerte(true, e.zahl("chance-prozent"), e.tabelle());
    }

    /** Der Schatz zu zwei Wuerfen - oder leer (es bleibt der Fang). Pruefbar. */
    static Optional<String> schatz(Faehigkeitswerte.Einstellung e, int prozentWurf,
                                   long gewichtsWurf) {
        return Fangregel.fang(schatztafel(e), prozentWurf, gewichtsWurf);
    }

    /**
     * Tiefseefang [J4b]: Ein Fang aus offenem Wasser wird mit {@code chance-prozent} gegen
     * einen Schatz der EIGENEN Tabelle getauscht - ein nacktes Stueck, nie verzaubert.
     *
     * <p><b>NORMAL ist tragend</b>: danach tauscht die Angelwache (HIGH) in Hafenwerder mit
     * ihrer Tabelle, danach nimmt die Werkstatt (HIGHEST) Mending, und erst die
     * Verdienstwache (MONITOR) zahlt - nach dem Material, das am Ende am Haken haengt, und
     * mit der Stundenmenge fuers Fischen. Im Angelwettbewerb ruht die Art fuer Teilnehmer.
     */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void beimFang(PlayerFishEvent ereignis) {
        if (ereignis.getState() != PlayerFishEvent.State.CAUGHT_FISH) {
            return;
        }
        Faehigkeiten f = faehigkeiten;
        Player wer = ereignis.getPlayer();
        UUID id = wer.getUniqueId();
        if (f == null || !f.wirkt(id, Faehigkeitsart.TIEFSEEFANG)) {
            return;
        }
        if (f.ruhtImWettbewerb(id, Faehigkeitsart.TIEFSEEFANG)) {
            f.beende(wer, Faehigkeitsart.TIEFSEEFANG, Faehigkeiten.Endgrund.ABBRUCH);
            f.sageWettbewerb(wer, Faehigkeitsart.TIEFSEEFANG);
            return;
        }
        FishHook haken = ereignis.getHook();
        if (!haken.isInOpenWater() || !(ereignis.getCaught() instanceof Item gegenstand)
                || !darf.test(wer, haken.getLocation())) {
            return;
        }
        Angelwerte tafel = schatztafel(f.faehigkeiten().einstellung(Faehigkeitsart.TIEFSEEFANG));
        if (!tafel.greift()) {
            return;
        }
        ThreadLocalRandom wuerfel = ThreadLocalRandom.current();
        Optional<String> s = Fangregel.fang(tafel, wuerfel.nextInt(100),
                wuerfel.nextLong(tafel.gewichtsumme()));
        Material m = s.map(x -> Material.getMaterial(x.toUpperCase(Locale.ROOT))).orElse(null);
        if (m == null || !m.isItem()) {
            return;
        }
        gegenstand.setItemStack(new ItemStack(m, 1));
    }

    /** Die Masse eines Kastens von A bis B (beide Ecken eingeschlossen): x, y, z, Rauminhalt. */
    static long[] masse(Kettensuche.Ort a, Kettensuche.Ort b) {
        long x = Math.abs((long) a.x() - b.x()) + 1L;
        long y = Math.abs((long) a.y() - b.y()) + 1L;
        long z = Math.abs((long) a.z() - b.z()) + 1L;
        return new long[] {x, y, z, x * y * z};
    }

    /**
     * Die Punkte auf den zwoelf Kanten des Kastens (Blockgrenzen) - hoechstens
     * {@code hoechstens}, die Schrittweite waechst mit der Kantenlaenge. Pruefbar.
     */
    static List<double[]> kastenpunkte(Kettensuche.Ort a, Kettensuche.Ort b, int hoechstens) {
        double x0 = Math.min(a.x(), b.x());
        double y0 = Math.min(a.y(), b.y());
        double z0 = Math.min(a.z(), b.z());
        double x1 = Math.max(a.x(), b.x()) + 1.0;
        double y1 = Math.max(a.y(), b.y()) + 1.0;
        double z1 = Math.max(a.z(), b.z()) + 1.0;
        double summe = 4.0 * ((x1 - x0) + (y1 - y0) + (z1 - z0));
        double schritt = Math.max(1.0, summe / Math.max(1, hoechstens - 24));
        List<double[]> p = new ArrayList<>();
        double[][] ecken = {{x0, y0, z0}, {x1, y0, z0}, {x0, y1, z0}, {x1, y1, z0},
            {x0, y0, z1}, {x1, y0, z1}, {x0, y1, z1}, {x1, y1, z1}};
        int[][] kanten = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7},
            {0, 4}, {1, 5}, {2, 6}, {3, 7}};
        for (int[] k : kanten) {
            double[] von = ecken[k[0]];
            double[] bis = ecken[k[1]];
            double laenge = Math.abs(bis[0] - von[0]) + Math.abs(bis[1] - von[1])
                    + Math.abs(bis[2] - von[2]);
            int n = (int) Math.floor(laenge / schritt);
            for (int i = 0; i <= n; i++) {
                double t = n == 0 ? 0.0 : (double) i / n;
                p.add(new double[] {von[0] + (bis[0] - von[0]) * t,
                    von[1] + (bis[1] - von[1]) * t, von[2] + (bis[2] - von[2]) * t});
            }
        }
        return p.size() <= hoechstens ? p : p.subList(0, hoechstens);
    }

    /**
     * Messband [J4]: Waehrend der Wirkung setzt Schleichen + Linksklick auf einen Block mit
     * leerer Hand Punkt A, Rechtsklick Punkt B. Sind beide da: Masse im Chat und ein Kasten
     * nur fuer ihn. LOWEST und abgebrochen: Der Klick misst, er baut nicht ab und oeffnet
     * nichts. Liest nur - darum keine Bauwache; Altfurt sperrt der Riegel der Aktivierung.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimMessen(PlayerInteractEvent ereignis) {
        Action a = ereignis.getAction();
        boolean links = a == Action.LEFT_CLICK_BLOCK;
        if ((!links && a != Action.RIGHT_CLICK_BLOCK) || ereignis.getHand() != EquipmentSlot.HAND
                || ereignis.getClickedBlock() == null) {
            return;
        }
        Player wer = ereignis.getPlayer();
        Faehigkeiten f = faehigkeiten;
        if (!wer.isSneaking() || f == null
                || !f.wirkt(wer.getUniqueId(), Faehigkeitsart.MESSBAND)) {
            return;
        }
        Faehigkeitswerte w = f.faehigkeiten();
        String beruf = w.stelle(Faehigkeitsart.MESSBAND).map(Faehigkeitswerte.Stelle::beruf)
                .orElse(null);
        if (beruf == null || !w.passtWerkzeug(beruf,
                name(wer.getInventory().getItemInMainHand().getType()))) {
            return;
        }
        ereignis.setCancelled(true);
        Block b = ereignis.getClickedBlock();
        World welt = b.getWorld();
        Kettensuche.Ort o = new Kettensuche.Ort(b.getX(), b.getY(), b.getZ());
        UUID id = wer.getUniqueId();
        Messung alt = messungen.get(id);
        boolean gleicheWelt = alt != null && alt.welt().equals(welt.getUID());
        Kettensuche.Ort pa = links ? o : (gleicheWelt ? alt.a() : null);
        Kettensuche.Ort pb = links ? (gleicheWelt ? alt.b() : null) : o;
        raeume(id);
        f.sage(wer, links ? BerufSatz.FAEHIGKEIT_MESSBAND_A : BerufSatz.FAEHIGKEIT_MESSBAND_B,
                Einsatz.von("x", String.valueOf(o.x())).mit("y", String.valueOf(o.y()))
                        .mit("z", String.valueOf(o.z())));
        BukkitTask kasten = null;
        if (pa != null && pb != null) {
            long[] m = masse(pa, pb);
            f.sage(wer, BerufSatz.FAEHIGKEIT_MESSBAND_MASS, Einsatz.von("breite", m[0])
                    .mit("hoehe", m[1]).mit("tiefe", m[2]).mit("bloecke", m[3]));
            List<double[]> punkte = kastenpunkte(pa, pb, KASTEN_PUNKTE);
            kasten = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
                if (!wer.isOnline() || !wer.getWorld().equals(welt)) {
                    raeume(id);
                    return;
                }
                for (double[] p : punkte) {
                    Particle.HAPPY_VILLAGER.builder().location(welt, p[0], p[1], p[2])
                            .count(1).offset(0, 0, 0).speed(0).force(true).receivers(wer)
                            .spawn();
                }
            }, 0L, 10L);
        }
        messungen.put(id, new Messung(pa, pb, welt.getUID(), kasten));
    }

    private static String name(Material m) {
        return m.name().toLowerCase(Locale.ROOT);
    }

    private static String name(EntityType t) {
        return t.name().toLowerCase(Locale.ROOT);
    }
}
