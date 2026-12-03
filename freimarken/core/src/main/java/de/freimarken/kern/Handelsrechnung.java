package de.freimarken.kern;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.function.BiPredicate;
import java.util.function.ToIntFunction;
import java.util.stream.Stream;

/**
 * Was nach einem Handel in welchem Rucksack liegt.
 *
 * <p>Ein Fehler hier verdoppelt Gegenstaende. Darum steht die Rechnung im Kern, wo eine Probe
 * sie durchlaeuft, und gesetzt wird genau das Gerechnete - eine zweite Auslieferung, die
 * anders rechnen koennte, gibt es nicht.
 *
 * <p>Muster und Menge sind getrennt: Das Muster ist EIN Stueck und wird nie veraendert.
 *
 * @param <W> die Ware
 */
public final class Handelsrechnung<W> {

    public record Stapel<W>(W muster, int menge) {
        public Stapel {
            if (menge < 1 || muster == null) {
                throw new IllegalArgumentException("Ein leerer Platz ist kein Stapel");
            }
        }
    }

    private final int plaetze;
    private final BiPredicate<W, W> gleich;
    private final ToIntFunction<W> hoechstens;

    /**
     * @param gleich     ob zwei Stueck auf EINEN Stapel gehoeren
     * @param hoechstens wie viele davon auf einen Platz passen
     */
    public Handelsrechnung(int plaetze, BiPredicate<W, W> gleich, ToIntFunction<W> hoechstens) {
        this.plaetze = plaetze;
        this.gleich = gleich;
        this.hoechstens = hoechstens;
    }

    /**
     * Der neue Inhalt: {@code alt} ohne {@code weg} und mit {@code dazu}.
     *
     * @return leer, wenn es nicht passt
     * @throws IllegalArgumentException wenn {@code weg} mehr nennt, als daliegt
     */
    public Optional<SortedMap<Integer, Stapel<W>>> neu(SortedMap<Integer, Stapel<W>> alt,
            Collection<Spielerhandel.Posten<W>> weg, Collection<Spielerhandel.Posten<W>> dazu) {
        SortedMap<Integer, Stapel<W>> neu = new TreeMap<>(alt);
        for (Spielerhandel.Posten<W> posten : weg) {
            nimm(neu, posten);
        }
        for (Spielerhandel.Posten<W> posten : dazu) {
            if (!lege(neu, posten)) {
                return Optional.empty();
            }
        }
        return Optional.of(neu);
    }

    /** Ob auf seinem Platz noch liegt, was der Posten zeigt. */
    public boolean liegtDa(SortedMap<Integer, Stapel<W>> inhalt,
                           Spielerhandel.Posten<W> posten) {
        Stapel<W> da = inhalt.get(posten.platz());
        return da != null && da.menge() >= posten.menge()
                && gleich.test(da.muster(), posten.ware());
    }

    private void nimm(SortedMap<Integer, Stapel<W>> inhalt, Spielerhandel.Posten<W> posten) {
        if (!liegtDa(inhalt, posten)) {
            throw new IllegalArgumentException("Auf Platz " + posten.platz()
                    + " liegt nicht, was angeboten ist");
        }
        Stapel<W> da = inhalt.remove(posten.platz());
        if (da.menge() > posten.menge()) {
            inhalt.put(posten.platz(), new Stapel<>(da.muster(), da.menge() - posten.menge()));
        }
    }

    /** Erst angefangene Stapel auffuellen, dann leere Plaetze. */
    private boolean lege(SortedMap<Integer, Stapel<W>> inhalt, Spielerhandel.Posten<W> posten) {
        int grenze = hoechstens.applyAsInt(posten.ware());
        int offen = posten.menge();
        for (Map.Entry<Integer, Stapel<W>> platz : inhalt.entrySet()) {
            Stapel<W> da = platz.getValue();
            int passt = Math.min(offen, grenze - da.menge());
            if (passt > 0 && gleich.test(da.muster(), posten.ware())) {
                platz.setValue(new Stapel<>(da.muster(), da.menge() + passt));
                offen -= passt;
            }
        }
        for (int platz = 0; platz < plaetze && offen > 0; platz++) {
            if (!inhalt.containsKey(platz)) {
                int hier = Math.min(offen, grenze);
                inhalt.put(platz, new Stapel<>(posten.ware(), hier));
                offen -= hier;
            }
        }
        return offen == 0;
    }

    /** Ob von JEDER Ware gleich viel da ist. */
    public boolean gleicheSumme(Collection<Stapel<W>> vorher, Collection<Stapel<W>> nachher) {
        return Stream.concat(vorher.stream(), nachher.stream()).allMatch(
                stapel -> summe(vorher, stapel.muster()) == summe(nachher, stapel.muster()));
    }

    private long summe(Collection<Stapel<W>> inhalt, W muster) {
        return inhalt.stream().filter(stapel -> gleich.test(stapel.muster(), muster))
                .mapToLong(Stapel::menge).sum();
    }
}
