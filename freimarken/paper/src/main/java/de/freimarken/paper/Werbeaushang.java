package de.freimarken.paper;

import de.freimarken.kern.Rennstrecke;
import de.freimarken.kern.Werbebuch;
import de.freimarken.kern.Werbung;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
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
 * Der Werbeaushang im Kontor - eine schwebende Tafel ({@link TextDisplay}) [07.12.2026, C4].
 * Dieselbe Bauart wie {@link Spendenaushang}: nicht dauerhaft gespeichert, mit dem
 * Merkzeichen {@link #MERKZEICHEN}, erneuert nach jeder Aenderung ({@link #erneuere}) und
 * sonst alle {@link #ERNEUERN_MS}. Der Spielertext ist ein eingesetzter Wert - ein Blatt, nie
 * MiniMessage.
 */
final class Werbeaushang implements Listener {

    static final String MERKZEICHEN = "freimarken-markttafel";
    static final long ERNEUERN_MS = 60_000L;
    static final int BREITE = 220;

    /** Die Zeilen der Tafel - paketweit sichtbar, damit die Probe sie ohne Server baut. */
    static List<Component> zeilen(Sprache sprache, List<Werbung> stehen, String preis,
                                  Blocktext.Namensgeber namen) {
        List<Component> zeilen = new ArrayList<>();
        zeilen.add(sprache.eineZeile(MarkSatz.WERBUNG_TAFEL_KOPF, Einsatz.keine()));
        if (stehen.isEmpty()) {
            zeilen.add(sprache.eineZeile(MarkSatz.WERBUNG_TAFEL_LEER, Einsatz.keine()));
        }
        for (Werbung w : stehen) {
            zeilen.add(sprache.eineZeile(MarkSatz.WERBUNG_TAFEL_ZEILE, Einsatz.von("name",
                    namen.von(w.spieler())).mit("text", w.text())));
        }
        zeilen.add(sprache.eineZeile(MarkSatz.WERBUNG_TAFEL_FUSS, Einsatz.von("preis", preis)));
        return zeilen;
    }

    private final World welt;
    private final Werbebuch buch;
    private final Rennstrecke.Punkt ort;
    private final Sprache sprache;
    private final Blocktext.Namensgeber namen;
    private final Logger protokoll;
    private final Clock uhr;
    private TextDisplay tafel;
    private Component text;
    private long zuletztMs;

    /** @param ort der Ort der Tafel - darf {@code null} sein, dann gibt es keine */
    Werbeaushang(World welt, Werbebuch buch, Rennstrecke.Punkt ort, Sprache sprache,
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

    /** Sofort neu lesen und stellen - nach jeder Buchung und jedem Entfernen. */
    void erneuere() {
        if (!hatTafel()) {
            return;
        }
        zuletztMs = uhr.millis();
        lies();
        setze();
    }

    /** Ein Schlag des Zeitgebers - erneuert hoechstens alle {@link #ERNEUERN_MS}. */
    void schlag() {
        if (!hatTafel() || uhr.millis() - zuletztMs < ERNEUERN_MS) {
            return;
        }
        erneuere();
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
            text = Component.join(JoinConfiguration.newlines(), zeilen(sprache, buch.aushang(),
                    sprache.betrag(buch.werte().aushangJeWoche()), namen));
        } catch (RuntimeException fehler) {
            // Die alte Tafel bleibt stehen; der naechste Schlag versucht es erneut.
            if (protokoll != null) {
                protokoll.warning("Werbung: Aushang nicht lesbar - "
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
            tafel.setLineWidth(BREITE);
            tafel.setRotation(ort.blick(), 0.0F);
        }
        tafel.text(text);
    }
}
