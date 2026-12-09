package de.freimarken.paper;

import de.freimarken.kern.Rennablage;
import de.freimarken.kern.Rennbuch;
import de.freimarken.kern.Rennstrecke;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.EntitiesLoadEvent;

/**
 * Die Bestenlisten-Tafeln an den Strecken [06.12.2026]: je Strecke mit
 * {@code rennen.strecken.<name>.tafel: [x, y, z, blick]} ein schwebender Text mit Titel,
 * den Wochenbesten und dem Rekord. Nur Spielername und Zeit.
 *
 * <p>Die Tafeln sind NICHT gespeichert ({@code setPersistent(false)}): Sie entstehen beim
 * Start und beim Laden ihres Chunks neu und gehen beim Ende weg. Eine liegengebliebene mit
 * dem Merkzeichen {@link #MERKZEICHEN} raeumt das Laden ihres Chunks weg - so gibt es nach
 * einem Neustart keine doppelte.
 *
 * <p>Erneuert wird nach jedem eingetragenen Zieleinlauf (die Rennleitung sagt Bescheid) und
 * sonst hoechstens alle {@code rennen.tafeln.erneuern-minuten}.
 */
final class Rennaushang implements Listener {

    static final String PFAD_TAFELN = "rennen.tafeln";
    static final String PFAD_SCHIESSEN = "rennen.schiessen";

    /** Das Merkzeichen jeder Tafel - woran eine liegengebliebene erkannt wird. */
    static final String MERKZEICHEN = "freimarken-renntafel";

    /**
     * Was {@code rennen.tafeln}, {@code rennen.schiessen} und die {@code tafel}-Zeilen der
     * Strecken sagen.
     *
     * @param plaetze        so viele Wochenbeste stehen auf der Tafel
     * @param erneuernMs     so oft wird ohne Anlass neu gelesen
     * @param breite         die Zeilenbreite der Tafel in Pixeln
     * @param orte           je Strecke der Ort der Tafel
     */
    record Einstellung(int plaetze, long erneuernMs, int breite,
                       Map<String, Rennstrecke.Punkt> orte, Schiessregel schiessen) {

        static final Einstellung VORGABE = new Einstellung(3, 5L * 60_000L, 200, Map.of(),
                Schiessregel.VORGABE);
    }

