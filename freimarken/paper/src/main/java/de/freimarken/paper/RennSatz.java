package de.freimarken.paper;

import java.util.Set;

/**
 * Was ein Spieler zu den Rennen in Altfurt liest - Zeitfahren, Bestzeiten, Wochenbester und
 * die geplanten Bootsrennen [05.12.2026].
 *
 * <p><b>Der Titel einer Strecke steht hier nicht.</b> Er kommt mit der Strecke aus der
 * {@code config.yml} (geschrieben von der Bauseite) und wird als {@code {titel}} EINGESETZT -
 * als Blatt, also bleibt eine spitze Klammer darin Text. Ebenso die Zeit: {@code {zeit}} ist
 * Minuten, Sekunden und Hundertstel in der Form des Programms ({@link Rennzeit}).
 */
enum RennSatz implements Satz {

    // --- Die Woerter ----------------------------------------------------------

    ART_BOOT("rennen.art.boot", Art.WORT),
    ART_LAUF("rennen.art.lauf", Art.WORT),
    ART_PFERD("rennen.art.pferd", Art.WORT),
    ART_FLUG("rennen.art.flug", Art.WORT),
    ART_SCHIESSEN("rennen.art.schiessen", Art.WORT),
    /** Eine Pferdezeit mit der Tempostufe des eigenen Pferdes [C10] - eingesetzt als zeit. */
    ZEIT_STUFE("rennen.zeit-stufe", Art.WORT, "zeit", "stufe"),

    /** Die Namen der Leihgaben - auf dem Gegenstand selbst. */
    LEIHGABE_ELYTRA("rennen.leihgabe.elytra", Art.WORT),
    LEIHGABE_BOGEN("rennen.leihgabe.bogen", Art.WORT),
    LEIHGABE_PFEIL("rennen.leihgabe.pfeil", Art.WORT),

    /** Statt eines Streckentitels beim Zuruecksetzen ALLER Strecken. */
    ALLE_STRECKEN("rennen.zuruecksetzen.alle", Art.WORT),

    /** Der Titel des Bootsrennens im Kalender - auch auf der Spielerseite. */
    KALENDER_TITEL("rennen.kalender.titel", Art.WORT),

    /** Die Beschreibung im Kalender. {@code {startgeld}} mit dem Wort der Waehrung. */
    KALENDER_TEXT("rennen.kalender.text", Art.WORT, "startgeld"),

    /** Tag und Uhrzeit eines Bootsrennens in jeder Meldung. */
    WANN_MUSTER("rennen.wann-muster", Art.MUSTER),

    // --- /rennen: die Uebersicht ------------------------------------------------

    UEBERSICHT_KOPF("rennen.uebersicht.kopf", Art.SATZ),

    /** Eine Strecke mit der eigenen Bestzeit. */
    UEBERSICHT_ZEILE("rennen.uebersicht.zeile", Art.SATZ, "titel", "name", "art", "zeit"),

    /** Eine Strecke ohne eigene Zeit - oder auf der Konsole. */
    UEBERSICHT_ZEILE_OHNE("rennen.uebersicht.zeile-ohne", Art.SATZ, "titel", "name", "art"),

    /** Das naechste geplante Bootsrennen. */
    UEBERSICHT_REGATTA("rennen.uebersicht.regatta", Art.SATZ, "titel", "wann", "ab",
            "startgeld"),

    UEBERSICHT_FUSS("rennen.uebersicht.fuss", Art.SATZ),

    /** Es gibt keine Strecke. */
    KEINE("rennen.keine", Art.SATZ),

    /** Den Namen gibt es nicht. */
    UNBEKANNT("rennen.unbekannt", Art.SATZ, "name"),

    /** Nur ein Spieler kann fahren oder sich anmelden. */
    NUR_SPIELER("rennen.nur-spieler", Art.SATZ),

    /** Die Rennen haben gerade nicht geantwortet. */
    NICHT_LESBAR("rennen.nicht-lesbar", Art.SATZ),

