package de.freimarken.paper;

import de.freimarken.kern.Buendnisablage;
import de.freimarken.kern.Buendnisbuch;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Kartenbild;
import de.freimarken.kern.Kosmetikablage;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Stadtmarke;
import de.freimarken.kern.Wappen;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * Bringt die Freistaedte auf die Karte - der zehnte Mitfahrer des Spielzeittakts [Plan 15
 * Zeile 18a, K7].
 *
 * <p><b>Ein Mitfahrer und kein eigener Zeitgeber</b> (Plan 8.8). Dadurch erfasst er jedes
 * Gruenden, Aufgeben, Raeumen, Verfallen und Aufwachen einer Stadt, ohne dass eine dieser
 * Taten ihn eigens rufen muesste: Er liest jeden Takt die Staedte und vergleicht. Ein
 * Anschluss je Tat waere eine Liste von Wegen, und der naechste Weg fehlte darin.
 *
 * <p><b>Gerufen wird er ausserdem</b> nach jedem Kauf, Anlegen und Ablegen von
 * Stadtschmuck (ueber den Kosmetikwandel), nach jedem {@code /freimarken neuladen} und nach
 * jedem Start von BlueMap - die letzten zwei ERZWUNGEN, weil BlueMap Marker aus der
 * Schnittstelle nicht speichert und ein Neuladen Saetze und Farben aendern kann.
 *
 * <p><b>Alles im HAUPTFADEN</b>: Er liest die Ablage, und die hat eine Verbindung. Nur das
 * Schreiben der Karte geht hinaus, und das macht das {@link Kartenziel} mit einem
 * unveraenderlichen Stand.
 */
final class Kartenlauf {

    /**
     * Die Arten, die einer STADT gehoeren - aus der Aufzaehlung gerechnet, wie beim Ende
     * einer Stadt. Eine neue Stadtart kommt damit von selbst in die eine Abfrage.
     */
    private static final Set<Kosmetikart> STADTARTEN = stadtarten();

    private final Freistadtbuch buch;
    private final Kosmetikablage ablage;
    private final Supplier<Kosmetikwerte> werte;
    private final Sprache sprache;
    private final Kartenziel ziel;
    private final String weltschluessel;
    private final Logger protokoll;

    /** Was zuletzt an das Ziel ging - {@code null}, solange noch nichts ging. */
    private Kartenziel.Stand zuletzt;

    /**
     * Ein Stand, den das Ziel nebenher NICHT ganz schreiben konnte [R3, K7-Fund 2] - gesetzt
     * aus dessen Faden, gelesen im naechsten Lauf. Ist es der gemerkte, wird er verworfen,
     * und der Lauf schreibt neu, auch ohne Aenderung.
     */
    private final AtomicReference<Kartenziel.Stand> gescheitert = new AtomicReference<>();

    /** Ob der letzte Versuch scheiterte - dann schweigt die Klage bis zum naechsten Erfolg. */
    private boolean gestoert;

    /**
     * Wer das Stadtwappen einer Kasse liest [09.12.2026, E16] - {@code null}, solange keine
     * Wappenrolle da ist; dann steht nur das Banner auf der Karte.
     */
    private volatile Function<UUID, Optional<Wappen>> wappenleser;

    /**
     * Das Stadtwappen je Kasse, AUCH das fehlende [E16, alter K7-Fund 3]: Gelesen wird je
     * Kasse EINMAL, beim ersten Lauf, der sie sieht - nie je Stadt und Minute eine Frage an
     * die Datenbank im Hauptfaden. Erneuert ueber {@link #wappenNeu}, weg ueber
     * {@link #wappenWeg}.
     */
    private final Map<UUID, Optional<Wappen>> wappen = new ConcurrentHashMap<>();

    /** Ob das Lesen eines Stadtwappens scheiterte - die Klage kommt einmal. */
    private boolean wappenGestoert;

    /**
     * Wer die Buendnisse liest [41c] - {@code null}, solange es keine gibt (ohne Freistaedte
     * oder vor dem Einrichten); dann steht kein Buendnis auf der Karte. Gefragt wird EINMAL
     * je Stand, nie je Stadt.
     */
    private volatile Supplier<List<Buendnisbuch.Buendnis>> buendnisleser;

    /**
     * Der Buendnisname je Kassenkennung aus dem letzten gelungenen Lesen [41c]: Scheitert
     * ein Lesen, bleibt dieser Stand auf der Karte, statt die Buendnisse eine Minute lang
     * verschwinden zu lassen.
     */
    private Map<UUID, String> buendnisnamen = Map.of();

    /** Ob das Lesen der Buendnisse scheiterte - die Klage kommt einmal. */
    private boolean buendnisseGestoert;

