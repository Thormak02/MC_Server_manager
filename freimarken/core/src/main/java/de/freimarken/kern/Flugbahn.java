package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;

/**
 * Die glatte Bahn eines Drachenflugs [11.12.2026, E40] - eine zentripetale Catmull-Rom-Kurve
 * durch alle
 * Punkte der Route, abgetastet und nach BOGENLAENGE gemessen: Der Drache fliegt gleich
 * schnell, auch wenn die Punkte ungleich weit auseinander liegen. Rein, ohne Server.
 */
public final class Flugbahn {

    /** Abtastschritte je Abschnitt zwischen zwei Punkten. */
    static final int SCHRITTE = 24;

    private final List<Drachenwerte.Punkt> abtast;
    private final double[] bis;

    public Flugbahn(List<Drachenwerte.Punkt> punkte) {
        if (punkte == null || punkte.size() < 2) {
            throw new IllegalArgumentException("Eine Flugbahn braucht zwei Punkte");
        }
        List<Drachenwerte.Punkt> p = List.copyOf(punkte);
        List<Drachenwerte.Punkt> a = new ArrayList<>();
        a.add(p.get(0));
        for (int i = 0; i < p.size() - 1; i++) {
            Drachenwerte.Punkt p0 = p.get(Math.max(0, i - 1));
            Drachenwerte.Punkt p1 = p.get(i);
            Drachenwerte.Punkt p2 = p.get(i + 1);
            Drachenwerte.Punkt p3 = p.get(Math.min(p.size() - 1, i + 2));
            for (int s = 1; s <= SCHRITTE; s++) {
                a.add(kurve(p0, p1, p2, p3, (double) s / SCHRITTE));
            }
        }
        abtast = List.copyOf(a);
        bis = new double[abtast.size()];
        for (int i = 1; i < abtast.size(); i++) {
            bis[i] = bis[i - 1] + abstand(abtast.get(i - 1), abtast.get(i));
        }
    }

    /** Die Laenge der Bahn in Bloecken. */
    public double laenge() {
        return bis[bis.length - 1];
    }

    /** Der Ort bei diesem Anteil der Strecke (0 = Start, 1 = Ende; geklemmt). */
    public Drachenwerte.Punkt bei(double anteil) {
        double t = Math.max(0.0, Math.min(1.0, anteil));
        double ziel = t * laenge();
        if (laenge() <= 0.0) {
            return abtast.get(0);
        }
        int lo = 0;
        int hi = bis.length - 1;
        while (hi - lo > 1) {
            int mitte = (lo + hi) >>> 1;
            if (bis[mitte] < ziel) {
                lo = mitte;
            } else {
                hi = mitte;
            }
        }
        double stueck = bis[hi] - bis[lo];
        double f = stueck <= 0.0 ? 0.0 : (ziel - bis[lo]) / stueck;
        Drachenwerte.Punkt a = abtast.get(lo);
        Drachenwerte.Punkt b = abtast.get(hi);
        return new Drachenwerte.Punkt(a.x() + (b.x() - a.x()) * f, a.y() + (b.y() - a.y()) * f,
                a.z() + (b.z() - a.z()) * f);
    }

    /**
     * Die Blickrichtung (Minecraft-Gierwinkel in Grad, 0 = Sueden) beim Anteil - aus einem
     * kleinen Schritt voraus; am Ende aus dem Schritt davor.
     */
    public float richtung(double anteil) {
        double schritt = laenge() <= 0.0 ? 0.0 : Math.min(0.01, 1.0 / laenge());
        double t = Math.max(0.0, Math.min(1.0, anteil));
        Drachenwerte.Punkt a = bei(t + schritt <= 1.0 ? t : t - schritt);
        Drachenwerte.Punkt b = bei(t + schritt <= 1.0 ? t + schritt : t);
        double dx = b.x() - a.x();
        double dz = b.z() - a.z();
        if (dx == 0.0 && dz == 0.0) {
            return 0.0f;
        }
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /**
     * Ein Punkt der ZENTRIPETALEN Catmull-Rom-Kurve (alpha 0,5, Barry-Goldman) zwischen p1
     * und p2: Sie schiesst bei ungleichen Abstaenden nicht ueber und schlaegt keine
     * Schleife - die gleichmaessige Form flog bei 0, 1, 100 erst rueckwaerts.
     */
    private static Drachenwerte.Punkt kurve(Drachenwerte.Punkt p0, Drachenwerte.Punkt p1,
                                           Drachenwerte.Punkt p2, Drachenwerte.Punkt p3,
                                           double t) {
        double t0 = 0.0;
        double t1 = t0 + knoten(p0, p1);
        double t2 = t1 + knoten(p1, p2);
        double t3 = t2 + knoten(p2, p3);
        if (t2 - t1 <= 0.0) {
            return p1;
        }
        double u = t1 + (t2 - t1) * t;
        double[] a = new double[] {p0.x(), p0.y(), p0.z()};
        double[] b = new double[] {p1.x(), p1.y(), p1.z()};
        double[] c = new double[] {p2.x(), p2.y(), p2.z()};
        double[] d = new double[] {p3.x(), p3.y(), p3.z()};
        double[] e = new double[3];
        for (int i = 0; i < 3; i++) {
            double a1 = mische(a[i], b[i], t0, t1, u);
            double a2 = mische(b[i], c[i], t1, t2, u);
            double a3 = mische(c[i], d[i], t2, t3, u);
            double b1 = mische(a1, a2, t0, t2, u);
            double b2 = mische(a2, a3, t1, t3, u);
            e[i] = mische(b1, b2, t1, t2, u);
        }
        return new Drachenwerte.Punkt(e[0], e[1], e[2]);
    }

    /** Der Knotenabstand: Wurzel der Strecke; ein doppelter Punkt zaehlt als winzig. */
    private static double knoten(Drachenwerte.Punkt a, Drachenwerte.Punkt b) {
        return Math.max(1e-4, Math.sqrt(abstand(a, b)));
    }

    /** Lineare Mischung von x (bei ta) nach y (bei tb) an der Stelle u. */
    private static double mische(double x, double y, double ta, double tb, double u) {
        if (tb - ta <= 0.0) {
            return x;
        }
        return (tb - u) / (tb - ta) * x + (u - ta) / (tb - ta) * y;
    }

    private static double abstand(Drachenwerte.Punkt a, Drachenwerte.Punkt b) {
        double dx = b.x() - a.x();
        double dy = b.y() - a.y();
        double dz = b.z() - a.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}
