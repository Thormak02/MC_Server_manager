package de.freimarken.paper;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Spurregel;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Die Laufspur - Partikel hinter einem Spieler, der eine angelegt hat (Plan 15 Zeile 18a,
 * K6).
 *
 * <p><b>Drei fruehe Rueckwege, in dieser Reihenfolge</b>, denn dieses Ereignis kommt bei
 * jeder Kopfdrehung: kein neuer Block, keine Spur im Schnappschuss, dann die
 * {@link Spurregel} (Welt, Zuschauer, unsichtbar, versteckt, und die Drossel je Spieler).
 * Die ersten zwei kosten einen Blick in eine Karte - darum wird die Wache IMMER angemeldet,
 * und ein Neuladen schaltet sie ohne Neustart.
 *
 * <p><b>Gelesen wird nur der {@link Kosmetikstand}</b> - nie die Ablage. Er ist gefuellt,
 * sobald jemand beitritt, kauft oder anlegt.
 *
 * <p><b>MONITOR und nur fuer Schritte, die keiner abgesagt hat</b>: Die Spur zeigt einen
 * Schritt, sie entscheidet keinen. Ein zurueckgehaltener Spieler hinterlaesst keine Spur
 * an einem Ort, an dem er nie war.
 */
final class Spurwache implements Listener {

    private final Kosmetikstand stand;
    private final Supplier<Kosmetikwerte.Spurwerte> werte;
    private final Effekthand hand;
    private final Weltabbild welten;
    private final LongSupplier uhrMs;
    private final Logger protokoll;

    /** Wann die letzte Spur je Spieler gezeichnet wurde - beim Verlassen geleert. */
    private final Map<UUID, Long> letzte = new HashMap<>();

    private boolean gemeldet;

    /**
     * @param werte          die Werte der Laufspur, die GELTEN - beim Gebrauch gefragt,
     *                       damit ein Neuladen sofort wirkt
     * @param weltschluessel aus einem Weltnamen der Datei der Schluessel der Welt
     * @param uhrMs          eine stetige Uhr in Millisekunden, die nicht zurueckspringt
     */
    Spurwache(Kosmetikstand stand, Supplier<Kosmetikwerte.Spurwerte> werte, Effekthand hand,
              Function<String, String> weltschluessel, LongSupplier uhrMs, Logger protokoll) {
        if (stand == null || werte == null || hand == null || weltschluessel == null
                || uhrMs == null || protokoll == null) {
            throw new IllegalArgumentException("Die Spurwache braucht Stand, Werte, Hand,"
                    + " Weltschluessel, Uhr und Protokoll");
        }
        this.stand = stand;
        this.werte = werte;
        this.hand = hand;
        this.welten = new Weltabbild(weltschluessel);
        this.uhrMs = uhrMs;
        this.protokoll = protokoll;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimSchritt(PlayerMoveEvent ereignis) {
        if (!ereignis.hasExplicitlyChangedBlock()) {
            return;
        }
        Player spieler = ereignis.getPlayer();
        if (Spurregel.welcheArt(spieler.isGliding(), spieler.isInsideVehicle())
                != Kosmetikart.LAUFSPUR) {
            // Wer gleitet oder reitet, zieht keine Laufspur - dafuer gibt es Flug- und
            // Reitspur, und der Vorrang steht an EINER Stelle [08.12.2026, E7].
            return;
        }
        UUID wer = spieler.getUniqueId();
        Optional<Kosmetikposten.Laufspur> spur = stand.bild(wer)
                .flatMap(Kosmetikstand.Schnappschuss::laufspur);
        if (spur.isEmpty()) {
            return;
        }
        Kosmetikwerte.Spurwerte gilt = werte.get();
        long jetzt = uhrMs.getAsLong();
        Long zuletzt = letzte.get(wer);
        if (!Spurregel.zeichne(Effekthand.lage(spieler), jetzt,
                zuletzt == null ? OptionalLong.empty() : OptionalLong.of(zuletzt), gilt,
                welten.schluessel(gilt.welten()))) {
            return;
        }
        letzte.put(wer, jetzt);
        zeichne(spieler, ereignis, spur.get(), gilt.anzahl(), gilt.sichtweite());
    }

    /** Beim Verlassen: die Drossel vergessen. Wer wiederkommt, zieht sofort eine Spur. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimVerlassen(PlayerQuitEvent ereignis) {
        letzte.remove(ereignis.getPlayer().getUniqueId());
    }

    /** Wie viele Spieler die Drossel gerade kennt - fuer die Probe des Verlassens. */
    int gemerkt() {
        return letzte.size();
    }

    /**
     * Zeichnet - und wenn Bukkit dabei wirft, EINE Zeile im Protokoll statt einer je
     * Schritt. Laufen kann jeder trotzdem; es fehlt nur die Spur.
     */
    private void zeichne(Player spieler, PlayerMoveEvent ereignis,
                         Kosmetikposten.Laufspur spur, int anzahl, int sichtweite) {
        try {
            hand.spur(spieler, ereignis.getFrom(), spur, anzahl, sichtweite);
        } catch (RuntimeException fehler) {
            if (!gemeldet) {
                gemeldet = true;
                protokoll.severe("Eine Laufspur liess sich nicht zeichnen (" + spur.text()
                        + ") - " + fehler.getClass().getSimpleName() + ": "
                        + fehler.getMessage() + ". Wer eine Laufspur traegt, laeuft weiter,"
                        + " nur ohne Spur. Diese Zeile kommt bis zum naechsten Start nur"
                        + " einmal.");
            }
        }
    }
}
