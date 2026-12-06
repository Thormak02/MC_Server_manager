package de.freimarken.paper;

import java.util.Set;

/**
 * Was ein Spieler zur Schnitzeljagd in Altfurt liest - Startknopf, Stempel, {@code /jagd}
 * und der Aushang am Markt [06.12.2026].
 *
 * <p><b>Raetsel, Tipp und Ort einer Station stehen hier nicht.</b> Sie kommen mit der
 * Station aus der {@code config.yml} (geschrieben von der Bauseite) und werden als Blatt
 * EINGESETZT - je Raetselzeile ein eigener Satz {@link #RAETSEL_ZEILE}.
 *
 * <p><b>Die Jagd verraet keine Station vorab</b>: Der Ort kommt erst NACH dem Stempel, und
 * die Liste mit Koordinaten ist ein eigener Zweig mit eigenem Recht fuer das Team.
 */
enum JagdSatz implements Satz {

    // --- Startknopf und Stempel -------------------------------------------------
    /** Der Lauf hat eben begonnen - darunter das erste Raetsel. */
    GESTARTET("jagd.gestartet", Art.SATZ, "von"),
    /** Das Zeitlimit war um, der Startknopf beginnt von vorn. */
    NEU_BEGONNEN("jagd.neu-begonnen", Art.SATZ, "von"),
    /** Ein Zweitlauf: zaehlt nicht fuer den Wochenbesten - "geschafft" zahlt noch. */
    ZWEITLAUF("jagd.zweitlauf", Art.SATZ, "betrag"),
    /** Ein Zweitlauf, und "geschafft" zahlt nichts mehr (schon bezahlt oder ohne Mark). */
    ZWEITLAUF_OHNE_BELOHNUNG("jagd.zweitlauf-ohne-belohnung", Art.SATZ),
    /** Der Stempelpass - {@code /jagd} und der Startknopf bei laufender Jagd. */
    STEMPELPASS("jagd.stempelpass", Art.SATZ, "stempel", "von"),
    /** Die Kopfzeile eines Raetsels. */
    RAETSEL_KOPF("jagd.raetsel-kopf", Art.SATZ, "nummer", "von"),
    /** EINE Zeile des Raetsels - je Zeile ein Satz. */
    RAETSEL_ZEILE("jagd.raetsel-zeile", Art.SATZ, "zeile"),
    /** Ein Stempel - mit dem Ort, den man jetzt kennen darf. */
    GESTEMPELT("jagd.gestempelt", Art.SATZ, "ort", "stempel", "von"),
    /** Der letzte Stempel. */
    GESCHAFFT("jagd.geschafft", Art.SATZ, "zeit", "von"),
    /** Die Mark fuer "geschafft" - nur, wenn es welche gab. */
    BELOHNUNG("jagd.belohnung", Art.SATZ, "betrag"),
    /** Kosmetik, die eine Belohnung freigeschaltet hat. */
    FREIGESCHALTET("jagd.freigeschaltet", Art.SATZ, "name", "posten"),
    /** Diese Woche schon geschafft. */
    SCHON_FERTIG("jagd.schon-fertig", Art.SATZ, "zeit"),
    /** Das Zeitlimit ist um. */
    ABGELAUFEN("jagd.abgelaufen", Art.SATZ),
    /** Die Jagd ist aus oder hat keine Station. */
    KEINE("jagd.keine", Art.SATZ),
    /** Die Ablage hat nicht geantwortet. */
    GESTOERT("jagd.gestoert", Art.SATZ),

    // --- /jagd ---------------------------------------------------------------------
    /** Diese Woche noch nicht begonnen. */
    KEIN_LAUF("jagd.kein-lauf", Art.SATZ),
    /** {@code /jagd} auf der Konsole. */
    KEINE_KONSOLE("jagd.keine-konsole", Art.SATZ),
    /** Der Tipp zur aktuellen Station. */
    TIPP("jagd.tipp", Art.SATZ, "tipp"),
    /** Der Tipp kommt erst spaeter. */
    TIPP_NOCH_NICHT("jagd.tipp-noch-nicht", Art.SATZ, "minuten"),

    // --- Der Wochenbeste -------------------------------------------------------------
    /** An alle: der Schnellste der vergangenen Woche. */
    WOCHENBESTER("jagd.wochenbester", Art.SATZ, "name", "zeit"),
    /** An ihn selbst: was er bekommt. */
    WOCHENBESTER_DU("jagd.wochenbester-du", Art.SATZ, "zeit", "betrag"),

    // --- /jagd liste, neu, zuruecksetzen: das Team --------------------------------------
    LISTE_KOPF("jagd.liste.kopf", Art.SATZ, "alle"),
    /** Eine Station der Woche, mit ihrer Nummer. */
    LISTE_WOCHE("jagd.liste.woche", Art.SATZ, "nummer", "name", "ort", "block"),
    /** Eine Station des Vorrats. */
    LISTE_ZEILE("jagd.liste.zeile", Art.SATZ, "name", "ort", "bereich", "block"),
    /** Wie viele diese Woche fertig sind, und der bisher Schnellste. */
    LISTE_STAND("jagd.liste.stand", Art.SATZ, "fertige", "name", "zeit"),
    /** Wie viele fertig sind - noch ohne Schnellsten. */
    LISTE_STAND_LEER("jagd.liste.stand-leer", Art.SATZ),
    /** {@code /jagd neu}. */
    NEU_GEZOGEN("jagd.neu.erledigt", Art.SATZ, "verfallen", "von"),
    ZURUECKSETZEN_WER("jagd.zuruecksetzen.wer", Art.SATZ),
    ZURUECKSETZEN_UNBEKANNT("jagd.zuruecksetzen.unbekannt", Art.SATZ, "spieler"),
    ZURUECKSETZEN_NICHTS("jagd.zuruecksetzen.nichts", Art.SATZ, "spieler"),
    /** Zurueckgesetzt - der neue Lauf zaehlt fuer den Wochenbesten. */
    ZURUECKGESETZT("jagd.zuruecksetzen.erledigt", Art.SATZ, "spieler"),
    /** Zurueckgesetzt - der neue Lauf ist ein Zweitlauf. */
    ZURUECKGESETZT_ZWEITLAUF("jagd.zuruecksetzen.erledigt-zweitlauf", Art.SATZ, "spieler"),
    /** Die Ablage hat beim Lesen nicht geantwortet. */
    NICHT_LESBAR("jagd.nicht-lesbar", Art.SATZ),

    // --- Der Aushang am Markt (je Satz genau eine Zeile) ---------------------------------
    TAFEL_KOPF("jagd.tafel.kopf", Art.SATZ),
    TAFEL_TEXT("jagd.tafel.text", Art.SATZ, "von"),
    TAFEL_BELOHNUNG("jagd.tafel.belohnung", Art.SATZ, "geschafft", "bester"),
    TAFEL_FERTIGE("jagd.tafel.fertige", Art.SATZ, "fertige"),
    TAFEL_BESTER("jagd.tafel.bester", Art.SATZ, "name", "zeit"),
    TAFEL_KEIN_BESTER("jagd.tafel.kein-bester", Art.SATZ),
    TAFEL_AUS("jagd.tafel.aus", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    JagdSatz(String pfad, Art art, String... platzhalter) {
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
