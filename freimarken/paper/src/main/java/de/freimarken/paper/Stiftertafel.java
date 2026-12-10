package de.freimarken.paper;

import de.freimarken.kern.Mitgliedseinstellungsablage;
import de.freimarken.kern.Mitgliedsrecht;
import de.freimarken.kern.Rennstrecke;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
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
 * Die Stiftertafel in der Spendenhalle [A23, A8] - eine schwebende Tafel ({@link TextDisplay})
 * wie {@link Spendenaushang}: nicht dauerhaft gespeichert, mit dem Merkzeichen
 * {@link #MERKZEICHEN}, beim Start gestellt und alle {@link #ERNEUERN_MS} Millisekunden neu
 * gelesen.
 *
 * <p>Darauf steht, wer ZUGESTIMMT hat ({@code /mitglied tafel an}) UND gerade eine Stufe aus
 * {@code mitgliedschaft.stiftertafel-stufen} gueltig traegt - nach Name sortiert. Der Ort
 * {@code mitgliedschaft.stiftertafel: [x, y, z, blick]} kommt vom Installer; ohne ihn keine
 * Tafel. Die Welt ist die der Spendenhalle.
 */
final class Stiftertafel implements Listener, MitgliedBefehle.Tafelfrage {

    static final String PFAD_ORT = "mitgliedschaft.stiftertafel";
    static final String PFAD_STUFEN = "mitgliedschaft.stiftertafel-stufen";
    /** Ohne Eintrag: nur die Stifter. */
    static final List<String> STUFEN_VORGABE = List.of("stifter");
    static final String MERKZEICHEN = "freimarken-stiftertafel";
    static final long ERNEUERN_MS = 5L * 60_000L;
    /**
     * So lange nach dem letzten Lesen liest {@code /mitglied tafel} nicht noch einmal [A27,
     * Pruefer 25] - dann merkt sie nur "faellig", und der naechste Schlag (alle 60 s) liest.
     */
    static final long BEFEHL_MS = 10_000L;
    /** So breit ist die Tafel (Pixel). */
    static final int BREITE = 200;

    /**
     * Die Stufenliste aus der Datei - fehlt sie, die Vorgabe; ein leerer oder ungueltiger
     * Name faellt mit Klage weg, ein doppelter still. Eine leere Liste heisst: niemand.
     */
    static List<String> stufen(ConfigurationSection datei, List<String> klagen) {
        if (datei == null || !datei.contains(PFAD_STUFEN, true)) {
            return STUFEN_VORGABE;
        }
        if (!datei.isList(PFAD_STUFEN)) {
            klagen.add(PFAD_STUFEN + " ist keine Liste - es gilt " + STUFEN_VORGABE + ".");
            return STUFEN_VORGABE;
        }
        List<String> gut = new ArrayList<>();
        for (Object roh : datei.getList(PFAD_STUFEN, List.of())) {
            String name = roh == null ? "" : String.valueOf(roh).trim();
            if (!name.matches("[a-z0-9-]+")) {
                klagen.add(PFAD_STUFEN + ": '" + name + "' ist kein Stufenname - faellt weg.");
            } else if (!gut.contains(name)) {
                gut.add(name);
            }
        }
        return List.copyOf(gut);
    }

    /** Die Neuladezeile, wenn sich die Stufenliste aendert - sonst leer. */
    static List<String> neuladezeilen(List<String> alt, List<String> neu) {
        return alt.equals(neu) ? List.of() : List.of(PFAD_STUFEN + ": " + alt + " -> " + neu);
    }

    /**
     * Die Namen auf der Tafel: wer zugestimmt hat und eine der Stufen gerade gueltig traegt,
     * nach Name (ohne Gross/Klein, dann genau) - paketweit fuer die Probe ohne Server.
     *
     * @param mitTafel wer zugestimmt hat
     * @param gueltige die gerade gueltigen Rechte je Spieler (abgelaufene sind schon weg)
     */
    static List<String> namen(List<UUID> mitTafel, Function<UUID, List<Mitgliedsrecht>> gueltige,
                              List<String> stufen, Blocktext.Namensgeber namen) {
        List<String> drauf = new ArrayList<>();
        for (UUID spieler : mitTafel) {
            if (stuendeDrauf(gueltige.apply(spieler), stufen)) {
                drauf.add(namen.von(spieler));
            }
        }
        drauf.sort(Comparator.comparing((String n) -> n.toLowerCase(java.util.Locale.ROOT))
                .thenComparing(Comparator.naturalOrder()));
        return List.copyOf(drauf);
    }

    /**
     * Ob ein Spieler mit diesen gueltigen Rechten auf der Tafel stuende - die EINE Frage nach
     * der gelisteten Stufe, fuer {@link #namen} und {@code /mitglied} [A25, Pruefer 23].
     */
    static boolean stuendeDrauf(List<Mitgliedsrecht> rechte, List<String> stufen) {
        List<String> knoten = stufen.stream().map(s -> Mitgliedsfrage.VORSILBE + s).toList();
        return rechte.stream().anyMatch(r -> knoten.contains(r.knoten()));
    }

    /** Die Zeilen der Tafel: Kopf, dann je Name eine Zeile - oder die Leerzeile. */
    static List<Component> zeilen(Sprache sprache, List<String> namen) {
        List<Component> zeilen = new ArrayList<>();
        zeilen.add(sprache.eineZeile(StiftertafelSatz.KOPF, Einsatz.keine()));
        if (namen.isEmpty()) {
            zeilen.add(sprache.eineZeile(StiftertafelSatz.LEER, Einsatz.keine()));
        }
        for (String name : namen) {
            zeilen.add(sprache.eineZeile(StiftertafelSatz.NAME, Einsatz.von("name", name)));
        }
        return zeilen;
    }

    private final World welt;
    private final Rennstrecke.Punkt ort;
    private final Supplier<Mitgliedseinstellungsablage> einstellungen;
    private final Function<UUID, List<Mitgliedsrecht>> gueltige;
    private final Supplier<List<String>> stufen;
    private final Sprache sprache;
    private final Blocktext.Namensgeber namen;
    private final Logger protokoll;
    private final Clock uhr;
    private TextDisplay tafel;
    private Component text;
    private long zuletztMs;
    /** Ein gebremster Befehl wartet [A27] - der naechste {@link #schlag} liest. */
    private boolean faellig;
    private org.bukkit.scheduler.BukkitTask lauf;

    /** @param ort der Ort der Tafel - darf {@code null} sein, dann gibt es keine */
    Stiftertafel(World welt, Rennstrecke.Punkt ort,
                 Supplier<Mitgliedseinstellungsablage> einstellungen,
                 Function<UUID, List<Mitgliedsrecht>> gueltige, Supplier<List<String>> stufen,
                 Sprache sprache, Blocktext.Namensgeber namen, Logger protokoll, Clock uhr) {
        this.welt = welt;
        this.ort = ort;
        this.einstellungen = einstellungen;
        this.gueltige = gueltige;
        this.stufen = stufen;
        this.sprache = sprache;
        this.namen = namen;
        this.protokoll = protokoll;
        this.uhr = uhr;
    }

    boolean hatTafel() {
        return welt != null && ort != null;
    }

    @Override
    public boolean stuendeDrauf(UUID wer) {
        return stuendeDrauf(gueltige.apply(wer), stufen.get());
    }

    @Override
    public List<String> stufen() {
        return stufen.get();
    }

    /** Der Zeitgeber der Tafel - {@link #beende} haelt ihn an [A25]. */
    void gibLauf(org.bukkit.scheduler.BukkitTask lauf) {
        this.lauf = lauf;
    }

    /** Beim Abschalten [A25, Pruefer 23]: Zeitgeber aus, die Anzeige weg. */
    void beende() {
        if (lauf != null) {
            lauf.cancel();
            lauf = null;
        }
        if (tafel != null && tafel.isValid()) {
            tafel.remove();
        }
        tafel = null;
    }

    /**
     * Nach {@code /mitglied tafel} [A25] - gebremst [A27, Pruefer 25]: liegt das letzte Lesen
     * keine {@link #BEFEHL_MS} zurueck, kein Zugriff, nur "faellig"; der naechste Schlag
     * liest. So stellt ein schneller Wechsel an/aus die Ablage nicht je Befehl.
     */
    @Override
    public void erneuere() {
        if (!hatTafel()) {
            return;
        }
        if (uhr.millis() - zuletztMs < BEFEHL_MS) {
            faellig = true;
            return;
        }
        erneuereJetzt();
    }

    /**
     * Sofort neu lesen und stellen, ungebremst - beim Start (erster Schlag) und nach dem
     * Neuladen; die EINE Stelle, die liest und stellt [A27].
     */
    void erneuereJetzt() {
        if (!hatTafel()) {
            return;
        }
        zuletztMs = uhr.millis();
        faellig = false;
        lies();
        setze();
    }

    /**
     * Ein Schlag des Zeitgebers - erneuert hoechstens alle {@link #ERNEUERN_MS}, oder wenn ein
     * gebremster Befehl wartet [A27].
     */
    void schlag() {
        if (!hatTafel() || (!faellig && uhr.millis() - zuletztMs < ERNEUERN_MS)) {
            return;
        }
        erneuereJetzt();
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
            Mitgliedseinstellungsablage ablage = einstellungen.get();
            if (ablage == null) {
                return;
            }
            text = Component.join(JoinConfiguration.newlines(), zeilen(sprache,
                    namen(ablage.mitTafel(), gueltige, stufen.get(), namen)));
        } catch (RuntimeException fehler) {
            // Die alte Tafel bleibt stehen; der naechste Schlag versucht es erneut.
            if (protokoll != null) {
                protokoll.warning("Stiftertafel nicht lesbar - "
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
