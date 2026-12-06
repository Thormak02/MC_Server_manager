package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Die Schnitzeljagd im Arbeitsspeicher - ohne Datenbank und fuer die Proben.
 *
 * <p><b>Vergisst beim Neustart</b>, und das kostet Geld: Nach einem Neustart zahlt
 * "geschafft" in derselben Woche noch einmal, und die Ziehung wechselt. Die Startwarnung
 * sagt es. {@code synchronized} auf jeder Methode, denn an den Antworten haengt Geld.
 */
public final class SpeicherJagd implements Jagdablage {

    private record Schluessel(LocalDate woche, UUID spieler) {
    }

    private record Marke(LocalDate woche, String marke) {
    }

    private final Map<LocalDate, List<String>> ziehungen = new HashMap<>();
    private final Map<Schluessel, Lauf> laeufe = new HashMap<>();
    private final Map<Schluessel, Instant> fertigAm = new HashMap<>();
    private final Map<Marke, UUID> zahlungen = new HashMap<>();

    @Override
    public synchronized Optional<List<String>> ziehung(LocalDate woche) {
        return Optional.ofNullable(ziehungen.get(woche));
    }

    @Override
    public synchronized boolean merkeZiehung(LocalDate woche, List<String> stationen,
                                             Instant jetzt) {
        if (woche == null || jetzt == null) {
            throw new IllegalArgumentException("Woche und Zeitpunkt sind Pflicht");
        }
        List<String> liste = Jagdablage.ausZeile(Jagdablage.alsZeile(stationen));
        return ziehungen.putIfAbsent(woche, liste) == null;
    }

    @Override
    public synchronized int verwirfWoche(LocalDate woche) {
        ziehungen.remove(woche);
        zahlungen.keySet().removeIf(marke -> marke.woche().equals(woche)
                && marke.marke().startsWith(ZWEITLAUF));
        int weg = 0;
        for (Schluessel schluessel : new ArrayList<>(laeufe.keySet())) {
            if (schluessel.woche().equals(woche)) {
                laeufe.remove(schluessel);
                fertigAm.remove(schluessel);
                weg++;
            }
        }
        return weg;
    }

    @Override
    public synchronized Optional<Lauf> lauf(LocalDate woche, UUID spieler) {
        Jagdablage.pruefe(woche, spieler);
        return Optional.ofNullable(laeufe.get(new Schluessel(woche, spieler)));
    }

    @Override
    public synchronized boolean beginne(LocalDate woche, UUID spieler, Instant jetzt) {
        Jagdablage.pruefe(woche, spieler);
        return laeufe.putIfAbsent(new Schluessel(woche, spieler),
                new Lauf(0, jetzt, jetzt, OptionalLong.empty())) == null;
    }

    @Override
    public synchronized boolean beginneNeu(LocalDate woche, UUID spieler, Instant jetzt) {
        Jagdablage.pruefe(woche, spieler);
        Schluessel schluessel = new Schluessel(woche, spieler);
        Lauf lauf = laeufe.get(schluessel);
        if (lauf == null || lauf.fertig()) {
            return false;
        }
        laeufe.put(schluessel, new Lauf(0, jetzt, jetzt, OptionalLong.empty()));
        return true;
    }

    @Override
    public synchronized boolean stemple(LocalDate woche, UUID spieler, int bisher,
                                        Instant jetzt) {
        Jagdablage.pruefe(woche, spieler);
        Schluessel schluessel = new Schluessel(woche, spieler);
        Lauf lauf = laeufe.get(schluessel);
        if (lauf == null || lauf.fertig() || lauf.stempel() != bisher) {
            return false;
        }
        laeufe.put(schluessel, new Lauf(bisher + 1, lauf.begonnen(), jetzt,
                OptionalLong.empty()));
        return true;
    }

    @Override
    public synchronized boolean beende(LocalDate woche, UUID spieler, long zeitMs,
                                       Instant jetzt) {
        Jagdablage.pruefe(woche, spieler);
        Schluessel schluessel = new Schluessel(woche, spieler);
        Lauf lauf = laeufe.get(schluessel);
        if (lauf == null || lauf.fertig()) {
            return false;
        }
        laeufe.put(schluessel, new Lauf(lauf.stempel(), lauf.begonnen(), lauf.gestempelt(),
                OptionalLong.of(zeitMs)));
        fertigAm.put(schluessel, jetzt);
        return true;
    }

    @Override
    public synchronized boolean merkeZahlung(LocalDate woche, String marke, UUID spieler,
                                             long mark, long zeitMs, Instant jetzt) {
        Jagdablage.pruefe(woche, spieler);
        Jagdablage.pruefeMarke(marke);
        return zahlungen.putIfAbsent(new Marke(woche, marke), spieler) == null;
    }

    @Override
    public synchronized boolean zahlungVergeben(LocalDate woche, String marke) {
        return zahlungen.containsKey(new Marke(woche, marke));
    }

    @Override
    public synchronized List<Zeitzeile> wochenbeste(LocalDate woche, int hoechstens) {
        List<Map.Entry<Schluessel, Lauf>> fertige = new ArrayList<>();
        for (Map.Entry<Schluessel, Lauf> eintrag : laeufe.entrySet()) {
            if (eintrag.getKey().woche().equals(woche) && eintrag.getValue().fertig()
                    && !zahlungen.containsKey(new Marke(woche,
                            Jagdablage.markeZweitlauf(eintrag.getKey().spieler())))) {
                fertige.add(eintrag);
            }
        }
        fertige.sort(Comparator.comparingLong((Map.Entry<Schluessel, Lauf> e) ->
                        e.getValue().zeitMs().getAsLong())
                .thenComparing(e -> fertigAm.get(e.getKey())));
        List<Zeitzeile> zeilen = new ArrayList<>();
        for (Map.Entry<Schluessel, Lauf> eintrag : fertige) {
            if (zeilen.size() >= hoechstens) {
                break;
            }
            zeilen.add(new Zeitzeile(eintrag.getKey().spieler(),
                    eintrag.getValue().zeitMs().getAsLong()));
        }
        return List.copyOf(zeilen);
    }

    @Override
    public synchronized int fertige(LocalDate woche) {
        int zahl = 0;
        for (Map.Entry<Schluessel, Lauf> eintrag : laeufe.entrySet()) {
            if (eintrag.getKey().woche().equals(woche) && eintrag.getValue().fertig()) {
                zahl++;
            }
        }
        return zahl;
    }

    @Override
    public synchronized int vergiss(LocalDate woche, UUID spieler) {
        Jagdablage.pruefe(woche, spieler);
        Schluessel schluessel = new Schluessel(woche, spieler);
        fertigAm.remove(schluessel);
        return laeufe.remove(schluessel) == null ? 0 : 1;
    }

    @Override
    public synchronized void raeumeWochen(LocalDate vor) {
        ziehungen.keySet().removeIf(woche -> woche.isBefore(vor));
        laeufe.keySet().removeIf(schluessel -> schluessel.woche().isBefore(vor));
        fertigAm.keySet().removeIf(schluessel -> schluessel.woche().isBefore(vor));
    }
}
