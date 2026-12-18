package de.freimarken.paper;

import de.freimarken.kern.Quader;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Die Wartezeit vor jedem Teleport, in der man stillstehen muss
 * [entschieden 02.11.2026: drei Sekunden, Bewegung und Schaden brechen ab].
 *
 * <p>Der Grund ist nicht die Platte, sondern das Spiel: Ohne sie ist jeder Teleport ein
 * Fluchtweg. Wer verfolgt wird, tippt {@code /warp altfurt} und ist weg; ein Kampf hat
 * dann keinen Ausgang mehr, sondern nur noch einen Abbruch. Die Abklingzeit in
 * {@link Reise} hilft dagegen nicht - sie begrenzt, wie oft man reist, nicht ob man
 * mitten im Kampf verschwindet.
 *
 * <p><b>Bleiben, nicht stillstehen.</b> Abgebrochen wird, wer den Bereich verlaesst, in
 * dem er angefangen hat - nicht, wer sich darin bewegt. Bei einem Befehl ist dieser
 * Bereich der eine Block, auf dem er steht; bei einem Tor der ganze Torquader. Der
 * Unterschied ist nicht Feinschliff: Man laeuft in ein Tor hinein, und der naechste
 * Schritt liegt noch darin. Eine Regel „ein Block" braeche genau bei dem Schritt ab, mit
 * dem man angekommen ist - und niemand kaeme je durch.
 *
 * <p>Damit verhaelt sich ein Tor wie ein Portal, und das ist die Absicht: Ein
 * Netherportal verlangt in Minecraft vier Sekunden Aufenthalt, und niemand hat das je
 * erklaert bekommen muessen.
 */
final class Aufwaermzeit implements Listener {

    /** Wie lange gewartet wird. */
    static final Duration DAUER = Duration.ofSeconds(3);

    /** Wer sofort reist - Betreiber und ihre Werkzeuge. */
    static final String RECHT_SOFORT = "freimarken.sofort";

    /**
     * Ein laufendes Aufwaermen.
     *
     * @param aufgabe  die geplante Tat, zum Abbrechen
     * @param bleibeIn der Bereich, den der Spieler nicht verlassen darf
     * @param wohin    der Name des Ziels, fuer die Meldung
     */
    private record Lauf(BukkitTask aufgabe, Quader bleibeIn, String wohin) {
    }

    private final JavaPlugin plugin;
    private final Map<UUID, Lauf> laufende = new HashMap<>();

    /**
     * Die Saetze dieses Plugins - verdrahtet, bevor der erste Satz umzieht.
     *
     * <p>Warum alle elf Sender dieses Feld in EINEM Zug bekommen und nicht je
     * Bauschritt, steht dort, wo sie gebaut werden: {@code FreimarkenPlugin.onEnable}.
     */
    private final Sprache sprache;

    Aufwaermzeit(JavaPlugin plugin, Sprache sprache) {
        this.sprache = sprache;
        this.plugin = plugin;
    }

    /** Ob fuer diesen Spieler schon eine Wartezeit laeuft. */
    boolean laeuft(UUID wer) {
        return laufende.containsKey(wer);
    }

