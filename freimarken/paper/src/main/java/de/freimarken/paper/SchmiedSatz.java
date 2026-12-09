package de.freimarken.paper;

import java.util.Set;

/**
 * Was ein Spieler beim Schmied in Altfurt liest - die Chatkarte an der Theke,
 * {@code /schmied} und die Preistafel [07.12.2026, C2].
 *
 * <p>{@code {art}} ist der Gegenstandsname ohne Namensraum ({@code diamond_pickaxe}).
 */
enum SchmiedSatz implements Satz {

    // --- Die Chatkarte an der Theke -------------------------------------------------
    /** Kopf der Karte: der Gegenstand und was ihm fehlt. */
    KARTE_KOPF("schmied.karte-kopf", Art.SATZ, "art", "schaden", "hoechst"),
    /** Ein Knopf - der Klick steht im Code und bestaetigt das eben genannte Angebot. */
    KNOPF_REPARIEREN("schmied.knopf-reparieren", Art.SATZ, "preis"),
    KNOPF_ZAEHLER("schmied.knopf-zaehler", Art.SATZ, "preis", "zaehler"),

    // --- /schmied -------------------------------------------------------------------
    /** Die Preisliste - ohne Gegenstand in der Hand und bei /schmied allein. */
    PREISE("schmied.preise", Art.SATZ, "jepunkt", "mindest", "zaehler", "radius"),
    /** Eine Zeile je Aufschlag unter der Preisliste. */
    AUFSCHLAG("schmied.aufschlag", Art.SATZ, "muster", "prozent"),
    ANGEBOT_REPARATUR("schmied.angebot-reparatur", Art.SATZ, "art", "schaden", "preis"),
    ANGEBOT_ZAEHLER("schmied.angebot-zaehler", Art.SATZ, "art", "zaehler", "preis"),
    REPARIERT("schmied.repariert", Art.SATZ, "art", "preis"),
    ZAEHLER_ZURUECK("schmied.zaehler-zurueck", Art.SATZ, "art", "preis"),
    ZU_WENIG("schmied.zu-wenig", Art.SATZ, "preis"),
    /** Hand oder Preis haben sich seit dem Angebot geaendert - das neue folgt. */
    NEUES_ANGEBOT("schmied.neues-angebot", Art.SATZ),
    KEIN_GEGENSTAND("schmied.kein-gegenstand", Art.SATZ),
    OHNE_HALTBARKEIT("schmied.ohne-haltbarkeit", Art.SATZ, "art"),
    UNZERBRECHLICH("schmied.unzerbrechlich", Art.SATZ, "art"),
    UNBESCHAEDIGT("schmied.unbeschaedigt", Art.SATZ, "art"),
    OHNE_ZAEHLER("schmied.ohne-zaehler", Art.SATZ, "art"),
    LEIHGABE("schmied.leihgabe", Art.SATZ),
    /** Der Haken fuer Teil 4: markierte Spezialwerkzeuge hat ihr eigener Weg. */
    SPEZIALWERKZEUG("schmied.spezialwerkzeug", Art.SATZ),
    ZU_WEIT("schmied.zu-weit", Art.SATZ, "radius"),
    KEIN_SCHMIED("schmied.kein-schmied", Art.SATZ),
    AUS("schmied.aus", Art.SATZ),
    KEINE_KONSOLE("schmied.keine-konsole", Art.SATZ),
    GESTOERT("schmied.gestoert", Art.SATZ),
    /** Das Abbuchen ist ungewiss - nachsehen, nicht wiederholen. */
    UNGEWISS("schmied.ungewiss", Art.SATZ),
    /** Nach einer ungewissen Zahlung wartet der Spieler, bevor der Schmied wieder annimmt. */
    WARTE("schmied.warte", Art.SATZ, "sekunden"),

