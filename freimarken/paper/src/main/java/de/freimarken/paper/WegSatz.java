package de.freimarken.paper;

import java.util.Set;

/**
 * Was ein Spieler zu {@code /weg} liest [06.12.2026] - die Saetze der Wegfuehrung.
 *
 * <p>Die NAMEN der Ziele stehen hier nicht: Sie kommen aus {@code wegweiser.yml}, mit dem
 * Wegnetz, das die Welt-Seite erzeugt. Hier steht nur der Rahmen darum.
 */
enum WegSatz implements Satz {

    /** Die Anzeige oben am Bildschirm - "Weg - Kornmark - noch 85 m". Eine Zeile. */
    BALKEN("weg.balken", Art.HANDBALKEN, "ziel", "rest"),

    /** Die Kopfzeile der Liste von {@code /weg}. */
    LISTE_KOPF("weg.liste.kopf", Art.SATZ),

    /** Eine Zeile der Liste - der Schluessel zum Tippen und der Name. */
    LISTE_ZEILE("weg.liste.zeile", Art.SATZ, "schluessel", "ziel"),

    /** Die Fusszeile der Liste - wie man es benutzt. */
    LISTE_FUSS("weg.liste.fuss", Art.SATZ),

    /** Die Spur beginnt. */
    LOS("weg.los", Art.SATZ, "ziel"),

    /** Er steht schon im Ziel. */
    SCHON_DA("weg.schon-da", Art.SATZ, "ziel"),

    /** Er ist angekommen - die Spur endet. */
    ANGEKOMMEN("weg.angekommen", Art.SATZ, "ziel"),

    /** {@code /weg aus} - die Spur ist beendet. */
    AUS("weg.aus", Art.SATZ),

    /** {@code /weg aus}, aber es lief keine Spur. */
    NICHTS_LAUFEND("weg.nichts-laufend", Art.SATZ),

    /** Das Ziel gibt es nicht. */
    UNBEKANNT("weg.unbekannt", Art.SATZ, "eingabe"),

    /** Er ist nicht in Altfurt - die Spur gilt nur dort. */
    ANDERE_WELT("weg.andere-welt", Art.SATZ),

    /** Es gibt keine Wege (keine Datei, oder kein Ziel in ihr). */
    KEINE("weg.keine", Art.SATZ),

    /** Auf der Konsole gibt es keine Spur. */
    KEINE_KONSOLE("weg.keine-konsole", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    WegSatz(String pfad, Art art, String... platzhalter) {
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
