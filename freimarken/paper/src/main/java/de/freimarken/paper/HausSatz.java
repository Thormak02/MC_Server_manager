package de.freimarken.paper;

import java.util.Set;

/** Die Saetze von {@code /haus} - die Hausmiete in Altfurt [08.12.2026, B2]. */
enum HausSatz implements Satz {

    KONSOLE("haus.konsole", Art.SATZ),
    STOERUNG("haus.stoerung", Art.SATZ),
    UNGEWISS("haus.ungewiss", Art.SATZ),
    VERALTET("haus.veraltet", Art.SATZ),
    AUS("haus.aus", Art.SATZ),
    /** Das Haus ist aus dem Verzeichnis gefallen, waehrend der Spieler im Menue war [B27]. */
    HAUS_WEG("haus.weg", Art.SATZ, "haus"),
    TAG_MUSTER("haus.tag-muster", Art.MUSTER),

    // --- /haus liste ---------------------------------------------------------------------
    KOPF("haus.liste.kopf", Art.SATZ),
    KEINS("haus.liste.keins", Art.SATZ),
    EIGEN("haus.liste.eigen", Art.SATZ, "haus", "stufe", "miete", "tag"),
    EIGEN_GESPERRT("haus.liste.eigen-gesperrt", Art.SATZ, "haus", "schuld"),
    EIGEN_GEKUENDIGT("haus.liste.eigen-gekuendigt", Art.SATZ, "haus", "tag"),
    GAESTE("haus.liste.gaeste", Art.SATZ, "liste"),
    SCHULD("haus.liste.schuld", Art.SATZ, "schuld"),
    FREI_KOPF("haus.liste.frei-kopf", Art.SATZ),
    FREI("haus.liste.frei", Art.SATZ, "haus", "name", "stufe", "miete"),
    FREI_KEINS("haus.liste.frei-keins", Art.SATZ),

    // --- /haus mieten --------------------------------------------------------------------
    ANGEBOT("haus.mieten.angebot", Art.SATZ, "haus", "name", "stufe", "miete", "kaution",
            "betrag"),
    GEMIETET("haus.mieten.gemietet", Art.SATZ, "haus", "betrag", "tag"),
    UNBEKANNT("haus.mieten.unbekannt", Art.SATZ, "haus"),
    BELEGT("haus.mieten.belegt", Art.SATZ, "haus"),
    /** Der Rueckbau des Vormieters laeuft noch [B9]. */
    MIETEN_GERAEUMT("haus.mieten.geraeumt", Art.SATZ, "haus"),
    HOECHSTZAHL("haus.mieten.hoechstzahl", Art.SATZ, "anzahl"),
    GESPERRT_MIETEN("haus.mieten.gesperrt", Art.SATZ, "schuld"),
    ZU_WENIG("haus.mieten.zu-wenig", Art.SATZ, "betrag"),
    NEUES_ANGEBOT("haus.mieten.neues-angebot", Art.SATZ, "betrag"),

    // --- /haus zahlen --------------------------------------------------------------------
    ZAHLEN_NICHTS("haus.zahlen.nichts", Art.SATZ),
    ZAHLEN_BEZAHLT("haus.zahlen.bezahlt", Art.SATZ, "betrag"),
    ZAHLEN_REST("haus.zahlen.rest", Art.SATZ, "betrag", "rest"),
    ZAHLEN_LEER("haus.zahlen.leer", Art.SATZ, "rest"),

    // --- /haus kuendigen -----------------------------------------------------------------
    KUENDIGEN_FRAGE("haus.kuendigen.frage", Art.SATZ, "haus", "name", "tag", "kaution"),
    GEKUENDIGT("haus.kuendigen.erledigt", Art.SATZ, "haus", "tag"),
    KEIN_VERTRAG("haus.kuendigen.kein-vertrag", Art.SATZ, "haus"),
    SCHON_GEKUENDIGT("haus.kuendigen.schon", Art.SATZ, "haus"),
    KUENDIGEN_GESPERRT("haus.kuendigen.gesperrt", Art.SATZ, "haus", "schuld"),

    // --- /haus gast ----------------------------------------------------------------------
    KEIN_HAUS("haus.gast.kein-haus", Art.SATZ),
    MEHRERE("haus.gast.mehrere", Art.SATZ, "liste"),
    GAST_UNBEKANNT("haus.gast.unbekannt", Art.SATZ, "name"),
    GAST_DAZU("haus.gast.dazu", Art.SATZ, "haus", "name"),
    GAST_WEG("haus.gast.weg", Art.SATZ, "haus", "name"),
    GAST_SCHON("haus.gast.schon", Art.SATZ, "name"),
    GAST_KEINER("haus.gast.keiner", Art.SATZ, "name"),
    GAST_SELBST("haus.gast.selbst", Art.SATZ),
    GAST_DECKEL("haus.gast.deckel", Art.SATZ, "anzahl"),
    GAST_GESPERRT("haus.gast.gesperrt", Art.SATZ, "schuld"),

