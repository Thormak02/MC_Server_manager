package de.freimarken.paper;

import java.util.Set;

/** Die Saetze der Gegner [12.12.2026, Q45] - Bereich {@code gegner} der Sprachdatei. */
enum GegnerSatz implements Satz {
    ANKUENDIGUNG("gegner.ankuendigung", Art.SATZ, "name"),
    SIEG("gegner.sieg", Art.SATZ, "name", "mark"),
    SIEG_OHNE_GELD("gegner.sieg-ohne-geld", Art.SATZ, "name"),
    RUECKZUG("gegner.rueckzug", Art.SATZ, "name"),
    LEINE("gegner.leine", Art.SATZ, "name"),
    NETZ("gegner.netz", Art.SATZ, "rest"),
    NETZ_AUS("gegner.netz-aus", Art.SATZ),
    BEUTE_VOLL("gegner.beute-voll", Art.SATZ),
    BEUTE_BODEN("gegner.beute-boden", Art.SATZ),
    TITEL_NEU("gegner.titel-neu", Art.SATZ, "siege"),
    LOCKMITTEL_VORLAUF("gegner.lockmittel.vorlauf", Art.SATZ, "name", "sekunden"),
    LOCKMITTEL_ORT("gegner.lockmittel.ort", Art.SATZ),
    LOCKMITTEL_WELT("gegner.lockmittel.welt", Art.SATZ),
    LOCKMITTEL_VOLL("gegner.lockmittel.voll", Art.SATZ),
    LOCKMITTEL_INSELSTUFE("gegner.lockmittel.inselstufe", Art.SATZ, "stufe"),
    LOCKMITTEL_STOERUNG("gegner.lockmittel.stoerung", Art.SATZ),
    LOCKMITTEL_LAEUFT("gegner.lockmittel.laeuft", Art.SATZ),
    // Der Lockmittel-Haendler und /lockmittel [Q45 G3].
    HAENDLER_ZEILE("gegner.haendler.zeile", Art.SATZ, "name", "gegner", "art", "preis"),
    HAENDLER_HINWEIS("gegner.haendler.hinweis", Art.SATZ),
    HAENDLER_LEER("gegner.haendler.leer", Art.SATZ),
    HAENDLER_UNBEKANNT("gegner.haendler.unbekannt", Art.SATZ, "art"),
    HAENDLER_PREIS("gegner.haendler.preis", Art.SATZ, "preis"),
    HAENDLER_PLATZ("gegner.haendler.platz", Art.SATZ),
    HAENDLER_GELD("gegner.haendler.geld", Art.SATZ, "preis"),
    HAENDLER_UNGEWISS("gegner.haendler.ungewiss", Art.SATZ),
    HAENDLER_STOERUNG("gegner.haendler.stoerung", Art.SATZ),
    HAENDLER_GEKAUFT("gegner.haendler.gekauft", Art.SATZ, "name", "preis"),
    MENUE_TITEL("gegner.menue.titel", Art.SATZ),
    MENUE_ART_NAME("gegner.menue.art.name", Art.SATZ, "name"),
    MENUE_ART_ERKLAERUNG("gegner.menue.art.erklaerung", Art.SATZ, "gegner", "preis"),
    MENUE_JA_NAME("gegner.menue.ja.name", Art.SATZ, "name"),
    MENUE_JA_ERKLAERUNG("gegner.menue.ja.erklaerung", Art.SATZ, "gegner", "preis"),
    MENUE_ZURUECK_NAME("gegner.menue.zurueck.name", Art.SATZ),
    MENUE_ZURUECK_ERKLAERUNG("gegner.menue.zurueck.erklaerung", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    GegnerSatz(String pfad, Art art, String... platzhalter) {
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
