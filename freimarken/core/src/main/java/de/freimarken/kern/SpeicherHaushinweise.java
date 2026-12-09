package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Die Beitrittshinweise der Hausmiete im Arbeitsspeicher [09.12.2026, B8] - fuer Tests und
 * einen Server ohne Datenbank (nach einem Neustart weg).
 */
public final class SpeicherHaushinweise implements Haushinweisablage {

    private final Map<Long, Haushinweis> hinweise = new LinkedHashMap<>();
    private final Map<Long, Boolean> gelesen = new LinkedHashMap<>();
    private long naechste = 1L;

    @Override
    public synchronized void lege(UUID spieler, String haus, Haushinweis.Art art,
            Instant am) {
        Haushinweis neu = new Haushinweis(naechste, spieler, haus, art, am);
        hinweise.put(neu.id(), neu);
        gelesen.put(neu.id(), false);
        naechste++;
    }

    @Override
    public synchronized List<Haushinweis> ungelesen(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es nichts zu lesen");
        }
        List<Haushinweis> seine = new ArrayList<>();
        for (Haushinweis h : hinweise.values()) {
            if (h.spieler().equals(spieler) && !gelesen.get(h.id())) {
                seine.add(h);
            }
        }
        return List.copyOf(seine);
    }

    @Override
    public synchronized int vermerkeGelesen(UUID spieler, List<Long> ids) {
        if (spieler == null || ids == null) {
            throw new IllegalArgumentException("Ohne Spieler und Nummern nichts zu vermerken");
        }
        int anzahl = 0;
        for (Long id : ids) {
            Haushinweis h = id == null ? null : hinweise.get(id);
            if (h != null && h.spieler().equals(spieler) && !gelesen.get(id)) {
                gelesen.put(id, true);
                anzahl++;
            }
        }
        return anzahl;
    }
}