    // --- Gravur [07.12.2026, E5] -------------------------------------------------------
    KNOPF_GRAVIEREN("schmied.knopf-gravieren", Art.SATZ),
    KNOPF_GRAVUR_ENTFERNEN("schmied.knopf-gravur-entfernen", Art.SATZ, "preis"),
    GRAVUR_HILFE("schmied.gravur.hilfe", Art.SATZ, "liste", "preis", "entfernen", "laenge"),
    GRAVUR_ANGEBOT("schmied.gravur.angebot", Art.SATZ, "art", "farbe", "text", "preis"),
    GRAVUR_ANGEBOT_ENTFERNEN("schmied.gravur.angebot-entfernen", Art.SATZ, "art", "preis"),
    GRAVIERT("schmied.gravur.fertig", Art.SATZ, "art", "preis"),
    GRAVUR_ENTFERNT("schmied.gravur.entfernt", Art.SATZ, "art", "preis"),
    GRAVUR_NICHT_GRAVIERBAR("schmied.gravur.nicht-gravierbar", Art.SATZ, "art"),
    GRAVUR_FREMD("schmied.gravur.fremde-beschreibung", Art.SATZ, "art"),
    GRAVUR_UNGRAVIERT("schmied.gravur.ungraviert", Art.SATZ, "art"),
    GRAVUR_FARBE("schmied.gravur.unbekannte-farbe", Art.SATZ, "farbe", "liste"),
    GRAVUR_ZU_LANG("schmied.gravur.zu-lang", Art.SATZ, "laenge"),
    GRAVUR_ZEICHEN("schmied.gravur.zeichen", Art.SATZ),
    /** Die Zeile in der Beschreibung des gravierten Stuecks - kein Chat. */
    GRAVUR_ZEILE("schmied.gravur.zeile", Art.SATZ, "spieler"),

    // --- Verzierungen [07.12.2026, E4] -----------------------------------------------------
    KNOPF_VERZIEREN("schmied.knopf-verzieren", Art.SATZ),
    KNOPF_ENTFERNEN("schmied.knopf-entfernen", Art.SATZ, "preis"),
    ZU_WENIG_GOLDMARK("schmied.zu-wenig-goldmark", Art.SATZ, "preis"),
    MUSTER_KOPF("schmied.muster.kopf", Art.SATZ),
    MUSTER_FREI("schmied.muster.frei", Art.SATZ, "muster"),
    MUSTER_MARK("schmied.muster.mark", Art.SATZ, "muster", "preis"),
    MUSTER_GOLDMARK("schmied.muster.goldmark", Art.SATZ, "muster", "preis"),
    MUSTER_MITGLIED("schmied.muster.mitglied", Art.SATZ, "muster"),
    MATERIALIEN("schmied.muster.materialien", Art.SATZ, "liste", "anwenden", "entfernen"),
    FREI_ANGEBOT_MARK("schmied.freischalten.angebot-mark", Art.SATZ, "muster", "preis"),
    FREI_ANGEBOT_GOLDMARK("schmied.freischalten.angebot-goldmark", Art.SATZ, "muster",
            "preis"),
    FREIGESCHALTET("schmied.freischalten.fertig", Art.SATZ, "muster"),
    SCHON_FREI("schmied.freischalten.schon-frei", Art.SATZ, "muster"),
    MITGLIEDSMUSTER("schmied.freischalten.mitgliedsmuster", Art.SATZ, "muster"),
    FREI_OHNE_NAME("schmied.freischalten.ohne-name", Art.SATZ),
    UNBEKANNTES_MUSTER("schmied.verzieren.unbekanntes-muster", Art.SATZ, "muster"),
    UNBEKANNTES_MATERIAL("schmied.verzieren.unbekanntes-material", Art.SATZ, "material"),
    NUR_MITGLIED("schmied.verzieren.nur-mitglied", Art.SATZ, "muster"),
    NICHT_FREI("schmied.verzieren.nicht-frei", Art.SATZ, "muster"),
    KEINE_RUESTUNG("schmied.verzieren.keine-ruestung", Art.SATZ, "art"),
    SCHON_SO("schmied.verzieren.schon-so", Art.SATZ, "art"),
    UNVERZIERT("schmied.verzieren.unverziert", Art.SATZ, "art"),
    KEIN_MATERIAL("schmied.verzieren.kein-material", Art.SATZ, "gegenstand"),
    OHNE_MATERIAL("schmied.verzieren.ohne-material", Art.SATZ),
    VERZIEREN_HILFE("schmied.verzieren.hilfe", Art.SATZ),
    ANGEBOT_VERZIEREN("schmied.verzieren.angebot", Art.SATZ, "art", "muster", "material",
            "gegenstand", "preis"),
    ANGEBOT_ENTFERNEN("schmied.verzieren.angebot-entfernen", Art.SATZ, "art", "preis"),
    VERZIERT("schmied.verzieren.fertig", Art.SATZ, "art", "muster", "material", "preis"),
    ENTFERNT("schmied.verzieren.entfernt", Art.SATZ, "art", "preis"),

