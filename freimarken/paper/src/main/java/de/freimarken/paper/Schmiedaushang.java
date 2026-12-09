package de.freimarken.paper;

import de.freimarken.kern.Rennstrecke;
import de.freimarken.kern.Schmiedewerte;
import java.util.ArrayList;
import java.util.List;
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
 * Die Preistafel im Schmiedehof - eine schwebende Tafel ({@link TextDisplay}) [07.12.2026, C2].
 *
 * <p>Dieselbe Bauart wie {@link Spendenaushang}: nicht dauerhaft gespeichert, mit dem
 * Merkzeichen {@link #MERKZEICHEN}. Die Preise werden nur beim Start gelesen, also wird die
 * Tafel einmal gerechnet und beim Laden ihres Chunks neu gestellt.
 */
final class Schmiedaushang implements Listener {

    static final String MERKZEICHEN = "freimarken-schmiedtafel";
    /** Die Breite der Tafel in Pixeln. */
    static final int BREITE = 220;

    /** Die Zeilen der Tafel - paketweit sichtbar, damit die Probe sie ohne Server baut. */
    static List<Component> zeilen(Sprache sprache, Schmiedewerte werte) {
        List<Component> zeilen = new ArrayList<>();
        zeilen.add(sprache.eineZeile(SchmiedSatz.TAFEL_KOPF, Einsatz.keine()));
        zeilen.add(sprache.eineZeile(SchmiedSatz.TAFEL_JE_PUNKT, Einsatz.von("jepunkt",
                sprache.betrag(werte.jePunkt())).mit("mindest",
                sprache.betrag(werte.mindestpreis()))));
        for (Schmiedewerte.Aufschlag a : werte.aufschlaege()) {
            zeilen.add(sprache.eineZeile(SchmiedSatz.TAFEL_AUFSCHLAG, Einsatz.von("muster",
                    a.muster()).mit("prozent", a.prozent())));
        }
        zeilen.add(sprache.eineZeile(SchmiedSatz.TAFEL_ZAEHLER, Einsatz.von("zaehler",
                sprache.betrag(werte.zaehlerPreis()))));
        zeilen.add(sprache.eineZeile(SchmiedSatz.TAFEL_FUSS, Einsatz.keine()));
        return zeilen;
    }

    private final World welt;
    private final Rennstrecke.Punkt ort;
    private final Component text;
    private TextDisplay tafel;

    /** @param ort der Ort der Tafel - darf {@code null} sein, dann gibt es keine */
    Schmiedaushang(World welt, Rennstrecke.Punkt ort, Sprache sprache, Schmiedewerte werte) {
        this.welt = welt;
        this.ort = ort;
        this.text = Component.join(JoinConfiguration.newlines(), zeilen(sprache, werte));
    }

    boolean hatTafel() {
        return welt != null && ort != null;
    }

    /** Beim Start: stellen, wenn der Chunk geladen ist - sonst beim Laden. */
    void stelle() {
        if (!hatTafel() || !welt.isChunkLoaded(ort.x() >> 4, ort.z() >> 4)) {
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
            stelle();
        }
    }
}
