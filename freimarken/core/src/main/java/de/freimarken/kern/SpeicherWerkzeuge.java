package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/** Die Spezialwerkzeuge im Speicher - fuer Proben und den Betrieb ohne Datenbank. */
public final class SpeicherWerkzeuge implements Werkzeugablage {

    private final Map<Long, Stueck> zeilen = new TreeMap<>();
    private long naechste = 1L;

    @Override
    public synchronized List<Stueck> von(UUID besitzer) {
        List<Stueck> liste = new ArrayList<>();
        for (Stueck s : zeilen.values()) {
            if (s.besitzer().equals(besitzer)) {
                liste.add(s);
            }
        }
        return List.copyOf(liste);
    }

    @Override
    public synchronized Optional<Stueck> nummer(long nummer) {
        return Optional.ofNullable(zeilen.get(nummer));
    }

    @Override
    public synchronized long lege(UUID besitzer, Werkzeugart art, Instant am) {
        for (Stueck s : zeilen.values()) {
            if (s.besitzer().equals(besitzer) && s.art() == art) {
                return -1L;
            }
        }
        long nummer = naechste++;
        zeilen.put(nummer, new Stueck(nummer, besitzer, art, 1, 0));
        return nummer;
    }

    @Override
    public synchronized boolean ersetze(long nummer, UUID besitzer, int bisher, Instant am) {
        Stueck s = zeilen.get(nummer);
        if (s == null || !s.besitzer().equals(besitzer) || s.generation() != bisher) {
            return false;
        }
        zeilen.put(nummer, new Stueck(nummer, besitzer, s.art(), bisher + 1, s.abnutzung()));
        return true;
    }

    @Override
    public synchronized boolean repariere(long nummer, UUID besitzer, int bisher, Instant am) {
        Stueck s = zeilen.get(nummer);
        if (s == null || !s.besitzer().equals(besitzer) || s.abnutzung() != bisher) {
            return false;
        }
        zeilen.put(nummer, new Stueck(nummer, besitzer, s.art(), s.generation(), 0));
        return true;
    }

    @Override
    public synchronized boolean nutze(long nummer, UUID besitzer, int generation, int punkte,
                                      int hoechst, Instant am) {
        Stueck s = zeilen.get(nummer);
        if (s == null || !s.besitzer().equals(besitzer) || s.generation() != generation
                || punkte <= 0 || s.abnutzung() >= hoechst) {
            return false;
        }
        zeilen.put(nummer, new Stueck(nummer, s.besitzer(), s.art(), generation,
                Math.min(hoechst, s.abnutzung() + punkte)));
        return true;
    }
}