    /**
     * Beginnt die Wartezeit - oder laeuft sofort los.
     *
     * <p>Sofort fuer wen {@link #RECHT_SOFORT} hat: Ein Betreiber, der sich mit
     * {@code /freimarken parzelle} etwas ansehen will, soll nicht drei Sekunden
     * stillstehen, und sein Werkzeug soll nicht abbrechen, weil er sich dabei dreht.
     *
     * @param bleibeIn der Bereich, den der Spieler nicht verlassen darf
     * @param tat      was nach der Wartezeit geschieht
     */
    void beginne(Player spieler, String wohin, Quader bleibeIn, Runnable tat) {
        if (spieler.hasPermission(RECHT_SOFORT)) {
            tat.run();
            return;
        }
        UUID wer = spieler.getUniqueId();
        long takte = DAUER.toMillis() / 50L;
        BukkitTask aufgabe = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            laufende.remove(wer);
            tat.run();
        }, takte);
        laufende.put(wer, new Lauf(aufgabe, bleibeIn, wohin));
        sendeWartezeit(sprache, spieler, DAUER.toSeconds(), wohin);
    }

    /**
     * Der Bereich, in dem ein Spieler bei einem Befehl bleiben muss: sein eigener Block.
     *
     * <p>Nicht seine genaue Stelle: Wer sich dreht, bewegt sich in Minecraft messbar, und
     * eine Regel auf Kommastellen braeche bei jedem Mausruck ab.
     */
    static Quader seinBlock(Player spieler) {
        var ort = spieler.getLocation();
        return new Quader(ort.getBlockX(), ort.getBlockY(), ort.getBlockZ(),
                ort.getBlockX(), ort.getBlockY(), ort.getBlockZ());
    }

    @EventHandler(ignoreCancelled = true)
    public void beimSchritt(PlayerMoveEvent ereignis) {
        // Dieselbe erste Zeile wie in der Torwache, aus demselben Grund: Das Ereignis
        // feuert schon bei zehn Grad Kopfdrehung.
        if (!ereignis.hasExplicitlyChangedBlock()) {
            return;
        }
        Lauf lauf = laufende.get(ereignis.getPlayer().getUniqueId());
        if (lauf == null) {
            return;
        }
        var zu = ereignis.getTo();
        if (lauf.bleibeIn().enthaelt(zu.getBlockX(), zu.getBlockY(), zu.getBlockZ())) {
            return;
        }
        brichAb(ereignis.getPlayer(), Abbruchgrund.BEWEGT);
    }

    /**
     * Im Sattel [18.12.2026, R53]: Seit das eigene Pferd mitreist, wartet man auch reitend.
     * Ein Reiter bewegt sich ueber sein Pferd, und das meldet Paper am FAHRZEUG
     * ({@link VehicleMoveEvent}); ob dazu ein {@link PlayerMoveEvent} kommt, ist ungemessen
     * (Probeserver). Dieselbe Regel wie beim Schritt, gemessen am Block des PFERDES: Verlaesst
     * es den Bereich, bricht die Wartezeit ab - sonst saesse man die drei Sekunden im Galopp
     * ab. Nach einem Befehl ist der Bereich der eigene Block, also bricht jeder Schritt des
     * Pferdes zur Seite ab; im Torquader darf es sich bewegen wie ein Fussgaenger. Ein
     * doppeltes Abbrechen gibt es nicht - {@link #brichAb} nimmt den Lauf heraus.
     */
    @EventHandler
    public void beimReiten(VehicleMoveEvent ereignis) {
        Location von = ereignis.getFrom();
        Location zu = ereignis.getTo();
        if (von.getBlockX() == zu.getBlockX() && von.getBlockY() == zu.getBlockY()
                && von.getBlockZ() == zu.getBlockZ()) {
            return;
        }
        for (Entity reiter : ereignis.getVehicle().getPassengers()) {
            if (!(reiter instanceof Player spieler)) {
                continue;
            }
            Lauf lauf = laufende.get(spieler.getUniqueId());
            if (lauf != null && !lauf.bleibeIn().enthaelt(zu.getBlockX(), zu.getBlockY(),
                    zu.getBlockZ())) {
                brichAb(spieler, Abbruchgrund.BEWEGT);
            }
        }
    }

    /**
     * Schaden bricht ab.
     *
     * <p>Bewegung allein liesse eine Luecke: Wer eingekeilt in einer Ecke steht und
     * geschlagen wird, bewegt sich durch Rueckstoss nicht immer einen ganzen Block weit -
     * und genau dann waere der Teleport doch ein Fluchtweg.
     */
    @EventHandler(ignoreCancelled = true)
    public void beiSchaden(EntityDamageEvent ereignis) {
        if (!(ereignis.getEntity() instanceof Player spieler)) {
            return;
        }
        Lauf lauf = laufende.get(spieler.getUniqueId());
        if (lauf == null) {
            return;
        }
        brichAb(spieler, Abbruchgrund.SCHADEN);
    }

    /** Beim Abmelden ohne Meldung - es liest sie niemand mehr. */
    @EventHandler
    public void beimAbmelden(PlayerQuitEvent ereignis) {
        Lauf lauf = laufende.remove(ereignis.getPlayer().getUniqueId());
        if (lauf != null) {
            lauf.aufgabe().cancel();
        }
    }

    /**
     * Bricht ab und sagt, warum.
     *
     * <p>Der Parameter war bis zu diesem Schritt ein fertiger {@code String grund}, den
     * die zwei Zweige hereingaben - genau dieser handgeschriebene Satz ist das, was der
     * Umzug wegnimmt. Jetzt ist es ein {@link Abbruchgrund}, und das Ziel holt sich die
     * Methode aus ihrem eigenen {@code Lauf}: Wer den Satz baut, soll ihn nicht auch noch
     * uebergeben bekommen.
     */
    private void brichAb(Player spieler, Abbruchgrund grund) {
        Lauf lauf = laufende.remove(spieler.getUniqueId());
        if (lauf != null) {
            lauf.aufgabe().cancel();
            sendeAbbruch(sprache, spieler, grund, lauf.wohin());
        }
    }

    /** Alles abbrechen - beim Abschalten des Plugins. */
    void brichAllesAb() {
        laufende.values().forEach(lauf -> lauf.aufgabe().cancel());
        laufende.clear();
    }

    // --- Die Naht: was gesendet wird, ohne Player und ohne Bukkit ---------------
    //
    // Dieselbe Naht wie in Reise, aus demselben Grund: Diese Klasse ist ohne laufenden
    // Server nicht baubar (sie braucht einen JavaPlugin, und das ist eine KLASSE und
    // keine Schnittstelle - ein Stellvertreter dafuer gibt es nicht). Reine Methoden sind
    // damit der einzige Griff, an dem eine Probe den Wortlaut ueberhaupt ansehen kann.

    /**
     * Warum eine Wartezeit abgebrochen wurde - ohne ein einziges Wort.
     *
     * <p>Zwei Konstanten und nicht ein Satz mit einem {@code {grund}}-Wortstueck: Es sind
     * zwei Ereignisse ({@link PlayerMoveEvent}, {@link EntityDamageEvent}) und zwei
     * Sachverhalte. Ein Wortstueck liesse den Betreiber das Wort faerben, aber den Satz
     * nicht umstellen - dieselbe Entscheidung wie im Javadoc von
     * {@link AnfragenSatz#ABLEHNEN_ABGELEHNT}.
     *
     * <p>Das Abmelden hat ABSICHTLICH keine Konstante: Dort wird ohne Meldung
     * abgebrochen, denn es liest sie niemand mehr ({@link #beimAbmelden}). Eine dritte
     * Konstante hier waere ein Satz, den das Spiel nicht hat.
     */
    enum Abbruchgrund {
        /** Der Spieler hat seinen Bereich verlassen. */
        BEWEGT,
        /** Der Spieler hat Schaden genommen. */
        SCHADEN
    }

    /**
     * "Reiseziel {ziel}: Nach {sekunden} Sekunden geht es los - bis dahin stehen bleiben."
     *
     * <p>{@code sekunden} ist ein WERT und keine Zahl im Wort: Dieselbe {@link #DAUER}
     * rechnet in {@link #beginne} die Takte aus. Wer die 3 als Wort in die Sprachdatei
     * schreibt, spaltet eine Wahrheit in zwei - der Satz luegt an dem Tag, an dem
     * {@code DAUER} sich aendert, waehrend die Wartezeit gehorcht.
     *
     * <p><b>Kein {@code Art.GEZAEHLT}</b>, und das ist das heutige Bild: „Nach 1
     * Sekunden" waere falsch, kommt aber nicht vor, weil {@code DAUER} fest auf drei
     * Sekunden steht. Eine erfundene Einzahlform waere eine Aenderung am Spielbild, die
     * niemand bestellt hat.
     */
    static List<Component> wartezeitZeilen(Sprache sprache, long sekunden, String ziel) {
        return sprache.bau(ReiseSatz.WARTEZEIT, 1L,
                Einsatz.von("sekunden", String.valueOf(sekunden)).mit("ziel", ziel));
    }

    /** Der Satz zu einem {@link Abbruchgrund} - EINE Stelle fuer beide Ereignisse. */
    static List<Component> abbruchZeilen(Sprache sprache, Abbruchgrund grund,
                                         String ziel) {
        return sprache.bau(switch (grund) {
            case BEWEGT -> ReiseSatz.ABBRUCH_BEWEGT;
            case SCHADEN -> ReiseSatz.ABBRUCH_SCHADEN;
        }, 1L, Einsatz.von("ziel", ziel));
    }

    // --- Die Sendewege: genau EIN Leser, und der reist ------------------------
    //
    // Warum ueberhaupt ein eigener Sendeweg, steht in Reise: Der Name im Satz kann einem
    // ANDEREN Spieler gehoeren, der selbst nichts liest. Nur mit diesem Griff kann
    // AufrufstelleTest 34q zwei getrennte Mitschriften fuehren und festhalten, dass
    // GENAU EINER liest - und zwar der, der reist.

    static void sendeWartezeit(Sprache sprache, Player spieler, long sekunden,
                               String ziel) {
        wartezeitZeilen(sprache, sekunden, ziel).forEach(spieler::sendMessage);
    }

    static void sendeAbbruch(Sprache sprache, Player spieler, Abbruchgrund grund,
                             String ziel) {
        abbruchZeilen(sprache, grund, ziel).forEach(spieler::sendMessage);
    }
}
