package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;

/**
 * Die kuerzesten Wege vieler Startpunkte zu EINEM Ziel, zusammengelegt zu einem Baum
 * [06.12.2026] - die Rechnung hinter {@code /weg}.
 *
 * <p><b>Warum ein Baum und keine Liste:</b> Der Rundgang fuehrt von der letzten Station
 * zur naechsten, also von einem bekannten Ort. {@code /weg} fuehrt von ueberall: Der
 * Spieler steht, wo er sich verlaufen hat. Darum liegen die Punkte nicht in einer Reihe,
 * sondern jeder nennt in {@code nach} den naechsten Punkt Richtung Ziel; das Ziel selbst
 * hat {@code -1}. Von jedem Punkt aus fuehrt die Kette {@code nach} also zum Ziel.
 *
 * <p>Wie beim {@link Rundgangsweg}: vorgerechnet, ohne Bukkit, ohne Uhr. Hier wird nur
 * gemessen - der naechste Punkt, dann der Kette folgen.
 *
 * <p><b>Ein Zyklus oder ein Index ausserhalb der Liste verwirft den ganzen Baum</b>
 * (Ausnahme im Aufbau): Eine Kette, die nie endet, liesse die Spur im Kreis laufen und
 * den Restweg zaehlen, bis der Speicher voll ist.
 *
 * @param punkte die Punkte in Fusshoehe - der Luftblock, in dem ein Spieler steht
 * @param nach   je Punkt der Index des naechsten Punktes zum Ziel; {@code -1} = Ende
 */
public record Wegbaum(List<Rundgangsweg.Punkt> punkte, List<Integer> nach) {

    /** So viele Punkte hat ein Baum hoechstens - er wird je Takt und Spieler gemessen. */
    public static final int HOECHSTE_PUNKTE = 8192;

    public Wegbaum {
        if (punkte == null || nach == null) {
            throw new IllegalArgumentException("Ein Baum braucht punkte und nach");
        }
        if (punkte.isEmpty()) {
            throw new IllegalArgumentException("Ein Baum ohne Punkte fuehrt nirgendwohin");
        }
        if (punkte.size() > HOECHSTE_PUNKTE) {
            throw new IllegalArgumentException("Ein Baum hat hoechstens " + HOECHSTE_PUNKTE
                    + " Punkte, nicht " + punkte.size());
        }
        if (punkte.size() != nach.size()) {
            throw new IllegalArgumentException("punkte hat " + punkte.size() + " Eintraege,"
                    + " nach aber " + nach.size() + " - je Punkt genau einer");
        }
        for (Rundgangsweg.Punkt punkt : punkte) {
            if (punkt == null) {
                throw new IllegalArgumentException("Ein Punkt des Baums ist null");
            }
        }
        for (int i = 0; i < nach.size(); i++) {
            Integer ziel = nach.get(i);
            if (ziel == null || ziel < -1 || ziel >= punkte.size()) {
                throw new IllegalArgumentException("nach[" + i + "] ist " + ziel
                        + ", erlaubt sind -1 und 0 bis " + (punkte.size() - 1));
            }
            if (ziel == i) {
                throw new IllegalArgumentException("nach[" + i + "] zeigt auf sich selbst");
            }
        }
        punkte = List.copyOf(punkte);
        nach = List.copyOf(nach);
        pruefeKetten(nach);
    }

    /**
     * Jede Kette muss enden. Eine Kette gilt als gut, sobald sie auf einen guten Punkt
     * trifft - so wird jeder Punkt hoechstens einmal besucht.
     */
    private static void pruefeKetten(List<Integer> nach) {
        // 0 = unbekannt, 1 = auf der laufenden Kette, 2 = gut
        byte[] stand = new byte[nach.size()];
        for (int start = 0; start < nach.size(); start++) {
            int i = start;
            while (i != -1 && stand[i] == 0) {
                stand[i] = 1;
                i = nach.get(i);
            }
            if (i != -1 && stand[i] == 1) {
                throw new IllegalArgumentException("Die Kette ab Punkt " + start
                        + " laeuft im Kreis (Punkt " + i + " kommt zweimal vor)");
            }
            int j = start;
            while (j != -1 && stand[j] == 1) {
                stand[j] = 2;
                j = nach.get(j);
            }
        }
    }

