package de.freimarken.kern;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;

/**
 * Das Rueckbau-Journal der Miethaeuser im Arbeitsspeicher [09.12.2026, B8] - rein, ohne
 * Bukkit und ohne Datenbank. Die kuenftige Ausbauwache (B9) fragt es im Hauptfaden; die
 * Ablage ({@link Rueckbauablage}) schreibt sie nur, wenn {@link #merke} {@code true} sagt.
 *
 * <p><b>Die Regel:</b> Die ERSTE Aenderung je Blockort merkt den Ursprung (BlockData-Text).
 * Jede spaetere Aenderung am selben Ort merkt nichts - der Block dort ist dann schon einer
 * des Mieters. Beim Auszug setzt der {@link #rueckbauplan} jeden gemerkten Ort auf seinen
 * Ursprung zurueck.
 *
 * <p><b>Was der Mieter zurueckbekommt</b> ({@link Schritt#gesetztesGut}): der Block, der
 * jetzt an einem gemerkten Ort steht, sofern er keine Luft ist - gleich welcher Ursprung.
 * Ein gemerkter Ort traegt nur dann einen Block, wenn der Mieter ihn gesetzt hat.
 *
 * <p><b>Bedingung an B9 (sonst entsteht ein Doppel):</b> Der ERSTE Abbau eines Orts, dessen
 * Ursprung keine Luft ist (also genau der Abbau, bei dem {@link #merke} {@code true}
 * sagt), darf NICHTS fallen lassen - der Ursprungsblock gehoert dem Haus und kommt beim
 * Rueckbau wieder. Mit dieser Bedingung geht die Rechnung in allen vier Faellen auf
 * (Luft -> Bretter, Stein -> Bretter, Stein -> Stein, Stein -> Luft): Was der Mieter
 * setzte, bekommt er einmal zurueck; was dem Haus gehoerte, steht wieder da.
 *
 * <p>Inhalte gesetzter Behaelter kennt das Journal nicht; die liest der Rueckbau im Spiel.
 */
public final class Rueckbaujournal {

    /**
     * Ein Schritt des Rueckbaus.
     *
     * @param ort           der Block
     * @param ursprung      was dort wieder hinkommt
     * @param gesetztesGut  der BlockData-Text des Mieterblocks, der dort jetzt steht - leer,
     *                      wenn dort Luft ist
     */
    public record Schritt(Haus.Punkt ort, String ursprung, Optional<String> gesetztesGut) {
    }

    private final Map<String, Map<Haus.Punkt, String>> jeHaus = new HashMap<>();
    /** Wem der Hausrat je Haus zusteht [B9] - der ERSTE bekannte Mieter des Hauses. */
    private final Map<String, UUID> mieter = new HashMap<>();

    /**
     * Ein Journal aus den gespeicherten Zeilen - beim Start. Kommt ein Ort doppelt vor,
     * gilt die erste Zeile (dieselbe Regel wie beim Merken).
     */
    public static Rueckbaujournal aus(List<Rueckbaueintrag> zeilen) {
        if (zeilen == null) {
            throw new IllegalArgumentException("Nichts ist keine Liste von Zeilen");
        }
        Rueckbaujournal journal = new Rueckbaujournal();
        for (Rueckbaueintrag zeile : zeilen) {
            journal.merke(zeile.haus(), zeile.mieter(), zeile.ort(), zeile.ursprung());
        }
        return journal;
    }

    /**
     * Merkt den Ursprung eines Orts - nur beim ERSTEN Mal.
     *
     * @return {@code true}, wenn der Ort neu gemerkt wurde (dann schreibt der Aufrufer die
     *         Zeile in die Ablage); {@code false}, wenn er schon gemerkt war
     */
    public synchronized boolean merke(String haus, Haus.Punkt ort, String ursprung) {
        return merke(haus, null, ort, ursprung);
    }