    // --- Die Preistafel (je Satz genau eine Zeile) ----------------------------------------
    TAFEL_KOPF("schmied.tafel.kopf", Art.SATZ),
    TAFEL_JE_PUNKT("schmied.tafel.je-punkt", Art.SATZ, "jepunkt", "mindest"),
    TAFEL_AUFSCHLAG("schmied.tafel.aufschlag", Art.SATZ, "muster", "prozent"),
    TAFEL_ZAEHLER("schmied.tafel.zaehler", Art.SATZ, "zaehler"),
    TAFEL_FUSS("schmied.tafel.fuss", Art.SATZ),

    // Die drei Schmiede als Figuren [07.12.2026, O1].
    VERWEIS("schmied.verweis", Art.SATZ, "art", "name"),
    NIEMAND("schmied.niemand", Art.SATZ, "art"),
    MENUE_TITEL("schmied.menue.titel", Art.SATZ, "name"),
    MENUE_STUECK_NAME("schmied.menue.stueck.name", Art.SATZ, "art"),
    MENUE_STUECK_ERKLAERUNG("schmied.menue.stueck.erklaerung", Art.SATZ, "schaden", "hoechst",
            "zaehler"),
    MENUE_LEER_NAME("schmied.menue.leer.name", Art.SATZ),
    MENUE_LEER_ERKLAERUNG("schmied.menue.leer.erklaerung", Art.SATZ, "arten"),
    MENUE_REPARIEREN_NAME("schmied.menue.reparieren.name", Art.SATZ, "preis"),
    MENUE_REPARIEREN_ERKLAERUNG("schmied.menue.reparieren.erklaerung", Art.SATZ, "preis"),
    MENUE_REPARIEREN_NICHT("schmied.menue.reparieren.nicht", Art.SATZ),
    MENUE_ZAEHLER_NAME("schmied.menue.zaehler.name", Art.SATZ, "preis", "zaehler"),
    MENUE_ZAEHLER_ERKLAERUNG("schmied.menue.zaehler.erklaerung", Art.SATZ, "preis"),
    MENUE_ZAEHLER_NICHT("schmied.menue.zaehler.nicht", Art.SATZ),
    MENUE_NICHT_ERKLAERUNG("schmied.menue.nicht-erklaerung", Art.SATZ),
    MENUE_VERWEIS_NAME("schmied.menue.verweis.name", Art.SATZ, "name"),
    MENUE_NIEMAND_NAME("schmied.menue.niemand.name", Art.SATZ),
    MENUE_VERWEIS_ERKLAERUNG("schmied.menue.verweis.erklaerung", Art.SATZ),
    MENUE_GRAVIEREN_NAME("schmied.menue.gravieren.name", Art.SATZ),
    MENUE_GRAVIEREN_ERKLAERUNG("schmied.menue.gravieren.erklaerung", Art.SATZ),
    MENUE_GRAVUR_WEG_NAME("schmied.menue.gravur-weg.name", Art.SATZ),
    MENUE_GRAVUR_WEG_ERKLAERUNG("schmied.menue.gravur-weg.erklaerung", Art.SATZ),
    MENUE_MUSTER_NAME("schmied.menue.muster.name", Art.SATZ),
    MENUE_MUSTER_ERKLAERUNG("schmied.menue.muster.erklaerung", Art.SATZ),
    MENUE_ZIER_WEG_NAME("schmied.menue.zier-weg.name", Art.SATZ),
    MENUE_ZIER_WEG_ERKLAERUNG("schmied.menue.zier-weg.erklaerung", Art.SATZ),
    // Gravur und Verzierungen im Menue [07.12.2026, O1b].
    MENUE_ZURUECK_NAME("schmied.menue.zurueck.name", Art.SATZ),
    MENUE_ZURUECK_ERKLAERUNG("schmied.menue.zurueck.erklaerung", Art.SATZ),
    MENUE_FARBE_NAME("schmied.menue.farbe.name", Art.SATZ, "farbe"),
    MENUE_FARBE_ERKLAERUNG("schmied.menue.farbe.erklaerung", Art.SATZ, "preis"),
    MENUE_GRAVUR_TITEL("schmied.menue.gravur-eingabe.titel", Art.SATZ, "farbe"),
    MENUE_GRAVUR_FELD("schmied.menue.gravur-eingabe.feld", Art.SATZ, "laenge"),
    MENUE_GRAVUR_VORSCHAU("schmied.menue.gravur-vorschau", Art.SATZ, "text"),
    MENUE_MUSTER_FREI_NAME("schmied.menue.muster-frei.name", Art.SATZ, "muster"),
    MENUE_MUSTER_FREI_ERKLAERUNG("schmied.menue.muster-frei.erklaerung", Art.SATZ),
    MENUE_MUSTER_MITGLIED_ERKLAERUNG("schmied.menue.muster-mitglied.erklaerung", Art.SATZ),
    MENUE_MUSTER_KAUF_NAME("schmied.menue.muster-kauf.name", Art.SATZ, "muster"),
    MENUE_MUSTER_KAUF_ERKLAERUNG("schmied.menue.muster-kauf.erklaerung", Art.SATZ, "preis"),
    MENUE_MUSTER_GESPERRT_NAME("schmied.menue.muster-gesperrt.name", Art.SATZ, "muster"),
    MENUE_MUSTER_GESPERRT_ERKLAERUNG("schmied.menue.muster-gesperrt.erklaerung", Art.SATZ),
    MENUE_BLAETTERN_ZURUECK("schmied.menue.blaettern.zurueck", Art.SATZ),
    MENUE_BLAETTERN_VOR("schmied.menue.blaettern.vor", Art.SATZ),
    MENUE_BLAETTERN_ERKLAERUNG("schmied.menue.blaettern.erklaerung", Art.SATZ, "seite",
            "seiten"),
    MENUE_MATERIAL_NAME("schmied.menue.material.name", Art.SATZ, "material"),
    MENUE_MATERIAL_ERKLAERUNG("schmied.menue.material.erklaerung", Art.SATZ, "anzahl",
            "aufpreis"),
    MENUE_KEIN_MATERIAL_NAME("schmied.menue.kein-material.name", Art.SATZ),
    MENUE_KEIN_MATERIAL_ERKLAERUNG("schmied.menue.kein-material.erklaerung", Art.SATZ),
    MENUE_ZU_DEN_MUSTERN("schmied.menue.zu-den-mustern.name", Art.SATZ),
    MENUE_ZU_DEN_MUSTERN_ERKLAERUNG("schmied.menue.zu-den-mustern.erklaerung", Art.SATZ),
    MENUE_ZIER_VORSCHAU_NAME("schmied.menue.zier-vorschau.name", Art.SATZ, "art"),
    MENUE_ZIER_VORSCHAU_ERKLAERUNG("schmied.menue.zier-vorschau.erklaerung", Art.SATZ,
            "muster", "material"),
    MENUE_FREI_VORSCHAU_NAME("schmied.menue.frei-vorschau.name", Art.SATZ, "muster"),
    MENUE_FREI_VORSCHAU_ERKLAERUNG("schmied.menue.frei-vorschau.erklaerung", Art.SATZ),

