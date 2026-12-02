package de.freimarken.paper;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Function;

/**
 * Die Weltnamen einer Einstellung als Weltschluessel - einmal je Neuladen umgerechnet und
 * nicht bei jedem Schritt (Plan 15 Zeile 18a, K6).
 *
 * <p><b>Die Naht zwischen Datei und Laufzeit</b>: Die {@code config.yml} schreibt
 * {@code altfurt}, die Welt traegt {@code freimarken:altfurt}. Ein Vergleich der beiden ist
 * immer ungleich, und eine Laufspur erschiene dann in keiner Welt - ohne eine Zeile Klage.
 * Umgerechnet wird darum mit der EINEN Umwandlung des Plugins, die hereingegeben wird.
 *
 * <p><b>Gemerkt wird an der Menge selbst</b>, nicht an ihrem Inhalt: Ein Neuladen baut neue
 * Werte und damit eine neue Menge, und erst dann wird neu gerechnet. Ein Schritt kostet so
 * einen Vergleich zweier Verweise.
 */
final class Weltabbild {

    private final Function<String, String> weltschluessel;
    private Set<String> gerechnetAus;
    private Set<String> schluessel = Set.of();

    /** @param weltschluessel aus einem Weltnamen der Datei sein Schluessel */
    Weltabbild(Function<String, String> weltschluessel) {
        if (weltschluessel == null) {
            throw new IllegalArgumentException("Ohne Umwandlung vom Namen zum Schluessel"
                    + " traefe keine Welt");
        }
        this.weltschluessel = weltschluessel;
    }

    /** Die Schluessel zu diesen Namen - neu gerechnet nur fuer eine neue Menge. */
    Set<String> schluessel(Set<String> namen) {
        if (namen != gerechnetAus) {
            Set<String> neu = new LinkedHashSet<>();
            for (String name : namen) {
                neu.add(weltschluessel.apply(name));
            }
            schluessel = Set.copyOf(neu);
            gerechnetAus = namen;
        }
        return schluessel;
    }
}
