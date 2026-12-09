package de.freimarken.paper;

import de.freimarken.kern.Faehigkeitsart;
import de.freimarken.kern.Faehigkeitswerte;
import de.freimarken.kern.Kettensuche;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Der Massenabbau [08.12.2026, E2, J3]: Aderabbau (Bergmann), Ganzer Stamm (Holzfaeller),
 * Erntesichel (Bauer). Welche Bloecke, sagt {@link Kettensuche} (rein); gebrochen wird jeder
 * Zusatzblock mit {@code player.breakBlock} - NIE {@code breakNaturally} oder
 * {@code setType}. Dann feuert ein echtes BlockBreakEvent, und Schutzwache, Stadtfrieden,
 * Blockbuch, Blockmarken, Verdienst samt Minderung und die Werkzeugabnutzung greifen von
 * selbst.
 *
 * <p>Eigene Riegel nur zwei: der WIEDEREINTRITTS-Merker (die eigenen Ereignisse loesen keine
 * zweite Kette aus; er traegt zugleich den Lohnanteil, den die Verdienstwache liest) und das
 * BUDGET je Tick ({@code je-tick}). Ein Lauf je Spieler. Er endet, wenn ein Block verweigert
 * wird, das Werkzeug fehlt, die Welt wechselt, er geht oder die Wirkung endet (Ende-Haken).
 */
final class Kettenabbau implements Listener {

    private static final Map<Faehigkeitsart, Kettensuche.Form> FORMEN = formen();

    private static Map<Faehigkeitsart, Kettensuche.Form> formen() {
        Map<Faehigkeitsart, Kettensuche.Form> f = new EnumMap<>(Faehigkeitsart.class);
        f.put(Faehigkeitsart.ADERABBAU, Kettensuche.Form.ADER);
        f.put(Faehigkeitsart.GANZER_STAMM, Kettensuche.Form.STAMM);
        f.put(Faehigkeitsart.ERNTESICHEL, Kettensuche.Form.SICHEL);
        return f;
    }

    private record Lauf(Faehigkeitsart art, BukkitTask aufgabe) {
    }

    private final Plugin plugin;
    private final Faehigkeiten faehigkeiten;
    private final Predicate<Block> markiert;
    /** Wer gerade einen Zusatzblock bricht - und mit welchem Lohnanteil. */
    private final Map<UUID, Integer> imAbbau = new ConcurrentHashMap<>();
    private final Map<UUID, Lauf> laeufe = new ConcurrentHashMap<>();

    /** @param markiert ob ein Block gesetzt wurde - dieselbe Frage wie beim Erzspuersinn */
    Kettenabbau(Plugin plugin, Faehigkeiten faehigkeiten, Predicate<Block> markiert) {
        if (plugin == null || faehigkeiten == null || markiert == null) {
            throw new IllegalArgumentException("Der Kettenabbau braucht alle Naehte");
        }
        this.plugin = plugin;
        this.faehigkeiten = faehigkeiten;
        this.markiert = markiert;
    }

    /** Der Lohnanteil in Prozent - 100 ausserhalb eines Zusatzblocks. Fuer die Verdienstwache. */
    int anteil(UUID wer) {
        Integer p = imAbbau.get(wer);
        return p == null ? 100 : p;
    }

    /**
     * Bricht EINEN Zusatzblock unter dem Merker - der Merker gilt genau waehrend der Tat und
     * wird auch bei einem Wurf geloescht.
     */
    boolean brich(UUID wer, int prozent, BooleanSupplier tat) {
        imAbbau.put(wer, prozent);
        try {
            return tat.getAsBoolean();
        } finally {
            imAbbau.remove(wer);
        }
    }

