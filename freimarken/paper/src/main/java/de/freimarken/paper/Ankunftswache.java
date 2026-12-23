package de.freimarken.paper;

import com.destroystokyo.paper.event.player.PlayerSetSpawnEvent;
import io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import de.freimarken.kern.Kasse;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

/**
 * Wer wo ankommt - und in welchem Spielmodus.
 *
 * <p>Zwei kleine Aufgaben, die derselben Frage gehoeren: Was gilt fuer einen Spieler, der
 * gerade irgendwo auftaucht?
 *
 * <p><b>Ankommen.</b> Ein neuer Spieler landet im Erscheinungspunkt der Respawn-Welt des
 * Servers, und die setzt das Plugin beim Start auf Altfurt - dafuer braucht es keinen
 * Zuhoerer. Was es braucht, ist der Fall daneben: Wer in einer Welt ausgeloggt war, die es
 * nicht mehr gibt, bekommt von Paper hart {@code minecraft:overworld} eingesetzt - mit den
 * ALTEN Koordinaten. Dann steht er irgendwo in der Hauptwelt des Servers.
 * {@code PlayerJoinEvent} kaeme dafuer zu spaet (er ist dann schon dort), und
 * {@code PlayerLoginEvent} hat keinen Ortssetzer. Bleibt dieses eine Ereignis.
 *
 * <p><b>Spielmodus.</b> Minecraft kennt keinen Spielmodus je Welt. Die Tabelle in Plan
 * Abschnitt 4 fuehrt Altfurt als Abenteuer und alle uebrigen als Ueberleben; gesetzt wird
 * er deshalb beim Betreten - und nur dann, wenn er abweicht, denn jedes Setzen raeumt das
 * Flugrecht ab.
 *
 * <p><b>Sterben.</b> Kein eigener Spawnpunkt im Bett [entschieden 02.11.2026] - wer
 * stirbt, erscheint immer in Altfurt. Dafuer braucht es zwei Haken, nicht einen:
 * {@code setRespawnWorld} wirkt nur im Standardzweig, und ein Spawnpunkt aus Bett, Anker
 * oder {@code /spawnpoint} gewinnt davor. Der erste Haken verhindert, dass einer gesetzt
 * wird; der zweite biegt um, was trotzdem gesetzt wurde. Der zweite allein waere auch
 * genug - aber dann sagte das Spiel beim Schlafen weiterhin „Respawn point set", und das
 * waere eine Luege.
 */
final class Ankunftswache implements Listener {

    /** Wer nie umgestellt wird - Baumeister und Betreiber. */
    static final String RECHT_SPIELMODUS_FREI = "freimarken.spielmodus.frei";

    /**
     * Wer trotz der Sperre einen Spawnpunkt setzen darf.
     *
     * <p>Oeffnet allein den Zweig {@code COMMAND}, also {@code /spawnpoint}. Bett und
     * Anker bleiben auch damit gesperrt: Sie sind kein Werkzeug des Betreibers, sondern
     * eine Spielmechanik, und die ist hier abgeschaltet.
     */
    static final String RECHT_SPAWNPUNKT_SETZEN = "freimarken.spawnpunkt.setzen";

    private final World ankunftswelt;
    private final Map<String, Weltangabe> nachSchluessel;
    private final Kasse kasse;
    private final Logger protokoll;
    private final Nachher nachher;

    /**
     * Die Saetze dieses Plugins - verdrahtet, bevor der erste Satz umzieht.
     *
     * <p>Warum alle elf Sender dieses Feld in EINEM Zug bekommen und nicht je
     * Bauschritt, steht dort, wo sie gebaut werden: {@code FreimarkenPlugin.onEnable}.
     */
    private final Sprache sprache;

    /**
     * @param nachSchluessel die Weltangaben unter dem SCHLUESSELTEXT ihrer Welt, etwa
     *                       {@code freimarken:altfurt} - nicht unter dem Namen aus der
     *                       Datei. Sonst traegt eine Hauptwelt, die zufaellig
     *                       {@code altfurt} heisst, Altfurts Spielmodus.
     * @param kasse          um das Konto beim ersten Beitritt zu eroeffnen
     */
    Ankunftswache(World ankunftswelt, Map<String, Weltangabe> nachSchluessel, Kasse kasse,
                  Logger protokoll, Sprache sprache, Nachher nachher) {
        this.sprache = sprache;
        this.ankunftswelt = ankunftswelt;
        this.nachSchluessel = nachSchluessel;
        this.kasse = kasse;
        this.protokoll = protokoll;
        this.nachher = nachher;
    }

