package de.freimarken.paper;

import de.freimarken.kern.Fundwerte;
import de.freimarken.kern.Jagdablage;
import de.freimarken.kern.Jagdbuch;
import de.freimarken.kern.Rennstrecke;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.EntitiesLoadEvent;

/**
 * Der Aushang der Schnitzeljagd am Markt - eine schwebende Tafel ({@link TextDisplay})
 * ueber dem Startschild [06.12.2026].
 *
 * <p>Dieselbe Bauart wie {@link Rennaushang}: nicht dauerhaft gespeichert (das Plugin stellt
 * sie bei jedem Start und beim Laden des Chunks neu), mit dem Merkzeichen
 * {@link #MERKZEICHEN}, an dem eine liegengebliebene Tafel erkannt und entfernt wird. Erneuert
 * wird alle {@link #ERNEUERN_MS} Millisekunden.
 *
 * <p>Die Tafel nennt keine Station - nur, wie viele es sind, die Belohnung, wie viele diese
 * Woche fertig sind und den bisher Schnellsten.
 */
final class Jagdaushang implements Listener {

    static final String MERKZEICHEN = "freimarken-jagdtafel";
    static final long ERNEUERN_MS = 5L * 60_000L;

    /** Die Zeilen der Tafel - paketweit sichtbar, damit die Probe sie ohne Server baut. */
    static List<Component> zeilen(Sprache sprache, Jagdbuch buch, int fertige,
            Optional<Jagdablage.Zeitzeile> bester, Blocktext.Namensgeber namen) {
        List<Component> zeilen = new ArrayList<>();
        zeilen.add(sprache.eineZeile(JagdSatz.TAFEL_KOPF, Einsatz.keine()));
        if (!buch.aktiv()) {
            zeilen.add(sprache.eineZeile(JagdSatz.TAFEL_AUS, Einsatz.keine()));
            return zeilen;
        }
        zeilen.add(sprache.eineZeile(JagdSatz.TAFEL_TEXT, Einsatz.von("von",
                Math.min(buch.werte().stationenJeWoche(), buch.plan().anzahl()))));
        zeilen.add(sprache.eineZeile(JagdSatz.TAFEL_BELOHNUNG, Einsatz.von("geschafft",
                betrag(sprache, buch.werte().geschafft())).mit("bester",
                betrag(sprache, buch.werte().wochenbester()))));
        zeilen.add(sprache.eineZeile(JagdSatz.TAFEL_FERTIGE, Einsatz.von("fertige", fertige)));
        zeilen.add(bester.map(zeile -> sprache.eineZeile(JagdSatz.TAFEL_BESTER,
                        Einsatz.von("name", namen.von(zeile.spieler()))
                                .mit("zeit", Rennzeit.text(zeile.zeitMs()))))
                .orElseGet(() -> sprache.eineZeile(JagdSatz.TAFEL_KEIN_BESTER,
                        Einsatz.keine())));
        return zeilen;
    }

    private static String betrag(Sprache sprache, Fundwerte.Belohnung belohnung) {
        return sprache.betrag(belohnung.mark());
    }

    private final World welt;
    private final Jagdbuch buch;
    private final Rennstrecke.Punkt ort;
    private final Sprache sprache;
    private final Blocktext.Namensgeber namen;
    private final Logger protokoll;
    private final Clock uhr;
    private TextDisplay tafel;
    private Component text;
    private long zuletztMs;

    /** @param ort der Ort der Tafel - darf {@code null} sein, dann gibt es keine */
    Jagdaushang(World welt, Jagdbuch buch, Rennstrecke.Punkt ort, Sprache sprache,
                Blocktext.Namensgeber namen, Logger protokoll, Clock uhr) {
        this.welt = welt;
        this.buch = buch;
        this.ort = ort;
        this.sprache = sprache;
        this.namen = namen;
        this.protokoll = protokoll;
        this.uhr = uhr;
    }

    boolean hatTafel() {
        return welt != null && buch != null && ort != null;
    }

    /** Beim Start: lesen und stellen. */
    void stelle() {
        if (!hatTafel()) {
            return;
        }
        lies();
        setze();
        zuletztMs = uhr.millis();
    }

    /** Ein Schlag des Zeitgebers - erneuert hoechstens alle {@link #ERNEUERN_MS}. */
    void schlag() {
        if (!hatTafel() || uhr.millis() - zuletztMs < ERNEUERN_MS) {
            return;
        }
        zuletztMs = uhr.millis();
        lies();
        setze();
    }

    /** Beim Abschalten: die Tafel weg. */
    void beende() {
        if (tafel != null && tafel.isValid()) {
            tafel.remove();
        }
        tafel = null;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimLaden(EntitiesLoadEvent ereignis) {
        if (!hatTafel() || !welt.equals(ereignis.getWorld())) {
            return;
        }
        for (Entity wesen : ereignis.getEntities()) {
            if (wesen.getScoreboardTags().contains(MERKZEICHEN) && wesen != tafel) {
                wesen.remove();
            }
        }
        if ((ort.x() >> 4) == ereignis.getChunk().getX()
                && (ort.z() >> 4) == ereignis.getChunk().getZ()) {
            setze();
        }
    }

    private void lies() {
        try {
            int fertige = buch.aktiv() ? buch.fertige() : 0;
            Optional<Jagdablage.Zeitzeile> bester = buch.aktiv() ? buch.wochenbester()
                    : Optional.empty();
            text = Component.join(JoinConfiguration.newlines(), zeilen(sprache, buch, fertige,
                    bester, namen));
        } catch (RuntimeException fehler) {
            // Die alte Tafel bleibt stehen; der naechste Schlag versucht es erneut.
            if (protokoll != null) {
                protokoll.warning("Schnitzeljagd: Aushang nicht lesbar - "
                        + fehler.getClass().getSimpleName());
            }
        }
    }

    private void setze() {
        if (text == null || !welt.isChunkLoaded(ort.x() >> 4, ort.z() >> 4)) {
            return;
        }
        if (tafel == null || !tafel.isValid()) {
            Location stelle = new Location(welt, ort.x() + 0.5, ort.y() + 0.5, ort.z() + 0.5,
                    ort.blick(), 0.0F);
            tafel = welt.spawn(stelle, TextDisplay.class);
            tafel.setPersistent(false);
            tafel.addScoreboardTag(MERKZEICHEN);
            tafel.setBillboard(Display.Billboard.FIXED);
            tafel.setLineWidth(buch.werte().tafelBreite());
            tafel.setRotation(ort.blick(), 0.0F);
        }
        tafel.text(text);
    }
}
