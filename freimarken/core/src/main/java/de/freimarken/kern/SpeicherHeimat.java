package de.freimarken.kern;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Heimatpunkte und Warps im Arbeitsspeicher - fuer Proben und den Betrieb ohne Datenbank. */
public final class SpeicherHeimat implements Heimatablage {

    private final List<Punkt> punkte = new ArrayList<>();
    private final Map<String, Integer> gekauft = new HashMap<>();

    @Override
    public synchronized List<Punkt> punkte(UUID besitzer, Heimatwerte.Art art) {
        return punkte.stream()
                .filter(p -> p.besitzer().equals(besitzer) && p.art() == art)
                .sorted(Comparator.comparing(Punkt::gesetzt).thenComparing(Punkt::name))
                .toList();
    }

    @Override
    public synchronized void setze(Punkt punkt) {
        Punkt alt = punkt(punkt.besitzer(), punkt.art(), punkt.name()).orElse(null);
        if (alt != null) {
            punkte.remove(alt);
            punkt = new Punkt(punkt.besitzer(), punkt.art(), punkt.name(), punkt.welt(),
                    punkt.x(), punkt.y(), punkt.z(), punkt.yaw(), punkt.pitch(),
                    alt.gesetzt());
        }
        punkte.add(punkt);
    }

    @Override
    public synchronized boolean entferne(UUID besitzer, Heimatwerte.Art art, String name) {
        return punkte.removeIf(p -> p.besitzer().equals(besitzer) && p.art() == art
                && p.name().equals(name));
    }

    @Override
    public synchronized int gekauft(UUID besitzer, Heimatwerte.Art art) {
        return gekauft.getOrDefault(besitzer + "/" + art, 0);
    }

    @Override
    public synchronized boolean erhoeheGekauft(UUID besitzer, Heimatwerte.Art art,
                                               int bisher) {
        if (gekauft(besitzer, art) != bisher) {
            return false;
        }
        gekauft.put(besitzer + "/" + art, bisher + 1);
        return true;
    }
}
