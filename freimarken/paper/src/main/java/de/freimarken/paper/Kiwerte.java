package de.freimarken.paper;

import java.util.ArrayList;
import java.util.List;

/**
 * Die Werte der Auskunft im Chat [19.12.2026, R56 Bahn J56] - Abschnitt {@code ki_assistent}
 * der {@code config.yml}, festgelegt in Entwurf 10.5.
 *
 * <p><b>Nur die Vorabpruefung im Spiel</b>: Massgeblich sind die Grenzen im Manager, der
 * Seite und Chat zusammen zaehlt. Der Manager schreibt diesen Abschnitt (Stammdaten);
 * {@code an} bleibt aus, bis der Betreiber die Auskunft freigibt, und gilt nach
 * {@code /freimarken neuladen}.
 *
 * @param an                  ob {@code /frage} Fragen annimmt
 * @param laenge              hoechstens so viele Zeichen je Frage (1 bis 200 - die Spalte)
 * @param abklingzeitSekunden so lange zwischen zwei Fragen eines Spielers (0 bis 3600)
 * @param tagesgrenze         Fragen je Spieler und Kalendertag (1 bis 1000)
 * @param tagesgrenzeMitglied dasselbe mit laufender Mitgliedsstufe (1 bis 1000, 10.6)
 * @param zustellungStunden   so lange nach der Antwort wird sie beim Betreten noch
 *                            zugestellt (1 bis 168), danach verfaellt sie
 */
record Kiwerte(boolean an, int laenge, int abklingzeitSekunden, int tagesgrenze,
               int tagesgrenzeMitglied, int zustellungStunden) {

    static final String PFAD = "ki_assistent";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_LAENGE = PFAD + ".laenge";
    static final String PFAD_ABKLINGZEIT = PFAD + ".abklingzeit-sekunden";
    static final String PFAD_TAGESGRENZE = PFAD + ".tagesgrenze";
    static final String PFAD_TAGESGRENZE_MITGLIED = PFAD + ".tagesgrenze-mitglied";
    static final String PFAD_ZUSTELLUNG = PFAD + ".zustellung-stunden";

    /** Die laengste Frage, die die Spalte {@code ki_fragen.text} fasst. */
    static final int LAENGSTE_FRAGE = 200;

    /** Die Vorgabe aus 10.5 - und {@code an} ist AUS. */
    static final Kiwerte VORGABE = new Kiwerte(false, 200, 30, 20, 40, 24);

    Kiwerte {
        if (laenge < 1 || laenge > LAENGSTE_FRAGE || abklingzeitSekunden < 0
                || abklingzeitSekunden > 3600 || tagesgrenze < 1 || tagesgrenze > 1000
                || tagesgrenzeMitglied < 1 || tagesgrenzeMitglied > 1000
                || zustellungStunden < 1 || zustellungStunden > 168) {
            throw new IllegalArgumentException("Ein Wert der Auskunft liegt ausserhalb seiner"
                    + " Grenzen");
        }
    }

    /** Die Grenze fuer diesen Spieler - mit Mitgliedsstufe die hoehere (10.6). */
    int grenze(boolean mitglied) {
        return mitglied ? tagesgrenzeMitglied : tagesgrenze;
    }

    /** Je geaendertem Wert eine Zeile - fuer die Antwort auf {@code /freimarken neuladen}. */
    static List<String> neuladezeilen(Kiwerte alt, Kiwerte neu) {
        List<String> zeilen = new ArrayList<>();
        if (alt.an != neu.an) {
            zeilen.add(PFAD_AN + ": " + alt.an + " -> " + neu.an);
        }
        if (alt.laenge != neu.laenge) {
            zeilen.add(PFAD_LAENGE + ": " + alt.laenge + " -> " + neu.laenge);
        }
        if (alt.abklingzeitSekunden != neu.abklingzeitSekunden) {
            zeilen.add(PFAD_ABKLINGZEIT + ": " + alt.abklingzeitSekunden + " -> "
                    + neu.abklingzeitSekunden);
        }
        if (alt.tagesgrenze != neu.tagesgrenze) {
            zeilen.add(PFAD_TAGESGRENZE + ": " + alt.tagesgrenze + " -> " + neu.tagesgrenze);
        }
        if (alt.tagesgrenzeMitglied != neu.tagesgrenzeMitglied) {
            zeilen.add(PFAD_TAGESGRENZE_MITGLIED + ": " + alt.tagesgrenzeMitglied + " -> "
                    + neu.tagesgrenzeMitglied);
        }
        if (alt.zustellungStunden != neu.zustellungStunden) {
            zeilen.add(PFAD_ZUSTELLUNG + ": " + alt.zustellungStunden + " -> "
                    + neu.zustellungStunden);
        }
        return List.copyOf(zeilen);
    }
}
