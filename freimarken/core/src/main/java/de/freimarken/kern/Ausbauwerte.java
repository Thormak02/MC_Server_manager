package de.freimarken.kern;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Die AUSBAUSTUFEN einer Freistadt [07.12.2026, C1] - eine Liste, kein switch.
 *
 * <p>Das Stadtfeld bleibt fest 16 x 16 Zellen. Jede Stufe gibt eine NUTZBARE KANTE in
 * Zellen vor, zentriert im Feld: Stufe 1 (die Gruendung) 10 x 10, die letzte das ganze
 * Feld. Nutzbar heisst: Grundstuecke anlegen und anbieten und Bauen ohne Grundstueck.
 * Was ausserhalb liegt, bleibt Stadtgrund ihres Besitzers - es baut dort nur niemand,
 * und vorhandene Grundstuecke behalten ihr Baurecht. Beim Ausbau geht so nichts
 * verloren.
 *
 * <p><b>Ungerade Restbreite:</b> Der Rand innen beginnt bei {@code (feld - kante) / 2}
 * (abgerundet). Bleibt ein Streifen uebrig, liegt er im OSTEN und SUEDEN (+X/+Z). Die
 * Flaeche waechst damit bei steigender Kante nur, sie schrumpft nie.
 *
 * <p>Eine LEERE Liste schaltet den Ausbau ab: Dann ist das ganze Feld nutzbar, wie vor
 * C1.
 *
 * @param stufen die Stufen in Reihenfolge; Stufe 1 ist die Gruendung und kostet nichts
 */
public record Ausbauwerte(List<Stufe> stufen, Map<Kosmetikart, Integer> schmuckAb) {

    /**
     * Stadtschmuck je Stufe [07.12.2026, C1 Vorteil b]: ab welcher Ausbaustufe eine Art
     * Stadtkosmetik zu haben ist. Fehlt eine Art, gibt es sie ab Stufe 1.
     */
    public static final String PFAD_SCHMUCK = "freistaedte.ausbau.schmuck-ab-stufe";

    /** Die Vorgabe: Stadtbanner ab Stufe 2, Kartenfarbe ab Stufe 3. */
    public static final Map<Kosmetikart, Integer> VORGABE_SCHMUCK = Map.of(
            Kosmetikart.STADTBANNER, 2, Kosmetikart.KARTENFARBE, 3);

    /** Der config-Pfad der Stufenliste. */
    public static final String PFAD_STUFEN = "freistaedte.ausbau.stufen";

    /** Die groesste Kante - ein Stadtfeld traegt 16 Zellen je Kante. */
    public static final int GROESSTE_KANTE = 16;

    /** Der hoechste Preis einer Stufe - wie bei den anderen Geldwerten ein fester Deckel. */
    public static final long HOECHSTPREIS = 1_000_000_000L;

    /**
     * Eine Stufe.
     *
     * @param preis          was der Ausbau AUF diese Stufe aus der Stadtkasse kostet;
     *                       bei Stufe 1 immer 0
     * @param kante          die nutzbare Kante in Zellen, 1 bis 16
     * @param gebuehrHoechst bis zu so viel Prozent Verkaufsgebuehr darf der Stadtbesitzer
     *                       auf dieser Stufe selbst setzen [Nutzer 07.12.2026]; 0 heisst:
     *                       nichts ueber dem Grundwert
     */
    public record Stufe(long preis, int kante, int gebuehrHoechst) {
        public Stufe {
            if (preis < 0L || preis > HOECHSTPREIS) {
                throw new IllegalArgumentException("Der Preis einer Ausbaustufe liegt"
                        + " zwischen 0 und " + HOECHSTPREIS + ", nicht " + preis);
            }
            if (kante < 1 || kante > GROESSTE_KANTE) {
                throw new IllegalArgumentException("Die Kante einer Ausbaustufe liegt"
                        + " zwischen 1 und " + GROESSTE_KANTE + ", nicht " + kante);
            }
            // Die Grenze von Shopregel.gebuehrAuf: Darueber wuerfe jeder Kauf.
            if (!Shopregel.brauchbareGebuehr(gebuehrHoechst)) {
                throw new IllegalArgumentException("Die Hoechstgebuehr liegt zwischen 0"
                        + " und " + Shopregel.HOECHSTE_GEBUEHR_PROZENT + ", nicht "
                        + gebuehrHoechst);
            }
        }
    }