    /** Der Index des Punktes, der dem Ort am naechsten liegt. */
    public int naechster(double x, double y, double z) {
        int bester = 0;
        double kleinster = Double.MAX_VALUE;
        for (int i = 0; i < punkte.size(); i++) {
            double quadrat = Rundgangsweg.quadrat(x, y, z, Rundgangsweg.mitte(punkte.get(i)));
            if (quadrat < kleinster) {
                kleinster = quadrat;
                bester = i;
            }
        }
        return bester;
    }

    /** Der Punkt, der in der Kette auf diesen folgt - {@code -1}, wenn er der letzte ist. */
    public int folge(int index) {
        return nach.get(index);
    }

    /** Wie lang die Kette ab diesem Punkt ist, in Bloecken - bis zum letzten Punkt. */
    public double laengeAb(int index) {
        double summe = 0;
        int i = index;
        while (nach.get(i) != -1) {
            int j = nach.get(i);
            Rundgangsweg.Ort von = Rundgangsweg.mitte(punkte.get(i));
            summe += Rundgangsweg.abstand(von.x(), von.y(), von.z(),
                    Rundgangsweg.mitte(punkte.get(j)));
            i = j;
        }
        return summe;
    }

    /**
     * Die Spur fuer einen Spieler an diesem Ort.
     *
     * <p>Ab dem naechsten Punkt, und einen weiter, wenn er ihn schon hinter sich hat
     * (er liegt naeher am Folgepunkt als der naechste Punkt selbst). Dann der Kette
     * folgen, so viele Orte wie verlangt. Weiter weg als {@code abweichung} Bloecke vom
     * naechsten Punkt: Luftlinie dorthin - die Richtung, nicht der Weg.
     *
     * @param vorschau   wie viele Orte hoechstens, mindestens 1
     * @param abweichung ab welchem Abstand zum Baum die Spur zurueckzeigt, in Bloecken
     */
    public Rundgangsweg.Spur spur(double x, double y, double z, int vorschau,
                                  int abweichung) {
        if (vorschau < 1) {
            throw new IllegalArgumentException("Eine Spur braucht wenigstens einen Ort,"
                    + " nicht " + vorschau);
        }
        int ab = naechster(x, y, z);
        int folge = nach.get(ab);
        if (folge != -1) {
            Rundgangsweg.Ort hier = Rundgangsweg.mitte(punkte.get(ab));
            Rundgangsweg.Ort danach = Rundgangsweg.mitte(punkte.get(folge));
            if (Rundgangsweg.quadrat(x, y, z, danach)
                    < Rundgangsweg.quadrat(hier.x(), hier.y(), hier.z(), danach)) {
                ab = folge;
            }
        }
        Rundgangsweg.Ort start = Rundgangsweg.mitte(punkte.get(ab));
        double bisStart = Rundgangsweg.abstand(x, y, z, start);
        int restweg = (int) Math.round(bisStart + laengeAb(ab));
        if (bisStart > abweichung) {
            return new Rundgangsweg.Spur(Rundgangsweg.linie(x, y, z, start, vorschau),
                    restweg, Rundgangsweg.Lage.ABSEITS);
        }
        List<Rundgangsweg.Ort> orte = new ArrayList<>();
        for (int i = ab; i != -1 && orte.size() < vorschau; i = nach.get(i)) {
            orte.add(Rundgangsweg.mitte(punkte.get(i)));
        }
        return new Rundgangsweg.Spur(List.copyOf(orte), restweg,
                Rundgangsweg.Lage.AUF_DEM_WEG);
    }
}
