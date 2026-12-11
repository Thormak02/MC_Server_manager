package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Die Stadtfeste im Speicher [E17] - fuer Proben und ohne Datenbank. */
public final class SpeicherFeste implements Festablage {

    private final Map<Long, Fest> feste = new LinkedHashMap<>();
    /** [Abschluss 34] Je Fest der Besitzerhinweis: fehlt = keiner, 1 = wartet, 2 = gelesen. */
    private final Map<Long, Integer> hinweis = new HashMap<>();
    private long naechste = 1L;

    @Override
    public synchronized long lege(UUID kasse, String stadt, String paket, long preis,
                                  String welt, int x, int y, int z, Instant beginn,
                                  Instant ende) {
        long id = naechste++;
        feste.put(id, new Fest(id, kasse, stadt, paket, preis, welt, x, y, z, beginn, ende,
                GEPLANT));
        return id;
    }

    @Override
    public synchronized Optional<Fest> lies(long id) {
        return Optional.ofNullable(feste.get(id));
    }

    @Override
    public synchronized List<Fest> imFenster(Instant von, Instant bis) {
        List<Fest> treffer = new ArrayList<>();
        for (Fest f : feste.values()) {
            if (!ABGESAGT.equals(f.zustand()) && f.ende().isAfter(von)
                    && f.beginn().isBefore(bis)) {
                treffer.add(f);
            }
        }
        treffer.sort(Comparator.comparing(Fest::beginn));
        return List.copyOf(treffer);
    }

    @Override
    public synchronized List<Fest> offene() {
        List<Fest> treffer = new ArrayList<>();
        for (Fest f : feste.values()) {
            if (GEPLANT.equals(f.zustand()) || LAEUFT.equals(f.zustand())) {
                treffer.add(f);
            }
        }
        treffer.sort(Comparator.comparing(Fest::beginn));
        return List.copyOf(treffer);
    }

    @Override
    public synchronized boolean setzeZustand(long id, String vorher, String nachher) {
        Fest f = feste.get(id);
        if (f == null || !f.zustand().equals(vorher)) {
            return false;
        }
        feste.put(id, new Fest(f.id(), f.kasse(), f.stadt(), f.paket(), f.preis(), f.welt(),
                f.x(), f.y(), f.z(), f.beginn(), f.ende(), nachher));
        return true;
    }

    @Override
    public synchronized boolean merkeBesitzerhinweis(long id) {
        if (!feste.containsKey(id) || hinweis.containsKey(id)) {
            return false;
        }
        hinweis.put(id, 1);
        return true;
    }

    @Override
    public synchronized List<Fest> besitzerhinweise() {
        List<Fest> treffer = new ArrayList<>();
        for (Fest f : feste.values()) {
            if (Integer.valueOf(1).equals(hinweis.get(f.id()))
                    && !ABGESAGT.equals(f.zustand())) {
                treffer.add(f);
            }
        }
        treffer.sort(Comparator.comparing(Fest::beginn));
        return List.copyOf(treffer);
    }

    @Override
    public synchronized boolean besitzerhinweisGelesen(long id, UUID kasse) {
        Fest f = feste.get(id);
        if (f == null || !f.kasse().equals(kasse)
                || !Integer.valueOf(1).equals(hinweis.get(id))) {
            return false;
        }
        hinweis.put(id, 2);
        return true;
    }
}
