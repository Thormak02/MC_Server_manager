package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze des Auftragsbretts [09.12.2026, E8, A9]: das Menue am Kontorschreiber, die
 * Eingabefenster beim Einstellen und je Bescheid des Auftragsbuchs eine Antwort (Weiche:
 * {@link Auftragmenue#satz(de.freimarken.kern.Auftragsbuch.Bescheid)}). Die Steuerschuld
 * sagt der vorhandene {@link MarkSatz#STEUERSCHULD_KAUF}. Alle Betraege in Mark.
 */
enum AuftragSatz implements Satz {

    // Die Liste.
    LEER_NAME("auftrag.menue.leer.name", Art.SATZ),
    LEER_ERKLAERUNG("auftrag.menue.leer.erklaerung", Art.SATZ),
    AUFTRAG_NAME("auftrag.menue.auftrag.name", Art.SATZ, "menge", "ware"),
    AUFTRAG_ERKLAERUNG("auftrag.menue.auftrag.erklaerung", Art.SATZ, "geliefert", "menge",
            "belohnung", "tage"),
    EIGENER_NAME("auftrag.menue.eigener.name", Art.SATZ, "menge", "ware"),
    EIGENER_ERKLAERUNG("auftrag.menue.eigener.erklaerung", Art.SATZ, "geliefert", "menge",
            "rest", "tage"),
    WEITER_NAME("auftrag.menue.weiter.name", Art.SATZ),
    WEITER_ERKLAERUNG("auftrag.menue.weiter.erklaerung", Art.SATZ),
    EINSTELLEN_NAME("auftrag.menue.einstellen.name", Art.SATZ),
    EINSTELLEN_ERKLAERUNG("auftrag.menue.einstellen.erklaerung", Art.SATZ),
    // Statt des Einstellen-Knopfs bei auftraege.an: false [A10]; Erklaerung ist AUS.
    GESCHLOSSEN_NAME("auftrag.menue.geschlossen.name", Art.SATZ),
    // Ein fremder Auftrag.
    LIEFERN_NAME("auftrag.menue.liefern.name", Art.SATZ, "offen"),
    LIEFERN_ERKLAERUNG("auftrag.menue.liefern.erklaerung", Art.SATZ, "belohnung"),
    TEXT_ERKLAERUNG("auftrag.menue.text.erklaerung", Art.SATZ, "text"),
    // Die Ja-Seiten.
    BESTAETIGUNG_NAME("auftrag.menue.bestaetigung.name", Art.SATZ, "menge", "ware"),
    BESTAETIGUNG_ERKLAERUNG("auftrag.menue.bestaetigung.erklaerung", Art.SATZ, "belohnung",
            "gebuehr", "tage"),
    TEXT_NAME("auftrag.menue.text.name", Art.SATZ),
    JA_ERKLAERUNG("auftrag.menue.ja.erklaerung", Art.SATZ),
    ZURUECKZIEHEN_NAME("auftrag.menue.zurueckziehen.name", Art.SATZ, "menge", "ware"),
    ZURUECKZIEHEN_ERKLAERUNG("auftrag.menue.zurueckziehen.erklaerung", Art.SATZ, "rest"),

    // Die Eingabefenster.
    EINGABE_TITEL("auftrag.eingabe.titel", Art.SATZ),
    EINGABE_WARE("auftrag.eingabe.ware", Art.SATZ),
    EINGABE_MENGE("auftrag.eingabe.menge", Art.SATZ, "ware"),
    EINGABE_BELOHNUNG("auftrag.eingabe.belohnung", Art.SATZ, "mindestens"),
    EINGABE_TEXT("auftrag.eingabe.text", Art.SATZ, "laenge"),

    // Die Antworten im Chat.
    EINGESTELLT("auftrag.eingestellt", Art.SATZ, "nr", "preis"),
    GELIEFERT("auftrag.geliefert", Art.SATZ, "menge", "belohnung"),
    AN_GEBER_GELIEFERT("auftrag.an-geber.geliefert", Art.SATZ, "menge", "nr"),
    AN_GEBER_ABGELAUFEN("auftrag.an-geber.abgelaufen", Art.SATZ, "nr", "betrag"),
    // Beim Beitritt fuer den abwesenden Geber [A10]; ab Auftragmenue.SAMMEL_AB die Sammelzeile.
    BEITRITT_GELIEFERT("auftrag.an-geber.beitritt-geliefert", Art.SATZ, "nr", "geliefert",
            "menge"),
    BEITRITT_ABGELAUFEN("auftrag.an-geber.beitritt-abgelaufen", Art.SATZ, "nr", "geliefert",
            "menge"),
    BEITRITT_SAMMEL("auftrag.an-geber.beitritt-sammel", Art.SATZ, "anzahl"),
    ZURUECKGEZOGEN("auftrag.zurueckgezogen", Art.SATZ, "betrag"),
    WARE_IM_FACH("auftrag.ware-im-fach", Art.SATZ),
    UNGEWISS("auftrag.ungewiss", Art.SATZ),
    AUS("auftrag.absage.aus", Art.SATZ),
    UNGUELTIG("auftrag.absage.ungueltig", Art.SATZ),
    ZU_KLEIN("auftrag.absage.zu-klein", Art.SATZ, "mindestens"),
    HOECHSTZAHL("auftrag.absage.hoechstzahl", Art.SATZ, "zahl"),
    ZU_WENIG_GELD("auftrag.absage.zu-wenig-geld", Art.SATZ, "preis"),
    UNBEKANNT("auftrag.absage.unbekannt", Art.SATZ),
    NICHT_OFFEN("auftrag.absage.nicht-offen", Art.SATZ),
    EIGENER("auftrag.absage.eigener", Art.SATZ),
    NICHT_DEINER("auftrag.absage.nicht-deiner", Art.SATZ),
    ABGELAUFEN("auftrag.absage.abgelaufen", Art.SATZ),
    KEINE_WARE("auftrag.absage.keine-ware", Art.SATZ),
    WARE_GESPERRT("auftrag.absage.ware-gesperrt", Art.SATZ),
    MATERIAL_UNBEKANNT("auftrag.absage.material-unbekannt", Art.SATZ),
    KEIN_ENTWURF("auftrag.absage.kein-entwurf", Art.SATZ),
    NEUER_PREIS("auftrag.absage.neuer-preis", Art.SATZ, "preis"),
    FERN("auftrag.absage.fern", Art.SATZ),

    // Das Team-Werkzeug /auftrag [A13]: Streit um Dienstauftraege.
    SCHLICHTEN_KEIN_RECHT("auftrag.schlichten.kein-recht", Art.SATZ),
    SCHLICHTEN_NUTZUNG("auftrag.schlichten.nutzung", Art.SATZ),
    SCHLICHTEN_LEER("auftrag.schlichten.leer", Art.SATZ),
    SCHLICHTEN_FALL("auftrag.schlichten.fall", Art.SATZ, "nr", "geber", "nehmer", "betrag",
            "grund"),
    SCHLICHTEN_ENTSCHIEDEN("auftrag.schlichten.entschieden", Art.SATZ, "nr", "nehmer", "geber"),
    SCHLICHTEN_KEIN_STREIT("auftrag.schlichten.kein-streit", Art.SATZ),
    SCHLICHTEN_UNGUELTIG("auftrag.schlichten.ungueltig", Art.SATZ),
    SCHLICHTEN_GESTOERT("auftrag.schlichten.gestoert", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    AuftragSatz(String pfad, Art art, String... platzhalter) {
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
