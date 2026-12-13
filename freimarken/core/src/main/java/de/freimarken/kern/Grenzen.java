package de.freimarken.kern;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Grenzen eines Grundstuecks an einer Stelle [08.12.2026, E3, J6] - die EINE Frage des
 * Vermesserstabs. Sie baut keine eigene Besitzregel: Jede {@link Frage} ist ein Griff auf
 * das Buch, das in seiner Welt ohnehin entscheidet (Besitzbuch, Freistadtbuch, Inselbuch,
 * Wolkenbuch, Ladenverzeichnis), und die erste Antwort gilt - in derselben Reihenfolge wie
 * die Schutzwache (Ladeneinheit vor dem Buch der Welt).
 *
 * <p>Ohne Bukkit: nur Zahlen. Das Rechteck ist in Weltkoordinaten, beide Ecken
 * einschliesslich.
 */
public final class Grenzen {

    /** Was fuer ein Grund es ist. */
    public enum Art {
        PARZELLE, STADT, GRUNDSTUECK, INSEL, WOLKE, LADEN
    }

    /**
     * Ein Grund an der gefragten Stelle.
     *
     * @param besitzer {@code null} = frei
     * @param name     der Name (Laden, Stadt) - oder {@code null}
     */
    public record Grenze(Art art, int vonX, int vonZ, int bisX, int bisZ, UUID besitzer,
                         String name) {
        public Grenze {
            if (art == null || bisX < vonX || bisZ < vonZ) {
                throw new IllegalArgumentException("Unbrauchbare Grenze " + art + " " + vonX
                        + ".." + bisX + " " + vonZ + ".." + bisZ);
            }
        }

        /** Ob niemand ihn hat. */
        public boolean frei() {
            return besitzer == null;
        }

        /** Ob die Stelle darin liegt. */
        public boolean enthaelt(int x, int z) {
            return x >= vonX && x <= bisX && z >= vonZ && z <= bisZ;
        }
    }

    /** Ein Buch, gefragt an einer Stelle - leer, wenn es dort nicht zustaendig ist. */
    @FunctionalInterface
    public interface Frage {
        Optional<Grenze> am(int x, int y, int z);
    }

    private Grenzen() {
    }

    /**
     * Die Grenze an dieser Stelle: die Antwort der ersten zustaendigen Frage. Eine Stoerung
     * einer Frage fliegt hinaus - "frei" waere eine erfundene Auskunft.
     */
    public static Optional<Grenze> am(List<Frage> fragen, int x, int y, int z) {
        for (Frage f : fragen) {
            if (f == null) {
                continue;
            }
            Optional<Grenze> g = f.am(x, y, z);
            if (g != null && g.isPresent()) {
                return g;
            }
        }
        return Optional.empty();
    }

    /**
     * Ein Feld eines Rasters (Markstadt-Parzelle, Freistadt, Insel, Wolke): Nummer =
     * {@code floorDiv(wert, rasterWeite)}, Anfang = Nummer mal Rasterweite, {@code kante}
     * Bloecke breit.
     */
    public static Grenze imRaster(Art art, int rasterWeite, int kante, int nummerX,
                                  int nummerZ, UUID besitzer, String name) {
        if (rasterWeite < 1 || kante < 1 || kante > rasterWeite) {
            throw new IllegalArgumentException("Raster " + rasterWeite + "/" + kante);
        }
        int x = nummerX * rasterWeite;
        int z = nummerZ * rasterWeite;
        return new Grenze(art, x, z, x + kante - 1, z + kante - 1, besitzer, name);
    }

    /**
     * Wie {@link #imRaster(Art, int, int, int, int, UUID, String)}, aber mit rechteckiger
     * Zelle: eigene Weite und Kante je Achse (die Markstadt seit dem 12.12.2026).
     */
    public static Grenze imRaster(Art art, int weiteX, int weiteZ, int kanteX, int kanteZ,
                                  int nummerX, int nummerZ, UUID besitzer, String name) {
        if (weiteX < 1 || weiteZ < 1 || kanteX < 1 || kanteZ < 1 || kanteX > weiteX
                || kanteZ > weiteZ) {
            throw new IllegalArgumentException("Raster " + weiteX + "x" + weiteZ + "/"
                    + kanteX + "x" + kanteZ);
        }
        int x = nummerX * weiteX;
        int z = nummerZ * weiteZ;
        return new Grenze(art, x, z, x + kanteX - 1, z + kanteZ - 1, besitzer, name);
    }

    /** Ein Grundstueck aus Zellen von {@code zellKante} Bloecken. */
    public static Grenze ausZellen(Zellquader flaeche, int zellKante, UUID besitzer) {
        return new Grenze(Art.GRUNDSTUECK, flaeche.vonX() * zellKante,
                flaeche.vonZ() * zellKante, (flaeche.bisX() + 1) * zellKante - 1,
                (flaeche.bisZ() + 1) * zellKante - 1, besitzer, null);
    }

    /** Eine Ladeneinheit - ihr Bereich von oben. */
    public static Grenze ausLaden(Ladeneinheit einheit, UUID mieter) {
        Quader q = einheit.bereich();
        return new Grenze(Art.LADEN, q.vonX(), q.vonZ(), q.bisX(), q.bisZ(), mieter,
                einheit.name());
    }

    /**
     * Die Punkte des Rahmens auf einer Achse: Anfang, Ende und dazwischen hoechstens so
     * viele, dass {@code hoechstens} Punkte je Seite nicht ueberschritten werden.
     */
    public static int schritt(int von, int bis, int hoechstens) {
        int laenge = bis - von + 1;
        return Math.max(1, (laenge + Math.max(1, hoechstens) - 1) / Math.max(1, hoechstens));
    }
}
