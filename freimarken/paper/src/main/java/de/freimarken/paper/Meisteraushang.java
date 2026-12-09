package de.freimarken.paper;

import de.freimarken.kern.Berufsstufenwerte;
import de.freimarken.kern.Rennstrecke;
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
 * Die Tafel der Berufsstufen im Zunfthaus [08.12.2026, J1-Rest] - eine schwebende Tafel.
 *
 * <p>Dieselbe Bauart wie {@link Spendenaushang}: nicht dauerhaft gespeichert, mit dem
 * Merkzeichen {@link #MERKZEICHEN}. Die Stufen sind neuladbar: Jedes {@link #stelle} rechnet
 * den Text aus den GELTENDEN Werten, und {@code /freimarken neuladen} stellt die Tafel neu.
 */
final class Meisteraushang implements Listener {

    static final String MERKZEICHEN = "freimarken-meistertafel";
    /** Die Breite der Tafel in Pixeln. */
    static final int BREITE = 220;

    /** Die Zeilen der Tafel - paketweit sichtbar, damit die Probe sie ohne Server baut. */
    static List<Component> zeilen(Sprache sprache, Berufsstufenwerte werte) {
        List<Component> zeilen = new ArrayList<>();
        zeilen.add(sprache.eineZeile(BerufSatz.STUFE_TAFEL_KOPF, Einsatz.keine()));
        for (Berufsstufenwerte.Stufe s : werte.stufen()) {
            zeilen.add(sprache.eineZeile(BerufSatz.STUFE_TAFEL_ZEILE, Einsatz.von("nr",
                    s.nummer()).mit("stufe", BerufeBefehle.stufenwort(sprache, s))
                    .mit("preis", sprache.betrag(s.preis())).mit("lohn", s.lohnProzent())));
        }
        zeilen.add(sprache.eineZeile(BerufSatz.STUFE_TAFEL_FUSS, Einsatz.keine()));
        return zeilen;
    }

    private final World welt;
    private final Rennstrecke.Punkt ort;
    private final Sprache sprache;
    private final java.util.function.Supplier<Berufsstufenwerte> werte;
    private TextDisplay tafel;

    /** @param ort der Ort der Tafel - darf {@code null} sein, dann gibt es keine */
    Meisteraushang(World welt, Rennstrecke.Punkt ort, Sprache sprache,
                   java.util.function.Supplier<Berufsstufenwerte> werte) {
        this.welt = welt;
        this.ort = ort;
        this.sprache = sprache;
        this.werte = werte;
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
        tafel.text(Component.join(JoinConfiguration.newlines(), zeilen(sprache, werte.get())));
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
