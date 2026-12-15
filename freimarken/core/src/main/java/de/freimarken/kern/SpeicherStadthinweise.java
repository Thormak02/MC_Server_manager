package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Die Beitrittshinweise an Stadtbesitzer im Arbeitsspeicher [13.12.2026, N48] - fuer Tests
 * und einen Server ohne Datenbank (nach einem Neustart weg).
 */
public final class SpeicherStadthinweise implements Stadthinweisablage {

    private final Map<Long, Stadthinweis> hinweise = new LinkedHashMap<>();
    private final Map<Long, Boolean> gelesen = new LinkedHashMap<>();
    private long naechste = 1L;

    @Override
    public synchronized void lege(UUID spieler, long stadt, String name,
            Stadthinweis.Art art, Instant am) {
        Stadthinweis neu = new Stadthinweis(naechste, spieler, stadt, name, art, am);
        hinweise.put(neu.id(), neu);
        gelesen.put(neu.id(), false);
        naechste++;
    }

    @Override
    public synchronized List<Stadthinweis> ungelesen(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es nichts zu lesen");
        }
        List<Stadthinweis> seine = new ArrayList<>();
        for (Stadthinweis h : hinweise.values()) {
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
            Stadthinweis h = id == null ? null : hinweise.get(id);
            if (h != null && h.spieler().equals(spieler) && !gelesen.get(id)) {
                gelesen.put(id, true);
                anzahl++;
            }
        }
        return anzahl;
    }
}
