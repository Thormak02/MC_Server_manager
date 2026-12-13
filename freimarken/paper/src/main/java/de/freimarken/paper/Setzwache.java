package de.freimarken.paper;

import de.freimarken.kern.Blockmarken;
import de.freimarken.kern.Blockort;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.entity.Player;

/**
 * Merkt sich jede Position, an der ein Spieler einen Block gesetzt hat.
 *
 * <p>Das ist der ganze Schritt: <b>ein Block zahlt nur einmal.</b> Noch zahlt nichts - der
 * Verdienst kommt mit Teil E -, und genau darum steht diese Wache VORHER. Der Plan sagt es
 * woertlich: Die Markierung muss stehen, bevor die erste Mark aus Arbeit fliesst; alles,
 * was vorher gesetzt wurde, gilt danach fuer immer als gewachsener Boden. Ein leerer
 * Anfangszustand ist also der richtige, und es ist nichts nachzutragen.
 *
 * <p><b>{@link EventPriority#MONITOR}, und das ist keine Zierde.</b> Die
 * {@link Schutzwache} laeuft auf NORMAL, und nach ihr kann ein anderer Hoerer das Setzen
 * noch abbrechen - eine Weltschutzregel, ein Baurecht eines anderen Plugins. Auf NORMAL
 * markierte diese Wache dann Positionen, an denen nie ein Block entstand: Der Spieler
 * saehe nichts, und die Position waere fuer immer entwertet. MONITOR laeuft als letztes,
 * und {@code ignoreCancelled = true} laesst jedes abgebrochene Ereignis aus. Dass hier
 * nichts am Ereignis geaendert wird, ist die Gegenleistung dafuer - MONITOR darf das nicht,
 * und diese Wache tut es auch nicht.
 *
 * <p><b>Nur das SETZEN, und nur Bloecke.</b> Drei Wege wurden geprueft und bewusst
 * ausgelassen:
 * <ul>
 *   <li><b>Das Abbauen.</b> Es markiert nicht: Wer gewachsenen Boden abbaut, hat dort
 *       nichts gesetzt. Und es LOESCHT auch nicht - die Marke bleibt, sonst waere
 *       Setzen-Abbauen-Setzen die Gelddruckmaschine des Baumeisters.</li>
 *   <li><b>Der Eimer.</b> Ein ausgegossener Eimer setzt einen Block Wasser oder Lava. Er
 *       bleibt aus, und zwar nicht aus Vergesslichkeit: Fluessigkeit ist keine bezahlbare
 *       Setzung, die Marke verhinderte also kein Geld - sie entwertete nur eine Position,
 *       an der spaeter ein echter Block stehen kann. Wer sein Feld unter Wasser setzt und
 *       es spaeter zuschuettet, soll fuer das Zuschuetten bezahlt werden.</li>
 *   <li><b>Der Klickweg.</b> Hacke, Schaufel und Knochenmehl AENDERN einen vorhandenen
 *       Block, sie setzen keinen. Ackerboden ist derselbe gewachsene Boden wie vorher.</li>
 * </ul>
 *
 * <p><b>Die zwei Weltregeln der Berufe [J44, Entscheid 12.12.2026]</b> haengen an DERSELBEN
 * Marke und darum hier:
 * <ul>
 *   <li><b>Der Kolben nimmt die Marke mit.</b> Schiebt oder zieht er einen markierten
 *       Block, bekommt der ZIELORT eine Marke - sonst stuende der gesetzte Block danach
 *       unmarkiert da und zahlte beim Abbauen wie gewachsener Boden (ein gesetzter Kuerbis,
 *       einmal geschoben, waere eine Ernte). Die alte Marke bleibt, wie jede Marke: Sie
 *       kostet hoechstens eine Auszahlung, sie druckt kein Geld. Ein UNmarkierter Block
 *       bleibt unmarkiert - gewachsener Boden zahlt einmal, wo immer er liegt.</li>
 *   <li><b>Der Generator formt markiert.</b> Was Lava und Wasser formen und in
 *       {@code verdienst.generator} steht (Pflasterstein, Stein, Basalt, Obsidian), bekommt
 *       an seiner Stelle eine Marke und zahlt beim Abbauen nichts. Eine LEERE Liste
 *       schaltet die Regel ab.</li>
 * </ul>
 */
final class Setzwache implements Listener {

