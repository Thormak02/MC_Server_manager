package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze des Stadtmenues [09.12.2026, E12]: die Seiten beim Ratsherrn und ueber
 * {@code /freistadt} ohne Argument ({@link Stadtmenue}). Die Antworten der Taten sagen die
 * vorhandenen Saetze der Freistaedte ({@link FreistadtSatz}).
 */
enum StadtmenueSatz implements Satz {

    INFO_NAME("stadtmenue.info.name", Art.SATZ, "stadt"),
    INFO_ERKLAERUNG("stadtmenue.info.erklaerung", Art.SATZ, "stufe", "stand", "besitzer"),
    NUR_BESITZER("stadtmenue.nur-besitzer", Art.SATZ),
    UMBENENNEN_NAME("stadtmenue.umbenennen.name", Art.SATZ),
    UMBENENNEN_ERKLAERUNG("stadtmenue.umbenennen.erklaerung", Art.SATZ),
    UMBENENNEN_TITEL("stadtmenue.umbenennen.eingabe-titel", Art.SATZ),
    UMBENENNEN_FELD("stadtmenue.umbenennen.eingabe-feld", Art.SATZ, "stadt"),
    AUSBAU_NAME("stadtmenue.ausbau.name", Art.SATZ),
    AUSBAU_ERKLAERUNG("stadtmenue.ausbau.erklaerung", Art.SATZ),
    AUSBAU_JA_NAME("stadtmenue.ausbau.ja-name", Art.SATZ, "stufe"),
    AUSBAU_JA_ERKLAERUNG("stadtmenue.ausbau.ja-erklaerung", Art.SATZ, "stufe", "preis",
            "kante", "stand"),
    AUSBAU_HOECHST_NAME("stadtmenue.ausbau.hoechst-name", Art.SATZ, "stufe"),
    AUSBAU_HOECHST_ERKLAERUNG("stadtmenue.ausbau.hoechst-erklaerung", Art.SATZ),
    GEBUEHR_NAME("stadtmenue.gebuehr.name", Art.SATZ),
    GEBUEHR_ERKLAERUNG("stadtmenue.gebuehr.erklaerung", Art.SATZ),
    GEBUEHR_KNOPF_NAME("stadtmenue.gebuehr.knopf-name", Art.SATZ, "prozent"),
    GEBUEHR_KNOPF_ERKLAERUNG("stadtmenue.gebuehr.knopf-erklaerung", Art.SATZ),
    GEBUEHR_KNOPF_WIRKSAM("stadtmenue.gebuehr.knopf-wirksam", Art.SATZ),
    KASSE_NAME("stadtmenue.kasse.name", Art.SATZ),
    KASSE_ERKLAERUNG("stadtmenue.kasse.erklaerung", Art.SATZ),
    KASSENBUCH_NAME("stadtmenue.kasse.buch-name", Art.SATZ),
    KASSENBUCH_ERKLAERUNG("stadtmenue.kasse.buch-erklaerung", Art.SATZ),
    ABHEBEN_NAME("stadtmenue.kasse.abheben-name", Art.SATZ),
    ABHEBEN_ERKLAERUNG("stadtmenue.kasse.abheben-erklaerung", Art.SATZ),
    ABHEBEN_TITEL("stadtmenue.kasse.eingabe-titel", Art.SATZ),
    ABHEBEN_FELD("stadtmenue.kasse.eingabe-feld", Art.SATZ, "stadt"),

    // Das Stadtwappen [E14].
    WAPPEN_NAME("stadtmenue.wappen.name", Art.SATZ),
    WAPPEN_ERKLAERUNG("stadtmenue.wappen.erklaerung", Art.SATZ),
    WAPPEN_STUFE("stadtmenue.wappen.ab-stufe", Art.SATZ),
    WAPPEN_KEIN_ENTWURF("stadtmenue.wappen.kein-entwurf", Art.SATZ),
    WAPPEN_JA_NAME("stadtmenue.wappen.ja-name", Art.SATZ, "stadt"),
    WAPPEN_JA_ERKLAERUNG("stadtmenue.wappen.ja-erklaerung", Art.SATZ, "preis"),
    WAPPEN_EINGETRAGEN("stadtmenue.wappen.eingetragen", Art.SATZ, "stadt", "preis"),
    // Die Antworten im Chat.
    KEINE_STADT("stadtmenue.keine-stadt", Art.SATZ),
    KASSE_KEIN_RECHT("stadtmenue.kasse-kein-recht", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    StadtmenueSatz(String pfad, Art art, String... platzhalter) {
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
