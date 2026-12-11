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
    /** [E27] Der preisfreie [Ja]-Knopf (Ratsherr versetzen/abschalten, Fest absagen). */
    JA_NAME("stadtmenue.ja-name", Art.SATZ),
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
    // [E32] Die Wartezeile nach ungewisser Zahlung - beim Ratsherrn, nicht beim Wappenmeister.
    WAPPEN_WARTE("stadtmenue.wappen.warte", Art.SATZ, "sekunden"),
    // Der Ratsherr je Stadt [E15].
    RATSHERR_NAME("stadtmenue.ratsherr.name", Art.SATZ),
    RATSHERR_ERKLAERUNG("stadtmenue.ratsherr.erklaerung", Art.SATZ),
    RATSHERR_HIER_NAME("stadtmenue.ratsherr.hier-name", Art.SATZ),
    RATSHERR_HIER_ERKLAERUNG("stadtmenue.ratsherr.hier-erklaerung", Art.SATZ, "x", "y", "z"),
    RATSHERR_AUS_NAME("stadtmenue.ratsherr.aus-name", Art.SATZ),
    RATSHERR_AUS_ERKLAERUNG("stadtmenue.ratsherr.aus-erklaerung", Art.SATZ),
    RATSHERR_ZEIGEN_NAME("stadtmenue.ratsherr.zeigen-name", Art.SATZ),
    RATSHERR_ZEIGEN_ERKLAERUNG("stadtmenue.ratsherr.zeigen-erklaerung", Art.SATZ),
    RATSHERR_FREMD("stadtmenue.ratsherr.fremd", Art.SATZ),
    RATSHERR_LANDEPUNKT("stadtmenue.ratsherr.landepunkt", Art.SATZ),
    RATSHERR_BELEGT("stadtmenue.ratsherr.belegt", Art.SATZ),
    RATSHERR_ERST_ZEIGEN("stadtmenue.ratsherr.erst-zeigen", Art.SATZ),
    RATSHERR_GESTOERT("stadtmenue.ratsherr.gestoert", Art.SATZ),
    RATSHERR_VERSETZT("stadtmenue.ratsherr.versetzt", Art.SATZ, "x", "y", "z"),
    RATSHERR_ABGESCHALTET("stadtmenue.ratsherr.abgeschaltet", Art.SATZ),
    RATSHERR_GEZEIGT("stadtmenue.ratsherr.gezeigt", Art.SATZ),
    // Das Stadtfest [E18].
    FEST_NAME("stadtmenue.fest.name", Art.SATZ),
    FEST_ERKLAERUNG("stadtmenue.fest.erklaerung", Art.SATZ),
    FEST_PAKET_NAME("stadtmenue.fest.paket-name", Art.SATZ, "paket"),
    FEST_PAKET_ERKLAERUNG("stadtmenue.fest.paket-erklaerung", Art.SATZ, "preis", "minuten"),
    FEST_SOFORT_NAME("stadtmenue.fest.sofort-name", Art.SATZ),
    FEST_SPAETER_NAME("stadtmenue.fest.spaeter-name", Art.SATZ, "stunden"),
    FEST_BEGINN_ERKLAERUNG("stadtmenue.fest.beginn-erklaerung", Art.SATZ, "paket"),
    FEST_JA_NAME("stadtmenue.fest.ja-name", Art.SATZ, "paket"),
    FEST_JA_ERKLAERUNG("stadtmenue.fest.ja-erklaerung", Art.SATZ, "preis", "minuten", "beginn"),
    FEST_OFFEN_NAME("stadtmenue.fest.offen-name", Art.SATZ, "paket"),
    FEST_OFFEN_ERKLAERUNG("stadtmenue.fest.offen-erklaerung", Art.SATZ, "beginn", "ende"),
    FEST_ABSAGEN_NAME("stadtmenue.fest.absagen-name", Art.SATZ),
    FEST_ABSAGEN_ERKLAERUNG("stadtmenue.fest.absagen-erklaerung", Art.SATZ, "erstattung",
            "frist"),
    FEST_FREMD("stadtmenue.fest.fremd", Art.SATZ),
    FEST_GEBUCHT("stadtmenue.fest.gebucht", Art.SATZ, "stadt", "paket", "preis", "beginn"),
    FEST_ABGESAGT("stadtmenue.fest.abgesagt", Art.SATZ, "erstattung"),
    FEST_AUS("stadtmenue.fest.aus", Art.SATZ),
    FEST_PAKET_UNBEKANNT("stadtmenue.fest.paket-unbekannt", Art.SATZ),
    FEST_NEUES_ANGEBOT("stadtmenue.fest.neues-angebot", Art.SATZ, "preis"),
    FEST_STEUERSCHULD("stadtmenue.fest.steuerschuld", Art.SATZ),
    FEST_ABSTAND("stadtmenue.fest.abstand", Art.SATZ, "beginn"),
    FEST_ZU_WENIG("stadtmenue.fest.zu-wenig", Art.SATZ, "preis"),
    FEST_KEIN_FEST("stadtmenue.fest.kein-fest", Art.SATZ),
    FEST_ZU_SPAET("stadtmenue.fest.zu-spaet", Art.SATZ),
    FEST_UNGEWISS("stadtmenue.fest.ungewiss", Art.SATZ),
    /** [E26] Die Absage mit Bescheid UNGEWISS - vielleicht abgesagt, nicht "vielleicht gebucht". */
    FEST_ABSAGE_UNGEWISS("stadtmenue.fest.absage-ungewiss", Art.SATZ),
    /** [E27] An den Bucher: gebucht, aber die Ankuendigung an alle hielt die Drossel an. */
    FEST_ANSAGE_GEDROSSELT("stadtmenue.fest.ansage-gedrosselt", Art.SATZ),
    FEST_GESTOERT("stadtmenue.fest.gestoert", Art.SATZ),
    FEST_SCHON_GEPLANT("stadtmenue.fest.schon-geplant", Art.SATZ, "beginn"),
    FEST_ZU_WEIT("stadtmenue.fest.zu-weit", Art.SATZ, "stunden"),
    /** [E23] Der Beginn liegt naeher als der Mindestvorlauf des Pakets - nichts gebucht. */
    FEST_ZU_FRUEH("stadtmenue.fest.zu-frueh", Art.SATZ, "paket", "stunden"),
    /** [E20, Gutachten 11] Bestaetigter Beginn beim Klick vorbei - nichts gebucht. */
    FEST_BEGINN_VORBEI("stadtmenue.fest.beginn-vorbei", Art.SATZ, "beginn"),
    // Die Ansagen an alle (Festansage).
    FEST_BEGINNT("stadtmenue.fest.beginnt", Art.SATZ, "stadt", "paket"),
    FEST_ENDET("stadtmenue.fest.endet", Art.SATZ, "stadt"),
    /** [E23] Bei der Buchung eines Fests mit Mindestvorlauf - einmal an alle. */
    FEST_ANGEKUENDIGT("stadtmenue.fest.angekuendigt", Art.SATZ, "stadt", "paket", "beginn"),
    FEST_HINREISEN("stadtmenue.fest.hinreisen", Art.SATZ, "stadt"),
    /** [E24] Absage eines Fests, dessen Buchung angesagt war (Mindestvorlauf) - an alle. */
    FEST_ABGESAGT_ANSAGE("stadtmenue.fest.abgesagt-ansage", Art.SATZ, "stadt", "paket",
            "beginn"),
    /** [E25] Die Erinnerung an alle, erinnerung-stunden vor Beginn - einmal je Fest. */
    FEST_ERINNERUNG_ANSAGE("stadtmenue.fest.erinnerung-ansage", Art.SATZ, "stadt", "paket",
            "beginn"),
    /**
     * [Abschluss 34] An den Stadtbesitzer: die Erinnerung an alle hielt die Drossel an - sofort
     * oder beim naechsten Beitritt, je Fest einmal (Festhinweis).
     */
    FEST_ERINNERUNG_GEDROSSELT("stadtmenue.fest.erinnerung-gedrosselt", Art.SATZ, "stadt",
            "paket", "beginn"),
    /** [E24] Titel der Zeile im Kalender (/termine) je offenes Fest - KEIN Farbtag, 48 Zeichen. */
    FEST_KALENDER_TITEL("stadtmenue.fest.kalender-titel", Art.WORT, "stadt"),
    /** [E24] Text der Zeile im Kalender - KEIN Farbtag, hoechstens 256 Zeichen. */
    FEST_KALENDER_TEXT("stadtmenue.fest.kalender-text", Art.WORT, "stadt", "paket", "beginn"),
    /** [E21] Die Leiste oben fuer jeden in der Stadt, solange das Fest laeuft. */
    FEST_LEISTE("stadtmenue.fest.leiste", Art.SATZ, "stadt", "minuten"),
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
