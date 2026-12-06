package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;

/**
 * Der Weg ZU einer Station des Rundgangs - eine Folge von Punkten, und die Rechnung, welche
 * davon ein Spieler gerade sehen soll [05.12.2026].
 *
 * <p><b>Warum es ihn gibt:</b> Der Bauherr fand das Kornmark-Portal in zehn Minuten nicht.
 * Seitdem fuehrt der Rundgang an der Hand - eine Spur, die nur der Spieler sieht und die
 * zur naechsten Station zeigt. Die Punkte kommen VORGERECHNET aus der Datei
 * ({@code rundgang.wege}); die Welt-Seite erzeugt sie aus dem echten Laufmodell der Stadt.
 * Hier wird nichts gesucht, nur gemessen: Ein Pfadsucher im Takt waere die teuerste Zeile
 * des Plugins, und er fande Wege durch Gaerten, die niemand gehen soll.
 *
 * <p><b>Die Punkte liegen in Fusshoehe</b> - der Luftblock, in dem ein Spieler steht -,
 * etwa alle zwei bis drei Bloecke, und der letzte liegt in der Station. Wie hoch die Spur
 * darueber schwebt, entscheidet die Darstellung, nicht der Weg.
 *
 * <p><b>Ein LEERER Weg ist erlaubt und kein Fehler.</b> Fehlt er (oder ist er beim Lesen
 * verworfen worden), zeigt die Spur in Luftlinie zur Mitte der Station - durch Waende,
 * aber in die richtige Richtung. Eine Fuehrung, die ohne Weg verstummt, liesse den Spieler
 * genau dort allein, wo er sie braucht.
 *
 * <p>Ohne Bukkit und ohne Uhr: Die Rechnung laeuft in der Probe so wie im Spiel.
 *
 * @param punkte die Punkte in der Reihenfolge des Weges - vom Start zur Station
 */
public record Rundgangsweg(List<Punkt> punkte) {

    /**
     * So viele Punkte darf ein Weg hoechstens haben.
     *
     * <p>Viertausend Punkte im Abstand von zwei Bloecken sind acht Kilometer - weiter als
     * jeder Weg durch Altfurt. Die Grenze schuetzt den Takt: Er misst je Spieler jeden
     * Punkt seines Weges, und eine versehentlich hineinkopierte Riesenliste machte daraus
     * eine Rechnung, die man im Tick spuert.
     */
    public static final int HOECHSTE_PUNKTE = 4096;

    /** So weit liegen die Punkte einer Luftlinie auseinander - in Bloecken. */
    public static final double SCHRITT = 2.0;

    /** Der leere Weg - der Fall "Weg fehlt". */
    public static final Rundgangsweg OHNE = new Rundgangsweg(List.of());

    /** Ein Punkt des Weges - ganze Blockkoordinaten, in Fusshoehe. */
    public record Punkt(int x, int y, int z) {
    }

    /** Ein Ort der Spur - mitten im Block, so wie er gezeichnet wird. */
    public record Ort(double x, double y, double z) {
    }

    /** Wie die Spur zustande kam. */
    public enum Lage {

        /** Der Spieler ist nah am Weg - die Spur folgt ihm ab dem naechsten Punkt. */
        AUF_DEM_WEG,

        /**
         * Der Spieler ist weit vom Weg - die Spur zeigt in Luftlinie zum naechsten Punkt
         * zurueck. Die Punkte des Weges selbst laegen ausserhalb dessen, was er sieht.
         */
        ABSEITS,

        /** Es gibt keinen Weg - die Spur zeigt in Luftlinie zur Mitte der Station. */
        LUFTLINIE
    }

    /**
     * Was ein Spieler in diesem Augenblick sieht.
     *
     * @param orte    die Orte, an denen gezeichnet wird - hoechstens so viele wie verlangt
     * @param restweg wie weit es noch ist, in ganzen Bloecken, gerundet - auf dem Weg
     *                entlang, sonst in Luftlinie
     * @param lage    wie die Spur zustande kam
     */
    public record Spur(List<Ort> orte, int restweg, Lage lage) {
    }

    public Rundgangsweg {
        if (punkte == null) {
            throw new IllegalArgumentException("Ein Weg ohne Punkteliste - KEIN Weg ist"
                    + " eine leere Liste");
        }
        if (punkte.size() > HOECHSTE_PUNKTE) {
            throw new IllegalArgumentException("Ein Weg hat hoechstens " + HOECHSTE_PUNKTE
                    + " Punkte, nicht " + punkte.size() + ".");
        }
        for (Punkt punkt : punkte) {
            if (punkt == null) {
                throw new IllegalArgumentException("Ein Punkt des Weges ist null");
            }
        }
        punkte = List.copyOf(punkte);
    }

