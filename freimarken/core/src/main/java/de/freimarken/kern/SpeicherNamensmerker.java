package de.freimarken.kern;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Der Namensmerker im Speicher - fuer den Betrieb ohne Datenbank und fuer Proben. */
public final class SpeicherNamensmerker implements Namensmerker {

    private final Set<String> gemerkt = ConcurrentHashMap.newKeySet();

    @Override
    public boolean hatSchon(UUID spieler, Umbenennung.Was was) {
        return gemerkt.contains(spieler + ":" + was);
    }

    @Override
    public void merke(UUID spieler, Umbenennung.Was was) {
        gemerkt.add(spieler + ":" + was);
    }
}
