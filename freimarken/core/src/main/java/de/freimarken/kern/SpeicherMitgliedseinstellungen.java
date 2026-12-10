package de.freimarken.kern;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Die Mitgliedseinstellungen im Speicher [C11] - fuer Proben und den Betrieb ohne Datenbank. */
public final class SpeicherMitgliedseinstellungen implements Mitgliedseinstellungsablage {

    private final Map<UUID, Mitgliedseinstellung> stand = new ConcurrentHashMap<>();

    @Override
    public Optional<Mitgliedseinstellung> lies(UUID spieler) {
        return spieler == null ? Optional.empty() : Optional.ofNullable(stand.get(spieler));
    }

    @Override
    public void setze(Mitgliedseinstellung einstellung) {
        if (einstellung == null) {
            throw new IllegalArgumentException("Ohne Einstellung gibt es nichts zu setzen");
        }
        stand.put(einstellung.spieler(), einstellung);
    }

    @Override
    public java.util.List<UUID> mitTafel() {
        return stand.values().stream().filter(Mitgliedseinstellung::tafel)
                .map(Mitgliedseinstellung::spieler).sorted().toList();
    }
}
