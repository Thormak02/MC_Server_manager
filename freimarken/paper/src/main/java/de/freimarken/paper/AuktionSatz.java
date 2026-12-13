package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze der einfachen Auktion [12.12.2026, H44b]: {@code /auktion}, das Menue beim
 * Auktionator und je Ausgang des {@code Auktionshaus} ein eigener Satz (Weichen in
 * {@link AuktionBefehle}). UNGEWISS sagt immer "unklar", nie "nichts gebucht"; ABGELEGT sagt,
 * dass die Ware im Abholfach liegt. Die Steuerschuld hat einen eigenen Satz: Sie sperrt hier
 * keinen Kauf beim Bund, sondern Einstellen und Bieten. {@code {nr}} ist die kurze Auktionsnummer, Betraege
 * kommen fertig in Mark.
 */
enum AuktionSatz implements Satz {

    // /auktion - Stand und Liste.
    NUTZUNG("auktion.nutzung", Art.SATZ),
    NUR_SPIELER("auktion.nur-spieler", Art.SATZ),
    GESTOERT("auktion.gestoert", Art.SATZ),
    STEUERSCHULD("auktion.steuerschuld", Art.SATZ),
    STAND_EIGENE("auktion.stand.eigene", Art.SATZ),
    STAND_GEBOTE("auktion.stand.gebote", Art.SATZ),
    STAND_LEER("auktion.stand.leer", Art.SATZ),
    LISTE_KOPF("auktion.liste.kopf", Art.SATZ, "seite"),
    LISTE_LEER("auktion.liste.leer", Art.SATZ),
    ZEILE("auktion.zeile", Art.SATZ, "nr", "ware", "gebot", "naechstes", "stunden"),
    ZEILE_SOFORT("auktion.zeile-sofort", Art.SATZ, "nr", "ware", "gebot", "naechstes",
            "stunden", "sofort"),
    UNBEKANNT("auktion.unbekannt", Art.SATZ, "nr"),
    AUS("auktion.aus", Art.SATZ),

    // Einstellen.
    LEERE_HAND("auktion.einstellen.leere-hand", Art.SATZ),
    NICHT_NEHMBAR("auktion.einstellen.nicht-nehmbar", Art.SATZ),
    EINGESTELLT("auktion.einstellen.eingestellt", Art.SATZ, "nr", "ware", "start",
            "stunden", "gebuehr"),
    VERBOTEN("auktion.einstellen.verboten", Art.SATZ, "ware"),
    LAUFZEIT("auktion.einstellen.laufzeit", Art.SATZ, "laufzeiten"),
    STARTGEBOT("auktion.einstellen.startgebot", Art.SATZ, "mindestens"),
    SOFORTKAUF("auktion.einstellen.sofortkauf", Art.SATZ),
    SOFORTKAUF_AUS("auktion.einstellen.sofortkauf-aus", Art.SATZ),
    ZU_VIELE("auktion.einstellen.zu-viele", Art.SATZ, "hoechstens"),
    EINSTELLGEBUEHR_FEHLT("auktion.einstellen.nicht-gedeckt", Art.SATZ, "gebuehr"),
    ABGELEGT("auktion.einstellen.abgelegt", Art.SATZ, "ware"),
    NICHT_EINGESTELLT("auktion.einstellen.gestoert", Art.SATZ),
    EINSTELLEN_UNGEWISS("auktion.einstellen.ungewiss", Art.SATZ, "ware"),

    // Bieten.
    GEBOTEN("auktion.bieten.geboten", Art.SATZ, "nr", "ware", "gebot"),
    SOFORT_GEKAUFT("auktion.bieten.sofort-gekauft", Art.SATZ, "nr", "ware", "preis"),
    VORBEI("auktion.bieten.vorbei", Art.SATZ, "nr"),
    EIGENE("auktion.bieten.eigene", Art.SATZ),
    ZWEITKONTO("auktion.bieten.zweitkonto", Art.SATZ),
    SCHON_HOECHSTER("auktion.bieten.schon-hoechster", Art.SATZ),
    ZU_NIEDRIG("auktion.bieten.zu-niedrig", Art.SATZ, "mindestens"),
    GEBOT_NICHT_GEDECKT("auktion.bieten.nicht-gedeckt", Art.SATZ, "gebot"),
    VERALTET("auktion.bieten.veraltet", Art.SATZ),
    NICHT_GEBOTEN("auktion.bieten.gestoert", Art.SATZ),
    BIETEN_UNGEWISS("auktion.bieten.ungewiss", Art.SATZ, "nr"),
    UEBERBOTEN("auktion.bieten.ueberboten", Art.SATZ, "ware", "gebot"),

