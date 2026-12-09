package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/** Die Hausvertraege im Arbeitsspeicher - fuer Proben und den Betrieb ohne Datenbank. */
public final class SpeicherHausmiete implements Hausablage {

    private final TreeMap<String, Hausvertrag> zeilen = new TreeMap<>();
    private final Map<UUID, Long> schulden = new HashMap<>();
    private final Map<String, TreeSet<UUID>> gaeste = new HashMap<>();

    @Override
    public synchronized List<Hausvertrag> alle() {
        return List.copyOf(zeilen.values());
    }

    @Override
    public synchronized Optional<Hausvertrag> vonHaus(String haus) {
        return Optional.ofNullable(zeilen.get(haus));
    }

    @Override
    public synchronized List<Hausvertrag> vonMieter(UUID mieter) {
        List<Hausvertrag> l = new ArrayList<>();
        for (Hausvertrag v : zeilen.values()) {
            if (v.mieter().equals(mieter)) {
                l.add(v);
            }
        }
        return List.copyOf(l);
    }

    @Override
    public synchronized boolean lege(Hausvertrag neu) {
        return zeilen.putIfAbsent(neu.haus(), neu) == null;
    }

    private boolean gleich(Hausvertrag alt) {
        Hausvertrag jetzt = zeilen.get(alt.haus());
        return jetzt != null && jetzt.version() == alt.version()
                && jetzt.gemietetAm().equals(alt.gemietetAm());
    }

    @Override
    public synchronized boolean setzeMiete(Hausvertrag alt, LocalDate bezahltBis,
                                           int ausfaelle) {
        if (!gleich(alt)) {
            return false;
        }
        Hausvertrag v = zeilen.get(alt.haus());
        zeilen.put(v.haus(), new Hausvertrag(v.haus(), v.mieter(), v.miete(), v.kaution(),
                bezahltBis, ausfaelle, v.gekuendigt(), v.schildtext(), v.gemietetAm(),
                v.version() + 1));
        return true;
    }

    @Override
    public synchronized boolean kuendige(Hausvertrag alt) {
        if (!gleich(alt)) {
            return false;
        }
        Hausvertrag v = zeilen.get(alt.haus());
        zeilen.put(v.haus(), new Hausvertrag(v.haus(), v.mieter(), v.miete(), v.kaution(),
                v.bezahltBis(), v.ausfaelle(), true, v.schildtext(), v.gemietetAm(),
                v.version() + 1));
        return true;
    }

    @Override
    public synchronized boolean setzeSchildtext(Hausvertrag alt, String text) {
        if (!gleich(alt) || !zeilen.get(alt.haus()).mieter().equals(alt.mieter())) {
            return false;
        }
        Hausvertrag v = zeilen.get(alt.haus());
        zeilen.put(v.haus(), new Hausvertrag(v.haus(), v.mieter(), v.miete(), v.kaution(),
                v.bezahltBis(), v.ausfaelle(), v.gekuendigt(), text == null ? "" : text,
                v.gemietetAm(), v.version() + 1));
        return true;
    }

    @Override
    public synchronized boolean loesche(Hausvertrag alt) {
        if (!gleich(alt)) {
            return false;
        }
        zeilen.remove(alt.haus());
        gaeste.remove(alt.haus());
        return true;
    }

    @Override
    public synchronized long hausschuld(UUID spieler) {
        return schulden.getOrDefault(spieler, 0L);
    }

    @Override
    public synchronized void mehreHausschuld(UUID spieler, long betrag, Instant seit) {
        if (betrag > 0L) {
            schulden.merge(spieler, betrag, Math::addExact);
        }
    }

    @Override
    public synchronized boolean tilgeHausschuld(UUID spieler, long gelesen) {
        if (hausschuld(spieler) != gelesen || gelesen <= 0L) {
            return false;
        }
        schulden.remove(spieler);
        return true;
    }

    @Override
    public synchronized List<UUID> gaeste(String haus) {
        TreeSet<UUID> g = gaeste.get(haus);
        return g == null ? List.of() : List.copyOf(g);
    }

    @Override
    public synchronized boolean fuegeGastHinzu(Hausvertrag vertrag, UUID gast) {
        Hausvertrag v = zeilen.get(vertrag.haus());
        if (v == null || !v.mieter().equals(vertrag.mieter())) {
            return false;
        }
        return gaeste.computeIfAbsent(v.haus(), h -> new TreeSet<>()).add(gast);
    }

    @Override
    public synchronized boolean entferneGast(String haus, UUID gast) {
        TreeSet<UUID> g = gaeste.get(haus);
        return g != null && g.remove(gast);
    }
}
