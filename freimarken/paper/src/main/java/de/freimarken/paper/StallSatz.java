package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze des Stalls [09.12.2026, Teil 7 D5, C5]: das Menue des Stallmeisters und je
 * Bescheid des Stallbuchs eine Antwort (Weiche: {@link Stallmenue#absage(
 * de.freimarken.kern.Stallbuch.Bescheid)}). Die Steuerschuld sagt der vorhandene
 * {@link MarkSatz#STEUERSCHULD_KAUF}.
 */
enum StallSatz implements Satz {

    // Die Woerter der drei Eigenschaften - eingesetzt in andere Saetze.
    WORT_TEMPO("stall.wort.tempo", Art.WORT),
    WORT_SPRUNG("stall.wort.sprung", Art.WORT),
    WORT_LEBEN("stall.wort.leben", Art.WORT),

    // Das Menue.
    PFERD_NAME("stall.menue.pferd.name", Art.SATZ, "name"),
    PFERD_ERKLAERUNG("stall.menue.pferd.erklaerung", Art.SATZ, "fell", "abzeichen", "tempo",
            "sprung", "leben"),
    PFERD_ERKLAERUNG_VERLETZT("stall.menue.pferd.erklaerung-verletzt", Art.SATZ, "fell",
            "abzeichen", "tempo", "sprung", "leben"),
    KAUFEN_NAME("stall.menue.kaufen.name", Art.SATZ, "preis"),
    KAUFEN_ERKLAERUNG("stall.menue.kaufen.erklaerung", Art.SATZ),
    FELL_NAME("stall.menue.fell.name", Art.SATZ, "fell"),
    FELL_ERKLAERUNG("stall.menue.fell.erklaerung", Art.SATZ),
    ABZEICHEN_NAME("stall.menue.abzeichen.name", Art.SATZ, "abzeichen"),
    ABZEICHEN_ERKLAERUNG("stall.menue.abzeichen.erklaerung", Art.SATZ, "fell"),
    VORSCHAU_NAME("stall.menue.vorschau.name", Art.SATZ, "fell", "abzeichen"),
    VORSCHAU_ERKLAERUNG("stall.menue.vorschau.erklaerung", Art.SATZ, "preis"),
    AUFWERTEN_NAME("stall.menue.aufwerten.name", Art.SATZ),
    AUFWERTEN_ERKLAERUNG("stall.menue.aufwerten.erklaerung", Art.SATZ),
    RUESTUNG_NAME("stall.menue.ruestung.name", Art.SATZ, "art"),
    RUESTUNG_ERKLAERUNG("stall.menue.ruestung.erklaerung", Art.SATZ),
    RUESTUNG_ART_NAME("stall.menue.ruestung.art-name", Art.SATZ, "art", "preis"),
    RUESTUNG_ART_ERKLAERUNG("stall.menue.ruestung.art-erklaerung", Art.SATZ),
    KOSMETIK_NAME("stall.menue.kosmetik.name", Art.SATZ),
    KOSMETIK_ERKLAERUNG("stall.menue.kosmetik.erklaerung", Art.SATZ),
    STUFE_ERREICHT("stall.menue.stufe.erreicht", Art.SATZ, "eigenschaft", "stufe"),
    STUFE_NAECHSTE("stall.menue.stufe.naechste", Art.SATZ, "eigenschaft", "stufe", "preis"),
    STUFE_OFFEN("stall.menue.stufe.offen", Art.SATZ, "eigenschaft", "stufe"),
    STUFE_ERKLAERUNG("stall.menue.stufe.erklaerung", Art.SATZ),
    JA_ERKLAERUNG("stall.menue.ja.erklaerung", Art.SATZ, "preis"),
    // Der Tierarzt [C9].
    TIERARZT_NAME("stall.menue.tierarzt.name", Art.SATZ, "preis"),
    TIERARZT_ERKLAERUNG("stall.menue.tierarzt.erklaerung", Art.SATZ),
    // Der Name [C6]: Knopf, Eingabefenster, Bestaetigung.
    NAME_KNOPF("stall.menue.name.name", Art.SATZ, "name"),
    NAME_KNOPF_ERKLAERUNG("stall.menue.name.erklaerung", Art.SATZ, "preis"),
    NAME_KNOPF_FREI("stall.menue.name.erklaerung-frei", Art.SATZ),
    NAME_EINGABE_TITEL("stall.menue.name.eingabe-titel", Art.SATZ),
    NAME_EINGABE_FELD("stall.menue.name.eingabe-feld", Art.SATZ, "min", "max"),
    NAME_VORSCHAU("stall.menue.name.vorschau", Art.SATZ, "name"),
    NAME_JA_FREI("stall.menue.name.ja-frei", Art.SATZ),
    // Der Ruf-Knopf [C12] - ruft wie /pferd rufen.
    RUFEN_NAME("stall.menue.rufen.name", Art.SATZ),
    RUFEN_ERKLAERUNG("stall.menue.rufen.erklaerung", Art.SATZ),

    // Die Antworten im Chat.
    GEKAUFT("stall.gekauft", Art.SATZ, "preis"),
    BENANNT("stall.benannt", Art.SATZ, "name", "preis"),
    BENANNT_FREI("stall.benannt-frei", Art.SATZ, "name"),
    AUFGEWERTET("stall.aufgewertet", Art.SATZ, "eigenschaft", "stufe", "preis"),
    GERUESTET("stall.geruestet", Art.SATZ, "art", "preis"),
    GEHEILT("stall.geheilt", Art.SATZ, "preis"),
    GEHEILT_FREI("stall.geheilt-frei", Art.SATZ),
    VERLETZT("stall.verletzt", Art.SATZ),
    AUS("stall.absage.aus", Art.SATZ),
    UNGUELTIG("stall.absage.ungueltig", Art.SATZ),
    SCHON_PFERD("stall.absage.schon-pferd", Art.SATZ),
    KEIN_PFERD("stall.absage.kein-pferd", Art.SATZ),
    STUFE_MAX("stall.absage.stufe-max", Art.SATZ),
    GLEICH("stall.absage.gleich", Art.SATZ),
    NICHT_VERLETZT("stall.absage.nicht-verletzt", Art.SATZ),
    TIERARZT_UNGEWISS("stall.absage.tierarzt-ungewiss", Art.SATZ),
    NEUES_ANGEBOT("stall.absage.neues-angebot", Art.SATZ, "preis"),
    ZU_WENIG_GELD("stall.absage.zu-wenig-geld", Art.SATZ, "preis"),
    UNGEWISS("stall.absage.ungewiss", Art.SATZ),
    FERN("stall.absage.fern", Art.SATZ, "reichweite"),

    // Das Rufen [C8]: /pferd rufen|heim.
    RUF_UEBERBLICK("stall.ruf.ueberblick", Art.SATZ, "preis"),
    RUF_UEBERBLICK_FREI("stall.ruf.ueberblick-frei", Art.SATZ),
    RUF_GERUFEN("stall.ruf.gerufen", Art.SATZ, "preis"),
    RUF_GERUFEN_FREI("stall.ruf.gerufen-frei", Art.SATZ),
    RUF_WELT("stall.ruf.absage.welt", Art.SATZ),
    RUF_WASSER("stall.ruf.absage.wasser", Art.SATZ),
    RUF_FAHRZEUG("stall.ruf.absage.fahrzeug", Art.SATZ),
    RUF_RENNEN("stall.ruf.absage.rennen", Art.SATZ),
    RUF_WARTEN("stall.ruf.absage.warten", Art.SATZ, "sekunden"),
    /** Im Kampf [C17]: erst nach stall.kampf-sekunden. */
    RUF_KAMPF("stall.ruf.absage.kampf", Art.SATZ, "sekunden"),
    RUF_KEIN_PLATZ("stall.ruf.absage.kein-platz", Art.SATZ),
    RUF_VERLETZT("stall.ruf.absage.verletzt", Art.SATZ),
    RUF_GESCHEITERT("stall.ruf.absage.gescheitert", Art.SATZ),
    RUF_HEIM("stall.ruf.heim", Art.SATZ),
    RUF_HEIM_KEINS("stall.ruf.heim-keins", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    StallSatz(String pfad, Art art, String... platzhalter) {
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
