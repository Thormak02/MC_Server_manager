package de.freimarken.paper;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;
import org.bukkit.Material;

/**
 * Eine Welt aus einer Karte und die Ankunftshaeuser als Bauplan - fuer Proben ohne Server
 * [R61a].
 *
 * <p>Was nicht eingetragen ist, kommt aus dem Gelaende; ohne Gelaende ist es Luft.
 */
final class Ankunftswelt implements Ankunftsplatz.Grund {

    /** Was an einer unberuehrten Stelle liegt. */
    interface Gelaende {
        Material bei(int x, int y, int z);
    }

    static final int UNTEN = -64;
    static final int OBEN = 200;

    private final Gelaende gelaende;
    private final Map<Long, Material> bloecke = new HashMap<>();
    final Set<String> marken = new HashSet<>();
    int meer = 62;

    Ankunftswelt(Gelaende gelaende) {
        this.gelaende = gelaende;
    }

    private static long stelle(int x, int y, int z) {
        return ((long) (x + 100_000) << 40) | ((long) (z + 100_000) << 16) | (y + 1_000);
    }

    @Override
    public int unten() {
        return UNTEN;
    }

    @Override
    public int oben(int x, int z) {
        for (int y = OBEN; y > UNTEN; y--) {
            if (bei(x, y, z) != Material.AIR) {
                return y;
            }
        }
        return UNTEN;
    }

    @Override
    public Material bei(int x, int y, int z) {
        Material gesetzt = bloecke.get(stelle(x, y, z));
        return gesetzt != null ? gesetzt : gelaende.bei(x, y, z);
    }

    @Override
    public void setze(int x, int y, int z, Material block) {
        bloecke.put(stelle(x, y, z), block);
    }

    /** Ohne Blockregistrierung nur am Namen - fuer die Bloecke dieser Proben genug. */
    @Override
    public boolean fest(int x, int y, int z) {
        String name = bei(x, y, z).name();
        return !(name.endsWith("AIR") || name.endsWith("_CARPET") || name.equals("WATER")
                || name.equals("LAVA") || name.endsWith("RAIL") || name.endsWith("TORCH")
                || name.equals("SHORT_GRASS"));
    }

    @Override
    public int meeresspiegel() {
        return meer;
    }

    @Override
    public boolean vonHand(int x, int y, int z) {
        return marken.contains(x + "/" + y + "/" + z);
    }

    /** Setzt das Haus so, wie der Server es taete - die Luft der Datei eingeschlossen. */
    void stelle(Ankunftsort ort, Map<Ankunftsplatz.Zelle, Material> bauplan) {
        bauplan.forEach((zelle, art) -> setze(ort.x() + zelle.x(), ort.y() + zelle.y(),
                ort.z() + zelle.z(), art));
    }

    /** Dieselbe Welt fuer die Standprobe. */
    Ankunftspunkt.Weltgriff standprobe(int decke) {
        return new Ankunftspunkt.Weltgriff() {
            @Override
            public Material bei(int x, int y, int z) {
                return Ankunftswelt.this.bei(x, y, z);
            }

            @Override
            public boolean fest(int x, int y, int z) {
                return Ankunftswelt.this.fest(x, y, z);
            }

            @Override
            public int bodenHoehe(int x, int z) {
                for (int y = OBEN; y > UNTEN; y--) {
                    if (fest(x, y, z)) {
                        return y;
                    }
                }
                return UNTEN;
            }

            @Override
            public int decke() {
                return decke;
            }
        };
    }

    // === Die Dateien ========================================================

    /** Ein gelesenes Bauwerk. */
    record Datei(List<Integer> masse, Map<Ankunftsplatz.Zelle, Material> bauplan,
                 Set<String> unbekannt, int wesen) {
    }

    /** Liest das Haus aus dem Jar - mit einem eigenen kleinen NBT-Leser. */
    @SuppressWarnings("unchecked")
    static Datei datei(Ankunftshaus haus) {
        try (InputStream roh = Ankunftswelt.class.getResourceAsStream("/" + haus.datei())) {
            if (roh == null) {
                throw new AssertionError(haus.datei() + " fehlt im Jar");
            }
            DataInputStream strom = new DataInputStream(new GZIPInputStream(roh));
            int art = strom.readByte();
            strom.readUTF();
            Map<String, Object> wurzel = (Map<String, Object>) wert(strom, art);
            Set<String> unbekannt = new HashSet<>();
            List<Material> palette = new ArrayList<>();
            for (Object eintrag : (List<Object>) wurzel.get("palette")) {
                String name = (String) ((Map<String, Object>) eintrag).get("Name");
                Material material = null;
                try {
                    material = Material.valueOf(name.replace("minecraft:", "")
                            .toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException fremd) {
                    unbekannt.add(name);
                }
                palette.add(material);
            }
            Map<Ankunftsplatz.Zelle, Material> bauplan = new HashMap<>();
            for (Object eintrag : (List<Object>) wurzel.get("blocks")) {
                Map<String, Object> block = (Map<String, Object>) eintrag;
                List<Object> pos = (List<Object>) block.get("pos");
                bauplan.put(new Ankunftsplatz.Zelle((Integer) pos.get(0),
                                (Integer) pos.get(1), (Integer) pos.get(2)),
                        palette.get((Integer) block.get("state")));
            }
            List<Integer> masse = ((List<Object>) wurzel.get("size")).stream()
                    .map(zahl -> (Integer) zahl).toList();
            return new Datei(masse, bauplan, unbekannt,
                    ((List<Object>) wurzel.get("entities")).size());
        } catch (IOException fehler) {
            throw new AssertionError(haus.datei() + " ist nicht lesbar", fehler);
        }
    }

    private static Object wert(DataInputStream strom, int art) throws IOException {
        return switch (art) {
            case 1 -> strom.readByte();
            case 2 -> strom.readShort();
            case 3 -> strom.readInt();
            case 4 -> strom.readLong();
            case 5 -> strom.readFloat();
            case 6 -> strom.readDouble();
            case 7 -> strom.readNBytes(strom.readInt());
            case 8 -> strom.readUTF();
            case 9 -> {
                int innen = strom.readByte();
                int zahl = strom.readInt();
                List<Object> liste = new ArrayList<>();
                for (int i = 0; i < zahl; i++) {
                    liste.add(wert(strom, innen));
                }
                yield liste;
            }
            case 10 -> {
                Map<String, Object> karte = new HashMap<>();
                for (int innen = strom.readByte(); innen != 0; innen = strom.readByte()) {
                    String name = strom.readUTF();
                    karte.put(name, wert(strom, innen));
                }
                yield karte;
            }
            case 11 -> strom.readNBytes(4 * strom.readInt());
            case 12 -> strom.readNBytes(8 * strom.readInt());
            default -> throw new IOException("unbekannte NBT-Art " + art);
        };
    }
}
