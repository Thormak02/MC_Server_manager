package de.freimarken.kern;

import java.util.Optional;

/**
 * Die Spezialwerkzeuge [08.12.2026, E3, J5a] - eine geschlossene Liste, denn was ein Werkzeug
 * TUT, ist Programm (J6). Preise, Haltbarkeit und Reparatur stehen in der Datei
 * ({@link Werkzeugwerte}); ein unbekannter Schluessel dort ist eine Klage.
 */
public enum Werkzeugart {
    WUENSCHELRUTE("wuenschelrute"),
    VERMESSERSTAB("vermesserstab"),
    LATERNE("laterne"),
    SAMMELBEUTEL("sammelbeutel");

    private final String schluessel;

    Werkzeugart(String schluessel) {
        this.schluessel = schluessel;
    }

    /** Der Name in config.yml, im Befehl und in der Marke. */
    public String schluessel() {
        return schluessel;
    }

    /** Die Art zu einem Namen - leer, wenn es keine ist. */
    public static Optional<Werkzeugart> von(String name) {
        for (Werkzeugart a : values()) {
            if (a.schluessel.equals(name)) {
                return Optional.of(a);
            }
        }
        return Optional.empty();
    }
}
