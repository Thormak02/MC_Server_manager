package de.freimarken.kern;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Die Buendnisse im Speicher [A39] - ohne Datenbank und fuer die Proben. */
public final class SpeicherBuendnisse implements Buendnisablage {

    private final Map<UUID, Mitglied> zeilen = new LinkedHashMap<>();

    /** Die Einladungen [J42], Schluessel "ziel|buendnis". */
    private final Map<String, Einladung> einladungen = new java.util.TreeMap<>();

    private static String schluessel(UUID ziel, UUID buendnis) {
        return ziel + "|" + buendnis;
    }

    @Override
    public synchronized List<Einladung> einladungen() {
        return List.copyOf(einladungen.values());
    }

    @Override
    public synchronized void ladeEin(Einladung einladung) {
        einladungen.put(schluessel(einladung.ziel(), einladung.buendnis()), einladung);
    }

    @Override
    public synchronized boolean loescheEinladung(UUID ziel, UUID buendnis) {
        return einladungen.remove(schluessel(ziel, buendnis)) != null;
    }

    @Override
    public synchronized void loescheEinladungenAn(UUID ziel) {
        einladungen.values().removeIf(e -> e.ziel().equals(ziel));
    }

    @Override
    public synchronized void loescheEinladungenVon(UUID buendnis) {
        einladungen.values().removeIf(e -> e.buendnis().equals(buendnis));
    }

    @Override
    public synchronized int loescheAbgelaufene(java.time.Instant jetzt) {
        int vorher = einladungen.size();
        einladungen.values().removeIf(e -> !e.bis().isAfter(jetzt));
        return vorher - einladungen.size();
    }

    /** Aelteste zuerst, bei gleicher Zeit nach Kennung - dieselbe Ordnung wie MariaDB. */
    public static final Comparator<Mitglied> ORDNUNG = Comparator.comparing(Mitglied::seit)
            .thenComparing(m -> m.stadt().toString());

    @Override
    public synchronized List<Mitglied> alle() {
        List<Mitglied> alle = new ArrayList<>(zeilen.values());
        alle.sort(ORDNUNG);
        return List.copyOf(alle);
    }

    @Override
    public synchronized Optional<Mitglied> vonStadt(UUID stadt) {
        return Optional.ofNullable(zeilen.get(stadt));
    }

    @Override
    public synchronized List<Mitglied> mitglieder(UUID buendnis) {
        return alle().stream().filter(m -> m.buendnis().equals(buendnis)).toList();
    }

    @Override
    public synchronized void trageEin(Mitglied mitglied) {
        if (zeilen.containsKey(mitglied.stadt())) {
            throw new IllegalStateException("Die Stadt ist schon in einem Buendnis: "
                    + mitglied.stadt());
        }
        zeilen.put(mitglied.stadt(), mitglied);
    }

    @Override
    public synchronized boolean trageAus(UUID stadt) {
        return zeilen.remove(stadt) != null;
    }

    @Override
    public synchronized void benenne(UUID buendnis, String name) {
        zeilen.replaceAll((stadt, m) -> m.buendnis().equals(buendnis)
                ? new Mitglied(m.stadt(), m.buendnis(), name, m.fuehrt(), m.eingezahlt(),
                        m.seit())
                : m);
    }

    @Override
    public synchronized void setzeFuehrung(UUID buendnis, UUID stadt) {
        zeilen.replaceAll((s, m) -> m.buendnis().equals(buendnis)
                ? new Mitglied(m.stadt(), m.buendnis(), m.name(), m.stadt().equals(stadt),
                        m.eingezahlt(), m.seit())
                : m);
    }

    @Override
    public synchronized void zahleEin(UUID stadt, long betrag) {
        Mitglied m = zeilen.get(stadt);
        if (m == null) {
            throw new IllegalStateException("Die Stadt ist in keinem Buendnis: " + stadt);
        }
        zeilen.put(stadt, new Mitglied(m.stadt(), m.buendnis(), m.name(), m.fuehrt(),
                Math.addExact(m.eingezahlt(), betrag), m.seit()));
    }
}
