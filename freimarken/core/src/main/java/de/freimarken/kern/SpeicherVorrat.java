package de.freimarken.kern;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/** Der Vorrat im Arbeitsspeicher [A28] - fuer Proben und ohne Datenbank. */
public final class SpeicherVorrat implements Vorratsablage {

    private final Map<String, Integer> ladungen = new HashMap<>();
    /** Die Schalter, die AUS stehen [A33] - wer fehlt, hat an. */
    private final Set<String> aus = new HashSet<>();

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

    /** Pruefen und Legen unter EINEM Riegel (synchronized) [35j-2]. */
    @Override
    public synchronized OptionalInt fuegeHinzuHoechstens(UUID traeger, Vorratsart art, int mehr,
                                                         int hoechst, Instant jetzt) {
        Vorratsablage.pruefeMenge(mehr);
        Vorratsablage.pruefeDeckel(hoechst);
        Objects.requireNonNull(jetzt, "jetzt");
        String s = schluessel(traeger, art);
        if (Vorratsablage.ueberDeckel(ladungen.getOrDefault(s, 0), mehr, hoechst)) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(ladungen.merge(s, mehr, Math::addExact));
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

    @Override
    public synchronized boolean schalterAn(UUID traeger, Vorratsart art) {
        return !aus.contains(schluessel(traeger, art));
    }

    @Override
    public synchronized void schalte(UUID traeger, Vorratsart art, boolean an) {
        String s = schluessel(traeger, art);
        if (an) {
            aus.remove(s);
        } else {
            aus.add(s);
        }
    }

    private static String schluessel(UUID traeger, Vorratsart art) {
        return Objects.requireNonNull(traeger, "traeger") + " "
                + Objects.requireNonNull(art, "art").posten();
    }
}