    // --- /rennen start ----------------------------------------------------------

    /** {@code /rennen start} ohne Namen. */
    START_WER("rennen.start.wer", Art.SATZ),

    NICHT_IM_START("rennen.start.nicht-im-start", Art.SATZ, "titel"),
    SCHON_UNTERWEGS("rennen.start.schon-unterwegs", Art.SATZ, "titel"),
    KEIN_PLATZ("rennen.start.kein-platz", Art.SATZ, "titel"),
    REGATTA_BELEGT("rennen.start.regatta", Art.SATZ, "titel"),
    START_FLIEGEN("rennen.start.fliegen", Art.SATZ),
    WELT_FEHLT("rennen.start.welt-fehlt", Art.SATZ),
    BEREIT_BOOT("rennen.start.bereit-boot", Art.SATZ, "titel", "tore"),
    BEREIT_LAUF("rennen.start.bereit-lauf", Art.SATZ, "titel", "tore"),
    BEREIT_PFERD("rennen.start.bereit-pferd", Art.SATZ, "titel", "tore"),
    BEREIT_FLUG("rennen.start.bereit-flug", Art.SATZ, "titel", "tore", "schuebe"),
    BEREIT_SCHIESSEN("rennen.start.bereit-schiessen", Art.SATZ, "titel", "tore"),
    /** Ein Lauf ohne Kontrollpunkte - das Labyrinth [06.12.2026]. */
    BEREIT_IRRGARTEN("rennen.start.bereit-irrgarten", Art.SATZ, "titel"),
    /** Der Schiessstand mit Klappscheiben (rennen.schiessen.modus klapp). */
    BEREIT_KLAPP("rennen.start.bereit-klapp", Art.SATZ, "titel", "tore", "fenster", "strafe"),

    /** Geliehen wird nur im Ueberlebens- oder Abenteuermodus. */
    START_SPIELMODUS("rennen.start.spielmodus", Art.SATZ),
    /** Die Leih-Elytra braucht einen leeren Brustplatz - kein Tausch. */
    START_BRUSTPLATZ("rennen.start.brustplatz", Art.SATZ),
    /** Bogen und Pfeil brauchen zwei freie Plaetze. */
    START_RUCKSACK("rennen.start.rucksack", Art.SATZ),

    /** Wer einen Startbereich betritt, liest, wie man startet. */
    HINWEIS_START("rennen.start.hinweis", Art.SATZ, "titel", "name"),

    // --- Training oder Wertungslauf [07.12.2026, B4] ------------------------------

    /** Die Frage am Start - darunter die zwei Klicktexte. */
    START_WAHL("rennen.start.wahl", Art.SATZ, "titel"),
    /** Die zwei Klicktexte - der Befehl kommt aus dem Code. */
    WAHL_TRAINING("rennen.start.wahl-training", Art.SATZ),
    WAHL_WERTUNG("rennen.start.wahl-wertung", Art.SATZ, "betrag"),
    /** Vor der Bereit-Zeile: welche Art von Lauf es ist. */
    START_TRAINING("rennen.start.training", Art.SATZ),
    START_WERTUNG("rennen.start.wertung", Art.SATZ, "betrag"),
    /** Das Startgeld reicht nicht - nichts gebucht. */
    START_ZU_WENIG("rennen.start.zu-wenig", Art.SATZ, "betrag"),
    /** Die Kasse hat nicht geantwortet - der Lauf beginnt nicht. */
    START_GESTOERT("rennen.start.gestoert", Art.SATZ),
    /** Der Lauf konnte nach dem Abbuchen technisch nicht beginnen - Geld zurueck. */
    START_ERSTATTET("rennen.start.erstattet", Art.SATZ, "betrag"),
    /** Der Lauf konnte nicht beginnen, bezahlt war nichts (Training, gratis) [07.12.2026]. */
    START_NICHT_BEGONNEN("rennen.start.nicht-begonnen", Art.SATZ),
    /** Die Erstattung des Startgelds ist gescheitert - die Leitung steht im Protokoll. */
    ERSTATTUNG_GESTOERT("rennen.start.erstattung-gestoert", Art.SATZ),
    /** Der Server hat einen bezahlten Wertungslauf beendet (Bootsrennen, Abschalten). */
    LAUF_ERSTATTET("rennen.start.lauf-erstattet", Art.SATZ, "betrag"),

