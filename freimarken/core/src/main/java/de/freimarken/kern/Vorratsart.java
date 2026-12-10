package de.freimarken.kern;

import java.util.Optional;

/**
 * Die Verbrauchsware eines Spielers [10.12.2026, A28, A7 Stufe 1] - was er als Vorrat
 * (Ladungen) kauft und einzeln verbraucht. Die Liste steht im Programm, weil jede Art ihre
 * eigene Wirkung hat; Preise und Mengen kommen spaeter aus der config (Stufe 2).
 */
public enum Vorratsart {
    /** Eine Kiste Feuerwerk - eine Ladung ist ein Abschuss. */
    FEUERWERKSKISTE("feuerwerkskiste"),
    /** Ein Ausruf - eine Ladung ist eine Zeile an alle. */
    AUSRUF("ausruf"),
    /** Konfetti - eine Ladung ist ein Wurf. */
    KONFETTI("konfetti");

    private final String posten;

    Vorratsart(String posten) {
        this.posten = posten;
    }

    /** Der Name in der Spalte {@code kosmetik_vorrat.posten} - nie umbenennen. */
    public String posten() {
        return posten;
    }

    /** Die Art zu einem gespeicherten Posten - leer, wenn es keine solche gibt. */
    public static Optional<Vorratsart> von(String posten) {
        for (Vorratsart a : values()) {
            if (a.posten.equals(posten)) {
                return Optional.of(a);
            }
        }
        return Optional.empty();
    }
}
