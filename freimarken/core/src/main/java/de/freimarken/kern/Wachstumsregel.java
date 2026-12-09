package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Welche Pflanzen ein Wachstumsschub hebt [08.12.2026, J4a] - Giesskanne (Bauer, Stufe 2)
 * und Erntesegen (Bauer, Stufe 3) fragen beide HIER; die Bukkit-Seite ({@code Wachstum})
 * uebersetzt nur. Ohne Bukkit, voll pruefbar.
 *
 * <p>Nur Feldfruechte, die an IHREM Platz reifen ({@link #FELDFRUECHTE}): Melonen- und
 * Kuerbisstaengel tragen ihre Frucht auf den Nachbarblock (vielleicht fremder Grund),
 * Zuckerrohr, Bambus, Kaktus und Seetang wachsen in neue Bloecke, Setzlinge zu Baeumen in
 * fremden Luftraum. Die Kannenpflanze ist zwei Bloecke hoch. Der Leser weist sie ab.
 */
public final class Wachstumsregel {

    /** Die Feldfruechte, die ein Schub heben darf - die Obermenge jeder Liste der Datei. */
    public static final List<String> FELDFRUECHTE = List.of("wheat", "carrots", "potatoes",
            "beetroots", "nether_wart", "torchflower_crop");

    /**
     * Die Vorgabe-Liste von Giesskanne und Erntesegen [Gutachten J4a] - die Feldfruechte OHNE
     * Netherwarze. Der Schub soll nur tun, was Knochenmehl schon kann; an der Netherwarze
     * wirkt Knochenmehl nicht, ein Schub waere dort ein neuer Weg. Der Leser laesst sie
     * trotzdem zu (sie steht in {@link #FELDFRUECHTE}): Wer sie will, traegt sie selbst ein.
     */
    public static final List<String> VORGABE_SCHUB = List.of("wheat", "carrots", "potatoes",
            "beetroots", "torchflower_crop");

    /** Hoehe ueber und unter der Mitte, die ein Schub mitnimmt (ein Hang, ein Beet). */
    public static final int HOEHE = 1;

    private Wachstumsregel() {
    }

    /** Das Feld, so weit der Schub es braucht - Materialnamen klein. */
    public interface Feld {
        /** Das Material an dieser Stelle, klein ({@code wheat}); nie {@code null}. */
        String material(int x, int y, int z);

        /** Das Alter der Pflanze - nur gefragt, wenn das Material in der Liste steht. */
        int alter(int x, int y, int z);

        /** Das hoechste Alter (reif) - kleiner als 1 heisst: waechst nicht. */
        int hoechstesAlter(int x, int y, int z);
    }

    /**
     * Der Setzling zu einem Stammblock ({@code oak_log} -&gt; {@code oak_sapling},
     * {@code mangrove_log} -&gt; {@code mangrove_propagule}) - leer fuer alles andere
     * (Nether-Staemme, Holz, entrindete Staemme).
     */
    public static java.util.Optional<String> setzling(String stamm) {
        if (stamm == null || !stamm.endsWith("_log") || stamm.startsWith("stripped_")) {
            return java.util.Optional.empty();
        }
        String art = stamm.substring(0, stamm.length() - "_log".length());
        return switch (art) {
            case "oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "cherry",
                    "pale_oak" -> java.util.Optional.of(art + "_sapling");
            case "mangrove" -> java.util.Optional.of("mangrove_propagule");
            default -> java.util.Optional.empty();
        };
    }

    /** Eine Pflanze und das Alter, das sie bekommt. */
    public record Schub(Kettensuche.Ort ort, int neuesAlter) {
    }

    /**
     * Die Pflanzen im Quadrat um die Mitte, die wachsen - je Hoehe, dann x, dann z.
     *
     * @param radius   1 = 3x3; Hoehe immer {@link #HOEHE} darueber und darunter
     * @param stufen   so viele Stufen hoeher; 0 = reif
     * @param pflanzen die Materialien, die wachsen duerfen (die Liste der Art)
     */
    public static List<Schub> auswahl(Kettensuche.Ort mitte, int radius, int stufen, Feld feld,
                                      Set<String> pflanzen) {
        if (radius < 0 || stufen < 0) {
            throw new IllegalArgumentException("Radius und Stufen nie negativ");
        }
        List<Schub> s = new ArrayList<>();
        for (int dy = -HOEHE; dy <= HOEHE; dy++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    int x = mitte.x() + dx;
                    int y = mitte.y() + dy;
                    int z = mitte.z() + dz;
                    if (!pflanzen.contains(feld.material(x, y, z))
                            || !FELDFRUECHTE.contains(feld.material(x, y, z))) {
                        continue;
                    }
                    int max = feld.hoechstesAlter(x, y, z);
                    int alt = feld.alter(x, y, z);
                    if (max < 1 || alt >= max) {
                        continue;
                    }
                    int neu = stufen == 0 ? max : Math.min(max, alt + stufen);
                    s.add(new Schub(new Kettensuche.Ort(x, y, z), neu));
                }
            }
        }
        return s;
    }
}