    // Zurueckziehen.
    ZURUECKGEZOGEN("auktion.rueckzug.zurueckgezogen", Art.SATZ, "nr", "ware"),
    FREMD("auktion.rueckzug.fremd", Art.SATZ),
    HAT_GEBOT("auktion.rueckzug.hat-gebot", Art.SATZ),
    NICHT_ZURUECKGEZOGEN("auktion.rueckzug.gestoert", Art.SATZ),
    RUECKZUG_UNGEWISS("auktion.rueckzug.ungewiss", Art.SATZ, "nr"),

    // Das Ende - an den, der online ist.
    ENDE_VERKAUFT("auktion.ende.verkauft", Art.SATZ, "ware", "gebot", "gebuehr"),
    ENDE_GEWONNEN("auktion.ende.gewonnen", Art.SATZ, "ware", "gebot"),
    ENDE_ZURUECK("auktion.ende.zurueck", Art.SATZ, "ware"),

    // Das Menue beim Auktionator.
    MENUE_TITEL("auktion.menue.titel", Art.SATZ),
    MENUE_AUKTION_NAME("auktion.menue.auktion.name", Art.SATZ, "ware"),
    MENUE_AUKTION_ERKLAERUNG("auktion.menue.auktion.erklaerung", Art.SATZ, "nr", "gebot",
            "naechstes", "stunden"),
    MENUE_AUKTION_SOFORT_ERKLAERUNG("auktion.menue.auktion.erklaerung-sofort", Art.SATZ, "nr",
            "gebot", "naechstes", "stunden", "sofort"),
    MENUE_LEER_NAME("auktion.menue.leer.name", Art.SATZ),
    MENUE_LEER_ERKLAERUNG("auktion.menue.leer.erklaerung", Art.SATZ),
    MENUE_LAUFEND_NAME("auktion.menue.laufend.name", Art.SATZ),
    MENUE_LAUFEND_ERKLAERUNG("auktion.menue.laufend.erklaerung", Art.SATZ),
    MENUE_EIGENE_NAME("auktion.menue.eigene.name", Art.SATZ),
    MENUE_EIGENE_ERKLAERUNG("auktion.menue.eigene.erklaerung", Art.SATZ),
    MENUE_GEBOTE_NAME("auktion.menue.gebote.name", Art.SATZ),
    MENUE_GEBOTE_ERKLAERUNG("auktion.menue.gebote.erklaerung", Art.SATZ),
    MENUE_EINSTELLEN_NAME("auktion.menue.einstellen.name", Art.SATZ, "stunden"),
    MENUE_EINSTELLEN_ERKLAERUNG("auktion.menue.einstellen.erklaerung", Art.SATZ, "gebuehr"),
    MENUE_ABHOLEN_NAME("auktion.menue.abholen.name", Art.SATZ),
    MENUE_ABHOLEN_ERKLAERUNG("auktion.menue.abholen.erklaerung", Art.SATZ),
    MENUE_BIETEN_NAME("auktion.menue.bieten.name", Art.SATZ, "gebot"),
    MENUE_BIETEN_ERKLAERUNG("auktion.menue.bieten.erklaerung", Art.SATZ, "ware"),
    MENUE_SOFORT_NAME("auktion.menue.sofort.name", Art.SATZ, "sofort"),
    MENUE_SOFORT_ERKLAERUNG("auktion.menue.sofort.erklaerung", Art.SATZ, "ware"),
    MENUE_RUECKZUG_NAME("auktion.menue.rueckzug.name", Art.SATZ),
    MENUE_RUECKZUG_ERKLAERUNG("auktion.menue.rueckzug.erklaerung", Art.SATZ, "ware"),
    MENUE_WEITER_NAME("auktion.menue.weiter.name", Art.SATZ),
    MENUE_VORHER_NAME("auktion.menue.vorher.name", Art.SATZ),
    MENUE_ZURUECK_NAME("auktion.menue.zurueck.name", Art.SATZ),
    MENUE_BLAETTERN_ERKLAERUNG("auktion.menue.blaettern.erklaerung", Art.SATZ),

    // Die Eingabe des Startgebots.
    EINGABE_TITEL("auktion.eingabe.titel", Art.SATZ),
    EINGABE_PREIS("auktion.eingabe.preis", Art.SATZ, "mindestens", "stunden");

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    AuktionSatz(String pfad, Art art, String... platzhalter) {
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
