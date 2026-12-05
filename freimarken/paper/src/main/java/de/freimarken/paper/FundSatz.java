package de.freimarken.paper;

import java.util.Set;

/**
 * Was ein Spieler zu den Fundstuecken in Altfurt liest - die Fundmeldung und
 * {@code /funde} [05.12.2026].
 *
 * <p><b>Der Titel einer Stelle steht hier nicht.</b> Er kommt mit der Stelle aus der
 * {@code config.yml} (geschrieben von der Bauseite) und wird als {@code {titel}} EINGESETZT
 * - als Blatt, also bleibt eine spitze Klammer darin Text.
 *
 * <p><b>{@code /funde} verraet keine Orte.</b> Der eigene Stand nennt nur Zahlen; die
 * Liste mit Koordinaten und Titeln ist ein eigener Zweig mit eigenem Recht fuer das Team.
 */
enum FundSatz implements Satz {

    // --- Die Fundmeldung ------------------------------------------------------

    /** Die Kopfzeile eines neuen Fundes: Titel, Stufe und "x von N". */
    GEFUNDEN("funde.gefunden", Art.SATZ, "titel", "stufe", "gefunden", "alle"),

    /** Die Mark, die ein Fund gebracht hat - nur, wenn es welche gab. */
    BELOHNUNG("funde.belohnung", Art.SATZ, "betrag"),

    /**
     * Die Kosmetik, die ein Fund freigeschaltet hat - mit dem Befehl, sie anzulegen.
     * {@code {name}} ist ihr Wort aus {@code muenzhaus.posten}, {@code {posten}} der
     * Schluessel fuer den Befehl.
     */
    FREIGESCHALTET("funde.freigeschaltet", Art.SATZ, "name", "posten"),

    /** Der letzte Fund: alle gefunden. Kommt genau einmal. */
    ALLE_GEFUNDEN("funde.alle-gefunden", Art.SATZ, "alle"),

    /** Ein Klick auf eine Stelle, die der Spieler schon hat. Ein betretener Ort schweigt. */
    SCHON_GEFUNDEN("funde.schon-gefunden", Art.SATZ),

    /** Das Fundbuch hat beim Fund nicht geantwortet. */
    GESTOERT("funde.gestoert", Art.SATZ),

    // --- Die Woerter ----------------------------------------------------------

    STUFE_LEICHT("funde.stufe.leicht", Art.WORT),
    STUFE_MITTEL("funde.stufe.mittel", Art.WORT),
    STUFE_SCHWER("funde.stufe.schwer", Art.WORT),
    BEREICH_STADT("funde.bereich.stadt", Art.WORT),
    BEREICH_UMLAND("funde.bereich.umland", Art.WORT),
    ART_KLICK("funde.art.klick", Art.WORT),
    ART_ORT("funde.art.ort", Art.WORT),

    // --- /funde: der eigene Stand ---------------------------------------------

    /** Die erste Zeile: gefunden von allen. */
    KOPF("funde.kopf", Art.SATZ, "gefunden", "alle"),

    /** Je Stufe und je Bereich eine Zeile - {@code {was}} ist das Wort. */
    ZEILE("funde.zeile", Art.SATZ, "was", "gefunden", "alle"),

    /** Die letzte Zeile - ein Hinweis, ohne einen Ort zu nennen. */
    FUSS("funde.fuss", Art.SATZ),

    /** Es gibt keine Fundstuecke. */
    KEINE("funde.keine", Art.SATZ),

    /** {@code /funde} auf der Konsole. */
    KEINE_KONSOLE("funde.keine-konsole", Art.SATZ),

    /** Das Fundbuch hat beim Lesen nicht geantwortet. */
    NICHT_LESBAR("funde.nicht-lesbar", Art.SATZ),

    // --- /funde liste und /funde zuruecksetzen: das Team ----------------------

    LISTE_KOPF("funde.liste.kopf", Art.SATZ, "alle"),

    /** Eine Stelle mit Ort - und ob der Fragende sie gefunden hat. */
    LISTE_ZEILE("funde.liste.zeile", Art.SATZ, "name", "titel", "art", "stufe", "bereich",
            "ort", "status"),

    /** Dieselbe Zeile auf der Konsole - dort hat niemand etwas gefunden. */
    LISTE_ZEILE_KONSOLE("funde.liste.zeile-konsole", Art.SATZ, "name", "titel", "art",
            "stufe", "bereich", "ort"),

    STATUS_GEFUNDEN("funde.liste.gefunden", Art.WORT),
    STATUS_OFFEN("funde.liste.offen", Art.WORT),

    /** {@code /funde zuruecksetzen} ohne Namen. */
    ZURUECKSETZEN_WER("funde.zuruecksetzen.wer", Art.SATZ),

    /** Den Namen kennt der Server nicht. */
    ZURUECKSETZEN_UNBEKANNT("funde.zuruecksetzen.unbekannt", Art.SATZ, "spieler"),

    /** Der Spieler hat nichts gefunden - es gibt nichts zurueckzusetzen. */
    ZURUECKSETZEN_NICHTS("funde.zuruecksetzen.nichts", Art.SATZ, "spieler"),

    /** Zurueckgesetzt - und jeder Fund zahlt erneut. */
    ZURUECKGESETZT("funde.zuruecksetzen.erledigt", Art.SATZ, "spieler", "anzahl");

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    FundSatz(String pfad, Art art, String... platzhalter) {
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