    // --- Team: /haus raeumen -------------------------------------------------------------
    GERAEUMT_TEAM("haus.raeumen.erledigt", Art.SATZ, "haus", "schuld"),
    RAEUMEN_FREI("haus.raeumen.frei", Art.SATZ, "haus"),

    // --- Meldungen an den Anwesenden (Wochenlauf, Raeumung) ------------------------------
    MELDUNG_GESPERRT("haus.meldung.gesperrt", Art.SATZ, "haus", "schuld"),
    MELDUNG_GERAEUMT("haus.meldung.geraeumt", Art.SATZ, "haus", "schuld"),
    MELDUNG_BEENDET("haus.meldung.beendet", Art.SATZ, "haus", "kaution"),
    MELDUNG_RAEUMUNG_TEAM("haus.meldung.raeumung-team", Art.SATZ, "haus", "grund"),
    // Beitrittshinweise [09.12.2026, B8]: {haus} ist der Anzeigename des Hauses.
    HINWEIS_SPERRE("haus.hinweis.sperre", Art.SATZ, "haus"),
    HINWEIS_RAEUMUNG("haus.hinweis.raeumung", Art.SATZ, "haus"),
    HINWEIS_ENDE("haus.hinweis.ende", Art.SATZ, "haus"),
    /** Rueckbau fertig beim Beitritt [B14] - ohne Ort: den nennt die Kaemmerer-Zeile. */
    HINWEIS_RUECKBAU("haus.hinweis.rueckbau", Art.SATZ, "haus"),
    /**
     * Das Namensschild zeigt nichts (Fueller, Umkehrzeichen ... von frueher) [B37] - bei
     * JEDEM Beitritt, solange es so gespeichert ist; aus dem Zustand gerechnet, kein Vermerk.
     */
    HINWEIS_SCHILD("haus.hinweis.schild", Art.SATZ, "haus"),

    // --- Hausschutz an Tuer und Truhe (Handbalken) [B3] ---------------------------------
    SCHUTZ_FREI("haus.schutz.frei", Art.SATZ, "haus"),
    SCHUTZ_FREMD("haus.schutz.fremd", Art.SATZ, "haus", "spieler"),
    SCHUTZ_GESPERRT("haus.schutz.gesperrt", Art.SATZ, "haus", "schuld"),
    /** Innenausbau [B9]: Ursprungsausstattung mit Inhalt oder Text bleibt stehen. */
    SCHUTZ_FEST("haus.schutz.fest", Art.SATZ, "haus"),
    SCHUTZ_SHULKER("haus.schutz.shulker", Art.SATZ),
    /** Innenausbau [B10]: im Haus nur Setzen und Abbauen - Eimer, Feuer, Rahmen ... nicht. */
    SCHUTZ_WEG("haus.schutz.weg", Art.SATZ),
    /** Der Rueckbau ist fertig [B9] - an den Mieter, wenn er da ist. */
    RUECKBAU_FERTIG("haus.rueckbau.fertig", Art.SATZ, "haus"),

