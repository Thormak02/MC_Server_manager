package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;

/**
 * DIE KREISCHER-RUHE [13.12.2026, R49 Bahn D, Plan 1.4]: Nach dem TOD eines Waerters
 * erwacht im Umkreis fuer eine Weile keiner. Die Ruhe haengt am Tod und nicht am
 * Erscheinen - wer einen Waerter weckt und ihm ausweicht, loest keine aus.
 *
 * <p>Die Liste liegt im Speicher und altert beim Zugriff; nach einem Neustart ist sie
 * leer, und das ist die sichere Richtung (zu wenig Ruhe, nie zu viel). Ohne Bukkit und
 * ohne Uhr: Die Zeit kommt als Argument, damit die Probe sie setzen kann.
 */
public final class Kreischerruhe {

    /** Mehr Toede merkt sich die Liste nie - der aelteste faellt zuerst. */
    public static final int HOECHSTENS = 256;

    private record Tod(String welt, int x, int z, long mitteMs) {
    }

    private final List<Tod> toede = new ArrayList<>();

    /** Ein Waerter ist an dieser Stelle gestorben. */
    public synchronized void merkeTod(String weltschluessel, int x, int z, long jetztMs) {
        toede.add(new Tod(weltschluessel, x, z, jetztMs));
        while (toede.size() > HOECHSTENS) {
            toede.remove(0);
        }
    }

    /**
     * Wie viele Minuten die Ruhe an dieser Stelle noch dauert - 0, wenn keine gilt.
     * Aufgerundet: Wer "1 Minute" liest, soll nach einer Minute wirklich Ruhe haben.
     */
    public synchronized int verbleibendeMinuten(String weltschluessel, int x, int z,
            long jetztMs, int ruheMinuten, int umkreis) {
        long ruheMs = ruheMinuten * 60_000L;
        long umkreisQuadrat = (long) umkreis * umkreis;
        toede.removeIf(t -> jetztMs - t.mitteMs() >= ruheMs || jetztMs < t.mitteMs());
        long bleibtMs = 0;
        for (Tod t : toede) {
            if (!t.welt().equals(weltschluessel)) {
                continue;
            }
            long dx = (long) t.x() - x;
            long dz = (long) t.z() - z;
            if (dx * dx + dz * dz <= umkreisQuadrat) {
                bleibtMs = Math.max(bleibtMs, ruheMs - (jetztMs - t.mitteMs()));
            }
        }
        return bleibtMs <= 0 ? 0 : (int) ((bleibtMs + 59_999L) / 60_000L);
    }

    /** Wie viele Toede gerade gemerkt sind (nach dem Altern beim letzten Zugriff). */
    public synchronized int anzahl() {
        return toede.size();
    }
}
