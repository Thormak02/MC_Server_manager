package de.freimarken.kern;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Das Rueckbau-Journal im Arbeitsspeicher [09.12.2026, B8] - fuer Tests und fuer einen
 * Server ohne Datenbank. Vergisst beim Neustart alles (dann bleibt der Mieterbau beim
 * Auszug stehen; darum schaltet B9 den Innenausbau erst mit Datenbank frei).
 *
 * <p>{@code synchronized} auf jeder Methode wie {@link SpeicherAbholfach}; keine statische
 * Karte - zwei Ablagen teilen nichts.
 */
public final class SpeicherRueckbau implements Rueckbauablage {

    /** Die Reihenfolge des Vertrags: von unten nach oben, dann x, dann z. */
    static final Comparator<Haus.Punkt> REIHENFOLGE = Comparator
            .comparingInt(Haus.Punkt::y)
            .thenComparingInt(Haus.Punkt::x)
            .thenComparingInt(Haus.Punkt::z);

    private final Map<String, Map<Haus.Punkt, Rueckbaueintrag>> jeHaus = new HashMap<>();

    @Override
    public synchronized boolean merke(Rueckbaueintrag eintrag) {
        if (eintrag == null) {
            throw new IllegalArgumentException("Ohne Eintrag gibt es nichts zu merken");
        }
        Map<Haus.Punkt, Rueckbaueintrag> orte =
                jeHaus.computeIfAbsent(eintrag.haus(), h -> new HashMap<>());
        // putIfAbsent und kein put: Der ERSTE Ursprung bleibt - das ist das Versprechen.
        return orte.putIfAbsent(eintrag.ort(), eintrag) == null;
    }

    @Override
    public synchronized List<Rueckbaueintrag> vonHaus(String haus) {
        Rueckbaueintrag.pruefeHaus(haus);
        Map<Haus.Punkt, Rueckbaueintrag> orte = jeHaus.get(haus);
        if (orte == null) {
            return List.of();
        }
        List<Rueckbaueintrag> liste = new ArrayList<>(orte.values());
        liste.sort(Comparator.comparing(Rueckbaueintrag::ort, REIHENFOLGE));
        return List.copyOf(liste);
    }

    @Override
    public synchronized List<Rueckbaueintrag> alle() {
        List<Rueckbaueintrag> liste = new ArrayList<>();
        for (Map<Haus.Punkt, Rueckbaueintrag> orte : jeHaus.values()) {
            liste.addAll(orte.values());
        }
        liste.sort(Comparator.comparing(Rueckbaueintrag::haus)
                .thenComparing(Rueckbaueintrag::ort, REIHENFOLGE));
        return List.copyOf(liste);
    }

    @Override
    public synchronized boolean vergiss(String haus, Haus.Punkt ort) {
        Rueckbaueintrag.pruefeHaus(haus);
        if (ort == null) {
            throw new IllegalArgumentException("Ohne Ort gibt es nichts zu vergessen");
        }
        Map<Haus.Punkt, Rueckbaueintrag> orte = jeHaus.get(haus);
        if (orte == null || orte.remove(ort) == null) {
            return false;
        }
        if (orte.isEmpty()) {
            jeHaus.remove(haus);
        }
        return true;
    }
}
