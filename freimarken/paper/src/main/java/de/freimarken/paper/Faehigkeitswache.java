package de.freimarken.paper;

import de.freimarken.kern.Faehigkeitsart;
import de.freimarken.kern.Faehigkeitswerte;
import de.freimarken.kern.Gestenregel;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.entity.Player;

/**
 * Die Geste und die Enden der Faehigkeiten [08.12.2026, E2, J2].
 *
 * <p><b>Ohne {@code ignoreCancelled}</b>: Bukkit erzeugt einen Klick in die Luft schon
 * ABGEBROCHEN (useInteractedBlock = DENY, es gibt keinen Block). Gefragt wird darum nur
 * {@code useItemInHand() != DENY} - hat eine andere Wache den Gebrauch verboten, bleibt es
 * dabei. Bei Erfolg wird der Gebrauch dieses Klicks abgebrochen.
 */
final class Faehigkeitswache implements Listener {

    /** Der Zeitgeber fuer den wartenden ersten Linksklick. */
    interface Zeitgeber {
        void spaeter(Runnable was, long ticks);
    }

    private final Faehigkeiten faehigkeiten;
    private final Function<UUID, Set<String>> berufe;
    private final Clock uhr;
    private final Zeitgeber zeitgeber;
    /** Der wartende erste Linksklick je Spieler. */
    private final Map<UUID, Instant> wartend = new ConcurrentHashMap<>();

