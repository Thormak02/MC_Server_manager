package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/** Die Gedenk-Antraege im Arbeitsspeicher - fuer Proben und den Betrieb ohne Datenbank. */
public final class SpeicherGedenken implements Gedenkablage {

    private final Map<Long, Eintrag> eintraege = new TreeMap<>();
    private long naechste = 1L;

    @Override
    public synchronized long beantrage(String art, UUID stifter, String vorlage, String text,
                                       long preis, Instant am) {
        long id = naechste++;
        eintraege.put(id, new Eintrag(id, art, stifter, vorlage, text, preis, null, BEANTRAGT,
                false, am, null, null));
        return id;
    }

    @Override
    public synchronized Optional<Eintrag> lies(long id) {
        return Optional.ofNullable(eintraege.get(id));
    }

    @Override
    public synchronized List<Eintrag> beantragte(String art) {
        return eintraege.values().stream()
                .filter(e -> e.art().equals(art) && BEANTRAGT.equals(e.zustand())).toList();
    }

    @Override
    public synchronized List<Eintrag> vonStifter(UUID stifter) {
        List<Eintrag> liste = new ArrayList<>(eintraege.values().stream()
                .filter(e -> e.stifter().equals(stifter)).toList());
        liste.sort(Comparator.comparingLong(Eintrag::id).reversed());
        return List.copyOf(liste);
    }

    @Override
    public synchronized List<Eintrag> stehende(String art) {
        return eintraege.values().stream()
                .filter(e -> e.art().equals(art) && STEHT.equals(e.zustand())).toList();
    }

    @Override
    public synchronized Set<String> belegtePlaetze(String art) {
        Set<String> belegt = new TreeSet<>();
        eintraege.values().stream().filter(e -> e.art().equals(art) && e.platz() != null)
                .forEach(e -> belegt.add(e.platz()));
        return belegt;
    }

    @Override
    public synchronized boolean setzePlatz(long id, String platz, UUID team, Instant am) {
        Eintrag e = eintraege.get(id);
        if (e == null || !BEANTRAGT.equals(e.zustand()) || e.platz() != null
                || belegtePlaetze(e.art()).contains(platz)) {
            return false;
        }
        eintraege.put(id, new Eintrag(id, e.art(), e.stifter(), e.vorlage(), e.text(),
                e.preis(), platz, STEHT, true, e.beantragt(), am, team));
        return true;
    }

    @Override
    public synchronized boolean entscheide(long id, String von, String nach, UUID team,
                                           Instant am) {
        Eintrag e = eintraege.get(id);
        if (e == null || !von.equals(e.zustand())) {
            return false;
        }
        eintraege.put(id, new Eintrag(id, e.art(), e.stifter(), e.vorlage(), e.text(),
                e.preis(), null, nach, true, e.beantragt(), am, team));
        return true;
    }

    @Override
    public synchronized List<Eintrag> ungeleseneVon(UUID stifter) {
        return eintraege.values().stream()
                .filter(e -> e.stifter().equals(stifter) && e.stifterUngelesen()).toList();
    }

    @Override
    public synchronized boolean vermerkeGelesen(long id, String zustand) {
        Eintrag e = eintraege.get(id);
        if (e == null || !e.stifterUngelesen() || !e.zustand().equals(zustand)) {
            return false;
        }
        eintraege.put(id, new Eintrag(id, e.art(), e.stifter(), e.vorlage(), e.text(),
                e.preis(), e.platz(), e.zustand(), false, e.beantragt(), e.entschieden(),
                e.entschiedenVon()));
        return true;
    }
}
