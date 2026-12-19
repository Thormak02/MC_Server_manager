package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze der Auskunft ({@code /frage}) [19.12.2026, R56 Bahn J56] - Abschnitt {@code ki}
 * der Sprachdatei.
 *
 * <p><b>Der Text einer Antwort ist KEIN Satz</b>: Er geht als Wert {@code {text}} in
 * {@link #ANTWORT} und wird damit als Blatt eingesetzt, nie als Satz gelesen. Ein Tag aus
 * der Modellausgabe steht dem Spieler woertlich da (Entwurf 2.2 und 6.1). Die festen Saetze
 * hier gehoeren dem Betreiber und duerfen Farbrollen tragen.
 *
 * <p>Klick und Hover setzt das PROGRAMM ({@link Kiauskunft}), nie diese Saetze: Die
 * Sprachdatei erlaubt keine Klickrolle, und eine Adresse entsteht nur aus
 * {@code hilfe.wiki-adresse} und einem geprueften Namen.
 */
enum KiSatz implements Satz {

    // Die Absagen vor der Frage (/frage <text>).
    GESCHLOSSEN("ki.geschlossen", Art.SATZ),
    BENUTZUNG("ki.benutzung", Art.SATZ),
    ZU_LANG("ki.zu-lang", Art.SATZ, "laenge"),
    ABKLINGZEIT("ki.abklingzeit", Art.GEZAEHLT, "sekunden"),
    TAGESGRENZE("ki.tagesgrenze", Art.SATZ, "grenze"),
    UNTERWEGS("ki.unterwegs", Art.SATZ, "nr", "grenze"),

    // Der einmalige Hinweis vor der ersten Frage (Art. 13 DSGVO, Entwurf 7).
    HINWEIS("ki.hinweis.text", Art.SATZ),
    HINWEIS_DATENSCHUTZ("ki.hinweis.datenschutz", Art.SATZ, "adresse"),
    HINWEIS_VERSTANDEN("ki.hinweis.verstanden", Art.SATZ),
    KLICK_VERSTANDEN("ki.hinweis.klick-verstanden", Art.SATZ),
    BESTAETIGT("ki.hinweis.bestaetigt", Art.SATZ),

    // Die Zustellung - nur an den Fragenden.
    ANTWORT("ki.antwort.text", Art.SATZ, "text"),
    WIKI("ki.antwort.wiki", Art.SATZ, "seite"),
    FUSS("ki.antwort.fuss", Art.SATZ),
    FEST_FREMD("ki.fest.fremd", Art.SATZ),
    FEST_ABGELEHNT("ki.fest.abgelehnt", Art.SATZ),
    FEST_ALLE_GRENZE("ki.fest.alle-grenze", Art.SATZ),
    FEST_PAUSE("ki.fest.pause", Art.SATZ),
    FEST_ZU_LANG("ki.fest.zu-lang", Art.SATZ),
    FEST_STOERUNG("ki.fest.stoerung", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    KiSatz(String pfad, Art art, String... platzhalter) {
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
