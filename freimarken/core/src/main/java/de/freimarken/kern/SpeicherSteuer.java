package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Die Grundsteuer im Arbeitsspeicher - fuer Proben und den Betrieb ohne Datenbank. */
public final class SpeicherSteuer implements Steuerablage {

    private final Map<UUID, Long> schulden = new HashMap<>();
    private final Set<String> wochen = new HashSet<>();
    private LocalDate erste;

    @Override
    public synchronized long schuld(UUID konto) {
        return schulden.getOrDefault(konto, 0L);
    }

    @Override
    public synchronized void setzeSchuld(UUID konto, long betrag, Instant jetzt) {
        if (konto == null || betrag < 0L) {
            throw new IllegalArgumentException("Konto ist Pflicht, die Schuld nie negativ");
        }
        if (betrag == 0L) {
            schulden.remove(konto);
        } else {
            schulden.put(konto, betrag);
        }
    }

    @Override
    public synchronized boolean merkeWoche(LocalDate woche, UUID konto, long betrag,
                                           Instant jetzt) {
        Steuerablage.pruefe(woche, konto);
        if (!wochen.add(woche + "/" + konto)) {
            return false;
        }
        if (LAUF.equals(konto) && (erste == null || woche.isBefore(erste))) {
            erste = woche;
        }
        return true;
    }

    @Override
    public synchronized boolean wocheErhoben(LocalDate woche, UUID konto) {
        Steuerablage.pruefe(woche, konto);
        return wochen.contains(woche + "/" + konto);
    }

    @Override
    public synchronized Optional<LocalDate> ersteLaufwoche() {
        return Optional.ofNullable(erste);
    }

    @Override
    public synchronized int raeumeWochen(LocalDate vor) {
        if (vor == null) {
            throw new IllegalArgumentException("Ohne Woche wird nichts geraeumt");
        }
        String lauf = "/" + LAUF;
        int vorher = wochen.size();
        wochen.removeIf(z -> !z.endsWith(lauf)
                && LocalDate.parse(z.substring(0, z.indexOf('/'))).isBefore(vor));
        return vorher - wochen.size();
    }
}
