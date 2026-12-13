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
 * @param wappen     der Platz des Hauswappens [B17], {@code null} wenn keiner
 * @param stall      der Hof-Stall [13.12.2026, O44n], {@code null} wenn keiner: Wer hier
 *                   Mieter ist und nahe steht, ruft sein Pferd ohne Abklingzeit
 *                   ({@link Hofstall#amStall})
 */
public record Haus(String schluessel, String stufe, String name, String welt,
                   List<Punkt> tueren, List<Quader> bauraum, Punkt schild, Punkt heim,
                   int heimBlick, Wappenort wappen, Punkt stall) {

    /** Ein Block. */
    public record Punkt(int x, int y, int z) {
    }

    /**
     * Der Platz des Hauswappens [09.12.2026, B17]: ein Wandbanner an diesem Block.
     *
     * @param blick wohin die Vorderseite des Banners zeigt, in Grad wie ein Gierwinkel:
     *              0 Sueden, 90 Westen, 180 Norden, 270 Osten - nur diese vier
     */
    public record Wappenort(int x, int y, int z, int blick) {

        public Wappenort {
            if (blick != 0 && blick != 90 && blick != 180 && blick != 270) {
                throw new IllegalArgumentException("Ein Wandbanner blickt nach 0, 90, 180"
                        + " oder 270 Grad, nicht " + blick);
            }
        }

        /** Ob der Block dieser Platz ist. */
        public boolean ist(int bx, int by, int bz) {
            return x == bx && y == by && z == bz;
        }

        /**
         * Die Stuetze [09.12.2026, B18]: der Block, an dem das Banner haengt - hinter der
         * Vorderseite (Sueden blickt, Norden traegt).
         */
        public Punkt stuetze() {
            return switch (blick) {
                case 0 -> new Punkt(x, y, z - 1);
                case 90 -> new Punkt(x + 1, y, z);
                case 180 -> new Punkt(x, y, z + 1);
                default -> new Punkt(x - 1, y, z);
            };
        }

        /** Ob der Block der Platz ODER seine Stuetze ist [B18] - beide gehoeren dem Haus. */
        public boolean traegt(int bx, int by, int bz) {
            Punkt s = stuetze();
            return ist(bx, by, bz) || s.x() == bx && s.y() == by && s.z() == bz;
        }
    }

    /** Ein Haus ohne Wappenplatz - die Form vor B17. */
    public Haus(String schluessel, String stufe, String name, String welt, List<Punkt> tueren,
                List<Quader> bauraum, Punkt schild, Punkt heim, int heimBlick) {
        this(schluessel, stufe, name, welt, tueren, bauraum, schild, heim, heimBlick, null);
    }

    /** Ein Haus ohne Hof-Stall - die Form vor O44n. */
    public Haus(String schluessel, String stufe, String name, String welt, List<Punkt> tueren,
                List<Quader> bauraum, Punkt schild, Punkt heim, int heimBlick,
                Wappenort wappen) {
        this(schluessel, stufe, name, welt, tueren, bauraum, schild, heim, heimBlick, wappen,
                null);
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

    /**
     * DIE Namensregel des Hauses [09.12.2026, B17]: wie das Haus in Saetzen, Menues, am
     * Schild und als Reiseziel heisst - der Name, ohne Namen der Schluessel. Hausseiten,
     * Hausschutz, Hausschildwache und HausBefehle fragen nur hier.
     */
    public String anzeigename() {
        return name;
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

    /**
     * DIE Hausfrage [09.12.2026, B18]: Bauraum, Tuer mit oberer Haelfte, Wappenplatz und
     * seine Stuetze. Hausschutz (Spieler) und Ausbauwache (Physik: Explosion, Kolben, Feuer
     * ...) fragen nur hier - zwei Abschriften liefen auseinander (B17: die Physik sah den
     * Wappenplatz nicht).
     */
    public boolean hausblock(int x, int y, int z) {
        if (enthaelt(x, y, z) || wappen != null && wappen.traegt(x, y, z)) {
            return true;
        }
        for (Punkt tuer : tueren) {
            if (tuer.x() == x && tuer.z() == z && (tuer.y() == y || tuer.y() + 1 == y)) {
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
