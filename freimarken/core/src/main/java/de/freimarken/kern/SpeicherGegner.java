package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Die Gegnerablage im Arbeitsspeicher - fuer Probelauf und Proben [Q45]. */
public final class SpeicherGegner implements Gegnerablage {

    private final Map<String, Instant> abkling = new LinkedHashMap<>();
    private final Map<UUID, Kampf> kaempfe = new LinkedHashMap<>();
    private final Map<UUID, Map<UUID, Gegnertopf.Anteil>> anteile = new LinkedHashMap<>();
    private final Map<java.time.LocalDate, UUID> wochenpreise = new LinkedHashMap<>();

    @Override
    public synchronized Map<String, Instant> abklingzeiten() {
        return Map.copyOf(abkling);
    }

    @Override
    public synchronized void setzeAbklingzeit(String welt, String art, Instant bis) {
        abkling.put(Gegnerablage.schluessel(welt, art), bis);
    }

    @Override
    public synchronized int leereAbklingzeiten(String welt) {
        int vorher = abkling.size();
        abkling.keySet().removeIf(k -> k.startsWith(welt + "|"));
        return vorher - abkling.size();
    }

    @Override
    public synchronized void beginne(Kampf kampf) {
        if (kaempfe.putIfAbsent(kampf.id(), new Kampf(kampf.id(), kampf.welt(), kampf.art(),
                kampf.weg(), kampf.beschwoerer(), kampf.preis(), kampf.begonnen(),
                Stand.OFFEN)) != null) {
            throw new IllegalStateException("Den Kampf gibt es schon: " + kampf.id());
        }
    }

    @Override
    public synchronized boolean schliesse(UUID kampf, Stand neu) {
        Kampf k = kaempfe.get(kampf);
        if (k == null || k.stand() != Stand.OFFEN || neu == Stand.OFFEN) {
            return false;
        }
        kaempfe.put(kampf, new Kampf(k.id(), k.welt(), k.art(), k.weg(), k.beschwoerer(),
                k.preis(), k.begonnen(), neu));
        return true;
    }

    @Override
    public synchronized List<Kampf> offene() {
        List<Kampf> aus = new ArrayList<>();
        for (Kampf k : kaempfe.values()) {
            if (k.stand() == Stand.OFFEN) {
                aus.add(k);
            }
        }
        return aus;
    }

    @Override
    public synchronized List<Kampf> siegeSeit(Instant seit) {
        List<Kampf> aus = new ArrayList<>();
        for (Kampf k : kaempfe.values()) {
            if (k.stand().istSieg() && !k.begonnen().isBefore(seit)) {
                aus.add(k);
            }
        }
        aus.sort(java.util.Comparator.comparing(Kampf::begonnen)
                .thenComparing(k -> k.id().toString()));
        return aus;
    }

    @Override
    public synchronized Kampf kampf(UUID kampf) {
        return kaempfe.get(kampf);
    }

    @Override
    public synchronized void legeAnteil(UUID kampf, Gegnertopf.Anteil anteil) {
        Map<UUID, Gegnertopf.Anteil> je = anteile.computeIfAbsent(kampf,
                k -> new LinkedHashMap<>());
        if (je.putIfAbsent(anteil.spieler(), anteil) != null) {
            throw new IllegalStateException("Den Anteil gibt es schon: " + anteil.spieler());
        }
    }

    @Override
    public synchronized List<Gegnertopf.Anteil> anteile(UUID kampf) {
        return List.copyOf(anteile.getOrDefault(kampf, Map.of()).values());
    }

    @Override
    public synchronized int siege(UUID spieler, java.util.Set<String> welten) {
        int n = 0;
        for (Map.Entry<UUID, Map<UUID, Gegnertopf.Anteil>> e : anteile.entrySet()) {
            Kampf k = kaempfe.get(e.getKey());
            if (k != null && k.stand().istSieg() && k.weg() != Weg.UEBERFALL
                    && welten.contains(k.welt()) && e.getValue().containsKey(spieler)) {
                n++;
            }
        }
        return n;
    }

    @Override
    public synchronized int siegeArten(UUID spieler, java.util.Set<String> arten) {
        int n = 0;
        for (Map.Entry<UUID, Map<UUID, Gegnertopf.Anteil>> e : anteile.entrySet()) {
            Kampf k = kaempfe.get(e.getKey());
            if (k != null && k.stand().istSieg() && arten.contains(k.art())
                    && e.getValue().containsKey(spieler)) {
                n++;
            }
        }
        return n;
    }

    @Override
    public synchronized List<Wochenplatz> wochenbeste(Instant von, Instant bis,
                                                      int hoechstens) {
        Map<UUID, Integer> siege = new LinkedHashMap<>();
        Map<UUID, Instant> zuletzt = new LinkedHashMap<>();
        for (Map.Entry<UUID, Map<UUID, Gegnertopf.Anteil>> e : anteile.entrySet()) {
            Kampf k = kaempfe.get(e.getKey());
            if (k == null || k.stand() != Stand.SIEG || k.weg() == Weg.UEBERFALL
                    || k.begonnen().isBefore(von)
                    || !k.begonnen().isBefore(bis)) {
                continue;
            }
            for (UUID spieler : e.getValue().keySet()) {
                siege.merge(spieler, 1, Integer::sum);
                zuletzt.merge(spieler, k.begonnen(), (a, b) -> a.isAfter(b) ? a : b);
            }
        }
        List<Wochenplatz> aus = new ArrayList<>();
        siege.forEach((spieler, n) -> aus.add(new Wochenplatz(spieler, n,
                zuletzt.get(spieler))));
        aus.sort(java.util.Comparator.comparingInt(Wochenplatz::siege).reversed()
                .thenComparing(Wochenplatz::zuletzt)
                .thenComparing(p -> p.spieler().toString()));
        return List.copyOf(aus.subList(0, Math.min(Math.max(0, hoechstens), aus.size())));
    }

    @Override
    public synchronized boolean wochenpreisVergeben(java.time.LocalDate woche) {
        return wochenpreise.containsKey(woche);
    }

    @Override
    public synchronized boolean merkeWochenpreis(java.time.LocalDate woche, UUID spieler,
                                                 int siege, Instant jetzt) {
        if (woche == null || spieler == null || jetzt == null) {
            throw new IllegalArgumentException("Ein Wochenpreis braucht Woche, Spieler und Zeit");
        }
        return wochenpreise.putIfAbsent(woche, spieler) == null;
    }
}