    // --- Unterwegs: der Handbalken ---------------------------------------------

    HANDBALKEN_BEREIT("rennen.handbalken.bereit", Art.HANDBALKEN, "titel"),
    HANDBALKEN_BOOT("rennen.handbalken.boot", Art.HANDBALKEN, "titel", "zeit", "tor", "tore"),
    HANDBALKEN_LAUF("rennen.handbalken.lauf", Art.HANDBALKEN, "titel", "zeit", "tor", "tore",
            "abschnitt"),
    HANDBALKEN_FLUG("rennen.handbalken.flug", Art.HANDBALKEN, "titel", "zeit", "tor", "tore",
            "schuebe"),
    /**
     * Ringflug: nach einer Landung zurueck am letzten Ring - weiter gleiten [06.12.2026];
     * {@code {schuebe}} die F-Schuebe, so viele wie beim Passieren dieses Ringes.
     */
    HANDBALKEN_FLUG_ZURUECK("rennen.handbalken.flug-zurueck", Art.HANDBALKEN, "schuebe"),
    /** Ringflug: vor dem ersten Ruecksetzpunkt gelandet - zurueck an den Start. */
    HANDBALKEN_FLUG_NEU("rennen.handbalken.flug-neu", Art.HANDBALKEN),
    /** Ringflug: ein F-Schub, {@code {schuebe}} die uebrigen. */
    HANDBALKEN_SCHUB("rennen.handbalken.schub", Art.HANDBALKEN, "schuebe"),
    HANDBALKEN_SCHUB_LEER("rennen.handbalken.schub-leer", Art.HANDBALKEN),
    HANDBALKEN_SCHIESSEN("rennen.handbalken.schiessen", Art.HANDBALKEN, "titel", "zeit", "tor",
            "tore"),
    HANDBALKEN_KLAPP("rennen.handbalken.klapp", Art.HANDBALKEN, "titel", "zeit", "tor", "tore",
            "strafe"),
    /** Daneben oder eine dunkle Klappscheibe getroffen. */
    HANDBALKEN_STRAFE("rennen.handbalken.strafe", Art.HANDBALKEN, "sekunden"),
    HANDBALKEN_IRRGARTEN("rennen.handbalken.irrgarten", Art.HANDBALKEN, "titel", "zeit"),

    /** Nach einem Absturz - zurueck am letzten Kontrollpunkt. */
    HANDBALKEN_ZURUECK("rennen.handbalken.zurueck", Art.HANDBALKEN),

    /** Ein neuer Abschnitt des Laufs ist erreicht. */
    HANDBALKEN_ABSCHNITT("rennen.handbalken.abschnitt", Art.HANDBALKEN, "abschnitt"),

    // --- Im Ziel ------------------------------------------------------------------

    ZIEL("rennen.ziel.kopf", Art.SATZ, "titel", "zeit"),

