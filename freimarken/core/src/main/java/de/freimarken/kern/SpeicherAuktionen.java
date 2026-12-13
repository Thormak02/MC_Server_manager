package de.freimarken.kern;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/** Auktionen im Speicher [12.12.2026, H44] - fuer Proben und den Betrieb ohne Datenbank. */
public final class SpeicherAuktionen implements Auktionsablage {

    private static final Comparator<Auktion> REIHE = Comparator.comparing(Auktion::ende)
            .thenComparing(a -> a.kennung().toString());

    private final Map<UUID, Auktion> zeilen = new HashMap<>();

    @Override
    public synchronized boolean lege(Auktion auktion) {
        if (auktion == null) {
            throw new IllegalArgumentException("Nichts ist keine Auktion");
        }
        return zeilen.putIfAbsent(auktion.kennung(), auktion) == null;
    }

    @Override
    public synchronized Optional<Auktion> lies(UUID kennung) {
        return Optional.ofNullable(kennung == null ? null : zeilen.get(kennung));
    }

    @Override
    public synchronized List<Auktion> alle() {
        return wo(a -> true);
    }

    @Override
    public synchronized List<Auktion> vonEinsteller(UUID einsteller) {
        return wo(a -> a.einsteller().equals(einsteller));
    }

    @Override
    public synchronized List<Auktion> mitGebotVon(UUID bieter) {
        return wo(a -> bieter != null && bieter.equals(a.bieter()));
    }

    @Override
    public synchronized List<Auktion> faellig(Instant jetzt, int hoechstens) {
        List<Auktion> alle = wo(a -> a.vorbei(jetzt));
        return alle.subList(0, Math.min(Math.max(0, hoechstens), alle.size()));
    }

    @Override
    public synchronized boolean setzeGebot(UUID kennung, UUID alterBieter, long altesGebot,
                                           UUID neuerBieter, long neuesGebot) {
        Auktionsablage.pruefe(kennung, alterBieter, altesGebot);
        Auktionsablage.pruefe(kennung, neuerBieter, neuesGebot);
        Auktion a = zeilen.get(kennung);
        if (a == null || !Objects.equals(a.bieter(), alterBieter) || a.gebot() != altesGebot) {
            return false;
        }
        zeilen.put(kennung, a.mitGebot(neuerBieter, neuesGebot));
        return true;
    }

    @Override
    public synchronized boolean entferne(UUID kennung, UUID bieter, long gebot) {
        Auktionsablage.pruefe(kennung, bieter, gebot);
        Auktion a = zeilen.get(kennung);
        if (a == null || !Objects.equals(a.bieter(), bieter) || a.gebot() != gebot) {
            return false;
        }
        zeilen.remove(kennung);
        return true;
    }

    private List<Auktion> wo(Predicate<Auktion> bedingung) {
        List<Auktion> treffer = new ArrayList<>();
        for (Auktion a : zeilen.values()) {
            if (bedingung.test(a)) {
                treffer.add(a);
            }
        }
        treffer.sort(REIHE);
        return treffer;
    }
}
