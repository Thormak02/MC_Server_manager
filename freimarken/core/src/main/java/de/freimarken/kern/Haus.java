package de.freimarken.kern;

import java.util.List;

/**
 * Ein Miethaus oder Hof in Altfurt [08.12.2026, D1] - ein Eintrag unter
 * {@code hausmiete.haeuser}. Ein ORT, kein Wert: nur beim Start gelesen.
 *
 * @param schluessel der Schluessel in der config, zugleich das Wort im Befehl
 * @param stufe      der Name unter {@code hausmiete.stufen} - er bestimmt die Miete
 * @param name       der Anzeigename
 * @param welt       die Welt aller Haeuser ({@code hausmiete.welt})
 * @param tueren     die Tuerbloecke
 * @param bauraum    der Raum des Hauses als Liste von Quadern - nie leer
 * @param schild     der Block des Tuerschilds, {@code null} wenn keiner
 * @param heim       der Ankunftspunkt, {@code null} wenn keiner
 * @param heimBlick  die Blickrichtung am Ankunftspunkt in Grad
 */
public record Haus(String schluessel, String stufe, String name, String welt,
                   List<Punkt> tueren, List<Quader> bauraum, Punkt schild, Punkt heim,
                   int heimBlick) {

    /** Ein Block. */
    public record Punkt(int x, int y, int z) {
    }

    public Haus {
        if (schluessel == null || schluessel.isBlank() || stufe == null || stufe.isBlank()
                || bauraum == null || bauraum.isEmpty()) {
            throw new IllegalArgumentException("Ein Haus braucht Schluessel, Stufe und"
                    + " Bauraum");
        }
        name = name == null || name.isBlank() ? schluessel : name;
        welt = welt == null ? "" : welt;
        tueren = tueren == null ? List.of() : List.copyOf(tueren);
        bauraum = List.copyOf(bauraum);
    }

    /** Ob der Block im Bauraum liegt. */
    public boolean enthaelt(int x, int y, int z) {
        for (Quader q : bauraum) {
            if (q.enthaelt(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    /** Ob ein Quader dieses Hauses den gegebenen schneidet. */
    public boolean schneidet(Quader anderer) {
        for (Quader q : bauraum) {
            if (q.schneidet(anderer)) {
                return true;
            }
        }
        return false;
    }

    /** Ob zwei Haeuser sich ueberlappen. */
    public boolean schneidet(Haus anderes) {
        for (Quader q : anderes.bauraum()) {
            if (schneidet(q)) {
                return true;
            }
        }
        return false;
    }
}