    /**
     * @param werte          die GELTENDE Kosmetik, beim Gebrauch gefragt - ein Neuladen
     *                       wirkt damit sofort
     * @param weltschluessel der Schluessel der Freistaedtewelt, wie das Buch ihn fuehrt
     */
    Kartenlauf(Freistadtbuch buch, Kosmetikablage ablage, Supplier<Kosmetikwerte> werte,
               Sprache sprache, Kartenziel ziel, String weltschluessel, Logger protokoll) {
        this.buch = buch;
        this.ablage = ablage;
        this.werte = werte;
        this.sprache = sprache;
        this.ziel = ziel;
        this.weltschluessel = weltschluessel;
        this.protokoll = protokoll;
    }

    /**
     * Die Stadtwappen fuer die Karte [09.12.2026, E16] - einmal beim Start. Ohne Leser zeigt
     * die Karte nur Banner.
     */
    void gibWappen(Function<UUID, Optional<Wappen>> leser) {
        wappenleser = leser;
        wappen.clear();
    }

    /**
     * Das Stadtwappen dieser Kasse hat sich geaendert (eingetragen, auch UNGEWISS) - liest es
     * jetzt neu. Scheitert das, wird es beim naechsten Lauf gelesen.
     */
    void wappenNeu(UUID kasse) {
        if (kasse == null) {
            return;
        }
        wappen.remove(kasse);
        wappenVon(kasse);
    }

    /**
     * Die Buendnisse fuer die Karte [41c] - einmal beim Start. Der Leser wird je Stand
     * gefragt; eine Aenderung (Beitritt, Austritt, neuer Name) erscheint damit im naechsten
     * Takt, ohne dass eine Tat die Karte rufen muesste.
     */
    void gibBuendnisse(Supplier<List<Buendnisbuch.Buendnis>> leser) {
        buendnisleser = leser;
    }

    /** Die Stadt endet oder verfaellt - ihr Wappen steht nicht mehr auf der Karte. */
    void wappenWeg(UUID kasse) {
        if (kasse == null) {
            return;
        }
        wappen.put(kasse, Optional.empty());
    }

    /**
     * Das Stadtwappen einer Kasse aus dem Zwischenspeicher - beim ersten Mal gelesen. Wirft
     * der Leser, steht fuer diesen Lauf das Banner da (EINE Klage), und gemerkt wird nichts.
     */
    private Optional<Wappen> wappenVon(UUID kasse) {
        Function<UUID, Optional<Wappen>> leser = wappenleser;
        if (leser == null) {
            return Optional.empty();
        }
        Optional<Wappen> bekannt = wappen.get(kasse);
        if (bekannt != null) {
            return bekannt;
        }
        Optional<Wappen> gelesen;
        try {
            gelesen = leser.apply(kasse);
        } catch (RuntimeException | LinkageError fehler) {
            if (!wappenGestoert) {
                wappenGestoert = true;
                protokoll.warning("Karte: ein Stadtwappen liess sich nicht lesen - "
                        + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                        + ". Bis es geht, steht dort das Banner; diese Zeile kommt einmal.");
            }
            return Optional.empty();
        }
        Optional<Wappen> sicher = gelesen == null ? Optional.empty() : gelesen;
        wappen.put(kasse, sicher);
        return sicher;
    }

    /** Der Takt: schreibt nur, wenn sich etwas geaendert hat. */
    boolean imTakt() {
        return jetzt(false);
    }

    /**
     * Rechnet die Karte und gibt sie weiter, wenn sie anders ist als zuletzt - oder wenn
     * {@code erzwingen} gilt.
     *
     * <p><b>Wirft nie</b>: Ein Fehler hier darf weder den Takt noch einen Kauf noch ein
     * Neuladen kosten. Die Klage steht EINMAL im Protokoll, mit dem Typ des Fehlers - jede
     * Minute dieselbe Zeile waere ein Protokoll, das niemand mehr liest -, und wenn es
     * wieder geht, sagt eine zweite Zeile das. Gemerkt wird nur, was wirklich hinausging:
     * Nach einem Fehler schreibt der naechste Takt, auch wenn sich nichts geaendert hat -
     * auch nach einem Fehler beim Schreiben NEBENHER, den das Ziel zurueckmeldet [R3].
     *
     * @return ob an das Ziel gegeben wurde
     */
    boolean jetzt(boolean erzwingen) {
        try {
            Kartenziel.Stand verworfen = gescheitert.getAndSet(null);
            if (verworfen != null && verworfen == zuletzt) {
                // DERSELBE Stand und nicht nur ein gleicher: Ein spaeterer, der schon
                // hinausging, meldet sein eigenes Scheitern selbst.
                zuletzt = null;
            }
            Kartenziel.Stand stand = stand();
            if (!erzwingen && stand.equals(zuletzt)) {
                return false;
            }
            ziel.zeige(stand, () -> gescheitert.set(stand));
            zuletzt = stand;
            if (gestoert) {
                gestoert = false;
                protokoll.info("Karte: die Freistaedte stehen wieder auf der Karte ("
                        + stand.staedte().size() + " Stadt/Staedte).");
            }
            return true;
        } catch (RuntimeException | LinkageError fehler) {
            zuletzt = null;
            if (!gestoert) {
                gestoert = true;
                protokoll.warning("Karte: die Freistaedte liessen sich nicht auf die Karte"
                        + " bringen - " + fehler.getClass().getSimpleName() + ": "
                        + fehler.getMessage() + ". Jeder Takt versucht es erneut; diese"
                        + " Zeile kommt erst wieder, wenn es einmal geklappt hat.");
            }
            return false;
        }
    }

