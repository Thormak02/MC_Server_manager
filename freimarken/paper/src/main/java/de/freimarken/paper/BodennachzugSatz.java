package de.freimarken.paper;

import java.util.Set;

/** Die Team-Saetze von {@code /freimarken boden} [F37, in die Sprachdatei F40]. */
enum BodennachzugSatz implements Satz {

    /** Ohne Marktstadt ist der Zweig nicht eingehaengt. */
    NICHT_BEREIT("boden-nachzug.nicht-bereit", Art.SATZ),
    /** Die Benutzung - fuer jede unvollstaendige Form. */
    HILFE("boden-nachzug.hilfe", Art.SATZ),
    /** Nachgezogen - {x}/{z} die Parzelle, {spalten} und {bloecke} gezaehlt. */
    NACHGEZOGEN("boden-nachzug.nachgezogen", Art.SATZ, "x", "z", "spalten", "bloecke"),
    /** Vorschau ohne Abweichung - {x}/{z} die Parzelle. */
    PASST("boden-nachzug.passt", Art.SATZ, "x", "z"),
    /** Vorschau mit Abweichung - vier Zeilen. */
    VORSCHAU("boden-nachzug.vorschau", Art.SATZ, "x", "z", "spalten", "von-x", "bis-x",
            "von-z", "bis-z", "verschwindet", "verfuellt"),
    /** Der Lauf ist abgebrochen - {x}/{z} die Parzelle. */
    ABGEBROCHEN("boden-nachzug.abgebrochen", Art.SATZ, "x", "z");

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    BodennachzugSatz(String pfad, Art art, String... platzhalter) {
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
