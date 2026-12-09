package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze der Gedenktafeln [09.12.2026, D2, D12] - die Seite "Stiften" im Menue des
 * Spendenverwalters, die Team-Seite "Antraege" und die Tafel am Ort. Der Text einer Tafel
 * kommt immer als Platzhalter {@code {zeile}} herein: erst wird die Vorlage gelesen, dann
 * der Text eingesetzt - eine spitze Klammer darin bleibt woertlich.
 */
enum GedenkSatz implements Satz {

    // --- Die Seite "Stiften" ----------------------------------------------------------
    KNOPF_NAME("gedenken.knopf.name", Art.SATZ),
    KNOPF_ERKLAERUNG("gedenken.knopf.erklaerung", Art.SATZ, "preis", "frei"),
    /** Die Weiche "kommt bald": ohne Tafel am Ort kein Stiften. */
    KNOPF_BALD("gedenken.knopf.bald", Art.SATZ),
    EINGABE_TITEL("gedenken.eingabe.titel", Art.SATZ),
    EINGABE_FELD("gedenken.eingabe.feld", Art.SATZ, "zeilen", "zeichen"),
    JA_SACHE_NAME("gedenken.ja.sache-name", Art.SATZ),
    JA_SACHE_ERKLAERUNG("gedenken.ja.sache-erklaerung", Art.SATZ, "text"),
    JA_NAME("gedenken.ja.name", Art.SATZ, "preis"),
    JA_ERKLAERUNG("gedenken.ja.erklaerung", Art.SATZ),

    // --- Die Antworten an den Stifter -------------------------------------------------
    BEANTRAGT("gedenken.antwort.beantragt", Art.SATZ, "preis"),
    UNGEWISS("gedenken.antwort.ungewiss", Art.SATZ),
    KEINE_PLAETZE("gedenken.antwort.keine-plaetze", Art.SATZ),
    STEUERSCHULD("gedenken.antwort.steuerschuld", Art.SATZ),
    UNGUELTIG("gedenken.antwort.ungueltig", Art.SATZ, "zeilen", "zeichen"),
    AUS("gedenken.antwort.aus", Art.SATZ),
    ZU_WENIG_GELD("gedenken.antwort.zu-wenig-geld", Art.SATZ, "preis"),
    ABGELEHNT_AN_STIFTER("gedenken.antwort.abgelehnt", Art.SATZ, "grund", "betrag"),
    /** Der Hinweis an den Stifter [D13] - live oder beim Beitritt, je Zustand ein Satz. */
    STIFTER_FREIGEGEBEN("gedenken.antwort.freigegeben", Art.SATZ, "text", "platz"),
    /** Ohne Grund: der Grund wird nicht gespeichert (nur live, siehe ABGELEHNT_AN_STIFTER). */
    STIFTER_ABGELEHNT("gedenken.antwort.abgelehnt-ohne-grund", Art.SATZ, "text"),
    STIFTER_ENTFERNT("gedenken.antwort.entfernt", Art.SATZ, "text"),

    // --- Die Team-Seite "Antraege" ----------------------------------------------------
    TEAM_NAME("gedenken.team.name", Art.SATZ),
    TEAM_ERKLAERUNG("gedenken.team.erklaerung", Art.SATZ, "offen", "stehen"),
    ANTRAG_NAME("gedenken.team.antrag-name", Art.SATZ, "nr", "name"),
    ANTRAG_ERKLAERUNG("gedenken.team.antrag-erklaerung", Art.SATZ, "text", "preis"),
    STEHT_NAME("gedenken.team.steht-name", Art.SATZ, "nr", "platz"),
    STEHT_ERKLAERUNG("gedenken.team.steht-erklaerung", Art.SATZ, "name", "text"),
    FREIGEBEN_NAME("gedenken.team.freigeben-name", Art.SATZ),
    FREIGEBEN_ERKLAERUNG("gedenken.team.freigeben-erklaerung", Art.SATZ),
    ABLEHNEN_NAME("gedenken.team.ablehnen-name", Art.SATZ),
    ABLEHNEN_ERKLAERUNG("gedenken.team.ablehnen-erklaerung", Art.SATZ),
    ENTFERNEN_NAME("gedenken.team.entfernen-name", Art.SATZ),
    ENTFERNEN_ERKLAERUNG("gedenken.team.entfernen-erklaerung", Art.SATZ),
    GRUND_TITEL("gedenken.team.grund-titel", Art.SATZ, "nr"),
    GRUND_FELD("gedenken.team.grund-feld", Art.SATZ),
    FREIGEGEBEN("gedenken.team.freigegeben", Art.SATZ, "nr", "platz"),
    ABGELEHNT("gedenken.team.abgelehnt", Art.SATZ, "nr", "betrag"),
    ENTFERNT("gedenken.team.entfernt", Art.SATZ, "nr", "betrag"),
    SCHON_ENTSCHIEDEN("gedenken.team.schon-entschieden", Art.SATZ, "nr"),
    TEAM_KEINE_PLAETZE("gedenken.team.keine-plaetze", Art.SATZ),
    TEAM_UNGEWISS("gedenken.team.ungewiss", Art.SATZ),

    // --- Die Tafel am Ort (je Satz genau eine Zeile) ----------------------------------
    TAFEL_ZEILE("gedenken.tafel.zeile", Art.SATZ, "zeile"),
    TAFEL_STIFTER("gedenken.tafel.stifter", Art.SATZ, "name", "monat", "jahr");

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    GedenkSatz(String pfad, Art art, String... platzhalter) {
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
