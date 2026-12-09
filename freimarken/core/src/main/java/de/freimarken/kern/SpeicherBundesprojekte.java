package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Bundesprojekte im Arbeitsspeicher - fuer Proben und den Betrieb ohne Datenbank. */
public final class SpeicherBundesprojekte implements Bundesprojektablage {

    private static final class Zeile {
        long summe;
        Instant zuletzt;
        boolean erstattungOffen;
    }

    private final Map<Long, Bundesprojekt> projekte = new LinkedHashMap<>();
    private final Map<Long, Map<UUID, Zeile>> spenden = new LinkedHashMap<>();
    private long naechste = 1L;

    @Override
    public synchronized List<Bundesprojekt> alle() {
        List<Bundesprojekt> liste = new ArrayList<>(projekte.values());
        liste.sort(Comparator.comparing(Bundesprojekt::eroeffnet)
                .thenComparingLong(Bundesprojekt::id).reversed());
        return List.copyOf(liste);
    }

    @Override
    public synchronized Optional<Bundesprojekt> projekt(String schluessel) {
        return projekte.values().stream().filter(p -> p.schluessel().equals(schluessel))
                .findFirst();
    }

    @Override
    public synchronized long lege(String schluessel, String name, String beschreibung,
                                  long ziel, Instant jetzt) {
        if (projekt(schluessel).isPresent()) {
            return -1L;
        }
        long id = naechste++;
        projekte.put(id, new Bundesprojekt(id, schluessel, name, beschreibung, ziel, 0L,
                Bundesprojekt.Zustand.OFFEN, false, jetzt, null, null));
        return id;
    }

    @Override
    public synchronized boolean beschreibe(long projekt, String beschreibung) {
        Bundesprojekt p = projekte.get(projekt);
        if (p == null) {
            return false;
        }
        projekte.put(projekt, new Bundesprojekt(p.id(), p.schluessel(), p.name(), beschreibung,
                p.ziel(), p.stand(), p.zustand(), p.erstattet(), p.eroeffnet(), p.erreicht(),
                p.beendet()));
        return true;
    }

    @Override
    public synchronized boolean erhoehe(long projekt, long betrag) {
        Bundesprojekt p = projekte.get(projekt);
        if (p == null || !p.zustand().nimmtSpenden()) {
            return false;
        }
        projekte.put(projekt, new Bundesprojekt(p.id(), p.schluessel(), p.name(),
                p.beschreibung(), p.ziel(), p.stand() + betrag, p.zustand(), p.erstattet(),
                p.eroeffnet(), p.erreicht(), p.beendet()));
        return true;
    }

    @Override
    public synchronized boolean markiereErreicht(long projekt, Instant jetzt) {
        Bundesprojekt p = projekte.get(projekt);
        if (p == null || p.zustand() != Bundesprojekt.Zustand.OFFEN || p.stand() < p.ziel()) {
            return false;
        }
        projekte.put(projekt, new Bundesprojekt(p.id(), p.schluessel(), p.name(),
                p.beschreibung(), p.ziel(), p.stand(), Bundesprojekt.Zustand.ERREICHT, false,
                p.eroeffnet(), jetzt, null));
        return true;
    }

    @Override
    public synchronized boolean markiereGebaut(long projekt, Instant jetzt) {
        Bundesprojekt p = projekte.get(projekt);
        if (p == null || p.zustand() != Bundesprojekt.Zustand.ERREICHT) {
            return false;
        }
        projekte.put(projekt, new Bundesprojekt(p.id(), p.schluessel(), p.name(),
                p.beschreibung(), p.ziel(), p.stand(), Bundesprojekt.Zustand.GEBAUT, false,
                p.eroeffnet(), p.erreicht(), jetzt));
        return true;
    }

    @Override
    public synchronized boolean schliesse(long projekt, Instant jetzt) {
        Bundesprojekt p = projekte.get(projekt);
        if (p == null || !p.zustand().nimmtSpenden()) {
            return false;
        }
        projekte.put(projekt, new Bundesprojekt(p.id(), p.schluessel(), p.name(),
                p.beschreibung(), p.ziel(), p.stand(), Bundesprojekt.Zustand.GESCHLOSSEN, true,
                p.eroeffnet(), p.erreicht(), jetzt));
        return true;
    }

    @Override
    public synchronized void bucheSpende(long projekt, UUID spieler, long betrag,
                                         Instant jetzt) {
        Zeile zeile = spenden.computeIfAbsent(projekt, k -> new LinkedHashMap<>())
                .computeIfAbsent(spieler, k -> new Zeile());
        zeile.summe += betrag;
        zeile.zuletzt = jetzt;
    }

    @Override
    public synchronized long summe(long projekt, UUID spieler) {
        Zeile zeile = spenden.getOrDefault(projekt, Map.of()).get(spieler);
        return zeile == null ? 0L : zeile.summe;
    }

    @Override
    public synchronized long summeGesamt(UUID spieler) {
        long summe = 0L;
        for (Map.Entry<Long, Map<UUID, Zeile>> eintrag : spenden.entrySet()) {
            Bundesprojekt p = projekte.get(eintrag.getKey());
            Zeile zeile = eintrag.getValue().get(spieler);
            if (p != null && !p.erstattet() && zeile != null) {
                summe += zeile.summe;
            }
        }
        return summe;
    }

    @Override
    public synchronized List<Spender> spender(long projekt, int hoechstens) {
        Map<UUID, Zeile> zeilen = spenden.getOrDefault(projekt, Map.of());
        return zeilen.entrySet().stream()
                .sorted(Comparator.<Map.Entry<UUID, Zeile>>comparingLong(e -> -e.getValue().summe)
                        .thenComparing(e -> e.getValue().zuletzt))
                .limit(Math.max(0, hoechstens))
                .map(e -> new Spender(e.getKey(), e.getValue().summe))
                .toList();
    }

    @Override
    public synchronized int spenderzahl(long projekt) {
        return spenden.getOrDefault(projekt, Map.of()).size();
    }

    @Override
    public synchronized void merkeErstattung(long projekt) {
        spenden.getOrDefault(projekt, Map.of()).values()
                .forEach(zeile -> zeile.erstattungOffen = true);
    }

    @Override
    public synchronized List<Erstattung> offeneErstattungen(UUID spieler) {
        List<Erstattung> liste = new ArrayList<>();
        for (Map.Entry<Long, Map<UUID, Zeile>> eintrag : spenden.entrySet()) {
            Zeile zeile = eintrag.getValue().get(spieler);
            if (zeile != null && zeile.erstattungOffen) {
                liste.add(new Erstattung(eintrag.getKey(),
                        projekte.get(eintrag.getKey()).name(), zeile.summe));
            }
        }
        return List.copyOf(liste);
    }

    @Override
    public synchronized boolean quittiere(long projekt, UUID spieler) {
        Zeile zeile = spenden.getOrDefault(projekt, Map.of()).get(spieler);
        if (zeile == null || !zeile.erstattungOffen) {
            return false;
        }
        zeile.erstattungOffen = false;
        return true;
    }
}
