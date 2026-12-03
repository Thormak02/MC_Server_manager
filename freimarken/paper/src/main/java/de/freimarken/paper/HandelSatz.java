package de.freimarken.paper;

import java.util.Set;

/** Die Saetze des direkten Handels (Plan 7.3) - im Chat und im Fenster. */
enum HandelSatz implements Satz {

    GEBRAUCH("spielerhandel.gebrauch"),
    GESCHLOSSEN("spielerhandel.geschlossen"),

    /** {@code name} ist das getippte Wort. Ein Satz fuer "weg" und "unsichtbar". */
    NICHT_DA("spielerhandel.nicht-da", "name"),
    MIT_DIR("spielerhandel.mit-dir"),
    ZU_WEIT("spielerhandel.zu-weit", "name"),
    BESCHAEFTIGT("spielerhandel.beschaeftigt", "name"),
    HAENDE_VOLL("spielerhandel.haende-voll", "name"),
    UNSICHTBAR("spielerhandel.unsichtbar", "name"),
    STEHT_NOCH("spielerhandel.steht-noch", "name"),
    GEFRAGT("spielerhandel.gefragt", "name", "sekunden"),
    MOECHTE_HANDELN("spielerhandel.moechte-handeln", "name"),

    VOLLZOGEN("spielerhandel.vollzogen"),
    ABGEBROCHEN("spielerhandel.abgebrochen"),
    AUSEINANDER("spielerhandel.auseinander"),
    ABGESCHALTET("spielerhandel.abgeschaltet"),
    GESTOERT("spielerhandel.gestoert"),
    UNGEWISS("spielerhandel.ungewiss"),

    // Nach diesen drei geht der Handel weiter.
    WARE_FEHLT("spielerhandel.ware-fehlt", "name"),
    KEIN_PLATZ("spielerhandel.kein-platz", "name"),
    ZU_WENIG_MARK("spielerhandel.zu-wenig-mark", "name"),

    TITEL("spielerhandel.fenster.titel", "name"),
    TRENNER("spielerhandel.fenster.trenner", "name"),
    ANBIETEN("spielerhandel.fenster.anbieten"),
    ZURUECKNEHMEN("spielerhandel.fenster.zuruecknehmen"),
    TASTE("spielerhandel.fenster.taste", "betrag"),
    TASTE_HINWEIS("spielerhandel.fenster.taste-hinweis"),
    TASTE_GESTOERT("spielerhandel.fenster.taste-gestoert"),
    MEIN_GELD("spielerhandel.fenster.mein-geld", "betrag", "netto"),
    SEIN_GELD("spielerhandel.fenster.sein-geld", "name", "betrag", "netto"),
    LEER("spielerhandel.fenster.leer"),
    WARTEN("spielerhandel.fenster.warten"),
    BESTAETIGEN("spielerhandel.fenster.bestaetigen"),
    BESTAETIGEN_NICHTS("spielerhandel.fenster.bestaetigen-nichts"),
    BESTAETIGT("spielerhandel.fenster.bestaetigt"),
    SUMME("spielerhandel.fenster.summe", "netto", "betrag"),
    ER_WARTET("spielerhandel.fenster.er-wartet", "name"),
    ER_BESTAETIGT("spielerhandel.fenster.er-bestaetigt", "name"),
    ABBRECHEN("spielerhandel.fenster.abbrechen");

    private final String pfad;
    private final Set<String> platzhalter;

    HandelSatz(String pfad, String... platzhalter) {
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
