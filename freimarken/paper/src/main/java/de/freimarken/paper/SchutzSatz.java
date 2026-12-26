package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze des Schutzes im Spiel [D40]: Werbebremse, Wortfilter und Zweitkonten-Erkennung.
 *
 * <p>Die WEG-Woerter ({@code Art.WORT}) gehen als {@code {weg}} in den Hinweis ans Team -
 * so liest der Moderator, WO es stand, in seiner eigenen Sprachdatei.
 */
enum SchutzSatz implements Satz {

    /** An den Sprecher: Die Zeile ist nicht hinausgegangen. */
    WERBUNG_ABGEWIESEN("schutz.werbung.abgewiesen", Art.SATZ, "adresse"),

    /** An das Team, das gerade da ist. */
    WERBUNG_HINWEIS("schutz.werbung.hinweis", Art.SATZ, "spieler", "adresse", "weg"),

    /** Der Wortfilter, an den Sprecher: Die Zeile ist nicht hinausgegangen. */
    WORT_ABGEWIESEN("schutz.wort.abgewiesen", Art.SATZ, "wort"),

    /** Der Wortfilter, an das Team, das gerade da ist. */
    WORT_HINWEIS("schutz.wort.hinweis", Art.SATZ, "spieler", "wort", "weg"),

    WEG_CHAT("schutz.werbung.weg.chat", Art.WORT),

    WEG_BEFEHL("schutz.werbung.weg.befehl", Art.WORT),

    WEG_SCHILD("schutz.werbung.weg.schild", Art.WORT),

    WEG_BUCH("schutz.werbung.weg.buch", Art.WORT),

    WEG_AMBOSS("schutz.werbung.weg.amboss", Art.WORT),

    WEG_FENSTER("schutz.werbung.weg.fenster", Art.WORT),

    /** Beim Beitritt an das Team: Dieses Konto teilt sich eine Adresse mit anderen. */
    ZWEITKONTO_HINWEIS("schutz.zweitkonto.hinweis", Art.SATZ, "spieler", "andere"),

    /** Kopf von /zweitkonten SPIELER. */
    ZWEITKONTO_KOPF("schutz.zweitkonto.kopf", Art.SATZ, "spieler"),

    /** Eine Zeile je anderem Konto. */
    ZWEITKONTO_ZEILE("schutz.zweitkonto.zeile", Art.SATZ, "name", "zuletzt"),

    ZWEITKONTO_KEINE("schutz.zweitkonto.keine", Art.SATZ, "spieler"),

    ZWEITKONTO_UNBEKANNT("schutz.zweitkonto.unbekannt", Art.SATZ, "spieler"),

    ZWEITKONTO_GESTOERT("schutz.zweitkonto.gestoert", Art.SATZ),

    ZWEITKONTO_AUS("schutz.zweitkonto.aus", Art.SATZ),

    /** Das Muster fuer {@code {zuletzt}}. */
    ZWEITKONTO_DATUM("schutz.zweitkonto.datum", Art.MUSTER);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    SchutzSatz(String pfad, Art art, String... platzhalter) {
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
