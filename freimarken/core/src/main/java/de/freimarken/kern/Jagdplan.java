package de.freimarken.kern;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * Der Vorrat der Schnitzeljagd - alle Stationen aus der {@code config.yml} [06.12.2026].
 *
 * <p>Dieselbe Bauart wie {@link Fundverzeichnis}: Die Reihenfolge der Datei bleibt, der ERSTE
 * Eintrag zu einem Namen gewinnt, beklagt wird beim Lesen. Bei JEDEM Rechtsklick fragt die
 * Wache {@link #klickAm} - ein Griff in eine Tabelle.
 *
 * <p><b>Nur beim Start gelesen.</b> Eine Station ist ein Ort.
 */
public final class Jagdplan {

    /** So viele Stationen darf der Vorrat hoechstens haben - eine Schranke, keine Regel. */
    public static final int HOECHSTENS = 100;

    private record Block(int x, int y, int z) {
    }

    private final Map<String, Jagdstation> stationen;
    private final Map<Block, Jagdstation> klicks;

    private Jagdplan(Map<String, Jagdstation> stationen) {
        this.stationen = stationen;
        Map<Block, Jagdstation> nachBlock = new HashMap<>();
        for (Jagdstation station : stationen.values()) {
            nachBlock.putIfAbsent(new Block(station.x(), station.y(), station.z()), station);
        }
        this.klicks = Map.copyOf(nachBlock);
    }

    /** Baut den Plan - der ERSTE Eintrag zu einem Namen gewinnt. */
    public static Jagdplan ausStationen(List<Jagdstation> stationen) {
        if (stationen == null) {
            throw new IllegalArgumentException("Nichts ist kein Plan, sondern eine leere"
                    + " Liste");
        }
        if (stationen.size() > HOECHSTENS) {
            throw new IllegalArgumentException("Es gibt hoechstens " + HOECHSTENS
                    + " Stationen, nicht " + stationen.size() + ".");
        }
        Map<String, Jagdstation> karte = new LinkedHashMap<>();
        for (Jagdstation station : stationen) {
            if (station == null) {
                throw new IllegalArgumentException("Eine Station in der Liste ist null");
            }
            karte.putIfAbsent(station.schluessel(), station);
        }
        return new Jagdplan(Collections.unmodifiableMap(karte));
    }

    /** Ein Plan ohne Stationen - ab Werk. */
    public static Jagdplan ohneStationen() {
        return ausStationen(List.of());
    }

    public boolean leer() {
        return stationen.isEmpty();
    }

    public int anzahl() {
        return stationen.size();
    }

    /** Alle Stationen in der Reihenfolge der Datei. */
    public List<Jagdstation> alle() {
        return List.copyOf(stationen.values());
    }

    /** Die Station dieses Namens - oder {@code null}. */
    public Jagdstation mitNamen(String name) {
        return name == null ? null : stationen.get(name.trim().toLowerCase(Locale.ROOT));
    }

    /** Die Station auf diesem Block - oder {@code null}. */
    public Jagdstation klickAm(int x, int y, int z) {
        return klicks.get(new Block(x, y, z));
    }

    /**
     * Zieht die Stationen einer Woche - ZUFAELLIG, nicht aus der Wochenzahl ableitbar.
     *
     * <p>Zuerst so viele aus dem Umland, wie {@code umlandMindestens} sagt (oder so viele es
     * gibt), dann der Rest aus allen uebrigen, dann wird die Reihenfolge gemischt. Reicht der
     * Vorrat nicht, sind es weniger - nie eine doppelt.
     */
    public static List<Jagdstation> ziehe(List<Jagdstation> vorrat, int anzahl,
                                          int umlandMindestens, Random zufall) {
        if (vorrat == null || zufall == null) {
            throw new IllegalArgumentException("Ziehen braucht Vorrat und Zufall");
        }
        List<Jagdstation> umland = new ArrayList<>();
        List<Jagdstation> rest = new ArrayList<>();
        for (Jagdstation station : vorrat) {
            (station.bereich() == Fundstelle.Bereich.UMLAND ? umland : rest).add(station);
        }
        Collections.shuffle(umland, zufall);
        int ziel = Math.min(Math.max(anzahl, 0), vorrat.size());
        int ausUmland = Math.min(Math.min(umlandMindestens, ziel), umland.size());
        List<Jagdstation> gezogen = new ArrayList<>(umland.subList(0, ausUmland));
        rest.addAll(umland.subList(ausUmland, umland.size()));
        Collections.shuffle(rest, zufall);
        gezogen.addAll(rest.subList(0, ziel - ausUmland));
        Collections.shuffle(gezogen, zufall);
        return List.copyOf(gezogen);
    }
}
