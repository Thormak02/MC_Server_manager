package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze der Drachenfluege [11.12.2026, E40] - das Menue des Drachenwarts (Figur mit
 * {@code menue: drachenflug}), die Absagen und Start und Landung. {@code {preis}} ist fertig
 * gesetzt (Mark bzw. Goldmark), {@code {ziel}} der Name der Route.
 */
enum DrachenSatz implements Satz {

    GESTOERT("drachenflug.gestoert", Art.SATZ),
    AUS("drachenflug.aus", Art.SATZ),

    // Das Menue.
    MENUE_TITEL("drachenflug.menue.titel", Art.SATZ),
    MENUE_FREI_NAME("drachenflug.menue.freischalten.name", Art.SATZ, "preis"),
    MENUE_FREI_ERKLAERUNG("drachenflug.menue.freischalten.erklaerung", Art.SATZ),
    MENUE_FREI_JA_NAME("drachenflug.menue.freischalten-ja.name", Art.SATZ, "preis"),
    MENUE_FREI_JA_ERKLAERUNG("drachenflug.menue.freischalten-ja.erklaerung", Art.SATZ),
    MENUE_ROUTE_NAME("drachenflug.menue.route.name", Art.SATZ, "ziel", "preis"),
    MENUE_ROUTE_ERKLAERUNG("drachenflug.menue.route.erklaerung", Art.SATZ, "sekunden"),
    MENUE_FLUG_JA_NAME("drachenflug.menue.flug-ja.name", Art.SATZ, "ziel", "preis"),
    MENUE_FLUG_JA_ERKLAERUNG("drachenflug.menue.flug-ja.erklaerung", Art.SATZ),
    MENUE_KEINE_NAME("drachenflug.menue.keine.name", Art.SATZ),
    MENUE_KEINE_ERKLAERUNG("drachenflug.menue.keine.erklaerung", Art.SATZ),

    // Die Freischaltung.
    FREIGESCHALTET("drachenflug.freigeschaltet", Art.SATZ, "preis"),
    NEUES_ANGEBOT("drachenflug.absage.neues-angebot", Art.SATZ, "preis"),
    STEUERSCHULD("drachenflug.absage.steuerschuld", Art.SATZ),
    ZU_WENIG_GOLDMARK("drachenflug.absage.zu-wenig-goldmark", Art.SATZ, "preis"),

    // Die Riegel vor dem Flug (die der Reise sagt die Reise selbst).
    FERN("drachenflug.absage.fern", Art.SATZ, "reichweite"),
    GESPERRT("drachenflug.absage.gesperrt", Art.SATZ),
    KAMPF("drachenflug.absage.kampf", Art.SATZ, "sekunden"),
    SCHON_IM_FLUG("drachenflug.absage.schon-im-flug", Art.SATZ),
    VOLL("drachenflug.absage.voll", Art.SATZ),
    RENNEN("drachenflug.absage.rennen", Art.SATZ),
    FALSCHE_WELT("drachenflug.absage.falsche-welt", Art.SATZ),

    // Der Flug.
    START("drachenflug.start", Art.SATZ, "ziel", "sekunden"),
    GELANDET("drachenflug.gelandet", Art.SATZ, "ziel"),
    NOTLANDUNG("drachenflug.notlandung", Art.SATZ, "ziel");

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    DrachenSatz(String pfad, Art art, String... platzhalter) {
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
