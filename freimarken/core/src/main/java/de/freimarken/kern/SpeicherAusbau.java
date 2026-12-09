package de.freimarken.kern;

import java.util.HashMap;
import java.util.Map;

/** Die Ausbaustufen im Arbeitsspeicher - ohne Datenbank und fuer die Proben. */
public final class SpeicherAusbau implements Ausbauablage {

    private final Map<Long, Integer> stufen = new HashMap<>();
    private final Map<Long, Integer> gebuehren = new HashMap<>();

    @Override
    public synchronized int stufe(long stadtId) {
        return stufen.getOrDefault(stadtId, 1);
    }

    @Override
    public synchronized Map<Long, Integer> alle() {
        return Map.copyOf(stufen);
    }

    @Override
    public synchronized boolean erhoehe(long stadtId, int bisher) {
        if (bisher < 1) {
            throw new IllegalArgumentException("Eine Stufe ist mindestens 1: " + bisher);
        }
        if (stufe(stadtId) != bisher) {
            return false;
        }
        stufen.put(stadtId, bisher + 1);
        return true;
    }

    @Override
    public synchronized Map<Long, Integer> gebuehren() {
        return Map.copyOf(gebuehren);
    }

    @Override
    public synchronized void setzeGebuehr(long stadtId, int prozent) {
        // Wie in MariaDB: Die Zeile entsteht auf Stufe 1.
        stufen.putIfAbsent(stadtId, 1);
        gebuehren.put(stadtId, prozent);
    }
}
