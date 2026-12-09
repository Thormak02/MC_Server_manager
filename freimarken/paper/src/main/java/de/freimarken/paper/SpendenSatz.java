package de.freimarken.paper;

import java.util.Set;

/**
 * Was ein Spieler zu den Bundesprojekten liest - {@code /spenden}, die Ansagen an alle, die
 * Tafel in der Spendenhalle und fuer das Team {@code /bundesprojekt} [07.12.2026, B2].
 *
 * <p>Name und Beschreibung eines Projekts tippt das Team; sie werden als Blatt EINGESETZT.
 */
enum SpendenSatz implements Satz {

    // --- /spenden -------------------------------------------------------------------
    LISTE_KOPF("spenden.liste-kopf", Art.SATZ),
    /** Ein Projekt, das Spenden nimmt - mit der eigenen Summe. */
    LISTE_ZEILE("spenden.liste-zeile", Art.SATZ, "projekt", "name", "stand", "ziel",
            "prozent", "eigene"),
    LISTE_LEER("spenden.liste-leer", Art.SATZ),
    LISTE_FUSS("spenden.liste-fuss", Art.SATZ, "mindest"),
    /** Eine Spende ist gebucht. */
    GESPENDET("spenden.gespendet", Art.SATZ, "betrag", "name", "prozent", "eigene",
            "gesamt"),
    /** Ein neuer Titel aus der Summe aller Spenden. */
    TITEL("spenden.titel", Art.SATZ, "posten"),
    /** Ab bestaetigen-ab: erst das Angebot. {zahl} ist der Betrag als nackte Zahl. */
    ANGEBOT("spenden.angebot", Art.SATZ, "betrag", "name", "zahl", "projekt"),
    MEHRERE("spenden.mehrere", Art.SATZ),
    KEINES("spenden.keines", Art.SATZ),
    UNBEKANNT("spenden.unbekannt", Art.SATZ, "projekt"),
    NIMMT_NICHTS("spenden.nimmt-nichts", Art.SATZ, "name"),
    UNTER_MINDEST("spenden.unter-mindest", Art.SATZ, "mindest"),
    BETRAG_UNGUELTIG("spenden.betrag-ungueltig", Art.SATZ, "betrag"),
    ZU_WENIG("spenden.zu-wenig", Art.SATZ, "betrag"),
    AUS("spenden.aus", Art.SATZ),
    KEINE_KONSOLE("spenden.keine-konsole", Art.SATZ),
    GESTOERT("spenden.gestoert", Art.SATZ),
    /** Das Festschreiben einer Spende ist ungewiss - nachsehen, nicht wiederholen. */
    UNGEWISS("spenden.ungewiss", Art.SATZ),
    /** An den Spender: Das Team hat das Projekt geschlossen, seine Summe ist zurueck. */
    ERSTATTET("spenden.erstattet", Art.SATZ, "betrag", "name"),

    // --- Ansagen an alle -------------------------------------------------------------
    ANSAGE_NEU("spenden.ansage.neu", Art.SATZ, "name", "ziel"),
    ANSAGE_MEILENSTEIN("spenden.ansage.meilenstein", Art.SATZ, "name", "prozent",
            "spieler"),
    ANSAGE_ERREICHT("spenden.ansage.erreicht", Art.SATZ, "name", "spieler"),
    ANSAGE_GEBAUT("spenden.ansage.gebaut", Art.SATZ, "name"),
    ANSAGE_GESCHLOSSEN("spenden.ansage.geschlossen", Art.SATZ, "name"),

    // --- /bundesprojekt: das Team ------------------------------------------------------
    TEAM_WIE("spenden.team.wie", Art.SATZ),
    TEAM_NEU("spenden.team.neu", Art.SATZ, "projekt", "name", "ziel"),
    TEAM_SCHLUESSEL("spenden.team.schluessel-ungueltig", Art.SATZ, "projekt"),
    TEAM_VERGEBEN("spenden.team.vergeben", Art.SATZ, "projekt"),
    TEAM_NAME("spenden.team.name-ungueltig", Art.SATZ, "hoechstens"),
    TEAM_ZIEL("spenden.team.ziel-ausserhalb", Art.SATZ, "von", "bis"),
    TEAM_ZU_VIELE("spenden.team.zu-viele", Art.SATZ, "hoechstens"),
    TEAM_BESCHRIEBEN("spenden.team.beschrieben", Art.SATZ, "projekt"),
    /** Vor dem Schliessen: wie viele Spender wie viel zurueckbekommen. */
    TEAM_SCHLIESSEN_FRAGE("spenden.team.schliessen-frage", Art.SATZ, "name", "projekt",
            "spender", "stand"),
    TEAM_GESCHLOSSEN("spenden.team.geschlossen", Art.SATZ, "name", "spender", "stand"),
    TEAM_GEBAUT("spenden.team.gebaut", Art.SATZ, "name"),
    TEAM_FALSCHER_ZUSTAND("spenden.team.falscher-zustand", Art.SATZ, "name", "zustand"),
    /** Das Festschreiben beim Schliessen ist ungewiss - nachsehen, nicht wiederholen. */
    TEAM_UNGEWISS("spenden.team.ungewiss", Art.SATZ),
    TEAM_LISTE_ZEILE("spenden.team.liste-zeile", Art.SATZ, "projekt", "name", "zustand",
            "stand", "ziel", "prozent", "spender"),
    /** Die vier Zustaende - eingesetzt, darum ohne Farbtag. */
    ZUSTAND_OFFEN("spenden.zustand.offen", Art.WORT),
    ZUSTAND_ERREICHT("spenden.zustand.erreicht", Art.WORT),
    ZUSTAND_GEBAUT("spenden.zustand.gebaut", Art.WORT),
    ZUSTAND_GESCHLOSSEN("spenden.zustand.geschlossen", Art.WORT),

    // --- Die Tafel in der Spendenhalle (je Satz genau eine Zeile) ----------------------
    TAFEL_KOPF("spenden.tafel.kopf", Art.SATZ),
    TAFEL_PROJEKT("spenden.tafel.projekt", Art.SATZ, "name", "stand", "ziel", "prozent"),
    TAFEL_BALKEN("spenden.tafel.balken", Art.SATZ, "voll", "leer"),
    TAFEL_ERREICHT("spenden.tafel.erreicht", Art.SATZ),
    TAFEL_SPENDER("spenden.tafel.spender", Art.SATZ, "platz", "name", "summe"),
    TAFEL_LEER("spenden.tafel.leer", Art.SATZ),
    TAFEL_FUSS("spenden.tafel.fuss", Art.SATZ, "mindest"),
    /** Ein Zeichen des Balkens - eingesetzt, darum ohne Farbtag. */
    BALKEN_ZEICHEN("spenden.tafel.balken-zeichen", Art.WORT),

    // --- Der Spendenstock und die Bossbar [B2 F1/F2] ------------------------------------
    /** Ein Knopf unter einem Projekt - der Klick steht im Code. */
    KNOPF("spenden.knopf", Art.SATZ, "betrag"),
    /** Der Titel der Bossbar eines Projekts - ueber 100 % ist der Balken voll. */
    BOSSBAR("spenden.bossbar", Art.SATZ, "name", "prozent");

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    SpendenSatz(String pfad, Art art, String... platzhalter) {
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
