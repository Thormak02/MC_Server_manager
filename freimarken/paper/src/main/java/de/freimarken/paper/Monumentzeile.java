package de.freimarken.paper;

import de.freimarken.kern.Gegnerwerte;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.generator.structure.Structure;
import org.bukkit.util.StructureSearchResult;

/**
 * DIE MONUMENT-ZEILE IM STARTBERICHT [14.12.2026, R49b F49c, V49 Punkt 1]: Je Welt mit einem
 * Vanilla-Auftritt, der an ein Bauwerk gebunden ist ({@code struktur}, heute der Grosse
 * Waechter: monument), sagt eine Zeile, ob das NAECHSTE solche Bauwerk vom Mittelpunkt der
 * Weltgrenze aus innerhalb der Grenze liegt. Kornmark hatte im Probeseed keins - dann zaehlt
 * die Obergrenze neuen Geldes dort einen Topf, den es nie gibt.
 *
 * <p>Billig: dieselbe Frage wie {@code /locate} (Struktur-Startdaten, kein volles Laden von
 * Chunks). Der Umkreis zaehlt RINGE der Bauwerk-Abstaende (javap 26.3:
 * {@code ChunkGenerator.getNearestGeneratedStructure} multipliziert mit {@code spacing}, beim
 * Monument 32 Chunks = 512 Bloecke): die halbe Grenze plus ein Ring, hoechstens
 * {@link #HOECHSTENS_RINGE}.
 * EINMAL je Welt und Serverlauf (Neuladen fragt nicht neu). Nur das naechste Bauwerk zaehlt:
 * Die Grenze ist ein Quadrat, darum sagt "naechstes ausserhalb" nicht sicher "keins innen" -
 * die Zeile nennt den Ort.
 */
final class Monumentzeile {

    /** Ein Suchring: der Abstand der Monumente (Vanilla spacing 32 Chunks). */
    static final int RING_CHUNKS = 32;

    /** Hoechstens so viele Ringe - nie eine ganze Riesengrenze. */
    static final int HOECHSTENS_RINGE = 8;

    /** Welt (Name wie unter welten:) -> fertige Zeile - einmal je Serverlauf. */
    private final Map<String, String> gemerkt = new ConcurrentHashMap<>();

    /**
     * Die Welten mit einem Bauwerk-Auftritt: Welt -> Strukturschluessel (klein, ohne
     * Namensraum, wie in gegner.yml). Sortiert nach Welt.
     */
    static Map<String, String> welten(Gegnerwerte w) {
        Map<String, String> aus = new TreeMap<>();
        if (w == null) {
            return aus;
        }
        w.welten().forEach((welt, auftritte) -> {
            for (Gegnerwerte.Auftritt a : auftritte.values()) {
                if (a.uebernahme() != null && a.uebernahme().struktur() != null
                        && !a.uebernahme().struktur().isBlank()) {
                    aus.putIfAbsent(welt, a.uebernahme().struktur().trim()
                            .toLowerCase(Locale.ROOT));
                }
            }
        });
        return aus;
    }

    /**
     * Die Zeile - rein. {@code gefunden} false: keins im Suchumkreis. Innen heisst: x und z
     * liegen hoechstens die halbe Grenze vom Mittelpunkt entfernt.
     */
    static String zeile(String welt, String struktur, boolean gefunden, int x, int z,
                        double mitteX, double mitteZ, double groesse) {
        String kopf = ("monument".equals(struktur) ? "Monument" : "Bauwerk " + struktur)
                + " innerhalb der Grenze (" + welt + "): ";
        if (!gefunden) {
            return kopf + "nein - keins nahe der Grenze um " + Math.round(mitteX) + "/"
                    + Math.round(mitteZ) + " gefunden (der Topf dort bleibt leer, die"
                    + " Obergrenze zaehlt ihn trotzdem).";
        }
        double halb = groesse / 2.0;
        boolean innen = Math.abs(x - mitteX) <= halb && Math.abs(z - mitteZ) <= halb;
        return kopf + (innen ? "ja - naechstes bei " + x + "/" + z + "."
                : "nein - das naechste bei " + x + "/" + z + " liegt ausserhalb (Grenze "
                + Math.round(groesse) + " um " + Math.round(mitteX) + "/" + Math.round(mitteZ)
                + "); ein anderes innen ist moeglich, aber nicht gefunden.");
    }

    /** Die Suchringe fuer eine Grenze dieser Groesse - halbe Grenze plus einer, 1 bis 8. */
    static int umkreisRinge(double groesse) {
        double halb = Math.max(0.0, groesse) / 2.0;
        return (int) Math.max(1, Math.min(HOECHSTENS_RINGE,
                Math.ceil(halb / (16.0 * RING_CHUNKS)) + 1));
    }

    /**
     * Die Zeilen fuer den Startbericht - je Welt einmal gefragt, danach aus dem Merker.
     * Jede Stoerung wird eine Zeile, nie ein Wurf.
     */
    List<String> bericht(Gegnerwerte w, Function<String, World> weltVonName) {
        List<String> aus = new ArrayList<>();
        welten(w).forEach((welt, struktur) -> {
            String schluessel = welt + "#" + struktur;
            String z = gemerkt.get(schluessel);
            if (z == null) {
                z = frage(welt, struktur, weltVonName);
                // Nur eine Antwort merken - "nicht geladen" oder eine Stoerung fragt neu.
                if (z.contains(" innerhalb der Grenze (")) {
                    gemerkt.put(schluessel, z);
                }
            }
            aus.add(z);
        });
        return aus;
    }

    private static String frage(String welt, String struktur,
                                Function<String, World> weltVonName) {
        try {
            World bukkit = weltVonName.apply(welt);
            if (bukkit == null) {
                return "Bauwerk " + struktur + " in " + welt + ": die Welt ist nicht geladen.";
            }
            Structure s = RegistryAccess.registryAccess().getRegistry(RegistryKey.STRUCTURE)
                    .get(NamespacedKey.minecraft(struktur));
            if (s == null) {
                return "Bauwerk " + struktur + " in " + welt + ": unbekanntes Bauwerk.";
            }
            WorldBorder grenze = bukkit.getWorldBorder();
            Location mitte = grenze.getCenter();
            double groesse = grenze.getSize();
            StructureSearchResult r = bukkit.locateNearestStructure(new Location(bukkit,
                    mitte.getX(), 64, mitte.getZ()), s, umkreisRinge(groesse), false);
            Location ort = r == null ? null : r.getLocation();
            return zeile(welt, struktur, ort != null, ort == null ? 0 : ort.getBlockX(),
                    ort == null ? 0 : ort.getBlockZ(), mitte.getX(), mitte.getZ(), groesse);
        } catch (RuntimeException fehler) {
            return "Bauwerk " + struktur + " in " + welt + ": nicht gefragt ("
                    + fehler.getClass().getSimpleName() + ").";
        }
    }
}
