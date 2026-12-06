package de.freimarken.paper;

import de.freimarken.kern.Quader;
import de.freimarken.kern.Rundgangsweg;
import de.freimarken.kern.Wegbaum;
import de.freimarken.kern.Wegziel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Was die Proben von {@code /weg} teilen [06.12.2026]: zwei Ziele an einer geraden
 * Strasse nach Osten (z=0, y=-60) und ihre Sprache.
 *
 * <p>Die Kornmark liegt am Ostende (Kasten x 20 bis 22), gelb, mit Punkten x=0,2,...,20.
 * Der Markt liegt am Westende (Kasten x -3 bis -1), ohne eigene Farbe, mit denselben
 * Punkten in Gegenrichtung.
 */
final class WegProbe {

    private WegProbe() {
    }

    static Map<String, Wegziel> ziele() {
        List<Rundgangsweg.Punkt> punkte = new ArrayList<>();
        List<Integer> nachOsten = new ArrayList<>();
        List<Integer> nachWesten = new ArrayList<>();
        for (int x = 0; x <= 20; x += 2) {
            int i = x / 2;
            punkte.add(new Rundgangsweg.Punkt(x, -60, 0));
            nachOsten.add(i == 10 ? -1 : i + 1);
            nachWesten.add(i == 0 ? -1 : i - 1);
        }
        Map<String, Wegziel> ziele = new LinkedHashMap<>();
        ziele.put("kornmark", new Wegziel("kornmark", "Kornmark", Wegziel.Art.PORTAL,
                Optional.of("#ffd84a"), new Quader(20, -61, -1, 22, -58, 1),
                new Wegbaum(punkte, nachOsten)));
        ziele.put("markt", new Wegziel("markt", "Markt", Wegziel.Art.ORT, Optional.empty(),
                new Quader(-3, -61, -1, -1, -58, 1), new Wegbaum(punkte, nachWesten)));
        return ziele;
    }

    static Sprache sprache() {
        return Rundgangsprobe.sprache();
    }
}
