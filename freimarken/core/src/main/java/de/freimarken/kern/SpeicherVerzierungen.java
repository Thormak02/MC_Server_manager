package de.freimarken.kern;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** Die Verzierungsablage im Arbeitsspeicher - fuer Probelauf und Proben. */
public final class SpeicherVerzierungen implements Verzierungsablage {

    private final Map<String, Freischaltung> zeilen = new HashMap<>();

    @Override
    public synchronized boolean schalteFrei(Freischaltung freischaltung) {
        return zeilen.putIfAbsent(freischaltung.spieler() + "/" + freischaltung.muster(),
                freischaltung) == null;
    }

    @Override
    public synchronized Set<String> freie(UUID spieler) {
        Set<String> frei = new TreeSet<>();
        for (Freischaltung f : zeilen.values()) {
            if (f.spieler().equals(spieler)) {
                frei.add(f.muster());
            }
        }
        return Set.copyOf(frei);
    }
}
