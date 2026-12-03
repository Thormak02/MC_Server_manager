package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Die Chronik im Arbeitsspeicher - fuer Proben und einen Server ohne Datenbank. */
public final class SpeicherChronik implements Chronikablage {

    private final List<Chronikzeile> zeilen = new ArrayList<>();

    @Override
    public synchronized boolean merke(Chronikzeile neue) {
        if (zeilen.stream().anyMatch(gleiche(neue.art(), neue.bezug()))) {
            return false;
        }
        zeilen.add(new Chronikzeile(zeilen.size() + 1L, neue.art(), neue.bezug(), neue.am(),
                neue.name(), neue.welt(), neue.spieler(), neue.wert(), neue.verborgen()));
        return true;
    }

    @Override
    public synchronized List<Chronikzeile> alle() {
        return List.copyOf(zeilen);
    }

    @Override
    public synchronized boolean verbirg(Chronikart art, String bezug) {
        Predicate<Chronikzeile> gemeint = gleiche(art, bezug);
        for (int stelle = 0; stelle < zeilen.size(); stelle++) {
            Chronikzeile alt = zeilen.get(stelle);
            if (gemeint.test(alt)) {
                zeilen.set(stelle, new Chronikzeile(alt.nummer(), alt.art(), alt.bezug(),
                        alt.am(), "", alt.welt(), null, alt.wert(), true));
                return true;
            }
        }
        return false;
    }

    private static Predicate<Chronikzeile> gleiche(Chronikart art, String bezug) {
        return zeile -> zeile.art() == art && zeile.bezug().equals(bezug);
    }
}
