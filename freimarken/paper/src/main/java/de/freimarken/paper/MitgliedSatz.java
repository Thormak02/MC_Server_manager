package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze der Mitgliedschaft im Spiel [08.12.2026, Teil 8 M2] - Ablauf und
 * Erinnerung. Die Absage an der Premiumwelt bleibt bei {@link ReiseSatz} (ihr Pfad
 * stand schon in jeder Sprachdatei), sie nennt jetzt den Anzeigenamen der Welt.
 */
enum MitgliedSatz implements Satz {

    /** Die letzte Stufe ist abgelaufen - an den Spieler, einmal beim Wechsel. */
    ABGELAUFEN("mitglied.abgelaufen", Art.SATZ, "stufe"),
    /** Die Stufe endet bald - beim Beitritt, einmal je Sitzung. */
    ERINNERUNG("mitglied.erinnerung", Art.SATZ, "stufe", "datum"),
    // /mitglied [09.12.2026, C12]: der eigene Stand.
    /** Stufe und Ende. */
    STAND_STUFE("mitglied.stand.stufe", Art.SATZ, "stufe", "datum"),
    /** Keine Stufe. */
    STAND_KEINE("mitglied.stand.keine", Art.SATZ),
    /** Die Leihe der Stufe - die Anzeigenamen, mit Komma. */
    STAND_LEIHE("mitglied.stand.leihe", Art.SATZ, "leihe"),
    /** Eine Stufe ohne Leihe. */
    STAND_LEIHE_KEINE("mitglied.stand.leihe-keine", Art.SATZ),
    STAND_ABZEICHEN_AN("mitglied.stand.abzeichen-an", Art.SATZ),
    STAND_ABZEICHEN_AUS("mitglied.stand.abzeichen-aus", Art.SATZ),
    STAND_TAFEL_AN("mitglied.stand.tafel-an", Art.SATZ),
    STAND_TAFEL_AUS("mitglied.stand.tafel-aus", Art.SATZ),
    // /mitglied abzeichen|tafel an|aus - die Antworten.
    ABZEICHEN_AN("mitglied.abzeichen.an", Art.SATZ),
    ABZEICHEN_AUS("mitglied.abzeichen.aus", Art.SATZ),
    HINWEIS_ABZEICHEN("mitglied.abzeichen.hinweis", Art.SATZ),
    TAFEL_AN("mitglied.tafel.an", Art.SATZ),
    TAFEL_AUS("mitglied.tafel.aus", Art.SATZ),
    HINWEIS_TAFEL("mitglied.tafel.hinweis", Art.SATZ),
    /** Die Einstellung liess sich nicht speichern. */
    GESTOERT("mitglied.einstellung-gestoert", Art.SATZ),
    /** Die Konsole hat keine Mitgliedschaft. */
    NUR_SPIELER("mitglied.nur-spieler", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    MitgliedSatz(String pfad, Art art, String... platzhalter) {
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