    /** Die Klicktexte nach dem Ziel [06.12.2026] - der Befehl kommt aus dem Code. */
    RUECKWEG_NOCHMAL("rennen.rueckweg.nochmal", Art.SATZ),
    /** [Nochmal] nach einem Wertungslauf - kostet erneut {betrag} [07.12.2026]. */
    RUECKWEG_NOCHMAL_WERTUNG("rennen.rueckweg.nochmal-wertung", Art.SATZ, "betrag"),
    RUECKWEG_ZURUECK("rennen.rueckweg.zurueck", Art.SATZ),
    /** /rennen nochmal oder zurueck ohne frisch beendete Strecke. */
    RUECKWEG_KEINER("rennen.rueckweg.keiner", Art.SATZ),
    /** Am Start angekommen. */
    RUECKWEG_DA("rennen.rueckweg.da", Art.SATZ, "titel", "name"),
    ZIEL_BESTZEIT("rennen.ziel.bestzeit", Art.SATZ, "vorher"),
    ZIEL_KEINE_BESTZEIT("rennen.ziel.keine-bestzeit", Art.SATZ, "bestzeit"),
    ZIEL_PLATZ("rennen.ziel.platz", Art.SATZ, "platz", "fahrer"),
    ZIEL_BELOHNUNG("rennen.ziel.belohnung", Art.SATZ, "betrag"),

    /** Eine Kosmetik, die ein erstes Ziel oder ein Wochenpreis freigeschaltet hat. */
    FREIGESCHALTET("rennen.freigeschaltet", Art.SATZ, "name", "posten"),

    ZIEL_GESTOERT("rennen.ziel.gestoert", Art.SATZ, "zeit"),

    /** Im Ziel nach einem Trainingslauf - nicht eingetragen [07.12.2026, B4]. */
    ZIEL_TRAINING("rennen.ziel.training", Art.SATZ),

    // --- Abgebrochen ----------------------------------------------------------------

    ABBRUCH_BEFEHL("rennen.abbruch.befehl", Art.SATZ, "titel"),
    ABBRUCH_AUSGESTIEGEN("rennen.abbruch.ausgestiegen", Art.SATZ, "titel"),
    ABBRUCH_VERLASSEN("rennen.abbruch.verlassen", Art.SATZ, "titel"),
    ABBRUCH_ZEITLIMIT("rennen.abbruch.zeitlimit", Art.SATZ, "titel", "minuten"),
    ABBRUCH_FLIEGEN("rennen.abbruch.fliegen", Art.SATZ, "titel"),
    ABBRUCH_SCHWUNG("rennen.abbruch.schwung", Art.SATZ, "titel"),
    ABBRUCH_GELANDET("rennen.abbruch.gelandet", Art.SATZ, "titel"),
    ABBRUCH_STAND("rennen.abbruch.stand", Art.SATZ, "titel"),
    NICHTS_ABZUBRECHEN("rennen.abbruch.nichts", Art.SATZ),

    // --- /rennen bestzeiten -----------------------------------------------------

    BESTZEITEN_WER("rennen.bestzeiten.wer", Art.SATZ),
    // --- Die Bestenliste als Tafel an der Strecke [06.12.2026] ------------------------

    TAFEL_KOPF("rennen.tafel.kopf", Art.SATZ, "titel"),
    TAFEL_WOCHE("rennen.tafel.woche", Art.SATZ),
    TAFEL_ZEILE("rennen.tafel.zeile", Art.SATZ, "platz", "name", "zeit"),
    TAFEL_LEER("rennen.tafel.leer", Art.SATZ),
    TAFEL_REKORD("rennen.tafel.rekord", Art.SATZ, "name", "zeit"),
    TAFEL_KEIN_REKORD("rennen.tafel.kein-rekord", Art.SATZ),

    BESTZEITEN_KOPF("rennen.bestzeiten.kopf", Art.SATZ, "titel"),
    BESTZEITEN_ZEILE("rennen.bestzeiten.zeile", Art.SATZ, "platz", "name", "zeit"),
    BESTZEITEN_LEER("rennen.bestzeiten.leer", Art.SATZ),
    BESTZEITEN_EIGENE("rennen.bestzeiten.eigene", Art.SATZ, "platz", "fahrer", "zeit"),
    BESTZEITEN_KEINE_EIGENE("rennen.bestzeiten.keine-eigene", Art.SATZ),
    BESTZEITEN_WOCHE("rennen.bestzeiten.woche", Art.SATZ, "name", "zeit"),

