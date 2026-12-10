package de.freimarken.kern;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Der Vorrat im Arbeitsspeicher [A28] - fuer Proben und ohne Datenbank. */
public final class SpeicherVorrat implements Vorratsablage {

    private final Map<String, Integer> ladungen = new HashMap<>();

    @Override
    public synchronized int gib(UUID traeger, Vorratsart art) {
        return ladungen.getOrDefault(schluessel(traeger, art), 0);
    }

    @Override
    public synchronized int fuegeHinzu(UUID traeger, Vorratsart art, int mehr,
                                       Instant jetzt) {
        Vorratsablage.pruefeMenge(mehr);
        Objects.requireNonNull(jetzt, "jetzt");
        return ladungen.merge(schluessel(traeger, art), mehr, Math::addExact);
    }

    @Override
    public synchronized boolean verbrauche(UUID traeger, Vorratsart art, Instant jetzt) {
        Objects.requireNonNull(jetzt, "jetzt");
        String s = schluessel(traeger, art);
        int alt = ladungen.getOrDefault(s, 0);
        // Wie "AND ladungen > 0" in MariaVorrat: ohne Ladung nichts genommen, nie unter 0.
        if (alt <= 0) {
            return false;
        }
        ladungen.put(s, alt - 1);
        return true;
    }

    private static String schluessel(UUID traeger, Vorratsart art) {
        return Objects.requireNonNull(traeger, "traeger") + " "
                + Objects.requireNonNull(art, "art").posten();
    }
}
