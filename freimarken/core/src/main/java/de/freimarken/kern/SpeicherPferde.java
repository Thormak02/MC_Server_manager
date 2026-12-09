package de.freimarken.kern;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Die Pferde im Arbeitsspeicher - fuer Proben und den Betrieb ohne Datenbank. */
public final class SpeicherPferde implements Pferdeablage {

    private final Map<UUID, Pferdestand> pferde = new HashMap<>();

    @Override
    public synchronized Optional<Pferdestand> stand(UUID spieler) {
        return Optional.ofNullable(pferde.get(spieler));
    }

    @Override
    public synchronized boolean lege(Pferdestand neu) {
        return pferde.putIfAbsent(neu.spieler(), neu) == null;
    }

    @Override
    public synchronized boolean ersetze(Pferdestand alt, Pferdestand neu) {
        if (!alt.spieler().equals(neu.spieler())) {
            throw new IllegalArgumentException("Ersetzen nur fuer denselben Spieler");
        }
        Pferdestand da = pferde.get(alt.spieler());
        if (da == null || !da.geaendertAm().equals(alt.geaendertAm())) {
            return false;
        }
        pferde.put(neu.spieler(), neu);
        return true;
    }
}
