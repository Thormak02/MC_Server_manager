package de.freimarken.paper;

import java.util.Set;

/** Die Saetze des Farmschutzes beim Dorf [13.12.2026, R49 Bahn D]. */
enum DorfschutzSatz implements Satz {

    /** Keine Zucht. */
    ZUCHT("dorfschutz.zucht", Art.SATZ),
    /** Keine Rabatte. */
    RABATT("dorfschutz.rabatt", Art.SATZ),
    /** Kein Nachschub. */
    NACHSCHUB("dorfschutz.nachschub", Art.SATZ),
    /** Kein Neuwuerfeln. */
    NEUWURF("dorfschutz.neuwurf", Art.SATZ),
    /** Kein Handel. */
    HANDEL("dorfschutz.handel", Art.SATZ),
    /** Keine Heilung. */
    HEILEN("dorfschutz.heilen", Art.SATZ),
    /** Keine Erfahrung aus dem Handel. */
    HANDELS_XP("dorfschutz.handels-xp", Art.SATZ),
    /** Der Wanderhaendler handelt nicht. */
    WANDERHAENDLER("dorfschutz.wanderhaendler", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    DorfschutzSatz(String pfad, Art art, String... platzhalter) {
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
