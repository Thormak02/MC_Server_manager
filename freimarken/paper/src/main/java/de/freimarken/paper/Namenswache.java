package de.freimarken.paper;

import de.freimarken.kern.Namensablage;
import de.freimarken.kern.Namenseintrag;
import java.time.Instant;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Traegt bei jedem Beitritt den Namen des Spielers ein (Schritt 17, Plan 12b.6).
 *
 * <p><b>Ohne diese Klasse bleibt die Tabelle {@code spielernamen} leer</b>, und die
 * Spielerseite zeigte in jeder Liste nur Kennungen. Das Plugin selbst liest die Namen
 * nie - darum faellt eine fehlende Wache hier im Spiel nicht auf, sondern erst auf der
 * Seite.
 *
 * <p><b>{@link EventPriority#MONITOR}</b>, wie bei {@link Meldewache} und
 * {@link Bonuswache}: Das Eintragen ist eine FOLGE des Beitritts und keine Bedingung
 * dafuer. Ein Fehler hier darf keinen Beitritt abbrechen.
 *
 * <p><b>Im Hauptfaden, ein Schreibzugriff je Beitritt</b> auf den Hauptschluessel -
 * dieselbe Linie wie bei {@link Meldewache} und {@link Rangwache}: Bei zwanzig Spielern
 * an einer Datenbank im selben Netz lohnt dafuer kein zweiter Faden, und alle anderen
 * Beitrittswachen fragen ihre Ablage ebenso.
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

    private final Namensablage ablage;
    private final Uhr uhr;
    private final Logger protokoll;

    Namenswache(Namensablage ablage, Uhr uhr, Logger protokoll) {
        if (ablage == null || uhr == null || protokoll == null) {
            throw new IllegalArgumentException("Die Namenswache braucht die Ablage, eine"
                    + " Uhr und das Protokoll");
        }
        this.ablage = ablage;
        this.uhr = uhr;
        this.protokoll = protokoll;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        merke(ereignis.getPlayer());
    }

    /**
     * Schreibt Namen und Zeitpunkt - und faengt jeden Fehler.
     *
     * <p><b>Gefangen und nicht durchgereicht</b>: Der Beitritt soll durchgehen, auch wenn
     * die Datenbank gerade nicht antwortet; der naechste Beitritt schreibt den Namen
     * ohnehin neu. Die Zeile nennt den TYP des Fehlers - sonst saehe ein Programmfehler
     * hier aus wie ein Datenbankausfall, und der Betreiber suchte an der falschen Stelle.
     */
    void merke(Player spieler) {
        if (spieler == null) {
            return;
        }
        try {
            ablage.schreibe(new Namenseintrag(spieler.getUniqueId(), spieler.getName(),
                    uhr.jetzt()));
        } catch (RuntimeException fehler) {
            protokoll.warning("Der Name von " + spieler.getName() + " ist nicht"
                    + " eingetragen: " + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage() + ". Die Spielerseite zeigt bis zum naechsten"
                    + " Beitritt den alten Namen oder die Kennung.");
        }
    }
}