    /**
     * Merkt den Ursprung eines Orts samt dem Mieter, dem der Hausrat zusteht [B9] - nur beim
     * ERSTEN Mal. Der Mieter gilt je Haus; der erste bekannte bleibt (die Neuvermietung ist
     * gesperrt, solange das Haus Zeilen hat - zwei Mieter in einem Journal gibt es nicht).
     */
    public synchronized boolean merke(String haus, UUID wem, Haus.Punkt ort, String ursprung) {
        Rueckbaueintrag.pruefeHaus(haus);
        if (ort == null) {
            throw new IllegalArgumentException("Ohne Ort gibt es nichts zu merken");
        }
        if (ursprung == null || ursprung.isBlank()
                || ursprung.length() > Rueckbaueintrag.HOECHSTE_URSPRUNGSLAENGE) {
            throw new IllegalArgumentException("Ursprung fehlt oder ist zu lang");
        }
        Map<Haus.Punkt, String> orte = jeHaus.computeIfAbsent(haus, h -> new HashMap<>());
        if (wem != null) {
            mieter.putIfAbsent(haus, wem);
        }
        return orte.putIfAbsent(ort, ursprung) == null;
    }

    /** Der gemerkte Ursprung eines Orts - leer, wenn er nicht gemerkt ist. */
    public synchronized Optional<String> ursprung(String haus, Haus.Punkt ort) {
        Map<Haus.Punkt, String> orte = jeHaus.get(haus);
        return orte == null ? Optional.empty() : Optional.ofNullable(orte.get(ort));
    }

    /** Die gemerkten Orte EINES Hauses, nach y, x, z - leer, wenn keine. */
    public synchronized List<Haus.Punkt> orte(String haus) {
        Rueckbaueintrag.pruefeHaus(haus);
        Map<Haus.Punkt, String> orte = jeHaus.get(haus);
        if (orte == null) {
            return List.of();
        }
        List<Haus.Punkt> liste = new ArrayList<>(orte.keySet());
        liste.sort(SpeicherRueckbau.REIHENFOLGE);
        return List.copyOf(liste);
    }

    /**
     * Der Rueckbau eines Hauses: jeder gemerkte Ort, nach y, x, z, mit seinem Ursprung und
     * dem Mieterblock, der dort jetzt steht.
     *
     * @param jetzt der BlockData-Text, der an einem Ort jetzt steht (im Spiel aus der Welt
     *              gelesen) - {@code null} oder leer gilt als Luft
     */
    public synchronized List<Schritt> rueckbauplan(String haus,
            Function<Haus.Punkt, String> jetzt) {
        if (jetzt == null) {
            throw new IllegalArgumentException("Ohne Blick in die Welt kein Rueckbauplan");
        }
        List<Schritt> plan = new ArrayList<>();
        for (Haus.Punkt ort : orte(haus)) {
            String dort = jetzt.apply(ort);
            Optional<String> gut = istLuft(dort) ? Optional.empty() : Optional.of(dort);
            plan.add(new Schritt(ort, jeHaus.get(haus).get(ort), gut));
        }
        return List.copyOf(plan);
    }

    /** Vergisst einen Ort nach seinem Rueckbau - {@code false}, wenn er nicht gemerkt war. */
    public synchronized boolean vergiss(String haus, Haus.Punkt ort) {
        Map<Haus.Punkt, String> orte = jeHaus.get(haus);
        if (orte == null || orte.remove(ort) == null) {
            return false;
        }
        if (orte.isEmpty()) {
            jeHaus.remove(haus);
            mieter.remove(haus);
        }
        return true;
    }

    /** Wem der Hausrat dieses Hauses zusteht [B9] - leer, wenn unbekannt. */
    public synchronized Optional<UUID> mieter(String haus) {
        return Optional.ofNullable(mieter.get(haus));
    }

    /** Die Haeuser mit gemerkten Orten [B9], sortiert - der Rueckbau sucht darin. */
    public synchronized List<String> haeuser() {
        return List.copyOf(new TreeSet<>(jeHaus.keySet()));
    }

    /** Ob ein Haus gemerkte Orte hat [B9] - dann ist es im Rueckbau oder bewohnt. */
    public synchronized boolean hatOrte(String haus) {
        return jeHaus.containsKey(haus);
    }

    /**
     * Ob ein BlockData-Text Luft ist ({@code minecraft:air}, {@code cave_air},
     * {@code void_air}, mit oder ohne Namensraum und Zustand). {@code null} und leer
     * gelten als Luft.
     */
    public static boolean istLuft(String blockdaten) {
        if (blockdaten == null || blockdaten.isBlank()) {
            return true;
        }
        String name = blockdaten.strip();
        int zustand = name.indexOf('[');
        if (zustand >= 0) {
            name = name.substring(0, zustand);
        }
        if (name.startsWith("minecraft:")) {
            name = name.substring("minecraft:".length());
        }
        return name.equals("air") || name.equals("cave_air") || name.equals("void_air");
    }
}