    /**
     * Was nach einer NEUEN Marke zu zahlen ist - hier haengt Teil E ein.
     *
     * <p>Eine Naht und nicht die Verdienstwache selbst: Diese Wache markiert, und das
     * Zahlen ist eine andere Sache. Umgekehrt muss es aber DIESER Zweig sein, der zahlt -
     * ein zweiter Hoerer auf MONITOR laese die Marke erst nach dem Schreibzug hier und
     * zahlte nie. Die Naht loest beides: eine Aufgabe je Klasse, ein Zweig je Ereignis.
     */
    interface Zahlmeister {
        void zahle(Player wer, Material art, int neueMarken);
    }

    /**
     * Was von dem Gesetzten nachwaechst - und darum KEINE Marke bekommt.
     *
     * <p>Die eine Ausnahme von "ein Block zahlt nur einmal", und sie ist noetig, weil
     * Saatgut auf DERSELBEN Position liegt wie die reife Pflanze: Ein von Hand gesaetes
     * Feld wuerde mit Marke nie etwas einbringen, und der Bauer verdiente an seinem Acker
     * gar nichts.
     *
     * <p>Eine Naht und keine Liste hier: WELCHE Bloecke nachwachsen, steht in der
     * {@code config.yml} ({@code verdienst.saatgut}) und ist neuladbar. Diese Wache fragt
     * bei jedem Setzen neu - so wirkt eine Aenderung sofort, ohne dass sie einen Stand
     * haelt, der veralten kann.
     */
    interface Saatgut {

        /** Ob dieser gesetzte Block ohne Marke bleibt. */
        boolean waechstNach(Material art);
    }

    private final Blockmarken marken;

    private final Zahlmeister zahlmeister;

    private final Saatgut saatgut;

    /** Im Haus kein Setzlohn [B12, Muster Verdienstwache B10] - die Hausfrage des Schutzes. */
    private volatile java.util.function.Predicate<org.bukkit.Location> imHaus = ort -> false;

    /**
     * In welchen Welten markiert wird - die Weltschluessel, nicht die Namen.
     *
     * <p>Mehrere Welten und nicht eine, anders als bei der {@link Schutzwache}: Die
     * verdienenden Berufe arbeiten gar nicht in der Markstadt - Bergmann, Holzfaeller,
     * Bauer und Jaeger sind in Hochwald und Kornmark unterwegs. Eine Wache, die nur die
     * Markstadt sieht, markierte genau dort nicht, wo gearbeitet wird.
     *
     * <p>Die Menge kommt aus den Welten, die Freimarken selbst baut, und wird nicht
     * zusaetzlich eingestellt: Sie steht damit an EINER Stelle, naemlich im Abschnitt
     * {@code welten:}. Eine zweite Liste liefe auseinander, sobald jemand eine Welt
     * hinzufuegt.
     */
    private final Set<String> welten;

    Setzwache(Blockmarken marken, Set<String> welten, Zahlmeister zahlmeister,
              Saatgut saatgut) {
        if (marken == null) {
            throw new IllegalArgumentException("Ohne Marken gibt es nichts zu merken");
        }
        if (zahlmeister == null) {
            throw new IllegalArgumentException("Ohne Zahlmeister waere die Marke nur"
                    + " halb: Sie entwertete die Position, ohne das erste Setzen zu"
                    + " bezahlen");
        }
        if (saatgut == null) {
            throw new IllegalArgumentException("Ohne die Saatgutfrage bekaeme jeder"
                    + " gesaete Halm eine Marke, und ein Acker brachte nie etwas ein");
        }
        if (welten == null || welten.isEmpty()) {
            throw new IllegalArgumentException("Ohne Welten markiert diese Wache nichts -"
                    + " eine leere Menge ist ein Zweig, der nie etwas tut, und das faellt"
                    + " erst mit Teil E auf: Dann zahlt jeder Block jedes Mal.");
        }
        this.marken = marken;
        this.welten = Set.copyOf(welten);
        this.zahlmeister = zahlmeister;
        this.saatgut = saatgut;
    }

