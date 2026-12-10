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
    // Der Knopf in der Liste fuehrt zur Wahl Ware oder Dienst [A24].
    NEU_ERKLAERUNG("auftrag.menue.neu.erklaerung", Art.SATZ),
    WAHL_WARE_NAME("auftrag.menue.wahl-ware.name", Art.SATZ),
    WAHL_DIENST_NAME("auftrag.menue.wahl-dienst.name", Art.SATZ),
    WAHL_DIENST_ERKLAERUNG("auftrag.menue.wahl-dienst.erklaerung", Art.SATZ),
    // Ein Dienst am Brett [A24]: {text} des Gebers; auch Kachel der Ja-Seiten.
    DIENST_NAME("auftrag.menue.dienst.name", Art.SATZ, "text"),
    DIENST_ERKLAERUNG("auftrag.menue.dienst.erklaerung", Art.SATZ, "belohnung", "tage"),
    // Die Laufzeit ist um, der Takt schloss noch nicht [A26] - statt "noch 0 Tage annehmbar".
    DIENST_UM_ERKLAERUNG("auftrag.menue.dienst.erklaerung-um", Art.SATZ, "belohnung"),
    EIGENER_DIENST_NAME("auftrag.menue.eigener-dienst.name", Art.SATZ, "text"),
    EIGENER_DIENST_ERKLAERUNG("auftrag.menue.eigener-dienst.erklaerung", Art.SATZ, "rest",
            "tage"),
    // Die Laufzeit des eigenen Dienstes ist um, der Takt schloss noch nicht [A27] - statt
    // "noch 0 Tage".
    EIGENER_DIENST_UM_ERKLAERUNG("auftrag.menue.eigener-dienst.erklaerung-um", Art.SATZ,
            "rest"),
    ANNEHMEN_NAME("auftrag.menue.annehmen.name", Art.SATZ),
    ANNEHMEN_ERKLAERUNG("auftrag.menue.annehmen.erklaerung", Art.SATZ, "belohnung"),
    // Die Ja-Seite des Annehmens nennt die Fertig-Frist [A26]: {tage} - bis dahin fertig melden.
    ANNEHMEN_FRIST_ERKLAERUNG("auftrag.menue.annehmen.erklaerung-frist", Art.SATZ, "belohnung",
            "tage"),
    // Meine Auftraege [A25]: die laufenden Dienste des Spielers, je Rolle und Zustand ein Satz.
    MEINE_NAME("auftrag.menue.meine.name", Art.SATZ),
    MEINE_ERKLAERUNG("auftrag.menue.meine.erklaerung", Art.SATZ),
    MEINE_LEER_NAME("auftrag.menue.meine-leer.name", Art.SATZ),
    MEINE_LEER_ERKLAERUNG("auftrag.menue.meine-leer.erklaerung", Art.SATZ),
    MEIN_ANGENOMMEN("auftrag.menue.mein.angenommen", Art.SATZ, "belohnung", "tage"),
    MEIN_ANGENOMMEN_GEBER("auftrag.menue.mein.angenommen-geber", Art.SATZ, "tage"),
    // Die Frist ist um, der Takt schloss noch nicht [A26] - eigener Satz statt "noch 0 Tage".
    MEIN_ANGENOMMEN_UM("auftrag.menue.mein.angenommen-um", Art.SATZ, "belohnung"),
    MEIN_ANGENOMMEN_GEBER_UM("auftrag.menue.mein.angenommen-geber-um", Art.SATZ),
    MEIN_FERTIG("auftrag.menue.mein.fertig", Art.SATZ, "belohnung", "tage"),
    // Die Abnahmefrist ist um, der Takt nahm noch nicht ab - eigener Satz statt "noch 0 Tage".
    MEIN_FERTIG_HEUTE("auftrag.menue.mein.fertig-heute", Art.SATZ, "belohnung"),
    MEIN_FERTIG_NEHMER("auftrag.menue.mein.fertig-nehmer", Art.SATZ, "belohnung"),
    MEIN_STREIT("auftrag.menue.mein.streit", Art.SATZ),
    FERTIG_NAME("auftrag.menue.fertig.name", Art.SATZ),
    FERTIG_ERKLAERUNG("auftrag.menue.fertig.erklaerung", Art.SATZ, "belohnung"),
    ABNEHMEN_NAME("auftrag.menue.abnehmen.name", Art.SATZ),
    ABNEHMEN_ERKLAERUNG("auftrag.menue.abnehmen.erklaerung", Art.SATZ, "belohnung"),
    // Ablehnen [A25]: der Grund kommt per Fenster, Pflicht.
    ABLEHNEN_NAME("auftrag.menue.ablehnen.name", Art.SATZ),
    ABLEHNEN_ERKLAERUNG("auftrag.menue.ablehnen.erklaerung", Art.SATZ),
    // Ein fremder Auftrag.
    LIEFERN_NAME("auftrag.menue.liefern.name", Art.SATZ, "offen"),
    LIEFERN_ERKLAERUNG("auftrag.menue.liefern.erklaerung", Art.SATZ, "belohnung"),
    TEXT_ERKLAERUNG("auftrag.menue.text.erklaerung", Art.SATZ, "text"),
    // Die Ja-Seiten.
    BESTAETIGUNG_NAME("auftrag.menue.bestaetigung.name", Art.SATZ, "menge", "ware"),
    BESTAETIGUNG_ERKLAERUNG("auftrag.menue.bestaetigung.erklaerung", Art.SATZ, "belohnung",
            "gebuehr", "tage"),
    TEXT_NAME("auftrag.menue.text.name", Art.SATZ),
    // Ja ohne Preis [A26, Pruefer 24]: annehmen, fertig melden, abnehmen bezahlen nichts.
    JA_NAME("auftrag.menue.ja.name", Art.SATZ),
    JA_ERKLAERUNG("auftrag.menue.ja.erklaerung", Art.SATZ),
    ZURUECKZIEHEN_NAME("auftrag.menue.zurueckziehen.name", Art.SATZ, "menge", "ware"),
    ZURUECKZIEHEN_ERKLAERUNG("auftrag.menue.zurueckziehen.erklaerung", Art.SATZ, "rest"),

    // Die Eingabefenster.
    EINGABE_TITEL("auftrag.eingabe.titel", Art.SATZ),
    EINGABE_WARE("auftrag.eingabe.ware", Art.SATZ),
    EINGABE_MENGE("auftrag.eingabe.menge", Art.SATZ, "ware"),
    EINGABE_BELOHNUNG("auftrag.eingabe.belohnung", Art.SATZ, "mindestens"),
    EINGABE_TEXT("auftrag.eingabe.text", Art.SATZ, "laenge"),
    EINGABE_DIENST_TEXT("auftrag.eingabe.dienst-text", Art.SATZ, "laenge"),
    // Der Grund des Ablehnens [A25].
    EINGABE_ABLEHNEN_TITEL("auftrag.eingabe.ablehnen-titel", Art.SATZ),
    EINGABE_GRUND("auftrag.eingabe.grund", Art.SATZ, "laenge"),

    // Die Antworten im Chat.
    EINGESTELLT("auftrag.eingestellt", Art.SATZ, "nr", "preis"),
    GELIEFERT("auftrag.geliefert", Art.SATZ, "menge", "belohnung"),
    // Einen Dienst angenommen [A24]; ungewiss: vielleicht angenommen (Speicher warf).
    ANGENOMMEN("auftrag.angenommen", Art.SATZ, "nr", "belohnung"),
    ANNEHMEN_UNGEWISS("auftrag.annehmen-ungewiss", Art.SATZ, "nr"),
    // Der Dienstweg [A25]: fertig gemeldet, abgenommen; ungewiss (beide Taten) und abgelaufen.
    FERTIG_GEMELDET("auftrag.fertig-gemeldet", Art.SATZ, "nr"),
    ABGENOMMEN("auftrag.abgenommen", Art.SATZ, "nr", "betrag"),
    DIENST_UNGEWISS("auftrag.dienst-ungewiss", Art.SATZ, "nr"),
    ABGELEHNT("auftrag.abgelehnt", Art.SATZ, "nr"),
    // Live an den anwesenden Geber [A25]; der Nehmer hoert NEHMER_ABGENOMMEN.
    // Live an den anwesenden Geber, wenn jemand seinen Dienst annimmt [A26] - keine Marke.
    AN_GEBER_ANGENOMMEN("auftrag.an-geber.angenommen", Art.SATZ, "nr"),
    AN_GEBER_FERTIG("auftrag.an-geber.fertig", Art.SATZ, "nr", "tage"),
    AN_GEBER_GELIEFERT("auftrag.an-geber.geliefert", Art.SATZ, "menge", "nr"),
    AN_GEBER_ABGELAUFEN("auftrag.an-geber.abgelaufen", Art.SATZ, "nr", "betrag"),
    // Beim Beitritt fuer den abwesenden Geber [A10]; ab Auftragmenue.SAMMEL_AB die Sammelzeile.
    BEITRITT_GELIEFERT("auftrag.an-geber.beitritt-geliefert", Art.SATZ, "nr", "geliefert",
            "menge"),
    BEITRITT_ABGELAUFEN("auftrag.an-geber.beitritt-abgelaufen", Art.SATZ, "nr", "geliefert",
            "menge"),
    BEITRITT_SAMMEL("auftrag.an-geber.beitritt-sammel", Art.SATZ, "anzahl"),
    // Ein Dienst beim Beitritt des Gebers [A15]: {tage} aus Auftragsbuch.abnahmeBis; 0 = Frist um.
    BEITRITT_FERTIG("auftrag.an-geber.beitritt-fertig", Art.SATZ, "nr", "tage"),
    BEITRITT_FERTIG_HEUTE("auftrag.an-geber.beitritt-fertig-heute", Art.SATZ, "nr"),
    BEITRITT_ABGENOMMEN("auftrag.an-geber.beitritt-abgenommen", Art.SATZ, "nr", "betrag"),
    BEITRITT_ENTSCHIEDEN("auftrag.an-geber.beitritt-entschieden", Art.SATZ, "nr", "betrag"),
    BEITRITT_ENTSCHIEDEN_NICHTS("auftrag.an-geber.beitritt-entschieden-nichts", Art.SATZ,
            "nr"),
    BEITRITT_DIENST("auftrag.an-geber.beitritt-dienst", Art.SATZ, "nr"),
    // Ein abgelaufener Dienst beim Beitritt des Gebers [A17]: kein geliefert/menge.
    BEITRITT_DIENST_ABGELAUFEN("auftrag.an-geber.beitritt-dienst-abgelaufen", Art.SATZ, "nr"),
    // Das Team hat den Auftrag entfernt [A21]: {grund} aus dem Vermerk, kein {betrag} (rest 0).
    BEITRITT_ENTFERNT("auftrag.an-geber.beitritt-entfernt", Art.SATZ, "nr", "grund"),
    // Dasselbe, wenn schon Ware kam [A23]: {stueck} > 0 - die gelieferte Zahl; bei 0 der Satz oben.
    BEITRITT_ENTFERNT_WARE("auftrag.an-geber.beitritt-entfernt-ware", Art.SATZ, "nr", "grund",
            "stueck"),
    // Beim Beitritt des Nehmers eines Dienstes [A15]; ab Auftragmenue.SAMMEL_AB die Sammelzeile.
    NEHMER_ABGENOMMEN("auftrag.an-nehmer.abgenommen", Art.SATZ, "nr", "betrag"),
    NEHMER_STREIT("auftrag.an-nehmer.streit", Art.SATZ, "nr"),
    NEHMER_ENTSCHIEDEN("auftrag.an-nehmer.entschieden", Art.SATZ, "nr", "betrag"),
    NEHMER_ENTSCHIEDEN_NICHTS("auftrag.an-nehmer.entschieden-nichts", Art.SATZ, "nr"),
    NEHMER_ABGELAUFEN("auftrag.an-nehmer.abgelaufen", Art.SATZ, "nr"),
    NEHMER_SONST("auftrag.an-nehmer.sonst", Art.SATZ, "nr"),
    NEHMER_ENTFERNT("auftrag.an-nehmer.entfernt", Art.SATZ, "nr", "grund"),
    NEHMER_BEITRITT_ENTFERNT("auftrag.an-nehmer.beitritt-entfernt", Art.SATZ, "nr", "grund"),
    NEHMER_SAMMEL("auftrag.an-nehmer.sammel", Art.SATZ, "anzahl"),
    ZURUECKGEZOGEN("auftrag.zurueckgezogen", Art.SATZ, "betrag"),
    // An den anwesenden Geber, wenn das Team seinen Auftrag entfernt [A21].
    ENTFERNT("auftrag.entfernt", Art.SATZ, "nr", "grund", "betrag"),
    // Dasselbe, wenn schon Ware kam [A23]: {stueck} > 0; bei 0 der Satz oben.
    ENTFERNT_WARE("auftrag.entfernt-ware", Art.SATZ, "nr", "grund", "betrag", "stueck"),
    WARE_IM_FACH("auftrag.ware-im-fach", Art.SATZ),
    UNGEWISS("auftrag.ungewiss", Art.SATZ),
    AUS("auftrag.absage.aus", Art.SATZ),
    UNGUELTIG("auftrag.absage.ungueltig", Art.SATZ),
    ZU_KLEIN("auftrag.absage.zu-klein", Art.SATZ, "mindestens"),
    HOECHSTZAHL("auftrag.absage.hoechstzahl", Art.SATZ, "zahl"),
    // Dieselbe Absage bei der Grenze 1 [Pruefer 28] - nicht "1 offene Auftraege".
    HOECHSTZAHL_EINS("auftrag.absage.hoechstzahl-eins", Art.SATZ),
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
    DIENST_OHNE_TEXT("auftrag.absage.dienst-ohne-text", Art.SATZ),
    // ABGELAUFEN auf den Dienstwegen (annehmen, fertig melden) [A25] - ohne Ware-Wortlaut.
    DIENST_ABGELAUFEN("auftrag.absage.dienst-abgelaufen", Art.SATZ),
    // Ablehnen nach dem Ende der Abnahmefrist [A26]: der Dienst gilt als abgenommen.
    ABNAHMEFRIST_UM("auftrag.absage.abnahmefrist-um", Art.SATZ),
    // Annehmen ueber der Grenze je Nehmer [A26]: {zahl} = hoechstens-angenommen-je-spieler.
    DIENST_HOECHSTZAHL("auftrag.absage.dienst-hoechstzahl", Art.SATZ, "zahl"),
    // Dieselbe Absage bei Grenze 1 [A28] - nicht "1 angenommene Dienste".
    DIENST_HOECHSTZAHL_EINS("auftrag.absage.dienst-hoechstzahl-eins", Art.SATZ),
    // Ablehnen ohne (brauchbaren) Grund [A25] - danach kommt das Fenster wieder.
    OHNE_GRUND("auftrag.absage.ohne-grund", Art.SATZ),
    // Die Auftragstafel am Kontorschreiber [A27]: Kopf, leer, je Auftrag eine Zeile.
    TAFEL_KOPF("auftrag.tafel.kopf", Art.SATZ),
    TAFEL_LEER("auftrag.tafel.leer", Art.SATZ),
    TAFEL_WARE("auftrag.tafel.ware", Art.SATZ, "menge", "ware", "belohnung"),
    TAFEL_DIENST("auftrag.tafel.dienst", Art.SATZ, "text", "belohnung"),

    // Das Team-Werkzeug /auftrag [A13]: Streit um Dienstauftraege.
    SCHLICHTEN_KEIN_RECHT("auftrag.schlichten.kein-recht", Art.SATZ),
    SCHLICHTEN_NUTZUNG("auftrag.schlichten.nutzung", Art.SATZ),
    SCHLICHTEN_LEER("auftrag.schlichten.leer", Art.SATZ),
    SCHLICHTEN_FALL("auftrag.schlichten.fall", Art.SATZ, "nr", "geber", "nehmer", "betrag",
            "grund"),
    SCHLICHTEN_ENTSCHIEDEN("auftrag.schlichten.entschieden", Art.SATZ, "nr", "nehmer", "geber"),
    SCHLICHTEN_KEIN_STREIT("auftrag.schlichten.kein-streit", Art.SATZ),
    // Streit in eigener Sache [A15, Pruefer 14].
    SCHLICHTEN_SELBST("auftrag.schlichten.selbst", Art.SATZ),
    SCHLICHTEN_UNGUELTIG("auftrag.schlichten.ungueltig", Art.SATZ),
    SCHLICHTEN_GESTOERT("auftrag.schlichten.gestoert", Art.SATZ),
    // /auftrag entfernen <nr> <grund> [A21]: nur aus offen; sonst der wahre Weg.
    SCHLICHTEN_NUTZUNG_ENTFERNEN("auftrag.schlichten.nutzung-entfernen", Art.SATZ),
    SCHLICHTEN_ENTFERNT("auftrag.schlichten.entfernt", Art.SATZ, "nr", "betrag"),
    SCHLICHTEN_ENTFERNEN_STREIT("auftrag.schlichten.entfernen-streit", Art.SATZ, "nr"),
    SCHLICHTEN_ENTFERNEN_ARBEITET("auftrag.schlichten.entfernen-arbeitet", Art.SATZ, "nr"),
    SCHLICHTEN_ENTFERNEN_ZU("auftrag.schlichten.entfernen-zu", Art.SATZ, "nr"),
    SCHLICHTEN_ENTFERNEN_VERALTET("auftrag.schlichten.entfernen-veraltet", Art.SATZ, "nr"),
    SCHLICHTEN_ENTFERNEN_UNGUELTIG("auftrag.schlichten.entfernen-ungueltig", Art.SATZ),
    SCHLICHTEN_ENTFERNEN_SELBST("auftrag.schlichten.entfernen-selbst", Art.SATZ, "nr"),
    // Der Zug meldet ungewiss [A23]: eigener Team-Satz, nicht auftrag.ungewiss (Spieler-Wege).
    SCHLICHTEN_ENTFERNEN_UNGEWISS("auftrag.schlichten.entfernen-ungewiss", Art.SATZ, "nr"),
    // /auftrag entscheiden, der Zug meldet ungewiss [A25, Merge-23-Offen]: Team-Satz.
    SCHLICHTEN_ENTSCHEIDEN_UNGEWISS("auftrag.schlichten.entscheiden-ungewiss", Art.SATZ, "nr");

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
