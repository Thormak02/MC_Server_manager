package de.freimarken.paper;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import net.kyori.adventure.text.Component;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPortalEnterEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.PortalCreateEvent;

/**
 * Selbstgebaute Nether- und Endportale - gesperrt [entschieden 02.11.2026].
 *
 * <p>Plan 4.3 entscheidet zwei Reisewege, keinen dritten. Ein funktionierendes
 * Vanilla-Portal waere der dritte, und zwar der schlechteste: Im Quelltext von CraftBukkit
 * ist das Ziel eines Netherportals der feste Vanilla-Schluessel, nicht
 * {@code freimarken:nether}. Ein Spieler, der in Altfurt ein Portal anzuendet, landet also
 * in {@code minecraft:the_nether} - einer Welt ohne Weltgrenze, ohne Schutzwache und ohne
 * Vorgenerierung, in der er endlos Gelaende erzeugt und aus der ihn nichts zurueckholt.
 *
 * <p>Das Ende liesse sich auch nicht sauber umlenken: Der Rueckweg feuert fuer Spieler kein
 * {@code PlayerPortalEvent}, und die Obsidianplattform entsteht im Haupt-Ende noch vor dem
 * Ereignis - sie blieb als Narbe in einer fremden Welt stehen.
 *
 * <p>Gesperrt wird an drei Stellen, weil es drei Wege sind: das Anzuenden, das Betreten und
 * die Reise selbst. Jede Sperre kommt mit einer Meldung - ohne sie ist das Fehlerbild ein
 * Rahmen, der sich nicht anzuenden laesst, und das sieht wie ein Serverfehler aus.
 */
final class Portalwache implements Listener {

    /**
     * Abstand zwischen zwei Meldungen an denselben Spieler.
     *
     * <p>{@code EntityPortalEnterEvent} feuert, solange der Spieler im Portalblock steht -
     * ohne Sperre waere die Erklaerung eine Wand aus Text.
     */
    private static final Duration ZWISCHEN_ZWEI_MELDUNGEN = Duration.ofSeconds(8);

    private final Set<String> eigeneWelten;
    private final Abklingzeit meldungen = new Abklingzeit(ZWISCHEN_ZWEI_MELDUNGEN);

    /**
     * Die Saetze dieses Plugins - verdrahtet, bevor der erste Satz umzieht.
     *
     * <p>Warum alle elf Sender dieses Feld in EINEM Zug bekommen und nicht je
     * Bauschritt, steht dort, wo sie gebaut werden: {@code FreimarkenPlugin.onEnable}.
     */
    private final Sprache sprache;

    /**
     * @param eigeneWelten die Schluesseltexte der Freimarken-Welten; nur dort wird gesperrt
     */
    Portalwache(Set<String> eigeneWelten, Sprache sprache) {
        this.sprache = sprache;
        this.eigeneWelten = eigeneWelten;
    }

    /** Der Rahmen laesst sich nicht anzuenden. */
    @EventHandler(ignoreCancelled = true)
    public void beimAnzuenden(PortalCreateEvent ereignis) {
        if (!gehoertUns(ereignis.getWorld())) {
            return;
        }
        if (ereignis.getReason() != PortalCreateEvent.CreateReason.FIRE) {
            // NETHER_PAIR entsteht als Gegenstueck zu einem schon bestehenden Portal, END
            // beim Erwecken des Endes. Beides faellt hier nicht an, solange das Anzuenden
            // gesperrt ist - und was nicht anfaellt, wird nicht gesperrt.
            return;
        }
        ereignis.setCancelled(true);
        if (ereignis.getEntity() instanceof Player spieler) {
            erklaere(spieler);
        }
    }

    /** Ein bestehendes Portal - etwa aus einer Sicherung - laesst niemanden durch. */
    @EventHandler(ignoreCancelled = true)
    public void beimBetreten(EntityPortalEnterEvent ereignis) {
        if (!(ereignis.getEntity() instanceof Player spieler)
                || !gehoertUns(spieler.getWorld())) {
            return;
        }
        if (endFrei(spieler.getWorld(), art(ereignis.getPortalType()))) {
            return; // [R49b F49c] End-Portale per Schluessel
        }
        ereignis.setCancelled(true);
        erklaere(spieler);
    }

    /**
     * Und die Reise selbst.
     *
     * <p>Zwei Riegel fuer einen Weg: Welches der beiden Ereignisse eine Portalreise
     * wirklich verhindert, ist nicht dokumentiert, und ein Spieler in der
     * Haupt-Nether ist nicht zurueckzuholen. Der zweite Riegel kostet nichts.
     *
     * <p>Dass wirklich BEIDE abbrechen, hielt bis zum 06.11.2026 keine Probe fest:
     * Beide Zweige rufen dieselbe private Methode, also zaehlt
     * {@code GrenzeTest.SENDESTELLEN} eine Sendestelle und sagt ueber den zweiten
     * Riegel nichts. Jetzt sagt es {@code PortalwacheTest} 38c - belegt mit einem
     * Eingriff, der das {@code setCancelled} hier wegnahm und nur jene Probe rot
     * machte.
     */
    @EventHandler(ignoreCancelled = true)
    public void beiDerPortalreise(PlayerPortalEvent ereignis) {
        if (!gehoertUns(ereignis.getPlayer().getWorld())) {
            return;
        }
        if (endFrei(ereignis.getPlayer().getWorld(), art(ereignis.getCause()))
                && zielErlaubt(ereignis.getTo())) {
            return; // [R49b F49c] End-Portale per Schluessel
        }
        ereignis.setCancelled(true);
        erklaere(ereignis.getPlayer());
    }