    /**
     * Etwas einen Tick spaeter tun - im Hauptfaden.
     *
     * <p><b>Warum ein Tick und nicht gleich</b> [25.11.2026]: Die Rechte eines
     * Spielers setzt {@link Rangwache} selbst erst beim Beitritt
     * ({@code PlayerJoinEvent}, {@code MONITOR}). Zwei Zuhoerer auf derselben
     * Stufe laufen in unbestimmter Reihenfolge; wer vorher fragt, sieht die
     * Rechtemenge von GESTERN. Ein Tick spaeter sind alle Zuhoerer durch - ohne
     * dass diese Wache etwas ueber jene wissen muss.
     *
     * <p>Als Schnittstelle und nicht als {@code Plugin}-Feld: In einer Probe
     * laeuft es sofort, und damit laeuft die Rettung dort ueberhaupt.
     */
    interface Nachher {
        void gleichDanach(Runnable was);
    }

    /**
     * Holt zurueck, wen Paper in eine fremde Welt gesetzt hat.
     *
     * <p>Laeuft in einem anderen Faden, noch vor dem Beitritt. Deshalb steht hier
     * <b>keine</b> Standprobe: Sie liest Bloecke, und das heisst Chunks laden - von einem
     * fremden Faden aus ist das nicht erlaubt. Der Erscheinungspunkt der Ankunftswelt
     * genuegt; er ist derselbe Ort, an dem auch jeder Neue landet, und wenn der nicht
     * taugt, sagt das die Startmeldung.
     */
    @EventHandler
    public void beimErscheinen(AsyncPlayerSpawnLocationEvent ereignis) {
        World war = ereignis.getSpawnLocation().getWorld();
        if (war != null && nachSchluessel.containsKey(war.key().asString())) {
            return;
        }
        ereignis.setSpawnLocation(ankunftswelt.getSpawnLocation());
        protokoll.info("Ein Spieler sollte in "
                + (war == null ? "einer unbekannten Welt" : war.key().asString())
                + " erscheinen - das gehoert nicht zum Freimarkenbund. Umgeleitet nach "
                + ankunftswelt.key().asString() + ".");
    }

    /**
     * Verhindert, dass ein Bett oder ein Anker einen Spawnpunkt setzt.
     *
     * <p>Geschlafen werden darf weiter - gesperrt ist nur das Setzen des Punktes. Die
     * Vanilla-Meldung wird ausdruecklich abgeschaltet und durch eine eigene ersetzt: Ohne
     * das stuende „Respawn point set" da, waehrend keiner gesetzt wurde, und beim
     * naechsten Tod waere der Spieler verwundert statt vorbereitet.
     *
     * <p>{@code UNKNOWN} gilt als gesperrt, nicht als erlaubt. Was sich nicht zuordnen
     * laesst, soll keinen Spawnpunkt setzen - und wenn eine kuenftige
     * Minecraft-Fassung einen neuen Weg bringt, faellt er hierher und nicht durch.
     */
    @EventHandler(ignoreCancelled = true)
    public void beimSpawnpunktSetzen(PlayerSetSpawnEvent ereignis) {
        if (!gesperrt(ereignis)) {
            return;
        }
        ereignis.setCancelled(true);
        ereignis.setNotifyPlayer(false);
        if (ereignis.getCause() == PlayerSetSpawnEvent.Cause.BED
                || ereignis.getCause() == PlayerSetSpawnEvent.Cause.RESPAWN_ANCHOR) {
            keinSpawnpunktZeilen(sprache).forEach(ereignis.getPlayer()::sendMessage);
        }
    }

    private boolean gesperrt(PlayerSetSpawnEvent ereignis) {
        return switch (ereignis.getCause()) {
            case BED, RESPAWN_ANCHOR, UNKNOWN -> true;
            case COMMAND -> !ereignis.getPlayer().hasPermission(RECHT_SPAWNPUNKT_SETZEN);
            // PLAYER_RESPAWN raeumt beim Erscheinen auf, PLUGIN ist unser eigener Weg.
            case PLAYER_RESPAWN, PLUGIN -> false;
        };
    }