    // --- Das Hausmenue (Hausverwalter, Tuerschild) [B5] ---------------------------------
    MENUE_INFO_NAME("haus.menue.info.name", Art.SATZ),
    MENUE_INFO_ERKLAERUNG("haus.menue.info.erklaerung", Art.SATZ),
    MENUE_HAUS_NAME("haus.menue.haus.name", Art.SATZ, "haus"),
    MENUE_FREI("haus.menue.frei", Art.SATZ, "stufe", "miete"),
    MENUE_BEWOHNT("haus.menue.bewohnt", Art.SATZ, "stufe", "spieler"),
    MENUE_GESPERRT("haus.menue.gesperrt", Art.SATZ, "schuld"),
    MENUE_EIGEN("haus.menue.eigen", Art.SATZ, "stufe", "miete", "tag"),
    MENUE_MIETEN_NAME("haus.menue.mieten.name", Art.SATZ),
    MENUE_MIETEN_ERKLAERUNG("haus.menue.mieten.erklaerung", Art.SATZ, "miete", "kaution"),
    MENUE_JA_MIETEN("haus.menue.ja-mieten", Art.SATZ, "preis", "haus"),
    MENUE_ZAHLEN_NAME("haus.menue.zahlen.name", Art.SATZ),
    MENUE_ZAHLEN_ERKLAERUNG("haus.menue.zahlen.erklaerung", Art.SATZ, "schuld"),
    MENUE_JA_ZAHLEN("haus.menue.ja-zahlen", Art.SATZ, "preis"),
    MENUE_KUENDIGEN_NAME("haus.menue.kuendigen.name", Art.SATZ),
    MENUE_KUENDIGEN_ERKLAERUNG("haus.menue.kuendigen.erklaerung", Art.SATZ),
    MENUE_JA_KUENDIGEN_NAME("haus.menue.ja-kuendigen-name", Art.SATZ),
    MENUE_JA_KUENDIGEN("haus.menue.ja-kuendigen", Art.SATZ, "haus"),
    MENUE_GAESTE_NAME("haus.menue.gaeste.name", Art.SATZ),
    MENUE_GAESTE_ERKLAERUNG("haus.menue.gaeste.erklaerung", Art.SATZ),
    MENUE_GAST_NAME("haus.menue.gast.name", Art.SATZ, "name"),
    MENUE_GAST_ERKLAERUNG("haus.menue.gast.erklaerung", Art.SATZ),
    MENUE_EINLADEN_NAME("haus.menue.einladen.name", Art.SATZ),
    MENUE_EINLADEN_ERKLAERUNG("haus.menue.einladen.erklaerung", Art.SATZ),
    MENUE_EINLADEN_FENSTER("haus.menue.einladen.fenster", Art.SATZ),
    MENUE_FERN("haus.menue.fern", Art.SATZ),

    // --- Das Weltschild am Haus [B6] ----------------------------------------------------
    SCHILD_FREI("haus.schild.frei", Art.SATZ),
    SCHILD_BEWOHNT("haus.schild.bewohnt", Art.SATZ, "haus", "spieler"),

    // --- Das Namensschild (Knopf, Eingabefenster, Antwort) [B7] -------------------------
    MENUE_SCHILD_NAME("haus.menue.namensschild.name", Art.SATZ),
    MENUE_SCHILD_ERKLAERUNG("haus.menue.namensschild.erklaerung", Art.SATZ),
    /** Statt der Erklaerung, wenn das gespeicherte Schild nichts zeigt [B37]. */
    MENUE_SCHILD_NEU("haus.menue.namensschild.neu", Art.SATZ),
    SCHILD_EINGABE_TITEL("haus.namensschild.titel", Art.SATZ, "haus"),
    SCHILD_EINGABE_FELD("haus.namensschild.feld", Art.SATZ, "laenge"),
    SCHILD_GESETZT("haus.namensschild.gesetzt", Art.SATZ, "haus", "text"),
    SCHILD_UNBRAUCHBAR("haus.namensschild.unbrauchbar", Art.SATZ, "laenge"),
    /** Die Antwort aus dem Fenster kam nach Auszug oder neuem Vertrag [B22] - ohne Befehl. */
    SCHILD_VERALTET("haus.namensschild.veraltet", Art.SATZ, "haus"),

    // --- Gast einladen: das Eingabefenster am Hausmenue [B19] ---------------------------
    GAST_EINGABE_TITEL("haus.gast.titel", Art.SATZ, "haus"),
    GAST_EINGABE_FELD("haus.gast.feld", Art.SATZ, "laenge"),
    /** Die Antwort aus dem Fenster kam nach Auszug oder neuem Vertrag [B20] - ohne Befehl. */
    GAST_VERALTET("haus.gast.veraltet", Art.SATZ, "haus"),
    /** Die Antwort aus dem Fenster: ob eingetragen, ist ungewiss [B23] - ohne Befehl. */
    GAST_UNGEWISS("haus.gast.ungewiss", Art.SATZ),

    // --- Der Heimweg: /haus heim und der Knopf [Heim] [B7] ------------------------------
    MENUE_HEIM_NAME("haus.menue.heim.name", Art.SATZ),
    MENUE_HEIM_ERKLAERUNG("haus.menue.heim.erklaerung", Art.SATZ),
    HEIM_KEIN_HAUS("haus.heim.kein-haus", Art.SATZ),
    HEIM_MEHRERE("haus.heim.mehrere", Art.SATZ, "liste"),
    HEIM_GESPERRT("haus.heim.gesperrt", Art.SATZ, "haus"),
    HEIM_KEIN_PUNKT("haus.heim.kein-punkt", Art.SATZ, "haus");

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    HausSatz(String pfad, Art art, String... platzhalter) {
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
