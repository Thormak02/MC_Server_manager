package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Der Wirtschaftsbericht im Arbeitsspeicher - fuer Proben und fuer einen Server ohne Datenbank.
 *
 * <p>Er haengt an keiner Kasse: Ohne Datenbank liest niemand den Bericht. Was er zaehlen soll,
 * legen die Proben ueber die paketeigenen Methoden hinein.
 */
public final class SpeicherBericht implements Berichtsablage {

    private final List<Zeile> buch = new ArrayList<>();
    private final Map<UUID, Long> staende = new HashMap<>();
    private final Set<UUID> stadtkassen = new HashSet<>();
    private final Set<UUID> buendniskassen = new HashSet<>();
    private final Map<LocalDate, Set<UUID>> taetige = new TreeMap<>();
    private final TreeMap<LocalDate, Wirtschaftswoche> wochen = new TreeMap<>();
    private final Map<LocalDate, Map<Wirtschaftsgruppe, Long>> gruppen = new HashMap<>();
    private final Map<LocalDate, Map<String, Warenpreis>> preise = new HashMap<>();

    long buche(UUID konto, Instant zeitpunkt, String grund, long betrag) {
        buch.add(new Zeile(buch.size() + 1L, konto, zeitpunkt, grund, betrag));
        aendereOhneBuchung(konto, betrag);
        return buch.size();
    }

    void aendereOhneBuchung(UUID konto, long betrag) {
        staende.merge(konto, betrag, Long::sum);
    }

    void gruendeStadt(UUID kasse) {
        stadtkassen.add(kasse);
    }

    void loeseStadtAuf(UUID kasse) {
        stadtkassen.remove(kasse);
    }

    /** Die Kasse eines Buendnisses [C40] - sie zaehlt wie eine Stadtkasse nie mit. */
    void gruendeBuendnis(UUID buendnis) {
        buendniskassen.add(buendnis);
    }

    void warTaetig(UUID spieler, LocalDate tag) {
        taetige.computeIfAbsent(tag, neu -> new HashSet<>()).add(spieler);
    }

    Map<Wirtschaftsgruppe, Long> gruppen(LocalDate bis) {
        return gruppen.getOrDefault(bis, Map.of());
    }

    Map<String, Warenpreis> preise(LocalDate tag) {
        return preise.getOrDefault(tag, Map.of());
    }

    @Override
    public Optional<Wirtschaftswoche> letzteWoche() {
        return Optional.ofNullable(wochen.lastEntry()).map(Map.Entry::getValue);
    }

    @Override
    public List<Zeile> buchungenNach(long id, int hoechstens) {
        return buch.stream().filter(zeile -> zeile.id() > id).limit(hoechstens).toList();
    }

    @Override
    public long letzteBuchungBis(Instant grenze) {
        return buch.stream().filter(zeile -> !zeile.zeitpunkt().isAfter(grenze))
                .mapToLong(Zeile::id).max().orElse(0L);
    }

    @Override
    public long geldmengeNach(long id) {
        long jetzt = staende.entrySet().stream()
                .filter(konto -> !stadtkassen.contains(konto.getKey()))
                .filter(konto -> !buendniskassen.contains(konto.getKey()))
                .filter(konto -> !Treuhand.KONTO.equals(konto.getKey()))
                .mapToLong(Map.Entry::getValue).sum();
        long seither = buch.stream().filter(zeile -> zeile.id() > id)
                .filter(zeile -> Berichtsregel.gruppe(zeile.grund())
                        .filter(gruppe -> gruppe == Wirtschaftsgruppe.STADTKASSEN
                                || gruppe == Wirtschaftsgruppe.TREUHAND).isEmpty())
                .mapToLong(Zeile::betrag).sum();
        return jetzt - seither;
    }

    @Override
    public int aktive(LocalDate von, LocalDate bis) {
        Set<UUID> spieler = new HashSet<>();
        taetige.forEach((tag, dabei) -> {
            if (!tag.isBefore(von) && !tag.isAfter(bis)) {
                spieler.addAll(dabei);
            }
        });
        return spieler.size();
    }

    @Override
    public void schliesseAb(Wirtschaftswoche woche, Map<Wirtschaftsgruppe, Long> netto) {
        if (wochen.putIfAbsent(woche.bis(), woche) != null) {
            throw new IllegalStateException("Die Woche bis " + woche.bis() + " gibt es schon");
        }
        gruppen.put(woche.bis(), Map.copyOf(netto));
    }

    @Override
    public void schreibePreise(LocalDate tag, List<Warenpreis> neue) {
        Map<String, Warenpreis> desTages = preise.computeIfAbsent(tag, neu -> new TreeMap<>());
        neue.forEach(preis -> desTages.put(preis.ware(), preis));
    }
}
