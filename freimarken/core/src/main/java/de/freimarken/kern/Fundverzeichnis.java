package de.freimarken.kern;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Welche Fundstuecke es gibt - die Liste aus der {@code config.yml}.
 *
 * <p>Dieselbe Bauart wie {@link Rundgangsverzeichnis}: Die Reihenfolge der Datei bleibt,
 * der ERSTE Eintrag zu einem Namen gewinnt, und beklagt wird beim Lesen und nicht hier.
 *
 * <p><b>Nur beim Start gelesen.</b> Eine Stelle ist ein Ort; verschoebe ein Neuladen ihn,
 * haette ein Spieler etwas gefunden, an dem er nie war.
 *
 * <p><b>Zwei Fragen kommen sehr oft</b> und sind darum billig: Bei JEDEM Rechtsklick in der
 * Welt fragt die Wache {@link #klickAm}, und das ist ein Griff in eine Tabelle und keine
 * Schleife. Bei jedem Blockwechsel fragt sie {@link #betreten}, und das laeuft nur ueber
 * die Orte - wenige Quader, drei Vergleiche je Achse.
 */
public final class Fundverzeichnis {

    /**
     * So viele Fundstuecke darf es hoechstens geben.
     *
     * <p>Der Bauherr will "etwa 25, nicht uebersaettigen". Hundert ist das Vierfache und
     * keine Spielregel, sondern eine Schranke gegen eine kaputte Datei.
     */
    public static final int HOECHSTENS = 100;

    /** Ein Block als Schluessel der Klicktabelle. */
    private record Block(int x, int y, int z) {
    }

    private final Map<String, Fundstelle> stellen;

    private final Map<Block, Fundstelle> klicks;

    private final List<Fundstelle> orte;

    private Fundverzeichnis(Map<String, Fundstelle> stellen) {
        this.stellen = stellen;
        Map<Block, Fundstelle> nachBlock = new HashMap<>();
        List<Fundstelle> raeume = new ArrayList<>();
        for (Fundstelle stelle : stellen.values()) {
            if (stelle.art() == Fundstelle.Art.KLICK) {
                Quader ort = stelle.ort();
                nachBlock.putIfAbsent(new Block(ort.vonX(), ort.vonY(), ort.vonZ()), stelle);
            } else {
                raeume.add(stelle);
            }
        }
        this.klicks = Map.copyOf(nachBlock);
        this.orte = List.copyOf(raeume);
    }

    /**
     * Baut das Verzeichnis - der ERSTE Eintrag zu einem Namen gewinnt.
     *
     * <p>Ueberschneidungen werden hier nicht abgewiesen, sondern beim Lesen - dort gibt es
     * den Betreiber, dem man sagen kann, welche zwei Zeilen sich beissen.
     */
    public static Fundverzeichnis ausStellen(List<Fundstelle> stellen) {
        if (stellen == null) {
            throw new IllegalArgumentException("Nichts ist kein Verzeichnis, sondern eine"
                    + " leere Liste");
        }
        if (stellen.size() > HOECHSTENS) {
            throw new IllegalArgumentException("Es gibt hoechstens " + HOECHSTENS
                    + " Fundstuecke, nicht " + stellen.size() + ".");
        }
        Map<String, Fundstelle> karte = new LinkedHashMap<>();
        for (Fundstelle stelle : stellen) {
            if (stelle == null) {
                throw new IllegalArgumentException("Ein Fundstueck in der Liste ist null");
            }
            karte.putIfAbsent(stelle.schluessel(), stelle);
        }
        return new Fundverzeichnis(Collections.unmodifiableMap(karte));
    }

    /** Das leere Verzeichnis - der ausgelieferte Zustand. */
    public static Fundverzeichnis ohneStellen() {
        return ausStellen(List.of());
    }

    public int anzahl() {
        return stellen.size();
    }

    /** Ob es gar keine Fundstuecke gibt - der ausgelieferte Zustand. */
    public boolean leer() {
        return stellen.isEmpty();
    }

    /** Ob es Stellen zum Anklicken gibt - sonst braucht niemand auf Klicks zu hoeren. */
    public boolean hatKlicks() {
        return !klicks.isEmpty();
    }

    /** Ob es Orte gibt - sonst braucht niemand auf Schritte zu hoeren. */
    public boolean hatOrte() {
        return !orte.isEmpty();
    }

    /** Die Stellen in der Reihenfolge der Datei. */
    public List<Fundstelle> alle() {
        return List.copyOf(stellen.values());
    }

    /** Die Stelle mit diesem Namen - oder {@code null}. */
    public Fundstelle mitNamen(String name) {
        if (name == null) {
            return null;
        }
        return stellen.get(name.trim().toLowerCase(Locale.ROOT));
    }

    /** Die Klickstelle auf diesem Block - oder {@code null}. */
    public Fundstelle klickAm(int x, int y, int z) {
        return klicks.get(new Block(x, y, z));
    }

    /**
     * Der Ort, den ein Schritt von {@code von} nach {@code zu} BETRITT - oder {@code null}.
     *
     * <p>Nur das Betreten zaehlt und nicht das Stehen: Wer auf der Turmspitze hin und her
     * geht, wechselt den Block, ohne den Raum zu verlassen - und fragte sonst bei jedem
     * Schritt die Ablage.
     */
    public Fundstelle betreten(int vonX, int vonY, int vonZ, int zuX, int zuY, int zuZ) {
        for (Fundstelle ort : orte) {
            if (ort.enthaelt(zuX, zuY, zuZ) && !ort.enthaelt(vonX, vonY, vonZ)) {
                return ort;
            }
        }
        return null;
    }

    /**
     * Wie viele der GEFUNDENEN Stellen es heute noch gibt.
     *
     * <p>Gezaehlt wird gegen die Datei: Eine Zeile in der Ablage zu einer Stelle, die der
     * Betreiber herausgenommen hat, zaehlt nicht mehr - und die Marke fuer "alle gefunden"
     * ist keine Stelle und zaehlt nie.
     */
    public int davonVorhanden(Set<String> gefunden) {
        if (gefunden == null) {
            throw new IllegalArgumentException("Ohne gefundene Stellen gibt es nichts zu"
                    + " zaehlen - eine leere Menge ist der Normalfall");
        }
        int gezaehlt = 0;
        for (String name : stellen.keySet()) {
            if (gefunden.contains(name)) {
                gezaehlt++;
            }
        }
        return gezaehlt;
    }
}
