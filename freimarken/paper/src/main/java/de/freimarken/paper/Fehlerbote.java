package de.freimarken.paper;

import de.freimarken.kern.FehlerNutzlast;
import de.freimarken.kern.Fehlerablage;
import de.freimarken.kern.Fehlerbericht;
import de.freimarken.kern.Fehlerstand;
import de.freimarken.kern.KiNutzlast;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Der Rueckweg der Fehlerberichte [27.12.2026]:
 * {@code freimarken bugreport <nummer> <spieler-uuid> <nutzlast>}, gesendet vom Manager. Ist
 * der Spieler da, liest er die Neuigkeit sofort, sonst beim naechsten Beitritt. Dieselbe Zeile
 * noch einmal ist folgenlos. Alles im Hauptfaden, wie {@link Meldewache}.
 */
final class Fehlerbote implements BundBefehle.Fehlerzweig, Listener {

    private final Fehlerablage ablage;
    private final Sprache sprache;
    private final Function<UUID, Player> anwesende;
    private final Supplier<Instant> uhr;
    private final Logger protokoll;

    /** Der Zweig {@code bugreport}, solange kein Bote eingehaengt ist. */
    static final BundBefehle.Fehlerzweig NICHT_BEREIT = new BundBefehle.Fehlerzweig() {

        @Override
        public void nimm(Audience empfaenger, long nummer, String spieler, String nutzlast) {
            hilfe(empfaenger);
        }

        @Override
        public void hilfe(Audience empfaenger) {
            sende(empfaenger, List.of(Component.text("freimarken bugreport ist nicht bereit."
                    + " Es ist nichts geaendert.")));
        }
    };

    Fehlerbote(Fehlerablage ablage, Sprache sprache, Function<UUID, Player> anwesende,
               Supplier<Instant> uhr, Logger protokoll) {
        if (ablage == null || sprache == null || anwesende == null || uhr == null
                || protokoll == null) {
            throw new IllegalArgumentException("Der Fehlerbote braucht alle Teile");
        }
        this.ablage = ablage;
        this.sprache = sprache;
        this.anwesende = anwesende;
        this.uhr = uhr;
        this.protokoll = protokoll;
    }

    @Override
    public void nimm(Audience konsole, long nummer, String spieler, String nutzlast) {
        String kopf = "bugreport " + nummer + ": ";
        UUID wer = Freischaltung.kennung(spieler);
        FehlerNutzlast inhalt;
        try {
            if (wer == null) {
                throw new IllegalArgumentException("Keine volle Spielerkennung");
            }
            inhalt = FehlerNutzlast.lies(nutzlast == null ? null : nutzlast.strip());
        } catch (IllegalArgumentException kaputt) {
            // Die Gruende nennen den Inhalt nicht.
            konsole(konsole, kopf + "abgewiesen - " + kaputt.getMessage()
                    + ". Es ist nichts geaendert.");
            return;
        }
        // Nur "in Arbeit" ohne Text ist keine Nachricht wert, und "offen" auch nicht.
        boolean still = !inhalt.stand().fertig() && inhalt.antwort().isEmpty();
        try {
            for (Fehlerbericht da : ablage.vonSpieler(wer, Integer.MAX_VALUE)) {
                if (da.nummer() == nummer && da.stand() == inhalt.stand()
                        && da.antwort().equals(inhalt.antwort())) {
                    konsole(konsole, kopf + "schon da - nichts geaendert.");
                    return;
                }
            }
            if (!ablage.setze(nummer, wer, inhalt.stand(), inhalt.antwort(), still,
                    uhr.get())) {
                konsole(konsole, kopf + "gibt es fuer diesen Spieler nicht.");
                return;
            }
        } catch (IllegalStateException gestoert) {
            protokoll.warning("Fehlerbericht " + nummer + " nicht gesetzt: "
                    + gestoert.getMessage());
            konsole(konsole, kopf + "GESTOERT - der Grund steht im Serverprotokoll.");
            return;
        }
        konsole(konsole, kopf + "gesetzt auf " + inhalt.stand() + ".");
        if (!still) {
            liefere(anwesende.apply(wer));
        }
    }

    @Override
    public void hilfe(Audience konsole) {
        konsole(konsole, "freimarken bugreport <nummer> <spieler-uuid> <nutzlast> - nur von der"
                + " Konsole, gesendet vom Manager (Seite Fehlerberichte).");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimBeitritt(PlayerJoinEvent ereignis) {
        liefere(ereignis.getPlayer());
    }

    /** Alles Ungelesene senden, dann vermerken - bricht es dazwischen ab, kommt es wieder. */
    void liefere(Player spieler) {
        if (spieler == null) {
            return;
        }
        try {
            for (Fehlerbericht einer : ablage.ungelesen(spieler.getUniqueId())) {
                sende(spieler, zeilen(einer));
                ablage.vermerkeGelesen(einer);
            }
        } catch (IllegalStateException gestoert) {
            protokoll.warning("Die Antworten auf die Fehlerberichte von " + spieler.getName()
                    + " sind nicht lesbar: " + gestoert.getMessage() + ". Sie kommen beim"
                    + " naechsten Beitritt.");
        }
    }

    private List<Component> zeilen(Fehlerbericht einer) {
        Einsatz nummer = Einsatz.von("nummer", einer.nummer());
        List<Component> zeilen = new ArrayList<>(einer.stand() == Fehlerstand.BEHOBEN
                ? sprache.bau(FehlerSatz.NEU_BEHOBEN, 1L, nummer)
                : einer.stand() == Fehlerstand.KEIN_FEHLER
                ? sprache.bau(FehlerSatz.NEU_KEIN_FEHLER, 1L, nummer)
                : sprache.bau(FehlerSatz.NEU_IN_ARBEIT, 1L, nummer));
        String antwort = KiNutzlast.saeubere(einer.antwort());
        if (!antwort.isEmpty()) {
            zeilen.addAll(sprache.bau(FehlerSatz.NEU_ANTWORT, 1L,
                    Einsatz.von("antwort", antwort)));
        }
        return zeilen;
    }

    /** Eine Zeile an die Konsole - Klartext ohne Farbe. */
    private static void konsole(Audience konsole, String zeile) {
        sende(konsole, List.of(Component.text(zeile)));
    }

    /** Die EINE Sendestelle dieser Klasse. */
    private static void sende(Audience an, List<Component> zeilen) {
        zeilen.forEach(an::sendMessage);
    }
}
