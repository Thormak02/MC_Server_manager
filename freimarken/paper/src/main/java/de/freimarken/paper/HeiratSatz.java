package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze der Heirat [11.12.2026, B39] - {@code /heirat}, der Pfarrer und der gemeinsame
 * Heimatpunkt. Namen sind die heutigen Namen zur gespeicherten Kennung; {@code {seit}} und
 * {@code {ab}} haben die Form von {@code heirat.zeit-muster}.
 */
enum HeiratSatz implements Satz {

    ZEIT_MUSTER("heirat.zeit-muster", Art.MUSTER),
    NUR_SPIELER("heirat.nur-spieler", Art.SATZ),
    GESTOERT("heirat.gestoert", Art.SATZ),
    AUS("heirat.aus", Art.SATZ),

    // /heirat - der Stand.
    STATUS_LEDIG("heirat.status.ledig", Art.SATZ),
    STATUS_ANTRAG_AN("heirat.status.antrag-an", Art.SATZ, "name"),
    STATUS_ANTRAG_VON("heirat.status.antrag-von", Art.SATZ, "name"),
    STATUS_VERLOBT("heirat.status.verlobt", Art.SATZ, "name"),
    STATUS_VERHEIRATET("heirat.status.verheiratet", Art.SATZ, "name", "seit"),
    STATUS_SCHEIDUNG("heirat.status.scheidung", Art.SATZ, "ab", "preis"),
    STATUS_SCHEIDUNG_PARTNER("heirat.status.scheidung-partner", Art.SATZ, "name", "ab"),

    // Der Antrag.
    // GEZAEHLT nach den Minuten [B39-Behebung]: "1 Minute" ist nicht "2 Minuten".
    ANTRAG_GESTELLT("heirat.antrag.gestellt", Art.GEZAEHLT, "name", "minuten"),
    ANTRAG_ERHALTEN("heirat.antrag.erhalten", Art.GEZAEHLT, "name", "minuten", "preis",
            "anteil"),
    ANTRAG_SELBST("heirat.antrag.selbst", Art.SATZ),
    ANTRAG_NICHT_DA("heirat.antrag.nicht-da", Art.SATZ, "name"),
    ANTRAG_SCHON_VERHEIRATET("heirat.antrag.schon-verheiratet", Art.SATZ),
    ANTRAG_PARTNER_VERHEIRATET("heirat.antrag.partner-verheiratet", Art.SATZ, "name"),
    ANTRAG_SCHON_VERLOBT("heirat.antrag.schon-verlobt", Art.SATZ),
    ANTRAG_PARTNER_VERLOBT("heirat.antrag.partner-verlobt", Art.SATZ, "name"),
    ANTRAG_BELEGT("heirat.antrag.belegt", Art.SATZ, "name"),
    ANTRAG_GEGEN("heirat.antrag.gegen", Art.SATZ, "name"),

    // Annehmen und ablehnen.
    VERLOBT("heirat.verlobt", Art.GEZAEHLT, "name", "minuten", "preis", "anteil"),
    KEIN_ANTRAG("heirat.kein-antrag", Art.SATZ),
    ABGELEHNT("heirat.abgelehnt", Art.SATZ, "name"),
    ABGELEHNT_PARTNER("heirat.abgelehnt-partner", Art.SATZ, "name"),

    // Die Trauung.
    TRAUUNG_ANGEBOT("heirat.trauung.angebot", Art.SATZ, "name", "preis", "anteil"),
    GETRAUT("heirat.trauung.getraut", Art.SATZ, "name"),
    NICHT_VERLOBT("heirat.trauung.nicht-verlobt", Art.SATZ),
    // GEZAEHLT nach den Bloecken; bei anwesend-bloecke 0 gilt nur "online" - eigener Satz.
    PARTNER_FEHLT("heirat.trauung.partner-fehlt", Art.GEZAEHLT, "name", "bloecke"),
    PARTNER_OFFLINE("heirat.trauung.partner-offline", Art.SATZ, "name"),
    // Jeder Zahler bestaetigt seinen eigenen Anteil [B39-Behebung].
    TRAUUNG_WARTET("heirat.trauung.wartet", Art.SATZ, "name", "anteil"),
    TRAUUNG_ZUSAGE_PARTNER("heirat.trauung.zusage-partner", Art.SATZ, "name", "preis",
            "anteil"),
    STEUERSCHULD("heirat.trauung.steuerschuld", Art.SATZ, "name"),
    ZU_WENIG_GELD("heirat.trauung.zu-wenig", Art.SATZ, "name", "betrag"),
    PREIS_GEAENDERT("heirat.trauung.preis-geaendert", Art.SATZ, "anteil"),
    SCHON_VERHEIRATET("heirat.trauung.schon-verheiratet", Art.SATZ),
    UNGEWISS("heirat.trauung.ungewiss", Art.SATZ),
    // Nur beim Pfarrer [41f, Nutzer 12.12.2026] und die Ansage an alle (heirat.ansage).
    TRAUUNG_NUR_BEIM_PFARRER("heirat.trauung.nur-beim-pfarrer", Art.SATZ),
    TRAUUNG_ANSAGE("heirat.trauung.ansage", Art.SATZ, "name", "partner"),