    // --- Der Wochenbeste ---------------------------------------------------------

    /** An alle, wenn die Woche abgeschlossen ist. */
    WOCHENBESTER("rennen.wochenbester.ansage", Art.SATZ, "titel", "name", "zeit"),

    /** An den Wochenbesten selbst, wenn er da ist. */
    WOCHENBESTER_DU("rennen.wochenbester.du", Art.SATZ, "titel", "zeit", "betrag"),

    // --- Das geplante Bootsrennen -------------------------------------------------

    ANMELDEN_OK("rennen.anmelden.ok", Art.SATZ, "startgeld", "topf", "wann"),
    ANMELDEN_SCHON("rennen.anmelden.schon", Art.SATZ, "wann"),
    ANMELDEN_GESCHLOSSEN("rennen.anmelden.geschlossen", Art.SATZ, "wann", "ab"),
    ANMELDEN_KEINES("rennen.anmelden.keines", Art.SATZ),
    ANMELDEN_VOLL("rennen.anmelden.voll", Art.SATZ, "plaetze"),
    ANMELDEN_ZU_WENIG("rennen.anmelden.zu-wenig", Art.SATZ, "startgeld", "guthaben"),
    ANMELDEN_GESTOERT("rennen.anmelden.gestoert", Art.SATZ),

    /** An alle, wenn die Anmeldung aufgeht. */
    ANSAGE_ANMELDUNG("rennen.regatta.ansage", Art.SATZ, "titel", "wann", "startgeld"),

    /** An jeden Starter, wenn er im Boot sitzt. */
    REGATTA_AUFRUF("rennen.regatta.aufruf", Art.SATZ, "titel", "sekunden"),

    /** Der Countdown an den Liegeplaetzen, das Startsignal und ein Fehlstart. */
    REGATTA_COUNTDOWN("rennen.regatta.countdown", Art.HANDBALKEN, "sekunden"),
    REGATTA_LOS("rennen.regatta.los", Art.HANDBALKEN),
    REGATTA_FEHLSTART("rennen.regatta.fehlstart", Art.HANDBALKEN),

    /** An alle: zu wenige Starter - jedes Startgeld ist zurueck. */
    REGATTA_ABGESAGT("rennen.regatta.abgesagt", Art.SATZ, "titel", "mindestens"),

    /** An einen Angemeldeten, fuer den beim Startsignal kein Boot frei war. */
    REGATTA_KEIN_BOOT("rennen.regatta.kein-boot", Art.SATZ, "betrag"),

    /** An einen Angemeldeten: sein Startgeld ist zurueck. */
    REGATTA_ERSTATTET("rennen.regatta.erstattet", Art.SATZ, "betrag"),

    REGATTA_ERGEBNIS("rennen.regatta.ergebnis", Art.SATZ, "titel", "topf"),
    REGATTA_PLATZ("rennen.regatta.platz", Art.SATZ, "platz", "name", "zeit", "preis"),

    /** An alle: niemand ist im Ziel - jedes Startgeld ist zurueck. */
    REGATTA_NIEMAND("rennen.regatta.niemand", Art.SATZ, "titel"),

    /** An den Sieger allein. */
    REGATTA_GEWONNEN("rennen.regatta.gewonnen", Art.SATZ, "platz", "preis"),

    // --- /rennen zuruecksetzen: das Team ------------------------------------------

    ZURUECKSETZEN_WER("rennen.zuruecksetzen.wer", Art.SATZ),
    ZURUECKSETZEN_UNBEKANNT("rennen.zuruecksetzen.unbekannt", Art.SATZ, "spieler"),
    ZURUECKSETZEN_NICHTS("rennen.zuruecksetzen.nichts", Art.SATZ, "spieler"),
    ZURUECKGESETZT("rennen.zuruecksetzen.erledigt", Art.SATZ, "spieler", "anzahl", "strecke");

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    RennSatz(String pfad, Art art, String... platzhalter) {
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
