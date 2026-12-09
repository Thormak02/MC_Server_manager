package de.freimarken.paper;

import de.freimarken.kern.Bundesprojekt;
import de.freimarken.kern.Bundesprojektablage;
import de.freimarken.kern.Bundesprojektbuch;
import de.freimarken.kern.Bundesprojektwerte;
import de.freimarken.kern.Rennstrecke;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * Die Tafel der Spendenhalle - eine schwebende Tafel ({@link TextDisplay}) [07.12.2026, B2].
 *
 * <p>Dieselbe Bauart wie {@link Jagdaushang}: nicht dauerhaft gespeichert, mit dem
 * Merkzeichen {@link #MERKZEICHEN}, erneuert nach jeder Spende ({@link #erneuere}) und sonst
 * alle {@link #ERNEUERN_MS} Millisekunden. Je Projekt, das Spenden nimmt: Name, Stand, ein
 * Balken (voll ab 100 %, die Zahl darf darueber liegen) und die groessten Spender.
 */
final class Spendenaushang implements Listener {

    static final String MERKZEICHEN = "freimarken-spendentafel";
    static final long ERNEUERN_MS = 5L * 60_000L;
    /** So viele Zeichen hat der Balken. */
    static final int BALKEN = 20;

    /** Die Zeilen der Tafel - paketweit sichtbar, damit die Probe sie ohne Server baut. */
    static List<Component> zeilen(Sprache sprache, Bundesprojektwerte werte,
            List<Bundesprojekt> nehmende, Map<Long, List<Bundesprojektablage.Spender>> spender,
            Blocktext.Namensgeber namen) {
        List<Component> zeilen = new ArrayList<>();
        zeilen.add(sprache.eineZeile(SpendenSatz.TAFEL_KOPF, Einsatz.keine()));
        if (nehmende.isEmpty()) {
            zeilen.add(sprache.eineZeile(SpendenSatz.TAFEL_LEER, Einsatz.keine()));
        }
        String zeichen = sprache.wort(SpendenSatz.BALKEN_ZEICHEN, Einsatz.keine());
        for (Bundesprojekt p : nehmende) {
            zeilen.add(sprache.eineZeile(SpendenSatz.TAFEL_PROJEKT, Einsatz.von("name", p.name())
                    .mit("stand", sprache.betrag(p.stand())).mit("ziel", sprache.betrag(p.ziel()))
                    .mit("prozent", p.prozent())));
            int voll = (int) Math.min(BALKEN, p.prozent() * BALKEN / 100L);
            zeilen.add(sprache.eineZeile(SpendenSatz.TAFEL_BALKEN, Einsatz.von("voll",
                    zeichen.repeat(voll)).mit("leer", zeichen.repeat(BALKEN - voll))));
            if (p.zustand() == Bundesprojekt.Zustand.ERREICHT) {
                zeilen.add(sprache.eineZeile(SpendenSatz.TAFEL_ERREICHT, Einsatz.keine()));
            }
            int platz = 0;
            for (Bundesprojektablage.Spender s : spender.getOrDefault(p.id(), List.of())) {
                platz++;
                zeilen.add(sprache.eineZeile(SpendenSatz.TAFEL_SPENDER, Einsatz.von("platz",
                        platz).mit("name", namen.von(s.spieler()))
                        .mit("summe", sprache.betrag(s.summe()))));
            }
        }
        zeilen.add(sprache.eineZeile(SpendenSatz.TAFEL_FUSS, Einsatz.von("mindest",
                sprache.betrag(werte.mindestspende()))));
        return zeilen;
    }

    private final World welt;
    private final Bundesprojektbuch buch;
    private final Rennstrecke.Punkt ort;
    private final Sprache sprache;
    private final Blocktext.Namensgeber namen;
    private final Logger protokoll;
    private final Clock uhr;
    private TextDisplay tafel;
    private Component text;
    private long zuletztMs;

    /** @param ort der Ort der Tafel - darf {@code null} sein, dann gibt es keine */
    Spendenaushang(World welt, Bundesprojektbuch buch, Rennstrecke.Punkt ort, Sprache sprache,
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
        erneuere();
    }

    /** Sofort neu lesen und stellen - nach jeder Spende und jedem Zustandswechsel. */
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
            List<Bundesprojekt> nehmende = buch.nehmende();
            Map<Long, List<Bundesprojektablage.Spender>> spender = new LinkedHashMap<>();
            for (Bundesprojekt p : nehmende) {
                spender.put(p.id(), buch.spender(p.id(), buch.werte().tafelSpender()));
            }
            text = Component.join(JoinConfiguration.newlines(), zeilen(sprache, buch.werte(),
                    nehmende, spender, namen));
        } catch (RuntimeException fehler) {
            // Die alte Tafel bleibt stehen; der naechste Schlag versucht es erneut.
            if (protokoll != null) {
                protokoll.warning("Bundesprojekte: Tafel nicht lesbar - "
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
