package de.freimarken.paper;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * "Weit hinaus" [R61b, Nutzer 23.12.2026]: aus dem Ankunftshaus einer Farmwelt an eine
 * zufaellige Stelle weit draussen - {@code /warp weit}.
 *
 * <p>Nur aus dem Haus: So bleibt es der Aufbruch zum Abbauen und wird kein freier Weg, um
 * unterwegs den Ort zu wechseln. Je Spieler beginnt hoechstens eine Suche in
 * {@link #ABSTAND_MS}, denn jede kann neue Chunks erzeugen.
 */
final class Weitreise {

    static final String ARGUMENT = "weit";
    /** So oft wird hoechstens neu gewuerfelt - Meer, Lava, Baumkronen. */
    static final int VERSUCHE = 12;
    static final long ABSTAND_MS = 60_000L;
    /** Der Ring, in dem das Ziel liegt, als Anteil der halben Weltkante. */
    static final double VON = 0.35;
    static final double BIS = 0.9;
    /** Eine Welt ohne gesetzte Grenze misst 60 Millionen Bloecke - so weit fuehrt nichts. */
    static final double HALBE_KANTE_HOECHSTENS = 10_000.0;
    /** Die Spalten, die in einem geladenen Chunk angesehen werden. */
    private static final int[] SPALTEN = {8, 3, 13};

    private final Reise reise;
    private final Sprache sprache;
    private final Predicate<Location> imHaus;
    private final Predicate<World> farmwelt;
    /** Ob hier jemandem der Boden gehoert (Hochwald-Sicherung). */
    private final BiFunction<World, int[], Boolean> vergeben;
    private final Chunkbereit chunk;
    private final Function<World, Ankunftspunkt.Weltgriff> boden;
    private final DoubleSupplier zufall;
    private final LongSupplier uhrMs;
    /** Wann seine letzte SUCHE begann - die Suche kostet die Chunks, nicht der Sprung. */
    private final Map<UUID, Long> zuletzt = new ConcurrentHashMap<>();
    private final Logger protokoll;

    Weitreise(Reise reise, Sprache sprache, Predicate<Location> imHaus,
              Predicate<World> farmwelt, BiFunction<World, int[], Boolean> vergeben,
              Chunkbereit chunk, Function<World, Ankunftspunkt.Weltgriff> boden,
              DoubleSupplier zufall, LongSupplier uhrMs, Logger protokoll) {
        this.reise = reise;
        this.sprache = sprache;
        this.imHaus = imHaus;
        this.farmwelt = farmwelt;
        this.vergeben = vergeben;
        this.chunk = chunk;
        this.boden = boden;
        this.zufall = zufall;
        this.uhrMs = uhrMs;
        this.protokoll = protokoll;
    }

    /** Ob es in dieser Welt "Weit hinaus" gibt. */
    boolean gilt(World welt) {
        return welt != null && farmwelt.test(welt);
    }

    void los(Player wer) {
        World welt = wer.getWorld();
        if (!gilt(welt) || !imHaus.test(wer.getLocation())) {
            sage(wer, AnkunftsSatz.WEIT_NUR_HAUS, Einsatz.keine());
            return;
        }
        Long vorher = zuletzt.get(wer.getUniqueId());
        long rest = vorher == null ? 0L : ABSTAND_MS - (uhrMs.getAsLong() - vorher);
        if (rest > 0L) {
            sage(wer, AnkunftsSatz.WEIT_WARTEN,
                    Einsatz.von("sekunden", (rest + 999L) / 1_000L));
            return;
        }
        zuletzt.put(wer.getUniqueId(), uhrMs.getAsLong());
        sage(wer, AnkunftsSatz.WEIT_SUCHT, Einsatz.keine());
        versuche(wer, welt, 1);
    }

    private void versuche(Player wer, World welt, int nr) {
        if (nr > VERSUCHE || !wer.isOnline() || !welt.equals(wer.getWorld())) {
            if (nr > VERSUCHE && wer.isOnline()) {
                sage(wer, AnkunftsSatz.WEIT_NICHTS, Einsatz.keine());
            }
            return;
        }
        var rand = welt.getWorldBorder();
        int[] ort = wuerfle(rand.getCenter().getBlockX(), rand.getCenter().getBlockZ(),
                Math.min(rand.getSize() / 2.0, HALBE_KANTE_HOECHSTENS), zufall);
        chunk.dann(welt, ort[0], ort[1], geladen -> {
            Optional<Location> ziel;
            try {
                // Baumkronen erst, wenn sich sonst nichts findet: Der Hochwald ist dicht.
                ziel = !geladen ? Optional.empty() : imChunk(boden.apply(welt),
                        ort[0] >> 4, ort[1] >> 4, nr > VERSUCHE / 2)
                        .filter(s -> !vergeben.apply(welt, new int[] {s.x(), s.z()}))
                        .map(s -> new Location(welt, s.x() + 0.5, s.y(), s.z() + 0.5));
            } catch (RuntimeException fehler) {
                // Etwa: Die Hochwald-Sicherungen sind nicht gelesen. Dann lieber keine Reise.
                protokoll.log(Level.WARNING, "/warp weit konnte in " + welt.key().asString()
                        + " keinen Platz pruefen", fehler);
                sage(wer, AnkunftsSatz.GESTOERT, Einsatz.keine());
                return;
            }
            if (ziel.isEmpty()) {
                versuche(wer, welt, nr + 1);
                return;
            }
            // Wer waehrend der Suche hinausging, wird nicht geholt.
            if (!wer.isOnline() || !welt.equals(wer.getWorld())
                    || !imHaus.test(wer.getLocation())) {
                return;
            }
            reise.fuehre(wer, ziel.get(), sprache.wort(AnkunftsSatz.WEIT_ZIEL, Einsatz.keine()),
                    null, Reise.FREI);
        });
    }

    /** Eine Stelle im Ring zwischen {@link #VON} und {@link #BIS} der halben Kante. */
    static int[] wuerfle(int mitteX, int mitteZ, double halbeKante, DoubleSupplier zufall) {
        double weit = halbeKante * (VON + (BIS - VON) * zufall.getAsDouble());
        double quer = weit * (2.0 * zufall.getAsDouble() - 1.0);
        int seite = (int) (4.0 * zufall.getAsDouble());
        double x = seite == 0 ? weit : seite == 1 ? -weit : quer;
        double z = seite == 2 ? weit : seite == 3 ? -weit : quer;
        return new int[] {mitteX + (int) x, mitteZ + (int) z};
    }

    /** Der erste gute Stand in diesem Chunk - die Nachbarn fasst die Suche nicht an. */
    static Optional<Ankunftspunkt.Stand> imChunk(Ankunftspunkt.Weltgriff griff, int chunkX,
                                                 int chunkZ, boolean kronen) {
        for (int dx : SPALTEN) {
            for (int dz : SPALTEN) {
                Optional<Ankunftspunkt.Stand> stand = Ankunftspunkt.inSpalte(griff,
                        (chunkX << 4) + dx, (chunkZ << 4) + dz);
                if (stand.isPresent() && (kronen || !krone(griff.bei(stand.get().x(),
                        stand.get().y() - 1, stand.get().z())))) {
                    return stand;
                }
            }
        }
        return Optional.empty();
    }

    private static boolean krone(Material boden) {
        return boden != null && boden.name().endsWith("_LEAVES");
    }

    private void sage(Player wer, AnkunftsSatz satz, Einsatz werte) {
        List.copyOf(sprache.bau(satz, 1L, werte)).forEach(wer::sendMessage);
    }
}
