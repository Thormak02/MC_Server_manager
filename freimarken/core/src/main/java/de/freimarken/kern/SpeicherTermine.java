package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/** Die Termine im Arbeitsspeicher, fuer Proben und einen Server ohne Datenbank. */
public final class SpeicherTermine implements Terminablage {

    private record Zahlung(long termin, UUID spieler, long mark, Instant am) { }

    private final Map<Long, Termin> termine = new HashMap<>();
    private final Set<Long> verborgene = new HashSet<>();
    private final Map<Long, Set<UUID>> dabei = new HashMap<>();
    private final List<Zahlung> zahlungen = new ArrayList<>();
    private long naechste = 1L;

    @Override
    public synchronized Termin lege(String titel, String beschreibung, Instant beginn,
                                    Instant ende, UUID angelegtVon, Instant jetzt) {
        Termin neu = new Termin(naechste, null, titel, beschreibung, beginn, ende, null,
                angelegtVon, jetzt);
        termine.put(naechste++, neu);
        return neu;
    }

    @Override
    public synchronized void aendere(Termin termin) {
        termine.replace(termin.nummer(), termin);
    }

    @Override
    public synchronized Optional<Termin> hole(long nummer) {
        return Optional.ofNullable(termine.get(nummer));
    }

    @Override
    public synchronized List<Termin> kommende(Instant jetzt) {
        return suche(termin -> !termin.vorbei(jetzt), Termin::beginn);
    }

    @Override
    public synchronized List<Termin> beendete(Instant jetzt) {
        return suche(termin -> termin.vorbei(jetzt) && !termin.fest() && !termin.abgesagt(),
                Termin::ende);
    }

    @Override
    public synchronized void setzeFest(String schluessel, String titel, String beschreibung,
                                       Instant beginn, Instant ende, Instant jetzt) {
        Termin alt = termine.values().stream()
                .filter(termin -> schluessel.equals(termin.schluessel())).findFirst()
                .orElse(null);
        long nummer = alt == null ? naechste++ : alt.nummer();
        termine.put(nummer, new Termin(nummer, schluessel, titel, beschreibung, beginn, ende,
                null, null, alt == null ? jetzt : alt.angelegtAm()));
    }

    @Override
    public synchronized boolean meldeAn(long nummer, UUID spieler, Instant jetzt) {
        return dabei.computeIfAbsent(nummer, neu -> new HashSet<>()).add(spieler);
    }

    @Override
    public synchronized void meldeAb(long nummer, UUID spieler) {
        dabei.getOrDefault(nummer, new HashSet<>()).remove(spieler);
    }

    @Override
    public synchronized int anmeldungen(long nummer) {
        return dabei.getOrDefault(nummer, Set.of()).size();
    }

    @Override
    public synchronized void raeumeAnmeldungen(Instant jetzt) {
        dabei.keySet().removeIf(nummer -> termine.get(nummer).vorbei(jetzt));
    }

    @Override
    public synchronized long preisSumme(Instant ab) {
        return zahlungen.stream().filter(zahlung -> !zahlung.am().isBefore(ab))
                .mapToLong(Zahlung::mark).sum();
    }

    @Override
    public synchronized void merkePreis(long nummer, UUID spieler, long mark,
                                        UUID vergebenVon, Instant jetzt) {
        zahlungen.add(new Zahlung(nummer, spieler, mark, jetzt));
    }

    @Override
    public synchronized List<Preis> preise(long nummer) {
        return zahlungen.stream()
                .filter(zahlung -> zahlung.termin() == nummer && zahlung.spieler() != null)
                .map(zahlung -> new Preis(zahlung.spieler(), zahlung.mark())).toList();
    }

    @Override
    public synchronized boolean verbirg(long nummer) {
        if (termine.remove(nummer) != null) {
            verborgene.add(nummer);
        }
        dabei.remove(nummer);
        zahlungen.replaceAll(zahlung -> zahlung.termin() != nummer ? zahlung
                : new Zahlung(nummer, null, zahlung.mark(), zahlung.am()));
        return verborgene.contains(nummer);
    }

    private List<Termin> suche(Predicate<Termin> welche, Function<Termin, Instant> zeit) {
        return termine.values().stream().filter(welche)
                .sorted(Comparator.comparing(zeit).thenComparing(Termin::nummer)).toList();
    }
}
