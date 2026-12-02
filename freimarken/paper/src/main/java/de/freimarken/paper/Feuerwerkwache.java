package de.freimarken.paper;

import de.freimarken.kern.Feuerwerkregel;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.persistence.PersistentDataType;

/**
 * Das Beitrittsfeuerwerk - kurz nach dem Beitritt ueber dem Kopf eines Spielers, der eines
 * angelegt hat (Plan 15 Zeile 18a, K6).
 *
 * <p><b>Geplant beim Beitritt, entschieden beim Zuenden.</b> Die Verzoegerung liegt hinter
 * der Ankunftswache, die einen Spieler einen Tick nach dem Beitritt heimholt; gezuendet
 * wird am Ort, an dem er DANN steht. Beim Zuenden wird gefragt: Ist er noch da, traegt er
 * ein Feuerwerk, und laesst die {@link Feuerwerkregel} es zu (Welt, Zuschauer, unsichtbar,
 * versteckt, Pause je Spieler, Abstand fuer alle)? Was dazwischen faellt, entfaellt.
 *
 * <p><b>Die Pause je Spieler wird beim Verlassen NICHT vergessen</b> - das Ab- und
 * Anmelden im Kreis ist genau der Fall, gegen den sie steht. Gestutzt wird beim Zuenden:
 * Was seine Pause hinter sich hat, zaehlt nicht mehr.
 *
 * <p><b>Das Feuerwerk richtet keinen Schaden an.</b> Eine Rakete, die zuendet, trifft jedes
 * Wesen in der Naehe - den Spieler selbst, einen Nachbarn, einen Ruestungsstaender. Diese
 * Wache bricht jeden Schaden einer Rakete mit unserer Marke ab, auf LOWEST und auch dann,
 * wenn ihn schon jemand abgesagt hat. Danach sehen ihn die Wachen nicht mehr, die nur auf
 * Ungesagtes hoeren: der Countdown von /warp in der Aufwaermzeit und der Schutz der
 * Ruestungsstaender in der Schutzwache.
 */
final class Feuerwerkwache implements Listener {

    /** Der Name der Marke im Datenbehaelter - der Namensraum ist das Plugin. */
    static final String MARKE = "kosmetik-feuerwerk";

    private final Kosmetikstand stand;
    private final Supplier<Kosmetikwerte.Feuerwerkwerte> werte;
    private final Effekthand hand;
    private final Weltabbild welten;
    private final Spaeter spaeter;
    private final Supplier<Instant> uhr;
    private final Function<UUID, Player> spielerVon;
    private final NamespacedKey marke;
    private final Logger protokoll;

    /** Wann das letzte Feuerwerk je Spieler zuendete - beim Zuenden gestutzt. */
    private final Map<UUID, Instant> letzte = new HashMap<>();

    /** Wann das letzte Feuerwerk irgendeines Spielers zuendete. */
    private Optional<Instant> letzteAller = Optional.empty();

    /** Je Spieler, was seine geplante Zuendung abbricht. */
    private final Map<UUID, Runnable> geplant = new HashMap<>();

    /**
     * @param werte          die Werte des Feuerwerks, die GELTEN - beim Gebrauch gefragt
     * @param weltschluessel aus einem Weltnamen der Datei der Schluessel der Welt
     * @param spielerVon     der anwesende Spieler zu einer Kennung, oder {@code null}
     * @param marke          dieselbe Marke, die die Hand an jede Rakete schreibt
     */
    Feuerwerkwache(Kosmetikstand stand, Supplier<Kosmetikwerte.Feuerwerkwerte> werte,
                   Effekthand hand, Function<String, String> weltschluessel, Spaeter spaeter,
                   Supplier<Instant> uhr, Function<UUID, Player> spielerVon,
                   NamespacedKey marke, Logger protokoll) {
        if (stand == null || werte == null || hand == null || weltschluessel == null
                || spaeter == null || uhr == null || spielerVon == null || marke == null
                || protokoll == null) {
            throw new IllegalArgumentException("Die Feuerwerkswache braucht Stand, Werte,"
                    + " Hand, Weltschluessel, Zeitplaner, Uhr, Spieler, Marke und"
                    + " Protokoll");
        }
        this.stand = stand;
        this.werte = werte;
        this.hand = hand;
        this.welten = new Weltabbild(weltschluessel);
        this.spaeter = spaeter;
        this.uhr = uhr;
        this.spielerVon = spielerVon;
        this.marke = marke;
        this.protokoll = protokoll;
    }

