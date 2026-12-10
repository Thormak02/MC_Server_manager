package de.freimarken.paper;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Wer gerade kaempft [09.12.2026, C17, teil78 2.1]: Schaden von oder an einem Spieler, durch
 * einen Spieler oder ein Monster - ein Geschoss zaehlt fuer seinen Schuetzen. Gemerkt wird
 * je Spieler die Zeit des letzten Treffers; das Rufen des Pferdes fragt {@link #rest}.
 *
 * <p>Die Entscheidung, WER beteiligt ist, steht in {@link #beteiligte} - ohne Ereignis
 * pruefbar, denn {@code EntityDamageByEntityEvent} laesst sich ohne Server nicht bauen.
 */
final class Kampfmerker implements Listener {

    private final Map<UUID, Instant> zuletzt = new HashMap<>();
    private final Supplier<Instant> uhr;
    /** {@code stall.kampf-sekunden}, je Frage gelesen - das Neuladen wirkt sofort [C18]. */
    private final LongSupplier frist;

    Kampfmerker(Supplier<Instant> uhr, LongSupplier frist) {
        if (uhr == null || frist == null) {
            throw new IllegalArgumentException("Der Kampfmerker braucht Uhr und Frist");
        }
        this.uhr = uhr;
        this.frist = frist;
    }

    /** Merkt einen Treffer fuer diesen Spieler. */
    void merke(UUID wer, Instant wann) {
        if (wer != null && wann != null) {
            zuletzt.put(wer, wann);
        }
    }

    /**
     * Raeumt beim Gehen [C18, Pruefer 17] NUR abgelaufene Treffer (Treffer + Frist <= jetzt);
     * ein laufender Kampf bleibt stehen, sonst hoebe ein Neuanmelden die Sperre auf. Frist 0
     * sperrt nie - dann faellt alles.
     */
    void raeume(Instant jetzt) {
        long sekunden = frist.getAsLong();
        zuletzt.values().removeIf(treffer -> sekunden <= 0L
                || !jetzt.isBefore(treffer.plusSeconds(sekunden)));
    }

    /** Wie viele Treffer gemerkt sind - fuer die Probe [C18]. */
    int anzahl() {
        return zuletzt.size();
    }

    /**
     * Wie lange er noch als kaempfend gilt - leer, wenn er rufen darf. {@code sekunden} 0
     * heisst: der Kampf sperrt nie.
     */
    Optional<Duration> rest(UUID wer, Instant jetzt, long sekunden) {
        Instant treffer = wer == null ? null : zuletzt.get(wer);
        if (sekunden <= 0L || treffer == null) {
            return Optional.empty();
        }
        Instant ende = treffer.plusSeconds(sekunden);
        if (!jetzt.isBefore(ende)) {
            zuletzt.remove(wer, treffer);
            return Optional.empty();
        }
        return Optional.of(Duration.between(jetzt, ende));
    }

    /** Ob er noch kaempft. */
    boolean imKampf(UUID wer, Instant jetzt, long sekunden) {
        return rest(wer, jetzt, sekunden).isPresent();
    }

    /**
     * Die beteiligten SPIELER eines Treffers: Spieler gegen Spieler oder Monster, in beide
     * Richtungen; ein Geschoss zaehlt fuer seinen Schuetzen. Wer sich selbst trifft, kaempft
     * nicht.
     */
    static List<UUID> beteiligte(Entity taeter, Entity opfer) {
        Entity wer = taeter instanceof Projectile geschoss
                && geschoss.getShooter() instanceof Entity schuetze ? schuetze : taeter;
        if (wer == null || opfer == null || wer == opfer
                || !kaempfer(wer) || !kaempfer(opfer)
                || !(wer instanceof Player || opfer instanceof Player)) {
            return List.of();
        }
        List<UUID> spieler = new ArrayList<>();
        if (wer instanceof Player p) {
            spieler.add(p.getUniqueId());
        }
        if (opfer instanceof Player p) {
            spieler.add(p.getUniqueId());
        }
        return List.copyOf(spieler);
    }

    private static boolean kaempfer(Entity wesen) {
        return wesen instanceof Player || wesen instanceof Enemy;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimSchaden(EntityDamageByEntityEvent ereignis) {
        Instant jetzt = uhr.get();
        for (UUID wer : beteiligte(ereignis.getDamager(), ereignis.getEntity())) {
            merke(wer, jetzt);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimGehen(PlayerQuitEvent ereignis) {
        raeume(uhr.get());
    }
}
