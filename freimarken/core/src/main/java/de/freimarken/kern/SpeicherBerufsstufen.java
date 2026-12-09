package de.freimarken.kern;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Die Berufsstufen im Speicher - fuer Proben und den Betrieb ohne Datenbank. */
public final class SpeicherBerufsstufen implements Berufsstufenablage {

    private final Map<UUID, Map<String, Integer>> zeilen = new HashMap<>();

    @Override
    public synchronized Map<String, Integer> stufen(UUID spieler) {
        return Map.copyOf(zeilen.getOrDefault(spieler, Map.of()));
    }

    @Override
    public synchronized boolean hebe(UUID spieler, String beruf, int bisher, Instant am) {
        Map<String, Integer> je = zeilen.computeIfAbsent(spieler, s -> new HashMap<>());
        int jetzt = je.getOrDefault(beruf, 0);
        if (jetzt != bisher) {
            return false;
        }
        je.put(beruf, bisher + 1);
        return true;
    }
}
