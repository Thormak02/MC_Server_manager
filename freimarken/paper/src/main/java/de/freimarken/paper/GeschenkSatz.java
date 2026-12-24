package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze an den Empfaenger eines Shop-Kaufs [24.12.2026] - Abschnitt {@code geschenk} der
 * Sprachdatei. Gewaehlt werden sie in {@link Geschenkbote#zeilen}.
 *
 * <p><b>Was, Name und Gruss sind WERTE</b> und werden als Blatt eingesetzt, nie als Satz
 * gelesen: Sie stammen von einem Kaeufer, und ein Tag darin steht woertlich da.
 */
enum GeschenkSatz implements Satz {

    KAUF("geschenk.kauf", "was"),
    VON("geschenk.von", "von", "was"),
    /** Der Name eines Gastes ist UNGEPRUEFT - der Satz muss es sagen. */
    GAST("geschenk.gast", "von", "was"),
    ANONYM("geschenk.anonym", "was"),
    GRUSS("geschenk.gruss", "gruss");

    private final String pfad;
    private final Set<String> platzhalter;

    GeschenkSatz(String pfad, String... platzhalter) {
        this.pfad = pfad;
        this.platzhalter = Set.of(platzhalter);
    }

    @Override
    public String pfad() {
        return pfad;
    }

    @Override
    public Art art() {
        return Art.SATZ;
    }

    @Override
    public Set<String> platzhalter() {
        return platzhalter;
    }

    @Override
    public boolean darfLeerSein() {
        return false;
    }
}
