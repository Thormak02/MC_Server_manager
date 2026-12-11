package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze der Verbrauchsware [10.12.2026, A31, A7 Stufe 2]: {@code /vorrat}, das
 * Vorratsmenue im Muenzhaus und je Bescheid des {@code Vorratskauf} eine Antwort (Weiche:
 * {@link VorratBefehle#satz}). Die Steuerschuld sagt der vorhandene
 * {@link MarkSatz#STEUERSCHULD_KAUF}. Alle Preise in Goldmark.
 */
enum VorratSatz implements Satz {

    // Die Namen der Waren - eingesetzt, darum Art.WORT ohne Farbtag.
    WARE_FEUERWERKSKISTE("vorrat.ware.feuerwerkskiste", Art.WORT),
    WARE_AUSRUF("vorrat.ware.ausruf", Art.WORT),
    WARE_KONFETTI("vorrat.ware.konfetti", Art.WORT),

    // /vorrat - der Stand.
    STAND_KOPF("vorrat.stand.kopf", Art.SATZ),
    STAND_ZEILE("vorrat.stand.zeile", Art.SATZ, "ware", "ladungen"),
    NUTZUNG("vorrat.nutzung", Art.SATZ),
    NUR_SPIELER("vorrat.nur-spieler", Art.SATZ),
    UNBEKANNT("vorrat.unbekannt", Art.SATZ, "ware"),
    GESTOERT("vorrat.gestoert", Art.SATZ),

    // Der Kauf.
    ANGEBOT("vorrat.kauf.angebot", Art.SATZ, "ware", "posten", "ladungen", "preis",
            "bestand"),
    GEKAUFT("vorrat.kauf.gekauft", Art.SATZ, "ware", "ladungen", "preis", "bestand"),
    AUS("vorrat.kauf.aus", Art.SATZ),
    WARE_AUS("vorrat.kauf.ware-aus", Art.SATZ, "ware"),
    NEUES_ANGEBOT("vorrat.kauf.neues-angebot", Art.SATZ, "ware", "ladungen", "preis"),
    UEBER_HOECHSTVORRAT("vorrat.kauf.ueber-hoechstvorrat", Art.SATZ, "ware", "bestand",
            "hoechstens"),
    ZU_WENIG_GOLDMARK("vorrat.kauf.zu-wenig", Art.SATZ, "ware", "preis"),
    UNGEWISS("vorrat.kauf.ungewiss", Art.SATZ, "ware"),

    // Die Feuerwerkskiste.
    FEUERWERK_HIER_NICHT("vorrat.feuerwerk.hier-nicht", Art.SATZ),
    FEUERWERK_KEINE_LADUNG("vorrat.feuerwerk.keine-ladung", Art.SATZ),
    FEUERWERK_GEZUENDET("vorrat.feuerwerk.gezuendet", Art.SATZ),
    FEUERWERK_VERSAGT("vorrat.feuerwerk.versagt", Art.SATZ),

    // Der Ausruf [A32].
    AUSRUF_ZEILE("vorrat.ausruf.zeile", Art.SATZ, "name", "text"),
    AUSRUF_GESENDET("vorrat.ausruf.gesendet", Art.SATZ),
    AUSRUF_VERSAGT("vorrat.ausruf.versagt", Art.SATZ),
    AUSRUF_UNBRAUCHBAR("vorrat.ausruf.unbrauchbar", Art.SATZ, "laenge"),
    AUSRUF_ZU_FRUEH("vorrat.ausruf.zu-frueh", Art.SATZ, "sekunden"),
    AUSRUF_KEINE_LADUNG("vorrat.ausruf.keine-ladung", Art.SATZ),
    AUSRUF_EINGABE_TITEL("vorrat.ausruf.eingabe.titel", Art.SATZ),
    AUSRUF_EINGABE_TEXT("vorrat.ausruf.eingabe.text", Art.SATZ, "laenge"),

    // Das Konfetti [A33] - der Schalter je Spieler, fuer den Stand und nach dem Schalten.
    KONFETTI_AN("vorrat.konfetti.an", Art.SATZ),
    KONFETTI_AUS("vorrat.konfetti.aus", Art.SATZ),

    // Das Menue im Muenzhaus.
    MENUE_TITEL("vorrat.menue.titel", Art.SATZ),
    MENUE_WARE_NAME("vorrat.menue.ware.name", Art.SATZ, "ware"),
    MENUE_WARE_ERKLAERUNG("vorrat.menue.ware.erklaerung", Art.SATZ, "ladungen", "preis",
            "bestand"),
    MENUE_WARE_AUS_ERKLAERUNG("vorrat.menue.ware.erklaerung-aus", Art.SATZ, "bestand"),
    MENUE_FEUERWERK_NAME("vorrat.menue.feuerwerk.name", Art.SATZ),
    MENUE_FEUERWERK_ERKLAERUNG("vorrat.menue.feuerwerk.erklaerung", Art.SATZ, "bestand"),
    MENUE_AUSRUF_NAME("vorrat.menue.ausruf.name", Art.SATZ),
    MENUE_AUSRUF_ERKLAERUNG("vorrat.menue.ausruf.erklaerung", Art.SATZ, "bestand"),
    MENUE_KONFETTI_AN_NAME("vorrat.menue.konfetti.an.name", Art.SATZ),
    MENUE_KONFETTI_AN_ERKLAERUNG("vorrat.menue.konfetti.an.erklaerung", Art.SATZ, "bestand"),
    MENUE_KONFETTI_AUS_NAME("vorrat.menue.konfetti.aus.name", Art.SATZ),
    MENUE_KONFETTI_AUS_ERKLAERUNG("vorrat.menue.konfetti.aus.erklaerung", Art.SATZ,
            "bestand"),
    MENUE_JA_NAME("vorrat.menue.ja.name", Art.SATZ, "ware", "preis"),
    MENUE_JA_ERKLAERUNG("vorrat.menue.ja.erklaerung", Art.SATZ, "ladungen"),
    MENUE_ZURUECK_NAME("vorrat.menue.zurueck.name", Art.SATZ),
    MENUE_ZURUECK_ERKLAERUNG("vorrat.menue.zurueck.erklaerung", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    VorratSatz(String pfad, Art art, String... platzhalter) {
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
