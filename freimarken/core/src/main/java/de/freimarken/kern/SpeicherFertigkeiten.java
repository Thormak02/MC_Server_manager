package de.freimarken.kern;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Die Erfahrung im Speicher [C39] - ohne Datenbank; nach einem Neustart weg. */
public final class SpeicherFertigkeiten implements Fertigkeitsablage {

    private final Map<UUID, Map<String, Long>> stand = new HashMap<>();
    private Kurve kurve;

    @Override
    public synchronized Map<String, Long> lies(UUID wer) {
        if (wer == null) {
            throw new IllegalArgumentException("Ohne Spieler keine Erfahrung");
        }
        return Map.copyOf(stand.getOrDefault(wer, Map.of()));
    }

    @Override
    public synchronized void addiere(UUID wer, String beruf, long erfahrung) {
        Fertigkeitsablage.pruefe(wer, beruf, erfahrung);
        stand.computeIfAbsent(wer, k -> new HashMap<>()).merge(beruf, erfahrung, Long::sum);
    }

    @Override
    public synchronized Optional<Kurve> liesKurve() {
        return Optional.ofNullable(kurve);
    }

    @Override
    public synchronized void schreibeKurve(Kurve kurve) {
        if (kurve == null) {
            throw new IllegalArgumentException("Ohne Kurve nichts zu schreiben");
        }
        this.kurve = kurve;
    }
}