    /**
     * Ein gesetzter Block - oder bei einem Bett, einer Tuer und einer grossen Blume zwei.
     *
     * <p>Duenn gehalten wie jeder Ereigniszweig dieses Projekts: Das Ereignis wird in
     * einfache Werte uebersetzt, entschieden wird in {@link #merke}. So ist die
     * Entscheidung ohne Server pruefbar, und was hier bleibt, ist die Uebersetzung.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimSetzen(BlockPlaceEvent ereignis) {
        if (saatgut.waechstNach(ereignis.getBlock().getType())) {
            // KEINE Marke und KEIN Lohn, und beides aus einem Grund: Saatgut liegt auf
            // derselben Position wie die reife Pflanze. Mit Marke brachte der Acker
            // nichts ein; mit Lohn fuers Saeen waere das Saeen selbst die kleine
            // Maschine - saeen, umschlagen, saeen. Bezahlt wird die ERNTE.
            return;
        }
        gesetzt(ereignis.getPlayer(), () -> ereignis.getBlock().getType(), orteAus(ereignis),
                // Im Haus markiert, zahlt aber nie [B12] - wie die Leihgabe.
                imHaus.test(ereignis.getBlock().getLocation())
                        || Leihgaben.istLeihgabe(ereignis.getItemInHand()));
    }

    /** Was beim Formen eine Marke bekommt [J44] - ohne Frage (Proben): nichts. */
    private volatile java.util.function.Predicate<Material> generator = art -> false;

    /**
     * Die Generatorfrage hereingeben [J44] - bei JEDEM Formen neu gefragt, damit eine
     * Aenderung an {@code verdienst.generator} sofort nach dem Neuladen wirkt.
     */
    void gibGeneratorfrage(java.util.function.Predicate<Material> frage) {
        generator = frage == null ? art -> false : frage;
    }

    /**
     * Ein Kolben schiebt [J44] - die Marke wandert mit. MONITOR mit {@code ignoreCancelled}:
     * Ein abgebrochener Schub (Ladenschutz, Weltregel) bewegt nichts und markiert nichts.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimKolbenSchieben(BlockPistonExtendEvent ereignis) {
        verschoben(orteVon(ereignis.getBlocks()), ereignis.getDirection());
    }

    /**
     * Ein Kolben zieht [J44] - {@code getOppositeFace()}: Die Richtung zeigt AUCH beim
     * Einfahren vom Kolben weg (an der paper-api gemessen, siehe {@link Weltwache}); der
     * gezogene Block wandert einen Schritt ZURUECK zum Kolben.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimKolbenZiehen(BlockPistonRetractEvent ereignis) {
        verschoben(orteVon(ereignis.getBlocks()), ereignis.getDirection().getOppositeFace());
    }

    /**
     * Lava und Wasser formen einen Block [J44] - steht er in der Generatorliste, bekommt
     * seine Stelle eine Marke. Kein Lohn, keine Frage nach einem Spieler: Es gibt keinen.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void beimFormen(BlockFormEvent ereignis) {
        geformt(ortVon(ereignis.getBlock()), ereignis.getNewState().getType());
    }

    /**
     * Bewegte Bloecke - pruefbar [J44]. ERST alle Herkunftsmarken lesen, DANN die Ziele
     * markieren: In einer geschobenen Reihe ist das Ziel des einen die Herkunft des
     * naechsten, und eine vorher gesetzte Zielmarke machte den gewachsenen Nachbarn
     * faelschlich zum gesetzten.
     *
     * @return wie viele Zielmarken NEU sind
     */
    int verschoben(List<Blockort> herkunft, BlockFace richtung) {
        return verschoben(herkunft, richtung.getModX(), richtung.getModY(),
                richtung.getModZ());
    }

    /** Dasselbe mit dem Schritt als Zahlen - ohne Bukkit-Aufzaehlung pruefbar. */
    int verschoben(List<Blockort> herkunft, int dx, int dy, int dz) {
        List<Blockort> ziele = new ArrayList<>();
        for (Blockort ort : herkunft) {
            if (welten.contains(ort.welt()) && marken.istMarkiert(ort)) {
                ziele.add(new Blockort(ort.welt(), ort.x() + dx, ort.y() + dy,
                        ort.z() + dz));
            }
        }
        return ziele.isEmpty() ? 0 : marken.markiereAlle(ziele);
    }

    /**
     * Ein geformter Block - pruefbar [J44]. Markiert, wenn die Welt dabei ist und die Art
     * in der Generatorliste steht; sonst nichts (Schnee, Eis, Beton bleiben, wie sie sind).
     *
     * @return ob die Marke NEU ist
     */
    boolean geformt(Blockort ort, Material art) {
        if (!welten.contains(ort.welt()) || !generator.test(art)) {
            return false;
        }
        return marken.markiere(ort);
    }