    /** Ob der Weg fehlt. */
    public boolean leer() {
        return punkte.isEmpty();
    }

    /**
     * Die Spur fuer einen Spieler an diesem Ort.
     *
     * <p><b>Ab dem naechsten Punkt, und einen weiter, wenn er ihn schon hinter sich
     * hat.</b> Steht der Spieler zwischen zwei Punkten, ist der naechste womoeglich der
     * hinter ihm; dann zeigte die Spur zuerst zurueck. Liegt er naeher am Folgepunkt als
     * der naechste Punkt selbst, ist jener ueberholt.
     *
     * <p><b>Weit vom Weg</b> (mehr als {@code abweichung} Bloecke bis zum naechsten
     * Punkt) zeigt die Spur in Luftlinie zu diesem Punkt zurueck - die Richtung, nicht
     * der Weg. Der Restweg zaehlt dann den Weg zurueck mit.
     *
     * @param ziel       der Bereich der Station - gebraucht nur, wenn der Weg fehlt
     * @param x          wo der Spieler steht (Fuesse)
     * @param vorschau   wie viele Orte die Spur hoechstens hat, mindestens 1
     * @param abweichung ab welchem Abstand zum Weg er als abseits gilt, in Bloecken
     */
    public Spur spur(Quader ziel, double x, double y, double z, int vorschau,
                     int abweichung) {
        if (ziel == null) {
            throw new IllegalArgumentException("Eine Spur ohne Ziel zeigt nirgendwohin");
        }
        if (vorschau < 1) {
            throw new IllegalArgumentException("Eine Spur braucht wenigstens einen Ort,"
                    + " nicht " + vorschau);
        }
        if (punkte.isEmpty()) {
            Ort mitte = new Ort(ziel.mitteX() + 0.5, ziel.vonY(), ziel.mitteZ() + 0.5);
            return new Spur(linie(x, y, z, mitte, vorschau),
                    (int) Math.round(abstand(x, y, z, mitte)), Lage.LUFTLINIE);
        }
        int naechster = 0;
        double kleinster = Double.MAX_VALUE;
        for (int i = 0; i < punkte.size(); i++) {
            double quadrat = quadrat(x, y, z, mitte(punkte.get(i)));
            if (quadrat < kleinster) {
                kleinster = quadrat;
                naechster = i;
            }
        }
        int ab = naechster;
        if (ab + 1 < punkte.size()) {
            Ort hier = mitte(punkte.get(ab));
            Ort folge = mitte(punkte.get(ab + 1));
            if (quadrat(x, y, z, folge) < quadrat(hier.x(), hier.y(), hier.z(), folge)) {
                ab++;
            }
        }
        Ort start = mitte(punkte.get(ab));
        double bisStart = abstand(x, y, z, start);
        double rest = bisStart;
        for (int i = ab; i + 1 < punkte.size(); i++) {
            Ort von = mitte(punkte.get(i));
            rest += abstand(von.x(), von.y(), von.z(), mitte(punkte.get(i + 1)));
        }
        int restweg = (int) Math.round(rest);
        if (bisStart > abweichung) {
            return new Spur(linie(x, y, z, start, vorschau), restweg, Lage.ABSEITS);
        }
        List<Ort> orte = new ArrayList<>();
        for (int i = ab; i < punkte.size() && orte.size() < vorschau; i++) {
            orte.add(mitte(punkte.get(i)));
        }
        return new Spur(List.copyOf(orte), restweg, Lage.AUF_DEM_WEG);
    }

    /**
     * Orte in Luftlinie vom Spieler zum Ziel, je {@link #SCHRITT} Bloecke, in der Hoehe
     * seiner Fuesse - und nie ueber das Ziel hinaus.
     */
    static List<Ort> linie(double x, double y, double z, Ort ziel, int vorschau) {
        double dx = ziel.x() - x;
        double dz = ziel.z() - z;
        double weit = Math.sqrt(dx * dx + dz * dz);
        List<Ort> orte = new ArrayList<>();
        if (weit < SCHRITT) {
            return List.of();
        }
        for (int schritt = 1; schritt <= vorschau && schritt * SCHRITT <= weit; schritt++) {
            double anteil = schritt * SCHRITT / weit;
            orte.add(new Ort(x + dx * anteil, y, z + dz * anteil));
        }
        return List.copyOf(orte);
    }

    static Ort mitte(Punkt punkt) {
        return new Ort(punkt.x() + 0.5, punkt.y(), punkt.z() + 0.5);
    }

    static double abstand(double x, double y, double z, Ort ort) {
        return Math.sqrt(quadrat(x, y, z, ort));
    }

    static double quadrat(double x, double y, double z, Ort ort) {
        double dx = ort.x() - x;
        double dy = ort.y() - y;
        double dz = ort.z() - z;
        return dx * dx + dy * dy + dz * dz;
    }
}
