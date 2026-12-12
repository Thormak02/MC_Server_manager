package de.freimarken.kern;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Der Unterschied zwischen zwei Behaelterinhalten - die Rechnung hinter der Wache,
 * ohne Server pruefbar [12.12.2026, G42].
 *
 * <p>Ein Inhalt ist hier eine Zaehlung je Gestalt (Schluessel = Gestalt des
 * Exemplars, Wert = Stueckzahl). Heraus kommt je Gestalt die Aenderung, Nullen fallen
 * weg. Die Reihenfolge folgt "vorher", dann neue Gestalten - damit das Buch stabil
 * liest.
 */
public final class Truhenzaehlung {

    private Truhenzaehlung() {
    }

    /** Je Gestalt nachher minus vorher, ohne Nullen. */
    public static Map<String, Integer> unterschied(Map<String, Integer> vorher,
                                                   Map<String, Integer> nachher) {
        if (vorher == null || nachher == null) {
            throw new IllegalArgumentException("Beide Inhalte sind Pflicht - ein leerer"
                    + " Behaelter ist eine leere Zaehlung");
        }
        Map<String, Integer> aenderung = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> eintrag : vorher.entrySet()) {
            int jetzt = nachher.getOrDefault(eintrag.getKey(), 0);
            int differenz = jetzt - eintrag.getValue();
            if (differenz != 0) {
                aenderung.put(eintrag.getKey(), differenz);
            }
        }
        for (Map.Entry<String, Integer> eintrag : nachher.entrySet()) {
            if (!vorher.containsKey(eintrag.getKey()) && eintrag.getValue() != 0) {
                aenderung.put(eintrag.getKey(), eintrag.getValue());
            }
        }
        return aenderung;
    }
}