    private static List<Blockort> orteVon(List<Block> bloecke) {
        List<Blockort> orte = new ArrayList<>(bloecke.size());
        for (Block block : bloecke) {
            orte.add(ortVon(block));
        }
        return orte;
    }

    /** Die Hausfrage hereingeben [B12]: im Haus zahlt Setzen nichts. */
    void gibHausfrage(java.util.function.Predicate<org.bukkit.Location> frage) {
        imHaus = frage == null ? ort -> false : frage;
    }

    /**
     * Markieren und zahlen - pruefbar. Eine LEIHGABE in der Hand [J4g, Leih-Geruest]
     * markiert, zahlt aber nie: Sonst bekaeme der Baumeister fuer jede neue Luftposition
     * seines Geruests Setzlohn. Die Marke bleibt nach dem Verschwinden stehen - ein
     * spaeterer echter Block genau dort zahlt keinen Setzlohn mehr (hingenommen).
     */
    void gesetzt(org.bukkit.entity.Player wer, java.util.function.Supplier<Material> art,
                 List<Blockort> orte, boolean geliehen) {
        int neue = merke(orte);
        if (neue <= 0 || geliehen) {
            // Nichts Neues - und darum wird auch nicht nach der Blockart gefragt. Der
            // Zahlmeister bekaeme sonst eine Null und muesste sie wegwerfen, und die Art
            // eines Blocks zu lesen ist Arbeit fuer nichts.
            return;
        }
        // Die Zahl der NEUEN Marken ist die Zahl der Positionen, die noch nie bezahlt
        // wurden - genau das, was Teil E braucht. Erst markieren, dann zahlen: Andersherum
        // zahlte ein Absturz zwischen beiden Schritten fuer eine Position, die danach
        // unmarkiert dasteht, und sie zahlte noch einmal.
        zahlmeister.zahle(wer, art.get(), neue);
    }

    /**
     * Der gemeinsame Hals - hier wird die Welt geprueft und markiert.
     *
     * <p>Die Weltpruefung steht HIER und nicht im Zweig: Ein Ort traegt seine Welt, und so
     * ist die Pruefung mit einfachen Werten pruefbar. Ein {@code markiereAlle} fuer die
     * ganze Liste und nicht je Ort eine Marke: Ein Bett liegt in einem Abschnitt, und die
     * Chunkfassung schreibt dessen 512-Byte-Feld dann einmal statt zweimal.
     *
     * @return wie viele Marken NEU sind - heute nur fuer die Proben, mit Teil E die Zahl
     *         der Positionen, die zahlen
     */
    int merke(List<Blockort> orte) {
        List<Blockort> eigene = new ArrayList<>();
        for (Blockort ort : orte) {
            if (welten.contains(ort.welt())) {
                eigene.add(ort);
            }
        }
        return eigene.isEmpty() ? 0 : marken.markiereAlle(eigene);
    }

    /**
     * Die Positionen, die dieses Setzen belegt.
     *
     * <p>{@link BlockMultiPlaceEvent} erbt von {@link BlockPlaceEvent} und kommt durch
     * denselben Zweig - ein Bett, eine Tuer, eine grosse Blume, eine Truhe mit zwei
     * Haelften. Ohne {@code getReplacedBlockStates} waere nur die eine Haelfte markiert,
     * und die andere brachte beim Abbauen Geld: ein halber Block aus jeder Tuer.
     *
     * <p>Eine Menge mit Reihenfolge, weil der gesetzte Block in der Liste der ersetzten
     * Zustaende meist schon enthalten ist - zweimal derselbe Ort waere keine zweite Marke,
     * aber eine zweite Zeile in der Antwort.
     */
    private static List<Blockort> orteAus(BlockPlaceEvent ereignis) {
        Set<Blockort> orte = new LinkedHashSet<>();
        orte.add(ortVon(ereignis.getBlock()));
        if (ereignis instanceof BlockMultiPlaceEvent mehrere) {
            for (BlockState zustand : mehrere.getReplacedBlockStates()) {
                orte.add(new Blockort(zustand.getWorld().key().asString(),
                        zustand.getX(), zustand.getY(), zustand.getZ()));
            }
        }
        return List.copyOf(orte);
    }

    private static Blockort ortVon(Block block) {
        return new Blockort(block.getWorld().key().asString(),
                block.getX(), block.getY(), block.getZ());
    }
}
