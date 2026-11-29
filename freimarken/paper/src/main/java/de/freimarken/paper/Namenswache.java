package de.freimarken.paper;

import de.freimarken.kern.Namensablage;
import de.freimarken.kern.Namenseintrag;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Traegt bei jedem Beitritt den Namen des Spielers ein (Schritt 17, Plan 12b.6).
 *
 * <p><b>Ohne diese Klasse bleibt die Tabelle {@code spielernamen} leer</b>, und die
 * Spielerseite zeigte in jeder Liste nur Kennungen. Das Plugin selbst liest die Namen
 * nie - darum faellt eine fehlende Wache hier im Spiel nicht auf, sondern erst auf der
 * Seite.
 *
 * <p><b>Drei Wege fuehren einen Namen herein</b>, und die zwei letzten gibt es wegen der
 * Bannliste: Ein gebannter Spieler wird schon an der Tuer abgewiesen
 * ({@link Strafwache#beimAnmelden}) und erreicht den Beitritt nie.
 *
 * <ol>
 *   <li>{@link #beimBeitritt} - jedes Mal, der letzte Beitritt gewinnt.</li>
 *   <li>{@link #beimAnmeldeversuch} - NUR wenn die Anmeldung im Vorab-Ereignis mit
 *       {@code KICK_BANNED} abgewiesen wurde. Ohne diesen Weg stuende ein Gebannter,
 *       der sich umbenennt, fuer immer unter dem Namen auf der Bannliste, den er
 *       abgelegt hat - und den vielleicht schon ein anderer traegt. Im Plugin setzt das
 *       nur die {@link Strafwache} (Plugin-Bann); ein Nachbarplugin, das mit
 *       {@code KICK_BANNED} abweist, zaehlt mit - das Ergebnis sagt nicht, wer es
 *       gesetzt hat. Ein Bann allein in {@code banned-players.json} (Zugangslisten
 *       des Managers, {@code /ban}) schreibt KEINE Zeile: Paper prueft ihn erst nach
 *       diesem Ereignis. Die Bannliste der Seite zeigt ohnehin nur Plugin-Strafen.</li>
 *   <li>{@link #trageNach} - einmal beim Start, aus dem Namensspeicher des Servers, fuer
 *       jeden, der noch KEINE Zeile hat. Das deckt alle, die seit dem Einspielen der
 *       Tabelle nicht mehr da waren, allen voran die Altbanne.</li>
 * </ol>
 *
 * <p><b>{@link EventPriority#MONITOR}</b>, wie bei {@link Meldewache} und
 * {@link Bonuswache}: Das Eintragen ist eine FOLGE und keine Bedingung. Ein Fehler hier
 * darf keinen Beitritt abbrechen - und beim Anmeldeversuch muss das Ergebnis der Tuer
 * schon feststehen, wenn gefragt wird, ob gebannt abgewiesen wurde.
 *
 * <p><b>Im Hauptfaden, ein Schreibzugriff je Beitritt</b> auf den Hauptschluessel -
 * dieselbe Linie wie bei {@link Meldewache} und {@link Rangwache}: Bei zwanzig Spielern
 * an einer Datenbank im selben Netz lohnt dafuer kein zweiter Faden, und alle anderen
 * Beitrittswachen fragen ihre Ablage ebenso. Der Anmeldeversuch kommt dagegen im
 * NETZFADEN an und reicht das Schreiben darum ueber {@link Hauptfaden} weiter: Das
 * Plugin hat EINE Verbindung, und ein Schreibzug aus dem Netzfaden landete womoeglich
 * mitten in einer offenen Transaktion des Hauptfadens.
 *
 * <p><b>Warum NICHT in der Ankunftswache</b>: Jede Wache dieses Plugins traegt genau eine
 * Aufgabe (siehe {@link Anmeldewache}). Der Name ist eine dritte Sache mit eigener
 * Ablage.
 */
final class Namenswache implements Listener {

    /** Die Uhr - als Naht, damit eine Probe einen festen Zeitpunkt hereingeben kann. */
    interface Uhr {
        Instant jetzt();
    }

    /**
     * Der Weg in den Hauptfaden - im Betrieb {@code getScheduler().runTask}, in einer
     * Probe eine Liste, die mitschreibt und erst auf Zuruf ausfuehrt.
     */
    interface Hauptfaden {
        void spaeter(Runnable tat);
    }

    private final Namensablage ablage;
    private final Uhr uhr;
    private final Logger protokoll;
    private final Hauptfaden hauptfaden;

    Namenswache(Namensablage ablage, Uhr uhr, Logger protokoll, Hauptfaden hauptfaden) {
        if (ablage == null || uhr == null || protokoll == null || hauptfaden == null) {
            throw new IllegalArgumentException("Die Namenswache braucht die Ablage, eine"
                    + " Uhr, das Protokoll und den Weg in den Hauptfaden");
        }
        this.ablage = ablage;
        this.uhr = uhr;
        this.protokoll = protokoll;
        this.hauptfaden = hauptfaden;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        merke(ereignis.getPlayer());
    }

    /**
     * Der Anmeldeversuch - nur Verdrahtung.
     *
     * <p>Die Entscheidung steht in {@link #nachAnmeldeversuch}, weil sich
     * {@code AsyncPlayerPreLoginEvent} ohne laufenden Server nicht bauen laesst
     * (gemessen: es fragt {@code Server.createProfile}). Dass dieser Zweig sie ruft,
     * haelt Tafel 31el in {@code GrenzeTest}.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimAnmeldeversuch(AsyncPlayerPreLoginEvent ereignis) {
        nachAnmeldeversuch(ereignis.getLoginResult(), ereignis.getUniqueId(),
                ereignis.getName());
    }

    /**
     * Merkt sich den Namen eines GEBANNTEN Anmeldeversuchs - im Hauptfaden.
     *
     * <p><b>Nur {@code KICK_BANNED}</b>: Den Namen braucht die Bannliste, und dort
     * steht nur, wen die {@link Strafwache} an der Tuer abweist - mit
     * {@code KICK_BANNED}. Wer nur an der Whitelist oder am vollen Server scheitert, war
     * womoeglich nie Spieler hier; sein Name gehoert nicht in die Tabelle. Gefragt wird
     * nur das Ergebnis und nicht, wer es gesetzt hat: Weist ein Nachbarplugin mit
     * {@code KICK_BANNED} ab, wird der Name ebenso eingetragen.
     *
     * <p>Eine zugelassene Anmeldung schreibt hier nichts: Sie kommt beim Beitritt an,
     * und dort steht der Name ohnehin. Zweimal zu schreiben hiesse, den Zeitpunkt
     * vor dem Beitritt festzuhalten, der gleich danach ueberschrieben wird.
     */
    void nachAnmeldeversuch(AsyncPlayerPreLoginEvent.Result ergebnis, UUID kennung,
            String name) {
        if (ergebnis != AsyncPlayerPreLoginEvent.Result.KICK_BANNED) {
            return;
        }
        hauptfaden.spaeter(() -> merke(kennung, name));
    }

    /**
     * Traegt einmal beim Start nach, wen der Server kennt und die Tabelle nicht.
     *
     * <p><b>Vorhandene Zeilen bleiben unberuehrt</b> ({@link Namensablage#schreibeWennNeu}):
     * Eine Zeile aus einem Beitritt kennt den heutigen Namen, der Namensspeicher des
     * Servers womoeglich nur einen alten.
     *
     * <p><b>Der Zeitpunkt ist der letzte Besuch</b> ({@code getLastSeen}), wenn der Server
     * ihn kennt, sonst JETZT. Ein erfundenes "jetzt" fuer einen, der seit einem Jahr weg
     * ist, schoebe ihn beim Nachschlagen eines doppelten Namens vor den heutigen Traeger.
     *
     * <p><b>Ein Spieler ohne Namen wird uebergangen</b> - der Server kennt die Kennung
     * aus einer Spielerdatei, aber keinen Namen dazu. Ein ungueltiger Name ebenso. Bricht
     * die Ablage, endet das Nachtragen mit EINER Zeile statt einer je Spieler: Ist die
     * Datenbank weg, waere jede weitere Zeile dieselbe.
     *
     * @return wie viele Namen neu eingetragen wurden
     */
    int trageNach(Collection<? extends OfflinePlayer> bekannte) {
        if (bekannte == null) {
            return 0;
        }
        int neu = 0;
        int schonDa = 0;
        int ohneNamen = 0;
        for (OfflinePlayer einer : bekannte) {
            String name = einer != null ? einer.getName() : null;
            if (name == null) {
                ohneNamen++;
                continue;
            }
            long gesehen = einer.getLastSeen();
            Instant zuletzt = gesehen > 0L ? Instant.ofEpochMilli(gesehen) : uhr.jetzt();
            Namenseintrag eintrag;
            try {
                eintrag = new Namenseintrag(einer.getUniqueId(), name, zuletzt);
            } catch (IllegalArgumentException ungueltig) {
                ohneNamen++;
                continue;
            }
            try {
                if (ablage.schreibeWennNeu(eintrag)) {
                    neu++;
                } else {
                    schonDa++;
                }
            } catch (RuntimeException fehler) {
                protokoll.warning("Das Nachtragen der Spielernamen ist abgebrochen, nach "
                        + neu + " neuen von " + bekannte.size() + " bekannten Spielern: "
                        + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                        + ". Der naechste Start versucht es wieder; bis dahin zeigt die"
                        + " Spielerseite fuer die uebrigen die Kennung.");
                return neu;
            }
        }
        protokoll.info("Spielernamen nachgetragen: " + neu + " neu, " + schonDa
                + " schon eingetragen, " + ohneNamen + " ohne gueltigen Namen - von "
                + bekannte.size() + " Spielern, die der Server kennt.");
        return neu;
    }

    /** Schreibt Namen und Zeitpunkt eines Spielers, der gerade beitritt. */
    void merke(Player spieler) {
        if (spieler == null) {
            return;
        }
        merke(spieler.getUniqueId(), spieler.getName());
    }

    /**
     * Schreibt Namen und Zeitpunkt - und faengt jeden Fehler.
     *
     * <p><b>Gefangen und nicht durchgereicht</b>: Der Beitritt soll durchgehen, auch wenn
     * die Datenbank gerade nicht antwortet; der naechste Beitritt schreibt den Namen
     * ohnehin neu. Die Zeile nennt den TYP des Fehlers - sonst saehe ein Programmfehler
     * hier aus wie ein Datenbankausfall, und der Betreiber suchte an der falschen Stelle.
     */
    private void merke(UUID kennung, String name) {
        try {
            ablage.schreibe(new Namenseintrag(kennung, name, uhr.jetzt()));
        } catch (RuntimeException fehler) {
            protokoll.warning("Der Name von " + name + " ist nicht"
                    + " eingetragen: " + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage() + ". Die Spielerseite zeigt bis zum naechsten"
                    + " Beitritt den alten Namen oder die Kennung.");
        }
    }
}
