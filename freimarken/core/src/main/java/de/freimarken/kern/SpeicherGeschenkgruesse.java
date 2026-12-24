package de.freimarken.kern;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Die Geschenknachrichten im Arbeitsspeicher [24.12.2026] - fuer Proben. Im Plugin gibt es
 * sie nur MIT Datenbank: Der Manager prueft die Ankunft in der Tabelle.
 */
public final class SpeicherGeschenkgruesse implements Geschenkgrussablage {

    private final Map<String, Geschenkgruss> zeilen = new HashMap<>();
    private final Map<String, Instant> gelesen = new HashMap<>();

    @Override
    public synchronized boolean lege(Geschenkgruss gruss) {
        if (gruss == null) {
            throw new IllegalArgumentException("Ohne Nachricht nichts anzulegen");
        }
        return zeilen.putIfAbsent(gruss.bestellung(), gruss) == null;
    }

    @Override
    public synchronized List<Geschenkgruss> ungelesen(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es nichts zu lesen");
        }
        return zeilen.values().stream()
                .filter(z -> z.spieler().equals(spieler)
                        && !gelesen.containsKey(z.bestellung()))
                .sorted(Comparator.comparing(Geschenkgruss::am)
                        .thenComparing(Geschenkgruss::bestellung))
                .toList();
    }

    @Override
    public synchronized boolean vermerkeGelesen(String bestellung, UUID spieler, Instant am) {
        if (bestellung == null || spieler == null || am == null) {
            throw new IllegalArgumentException("Ein Vermerk braucht Bestellung, Spieler und"
                    + " Zeit");
        }
        Geschenkgruss zeile = zeilen.get(bestellung);
        return zeile != null && zeile.spieler().equals(spieler)
                && gelesen.putIfAbsent(bestellung, am) == null;
    }

    @Override
    public synchronized int raeumeAuf(Instant grenze, int hoechstens) {
        if (grenze == null) {
            throw new IllegalArgumentException("Ohne Grenze nichts aufzuraeumen");
        }
        List<String> weg = gelesen.entrySet().stream()
                .filter(e -> e.getValue().isBefore(grenze))
                .sorted(Map.Entry.comparingByValue())
                .limit(Math.max(0, hoechstens))
                .map(Map.Entry::getKey)
                .toList();
        weg.forEach(bestellung -> {
            zeilen.remove(bestellung);
            gelesen.remove(bestellung);
        });
        return weg.size();
    }
}