    // ------------------------------------------- [R49b F49c] End-Portale per Schluessel

    /**
     * Die End-Portale, die Spieler durchlassen (config.yml {@code reisen.end-portale}):
     * Weltschluessel (wie {@code eigeneWelten}) und Arten ({@link #ARTEN}). Leer = alle zu.
     */
    private volatile Set<String> endWelten = Set.of();
    private volatile Set<String> endArten = Set.of();

    /** Die Namen der End-Portale: das Endtransitportal und das Ausgangsportal. */
    static final Set<String> ARTEN = Set.of("end_gateway", "end_portal");

    /** [R49b F49c] Einmal beim Start (Weltschluessel, Arten). */
    void gibEndportale(Set<String> weltschluessel, Set<String> arten) {
        endWelten = Set.copyOf(weltschluessel);
        endArten = Set.copyOf(arten);
    }

    /** Darf diese Portalart in dieser Welt (Schluesseltext) durch [R49b F49c] - rein. */
    static boolean endFrei(Set<String> welten, Set<String> arten, String welt, String art) {
        return art != null && welt != null && welten.contains(welt) && arten.contains(art);
    }

    private boolean endFrei(World welt, String art) {
        return welt != null && endFrei(endWelten, endArten, welt.key().asString(), art);
    }

    /** Der Name einer Portalart beim Betreten - nur die beiden End-Portale, sonst null. */
    static String art(org.bukkit.PortalType typ) {
        if (typ == org.bukkit.PortalType.END_GATEWAY) {
            return "end_gateway";
        }
        return typ == org.bukkit.PortalType.ENDER ? "end_portal" : null;
    }

    /** Der Name einer Portalreise - nur die beiden End-Portale, sonst null. */
    static String art(PlayerTeleportEvent.TeleportCause grund) {
        if (grund == PlayerTeleportEvent.TeleportCause.END_GATEWAY) {
            return "end_gateway";
        }
        return grund == PlayerTeleportEvent.TeleportCause.END_PORTAL ? "end_portal" : null;
    }

    /**
     * Das Ziel einer freigegebenen End-Reise: nur in eine Freimarken-Welt und innerhalb ihrer
     * Weltgrenze (ein Endtransitportal fuehrt 768 bis 1.280 Bloecke hinaus - die Grenze des
     * Endes kann naeher liegen).
     */
    private boolean zielErlaubt(org.bukkit.Location ziel) {
        return ziel != null && ziel.getWorld() != null && gehoertUns(ziel.getWorld())
                && ziel.getWorld().getWorldBorder().isInside(ziel);
    }

    /**
     * Die Reise durch ein freigegebenes End-Portal [R49b F49c] - Paper meldet sie als
     * Teleport (javap: {@code EndGatewayBlock}/{@code EndPortalBlock} setzen nur die Ursache).
     * Ein Ziel ausserhalb einer Freimarken-Welt oder hinter der Grenze bleibt zu.
     */
    @EventHandler(ignoreCancelled = true)
    public void beiDerEndreise(PlayerTeleportEvent ereignis) {
        String art = art(ereignis.getCause());
        if (art == null || !gehoertUns(ereignis.getFrom().getWorld())
                || !endFrei(ereignis.getFrom().getWorld(), art)) {
            return;
        }
        if (!zielErlaubt(ereignis.getTo())) {
            ereignis.setCancelled(true);
            erklaere(ereignis.getPlayer());
        }
    }

    private boolean gehoertUns(World welt) {
        return welt != null && eigeneWelten.contains(welt.key().asString());
    }

    private void erklaere(Player spieler) {
        if (meldungen.restNs(spieler.getUniqueId(), System.nanoTime()) > 0L) {
            return;
        }
        keinAusgangZeilen(sprache).forEach(spieler::sendMessage);
    }

    // --- Die Naht: eine Absage, ohne Player und ohne Bukkit --------------------

    /**
     * Die Absage am Portal - ZWEI Chatzeilen aus EINEM Griff.
     *
     * <p>Rot die Absage, grau der Weg darunter, und sie gehen immer zusammen hinaus:
     * Zwischen den zwei Sendungen stand kein {@code if}, kein {@code return} und keine
     * Schleife - die Abklingzeit wird EINMAL davor gefragt, und danach gibt es keinen
     * Zweig mehr, der nur eine der beiden Zeilen schickt. Darum ist der Zeilenbau hier
     * ein Stueck des Satzes und nicht eine Folge von zwei Sendeaufrufen, genau wie bei
     * {@code warp.kein-ziel}.
     *
     * <p>Gemessen zwei Chatzeilen und nicht drei: Die zweite stand im Quelltext ueber
     * zwei Zeilen, mit {@code +} zusammengesetzt - die Verkettung zerreisst den Satz
     * nicht. Jetzt steht der Umbruch als Marke in der Datei und damit beim Betreiber;
     * {@code SendewegTest} 33al haelt ihn fest.
     */
    static List<Component> keinAusgangZeilen(Sprache sprache) {
        return sprache.bau(WacheSatz.PORTAL_KEIN_AUSGANG, 1L, Einsatz.keine());
    }
}
