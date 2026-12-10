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
    /** [D17] Nennt WAS abgelehnt wurde ({text}); den Betrag nur live, beim Beitritt nicht. */
    ABGELEHNT_AN_STIFTER("gedenken.antwort.abgelehnt", Art.SATZ, "text", "grund", "betrag"),
    ABGELEHNT_BEITRITT("gedenken.antwort.abgelehnt-beitritt", Art.SATZ, "text", "grund"),
    /** Der Hinweis an den Stifter [D13] - live oder beim Beitritt, je Zustand ein Satz. */
    STIFTER_FREIGEGEBEN("gedenken.antwort.freigegeben", Art.SATZ, "text", "platz"),
    STIFTER_ENTFERNT("gedenken.antwort.entfernt", Art.SATZ, "text", "grund"),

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
    /** [D17] Entfernen fragt den Grund im selben Dialog wie das Ablehnen. */
    GRUND_TITEL_ENTFERNEN("gedenken.team.grund-titel-entfernen", Art.SATZ, "nr"),
    GRUND_FELD("gedenken.team.grund-feld", Art.SATZ),
    FREIGEGEBEN("gedenken.team.freigegeben", Art.SATZ, "nr", "platz"),
    ABGELEHNT("gedenken.team.abgelehnt", Art.SATZ, "nr", "betrag"),
    ENTFERNT("gedenken.team.entfernt", Art.SATZ, "nr", "betrag"),
    SCHON_ENTSCHIEDEN("gedenken.team.schon-entschieden", Art.SATZ, "nr"),
    TEAM_KEINE_PLAETZE("gedenken.team.keine-plaetze", Art.SATZ),
    TEAM_UNGEWISS("gedenken.team.ungewiss", Art.SATZ),

    // --- Die Tafel am Ort (je Satz genau eine Zeile) ----------------------------------
    TAFEL_ZEILE("gedenken.tafel.zeile", Art.SATZ, "zeile"),
    TAFEL_STIFTER("gedenken.tafel.stifter", Art.SATZ, "name", "monat", "jahr"),

    // --- Die Statue [D15] ------------------------------------------------------------
    KNOPF_STATUE_NAME("gedenken.statue.knopf-name", Art.SATZ),
    KNOPF_STATUE_ERKLAERUNG("gedenken.statue.knopf-erklaerung", Art.SATZ, "preis", "frei"),
    KNOPF_STATUE_BALD("gedenken.statue.knopf-bald", Art.SATZ),
    VORLAGE_NAME("gedenken.statue.vorlage-name", Art.SATZ, "figur"),
    VORLAGE_ERKLAERUNG("gedenken.statue.vorlage-erklaerung", Art.SATZ, "preis"),
    VORLAGE_UNBEKANNT("gedenken.statue.unbekannt", Art.SATZ),
    /** Nicht baubar [D16, Pruefer 15]: je Hindernis ein Satz - Knopf UND Tat. */
    NICHT_BAUBAR_WELT("gedenken.statue.nicht-baubar-welt", Art.SATZ),
    NICHT_BAUBAR_VORLAGE("gedenken.statue.nicht-baubar-vorlage", Art.SATZ),
    NICHT_BAUBAR_SOCKEL("gedenken.statue.nicht-baubar-sockel", Art.SATZ),
    /** Die Saetze der Statue [D17]: {text} ist die Figur - ueber die Weiche Eintrag.art. */
    STATUE_JA_NAME("gedenken.statue.ja-name", Art.SATZ, "text"),
    STATUE_STEHT_NAME("gedenken.statue.steht-name", Art.SATZ, "nr", "text", "platz"),
    STATUE_FREIGEGEBEN("gedenken.statue.freigegeben", Art.SATZ, "text", "platz"),
    STATUE_ABGELEHNT("gedenken.statue.abgelehnt", Art.SATZ, "text", "grund", "betrag"),
    STATUE_ABGELEHNT_BEITRITT("gedenken.statue.abgelehnt-beitritt", Art.SATZ, "text", "grund"),
    STATUE_ENTFERNT("gedenken.statue.entfernt", Art.SATZ, "text", "grund"),
    STATUE_TEAM_ENTFERNT("gedenken.statue.team-entfernt", Art.SATZ, "nr", "text", "betrag"),

    // --- [neu setzen] [D18]: das Team setzt eine stehende Statue neu ---------------------
    NEU_NAME("gedenken.statue.neu-name", Art.SATZ),
    NEU_ERKLAERUNG("gedenken.statue.neu-erklaerung", Art.SATZ),
    NEU_JA_NAME("gedenken.statue.neu-ja-name", Art.SATZ, "nr", "text"),
    NEU_GESETZT("gedenken.statue.neu-gesetzt", Art.SATZ, "nr", "text", "platz"),
    NEU_GESCHEITERT("gedenken.statue.neu-gescheitert", Art.SATZ, "nr", "grund"),
    NEU_STEHT_NICHT("gedenken.statue.neu-steht-nicht", Art.SATZ, "nr"),
    NEU_NICHT_WELT("gedenken.statue.neu-nicht-welt", Art.SATZ, "nr"),
    NEU_NICHT_VORLAGE("gedenken.statue.neu-nicht-vorlage", Art.SATZ, "nr"),
    NEU_NICHT_SOCKEL("gedenken.statue.neu-nicht-sockel", Art.SATZ, "nr"),

    // --- [D19, Pruefer 18] ----------------------------------------------------------------
    /** Ablehnen/Entfernen grau ohne Dialogeingabe - der Grund, ohne Befehlsverweis. */
    TEAM_OHNE_EINGABE("gedenken.team.ohne-eingabe", Art.SATZ),
    /** Freigegeben, nicht gesetzt: Spieler oder Begleiter im Kasten, kein sicherer Stand. */
    STATUE_FREIGEGEBEN_KEIN_STAND("gedenken.statue.freigegeben-kein-stand", Art.SATZ, "nr",
            "platz"),
    /** [neu setzen] nicht gesetzt: Spieler oder Begleiter im Kasten, kein sicherer Stand. */
    NEU_KEIN_STAND("gedenken.statue.neu-kein-stand", Art.SATZ, "nr"),

    // --- [D20] --------------------------------------------------------------------------
    /** Freigegeben, der Bau misslang aus anderem Grund als dem Stand - mit Grund. */
    STATUE_FREIGEGEBEN_NICHT_GESETZT("gedenken.statue.freigegeben-nicht-gesetzt", Art.SATZ,
            "nr", "platz", "grund"),

    // --- [D21] --------------------------------------------------------------------------
    /** An den Besitzer (online): sein Begleiter ging heim, weil am Sockel gesetzt wird. */
    STATUE_BEGLEITER_HEIM("gedenken.statue.begleiter-heim", Art.SATZ, "platz"),
    /** Tafel freigegeben, aber nicht gezeichnet - der Stifter hoert es erst danach. */
    TAFEL_FREIGEGEBEN_NICHT_GEZEICHNET("gedenken.tafel.freigegeben-nicht-gezeichnet", Art.SATZ,
            "nr", "platz"),

    // --- [D23] --------------------------------------------------------------------------
    /** Tafel entfernt (erstattet), aber nicht neu gezeichnet - sie haengt noch am Platz. */
    TAFEL_ENTFERNT_NICHT_GEZEICHNET("gedenken.tafel.entfernt-nicht-gezeichnet", Art.SATZ,
            "nr", "platz", "betrag"),

    // --- [D26] [raeumen]: Reste auf einem Sockel ohne stehende Statue ------------------------
    RAEUMEN_NAME("gedenken.statue.raeumen-name", Art.SATZ, "platz"),
    RAEUMEN_ERKLAERUNG("gedenken.statue.raeumen-erklaerung", Art.SATZ),
    RAEUMEN_GERAEUMT("gedenken.statue.raeumen-geraeumt", Art.SATZ, "platz"),
    RAEUMEN_NICHTS("gedenken.statue.raeumen-nichts", Art.SATZ, "platz"),
    RAEUMEN_WELT("gedenken.statue.raeumen-welt", Art.SATZ, "platz"),
    RAEUMEN_WURF("gedenken.statue.raeumen-wurf", Art.SATZ, "platz"),
    RAEUMEN_UNLESBAR("gedenken.statue.raeumen-unlesbar", Art.SATZ, "platz");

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