    /** Liest die Einstellung - Klagen gehen in die Liste, nie ein Wurf. */
    static Einstellung ausKonfiguration(ConfigurationSection wurzel, List<String> klagen) {
        Einstellung vorgabe = Einstellung.VORGABE;
        if (wurzel == null) {
            return vorgabe;
        }
        int plaetze = ganz(wurzel, PFAD_TAFELN + ".plaetze", vorgabe.plaetze(), 1, 10, klagen);
        int minuten = ganz(wurzel, PFAD_TAFELN + ".erneuern-minuten",
                (int) (vorgabe.erneuernMs() / 60_000L), 1, 60, klagen);
        int breite = ganz(wurzel, PFAD_TAFELN + ".breite", vorgabe.breite(), 60, 600, klagen);
        Schiessregel regel = vorgabe.schiessen();
        String modus = wurzel.getString(PFAD_SCHIESSEN + ".modus", Schiessregel.KLAPP);
        boolean klapp;
        if (Schiessregel.KLAPP.equalsIgnoreCase(modus.trim())) {
            klapp = true;
        } else if (Schiessregel.FEST.equalsIgnoreCase(modus.trim())) {
            klapp = false;
        } else {
            klagen.add(PFAD_SCHIESSEN + ".modus ist \"" + modus + "\" - erlaubt sind "
                    + Schiessregel.KLAPP + " und " + Schiessregel.FEST + ". Es gilt "
                    + Schiessregel.KLAPP + ".");
            klapp = true;
        }
        int fenster = ganz(wurzel, PFAD_SCHIESSEN + ".fenster-sekunden",
                (int) (regel.fensterMs() / 1_000L), 1, 60, klagen);
        int strafe = ganz(wurzel, PFAD_SCHIESSEN + ".fehlschuss-strafe-sekunden",
                (int) (regel.strafeMs() / 1_000L), 0, 600, klagen);
        Map<String, Rennstrecke.Punkt> orte = new LinkedHashMap<>();
        ConfigurationSection strecken = wurzel.getConfigurationSection(Rennliste.PFAD_STRECKEN);
        if (strecken != null) {
            for (String name : strecken.getKeys(false)) {
                String pfad = Rennliste.PFAD_STRECKEN + "." + name + ".tafel";
                if (!wurzel.contains(pfad, true)) {
                    continue;
                }
                List<?> roh = wurzel.getList(pfad);
                Rennstrecke.Punkt ort = null;
                if (roh != null && roh.size() == 4) {
                    try {
                        ort = new Rennstrecke.Punkt(zahl(roh.get(0)), zahl(roh.get(1)),
                                zahl(roh.get(2)), (float) ((Number) roh.get(3)).doubleValue());
                    } catch (RuntimeException fehler) {
                        ort = null;
                    }
                }
                if (ort == null) {
                    klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(wurzel.get(pfad))
                            + " - erwartet wird [x, y, z, blick]. Keine Tafel.");
                    continue;
                }
                orte.put(name.trim().toLowerCase(java.util.Locale.ROOT), ort);
            }
        }
        return new Einstellung(plaetze, minuten * 60_000L, breite, Map.copyOf(orte),
                new Schiessregel(klapp, fenster * 1_000L, strafe * 1_000L));
    }

    private static int zahl(Object roh) {
        if (roh instanceof Integer ganz) {
            return ganz;
        }
        throw new IllegalArgumentException("keine ganze Zahl");
    }

    private static int ganz(ConfigurationSection wurzel, String pfad, int vorgabe, int von,
            int bis, List<String> klagen) {
        if (!wurzel.contains(pfad, true)) {
            return vorgabe;
        }
        Object roh = wurzel.get(pfad);
        if (roh instanceof Integer wert && wert >= von && wert <= bis) {
            return wert;
        }
        klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erwartet wird eine"
                + " ganze Zahl von " + von + " bis " + bis + ". Es gilt " + vorgabe + ".");
        return vorgabe;
    }

    /**
     * Die Zeit einer Zeile [C10]: beim Pferderennen mit "Stufe N" des eigenen Pferdes, sonst
     * die blanke Zeit. Fuer Tafel und Bestenliste (RennBefehle).
     */
    static String zeit(Sprache sprache, Rennablage.Zeitzeile zeile) {
        String zeit = Rennzeit.text(zeile.zeitMs());
        return zeile.pferdStufe() == null ? zeit : sprache.wort(RennSatz.ZEIT_STUFE,
                Einsatz.von("zeit", zeit).mit("stufe", zeile.pferdStufe()));
    }

    /**
     * Die Zeilen einer Tafel - rein, ohne Welt, fuer die Probe.
     */
    static List<Component> zeilen(Sprache sprache, Rennstrecke strecke,
            List<Rennablage.Zeitzeile> woche, Optional<Rennablage.Zeitzeile> rekord,
            Blocktext.Namensgeber namen) {
        List<Component> zeilen = new ArrayList<>();
        zeilen.add(sprache.eineZeile(RennSatz.TAFEL_KOPF,
                Einsatz.von("titel", strecke.titel())));
        zeilen.add(sprache.eineZeile(RennSatz.TAFEL_WOCHE, Einsatz.keine()));
        if (woche.isEmpty()) {
            zeilen.add(sprache.eineZeile(RennSatz.TAFEL_LEER, Einsatz.keine()));
        }
        for (int platz = 0; platz < woche.size(); platz++) {
            Rennablage.Zeitzeile zeile = woche.get(platz);
            zeilen.add(sprache.eineZeile(RennSatz.TAFEL_ZEILE, Einsatz.von("platz", platz + 1)
                    .mit("name", namen.von(zeile.spieler()))
                    .mit("zeit", zeit(sprache, zeile))));
        }
        zeilen.add(rekord.map(zeile -> sprache.eineZeile(RennSatz.TAFEL_REKORD,
                        Einsatz.von("name", namen.von(zeile.spieler()))
                                .mit("zeit", zeit(sprache, zeile))))
                .orElseGet(() -> sprache.eineZeile(RennSatz.TAFEL_KEIN_REKORD,
                        Einsatz.keine())));
        return zeilen;
    }

    private final World welt;
    private final Rennbuch buch;
    private final Sprache sprache;
    private final Blocktext.Namensgeber namen;
    private final Einstellung einstellung;
    private final Logger protokoll;
    private final Clock uhr;
    private final Map<String, TextDisplay> tafeln = new LinkedHashMap<>();
    private final Map<String, Component> texte = new LinkedHashMap<>();
    private long zuletztMs;

    Rennaushang(World welt, Rennbuch buch, Sprache sprache, Blocktext.Namensgeber namen,
                Einstellung einstellung, Logger protokoll) {
        this(welt, buch, sprache, namen, einstellung, protokoll, Clock.systemUTC());
    }

    Rennaushang(World welt, Rennbuch buch, Sprache sprache, Blocktext.Namensgeber namen,
                Einstellung einstellung, Logger protokoll, Clock uhr) {
        this.welt = welt;
        this.buch = buch;
        this.sprache = sprache;
        this.namen = namen;
        this.einstellung = einstellung;
        this.protokoll = protokoll;
        this.uhr = uhr;
    }

    /** Ob es ueberhaupt eine Tafel gibt. */
    boolean hatTafeln() {
        return welt != null && buch != null && !orte().isEmpty();
    }

    /** Die Orte der Tafeln, deren Strecke es gibt. */
    private Map<String, Rennstrecke.Punkt> orte() {
        Map<String, Rennstrecke.Punkt> orte = new LinkedHashMap<>();
        if (buch == null) {
            return orte;
        }
        for (Map.Entry<String, Rennstrecke.Punkt> eintrag : einstellung.orte().entrySet()) {
            if (buch.verzeichnis().mitNamen(eintrag.getKey()) != null) {
                orte.put(eintrag.getKey(), eintrag.getValue());
            }
        }
        return orte;
    }

    /** Beim Start: alle Texte lesen, die Tafeln in geladenen Chunks setzen. */
    void stelle() {
        if (!hatTafeln()) {
            return;
        }
        for (String name : orte().keySet()) {
            lies(name);
            setze(name);
        }
        zuletztMs = uhr.millis();
    }

    /** Nach einem Zieleinlauf: diese Tafel neu lesen. */
    void erneuere(Rennstrecke strecke) {
        if (strecke != null && orte().containsKey(strecke.schluessel())) {
            lies(strecke.schluessel());
            setze(strecke.schluessel());
        }
    }

    /** Im Takt: hoechstens alle erneuern-minuten alles neu lesen. */
    void schlag() {
        if (!hatTafeln() || uhr.millis() - zuletztMs < einstellung.erneuernMs()) {
            return;
        }
        zuletztMs = uhr.millis();
        for (String name : orte().keySet()) {
            lies(name);
            setze(name);
        }
    }

    /** Beim Ende: alle Tafeln weg. */
    void beende() {
        for (TextDisplay tafel : tafeln.values()) {
            if (tafel != null && tafel.isValid()) {
                tafel.remove();
            }
        }
        tafeln.clear();
    }

    /** Ein Chunk mit einer Tafel laedt: Liegengebliebene weg, die eigene neu. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void beimLaden(EntitiesLoadEvent ereignis) {
        if (welt == null || !welt.equals(ereignis.getWorld())) {
            return;
        }
        for (Entity wesen : ereignis.getEntities()) {
            if (wesen.getScoreboardTags().contains(MERKZEICHEN)
                    && !tafeln.containsValue(wesen)) {
                wesen.remove();
            }
        }
        int cx = ereignis.getChunk().getX();
        int cz = ereignis.getChunk().getZ();
        for (Map.Entry<String, Rennstrecke.Punkt> eintrag : orte().entrySet()) {
            Rennstrecke.Punkt ort = eintrag.getValue();
            if ((ort.x() >> 4) == cx && (ort.z() >> 4) == cz) {
                setze(eintrag.getKey());
            }
        }
    }

    private void lies(String name) {
        Rennstrecke strecke = buch.verzeichnis().mitNamen(name);
        try {
            List<Rennablage.Zeitzeile> woche = buch.wochenbeste(strecke, uhr.instant(),
                    einstellung.plaetze());
            List<Rennablage.Zeitzeile> rekord = buch.bestzeiten(strecke, 1);
            List<Component> zeilen = zeilen(sprache, strecke, woche,
                    rekord.isEmpty() ? Optional.empty() : Optional.of(rekord.get(0)), namen);
            texte.put(name, Component.join(
                    net.kyori.adventure.text.JoinConfiguration.newlines(), zeilen));
        } catch (RuntimeException fehler) {
            // Die alte Tafel bleibt stehen; der naechste Anlass versucht es erneut.
            if (protokoll != null) {
                protokoll.warning("Rennen: Tafel " + name + " nicht lesbar - " + fehler);
            }
        }
    }

    private void setze(String name) {
        Rennstrecke.Punkt ort = orte().get(name);
        Component text = texte.get(name);
        if (ort == null || text == null || !welt.isChunkLoaded(ort.x() >> 4, ort.z() >> 4)) {
            return;
        }
        TextDisplay tafel = tafeln.get(name);
        if (tafel == null || !tafel.isValid()) {
            Location stelle = new Location(welt, ort.x() + 0.5, ort.y() + 0.5, ort.z() + 0.5,
                    ort.blick(), 0.0F);
            tafel = welt.spawn(stelle, TextDisplay.class);
            tafel.setPersistent(false);
            tafel.addScoreboardTag(MERKZEICHEN);
            tafel.setBillboard(Display.Billboard.FIXED);
            tafel.setLineWidth(einstellung.breite());
            tafel.setRotation(ort.blick(), 0.0F);
            tafeln.put(name, tafel);
        }
        tafel.text(text);
    }
}