    /**
     * Wer stirbt, erscheint in Altfurt - unabhaengig davon, wo er gestorben ist.
     *
     * <p>Nur beim Tod. {@code END_PORTAL} ist ebenfalls ein Erscheinen, gehoert aber dem
     * Ende: Wer durch das Rueckportal geht, will aus dem Ende heraus und nicht nach
     * Altfurt. Ein Filter, der das verwechselt, ist der belegte Fehler solcher Zuhoerer.
     *
     * <p>Hier laeuft die Standprobe, anders als in {@link #beimErscheinen}: Dieses
     * Ereignis kommt im Hauptfaden, Bloecke zu lesen ist also erlaubt.
     */
    @EventHandler
    public void beimErscheinenNachTod(PlayerRespawnEvent ereignis) {
        if (ereignis.getRespawnReason() != PlayerRespawnEvent.RespawnReason.DEATH) {
            return;
        }
        Location spawn = ankunftswelt.getSpawnLocation();
        // Altfurt hat kein Ankunftshaus - hier gilt immer die Suche.
        var platz = Ankunftspunkt.fuer(ankunftswelt, ort -> false);
        if (platz.isEmpty()) {
            protokoll.warning("Am Erscheinungspunkt von " + ankunftswelt.key().asString()
                    + " ist kein Platz zum Stehen - ein Toter erscheint trotzdem dort,"
                    + " weil es keinen besseren Ort gibt. /setworldspawn setzen.");
            ereignis.setRespawnLocation(spawn);
            return;
        }
        ereignis.setRespawnLocation(platz.get());
    }

