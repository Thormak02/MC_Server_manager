package de.freimarken.paper;

import java.util.Set;

/** Die Saetze der Stiftertafel in der Spendenhalle [A23, A8]. */
enum StiftertafelSatz implements Satz {

    KOPF("stiftertafel.kopf", Art.SATZ),
    /** Niemand steht auf der Tafel. */
    LEER("stiftertafel.leer", Art.SATZ),
    /** Ein Stifter - {name} ist sein Spielername. */
    NAME("stiftertafel.name", Art.SATZ, "name"),
    /** Zugestimmt, aber ohne gelistete Stufe [A25] - {stufen}: die Stufen der Tafel. */
    OHNE_STUFE("stiftertafel.ohne-stufe", Art.SATZ, "stufen");

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    StiftertafelSatz(String pfad, Art art, String... platzhalter) {
        this.pfad = pfad;
        this.art = art;
        this.platzhalter = Set.of(platzhalter);
    }

    @Override
    public String pfad() {
        return pfad;
    }

    @Override
    public Art art() {
        return art;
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
