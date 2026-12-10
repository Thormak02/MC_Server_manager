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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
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

    /**
     * Die Inschrift einer Statue [D15]: "{@code <Figur> | gestiftet von <Spieler> | <Monat
     * Jahr>}" - die Figur aus der config, dieselben Saetze wie die Tafel.
     */
    static List<Component> inschrift(Sprache sprache, Gedenkablage.Eintrag e, String name,
                                     String figur, ZoneId zone) {
        Gedenkablage.Eintrag nurFigur = new Gedenkablage.Eintrag(e.id(), e.art(), e.stifter(),
                e.vorlage(), figur == null ? "" : figur.replace("|", "/"), e.preis(), e.platz(),
                e.zustand(), e.stifterUngelesen(), e.beantragt(), e.entschieden(),
                e.entschiedenVon());
        return zeilen(sprache, nurFigur, name, zone);
    }

    /** Die Vorsilbe der Inschriften im Ortsverzeichnis - ein Platzname traegt nie ":". */
    static final String STATUE = "statue:";

    private final World welt;
    private final Gedenkbuch buch;
    /** Tafelplaetze und, mit {@link #STATUE}, die Inschriften der Sockel. */
    private final Map<String, Rennstrecke.Punkt> orte;
    private final boolean tafelorte;
    private final java.util.function.Function<String, String> figur;
    private final Sprache sprache;
    private final Blocktext.Namensgeber namen;
    private final Logger protokoll;
    private final ZoneId zone;
    private final Map<String, TextDisplay> tafeln = new HashMap<>();
    private Map<String, Component> texte = Map.of();
    /** Die Eintraege des letzten GELUNGENEN Zeichnens [D23] - je id, nicht je Platz. */
    private Set<Long> gezeichnet = Set.of();

    /**
     * @param welt        die Welt der Tafeln - {@code null}, wenn sie nicht geladen ist
     * @param inschriften die Inschriften der Statuen je Sockel [D15]
     * @param figur       die Figur einer Vorlage (Statuenbau.figur)
     */
    Gedenktafel(World welt, Gedenkbuch buch, Map<String, Rennstrecke.Punkt> orte,
                Map<String, Rennstrecke.Punkt> inschriften,
                java.util.function.Function<String, String> figur,
                Sprache sprache, Blocktext.Namensgeber namen, Logger protokoll, ZoneId zone) {
        this.welt = welt;
        this.buch = buch;
        Map<String, Rennstrecke.Punkt> alle = new HashMap<>(orte == null ? Map.of() : orte);
        this.tafelorte = !alle.isEmpty();
        if (inschriften != null) {
            inschriften.forEach((sockel, ort) -> alle.put(STATUE + sockel, ort));
        }
        this.orte = Map.copyOf(alle);
        this.figur = figur == null ? String::valueOf : figur;
        this.sprache = sprache;
        this.namen = namen;
        this.protokoll = protokoll;
        this.zone = zone == null ? ZoneId.systemDefault() : zone;
    }

    /** Gibt es irgendetwas zu zeichnen (Tafel oder Inschrift)? */
    boolean hatOrte() {
        return welt != null && buch != null && !orte.isEmpty();
    }

    /** Gibt es ueberhaupt eine Tafel? Ohne sie bleibt der Stiften-Knopf "kommt bald". */
    boolean hatTafel() {
        return welt != null && buch != null && tafelorte;
    }

    /**
     * Hat dieser Tafelplatz einen Ort [D28]? Aus DERSELBEN Quelle wie {@link #hatTafel} (die
     * Orte der Bauseite beim Start), ohne die Welt - die fragt {@link #hatTafel}. Ein
     * verwaister Platz (nach dem Start nicht mehr in der Bauseite) hat keinen: Dort hing nie
     * eine Tafel. Eine Inschrift ist kein Tafelplatz.
     */
    boolean hatOrt(String platz) {
        return platz != null && !platz.startsWith(STATUE) && orte.containsKey(platz);
    }

    /**
     * DIE Stelle des Zeichnens: stehende Tafeln lesen, setzen, freie Plaetze leeren. Liefert,
     * ob gezeichnet wurde [D21] - {@code false} ohne Welt, ohne Orte oder bei einem Lesefehler
     * (dann bleiben die alten Tafeln stehen).
     */
    boolean zeichne() {
        if (!hatOrte()) {
            return false;
        }
        try {
            Map<String, Component> neu = new HashMap<>();
            Set<Long> ids = new HashSet<>();
            for (Gedenkablage.Eintrag e : buch.stehende(de.freimarken.kern.Gedenkwerte.TAFEL)) {
                if (e.platz() != null && orte.containsKey(e.platz())) {
                    neu.put(e.platz(), Component.join(JoinConfiguration.newlines(),
                            zeilen(sprache, e, namen.von(e.stifter()), zone)));
                    ids.add(e.id());
                }
            }
            // [D15] Die Inschriften der Statuen ueber DIESELBE Stelle.
            for (Gedenkablage.Eintrag e : buch.stehende(de.freimarken.kern.Gedenkwerte.STATUE)) {
                if (e.platz() != null && orte.containsKey(STATUE + e.platz())) {
                    neu.put(STATUE + e.platz(), Component.join(JoinConfiguration.newlines(),
                            inschrift(sprache, e, namen.von(e.stifter()),
                                    figur.apply(e.vorlage()), zone)));
                }
            }
            texte = neu;
            gezeichnet = Set.copyOf(ids);
        } catch (RuntimeException fehler) {
            // Die alten Tafeln bleiben stehen; das naechste Zeichnen versucht es erneut.
            if (protokoll != null) {
                protokoll.warning("Gedenktafeln: nicht lesbar - "
                        + fehler.getClass().getSimpleName());
            }
            return false;
        }
        orte.keySet().forEach(this::setze);
        return true;
    }

    /**
     * Steht diese TAFEL am Ort [D23]? Ja, wenn das letzte gelungene {@link #zeichne} sie
     * gelesen hat - dieselbe Regel wie live [D21] (zeichne liefert true), auch wenn ihr Chunk
     * gerade nicht geladen ist: Sie erscheint dann beim Laden. Gefragt wird nach der id, nicht
     * nach dem Platz: Hing nach einem misslungenen Zeichnen noch der alte Text auf dem Platz,
     * steht die neue Tafel nicht. Fuer den Hinweis beim Beitritt.
     */
    boolean steht(Gedenkablage.Eintrag e) {
        return e != null && gezeichnet.contains(e.id());
    }

    /** Beim Abschalten: alle Tafeln weg. */
    void beende() {
        tafeln.values().stream().filter(Entity::isValid).forEach(Entity::remove);
        tafeln.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimLaden(EntitiesLoadEvent ereignis) {
        if (!hatOrte() || !welt.equals(ereignis.getWorld())) {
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
