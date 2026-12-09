package de.freimarken.kern;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Schreibt den Inhalt eines offenen Bankfach-Fensters zurueck [07.12.2026, J5] - die
 * Reihenfolge, auf der der Schutz gegen Verdopplung steht. Kein Bukkit.
 *
 * <p><b>Im Zweifel geht etwas verloren, nie wird etwas verdoppelt.</b> Zwischen Fenster und
 * Datenbank liegt das Inventar des Spielers, und der Server speichert es zu eigenen Zeiten.
 * Darum drei Schritte, jeder nur, wenn er etwas aendert:
 * <ol>
 *   <li>Datenbank = alter Stand, jeder GEAENDERTE Platz leer (nur, wenn etwas herauskam) -
 *       was herausgenommen wurde, steht nicht mehr im Fach;</li>
 *   <li>das Inventar des Spielers sichern ({@code player.saveData()});</li>
 *   <li>Datenbank = neuer Stand (nur, wenn etwas hineinkam).</li>
 * </ol>
 * Bricht der Server nach 1 ab, fehlt das Herausgenommene (das gesicherte Inventar ist das
 * alte); nach 2 fehlt das Hineingelegte (das Inventar ist ohne es gesichert). Doppelt liegt
 * nie etwas. Reine Richtungen fallen auf die Regel des Entwurfs zurueck: hinein - erst
 * sichern, dann Datenbank; heraus - erst Datenbank, dann sichern. Ein Tausch in einem Tick
 * (Platz A heraus, Platz B hinein) braucht alle drei.
 *
 * <p>Ein Platz gilt als unveraendert, wenn sein Text GLEICH ist - die Schicht darueber gibt
 * einem unveraenderten Stapel seinen alten Text zurueck. Ein halb geleerter Stapel gilt als
 * geaendert und steht in Schritt 1 leer da: mehr Verlust im Absturzfall, nie Verdopplung.
 *
 * <p>Jede Schreibung ist bedingt auf die Version ({@link Bankfachablage#schreibeInhalt}).
 */
public final class Fachschreiber {

    /** Wie das Zurueckschreiben ausging. */
    public enum Ausgang {
        /** Nichts geaendert, nichts geschrieben. */
        UNVERAENDERT,
        /** Geschrieben - {@link Schritt#fach()} traegt die neue Version. */
        GESCHRIEBEN,
        /** Die Zeile hatte sich geaendert - nichts ueberschrieben. Fenster schliessen. */
        VERALTET,
        /** Ein Wurf - Fenster schliessen; {@link Schritt#fach()} ist der letzte gute Stand. */
        GESTOERT
    }

    /**
     * Das Ergebnis.
     *
     * @param fach  der zuletzt sicher geschriebene Stand (neue Version) - bei VERALTET und
     *              GESTOERT der letzte, der ankam
     * @param grund der Fehlertyp bei GESTOERT, sonst leer
     */
    public record Schritt(Ausgang ausgang, Bankfach fach, String grund) {
    }

    private Fachschreiber() {
    }

    /**
     * Schreibt {@code neu} zurueck.
     *
     * @param stand   der zuletzt geschriebene Stand (Version und Inhalt)
     * @param neu     die Plaetze im Fenster jetzt
     * @param sichere sichert das Inventar des Spielers
     */
    public static Schritt schreibe(Bankfachablage ablage, Bankfach stand,
                                   Map<Integer, Abholgut> neu, Runnable sichere) {
        Objects.requireNonNull(ablage);
        Objects.requireNonNull(stand);
        Objects.requireNonNull(sichere);
        SortedMap<Integer, Abholgut> alt = Bankfachinhalt.lies(stand.inhalt());
        SortedMap<Integer, Abholgut> ziel = new TreeMap<>(neu);
        if (alt.equals(ziel)) {
            return new Schritt(Ausgang.UNVERAENDERT, stand, "");
        }
        Bankfach f = stand;
        try {
            SortedMap<Integer, Abholgut> zwischen = zwischen(alt, ziel);
            if (!zwischen.equals(alt)) {
                Optional<Bankfach> geschrieben = ablage.schreibeInhalt(f,
                        Bankfachinhalt.text(zwischen));
                if (geschrieben.isEmpty()) {
                    return new Schritt(Ausgang.VERALTET, f, "");
                }
                f = geschrieben.get();
            }
            sichere.run();
            if (!ziel.equals(zwischen)) {
                Optional<Bankfach> geschrieben = ablage.schreibeInhalt(f,
                        Bankfachinhalt.text(ziel));
                if (geschrieben.isEmpty()) {
                    return new Schritt(Ausgang.VERALTET, f, "");
                }
                f = geschrieben.get();
            }
            return new Schritt(Ausgang.GESCHRIEBEN, f, "");
        } catch (RuntimeException fehler) {
            return new Schritt(Ausgang.GESTOERT, f, fehler.getClass().getSimpleName());
        }
    }

    /**
     * Welche Plaetze ein gescheitertes Fenster dem Spieler zurueckgibt [07.12.2026, Gutachten
     * J5] - die Rechnung ohne Bukkit. {@code zeile} ist die Zeile, FRISCH gelesen nach dem
     * Scheitern, {@code neu} das Fenster.
     *
     * <p>Zurueck geht nur, was sicher nirgends sonst liegt: Steht JEDER Platz der Zeile im
     * Fenster gleich am selben Platz, kommen die Plaetze des Fensters zurueck, die die Zeile
     * nicht kennt. Sonst nichts - eine Verschiebung oder ein geteilter Stapel nach einem Wurf
     * in Schritt 1 liesse den alten Platz in der Zeile UND den neuen beim Spieler stehen.
     * Dann gilt die alte Regel: Verlust statt Verdopplung, das Protokoll nennt alles.
     */
    public static SortedSet<Integer> rueckgabe(Map<Integer, Abholgut> zeile,
                                               Map<Integer, Abholgut> neu) {
        Objects.requireNonNull(zeile);
        Objects.requireNonNull(neu);
        for (Map.Entry<Integer, Abholgut> e : zeile.entrySet()) {
            if (!e.getValue().equals(neu.get(e.getKey()))) {
                return new TreeSet<>();
            }
        }
        SortedSet<Integer> zurueck = new TreeSet<>(neu.keySet());
        zurueck.removeAll(zeile.keySet());
        return zurueck;
    }

    /** Der alte Stand ohne jeden Platz, der sich geaendert hat. */
    static SortedMap<Integer, Abholgut> zwischen(Map<Integer, Abholgut> alt,
                                                 Map<Integer, Abholgut> neu) {
        SortedMap<Integer, Abholgut> z = new TreeMap<>();
        alt.forEach((platz, gut) -> {
            if (gut.equals(neu.get(platz))) {
                z.put(platz, gut);
            }
        });
        return z;
    }
}
