package de.freimarken.kern;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Welche Rennstrecken es gibt - die Liste aus der {@code config.yml}.
 *
 * <p>Dieselbe Bauart wie {@link Fundverzeichnis}: Die Reihenfolge der Datei bleibt, der
 * ERSTE Eintrag zu einem Namen gewinnt, und beklagt wird beim Lesen und nicht hier.
 *
 * <p><b>Nur beim Start gelesen.</b> Eine Strecke ist ein Ort; verschoebe ein Neuladen ein
 * Tor, galten die Bestzeiten von gestern fuer einen anderen Kurs.
 */
public final class Rennverzeichnis {

    /** So viele Strecken darf es hoechstens geben - eine Schranke gegen eine kaputte Datei. */
    public static final int HOECHSTENS = 20;

    private final Map<String, Rennstrecke> strecken;

    private Rennverzeichnis(Map<String, Rennstrecke> strecken) {
        this.strecken = strecken;
    }

    /** Baut das Verzeichnis - der ERSTE Eintrag zu einem Namen gewinnt. */
    public static Rennverzeichnis ausStrecken(List<Rennstrecke> strecken) {
        if (strecken == null) {
            throw new IllegalArgumentException("Nichts ist kein Verzeichnis, sondern eine"
                    + " leere Liste");
        }
        if (strecken.size() > HOECHSTENS) {
            throw new IllegalArgumentException("Es gibt hoechstens " + HOECHSTENS
                    + " Strecken, nicht " + strecken.size() + ".");
        }
        Map<String, Rennstrecke> karte = new LinkedHashMap<>();
        for (Rennstrecke strecke : strecken) {
            if (strecke == null) {
                throw new IllegalArgumentException("Eine Strecke in der Liste ist null");
            }
            karte.putIfAbsent(strecke.schluessel(), strecke);
        }
        return new Rennverzeichnis(Collections.unmodifiableMap(karte));
    }

    /** Das leere Verzeichnis - der ausgelieferte Zustand. */
    public static Rennverzeichnis ohneStrecken() {
        return ausStrecken(List.of());
    }

    public int anzahl() {
        return strecken.size();
    }

    /** Ob es gar keine Strecke gibt - der ausgelieferte Zustand. */
    public boolean leer() {
        return strecken.isEmpty();
    }

    /** Die Strecken in der Reihenfolge der Datei. */
    public List<Rennstrecke> alle() {
        return List.copyOf(strecken.values());
    }

    /** Die Strecke mit diesem Namen - oder {@code null}. */
    public Rennstrecke mitNamen(String name) {
        if (name == null) {
            return null;
        }
        return strecken.get(name.trim().toLowerCase(Locale.ROOT));
    }

    /** Die Strecke, in deren Startbereich dieser Block liegt - oder {@code null}. */
    public Rennstrecke startAm(int x, int y, int z) {
        for (Rennstrecke strecke : strecken.values()) {
            if (strecke.imStart(x, y, z)) {
                return strecke;
            }
        }
        return null;
    }

    /**
     * Die Strecke, deren Startbereich ein Schritt von {@code von} nach {@code zu} BETRITT -
     * oder {@code null}. Nur das Betreten zaehlt: Wer auf dem Anleger hin und her geht, liest
     * den Hinweis einmal.
     */
    public Rennstrecke startBetreten(int vonX, int vonY, int vonZ, int zuX, int zuY,
                                     int zuZ) {
        for (Rennstrecke strecke : strecken.values()) {
            if (strecke.imStart(zuX, zuY, zuZ) && !strecke.imStart(vonX, vonY, vonZ)) {
                return strecke;
            }
        }
        return null;
    }
}
