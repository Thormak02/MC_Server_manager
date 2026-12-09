package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** Die Werbungen im Speicher - fuer Proben und den Betrieb ohne Datenbank. */
public final class SpeicherWerbung implements Werbeablage {

    private final Map<Long, Werbung> zeilen = new TreeMap<>();
    private long naechste = 1L;

    @Override
    public synchronized List<Werbung> laufende(String art, Instant jetzt) {
        List<Werbung> l = new ArrayList<>();
        for (Werbung w : zeilen.values()) {
            if (w.art().equals(art) && w.laeuft(jetzt)) {
                l.add(w);
            }
        }
        return List.copyOf(l);
    }

    @Override
    public synchronized Werbung lege(Werbung neu) {
        Werbung mitId = new Werbung(naechste++, neu.art(), neu.spieler(), neu.welt(), neu.x(),
                neu.y(), neu.z(), neu.text(), neu.von(), neu.bis(), neu.bezahlt(), null);
        zeilen.put(mitId.id(), mitId);
        return mitId;
    }

    @Override
    public synchronized boolean verlaengere(Werbung alt, Instant neuBis, long neuBezahlt) {
        Werbung w = zeilen.get(alt.id());
        if (w == null || w.entfernt() != null || !w.spieler().equals(alt.spieler())
                || !w.bis().equals(alt.bis())) {
            return false;
        }
        zeilen.put(w.id(), new Werbung(w.id(), w.art(), w.spieler(), w.welt(), w.x(), w.y(),
                w.z(), w.text(), w.von(), neuBis, neuBezahlt, null));
        return true;
    }

    @Override
    public synchronized boolean entferne(long id, String art, UUID team) {
        Werbung w = zeilen.get(id);
        if (w == null || w.entfernt() != null || !w.art().equals(art)) {
            return false;
        }
        zeilen.put(id, new Werbung(w.id(), w.art(), w.spieler(), w.welt(), w.x(), w.y(), w.z(),
                w.text(), w.von(), w.bis(), w.bezahlt(), team));
        return true;
    }

    @Override
    public synchronized int raeumeAb(Instant vor) {
        int n = 0;
        for (var it = zeilen.values().iterator(); it.hasNext(); ) {
            if (it.next().bis().isBefore(vor)) {
                it.remove();
                n++;
            }
        }
        return n;
    }
}
