package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze der Wappenrolle [09.12.2026, E6, A6]: das Menue des Wappenmeisters und je
 * Bescheid des Wappenbuchs eine Antwort (Weiche: {@link Wappenmenue#satz(
 * de.freimarken.kern.Wappenbuch.Bescheid)}). Die Steuerschuld sagt der vorhandene
 * {@link MarkSatz#STEUERSCHULD_KAUF}. Alle Preise in Goldmark.
 */
enum WappenSatz implements Satz {

    // Das Menue.
    LEER_NAME("wappen.menue.leer.name", Art.SATZ),
    LEER_ERKLAERUNG("wappen.menue.leer.erklaerung", Art.SATZ),
    ENTWURF_NAME("wappen.menue.entwurf.name", Art.SATZ, "grund"),
    ENTWURF_ERKLAERUNG("wappen.menue.entwurf.erklaerung", Art.SATZ, "zeichen", "stand",
            "hoechstens"),
    EINGETRAGEN_NAME("wappen.menue.eingetragen.name", Art.SATZ, "grund"),
    EINGETRAGEN_ERKLAERUNG("wappen.menue.eingetragen.erklaerung", Art.SATZ, "zeichen"),
    GRUND_NAME("wappen.menue.grund.name", Art.SATZ),
    GRUND_ERKLAERUNG("wappen.menue.grund.erklaerung", Art.SATZ),
    ZEICHEN_NAME("wappen.menue.zeichen.name", Art.SATZ, "stand", "hoechstens"),
    ZEICHEN_ERKLAERUNG("wappen.menue.zeichen.erklaerung", Art.SATZ, "gewoehnlich"),
    WEG_NAME("wappen.menue.weg.name", Art.SATZ),
    WEG_ERKLAERUNG("wappen.menue.weg.erklaerung", Art.SATZ),
    VERWERFEN_NAME("wappen.menue.verwerfen.name", Art.SATZ),
    VERWERFEN_ERKLAERUNG("wappen.menue.verwerfen.erklaerung", Art.SATZ),
    EINTRAGEN_NAME("wappen.menue.eintragen.name", Art.SATZ),
    EINTRAGEN_ERKLAERUNG("wappen.menue.eintragen.erklaerung", Art.SATZ),
    FARBE_NAME("wappen.menue.farbe.name", Art.SATZ, "farbe"),
    FARBE_ERKLAERUNG("wappen.menue.farbe.erklaerung", Art.SATZ),
    FORM_NAME("wappen.menue.form.name", Art.SATZ, "form"),
    FORM_ERKLAERUNG("wappen.menue.form.erklaerung", Art.SATZ),
    ZEICHENFARBE_ERKLAERUNG("wappen.menue.zeichenfarbe.erklaerung", Art.SATZ, "form"),
    NEU_NAME("wappen.menue.neu.name", Art.SATZ, "preis"),
    AENDERN_NAME("wappen.menue.aendern.name", Art.SATZ, "preis"),
    BESTAETIGUNG_ERKLAERUNG("wappen.menue.bestaetigung.erklaerung", Art.SATZ, "grund",
            "zeichen", "prunk"),
    JA_ERKLAERUNG("wappen.menue.ja.erklaerung", Art.SATZ, "preis"),
    BANNER_NAME("wappen.menue.banner.name", Art.SATZ, "preis"),
    BANNER_ERKLAERUNG("wappen.menue.banner.erklaerung", Art.SATZ),
    // Die Lore am Banner selbst.
    BANNER_LORE("wappen.banner.lore", Art.SATZ, "name"),

    // Das Schildwappen beim Ruestungsschmied [09.12.2026, A18] - Knopf, Gruende, Vorschau.
    SCHILD_NAME("wappen.menue.schild.name", Art.SATZ, "preis"),
    SCHILD_ERKLAERUNG("wappen.menue.schild.erklaerung", Art.SATZ),
    SCHILD_NICHT_NAME("wappen.menue.schild.nicht", Art.SATZ),
    SCHILD_AUS("wappen.menue.schild.aus", Art.SATZ),
    SCHILD_OHNE_SCHILD("wappen.menue.schild.ohne-schild", Art.SATZ),
    SCHILD_LEIHGABE("wappen.menue.schild.leihgabe", Art.SATZ),
    SCHILD_VERZIERT("wappen.menue.schild.verziert", Art.SATZ),
    SCHILD_OHNE_WAPPEN("wappen.menue.schild.ohne-wappen", Art.SATZ),
    SCHILD_VORSCHAU_NAME("wappen.menue.schild.vorschau", Art.SATZ, "grund"),

    // Die Woerter fuer Farben und Formen [09.12.2026, A7] - geholt NUR ueber
    // Wappenmenue.wort(Farbe) und Wappenmenue.wort(Bannerform), nie roh gezeigt.
    FARBWORT_WHITE("wappen.farbe.white", Art.WORT),
    FARBWORT_ORANGE("wappen.farbe.orange", Art.WORT),
    FARBWORT_MAGENTA("wappen.farbe.magenta", Art.WORT),
    FARBWORT_LIGHT_BLUE("wappen.farbe.light-blue", Art.WORT),
    FARBWORT_YELLOW("wappen.farbe.yellow", Art.WORT),
    FARBWORT_LIME("wappen.farbe.lime", Art.WORT),
    FARBWORT_PINK("wappen.farbe.pink", Art.WORT),
    FARBWORT_GRAY("wappen.farbe.gray", Art.WORT),
    FARBWORT_LIGHT_GRAY("wappen.farbe.light-gray", Art.WORT),
    FARBWORT_CYAN("wappen.farbe.cyan", Art.WORT),
    FARBWORT_PURPLE("wappen.farbe.purple", Art.WORT),
    FARBWORT_BLUE("wappen.farbe.blue", Art.WORT),
    FARBWORT_BROWN("wappen.farbe.brown", Art.WORT),
    FARBWORT_GREEN("wappen.farbe.green", Art.WORT),
    FARBWORT_RED("wappen.farbe.red", Art.WORT),
    FARBWORT_BLACK("wappen.farbe.black", Art.WORT),
    FORMWORT_STREIFEN_OBEN("wappen.form.streifen-oben", Art.WORT),
    FORMWORT_STREIFEN_UNTEN("wappen.form.streifen-unten", Art.WORT),
    FORMWORT_STREIFEN_LINKS("wappen.form.streifen-links", Art.WORT),
    FORMWORT_STREIFEN_RECHTS("wappen.form.streifen-rechts", Art.WORT),
    FORMWORT_BALKEN("wappen.form.balken", Art.WORT),
    FORMWORT_PFAHL("wappen.form.pfahl", Art.WORT),
    FORMWORT_KREUZ("wappen.form.kreuz", Art.WORT),
    FORMWORT_SCHRAEGKREUZ("wappen.form.schraegkreuz", Art.WORT),
    FORMWORT_SCHRAEG_LINKS("wappen.form.schraeg-links", Art.WORT),
    FORMWORT_SCHRAEG_RECHTS("wappen.form.schraeg-rechts", Art.WORT),
    FORMWORT_RAND("wappen.form.rand", Art.WORT),
    FORMWORT_KREIS("wappen.form.kreis", Art.WORT),
    FORMWORT_RAUTE("wappen.form.raute", Art.WORT),
    FORMWORT_HALB_OBEN("wappen.form.halb-oben", Art.WORT),
    FORMWORT_HALB_UNTEN("wappen.form.halb-unten", Art.WORT),
    FORMWORT_HALB_LINKS("wappen.form.halb-links", Art.WORT),
    FORMWORT_HALB_RECHTS("wappen.form.halb-rechts", Art.WORT),
    FORMWORT_DREIECK_OBEN("wappen.form.dreieck-oben", Art.WORT),
    FORMWORT_DREIECK_UNTEN("wappen.form.dreieck-unten", Art.WORT),
    // Ein Zeichen als Text: Form und Farbe, schon als Woerter eingesetzt.
    ZEICHENWORT("wappen.zeichenwort", Art.WORT, "form", "farbe"),

    // Die Antworten im Chat - je Bescheid genau einer.
    EINGETRAGEN("wappen.eingetragen", Art.SATZ, "preis"),
    BANNER_BEZAHLT("wappen.banner-bezahlt", Art.SATZ, "preis"),
    SCHILD_BEZAHLT("wappen.schild-bezahlt", Art.SATZ, "preis"),
    AUS("wappen.absage.aus", Art.SATZ),
    KEIN_ENTWURF("wappen.absage.kein-entwurf", Art.SATZ),
    UNBEKANNT("wappen.absage.unbekannt", Art.SATZ),
    ZU_VIELE_ZEICHEN("wappen.absage.zu-viele-zeichen", Art.SATZ),
    KEIN_ANGEBOT("wappen.absage.kein-angebot", Art.SATZ),
    NEUES_ANGEBOT("wappen.absage.neues-angebot", Art.SATZ, "preis"),
    UNVERAENDERT("wappen.absage.unveraendert", Art.SATZ),
    BELEGT("wappen.absage.belegt", Art.SATZ),
    ZU_WENIG_GOLDMARK("wappen.absage.zu-wenig-goldmark", Art.SATZ, "preis"),
    KEIN_PLATZ("wappen.absage.kein-platz", Art.SATZ),
    KEIN_WAPPEN("wappen.absage.kein-wappen", Art.SATZ),
    ZAHLUNG_UNGEWISS("wappen.absage.zahlung-ungewiss", Art.SATZ),
    GESTOERT("wappen.absage.gestoert", Art.SATZ),
    SCHILD_GETAUSCHT("wappen.absage.schild-getauscht", Art.SATZ),
    FERN("wappen.absage.fern", Art.SATZ),
    // Die Wartesperre nach einem ungewissen Banner [A20] - {sekunden} bis zum Ende.
    WARTE("wappen.warte", Art.SATZ, "sekunden"),

    // Der Handbalken der Kopiersperre an Werkbank und Crafter [A11].
    KOPIE_GESPERRT("wappen.kopie-gesperrt", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    WappenSatz(String pfad, Art art, String... platzhalter) {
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
