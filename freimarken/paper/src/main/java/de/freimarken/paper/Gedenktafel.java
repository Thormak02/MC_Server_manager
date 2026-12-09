package de.freimarken.paper;

import de.freimarken.kern.Gedenkablage;
import de.freimarken.kern.Gedenkbuch;
import de.freimarken.kern.Rennstrecke;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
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
 * Die schlichte Gedenktafel am Ort [09.12.2026, D2, D12] - je belegtem Platz eine schwebende
 * Tafel ({@link TextDisplay}) mit dem Text des Stifters und "gestiftet von X, Monat Jahr".
 *
 * <p>Dieselbe Bauart wie {@link Spendenaushang}: nicht dauerhaft gespeichert, mit dem
 * Merkzeichen {@link #MERKZEICHEN}. Gezeichnet wird an EINER Stelle ({@link #zeichne}):
 * beim Start, nach jedem Freigeben und nach jedem Entfernen. Der Text des Stifters kommt
 * als Platzhalter in die Vorlage - erst gelesen, dann eingesetzt; eine spitze Klammer
 * bleibt woertlich. Die Orte (gedenken.tafeln) gelten nur beim Start.
 */
final class Gedenktafel implements Listener {

    static final String MERKZEICHEN = "freimarken-gedenktafel";

    /**
     * Die Zeilen einer Tafel - paketweit sichtbar, damit die Probe sie ohne Server baut.
     * Jede Zeile des Textes ist ein Platzhalter {@code {zeile}}.
     */
    static List<Component> zeilen(Sprache sprache, Gedenkablage.Eintrag e, String name,
                                  ZoneId zone) {
        List<Component> zeilen = new ArrayList<>();
        for (String zeile : e.text().split("\\|", -1)) {
            zeilen.add(sprache.eineZeile(GedenkSatz.TAFEL_ZEILE, Einsatz.von("zeile", zeile)));
        }
        Instant am = e.entschieden() != null ? e.entschieden() : e.beantragt();
        ZonedDateTime zeit = (am == null ? Instant.EPOCH : am).atZone(zone);
        zeilen.add(sprache.eineZeile(GedenkSatz.TAFEL_STIFTER, Einsatz.von("name", name)
                .mit("monat", zeit.getMonth().getDisplayName(TextStyle.FULL, Locale.GERMAN))
                .mit("jahr", String.valueOf(zeit.getYear()))));
        return zeilen;
    }

    private final World welt;
    private final Gedenkbuch buch;
    private final Map<String, Rennstrecke.Punkt> orte;
    private final Sprache sprache;
    private final Blocktext.Namensgeber namen;
    private final Logger protokoll;
    private final ZoneId zone;
    private final Map<String, TextDisplay> tafeln = new HashMap<>();
    private Map<String, Component> texte = Map.of();

    /** @param welt die Welt der Tafeln - {@code null}, wenn sie nicht geladen ist */
    Gedenktafel(World welt, Gedenkbuch buch, Map<String, Rennstrecke.Punkt> orte,
                Sprache sprache, Blocktext.Namensgeber namen, Logger protokoll, ZoneId zone) {
        this.welt = welt;
        this.buch = buch;
        this.orte = orte == null ? Map.of() : Map.copyOf(orte);
        this.sprache = sprache;
        this.namen = namen;
        this.protokoll = protokoll;
        this.zone = zone == null ? ZoneId.systemDefault() : zone;
    }

    /** Gibt es ueberhaupt eine Tafel? Ohne sie bleibt der Stiften-Knopf "kommt bald". */
    boolean hatTafel() {
        return welt != null && buch != null && !orte.isEmpty();
    }

    /** DIE Stelle des Zeichnens: stehende Tafeln lesen, setzen, freie Plaetze leeren. */
    void zeichne() {
        if (!hatTafel()) {
            return;
        }
        try {
            Map<String, Component> neu = new HashMap<>();
            for (Gedenkablage.Eintrag e : buch.stehende()) {
                if (e.platz() != null && orte.containsKey(e.platz())) {
                    neu.put(e.platz(), Component.join(JoinConfiguration.newlines(),
                            zeilen(sprache, e, namen.von(e.stifter()), zone)));
                }
            }
            texte = neu;
        } catch (RuntimeException fehler) {
            // Die alten Tafeln bleiben stehen; das naechste Zeichnen versucht es erneut.
            if (protokoll != null) {
                protokoll.warning("Gedenktafeln: nicht lesbar - "
                        + fehler.getClass().getSimpleName());
            }
            return;
        }
        orte.keySet().forEach(this::setze);
    }

    /** Beim Abschalten: alle Tafeln weg. */
    void beende() {
        tafeln.values().stream().filter(Entity::isValid).forEach(Entity::remove);
        tafeln.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimLaden(EntitiesLoadEvent ereignis) {
        if (!hatTafel() || !welt.equals(ereignis.getWorld())) {
            return;
        }
        for (Entity wesen : ereignis.getEntities()) {
            if (wesen.getScoreboardTags().contains(MERKZEICHEN)
                    && !tafeln.containsValue(wesen)) {
                wesen.remove();
            }
        }
        orte.forEach((platz, ort) -> {
            if ((ort.x() >> 4) == ereignis.getChunk().getX()
                    && (ort.z() >> 4) == ereignis.getChunk().getZ()) {
                setze(platz);
            }
        });
    }

    private void setze(String platz) {
        Rennstrecke.Punkt ort = orte.get(platz);
        Component text = texte.get(platz);
        TextDisplay tafel = tafeln.get(platz);
        if (text == null) {
            if (tafel != null && tafel.isValid()) {
                tafel.remove();
            }
            tafeln.remove(platz);
            return;
        }
        if (!welt.isChunkLoaded(ort.x() >> 4, ort.z() >> 4)) {
            return;
        }
        if (tafel == null || !tafel.isValid()) {
            Location stelle = new Location(welt, ort.x() + 0.5, ort.y() + 0.5, ort.z() + 0.5,
                    ort.blick(), 0.0F);
            tafel = welt.spawn(stelle, TextDisplay.class);
            tafel.setPersistent(false);
            tafel.addScoreboardTag(MERKZEICHEN);
            tafel.setBillboard(Display.Billboard.FIXED);
            tafel.setRotation(ort.blick(), 0.0F);
            tafeln.put(platz, tafel);
        }
        tafel.text(text);
    }
}
