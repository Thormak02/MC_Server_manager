package de.freimarken.kern;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Welche Miethaeuser es gibt [08.12.2026, D1] - {@code hausmiete.haeuser}, NUR BEIM START
 * gelesen (ein Ort, kein Wert; Muster {@link Ladenverzeichnis}).
 *
 * <p>Verworfen und beklagt wird ein Haus mit unbekannter Stufe; ueberlappen zwei Haeuser
 * oder ein Haus und eine Ladeneinheit, werden BEIDE Haeuser verworfen (wer welchen Block
 * bekommt, waere sonst ein Zufall der Reihenfolge).
 */
public final class Hausverzeichnis {

    private final Map<String, Haus> haeuser;

    private Hausverzeichnis(Map<String, Haus> haeuser) {
        this.haeuser = haeuser;
    }

    /** Das Ergebnis des Pruefens: das Verzeichnis und die Klagen. */
    public record Ergebnis(Hausverzeichnis verzeichnis, List<String> klagen) {
    }

    /** Das leere Verzeichnis - solange kein Haus eingetragen ist. */
    public static Hausverzeichnis ohneHaeuser() {
        return new Hausverzeichnis(Map.of());
    }

    /**
     * Prueft die gelesenen Haeuser gegen die Stufen und die Ladeneinheiten.
     *
     * @param gelesen  die Haeuser in der Reihenfolge der Datei
     * @param stufen   die bekannten Stufennamen
     * @param einheiten die Ladeneinheiten - ein Haus darf keine schneiden
     */
    public static Ergebnis pruefe(List<Haus> gelesen, Collection<String> stufen,
                                  Collection<Ladeneinheit> einheiten) {
        List<String> klagen = new ArrayList<>();
        Map<String, Haus> karte = new LinkedHashMap<>();
        for (Haus h : gelesen) {
            if (!stufen.contains(h.stufe())) {
                klagen.add("hausmiete.haeuser." + h.schluessel() + ": die Stufe " + h.stufe()
                        + " steht nicht unter hausmiete.stufen - das Haus ist verworfen.");
                continue;
            }
            if (karte.putIfAbsent(h.schluessel(), h) != null) {
                klagen.add("hausmiete.haeuser." + h.schluessel() + " steht doppelt - der"
                        + " erste gilt.");
            }
        }
        Set<String> verworfen = new LinkedHashSet<>();
        List<Haus> alle = new ArrayList<>(karte.values());
        for (int i = 0; i < alle.size(); i++) {
            Haus a = alle.get(i);
            for (Ladeneinheit e : einheiten) {
                if (a.schneidet(e.bereich())) {
                    verworfen.add(a.schluessel());
                    klagen.add("hausmiete.haeuser." + a.schluessel() + " ueberlappt die"
                            + " Ladeneinheit " + e.name() + " - das Haus ist verworfen.");
                }
            }
            for (int j = i + 1; j < alle.size(); j++) {
                Haus b = alle.get(j);
                if (a.schneidet(b)) {
                    verworfen.add(a.schluessel());
                    verworfen.add(b.schluessel());
                    klagen.add("hausmiete.haeuser." + a.schluessel() + " und "
                            + b.schluessel() + " ueberlappen sich - beide sind verworfen.");
                }
            }
        }
        for (String s : verworfen) {
            karte.remove(s);
        }
        return new Ergebnis(new Hausverzeichnis(Collections.unmodifiableMap(karte)),
                List.copyOf(klagen));
    }

    /** Das Haus zum Schluessel - null, wenn es keines gibt. */
    public Haus mitSchluessel(String schluessel) {
        return schluessel == null ? null : haeuser.get(schluessel);
    }

    /** Alle Haeuser in der Reihenfolge der Datei. */
    public List<Haus> alle() {
        return List.copyOf(haeuser.values());
    }

    public int anzahl() {
        return haeuser.size();
    }
}
