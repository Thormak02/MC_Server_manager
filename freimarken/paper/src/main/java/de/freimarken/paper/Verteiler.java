package de.freimarken.paper;

import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Parzelle;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Der VERTEILER auf dem Ankunftsfeld der Freistaedte [Nutzerentscheid 11.11. und 12.12.2026,
 * Nachtlauf E43n] - eine schwebende Tafel ({@link TextDisplay}) wie {@link Stiftertafel}:
 * nicht dauerhaft gespeichert, mit dem Merkzeichen {@link #MERKZEICHEN}, beim Start gestellt
 * und alle {@link #ERNEUERN_MS} Millisekunden neu gelesen.
 *
 * <p>Darauf stehen die OEFFENTLICHEN Freistaedte - die, deren Teleporter-Auflage erfuellt
 * ist ({@link Freistadtbuch#auflage} gleich {@code ERFUELLT}). Das ist dieselbe Frage, die
 * {@code /warp freistadt} einem Fremden stellt; eine zweite Regel gibt es nicht. Die Liste
 * kommt aus der Datenbank und steht nirgends fest.
 *
 * <p>Ein Rechtsklick auf die Tafel (ein {@link Interaction}-Wesen davor) schickt dieselbe
 * Liste in den Chat, jeder Stadtname KLICKBAR: Der Klick tippt {@code /warp freistadt NAME}
 * fuer den Spieler. Die Tafel gewaehrt also nichts selbst - Reisekosten, Auflage und Sperren
 * prueft der Befehlszweig, den man auch von Hand erreicht.
 *
 * <p>IM NEBENFADEN [E43n, Prueferbefund]: Gelesen wird ueber den
 * {@link Platzfeuerwerk.Ausfuehrer} (im Plugin runTaskAsynchronously), mit EINER Abfrage fuer
 * alle Staedte ({@link Freistadtbuch#auflageJeStadt}); nur das Setzen der Tafel laeuft im
 * Hauptfaden. Hoechstens ein Auftrag ist unterwegs; ein Ergebnis nach {@link #beende} verfaellt.
 *
 * <p>Der Ort {@code freistaedte.verteiler: [dx, dy, dz]} ist ein ABSTAND zum Erscheinungspunkt
 * der Welt, also zur Mitte des Ankunftsfeldes - keine feste Koordinate, die beim Verschieben
 * des Feldrasters stehen bliebe. Ohne Eintrag gibt es keine Tafel. Nur beim Start gelesen.
 */
final class Verteiler implements Listener {

    static final String PFAD = "freistaedte";
    static final String SCHLUESSEL = "verteiler";
    static final String MERKZEICHEN = "freimarken-verteiler";
    static final long ERNEUERN_MS = 5L * 60_000L;
    /** So viele Staedte stehen hoechstens auf der Tafel; der Chat nennt alle. */
    static final int TAFEL_HOECHSTENS = 15;
    /** So breit ist die Tafel (Pixel). */
    static final int BREITE = 200;

    /**
     * Der Abstand aus der Datei - ohne Eintrag {@code null} und keine Klage: Die Tafel ist
     * freiwillig. Ein falscher Eintrag klagt und laesst die Tafel weg.
     */
    static int[] abstand(ConfigurationSection datei, List<String> klagen) {
        ConfigurationSection block = datei == null ? null : datei.getConfigurationSection(PFAD);
        if (block == null || !block.contains(SCHLUESSEL, true)) {
            return null;
        }
        return Fundliste.drei(block, PFAD, SCHLUESSEL, klagen);
    }

    /**
     * Rueckt die Tafel neben die Tuer des Ankunftshauses, wenn die Datei noch den Abstand aus
     * der Zeit davor traegt ([0, 0, 6]) - dort stuende sie im Weg. Jeder andere Wert bleibt.
     */
    static int[] nebenDerTuer(int[] abstand) {
        return Arrays.equals(abstand, new int[] {0, 0, 6}) ? new int[] {5, 0, 6} : abstand;
    }

    /**
     * Die oeffentlichen Staedte, nach Namen sortiert (ohne Gross/klein, dann genau). Eine
     * Stadt, deren Auflage nicht lesbar ist, faellt weg - lieber eine Zeile zu wenig als ein
     * Ziel, das abweist.
     */
    static List<String> oeffentliche(List<Parzelle> staedte,
                                     Function<Parzelle, Freistadtbuch.Auflage> auflage) {
        List<String> namen = new ArrayList<>();
        for (Parzelle stadt : staedte) {
            if (stadt.name() == null || stadt.name().isBlank()) {
                continue;
            }
            Freistadtbuch.Auflage stand;
            try {
                stand = auflage.apply(stadt);
            } catch (RuntimeException fehler) {
                continue;
            }
            if (stand == Freistadtbuch.Auflage.ERFUELLT) {
                namen.add(stadt.name());
            }
        }
        namen.sort(Comparator.comparing((String n) -> n.toLowerCase(Locale.ROOT))
                .thenComparing(Comparator.naturalOrder()));
        return List.copyOf(namen);
    }

    /** Die Zeilen der Tafel: Kopf, dann hoechstens {@code hoechstens} Namen, sonst LEER. */
    static List<Component> zeilen(Sprache sprache, List<String> namen, int hoechstens) {
        List<Component> zeilen = new ArrayList<>();
        zeilen.add(sprache.eineZeile(FreistadtSatz.VERTEILER_KOPF, Einsatz.keine()));
        if (namen.isEmpty()) {
            zeilen.add(sprache.eineZeile(FreistadtSatz.VERTEILER_LEER, Einsatz.keine()));
            return zeilen;
        }
        for (String name : namen.subList(0, Math.min(hoechstens, namen.size()))) {
            zeilen.add(sprache.eineZeile(FreistadtSatz.VERTEILER_ZEILE, Einsatz.von("name", name)));
        }
        zeilen.add(sprache.eineZeile(FreistadtSatz.VERTEILER_HINWEIS, Einsatz.keine()));
        return zeilen;
    }

    /** Der Befehl, den ein Klick auf einen Stadtnamen tippt. */
    static String warpBefehl(String name) {
        return "/warp freistadt " + name;
    }

    /** Die Chatzeilen nach dem Klick: Kopf, ALLE Namen klickbar, sonst LEER. */
    static List<Component> chatzeilen(Sprache sprache, List<String> namen) {
        List<Component> zeilen = new ArrayList<>();
        zeilen.add(sprache.eineZeile(FreistadtSatz.VERTEILER_KOPF, Einsatz.keine()));
        if (namen.isEmpty()) {
            zeilen.add(sprache.eineZeile(FreistadtSatz.VERTEILER_LEER, Einsatz.keine()));
        }
        for (String name : namen) {
            zeilen.add(sprache.eineZeile(FreistadtSatz.VERTEILER_ZEILE, Einsatz.von("name", name))
                    .clickEvent(ClickEvent.runCommand(warpBefehl(name))));
        }
        return zeilen;
    }

    private final World welt;
    private final String weltschluessel;
    private final int[] abstand;
    private final Supplier<Freistadtbuch> buch;
    private final Sprache sprache;
    private final Logger protokoll;
    private final Clock uhr;
    private final Platzfeuerwerk.Ausfuehrer ausfuehrer;
    private boolean unterwegs;
    private boolean beendet;
    private TextDisplay tafel;
    private Interaction knopf;
    private volatile List<String> namen = List.of();
    private Component text;
    private long zuletztMs = Long.MIN_VALUE / 2;
    private org.bukkit.scheduler.BukkitTask lauf;

    Verteiler(World welt, String weltschluessel, int[] abstand, Supplier<Freistadtbuch> buch,
              Sprache sprache, Logger protokoll, Clock uhr,
              Platzfeuerwerk.Ausfuehrer ausfuehrer) {
        this.welt = welt;
        this.weltschluessel = weltschluessel;
        this.abstand = abstand == null ? null : abstand.clone();
        this.buch = buch;
        this.sprache = sprache;
        this.protokoll = protokoll;
        this.uhr = uhr;
        this.ausfuehrer = ausfuehrer;
    }

    boolean hatTafel() {
        return welt != null && abstand != null;
    }

    void gibLauf(org.bukkit.scheduler.BukkitTask lauf) {
        this.lauf = lauf;
    }

    void beende() {
        beendet = true;
        if (lauf != null) {
            lauf.cancel();
            lauf = null;
        }
        if (tafel != null && tafel.isValid()) {
            tafel.remove();
        }
        if (knopf != null && knopf.isValid()) {
            knopf.remove();
        }
        tafel = null;
        knopf = null;
    }

    /**
     * Der Takt (jede Minute): liest neu, wenn {@link #ERNEUERN_MS} um sind - im Nebenfaden,
     * und nie zwei Auftraege zugleich.
     */
    void schlag() {
        if (!hatTafel() || beendet || unterwegs
                || uhr.millis() - zuletztMs < ERNEUERN_MS) {
            return;
        }
        zuletztMs = uhr.millis();
        Freistadtbuch stadtbuch = buch.get();
        if (stadtbuch == null || weltschluessel == null || weltschluessel.isEmpty()) {
            return;
        }
        unterwegs = true;
        ausfuehrer.nebenher(() -> {
            List<String> gelesen = null;
            try {
                gelesen = lies(stadtbuch, weltschluessel);
            } catch (RuntimeException fehler) {
                // Die alte Tafel bleibt stehen; der naechste Schlag versucht es erneut.
                if (protokoll != null) {
                    protokoll.warning("Verteiler nicht lesbar - "
                            + fehler.getClass().getSimpleName());
                }
            } finally {
                // Auch bei einem Error (z. B. LinkageError) geht der Rueckweg: er gibt
                // "unterwegs" frei, sonst bliebe die Tafel bis zum Neustart alt.
                List<String> ergebnis = gelesen;
                ausfuehrer.zurueck(() -> nimm(ergebnis));
            }
        });
    }

    /** Der Rueckweg im Hauptfaden: Liste und Tafel setzen; nach {@link #beende} verfaellt es. */
    void nimm(List<String> gelesen) {
        unterwegs = false;
        if (beendet || gelesen == null) {
            return;
        }
        namen = gelesen;
        text = Component.join(JoinConfiguration.newlines(),
                zeilen(sprache, namen, TAFEL_HOECHSTENS));
        if (hatTafel()) {
            setze();
        }
    }

    /** Was die Tafel zeigt - fuer die Proben. */
    List<String> namen() {
        return namen;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void beimLaden(EntitiesLoadEvent ereignis) {
        if (!hatTafel() || !welt.equals(ereignis.getWorld())) {
            return;
        }
        for (Entity wesen : ereignis.getEntities()) {
            if (wesen.getScoreboardTags().contains(MERKZEICHEN) && wesen != tafel
                    && wesen != knopf) {
                wesen.remove();
            }
        }
        Location ort = ort();
        if ((ort.getBlockX() >> 4) == ereignis.getChunk().getX()
                && (ort.getBlockZ() >> 4) == ereignis.getChunk().getZ()) {
            setze();
        }
    }

    // HIGH und auch abgesagt: Ein Bauschutz darf den Klick absagen, die eigene Tafel
    // antwortet trotzdem - sie gewaehrt nichts, der Klick tippt nur einen Befehl.
    @EventHandler(priority = EventPriority.HIGH)
    public void beimKlick(PlayerInteractEntityEvent ereignis) {
        if (ereignis.getHand() != EquipmentSlot.HAND
                || !(ereignis.getRightClicked() instanceof Interaction wesen)
                || !wesen.getScoreboardTags().contains(MERKZEICHEN)) {
            return;
        }
        ereignis.setCancelled(true);
        chatzeilen(sprache, namen).forEach(ereignis.getPlayer()::sendMessage);
    }

    private Location ort() {
        Location spawn = welt.getSpawnLocation();
        return new Location(welt, spawn.getBlockX() + abstand[0] + 0.5,
                spawn.getBlockY() + abstand[1], spawn.getBlockZ() + abstand[2] + 0.5);
    }

    /**
     * Das Lesen im Nebenfaden: die Staedte und ihre Auflagen mit EINER Abfrage fuer alle
     * ({@link Freistadtbuch#auflageJeStadt}), nicht eine je Stadt. Fragt nie Bukkit.
     */
    static List<String> lies(Freistadtbuch stadtbuch, String weltschluessel) {
        List<Parzelle> staedte = stadtbuch.staedte(weltschluessel);
        Map<Long, Freistadtbuch.Auflage> stand =
                stadtbuch.auflageJeStadt(weltschluessel, staedte);
        return oeffentliche(staedte, stadt -> stand.get(stadt.id()));
    }

    private void setze() {
        Location ort = ort();
        if (text == null || !welt.isChunkLoaded(ort.getBlockX() >> 4, ort.getBlockZ() >> 4)) {
            return;
        }
        if (tafel == null || !tafel.isValid()) {
            tafel = welt.spawn(ort.clone().add(0.0, 1.5, 0.0), TextDisplay.class);
            tafel.setPersistent(false);
            tafel.addScoreboardTag(MERKZEICHEN);
            tafel.setBillboard(Display.Billboard.VERTICAL);
            tafel.setLineWidth(BREITE);
        }
        if (knopf == null || !knopf.isValid()) {
            knopf = welt.spawn(ort, Interaction.class);
            knopf.setPersistent(false);
            knopf.addScoreboardTag(MERKZEICHEN);
            knopf.setInteractionWidth(2.0F);
            knopf.setInteractionHeight(3.0F);
            knopf.setResponsive(true);
        }
        tafel.text(text);
    }
}