    /**
     * Plant die Zuendung. Fuer JEDEN, der beitritt: Ob er ein Feuerwerk traegt, steht erst
     * fest, wenn der Kosmetikstand ihn gelesen hat - und die Reihenfolge zweier Wachen auf
     * MONITOR ist nicht zugesagt. Tritt er vor der Zuendung noch einmal bei, gilt nur die
     * neue.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        UUID wer = ereignis.getPlayer().getUniqueId();
        Runnable frueher = geplant.remove(wer);
        if (frueher != null) {
            frueher.run();
        }
        geplant.put(wer, spaeter.in(werte.get().verzoegerungTicks(), () -> zuende(wer)));
    }

    /**
     * Bricht jeden Schaden einer Rakete mit unserer Marke ab - auf LOWEST und ohne
     * {@code ignoreCancelled}: Er soll bei KEINER Wache ankommen, die danach hoert.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void beimSchaden(EntityDamageByEntityEvent ereignis) {
        if (istKosmetikfeuerwerk(ereignis.getDamager(), marke)) {
            ereignis.setCancelled(true);
        }
    }

    /**
     * Ob dieser Angreifer eines unserer Feuerwerke ist.
     *
     * <p>Statisch und ausserhalb des Zweigs, weil das Schadensereignis ohne Server nicht zu
     * bauen ist - so ist die Entscheidung trotzdem pruefbar.
     */
    static boolean istKosmetikfeuerwerk(Entity angreifer, NamespacedKey marke) {
        return angreifer instanceof Firework rakete
                && rakete.getPersistentDataContainer().has(marke, PersistentDataType.BYTE);
    }

    /**
     * Beim Abschalten: jede geplante Zuendung abbrechen.
     *
     * @return wie viele es waren
     */
    int beende() {
        int abgebrochen = 0;
        for (Runnable abbruch : geplant.values()) {
            abbruch.run();
            abgebrochen++;
        }
        geplant.clear();
        return abgebrochen;
    }

    /** Wie viele Spieler die Pause gerade kennt - fuer die Probe des Stutzens. */
    int gemerkt() {
        return letzte.size();
    }

    private void zuende(UUID wer) {
        geplant.remove(wer);
        // Nur Anwesende: Der Server gibt zu einer Kennung nur einen Spieler, der da ist.
        // Eine zweite Frage danach waere ein zweiter Riegel fuer denselben Fall.
        Player spieler = spielerVon.apply(wer);
        if (spieler == null) {
            return;
        }
        Optional<Kosmetikposten.Feuerwerk> feuerwerk = stand.bild(wer)
                .flatMap(Kosmetikstand.Schnappschuss::beitrittsfeuerwerk);
        if (feuerwerk.isEmpty()) {
            return;
        }
        Kosmetikwerte.Feuerwerkwerte gilt = werte.get();
        Instant jetzt = uhr.get();
        letzte.values().removeIf(zuletzt -> Feuerwerkregel.pauseUm(zuletzt, jetzt, gilt));
        if (!Feuerwerkregel.zuende(Effekthand.lage(spieler), jetzt,
                Optional.ofNullable(letzte.get(wer)), letzteAller, gilt,
                welten.schluessel(gilt.welten()))) {
            return;
        }
        letzte.put(wer, jetzt);
        letzteAller = Optional.of(jetzt);
        try {
            hand.feuerwerk(spieler, feuerwerk.get());
        } catch (RuntimeException fehler) {
            protokoll.warning("Das Beitrittsfeuerwerk von " + spieler.getName() + " (" + wer
                    + ") liess sich nicht zuenden - " + fehler.getClass().getSimpleName()
                    + ": " + fehler.getMessage() + ". Er ist trotzdem da; es fehlt nur das"
                    + " Feuerwerk.");
        }
    }
}
