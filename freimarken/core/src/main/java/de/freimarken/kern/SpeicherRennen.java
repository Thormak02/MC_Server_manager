package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Die Rennen im Arbeitsspeicher - ohne Datenbank und fuer die Proben.
 *
 * <p><b>Vergisst beim Neustart</b>, und das kostet hier Geld: Nach einem Neustart zahlt jedes
 * erste Ziel noch einmal, und eine Anmeldung zu einem geplanten Rennen ist weg - samt dem
 * Startgeld, das niemand mehr zurueckzahlt. Fuer einen Probelauf ist das tragbar; die
 * Startwarnung sagt es.
 *
 * <p><b>{@code synchronized} auf jeder Methode</b>: Die Antworten von {@link #merkeErstesZiel},
 * {@link #merkeWochenpreis}, {@link #meldeAn} und {@link #merkeAbgerechnet} sind Riegel, und
 * an ihnen haengt Geld.
 */
public final class SpeicherRennen implements Rennablage {

    /** Bestzeiten nach Strecke, darin nach Spieler. */
    private final Map<String, Map<UUID, Zeitzeile>> bestzeiten = new HashMap<>();

    /** Wochenzeiten nach Woche und Strecke, darin nach Spieler. */
    private final Map<LocalDate, Map<String, Map<UUID, Zeitzeile>>> wochen = new HashMap<>();

    private final Set<String> ersteZiele = new HashSet<>();

    private final Set<String> wochenpreise = new HashSet<>();

    private final Map<String, Map<UUID, Anmeldung>> anmeldungen = new LinkedHashMap<>();

    private final Map<String, Instant> beginne = new HashMap<>();

    private final Set<String> abgerechnet = new HashSet<>();

    /** Die Ordnung jeder Bestenliste - dieselbe wie im ORDER BY der Datenbank. */
    static final Comparator<Zeitzeile> ORDNUNG = Comparator.comparingLong(Zeitzeile::zeitMs)
            .thenComparing(Zeitzeile::am)
            .thenComparing(zeile -> zeile.spieler().toString());

    @Override
    public synchronized Optional<Zeitzeile> bestzeit(UUID spieler, String strecke) {
        Rennablage.pruefePflicht(spieler);
        String name = name(strecke);
        return Optional.ofNullable(bestzeiten.getOrDefault(name, Map.of()).get(spieler));
    }

    @Override
    public synchronized Optional<Long> merkeZeit(UUID spieler, String strecke,
                                                 LocalDate woche, long zeitMs,
                                                 Instant jetzt, Integer pferdStufe) {
        Rennablage.pruefePflicht(spieler, woche, jetzt);
        if (zeitMs < 0L) {
            throw new IllegalArgumentException("Eine Zeit unter null: " + zeitMs);
        }
        String name = name(strecke);
        Zeitzeile neu = new Zeitzeile(spieler, name, zeitMs, jetzt, pferdStufe);
        Map<UUID, Zeitzeile> strecken = bestzeiten.computeIfAbsent(name, n -> new HashMap<>());
        Zeitzeile vorher = strecken.get(spieler);
        if (vorher == null || zeitMs < vorher.zeitMs()) {
            strecken.put(spieler, neu);
        }
        Map<UUID, Zeitzeile> woechentlich = wochen.computeIfAbsent(woche, w -> new HashMap<>())
                .computeIfAbsent(name, n -> new HashMap<>());
        Zeitzeile dieseWoche = woechentlich.get(spieler);
        if (dieseWoche == null || zeitMs < dieseWoche.zeitMs()) {
            woechentlich.put(spieler, neu);
        }
        return vorher == null ? Optional.empty() : Optional.of(vorher.zeitMs());
    }

    @Override
    public synchronized List<Zeitzeile> bestzeiten(String strecke, int hoechstens) {
        List<Zeitzeile> alle = new ArrayList<>(bestzeiten.getOrDefault(name(strecke), Map.of())
                .values());
        alle.sort(ORDNUNG);
        return List.copyOf(alle.subList(0, Math.min(Math.max(hoechstens, 0), alle.size())));
    }

    @Override
    public synchronized int platz(UUID spieler, String strecke) {
        Rennablage.pruefePflicht(spieler);
        List<Zeitzeile> alle = new ArrayList<>(bestzeiten.getOrDefault(name(strecke), Map.of())
                .values());
        alle.sort(ORDNUNG);
        for (int platz = 0; platz < alle.size(); platz++) {
            if (alle.get(platz).spieler().equals(spieler)) {
                return platz + 1;
            }
        }
        return 0;
    }

    @Override
    public synchronized int fahrer(String strecke) {
        return bestzeiten.getOrDefault(name(strecke), Map.of()).size();
    }

    @Override
    public synchronized Optional<Zeitzeile> wochenbester(String strecke, LocalDate woche) {
        Rennablage.pruefePflicht(woche);
        return wochen.getOrDefault(woche, Map.of()).getOrDefault(name(strecke), Map.of())
                .values().stream().min(ORDNUNG);
    }

    @Override
    public synchronized List<Zeitzeile> wochenbeste(String strecke, LocalDate woche,
                                                    int hoechstens) {
        Rennablage.pruefePflicht(woche);
        List<Zeitzeile> alle = new ArrayList<>(wochen.getOrDefault(woche, Map.of())
                .getOrDefault(name(strecke), Map.of()).values());
        alle.sort(ORDNUNG);
        return List.copyOf(alle.subList(0, Math.min(Math.max(hoechstens, 0), alle.size())));
    }

    @Override
    public synchronized boolean merkeErstesZiel(UUID spieler, String strecke, Instant jetzt) {
        Rennablage.pruefePflicht(spieler, jetzt);
        return ersteZiele.add(spieler + "|" + name(strecke));
    }

    @Override
    public synchronized boolean merkeWochenpreis(LocalDate woche, String strecke,
                                                 UUID spieler, long zeitMs, Instant jetzt) {
        Rennablage.pruefePflicht(woche, spieler, jetzt);
        return wochenpreise.add(woche + "|" + name(strecke));
    }

    @Override
    public synchronized boolean wochenpreisVergeben(LocalDate woche, String strecke) {
        Rennablage.pruefePflicht(woche);
        return wochenpreise.contains(woche + "|" + name(strecke));
    }

    @Override
    public synchronized int raeumeWochen(LocalDate vor) {
        Rennablage.pruefePflicht(vor);
        int geraeumt = 0;
        var zeilen = wochen.entrySet().iterator();
        while (zeilen.hasNext()) {
            var woche = zeilen.next();
            if (woche.getKey().isBefore(vor)) {
                for (Map<UUID, Zeitzeile> strecke : woche.getValue().values()) {
                    geraeumt += strecke.size();
                }
                zeilen.remove();
            }
        }
        return geraeumt;
    }

    @Override
    public synchronized int vergiss(UUID spieler, String strecke) {
        Rennablage.pruefePflicht(spieler);
        String nur = strecke == null ? null : name(strecke);
        int weg = 0;
        for (var eintrag : bestzeiten.entrySet()) {
            if ((nur == null || nur.equals(eintrag.getKey()))
                    && eintrag.getValue().remove(spieler) != null) {
                weg++;
            }
        }
        for (Map<String, Map<UUID, Zeitzeile>> woche : wochen.values()) {
            for (var eintrag : woche.entrySet()) {
                if ((nur == null || nur.equals(eintrag.getKey()))
                        && eintrag.getValue().remove(spieler) != null) {
                    weg++;
                }
            }
        }
        var marken = ersteZiele.iterator();
        while (marken.hasNext()) {
            String marke = marken.next();
            if (marke.startsWith(spieler + "|")
                    && (nur == null || marke.equals(spieler + "|" + nur))) {
                marken.remove();
                weg++;
            }
        }
        return weg;
    }

    @Override
    public synchronized boolean meldeAn(String lauf, Instant beginn, UUID spieler,
                                        long eingezahlt, Instant jetzt) {
        Rennablage.pruefePflicht(beginn, spieler, jetzt);
        String schluessel = Rennablage.pruefeLauf(lauf);
        if (eingezahlt < 0L) {
            throw new IllegalArgumentException("Ein Startgeld unter null: " + eingezahlt);
        }
        Map<UUID, Anmeldung> dieses = anmeldungen.computeIfAbsent(schluessel,
                l -> new LinkedHashMap<>());
        if (dieses.containsKey(spieler)) {
            return false;
        }
        dieses.put(spieler, new Anmeldung(spieler, eingezahlt, jetzt));
        beginne.putIfAbsent(schluessel, beginn);
        return true;
    }

    @Override
    public synchronized List<Anmeldung> anmeldungen(String lauf) {
        List<Anmeldung> alle = new ArrayList<>(anmeldungen.getOrDefault(
                Rennablage.pruefeLauf(lauf), Map.of()).values());
        alle.sort(Comparator.comparing(Anmeldung::am)
                .thenComparing(anmeldung -> anmeldung.spieler().toString()));
        return List.copyOf(alle);
    }

    @Override
    public synchronized Optional<Long> streiche(String lauf, UUID spieler) {
        Rennablage.pruefePflicht(spieler);
        Map<UUID, Anmeldung> dieses = anmeldungen.get(Rennablage.pruefeLauf(lauf));
        Anmeldung weg = dieses == null ? null : dieses.remove(spieler);
        return weg == null ? Optional.empty() : Optional.of(weg.eingezahlt());
    }

    @Override
    public synchronized boolean merkeAbgerechnet(String lauf, Instant jetzt) {
        Rennablage.pruefePflicht(jetzt);
        return abgerechnet.add(Rennablage.pruefeLauf(lauf));
    }

    @Override
    public synchronized boolean istAbgerechnet(String lauf) {
        return abgerechnet.contains(Rennablage.pruefeLauf(lauf));
    }

    @Override
    public synchronized List<String> offeneLaeufe(Instant beginnVor) {
        Rennablage.pruefePflicht(beginnVor);
        List<String> offen = new ArrayList<>();
        for (var eintrag : anmeldungen.entrySet()) {
            Instant beginn = beginne.get(eintrag.getKey());
            if (!eintrag.getValue().isEmpty() && !abgerechnet.contains(eintrag.getKey())
                    && beginn != null && beginn.isBefore(beginnVor)) {
                offen.add(eintrag.getKey());
            }
        }
        offen.sort(null);
        return List.copyOf(offen);
    }

    private static String name(String strecke) {
        return Rennablage.pruefeName(strecke, Rennstrecke.HOECHSTE_SCHLUESSELLAENGE);
    }
}
