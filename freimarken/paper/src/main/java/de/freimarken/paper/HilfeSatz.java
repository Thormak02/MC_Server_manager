package de.freimarken.paper;

import java.util.Set;

/**
 * Die Saetze von {@code /hilfe}.
 *
 * <p>Die BESCHREIBUNG eines Befehls steht NICHT hier: Sie steht in
 * {@code befehl.beschreibung.*} und damit genau einmal - dieselbe Zeile, die Papers
 * eigene Befehlsliste zeigt. Ein zweiter Satz je Befehl waere ein zweiter Ort fuer
 * dasselbe Wort, und einer von beiden veraltet.
 *
 * <p>Die Gruppennamen sind SAETZE und keine Namen im Programm: Wie die Bereiche heissen,
 * gehoert dem Betreiber. WELCHE Gruppen es gibt und welcher Befehl in welche gehoert,
 * gehoert dem Programm - das steht in {@link Hilfeplan}.
 */
enum HilfeSatz implements Satz {

    /** Die Ueberschrift der Liste. */
    KOPF("hilfe.kopf", Art.SATZ),

    /** Grund, bauen, wohnen. */
    GRUPPE_GRUND("hilfe.gruppe.grund", Art.SATZ),

    /** Geld, Handel, Shops. */
    GRUPPE_GELD("hilfe.gruppe.geld", Art.SATZ),

    /** Rang und Beruf - was ein Spieler selbst ist. */
    GRUPPE_SELBST("hilfe.gruppe.selbst", Art.SATZ),

    /** Reisen und Treffen. */
    GRUPPE_REISEN("hilfe.gruppe.reisen", Art.SATZ),

    /** Die eigenen Welten: Freistaedte, Hafenwerder, Wolkenwerder. */
    GRUPPE_WELTEN("hilfe.gruppe.welten", Art.SATZ),

    /** Der Bund selbst: Menue, Hilfe, Regeln, Verwaltung. */
    GRUPPE_BUND("hilfe.gruppe.bund", Art.SATZ),

    /**
     * Die kleinen Spiele in Altfurt [22.11.2026, Schritt 14].
     *
     * <p>Eine EIGENE Gruppe und nicht ein Eintrag unter {@link #GRUPPE_GELD}: Die
     * Lotterie kostet Geld und bringt Geld, aber sie ist kein Handel - neben dem
     * Bundesmarkt stehend saehe sie aus wie ein Weg zu verdienen. Schritt 14 fuehrt
     * drei Spiele, und die zwei anderen kommen dazu.
     */
    GRUPPE_SPIELE("hilfe.gruppe.spiele", Art.SATZ),

    /**
     * Eine Zeile der Liste: der Befehl und was er tut.
     *
     * <p>{@code beschreibung} kommt aus {@code befehl.beschreibung.*} - und weil das ein
     * {@link Art#WORT} ist, traegt es kein Farbtag. Gefaerbt wird hier.
     */
    ZEILE("hilfe.zeile", Art.SATZ, Set.of("befehl", "beschreibung")),

    /**
     * Die Zeile unter der Liste.
     *
     * <p>{@link Satz#LEER_ERLAUBT}: Wer sie nicht will, laesst sie weg.
     */
    FUSS("hilfe.fuss", Art.SATZ, Set.of(), Satz.LEER_ERLAUBT),

    // --- Das Mini-Wiki und /wiki [10.12.2026, F32] ------------------------------------
    // Klick und Hover setzt das PROGRAMM, nie diese Saetze: Die Sprachdatei erlaubt
    // keine Klickrolle, und eine Adresse entsteht nur aus hilfe.wiki-adresse und einem
    // bekannten Thema.

    /** {@code /wiki}: der Link auf das Wiki. Die ganze Zeile oeffnet die Adresse. */
    WIKI_LINK("hilfe.wiki.link", Art.SATZ, Set.of("adresse")),

    /** {@code /wiki <thema>}: der Link auf genau diese Seite. */
    WIKI_SEITE("hilfe.wiki.seite", Art.SATZ, Set.of("name", "adresse")),

    /** Ein Thema, das es nicht gibt - die Eingabe wird NICHT wiederholt. */
    UNBEKANNT("hilfe.unbekannt", Art.SATZ, Set.of("themen")),

    /** Der Hover ueber jedem Link ins Wiki. */
    KLICK_OEFFNEN("hilfe.klick.oeffnen", Art.SATZ),

    /** Der Hover ueber einem Thema der Uebersicht. */
    KLICK_THEMA("hilfe.klick.thema", Art.SATZ),

    /** Der Hover ueber einem Befehl - der Klick setzt ihn in die Eingabe. */
    KLICK_BEFEHL("hilfe.klick.befehl", Art.SATZ),

    /** {@code /hilfe}: die Ueberschrift der Uebersicht. */
    UEBERSICHT_KOPF("hilfe.uebersicht.kopf", Art.SATZ),

    /** Ein Thema der Uebersicht, je eine Zeile; der Klick zeigt es. */
    UEBERSICHT_THEMA("hilfe.uebersicht.thema", Art.SATZ, Set.of("name")),

    /** Die Zeile mit dem Link ins Wiki. */
    UEBERSICHT_WIKI("hilfe.uebersicht.wiki", Art.SATZ, Set.of("adresse")),

    /** Der Weg zur ganzen Befehlsliste - der Klick zeigt {@code /hilfe befehle}. */
    UEBERSICHT_BEFEHLE("hilfe.uebersicht.befehle", Art.SATZ),

    /** {@code /hilfe <thema>}: die Ueberschrift des Themas. */
    THEMA_KOPF("hilfe.themenkopf", Art.SATZ, Set.of("name")),

    /** Die letzte Zeile eines Themas: der Link auf seine Wiki-Seite. */
    THEMA_WIKI("hilfe.mehr-im-wiki", Art.SATZ, Set.of("adresse"));

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;
    private final boolean leerErlaubt;

    HilfeSatz(String pfad, Art art) {
        this(pfad, art, Set.of(), false);
    }

    HilfeSatz(String pfad, Art art, Set<String> platzhalter) {
        this(pfad, art, platzhalter, false);
    }

    HilfeSatz(String pfad, Art art, Set<String> platzhalter, boolean leerErlaubt) {
        this.pfad = pfad;
        this.art = art;
        this.platzhalter = platzhalter;
        this.leerErlaubt = leerErlaubt;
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
        return leerErlaubt;
    }
}
