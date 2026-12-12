package de.freimarken.kern;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Die Drachenablage im Arbeitsspeicher - fuer Probelauf und Proben [E40]. */
public final class SpeicherDrachen implements Drachenablage {

    private final Map<UUID, Freischaltung> zeilen = new HashMap<>();

    @Override
    public synchronized boolean schalteFrei(Freischaltung freischaltung) {
        return zeilen.putIfAbsent(freischaltung.spieler(), freischaltung) == null;
    }

    @Override
    public synchronized boolean istFrei(UUID spieler) {
        return spieler != null && zeilen.containsKey(spieler);
    }
}