    /**
     * Die Vorgabe [Nutzer 07.12.2026]: 10/12/13/14/16 Zellen, 0/100k/250k/500k/1M, und die
     * Hoechstgebuehr 5/8/10/12/15 Prozent.
     */
    public static final Ausbauwerte VORGABE = new Ausbauwerte(List.of(
            new Stufe(0L, 10, 5),
            new Stufe(100_000L, 12, 8),
            new Stufe(250_000L, 13, 10),
            new Stufe(500_000L, 14, 12),
            new Stufe(1_000_000L, 16, 15)));

    /** Ohne Stufen - der Ausbau ist aus, das ganze Feld nutzbar. */
    public static final Ausbauwerte AUS = new Ausbauwerte(List.of());

    /** Nur die Stufen - der Stadtschmuck nach der Vorgabe. */
    public Ausbauwerte(List<Stufe> stufen) {
        this(stufen, VORGABE_SCHMUCK);
    }

    public Ausbauwerte {
        stufen = stufen == null ? List.of() : List.copyOf(stufen);
        Map<Kosmetikart, Integer> ab = new EnumMap<>(Kosmetikart.class);
        if (schmuckAb != null) {
            for (Map.Entry<Kosmetikart, Integer> e : schmuckAb.entrySet()) {
                if (e.getKey() == null || e.getValue() == null || e.getValue() < 1) {
                    throw new IllegalArgumentException("Stadtschmuck ab Stufe 1 oder hoeher,"
                            + " nicht " + e);
                }
                if (e.getKey().traeger() != Kosmetikart.Traeger.STADT) {
                    throw new IllegalArgumentException(e.getKey().schluessel()
                            + " ist kein Stadtschmuck");
                }
                ab.put(e.getKey(), e.getValue());
            }
        }
        schmuckAb = java.util.Collections.unmodifiableMap(ab);
        int vorher = 0;
        for (int i = 0; i < stufen.size(); i++) {
            Stufe s = stufen.get(i);
            if (i == 0 && s.preis() != 0L) {
                throw new IllegalArgumentException("Stufe 1 ist die Gruendung und kostet"
                        + " nichts extra, nicht " + s.preis());
            }
            // NIE FALLEND: Eine kleinere Kante auf einer hoeheren Stufe naehme beim
            // Ausbau Flaeche weg - genau das darf nie geschehen.
            if (s.kante() < vorher) {
                throw new IllegalArgumentException("Die Kante darf von Stufe zu Stufe nicht"
                        + " fallen: Stufe " + (i + 1) + " hat " + s.kante() + ", davor "
                        + vorher);
            }
            vorher = s.kante();
        }
    }

    /**
     * Die Stufen als eine Zeile - fuer Startbericht und Neuladen, z. B.
     * {@code "1: 10 Zellen; 2: 12 Zellen fuer 100000"}; {@code "AUS"} ohne Stufen.
     */
    public String text() {
        if (!an()) {
            return "AUS";
        }
        StringBuilder zeile = new StringBuilder();
        for (int i = 0; i < stufen.size(); i++) {
            Stufe s = stufen.get(i);
            if (i > 0) {
                zeile.append("; ");
            }
            zeile.append(i + 1).append(": ").append(s.kante()).append('x').append(s.kante())
                    .append(" Zellen");
            if (i > 0) {
                zeile.append(" fuer ").append(s.preis());
            }
            if (s.gebuehrHoechst() > 0) {
                zeile.append(", Gebuehr bis ").append(s.gebuehrHoechst()).append('%');
            }
        }
        return zeile.toString();
    }

    /** Ob der Ausbau an ist - eine leere Liste schaltet ihn ab. */
    public boolean an() {
        return !stufen.isEmpty();
    }

