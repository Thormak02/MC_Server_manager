package de.freimarken.kern;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Die Drosselzeiten im Arbeitsspeicher [A37] - fuer Proben und ohne Datenbank. */
public final class SpeicherDrossel implements Drosselablage {

    private final Map<String, Map<String, Instant>> zeiten = new HashMap<>();

    @Override
    public synchronized Optional<Instant> lies(String art, String schluessel) {
        Drosselablage.pruefe(art, schluessel);
        return Optional.ofNullable(zeiten.getOrDefault(art, Map.of()).get(schluessel));
    }

    @Override
    public synchronized Map<String, Instant> alle(String art) {
        Drosselablage.pruefe(art, Drosselablage.SERVER);
        return Map.copyOf(zeiten.getOrDefault(art, Map.of()));
    }

    @Override
    public synchronized void merke(String art, String schluessel, Instant zeit) {
        Drosselablage.pruefe(art, schluessel);
        Objects.requireNonNull(zeit, "zeit");
        zeiten.computeIfAbsent(art, a -> new HashMap<>()).put(schluessel, zeit);
    }

    @Override
    public synchronized void vergiss(String art, String schluessel) {
        Drosselablage.pruefe(art, schluessel);
        Map<String, Instant> je = zeiten.get(art);
        if (je != null) {
            je.remove(schluessel);
        }
    }
}