    /**
     * Der Stand, wie er jetzt ist.
     *
     * <p>Ist die Karte ausgeschaltet ({@code karte.an: false}), wird die Ablage gar nicht
     * erst gefragt: Der Stand traegt dann keine Stadt, und das Ziel nimmt die Ebene weg.
     */
    Kartenziel.Stand stand() {
        Kosmetikwerte kosmetik = werte.get();
        String ebene = sprache.wort(KosmetikSatz.KARTE_EBENE, Einsatz.keine());
        if (!kosmetik.karte().an()) {
            return new Kartenziel.Stand(kosmetik.karte(), ebene, List.of());
        }
        List<Parzelle> staedte = buch.staedte(weltschluessel);
        Map<UUID, Map<Kosmetikart, String>> auswahl = ablage.auswahlAller(STADTARTEN);
        // Die Buergerzahl ALLER Staedte mit EINER Abfrage [R3, K7-Fund 3] - bis R3 ging je
        // Stadt eine an die Datenbank, jede Minute, im Hauptfaden.
        Map<Long, Integer> buerger = buch.buergerJeStadt(weltschluessel, staedte);
        Map<UUID, String> buendnisse = buendnisnamen();
        List<Kartenziel.Stadt> gezeigt = new ArrayList<>();
        for (Stadtmarke marke : Kartenbild.marken(staedte, auswahl,
                stadt -> buerger.getOrDefault(stadt.id(), 0), kosmetik, buch.plan())) {
            List<String> detail = new ArrayList<>(klartext(sprache.bau(
                    KosmetikSatz.KARTE_DETAIL, marke.buerger(),
                    Einsatz.von("stadt", marke.name()).mit("anzahl", marke.buerger()))));
            // [41c] Das Buendnis der Stadt als eigene Zeile darunter - ohne Buendnis keine.
            String buendnis = buendnisse.get(marke.kasse());
            if (buendnis != null) {
                detail.addAll(klartext(sprache.bau(KosmetikSatz.KARTE_BUENDNIS, 1L,
                        Einsatz.von("buendnis", buendnis))));
            }
            gezeigt.add(new Kartenziel.Stadt(marke, detail, wappenVon(marke.kasse())));
        }
        return new Kartenziel.Stand(kosmetik.karte(), ebene, gezeigt);
    }

    /**
     * Der Buendnisname je Kassenkennung einer Mitgliedsstadt [41c] - leer ohne Leser. Wirft
     * der Leser, gilt der letzte gelungene Stand (EINE Klage mit dem Typ des Fehlers, und
     * eine Zeile, wenn es wieder geht).
     */
    private Map<UUID, String> buendnisnamen() {
        Supplier<List<Buendnisbuch.Buendnis>> leser = buendnisleser;
        if (leser == null) {
            return Map.of();
        }
        try {
            Map<UUID, String> namen = new HashMap<>();
            List<Buendnisbuch.Buendnis> alle = leser.get();
            for (Buendnisbuch.Buendnis buendnis : alle == null
                    ? List.<Buendnisbuch.Buendnis>of() : alle) {
                for (Buendnisablage.Mitglied mitglied : buendnis.mitglieder()) {
                    namen.put(mitglied.stadt(), buendnis.name());
                }
            }
            buendnisnamen = Map.copyOf(namen);
            if (buendnisseGestoert) {
                buendnisseGestoert = false;
                protokoll.info("Karte: die Buendnisse lassen sich wieder lesen.");
            }
        } catch (RuntimeException | LinkageError fehler) {
            if (!buendnisseGestoert) {
                buendnisseGestoert = true;
                protokoll.warning("Karte: die Buendnisse liessen sich nicht lesen - "
                        + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                        + ". Bis es geht, steht der letzte Stand auf der Karte; diese Zeile"
                        + " kommt einmal.");
            }
        }
        return buendnisnamen;
    }

    /** Je Zeile ihr Text ohne Farben - die Karte zeigt Klartext. */
    private static List<String> klartext(List<Component> zeilen) {
        List<String> texte = new ArrayList<>();
        for (Component zeile : zeilen) {
            texte.add(PlainTextComponentSerializer.plainText().serialize(zeile));
        }
        return texte;
    }

    private static Set<Kosmetikart> stadtarten() {
        Set<Kosmetikart> arten = EnumSet.noneOf(Kosmetikart.class);
        for (Kosmetikart art : Kosmetikart.values()) {
            if (art.traeger() == Kosmetikart.Traeger.STADT) {
                arten.add(art);
            }
        }
        return java.util.Collections.unmodifiableSet(arten);
    }
}
