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
            if (k.stand() == Stand.SIEG && !k.begonnen().isBefore(seit)) {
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
            if (k != null && k.stand() == Stand.SIEG && welten.contains(k.welt())
                    && e.getValue().containsKey(spieler)) {
                n++;
            }
        }
        return n;
    }
}
