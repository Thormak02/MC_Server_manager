package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

/** Die Fehlerberichte im Arbeitsspeicher - fuer Proben und den Lauf ohne Datenbank. */
public final class SpeicherFehlerberichte implements Fehlerablage {

    private final Map<Long, Fehlerbericht> zeilen = new TreeMap<>();
    private long naechste = 1L;

    @Override
    public synchronized Fehlerbericht lege(UUID melder, String text, String welt, int x, int y,
                                           int z, String umgebung, Instant jetzt) {
        Fehlerbericht neu = new Fehlerbericht(naechste, melder, text, welt, x, y, z, umgebung,
                jetzt, Fehlerstand.OFFEN, "", true);
        zeilen.put(naechste++, neu);
        return neu;
    }

    @Override
    public synchronized int offeneVon(UUID melder) {
        return (int) von(melder).stream().filter(b -> !b.stand().fertig()).count();
    }

    @Override
    public synchronized Optional<Instant> letzterVon(UUID melder) {
        return von(melder).stream().map(Fehlerbericht::gemeldetAm)
                .max(Comparator.naturalOrder());
    }

    @Override
    public synchronized List<Fehlerbericht> vonSpieler(UUID melder, int hoechstens) {
        List<Fehlerbericht> seine = von(melder);
        return seine.reversed().stream().limit(hoechstens).toList();
    }

    @Override
    public synchronized boolean setze(long nummer, UUID melder, Fehlerstand stand,
                                      String antwort, boolean gelesen, Instant jetzt) {
        Fehlerbericht alt = zeilen.get(nummer);
        if (alt == null || !alt.melder().equals(melder)) {
            return false;
        }
        zeilen.put(nummer, new Fehlerbericht(nummer, melder, alt.text(), alt.welt(), alt.x(),
                alt.y(), alt.z(), alt.umgebung(), alt.gemeldetAm(), stand, antwort, gelesen));
        return true;
    }

    @Override
    public synchronized List<Fehlerbericht> ungelesen(UUID melder) {
        return von(melder).stream().filter(b -> !b.gelesen()).toList();
    }

    @Override
    public synchronized void vermerkeGelesen(Fehlerbericht gelesen) {
        Fehlerbericht jetzt = zeilen.get(gelesen.nummer());
        if (jetzt != null && jetzt.stand() == gelesen.stand()
                && jetzt.antwort().equals(gelesen.antwort())) {
            setze(jetzt.nummer(), jetzt.melder(), jetzt.stand(), jetzt.antwort(), true,
                    jetzt.gemeldetAm());
        }
    }

    private List<Fehlerbericht> von(UUID melder) {
        return new ArrayList<>(zeilen.values().stream()
                .filter(b -> b.melder().equals(melder)).toList());
    }
}
