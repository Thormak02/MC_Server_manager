package de.freimarken.paper;

import de.freimarken.kern.Steuerbuch;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Die Grundsteuer beim Einloggen [06.12.2026, B1]: Wer Schuld hat, liest sie und die
 * Neukaufsperre, sobald er da ist - erhoben wird, waehrend er offline ist.
 *
 * <p>{@link EventPriority#MONITOR} wie bei der Mietwache: Die Zeile ist eine FOLGE des
 * Beitritts und keine Bedingung dafuer.
 */
final class Steuerwache implements Listener {

    private final ToLongFunction<UUID> schuld;
    private final Sprache sprache;
    private final Logger protokoll;
    /**
     * Ob jemand eine LAUFENDE Miete hat (Bankfach, Laden) [08.12.2026, F5] - ab Werk
     * niemand; das Plugin gibt die echte Frage herein ({@link #gibMietfrage}).
     */
    private volatile Predicate<UUID> mietfrage = wer -> false;

    Steuerwache(Steuerbuch steuerbuch, Sprache sprache, Logger protokoll) {
        this(steuerbuch::schuld, sprache, protokoll);
    }

    /** Die Probenform: die Schuld als Frage statt als Buch. */
    Steuerwache(ToLongFunction<UUID> schuld, Sprache sprache, Logger protokoll) {
        this.schuld = schuld;
        this.sprache = sprache;
        this.protokoll = protokoll;
    }

    /**
     * Die Frage "hat eine laufende Miete" [08.12.2026, F5] - nur lesend; {@code null} heisst
     * niemand.
     */
    void gibMietfrage(Predicate<UUID> frage) {
        this.mietfrage = frage == null ? wer -> false : frage;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        Player spieler = ereignis.getPlayer();
        zeilenBeimBeitritt(spieler.getUniqueId()).forEach(spieler::sendMessage);
    }

    /**
     * Was beim Beitritt kommt: der Schuldsatz, und bei laufender Miete dazu der Mietsatz
     * (Steuerschuld sperrt das Weiterzahlen, F4). Die Mietfrage kommt erst bei Schuld; ein
     * Lesefehler dort ist eine WARNING, der Schuldsatz kommt trotzdem.
     */
    List<Component> zeilenBeimBeitritt(UUID wer) {
        long offen;
        try {
            offen = schuld.applyAsLong(wer);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Grundsteuer: Schuld beim Einloggen nicht lesbar ("
                    + fehler.getClass().getSimpleName() + ")", fehler);
            return List.of();
        }
        List<Component> zeilen = new ArrayList<>(beitrittZeilen(sprache, offen));
        if (offen <= 0L) {
            return zeilen;
        }
        boolean mietet;
        try {
            mietet = mietfrage.test(wer);
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Grundsteuer: laufende Miete beim Einloggen nicht"
                    + " lesbar (" + fehler.getClass().getSimpleName() + ")", fehler);
            mietet = false;
        }
        if (mietet) {
            zeilen.addAll(mieteZeilen(sprache));
        }
        return zeilen;
    }

    /**
     * Die Absage eines Kaufs beim Bund wegen Steuerschuld [08.12.2026, E3] - EIN Satz fuer
     * jedes Buch, dessen Kauf {@code Steuersperre.bundkaufGesperrt} sperrt.
     */
    static List<Component> kaufZeilen(Sprache sprache) {
        return sprache.bau(MarkSatz.STEUERSCHULD_KAUF, 1L, Einsatz.keine());
    }

    /**
     * Steuerschuld sperrt das Weiterzahlen laufender Mieten [08.12.2026, F4, Nutzer] - EIN
     * Satz fuer Bankfach-Wochenlauf, Ladenmiete im Lauf und Laden verlaengern.
     */
    static List<Component> mieteZeilen(Sprache sprache) {
        return sprache.bau(MarkSatz.STEUERSCHULD_MIETE, 1L, Einsatz.keine());
    }

    /** Die Zeilen beim Einloggen - leer ohne Schuld. */
    static List<Component> beitrittZeilen(Sprache sprache, long schuld) {
        if (schuld <= 0L) {
            return List.of();
        }
        return sprache.bau(MarkSatz.STEUERSCHULD_BEITRITT, 1L,
                Einsatz.von("schuld", sprache.betrag(schuld)));
    }
}