    @EventHandler
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        eroeffneKonto(ereignis.getPlayer());
        richteSpielmodus(ereignis.getPlayer());
        Player wer = ereignis.getPlayer();
        nachher.gleichDanach(() -> holeHeim(wer));
    }

    /**
     * Holt heim, wer in einer Welt steht, die ihm nicht mehr offensteht.
     *
     * <p><b>Der Fall, den {@link Zutrittsregel} allein nicht abdeckt</b>
     * [25.11.2026]: Jene sitzt in {@link Reise} und sieht jeden Weg DORTHIN. Wer
     * aber in der Vogtei abgemeldet hat und seine Mitgliedschaft verliert, reist
     * nicht - er ist schon da. Dasselbe gilt, wenn ein Betreiber einer Welt
     * nachtraeglich {@code premium: true} oder {@code ab-rang:} gibt: Alle, die
     * gerade drin stehen, duerften bleiben.
     *
     * <p>Nicht in {@link #beimErscheinen}, obwohl das der frueheste Haken waere:
     * Der laeuft VOR dem Beitritt und in einem anderen Faden, und die Rechte
     * stehen dort noch nicht. Eine Welt zu laden kostet hier nichts - alle
     * eigenen Welten stehen seit dem Start.
     */
    void holeHeim(Player wer) {
        if (!wer.isOnline()) {
            return;
        }
        World welt = wer.getWorld();
        if (welt.equals(ankunftswelt)) {
            return;
        }
        Weltangabe angabe = nachSchluessel.get(welt.key().asString());
        var absage = Zutrittsregel.pruefe(angabe, wer::hasPermission);
        if (absage.isEmpty()) {
            return;
        }
        wer.teleportAsync(ankunftswelt.getSpawnLocation(),
                org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.PLUGIN);
        // Die ANZEIGENAMEN der beiden Welten [37d] - nicht der Schluessel mit Namensraum
        // ("minecraft:vogtei"), den der Spieler nie getippt hat. Das Protokoll darunter
        // behaelt den Schluessel: Dort sucht ihn der Betreiber.
        heimgeholtZeilen(sprache, weltanzeige(angabe, welt.key().asString()),
                weltanzeige(nachSchluessel.get(ankunftswelt.key().asString()),
                        ankunftswelt.key().asString())).forEach(wer::sendMessage);
        protokoll.info(wer.getName() + " stand in " + welt.key().asString()
                + ", durfte dort aber nicht mehr sein (" + absage.get().grund()
                + ") - heimgeholt nach " + ankunftswelt.key().asString() + ".");
    }

    /**
     * Eroeffnet das Konto beim ersten Beitritt.
     *
     * <p>Bei jedem Beitritt gerufen und nur beim ersten wirksam. Der Grund steht in
     * {@link Kasse#eroeffne}: Ohne einen festen Zeitpunkt kaeme das Startguthaben bei
     * jedem Blick neu aus der Einstellungsdatei, und ein geaenderter Wert dort aenderte
     * rueckwirkend das Guthaben jedes Spielers, der noch nichts gekauft hat.
     */
    private void eroeffneKonto(Player spieler) {
        if (kasse.eroeffne(spieler.getUniqueId())) {
            protokoll.info("Konto eroeffnet fuer " + spieler.getName() + " ("
                    + spieler.getUniqueId() + ").");
        }
    }

    @EventHandler
    public void beimWeltwechsel(PlayerChangedWorldEvent ereignis) {
        richteSpielmodus(ereignis.getPlayer());
    }

    /**
     * Setzt den Spielmodus der Welt - wenn er abweicht und der Spieler nicht frei ist.
     *
     * <p>Die Ausnahme per Recht ist Pflicht, nicht Hoeflichkeit: Ohne sie wuerde ein
     * Baumeister im Kreativmodus beim Betreten Altfurts mitten im Bauen auf Abenteuer
     * heruntergestuft.
     */
    private void richteSpielmodus(Player spieler) {
        if (spieler.hasPermission(RECHT_SPIELMODUS_FREI)) {
            return;
        }
        Weltangabe angabe = nachSchluessel.get(spieler.getWorld().key().asString());
        if (angabe == null || spieler.getGameMode() == angabe.spielmodus()) {
            return;
        }
        spieler.setGameMode(angabe.spielmodus());
        if (angabe.spielmodus() == GameMode.ADVENTURE) {
            abenteuerZeilen(sprache).forEach(spieler::sendMessage);
        }
    }

    // --- Die Naht: zwei Saetze, ohne Player und ohne Bukkit --------------------

    /**
     * Ein Bett oder ein Anker hat keinen Spawnpunkt gesetzt - und sagt es.
     *
     * <p>Der EINZIGE Hinweis an dieser Stelle, denn der Zweig darueber schaltet die
     * Vanilla-Meldung ausdruecklich ab ({@code setNotifyPlayer(false)}). Faellt dieser
     * Satz weg, tut ein Bett scheinbar nichts - darum ist er in {@link WacheSatz} ein
     * Satz, der nicht leer sein darf.
     *
     * <p>Gemessen genau EINE Chatzeile: Der Wortlaut stand im Quelltext ueber drei
     * Zeilen, mit {@code +} zusammengesetzt, und trug dabei kein {@code \n} - ein
     * Umbruch im Quelltext ist keiner im Chat. Dass es eine bleibt, haelt
     * {@code SendewegTest} 33ak.
     */
    static List<Component> heimgeholtZeilen(Sprache sprache, String welt,
                                           String ziel) {
        return sprache.bau(WacheSatz.ANKUNFT_HEIMGEHOLT, 1L,
                Einsatz.von("welt", welt).mit("ziel", ziel));
    }

    static List<Component> keinSpawnpunktZeilen(Sprache sprache) {
        return sprache.bau(WacheSatz.ANKUNFT_KEIN_SPAWNPUNKT, 1L, Einsatz.keine());
    }

    /**
     * Wie eine Welt in einem Satz an den Spieler heisst [37d] - ihr
     * {@code welten.<welt>.anzeigename}, sonst ihr Schluessel aus der {@code config.yml}.
     *
     * <p>Ohne Angabe (eine Welt, die nicht unter {@code welten:} steht) der Weltschluessel
     * OHNE Namensraum: {@code minecraft:vogtei} wird {@code vogtei}, der Name, unter dem
     * der Spieler sie mit {@code /warp} erreicht.
     */
    static String weltanzeige(Weltangabe angabe, String weltschluessel) {
        if (angabe != null) {
            return angabe.anzeige();
        }
        return weltschluessel.substring(weltschluessel.indexOf(':') + 1);
    }

    /**
     * Die betretene Welt ist Abenteuer - was dort gilt und wo gebaut wird.
     *
     * <p>Nur in DIESE Richtung: Der Weg zurueck nach Ueberleben sagt nichts, weil dort
     * nichts verboten wird. Heute trifft das allein Altfurt; welche Welten Abenteuer
     * sind, steht in der {@code config.yml} und nicht hier.
     *
     * <p>Ebenfalls genau eine Chatzeile, aus zwei Quellzeilen zusammengesetzt - und
     * derselbe Empfaengertyp, dieselbe Farbe und dieselbe Signatur wie
     * {@link #keinSpawnpunktZeilen}. Darum sind die zwei vertauschbar, und darum paart
     * {@code GrenzeTest} 31s jeden Anlass mit dem Satz, den er waehlt.
     */
    static List<Component> abenteuerZeilen(Sprache sprache) {
        return sprache.bau(WacheSatz.ANKUNFT_ABENTEUER, 1L, Einsatz.keine());
    }
}