    /**
     * Ob diese Art Stadtschmuck auf dieser Stufe zu haben ist. Ist der Ausbau aus, gilt
     * keine Schranke - es gaebe keinen Weg zur Stufe.
     */
    public boolean schmuckErlaubt(Kosmetikart art, int stufe) {
        return !an() || stufe >= schmuckAb.getOrDefault(art, 1);
    }

    /** Der Stadtschmuck je Stufe als eine Zeile, z. B. {@code "stadtbanner ab 2"}. */
    public String schmuckText() {
        if (schmuckAb.isEmpty()) {
            return "jeder ab Stufe 1";
        }
        StringBuilder zeile = new StringBuilder();
        for (Map.Entry<Kosmetikart, Integer> e : schmuckAb.entrySet()) {
            if (zeile.length() > 0) {
                zeile.append(", ");
            }
            zeile.append(e.getKey().schluessel()).append(" ab ").append(e.getValue());
        }
        return zeile.toString();
    }

    /** Die hoechste Stufe; 1, wenn der Ausbau aus ist. */
    public int hoechste() {
        return Math.max(1, stufen.size());
    }

    /**
     * Die Stufe, die wirklich gilt: in 1..hoechste gezogen. Stand in der Ablage eine
     * hoehere (die Liste wurde gekuerzt), gilt die oberste vorhandene.
     */
    public int wirksam(int stufe) {
        return Math.max(1, Math.min(stufe, hoechste()));
    }

    /** Die Angaben dieser Stufe - leer, wenn es sie nicht gibt. */
    public Optional<Stufe> stufe(int nummer) {
        if (nummer < 1 || nummer > stufen.size()) {
            return Optional.empty();
        }
        return Optional.of(stufen.get(nummer - 1));
    }

    /** Die nutzbare Kante auf dieser Stufe; das ganze Feld, wenn der Ausbau aus ist. */
    public int kante(int stufe) {
        if (!an()) {
            return GROESSTE_KANTE;
        }
        return stufen.get(wirksam(stufe) - 1).kante();
    }

    /** Die Hoechstgebuehr dieser Stufe in Prozent; 0, wenn der Ausbau aus ist. */
    public int gebuehrHoechst(int stufe) {
        return an() ? stufen.get(wirksam(stufe) - 1).gebuehrHoechst() : 0;
    }

    /**
     * Was der Besitzer auf dieser Stufe hoechstens setzen kann - nie unter dem Grundwert,
     * denn der ist die Untergrenze.
     */
    public int gebuehrObergrenze(int grundwert, int stufe) {
        return Math.max(grundwert, gebuehrHoechst(stufe));
    }

    /**
     * DIE EINE KLEMME fuer die WIRKSAME Verkaufsgebuehr einer Stadt. Ohne gesetzten Wert
     * (oder mit dem Ausbau aus) gilt der Grundwert; sonst der gesetzte, gezogen in
     * Grundwert bis Hoechstgebuehr der Stufe. Sank die Hoechstgebuehr nach dem Setzen
     * (Neuladen), gilt so die neue Grenze, ohne dass jemand die Zeile anfasst.
     *
     * @param gesetzt der vom Besitzer gesetzte Satz, oder {@code null}
     */
    public int gebuehrProzent(int grundwert, int stufe, Integer gesetzt) {
        if (!an() || gesetzt == null) {
            return grundwert;
        }
        return Math.max(grundwert, Math.min(gesetzt, gebuehrHoechst(stufe)));
    }

    /** Der erste nutzbare Zellindex (0-basiert, im Feld) bei dieser Kante. */
    public static int randInnen(int kante, int feldZellen) {
        return (feldZellen - kante) / 2;
    }

    /**
     * Ob diese FELDRELATIVE Zelle (0 bis feldZellen - 1 auf beiden Achsen) bei dieser
     * Kante nutzbar ist. Die eine Rechnung fuer Bauwache und Grundstuecksbuch.
     */
    public static boolean nutzbar(int kante, int feldZellen, int relX, int relZ) {
        int von = randInnen(Math.min(kante, feldZellen), feldZellen);
        int bis = von + Math.min(kante, feldZellen) - 1;
        return relX >= von && relX <= bis && relZ >= von && relZ <= bis;
    }
}
