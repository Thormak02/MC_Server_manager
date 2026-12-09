package de.freimarken.paper;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Pfeilmerkliste;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Die Pfeilspur [08.12.2026, E7] - merkt den Abschuss eines Traegers und zeichnet im Takt
 * hinter dem Geschoss, bis es trifft, liegt oder {@code hoechstens-ticks} um sind.
 *
 * <p>Geschosse sind Pfeile, Spektralpfeile, Bolzen der Armbrust und Dreizacke - alles, was
 * {@link AbstractArrow} ist. Schneebaelle, Eier und Traenke ziehen keine Spur.
 *
 * <p>Welche Geschosse verfolgt werden und wann eines verfaellt, entscheidet die reine
 * {@link Pfeilmerkliste}; hier stehen nur die Fragen an Bukkit.
 */
final class Pfeilwache implements Runnable, Listener {

    private final Supplier<Kosmetikstand> stand;
    private final Supplier<Kosmetikwerte> werte;
    private final Supplier<Effekthand> hand;
    private final Weltabbild welten;
    private final Function<UUID, Entity> wesenVon;
    private final Function<UUID, Player> spielerVon;
    private final Logger protokoll;
    private final Pfeilmerkliste liste = new Pfeilmerkliste();

    private long tick;
    private boolean gemeldet;

    Pfeilwache(Supplier<Kosmetikstand> stand, Supplier<Kosmetikwerte> werte,
               Supplier<Effekthand> hand,
               Function<String, String> weltschluessel, Function<UUID, Entity> wesenVon,
               Function<UUID, Player> spielerVon, Logger protokoll) {
        if (stand == null || werte == null || hand == null || weltschluessel == null
                || wesenVon == null || spielerVon == null || protokoll == null) {
            throw new IllegalArgumentException("Die Pfeilwache braucht Stand, Werte, Hand,"
                    + " Weltschluessel, Wesen, Spieler und Protokoll");
        }
        this.stand = stand;
        this.werte = werte;
        this.hand = hand;
        this.welten = new Weltabbild(weltschluessel);
        this.wesenVon = wesenVon;
        this.spielerVon = spielerVon;
        this.protokoll = protokoll;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimAbschuss(ProjectileLaunchEvent ereignis) {
        Projectile geschoss = ereignis.getEntity();
        if (!(geschoss instanceof AbstractArrow)) {
            return;
        }
        Optional<UUID> schuetze = Optional.empty();
        Optional<Kosmetikposten.Laufspur> spur = Optional.empty();
        Kosmetikstand jetzt = stand.get();
        if (geschoss.getShooter() instanceof Player spieler && jetzt != null) {
            Set<String> erlaubt = welten.schluessel(werte.get().spur().welten());
            if (Effekthand.lage(spieler).erlaubtIn(erlaubt)) {
                schuetze = Optional.of(spieler.getUniqueId());
                spur = jetzt.bild(spieler.getUniqueId())
                        .flatMap(bild -> bild.spur(Kosmetikart.PFEILSPUR));
            }
        }
        liste.merke(geschoss.getUniqueId(), schuetze, spur, tick);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimTreffer(ProjectileHitEvent ereignis) {
        liste.vergiss(ereignis.getEntity().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimVerlassen(PlayerQuitEvent ereignis) {
        liste.verlasse(ereignis.getPlayer().getUniqueId());
    }

    @Override
    public void run() {
        tick++;
        Kosmetikwerte gilt = werte.get();
        Kosmetikwerte.Pfeilspurwerte pfeil = gilt.pfeilspur();
        if (tick % pfeil.taktTicks() != 0 || liste.groesse() == 0) {
            if (tick % pfeil.taktTicks() == 0) {
                liste.takt(tick, pfeil.hoechstensTicks());
            }
            return;
        }
        Effekthand malt = hand.get();
        // Dieselbe Lagefrage wie beim Abschuss und bei der Laufspur, jetzt in JEDEM Takt:
        // Wer im Flug unsichtbar, Zuschauer oder versteckt wird oder die Welt wechselt,
        // zieht ab da keine Spur mehr hinter seinem Pfeil her.
        Set<String> erlaubt = welten.schluessel(gilt.spur().welten());
        for (Pfeilmerkliste.Eintrag eintrag : liste.takt(tick, pfeil.hoechstensTicks())) {
            Entity geschoss = wesenVon.apply(eintrag.geschoss());
            Player schuetze = spielerVon.apply(eintrag.schuetze());
            if (malt == null || geschoss == null || !geschoss.isValid() || schuetze == null
                    || (geschoss instanceof AbstractArrow pfeilwesen && pfeilwesen.isInBlock())) {
                liste.vergiss(eintrag.geschoss());
                continue;
            }
            if (!Effekthand.lage(schuetze).erlaubtIn(erlaubt)) {
                continue;
            }
            try {
                malt.spur(schuetze, geschoss.getLocation(), eintrag.spur(), pfeil.anzahl(),
                        gilt.spur().sichtweite());
            } catch (RuntimeException fehler) {
                if (!gemeldet) {
                    gemeldet = true;
                    protokoll.severe("Eine Pfeilspur liess sich nicht zeichnen ("
                            + eintrag.spur().text() + ") - " + fehler.getClass().getSimpleName()
                            + ": " + fehler.getMessage() + ". Diese Zeile kommt bis zum"
                            + " naechsten Start nur einmal.");
                }
            }
        }
    }

    /** Wie viele Geschosse verfolgt werden - fuer Proben. */
    int verfolgt() {
        return liste.groesse();
    }
}
