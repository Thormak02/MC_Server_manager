package de.freimarken.kern;

import java.util.HashMap;
import java.util.Map;

/** Die Ratsherren-Orte im Speicher [E15] - fuer Proben und ohne Datenbank. */
public final class SpeicherRatsherr implements Ratsherrablage {

    private final Map<Long, Ratsherrort> orte = new HashMap<>();
    private int gelesen;

    @Override
    public synchronized Map<Long, Ratsherrort> alle() {
        gelesen++;
        return Map.copyOf(orte);
    }

    @Override
    public synchronized void setzeOrt(long stadtId, int x, int y, int z) {
        orte.put(stadtId, orte.getOrDefault(stadtId, Ratsherrort.VORGABE).hier(x, y, z));
    }

    @Override
    public synchronized void setzeAus(long stadtId, boolean aus) {
        orte.put(stadtId, orte.getOrDefault(stadtId, Ratsherrort.VORGABE).mitAus(aus));
    }

    /** Wie oft {@link #alle} gefragt wurde - fuer die Probe "Speicher statt Frage je Chunk". */
    public synchronized int gelesen() {
        return gelesen;
    }

    /** Was in der Ablage steht - fuer Proben. */
    public synchronized Ratsherrort lies(long stadtId) {
        return orte.getOrDefault(stadtId, Ratsherrort.VORGABE);
    }
}
