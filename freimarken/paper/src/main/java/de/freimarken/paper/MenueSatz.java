package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze des Hauptmenues.
 *
 * <p><b>Was hier steht, ist der Vertrag und kein Wort.</b> Pfad, Art und die Namen der
 * Werte - der Wortlaut steht NUR in {@code sprache-vorlage.yml}.
 *
 * <p><b>Je Eintrag ZWEI Saetze, Name und Erklaerung</b>, und beide sind
 * {@link Satz.Art#SATZ} und keine {@code Art.WORT}: Der Anzeigename eines Gegenstands ist
 * ein {@code Component} und darf die Farbwelt tragen. Plan 11.3 nennt die Luecke, um die
 * es hier geht - "Anzeigenamen und Beschreibungen von Gegenstaenden uebersetzt Paper
 * nicht, und genau dort sitzen bei Truhenmenues die meisten Texte. Die muessen beim Bauen
 * des Menues selbst aufgeloest werden." Genau das tut {@link Menuehand}.
 *
 * <p><b>Elf Eintraege, und ihre Auswahl steht im Programm.</b> Welche Befehle es gibt,
 * weiss das Programm; wie sie heissen und was sie erklaeren, gehoert dem Betreiber. Die
 * Begruendung steht bei {@link Menuetafel}.
 */
enum MenueSatz implements Satz {

    /**
     * Der Titel der Truhe.
     *
     * <p>Nach Plan 9a.1 traegt jedes Menue den Namen des Ortes im Titel. Eine zweite
     * Zeile hat eine Truhe nicht - die Erklaerung steht darum an jedem Eintrag.
     */
    TITEL("menue.titel", Art.SATZ),

    /** Die Zeile unter jedem Eintrag, die den Befehl nennt. */
    KLICK("menue.klick", Art.SATZ, "befehl"),

    /** Auf der Konsole gibt es kein Menue - sie hat kein Inventar. */
    KEINE_KONSOLE("menue.keine-konsole", Art.SATZ),

    /** Das Menue liess sich nicht oeffnen - ein unbekannter Gegenstand in der Tafel. */
    GESTOERT("menue.gestoert", Art.SATZ),

    PARZELLE_NAME("menue.eintrag.parzelle.name", Art.SATZ),
    PARZELLE_ERKLAERUNG("menue.eintrag.parzelle.erklaerung", Art.SATZ),
    MARK_NAME("menue.eintrag.mark.name", Art.SATZ),
    MARK_ERKLAERUNG("menue.eintrag.mark.erklaerung", Art.SATZ),
    RANG_NAME("menue.eintrag.rang.name", Art.SATZ),
    RANG_ERKLAERUNG("menue.eintrag.rang.erklaerung", Art.SATZ),
    BERUF_NAME("menue.eintrag.beruf.name", Art.SATZ),
    BERUF_ERKLAERUNG("menue.eintrag.beruf.erklaerung", Art.SATZ),
    MARKT_NAME("menue.eintrag.markt.name", Art.SATZ),
    MARKT_ERKLAERUNG("menue.eintrag.markt.erklaerung", Art.SATZ),
    LADEN_NAME("menue.eintrag.laden.name", Art.SATZ),
    LADEN_ERKLAERUNG("menue.eintrag.laden.erklaerung", Art.SATZ),
    FREISTADT_NAME("menue.eintrag.freistadt.name", Art.SATZ),
    FREISTADT_ERKLAERUNG("menue.eintrag.freistadt.erklaerung", Art.SATZ),
    WERDER_NAME("menue.eintrag.werder.name", Art.SATZ),
    WERDER_ERKLAERUNG("menue.eintrag.werder.erklaerung", Art.SATZ),
    WOLKE_NAME("menue.eintrag.wolke.name", Art.SATZ),
    WOLKE_ERKLAERUNG("menue.eintrag.wolke.erklaerung", Art.SATZ),
    HILFE_NAME("menue.eintrag.hilfe.name", Art.SATZ),
    HILFE_ERKLAERUNG("menue.eintrag.hilfe.erklaerung", Art.SATZ),
    REGELN_NAME("menue.eintrag.regeln.name", Art.SATZ),
    REGELN_ERKLAERUNG("menue.eintrag.regeln.erklaerung", Art.SATZ),
    // /wiki im Hauptmenue [10.12.2026, F32].
    WIKI_NAME("menue.eintrag.wiki.name", Art.SATZ),
    WIKI_ERKLAERUNG("menue.eintrag.wiki.erklaerung", Art.SATZ),
    TERMINE_NAME("menue.eintrag.termine.name", Art.SATZ),
    TERMINE_ERKLAERUNG("menue.eintrag.termine.erklaerung", Art.SATZ),

    // Das Ortsmenue [07.12.2026, O1]: Knoepfe, die jedes Ortsmenue gleich hat.
    ORT_SCHLIESSEN_NAME("menue.ort.schliessen.name", Art.SATZ),
    ORT_SCHLIESSEN_ERKLAERUNG("menue.ort.schliessen.erklaerung", Art.SATZ),
    ORT_JA_NAME("menue.ort.ja.name", Art.SATZ, "preis"),
    ORT_JA_ERKLAERUNG("menue.ort.ja.erklaerung", Art.SATZ, "preis"),
    ORT_NEIN_NAME("menue.ort.nein.name", Art.SATZ),
    ORT_NEIN_ERKLAERUNG("menue.ort.nein.erklaerung", Art.SATZ),
    ORT_VORSCHLAG("menue.ort.vorschlag", Art.SATZ, "befehl"),
    // Die Texteingabe im Dialogfenster [07.12.2026, O1b].
    EINGABE_WEITER("menue.eingabe.weiter", Art.SATZ),
    EINGABE_ABBRECHEN("menue.eingabe.abbrechen", Art.SATZ),
    EINGABE_ZU_LANG("menue.eingabe.zu-lang", Art.SATZ, "laenge"),
    EINGABE_ZEICHEN("menue.eingabe.zeichen", Art.SATZ),
    // Die Figuren [07.12.2026, O1].
    FIGUR_BALD("menue.figur.bald", Art.SATZ, "name"),
    FIGUR_PLAUSCH("menue.figur.plausch", Art.SATZ, "name", "zeile"),
    FIGUREN_NEU("menue.figur.neu", Art.SATZ, "anzahl", "klagen"),
    // Die Ortsmenues der Figuren [07.12.2026, O2]: Spendenstock, Jagd, Rennen, Rundgang.
    FG_TITEL("menue.figur.titel", Art.SATZ, "name"),
    FG_GESTOERT("menue.figur.gestoert", Art.SATZ),
    FG_ZURUECK_NAME("menue.figur.zurueck.name", Art.SATZ),
    FG_ZURUECK_ERKLAERUNG("menue.figur.zurueck.erklaerung", Art.SATZ),
    SP_PROJEKT_NAME("menue.spenden.projekt.name", Art.SATZ, "name", "prozent"),
    SP_PROJEKT_ERKLAERUNG("menue.spenden.projekt.erklaerung", Art.SATZ, "stand", "ziel", "voll", "leer", "eigene"),
    SP_LEER_NAME("menue.spenden.leer.name", Art.SATZ),
    SP_LEER_ERKLAERUNG("menue.spenden.leer.erklaerung", Art.SATZ),
    SP_INFO_NAME("menue.spenden.info.name", Art.SATZ),
    SP_INFO_ERKLAERUNG("menue.spenden.info.erklaerung", Art.SATZ, "mindest", "ab"),
    SP_BETRAG_NAME("menue.spenden.betrag.name", Art.SATZ, "betrag"),
    SP_BETRAG_ERKLAERUNG("menue.spenden.betrag.erklaerung", Art.SATZ, "name"),
    SP_BETRAG_FRAGE("menue.spenden.betrag.frage", Art.SATZ, "name"),
    SP_EIGEN_NAME("menue.spenden.eigen.name", Art.SATZ),
    SP_EIGEN_ERKLAERUNG("menue.spenden.eigen.erklaerung", Art.SATZ, "mindest"),
    SP_SPENDER_NAME("menue.spenden.spender.name", Art.SATZ, "platz", "spieler"),
    SP_SPENDER_ERKLAERUNG("menue.spenden.spender.erklaerung", Art.SATZ, "betrag"),
    SP_JA_NAME("menue.spenden.ja.name", Art.SATZ, "betrag"),
    SP_JA_ERKLAERUNG("menue.spenden.ja.erklaerung", Art.SATZ, "betrag", "name"),
    SP_EINGABE_TITEL("menue.spenden.eingabe.titel", Art.SATZ, "name"),
    SP_EINGABE_FELD("menue.spenden.eingabe.feld", Art.SATZ, "mindest"),
    JG_PASS_NAME("menue.jagd.pass.name", Art.SATZ, "stempel", "von"),
    JG_PASS_ERKLAERUNG("menue.jagd.pass.erklaerung", Art.SATZ),
    JG_START_NAME("menue.jagd.start.name", Art.SATZ),
    JG_START_ERKLAERUNG("menue.jagd.start.erklaerung", Art.SATZ),
    JG_TIPP_NAME("menue.jagd.tipp.name", Art.SATZ),
    JG_TIPP_ERKLAERUNG("menue.jagd.tipp.erklaerung", Art.SATZ),
    JG_BESTE_NAME("menue.jagd.beste.name", Art.SATZ, "name", "zeit"),
    JG_BESTE_LEER("menue.jagd.beste.leer", Art.SATZ),
    JG_BESTE_ERKLAERUNG("menue.jagd.beste.erklaerung", Art.SATZ),
    JG_REGELN_NAME("menue.jagd.regeln.name", Art.SATZ),
    JG_REGELN_ERKLAERUNG("menue.jagd.regeln.erklaerung", Art.SATZ),
    RN_INFO_NAME("menue.rennen.info.name", Art.SATZ, "titel"),
    RN_INFO_ERKLAERUNG("menue.rennen.info.erklaerung", Art.SATZ, "zeit"),
    RN_INFO_OHNE("menue.rennen.info.ohne", Art.SATZ),
    RN_TRAINING_NAME("menue.rennen.training.name", Art.SATZ),
    RN_TRAINING_ERKLAERUNG("menue.rennen.training.erklaerung", Art.SATZ),
    RN_WERTUNG_NAME("menue.rennen.wertung.name", Art.SATZ, "betrag"),
    RN_WERTUNG_ERKLAERUNG("menue.rennen.wertung.erklaerung", Art.SATZ, "betrag"),
    RN_NOCHMAL_NAME("menue.rennen.nochmal.name", Art.SATZ),
    RN_NOCHMAL_ERKLAERUNG("menue.rennen.nochmal.erklaerung", Art.SATZ),
    RN_START_NAME("menue.rennen.start.name", Art.SATZ),
    RN_START_ERKLAERUNG("menue.rennen.start.erklaerung", Art.SATZ),
    RN_PLATZ_NAME("menue.rennen.platz.name", Art.SATZ, "platz", "name"),
    RN_PLATZ_ERKLAERUNG("menue.rennen.platz.erklaerung", Art.SATZ, "zeit"),
    RN_WOCHE_NAME("menue.rennen.woche.name", Art.SATZ, "name"),
    RN_WOCHE_LEER("menue.rennen.woche.leer", Art.SATZ),
    RN_WOCHE_ERKLAERUNG("menue.rennen.woche.erklaerung", Art.SATZ, "zeit"),
    RN_STOP_NAME("menue.rennen.stop.name", Art.SATZ),
    RN_STOP_ERKLAERUNG("menue.rennen.stop.erklaerung", Art.SATZ),
    RN_REGELN_NAME("menue.rennen.regeln.name", Art.SATZ),
    RN_REGELN_ERKLAERUNG("menue.rennen.regeln.erklaerung", Art.SATZ),
    RN_LOS_NAME("menue.rennen.los.name", Art.SATZ),
    RN_LOS_ERKLAERUNG("menue.rennen.los.erklaerung", Art.SATZ),
    RN_JA_ERKLAERUNG("menue.rennen.ja.erklaerung", Art.SATZ, "preis"),
    RG_STAND_NAME("menue.rundgang.stand.name", Art.SATZ),
    RG_STAND_ERKLAERUNG("menue.rundgang.stand.erklaerung", Art.SATZ),
    RG_AN_NAME("menue.rundgang.an.name", Art.SATZ),
    RG_AN_ERKLAERUNG("menue.rundgang.an.erklaerung", Art.SATZ),
    RG_AUS_NAME("menue.rundgang.aus.name", Art.SATZ),
    RG_AUS_ERKLAERUNG("menue.rundgang.aus.erklaerung", Art.SATZ),
    RG_NEU_NAME("menue.rundgang.neu.name", Art.SATZ),
    RG_NEU_ERKLAERUNG("menue.rundgang.neu.erklaerung", Art.SATZ),
    RG_JA_NAME("menue.rundgang.ja.name", Art.SATZ),
    RG_JA_ERKLAERUNG("menue.rundgang.ja.erklaerung", Art.SATZ),
    // Der Kaemmerer im Muenzhaus: die Bankfaecher [07.12.2026, C3].
    KF_INFO_NAME("menue.bankfach.info.name", Art.SATZ),
    KF_INFO_ERKLAERUNG("menue.bankfach.info.erklaerung", Art.SATZ, "wochen"),
    KF_FACH_NAME("menue.bankfach.fach.name", Art.SATZ, "nr", "groesse"),
    KF_FACH_ERKLAERUNG("menue.bankfach.fach.erklaerung", Art.SATZ, "plaetze", "miete", "tag"),
    KF_FACH_GESPERRT("menue.bankfach.fach.gesperrt", Art.SATZ, "schuld"),
    KF_MIETEN_NAME("menue.bankfach.mieten.name", Art.SATZ, "groesse"),
    KF_MIETEN_ERKLAERUNG("menue.bankfach.mieten.erklaerung", Art.SATZ, "plaetze", "miete"),
    KF_ZAHLEN_NAME("menue.bankfach.zahlen.name", Art.SATZ),
    KF_ZAHLEN_ERKLAERUNG("menue.bankfach.zahlen.erklaerung", Art.SATZ, "schuld"),
    KF_ABHOLEN_NAME("menue.bankfach.abholen.name", Art.SATZ),
    KF_ABHOLEN_ERKLAERUNG("menue.bankfach.abholen.erklaerung", Art.SATZ),
    KF_OEFFNEN_NAME("menue.bankfach.oeffnen.name", Art.SATZ),
    KF_OEFFNEN_ERKLAERUNG("menue.bankfach.oeffnen.erklaerung", Art.SATZ),
    KF_KUENDIGEN_NAME("menue.bankfach.kuendigen.name", Art.SATZ, "nr"),
    KF_KUENDIGEN_ERKLAERUNG("menue.bankfach.kuendigen.erklaerung", Art.SATZ),
    KF_JA_MIETEN("menue.bankfach.ja.mieten", Art.SATZ, "groesse", "preis"),
    KF_JA_KUENDIGEN_NAME("menue.bankfach.ja.kuendigen-name", Art.SATZ, "nr"),
    KF_JA_KUENDIGEN("menue.bankfach.ja.kuendigen", Art.SATZ),
    // Der Marktvogt: die Marktwerbung [07.12.2026, C4].
    WB_INFO_NAME("menue.werbung.info.name", Art.SATZ),
    WB_INFO_ERKLAERUNG("menue.werbung.info.erklaerung", Art.SATZ, "markt", "aushang"),
    WB_MARKT_NAME("menue.werbung.markt.name", Art.SATZ),
    WB_MARKT_ERKLAERUNG("menue.werbung.markt.erklaerung", Art.SATZ, "preis"),
    WB_AUSHANG_NAME("menue.werbung.aushang.name", Art.SATZ),
    WB_AUSHANG_ERKLAERUNG("menue.werbung.aushang.erklaerung", Art.SATZ, "preis"),
    WB_ECKSTAND_NAME("menue.werbung.eckstand.name", Art.SATZ),
    WB_ECKSTAND_ERKLAERUNG("menue.werbung.eckstand.erklaerung", Art.SATZ, "preis"),
    WB_SHOP_NAME("menue.werbung.shop.name", Art.SATZ, "nr"),
    WB_SHOP_ERKLAERUNG("menue.werbung.shop.erklaerung", Art.SATZ, "ort"),
    WB_LEER_NAME("menue.werbung.leer.name", Art.SATZ),
    WB_LEER_ERKLAERUNG("menue.werbung.leer.erklaerung", Art.SATZ),
    WB_TAGE_NAME("menue.werbung.tage.name", Art.SATZ, "tage"),
    WB_WOCHEN_NAME("menue.werbung.wochen.name", Art.SATZ, "wochen"),
    WB_DAUER_ERKLAERUNG("menue.werbung.dauer.erklaerung", Art.SATZ, "preis"),
    WB_LAUFEND_MARKT_NAME("menue.werbung.laufend.markt-name", Art.SATZ, "ort"),
    WB_LAUFEND_ERKLAERUNG("menue.werbung.laufend.erklaerung", Art.SATZ, "tag"),
    WB_LAUFEND_AUSHANG_NAME("menue.werbung.laufend.aushang-name", Art.SATZ, "id"),
    WB_LAUFEND_AUSHANG_ERKLAERUNG("menue.werbung.laufend.aushang-erklaerung", Art.SATZ, "text",
            "tag"),
    WB_VORSCHAU_ERKLAERUNG("menue.werbung.vorschau.erklaerung", Art.SATZ, "text", "wochen"),
    WB_JA_ERKLAERUNG("menue.werbung.ja.erklaerung", Art.SATZ),
    WB_TEAM_NAME("menue.werbung.team.name", Art.SATZ),
    WB_TEAM_ERKLAERUNG("menue.werbung.team.erklaerung", Art.SATZ),
    WB_ENTFERNEN_NAME("menue.werbung.entfernen.name", Art.SATZ, "id"),
    WB_ENTFERNEN_ERKLAERUNG("menue.werbung.entfernen.erklaerung", Art.SATZ, "name", "text"),
    WB_EINGABE_TITEL("menue.werbung.eingabe.titel", Art.SATZ),
    WB_EINGABE_FELD("menue.werbung.eingabe.feld", Art.SATZ, "laenge"),
    // Der Zunftmeister: das Meisterbuch der Berufsstufen [08.12.2026, J1-Rest].
    MB_INFO_NAME("menue.meisterbuch.info.name", Art.SATZ),
    MB_INFO_ERKLAERUNG("menue.meisterbuch.info.erklaerung", Art.SATZ),
    MB_BERUF_NAME("menue.meisterbuch.beruf.name", Art.SATZ, "name", "stufe", "prozent"),
    MB_BERUF_ERKLAERUNG("menue.meisterbuch.beruf.erklaerung", Art.SATZ, "naechste", "preis",
            "lohn"),
    MB_BERUF_HOECHSTE("menue.meisterbuch.beruf.hoechste", Art.SATZ),
    MB_KEINER_NAME("menue.meisterbuch.keiner.name", Art.SATZ),
    MB_KEINER_ERKLAERUNG("menue.meisterbuch.keiner.erklaerung", Art.SATZ),
    MB_STUFE_NAME("menue.meisterbuch.stufe.name", Art.SATZ, "nr", "stufe", "preis"),
    MB_STUFE_ERKLAERUNG("menue.meisterbuch.stufe.erklaerung", Art.SATZ, "lohn",
            "faehigkeit"),
    MB_STUFE_OHNE("menue.meisterbuch.stufe.ohne", Art.SATZ, "lohn"),
    /** Die Faehigkeit der Stufe ist gebaut und wirkt [J2] - ohne "(kommt bald)". */
    MB_STUFE_GEBAUT("menue.meisterbuch.stufe.gebaut", Art.SATZ, "lohn", "faehigkeit"),
    MB_KAUFEN_NAME("menue.meisterbuch.kaufen.name", Art.SATZ, "naechste", "preis"),
    MB_KAUFEN_ERKLAERUNG("menue.meisterbuch.kaufen.erklaerung", Art.SATZ, "lohn"),
    MB_JA_ERKLAERUNG("menue.meisterbuch.ja.erklaerung", Art.SATZ, "name", "naechste",
            "lohn"),
    // Der Fertigkeitsstand auf der Berufseite des Meisterbuchs [11.12.2026, C39].
    MB_FERTIG_NAME("menue.meisterbuch.fertigkeit.name", Art.SATZ, "stufe"),
    MB_FERTIG_ERKLAERUNG("menue.meisterbuch.fertigkeit.erklaerung", Art.SATZ, "erfahrung",
            "bis", "faehigkeiten"),
    MB_FERTIG_HOECHSTE("menue.meisterbuch.fertigkeit.hoechste", Art.SATZ, "erfahrung",
            "faehigkeiten"),
    MB_FERTIG_FAEHIGKEIT("menue.meisterbuch.fertigkeit.faehigkeit", Art.WORT, "faehigkeit",
            "chance"),
    MB_FERTIG_KEINE("menue.meisterbuch.fertigkeit.keine", Art.WORT),
    MB_FERTIG_TRENNER("menue.meisterbuch.fertigkeit.trenner", Art.WORT);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    MenueSatz(String pfad, Art art, String... platzhalter) {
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