    // --- Spezialwerkzeuge [08.12.2026, E3, J5a] -----------------------------------------
    // Name und Beschreibung je Art: geschlossene Liste (Werkzeugart), darum je Art ein WORT.
    /** Balkenzeile: das Spezialwerkzeug ist stumpf und tut nichts [08.12.2026, F4]. */
    WZ_STUMPF("schmied.werkzeug.stumpf", Art.SATZ),
    WZ_NAME_WUENSCHELRUTE("schmied.werkzeug.namen.wuenschelrute", Art.WORT),
    WZ_NAME_VERMESSERSTAB("schmied.werkzeug.namen.vermesserstab", Art.WORT),
    WZ_NAME_LATERNE("schmied.werkzeug.namen.laterne", Art.WORT),
    WZ_NAME_SAMMELBEUTEL("schmied.werkzeug.namen.sammelbeutel", Art.WORT),
    WZ_TEXT_WUENSCHELRUTE("schmied.werkzeug.texte.wuenschelrute", Art.WORT),
    WZ_TEXT_VERMESSERSTAB("schmied.werkzeug.texte.vermesserstab", Art.WORT),
    WZ_TEXT_LATERNE("schmied.werkzeug.texte.laterne", Art.WORT),
    WZ_TEXT_SAMMELBEUTEL("schmied.werkzeug.texte.sammelbeutel", Art.WORT),
    WZ_KOPF("schmied.werkzeug.kopf", Art.SATZ, "radius"),
    WZ_ZEILE_NEU("schmied.werkzeug.zeile-neu", Art.SATZ, "name", "text", "preis", "art"),
    WZ_ZEILE_HAT("schmied.werkzeug.zeile-hat", Art.SATZ, "name", "abnutzung", "haltbarkeit",
            "ersatz", "art"),
    WZ_ANGEBOT_KAUF("schmied.werkzeug.angebot-kauf", Art.SATZ, "name", "preis", "art"),
    WZ_ANGEBOT_ERSATZ("schmied.werkzeug.angebot-ersatz", Art.SATZ, "name", "preis", "art"),
    WZ_ANGEBOT_REPARATUR("schmied.werkzeug.angebot-reparatur", Art.SATZ, "name", "abnutzung",
            "preis", "art"),
    WZ_GEKAUFT("schmied.werkzeug.gekauft", Art.SATZ, "name", "preis"),
    WZ_ERSETZT("schmied.werkzeug.ersetzt", Art.SATZ, "name", "preis"),
    WZ_REPARIERT("schmied.werkzeug.repariert", Art.SATZ, "name", "preis"),
    /** An den Spieler, wenn das Team ein Stueck gibt oder ersetzt [09.12.2026, F6]. */
    WZ_TEAM_GEGEBEN("schmied.werkzeug.team-gegeben", Art.SATZ, "name"),
    WZ_TEAM_ERSETZT("schmied.werkzeug.team-ersetzt", Art.SATZ, "name"),
    WZ_SCHON("schmied.werkzeug.schon", Art.SATZ, "name", "art"),
    WZ_NICHT_GEKAUFT("schmied.werkzeug.nicht-gekauft", Art.SATZ, "name", "art"),
    WZ_UNBESCHAEDIGT("schmied.werkzeug.unbeschaedigt", Art.SATZ, "name"),
    WZ_UNBEKANNT("schmied.werkzeug.unbekannt", Art.SATZ, "liste"),
    WZ_AUS("schmied.werkzeug.aus", Art.SATZ),
    WZ_KEIN_PLATZ("schmied.werkzeug.kein-platz", Art.SATZ),
    /** Ein ersetztes Stueck wurde beruehrt - es ist erloschen und weg. */
    WZ_ERLOSCHEN("schmied.werkzeug.erloschen", Art.SATZ, "name"),
    /** Kauf, Ersatz und Reparatur nur beim Werkzeugschmied oder an der Theke. */
    WZ_NICHT_HIER("schmied.werkzeug.nicht-hier", Art.SATZ, "name"),
    MENUE_WERKZEUGE_NAME("schmied.menue.werkzeuge.name", Art.SATZ),
    MENUE_WERKZEUGE_ERKLAERUNG("schmied.menue.werkzeuge.erklaerung", Art.SATZ),
    MENUE_WZ_NEU_NAME("schmied.menue.wz-neu.name", Art.SATZ, "name", "preis"),
    MENUE_WZ_TEXT("schmied.menue.wz-text", Art.SATZ, "text"),
    MENUE_WZ_HAT_NAME("schmied.menue.wz-hat.name", Art.SATZ, "name", "abnutzung",
            "haltbarkeit"),
    MENUE_WZ_ERSATZ_NAME("schmied.menue.wz-ersatz.name", Art.SATZ, "preis"),
    MENUE_WZ_ERSATZ_ERKLAERUNG("schmied.menue.wz-ersatz.erklaerung", Art.SATZ),
    MENUE_WZ_REPARATUR_NAME("schmied.menue.wz-reparatur.name", Art.SATZ, "preis"),
    MENUE_WZ_REPARATUR_ERKLAERUNG("schmied.menue.wz-reparatur.erklaerung", Art.SATZ,
            "abnutzung", "haltbarkeit");

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    SchmiedSatz(String pfad, Art art, String... platzhalter) {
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
