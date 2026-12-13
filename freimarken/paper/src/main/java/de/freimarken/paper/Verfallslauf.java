package de.freimarken.paper;

import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Tagesgrenze;
import de.freimarken.kern.Verfallsregel;
import de.freimarken.kern.Wirtschaftsstand;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Der Verfall der Geisterstaedte - und die Warnungen davor [Plan 16, Teil E5].
 *
 * <p>Zwei Wege zur selben Rechnung, und beide braucht es:
 * <ul>
 *   <li><b>Der taegliche Lauf</b> setzt faellige Staedte auf {@code VERFALLEN}. Er muss
 *       laufen, ob jemand angemeldet ist oder nicht - eine Geisterstadt wird gerade
 *       dadurch zu einer, dass niemand kommt.</li>
 *   <li><b>Der Beitritt</b> warnt den Stadtbesitzer. Er muss am Beitritt haengen, weil
 *       ein abwesender Besitzer sonst nie erfaehrt, dass seine Stadt abzulaufen
 *       droht.</li>
 * </ul>
 *
 * <p><b>Die Warnung wird NICHT gezaehlt und nicht gespeichert</b>, und das ist die
 * tragende Entscheidung dieser Klasse - die Begruendung steht ausfuehrlich bei
 * {@link Verfallsregel}. Kurz: Zwei Warnungen sind zwei STUFEN und nicht zwei
 * verschickte Nachrichten. Wer sich anmeldet, waehrend seine Stadt in einer Stufe steht,
 * liest sie; wer nichts tut, liest sie beim naechsten Mal wieder. Ein Zaehler an der
 * Stadtzeile waere eine zweite Wahrheit ueber "schon gewarnt", er stuende falsch, sobald
 * eine Nachricht verloren geht, und er machte aus einem Besuch keine Entwarnung.
 *
 * <p><b>Kein eigener Zeitgeber</b>, wie bei {@link Mietwache} und {@link Truhenlauf}:
 * {@link Spielzeitwache} stellt den Minutentakt schon. Davor sitzt der BILLIGE VORTEST
 * {@link #zuletzt} - der Takt schlaegt 1.440 Mal am Tag, und der Lauf geht ueber alle
 * Staedte einer Welt.
 */
final class Verfallslauf implements Listener {

    private final Freistadtbuch buch;
    private final String weltschluessel;
    private final Clock uhr;
    private final Wirtschaftsstand wirtschaft;
    private final Sprache sprache;
    private final Logger protokoll;

    /**
     * An welchem Tag der Lauf zuletzt DURCH war.
     *
     * <p>Nur im Arbeitsspeicher und absichtlich keine Spalte - dieselbe Bauart und
     * dieselbe Begruendung wie bei {@code Mietlauf.zuletzt}: Eine Spalte waere eine
     * zweite Wahrheit ueber "heute erledigt", und die erste steht ohnehin in
     * {@code parzellen.zustand}. Ein Lauf, der nach einem Neustart ein zweites Mal
     * laeuft, setzt denselben Zustand noch einmal - und {@code lasseVerfallen} schreibt
     * dann gar nicht.
     *
     * <p>Gesetzt erst nach einem STOERUNGSFREIEN Lauf: Sonst waere ein einzelner
     * Datenbankausfall ein ganzer Tag ohne Verfall.
     */
    private LocalDate zuletzt;

    /** Was nach einem Verfall die Ratsherren neu stellt [09.12.2026, E13] - sonst nichts. */
    private Runnable nachVerfall = () -> { };

    /**
     * Die verfallenen Staedte, deren Schmuck beim Verfall nicht zu raeumen war [43c] - mit
     * wachsendem Abstand ({@link Wachsabstand}) nachgeholt ({@link Freistadtbuch#raeumeVerfallsschmuck}), bis es gelingt. Nur im
     * Arbeitsspeicher: Nach einem Neustart bleibt das Raeumen vor dem Wecken [37d] das Netz.
     */
    private final Map<Long, Parzelle> schmuckOffen = new LinkedHashMap<>();

    /**
     * [43c-n] Der Abstand des Nachholens: Jeder Versuch liest und schreibt im Hauptfaden, und
     * ist die Datenbank stumm, wartet er bis zum Zeitlimit. Dieselbe Regel wie in der
     * Handelsklaerung ({@link Wachsabstand}).
     */
    private final Wachsabstand schmuckAbstand = new Wachsabstand();

    /** Den Ratsherren-Lauf hereingeben - einmal beim Start [E13]. */
    void nachVerfall(Runnable neu) {
        this.nachVerfall = neu == null ? () -> { } : neu;
    }

    Verfallslauf(Freistadtbuch buch, String weltschluessel, Clock uhr,
            Wirtschaftsstand wirtschaft, Sprache sprache, Logger protokoll) {
        if (buch == null) {
            throw new IllegalArgumentException("Ohne Freistadtbuch gibt es keine Stadt,"
                    + " die verfallen koennte - diese Klasse entsteht nur mit einem");
        }
        if (weltschluessel == null || weltschluessel.isBlank()) {
            throw new IllegalArgumentException("Ohne Weltschluessel findet der Lauf"
                    + " keine Staedte - und faende er keine, verfiele lautlos nie eine");
        }
        this.buch = buch;
        this.weltschluessel = weltschluessel;
        this.uhr = uhr;
        this.wirtschaft = wirtschaft;
        this.sprache = sprache;
        this.protokoll = protokoll;
    }

    /**
     * Der taegliche Durchgang - gerufen von {@link Spielzeitwache} je Taktschlag.
     *
     * <p><b>Klagt nur und wirft nicht</b>, wie jeder Mitfahrer des Taktes: Eine
     * Ausnahme von hier kostete die Spielzeit aller Spieler bis zum naechsten Neustart.
     *
     * @return wie viele Staedte in diesem Durchgang verfallen sind - fuer die Probe und
     *         fuer das Protokoll
     */
    int imTakt() {
        holeSchmuckNach();
        LocalDate heute = heute();
        if (heute.equals(zuletzt)) {
            return 0;
        }
        try {
            ZoneId zone = zone();
            int verfallen = 0;
            for (Parzelle stadt : buch.staedte(weltschluessel)) {
                if (buch.verfallsstand(stadt, heute, zone) != Verfallsregel.Stand.FAELLIG) {
                    continue;
                }
                // [R4, Messung M7] Die GEMESSENE Zeit ohne Besuch, aus besucht und dem Tag
                // dieses Laufs in der eingestellten Zone - dieselbe Rechnung wie die Frist.
                // Bis R4 stand hier die Schwelle: Eine Stadt, die 400 Tage leer stand (ein
                // Server, der Tage nicht lief, eine gesenkte Frist), hiess "seit 365 Tagen".
                long ohneBesuch = Verfallsregel.tageOhneBesuch(stadt, heute, zone);
                Freistadtbuch.Verfall verfall = buch.lasseVerfallen(stadt);
                if (verfall.geschrieben()) {
                    verfallen++;
                    protokoll.info("Freistadt " + stadt.name() + " ist VERFALLEN -"
                            + " seit " + ohneBesuch + " Tag(en) unbesucht und ohne"
                            + " Stadtbuerger. Sie behaelt Feld,"
                            + " Name und Guthaben; ihr Besitzer weckt sie durch"
                            + " Betreten.");
                    // Der Schmuck endet mit dem Verfall - liess er sich nicht raeumen,
                    // holt das Wecken es nach [37d]. Mit dem Fehlertyp: Ein
                    // Programmfehler darf nicht wie eine Netzstoerung aussehen.
                    verfall.schmuck().ifPresent(fehler -> {
                        schmuckOffen.put(stadt.id(), stadt);
                        protokoll.log(Level.WARNING,
                            "Freistadt " + stadt.name() + ": ihr Schmuck (Stadtbanner,"
                                    + " Kartenfarbe) liess sich beim Verfall nicht raeumen - "
                                    + fehler.getClass().getSimpleName() + ": "
                                    + fehler.getMessage() + ". Der Lauf versucht es mit"
                                    + " wachsendem Abstand erneut (Wachsabstand), bis dahin"
                                    + " zeigt die Karte ihn nicht."
                                    + " Bevor ihr Besitzer sie weckt, wird er noch einmal"
                                    + " geraeumt; gelingt das nicht, bleibt sie verfallen."
                                    + " In kosmetik_besitz: traeger = " + stadt.kasse()
                                    + ".",
                            fehler);
                    });
                }
            }
            if (verfallen > 0) { nachVerfall.run(); }
            // ERST JETZT gemerkt: Bei einer Stoerung soll der naechste Takt es erneut
            // versuchen, und nicht erst morgen.
            zuletzt = heute;
            return verfallen;
        } catch (RuntimeException fehler) {
            protokoll.log(Level.WARNING, "Der Verfallslauf ist in einen Fehler gelaufen."
                    + " Der naechste Takt versucht es erneut; faellt er laenger aus,"
                    + " bleiben Geisterstaedte stehen - verloren geht dabei nichts.",
                    fehler);
            return 0;
        }
    }

    /**
     * Holt das Raeumen des Schmucks nach, das beim Verfall warf [43c] - im Takt, auch nach
     * dem Tageslauf; nur fuer Staedte, bei denen es warf, also im Regelfall gar nichts.
     * [43c-n] Mit wachsendem Abstand ({@link Wachsabstand}): Bleibt ein Versuch vergeblich,
     * laesst der Takt 1, 2, 4, 8, dann hoechstens {@link Wachsabstand#HOECHSTENS} Takte aus.
     * Klagt nicht je Versuch: Die Warnung stand beim Verfall, das Gelingen steht als eine
     * Zeile im Protokoll, und erreicht der Abstand den Deckel, steht EINE Warnung mit dem
     * Fehlertyp da - ein dauerhafter Programmfehler laeuft nicht still weiter.
     */
    private void holeSchmuckNach() {
        if (schmuckOffen.isEmpty()) {
            schmuckAbstand.gelungen();
            return;
        }
        if (!schmuckAbstand.versuchen()) {
            return;
        }
        Throwable letzter = null;
        Iterator<Parzelle> offen = schmuckOffen.values().iterator();
        while (offen.hasNext()) {
            Parzelle stadt = offen.next();
            Optional<Throwable> wurf;
            try {
                wurf = buch.raeumeVerfallsschmuck(stadt);
            } catch (RuntimeException fehler) {
                wurf = Optional.of(fehler);
            }
            if (wurf.isPresent()) {
                letzter = wurf.get();
            } else {
                offen.remove();
                protokoll.info("Freistadt " + stadt.name() + ": ihr Schmuck ist nachtraeglich"
                        + " geraeumt (oder sie ist wach oder weg) - es steht nichts mehr aus.");
            }
        }
        if (letzter == null) {
            schmuckAbstand.gelungen();
        } else if (schmuckAbstand.vergeblich()) {
            protokoll.log(Level.WARNING, "Freistadt-Schmuck: das Nachholen bleibt vergeblich"
                    + " (offen: " + schmuckOffen.size() + ") - "
                    + letzter.getClass().getSimpleName() + ": " + letzter.getMessage()
                    + ". Der Lauf versucht es weiter, ab jetzt alle "
                    + (Wachsabstand.HOECHSTENS + 1) + " Takte.", letzter);
        }
    }

    /**
     * Warnt den Stadtbesitzer beim Beitritt - oder sagt ihm, dass es zu spaet ist.
     *
     * <p>{@link EventPriority#MONITOR}, wie bei {@link Bonuswache} und aus demselben
     * Grund: Die Warnung ist eine FOLGE des Beitritts und keine Bedingung dafuer.
     *
     * <p><b>Nur seine EIGENEN Staedte</b>, und zwar alle: Wer drei hat, liest drei
     * Zeilen. Ein Mitbauer bekommt nichts - er wurde zum Bauen eingetragen, nicht zum
     * Erhalten, und er kann die Stadt auch nicht wecken.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        Player spieler = ereignis.getPlayer();
        try {
            LocalDate heute = heute();
            ZoneId zone = zone();
            for (Parzelle stadt : buch.staedte(weltschluessel)) {
                if (!stadt.gehoert(spieler.getUniqueId())) {
                    continue;
                }
                Verfallsregel.Stand stand = buch.verfallsstand(stadt, heute, zone);
                if (stand == Verfallsregel.Stand.AKTIV) {
                    continue;
                }
                Freistadttext.verfallszeilen(sprache, stadt.name(), stand,
                                buch.resttage(stadt, heute, zone))
                        .forEach(spieler::sendMessage);
            }
        } catch (RuntimeException fehler) {
            // GEFANGEN: Ein Wurf aus einem Beitrittszweig liesse den Spieler ohne
            // Begruendung in einer halb eingerichteten Sitzung zurueck. Eine verpasste
            // Warnung kostet ihn dagegen nichts - er bekommt sie beim naechsten Mal.
            protokoll.log(Level.WARNING, "Die Verfallswarnung an " + spieler.getName()
                    + " liess sich nicht bauen. Er bekommt sie beim naechsten"
                    + " Beitritt.", fehler);
        }
    }

    /**
     * Der heutige Tag unter der eingestellten Zone.
     *
     * <p>Die Zone wird beim GEBRAUCH geholt und nie in ein Feld kopiert - dieselbe Zeile
     * wie in {@code Tagesbonus} und {@code Besuchslauf}. Ein Feld haette den Stand des
     * Serverstarts, und ein Neuladen von {@code zeit.zone} wirkte nie.
     */
    private LocalDate heute() {
        return Tagesgrenze.tagVon(uhr.instant(), zone());
    }

    private ZoneId zone() {
        return wirtschaft.werte().zeit().zone();
    }
}