    // Die Scheidung.
    SCHEIDUNG_EINGEREICHT("heirat.scheidung.eingereicht", Art.SATZ, "ab", "preis"),
    SCHEIDUNG_EINGEREICHT_PARTNER("heirat.scheidung.eingereicht-partner", Art.SATZ, "name",
            "ab"),
    NICHT_VERHEIRATET("heirat.scheidung.nicht-verheiratet", Art.SATZ),
    SCHEIDUNG_KEIN_ANTRAG("heirat.scheidung.kein-antrag", Art.SATZ),
    SCHEIDUNG_NICHT_DEIN("heirat.scheidung.nicht-dein", Art.SATZ, "name"),
    SCHEIDUNG_ZURUECK("heirat.scheidung.zurueck", Art.SATZ),
    SCHEIDUNG_ZURUECK_PARTNER("heirat.scheidung.zurueck-partner", Art.SATZ, "name"),
    SCHEIDUNG_ZU_FRUEH("heirat.scheidung.zu-frueh", Art.SATZ, "ab"),
    SCHEIDUNG_ZU_WENIG("heirat.scheidung.zu-wenig", Art.SATZ, "preis"),
    // Steuerschuld sperrt den Vollzug [41f, Nutzer 12.12.2026].
    SCHEIDUNG_STEUERSCHULD("heirat.scheidung.steuerschuld", Art.SATZ),
    SCHEIDUNG_PREIS("heirat.scheidung.preis-geaendert", Art.SATZ, "preis"),
    GESCHIEDEN("heirat.scheidung.geschieden", Art.SATZ, "name", "preis"),
    GESCHIEDEN_PARTNER("heirat.scheidung.geschieden-partner", Art.SATZ, "name"),
    SCHEIDUNG_UNGEWISS("heirat.scheidung.ungewiss", Art.SATZ),

    // Der gemeinsame Heimatpunkt [Block 2].
    HEIM_GESETZT("heirat.heim.gesetzt", Art.SATZ, "name"),
    HEIM_ERSETZT("heirat.heim.ersetzt", Art.SATZ, "name"),
    HEIM_KEINS("heirat.heim.keins", Art.SATZ),
    HEIM_AUFSCHRIFT("heirat.heim.aufschrift", Art.WORT),

    // Beim Beitritt des Partners.
    PARTNER_DA("heirat.partner-da", Art.SATZ, "name"),

    // Das Menue beim Pfarrer.
    MENUE_TITEL("heirat.menue.titel", Art.SATZ),
    MENUE_LEDIG_NAME("heirat.menue.ledig.name", Art.SATZ),
    MENUE_LEDIG_ERKLAERUNG("heirat.menue.ledig.erklaerung", Art.SATZ),
    MENUE_TRAUUNG_NAME("heirat.menue.trauung.name", Art.SATZ, "name", "preis"),
    MENUE_TRAUUNG_ERKLAERUNG("heirat.menue.trauung.erklaerung", Art.SATZ, "anteil"),
    MENUE_VERHEIRATET_NAME("heirat.menue.verheiratet.name", Art.SATZ, "name"),
    MENUE_VERHEIRATET_ERKLAERUNG("heirat.menue.verheiratet.erklaerung", Art.SATZ, "seit");

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    HeiratSatz(String pfad, Art art, String... platzhalter) {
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
