package de.freimarken.kern;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Die Wappenablage im Arbeitsspeicher - fuer Proben und den Betrieb ohne Datenbank. */
public final class SpeicherWappen implements Wappenablage {

    private final Map<UUID, Eintrag> eintraege = new HashMap<>();

    @Override
    public synchronized Optional<Eintrag> lies(UUID traeger) {
        return Optional.ofNullable(eintraege.get(traeger));
    }

    @Override
    public synchronized Optional<UUID> traegerVon(String fingerabdruck) {
        for (Eintrag eintrag : eintraege.values()) {
            if (eintrag.wappen().fingerabdruck().equals(fingerabdruck)) {
                return Optional.of(eintrag.traeger());
            }
        }
        return Optional.empty();
    }

    @Override
    public synchronized Lage lege(UUID traeger, String art, Wappen wappen,
                                  Optional<Eintrag> vorher, Instant jetzt) {
        Eintrag jetztDa = eintraege.get(traeger);
        if (vorher.isEmpty() ? jetztDa != null
                : jetztDa == null || jetztDa.version() != vorher.get().version()) {
            return Lage.VERALTET;
        }
        // Der UNIQUE-Riegel: dasselbe Bild bei einem ANDEREN Traeger.
        Optional<UUID> belegt = traegerVon(wappen.fingerabdruck());
        if (belegt.isPresent() && !belegt.get().equals(traeger)) {
            return Lage.BELEGT;
        }
        Instant seit = vorher.map(Eintrag::eingetragen).orElse(jetzt);
        long version = vorher.map(e -> e.version() + 1).orElse(0L);
        eintraege.put(traeger, new Eintrag(traeger, art, wappen, seit, jetzt, version));
        return Lage.GELEGT;
    }

    @Override
    public synchronized boolean nimmZurueck(UUID traeger, Optional<Eintrag> vorher) {
        Eintrag jetztDa = eintraege.get(traeger);
        if (jetztDa == null) {
            return false;
        }
        if (vorher.isEmpty()) {
            eintraege.remove(traeger);
        } else {
            Eintrag alt = vorher.get();
            eintraege.put(traeger, new Eintrag(traeger, alt.art(), alt.wappen(),
                    alt.eingetragen(), alt.geaendert(), jetztDa.version() + 1));
        }
        return true;
    }
}
