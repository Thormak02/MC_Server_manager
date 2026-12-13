package de.freimarken.kern;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Die Sicherungen im Speicher - fuer Proben und fuer einen Start ohne Datenbank. */
public final class SpeicherSicherungen implements Sicherungsablage {

    private final Map<Long, Sicherung> zeilen = new LinkedHashMap<>();
    private long naechste = 1L;

    @Override
    public synchronized List<Sicherung> alle() {
        return List.copyOf(new ArrayList<>(zeilen.values()));
    }

    @Override
    public synchronized Sicherung anlegen(String welt, int zelleX, int zelleZ,
                                          UUID eigentuemer, long preis) {
        for (Sicherung s : zeilen.values()) {
            if (s.welt().equals(welt) && s.zelleX() == zelleX && s.zelleZ() == zelleZ) {
                throw new IllegalStateException("Feld " + zelleX + "/" + zelleZ + " in "
                        + welt + " ist schon gesichert");
            }
        }
        Sicherung neu = new Sicherung(naechste++, welt, zelleX, zelleZ, eigentuemer, preis,
                Instant.now().truncatedTo(ChronoUnit.MILLIS));
        zeilen.put(neu.id(), neu);
        return neu;
    }

    @Override
    public synchronized boolean entfernen(long id, UUID eigentuemer) {
        Sicherung s = zeilen.get(id);
        if (s == null || !s.eigentuemer().equals(eigentuemer)) {
            return false;
        }
        zeilen.remove(id);
        return true;
    }
}