    /** Ob gerade ein Zusatzblock gebrochen wird - dann ist das Ereignis unser eigenes. */
    boolean imEigenenAbbau(UUID wer) {
        return imAbbau.containsKey(wer);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimAbbauen(BlockBreakEvent ereignis) {
        Player wer = ereignis.getPlayer();
        UUID id = wer.getUniqueId();
        if (imEigenenAbbau(id) || laeufe.containsKey(id)) {
            return;
        }
        Faehigkeitswerte w = faehigkeiten.faehigkeiten();
        String hand = handMaterial(wer);
        Block block = ereignis.getBlock();
        for (Map.Entry<Faehigkeitsart, Kettensuche.Form> f : FORMEN.entrySet()) {
            Faehigkeitsart art = f.getKey();
            if (!faehigkeiten.wirkt(id, art)) {
                continue;
            }
            Optional<Faehigkeitswerte.Stelle> stelle = w.stelle(art);
            if (stelle.isEmpty() || !w.passtWerkzeug(stelle.get().beruf(), hand)) {
                continue;
            }
            Faehigkeitswerte.Einstellung e = w.einstellung(art);
            Kettensuche.Form form = f.getValue();
            int radius = form == Kettensuche.Form.SICHEL ? e.zahl("radius") : 0;
            int hoechstens = form == Kettensuche.Form.SICHEL
                    ? (2 * radius + 1) * (2 * radius + 1) - 1 : e.zahl("hoechstens");
            int blaetter = form == Kettensuche.Form.STAMM ? e.zahl("mindest-blaetter") : 0;
            List<Kettensuche.Ort> bloecke = Kettensuche.suche(form,
                    new Kettensuche.Ort(block.getX(), block.getY(), block.getZ()),
                    naht(block.getWorld()), new HashSet<>(e.liste()), hoechstens, blaetter,
                    radius);
            if (!bloecke.isEmpty()) {
                starte(wer, art, stelle.get().beruf(), block.getWorld(), bloecke, e);
            }
            return;
        }
    }

    private void starte(Player wer, Faehigkeitsart art, String beruf, World welt,
                        List<Kettensuche.Ort> bloecke, Faehigkeitswerte.Einstellung e) {
        UUID id = wer.getUniqueId();
        Kettensuche.Lauf lauf = new Kettensuche.Lauf(bloecke, e.zahl("je-tick"));
        int prozent = e.zahl("ketten-lohn-prozent");
        Set<String> liste = new HashSet<>(e.liste());
        BukkitTask aufgabe = plugin.getServer().getScheduler().runTaskTimer(plugin,
                () -> schritt(wer, art, beruf, welt, lauf, prozent, liste), 1L, 1L);
        laeufe.put(id, new Lauf(art, aufgabe));
    }

    /** Ein Tick: hoechstens {@code je-tick} Bloecke, jeder durch alle Wachen. */
    private void schritt(Player wer, Faehigkeitsart art, String beruf, World welt,
                         Kettensuche.Lauf lauf, int prozent, Set<String> liste) {
        UUID id = wer.getUniqueId();
        if (!weiter(wer, art, beruf, welt)) {
            halte(id);
            return;
        }
        for (Kettensuche.Ort o : lauf.naechste()) {
            Block b = welt.getBlockAt(o.x(), o.y(), o.z());
            // Inzwischen veraendert (jemand anders hat ihn abgebaut oder etwas gesetzt):
            // auslassen, nicht brechen. Die Sichel fragt die Reife JETZT noch einmal (ein
            // frisch gesaetes Feld bliebe sonst nicht stehen), und jenseits der Weltgrenze
            // bricht nichts - breakBlock fragt sie nicht, von Hand ginge es dort nicht.
            if (!liste.contains(name(b)) || markiert.test(b)
                    || (art == Faehigkeitsart.ERNTESICHEL && !Verdienstwache.istReif(b))
                    || !welt.getWorldBorder().isInside(b.getLocation())) {
                continue;
            }
            if (!brich(id, prozent, () -> wer.breakBlock(b))) {
                // Verweigert (fremder Grund, Frieden, Laden): Die Kette endet hier.
                halte(id);
                return;
            }
            if (!weiter(wer, art, beruf, welt)) {
                // Das Werkzeug ist zerbrochen oder gewechselt.
                halte(id);
                return;
            }
        }
        if (lauf.fertig()) {
            halte(id);
        }
    }

    private boolean weiter(Player wer, Faehigkeitsart art, String beruf, World welt) {
        return wer.isOnline() && welt.equals(wer.getWorld())
                && faehigkeiten.wirkt(wer.getUniqueId(), art)
                && faehigkeiten.faehigkeiten().passtWerkzeug(beruf, handMaterial(wer));
    }

    private void halte(UUID wer) {
        Lauf l = laeufe.remove(wer);
        if (l != null) {
            l.aufgabe().cancel();
        }
    }

    /** Der Ende-Haken: Endet die Wirkung, endet ihr Lauf. */
    void beende(Player wer, Faehigkeitsart art) {
        Lauf l = laeufe.get(wer.getUniqueId());
        if (l != null && l.art() == art) {
            halte(wer.getUniqueId());
        }
    }

    private static String handMaterial(Player wer) {
        return wer.getInventory().getItemInMainHand().getType().name().toLowerCase(Locale.ROOT);
    }

    private static String name(Block b) {
        return b.getType().name().toLowerCase(Locale.ROOT);
    }

    /** Die Welt als Naht der reinen Suche. */
    private Kettensuche.Naht naht(World welt) {
        return new Kettensuche.Naht() {
            @Override
            public String material(int x, int y, int z) {
                return name(welt.getBlockAt(x, y, z));
            }

            @Override
            public boolean markiert(int x, int y, int z) {
                return markiert.test(welt.getBlockAt(x, y, z));
            }

            @Override
            public boolean natuerlichesBlatt(int x, int y, int z) {
                return welt.getBlockAt(x, y, z).getBlockData() instanceof Leaves blatt
                        && !blatt.isPersistent();
            }

            @Override
            public boolean reif(int x, int y, int z) {
                return Verdienstwache.istReif(welt.getBlockAt(x, y, z));
            }
        };
    }
}