    Faehigkeitswache(Faehigkeiten faehigkeiten, Function<UUID, Set<String>> berufe, Clock uhr,
                     Zeitgeber zeitgeber) {
        this.faehigkeiten = faehigkeiten;
        this.berufe = berufe;
        this.uhr = uhr;
        this.zeitgeber = zeitgeber;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void beimKlick(PlayerInteractEvent ereignis) {
        Action a = ereignis.getAction();
        boolean rechts = a == Action.RIGHT_CLICK_AIR;
        if (!rechts && a != Action.LEFT_CLICK_AIR) {
            return;
        }
        if (ereignis.getHand() != EquipmentSlot.HAND
                || ereignis.useItemInHand() == Event.Result.DENY) {
            return;
        }
        Player wer = ereignis.getPlayer();
        if (!wer.isSneaking()) {
            return;
        }
        String material = wer.getInventory().getItemInMainHand().getType().name()
                .toLowerCase(Locale.ROOT);
        if (klick(wer, rechts, material)) {
            ereignis.setUseItemInHand(Event.Result.DENY);
        }
    }

    /**
     * Die Geste ohne Ereignis - pruefbar. {@code true}, wenn der Klick einer Faehigkeit
     * gehoerte (dann gehoert er nicht mehr dem Spiel).
     */
    boolean klick(Player wer, boolean rechts, String material) {
        Faehigkeitswerte w = faehigkeiten.faehigkeiten();
        String gewaehlt = berufFuer(wer, material, w);
        if (gewaehlt == null) {
            return false;
        }
        UUID id = wer.getUniqueId();
        Instant jetzt = uhr.instant();
        Gestenregel.Deutung d = Gestenregel.deute(w.nurLinks().contains(gewaehlt), rechts,
                wartend.get(id), jetzt);
        int stufe = Gestenregel.stufe(d);
        Faehigkeitsart art = w.art(gewaehlt, stufe);
        if (d == Gestenregel.Deutung.NICHTS) {
            return false;
        }
        if (d == Gestenregel.Deutung.STUFE_2) {
            wartend.remove(id);
        }
        if (art == null) {
            return false;
        }
        if (d == Gestenregel.Deutung.STUFE_1_SPAETER) {
            wartend.put(id, jetzt);
            long ticks = Gestenregel.FENSTER.toMillis() / 50L + 1L;
            zeitgeber.spaeter(() -> {
                if (wartend.remove(id, jetzt) && wer.isOnline()) {
                    faehigkeiten.aktiviere(wer, art, true);
                }
            }, ticks);
            return true;
        }
        faehigkeiten.aktiviere(wer, art, true);
        return true;
    }

    /**
     * Der Beruf, dessen Werkzeug er haelt UND den er haelt - oder {@code null}. Wer den
     * Beruf nicht haelt, hat keine Geste: Sonst redete jeder Spitzhacken-Klick eines
     * Nicht-Bergmanns mit ihm. Der Befehl sagt ihm, woran es liegt.
     */
    private String berufFuer(Player wer, String material, Faehigkeitswerte w) {
        Set<String> gehalten;
        try {
            gehalten = berufe.apply(wer.getUniqueId());
        } catch (RuntimeException fehler) {
            return null;
        }
        for (String b : w.zuordnung().keySet()) {
            if (w.passtWerkzeug(b, material) && gehalten.contains(b)) {
                return b;
            }
        }
        return null;
    }

    /** Die Stufe, die Schleichen + F (Handtausch) ausloest - fuer alle Berufe gleich. */
    static final int STUFE_TAUSCH = 3;

    /**
     * Der dritte Gestenplatz [J2-Nachzug]: Schleichen + F mit dem Berufswerkzeug in der
     * Haupthand. {@code ignoreCancelled}: Ein Tausch, den schon jemand verboten hat (die
     * Leihgaben, LOWEST), ist keine Geste. Abgebrochen wird der Tausch NUR, wenn die
     * Aktivierung gelingt - sonst tauscht F wie immer.
     *
     * <p>Das Werkzeug kommt aus dem Inventar und NICHT aus {@code getMainHandItem()}: Das
     * ist das Stueck, das NACH dem Tausch in der Haupthand liegt.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimTausch(PlayerSwapHandItemsEvent ereignis) {
        Player wer = ereignis.getPlayer();
        if (!wer.isSneaking()) {
            return;
        }
        String material = wer.getInventory().getItemInMainHand().getType().name()
                .toLowerCase(Locale.ROOT);
        if (tausch(wer, material)) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Die Tausch-Geste ohne Ereignis - pruefbar. {@code true} nur, wenn die Faehigkeit
     * WIRKT; dann gehoert das F nicht mehr dem Spiel.
     */
    boolean tausch(Player wer, String material) {
        Faehigkeitswerte w = faehigkeiten.faehigkeiten();
        String beruf = berufFuer(wer, material, w);
        Faehigkeitsart art = beruf == null ? null : w.art(beruf, STUFE_TAUSCH);
        if (art == null) {
            return false;
        }
        de.freimarken.kern.Faehigkeitsregel.Urteil u = faehigkeiten.aktiviere(wer, art, true);
        return u != null && u.gut();
    }

    /**
     * Beim Auswerfen: Schnellbiss setzt die Wartezeit; im Wettbewerb enden beide Angel-
     * Faehigkeiten (der Riegel am Ort der Wirkung - wer erst aktiviert und sich dann
     * anmeldet, bekommt keinen Vorteil).
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void beimAuswerfen(PlayerFishEvent ereignis) {
        if (ereignis.getState() != PlayerFishEvent.State.FISHING) {
            return;
        }
        Player wer = ereignis.getPlayer();
        UUID id = wer.getUniqueId();
        for (Faehigkeitsart art : new Faehigkeitsart[] {Faehigkeitsart.GLUECKSKOEDER,
                Faehigkeitsart.SCHNELLBISS, Faehigkeitsart.TIEFSEEFANG}) {
            // wirktOderHaengt: nach einem Neuladen fehlt der Eintrag, das Glueck nicht.
            if (faehigkeiten.wirktOderHaengt(wer, art) && faehigkeiten.ruhtImWettbewerb(id, art)) {
                faehigkeiten.beende(wer, art, Faehigkeiten.Endgrund.ABBRUCH);
                faehigkeiten.sageWettbewerb(wer, art);
            }
        }
        if (faehigkeiten.wirkt(id, Faehigkeitsart.SCHNELLBISS)) {
            Faehigkeitswerte.Einstellung e = faehigkeiten.faehigkeiten()
                    .einstellung(Faehigkeitsart.SCHNELLBISS);
            ereignis.getHook().setWaitTime(e.zahl("warten-von"), e.zahl("warten-bis"));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimTod(PlayerDeathEvent ereignis) {
        faehigkeiten.beendeAlle(ereignis.getEntity(), Faehigkeiten.Endgrund.TOD);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimWeltwechsel(PlayerChangedWorldEvent ereignis) {
        faehigkeiten.beendeAlle(ereignis.getPlayer(), Faehigkeiten.Endgrund.WELTWECHSEL);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimAbmelden(PlayerQuitEvent ereignis) {
        wartend.remove(ereignis.getPlayer().getUniqueId());
        faehigkeiten.beendeAlle(ereignis.getPlayer(), Faehigkeiten.Endgrund.ABMELDEN);
    }

    /** Ein Glueck aus der Zeit vor einem Absturz haengt sonst fest. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        faehigkeiten.beendeAlle(ereignis.getPlayer(), Faehigkeiten.Endgrund.BEITRITT);
    }
}
