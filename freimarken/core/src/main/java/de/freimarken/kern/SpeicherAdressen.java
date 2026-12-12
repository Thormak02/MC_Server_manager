package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Die Adressablage im Speicher - ohne Datenbank und fuer die Proben. */
public final class SpeicherAdressen implements Adressablage {

    private record Schluessel(String hash, UUID spieler) {
    }

    private final Map<Schluessel, Instant> zeilen = new HashMap<>();

    @Override
    public synchronized void merke(String hash, UUID spieler, Instant jetzt) {
        Adressablage.pruefe(hash, spieler);
        Objects.requireNonNull(jetzt, "jetzt");
        zeilen.put(new Schluessel(hash, spieler), jetzt);
    }

    @Override
    public synchronized boolean frische(String hash, UUID spieler, Instant jetzt) {
        Adressablage.pruefe(hash, spieler);
        Objects.requireNonNull(jetzt, "jetzt");
        return zeilen.computeIfPresent(new Schluessel(hash, spieler), (k, alt) -> jetzt) != null;
    }

    @Override
    public synchronized List<Eintrag> teilen(UUID spieler) {
        Objects.requireNonNull(spieler, "spieler");
        Map<UUID, Instant> andere = new HashMap<>();
        for (Schluessel eigen : zeilen.keySet()) {
            if (!eigen.spieler().equals(spieler)) {
                continue;
            }
            zeilen.forEach((k, zuletzt) -> {
                if (k.hash().equals(eigen.hash()) && !k.spieler().equals(spieler)) {
                    andere.merge(k.spieler(), zuletzt, (a, b) -> a.isAfter(b) ? a : b);
                }
            });
        }
        List<Eintrag> liste = new ArrayList<>();
        andere.forEach((wer, wann) -> liste.add(new Eintrag(wer, wann)));
        liste.sort(Comparator.comparing(Eintrag::zuletzt).reversed()
                .thenComparing(e -> e.spieler().toString()));
        return List.copyOf(liste);
    }

    @Override
    public synchronized int raeumeAuf(Instant aelterAls, int hoechstens) {
        Objects.requireNonNull(aelterAls, "aelterAls");
        int weg = 0;
        var it = zeilen.entrySet().iterator();
        while (it.hasNext() && weg < hoechstens) {
            if (it.next().getValue().isBefore(aelterAls)) {
                it.remove();
                weg++;
            }
        }
        return weg;
    }
}
