package de.freimarken.kern;

/** Wie weit ein Fehlerbericht ist [27.12.2026]. Gesetzt wird der Stand nur im Manager. */
public enum Fehlerstand {
    OFFEN,
    IN_ARBEIT,
    BEHOBEN,
    KEIN_FEHLER;

    /** Fertig bearbeitet - zaehlt nicht mehr gegen die Hoechstzahl offener Berichte. */
    public boolean fertig() {
        return this == BEHOBEN || this == KEIN_FEHLER;
    }
}
