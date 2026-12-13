package de.freimarken.paper;

import de.freimarken.kern.Tat;
import java.util.Set;

/**
 * Die Saetze von {@code /freistadt}.
 *
 * <p>Eine Datei je Bereich, wie bei {@link LadenSatz}: So teilen zwei gleichzeitig
 * arbeitende Haende nie dieselbe Datei. Die Nahtdatei dieses Bereichs ist
 * {@link Freistadttext}.
 *
 * <p><b>Was hier steht, ist der Vertrag und kein Wort.</b> Pfad, Art und die Namen der
 * Werte - der Wortlaut steht NUR in {@code sprache-vorlage.yml}.
 *
 * <p><b>Der Stadtname steht NICHT in der Sprachdatei</b>, dieselbe Entscheidung wie bei
 * den Ladeneinheiten: Er ist Spielereingabe, und dreihundert Staedte braeuchten dort
 * dreihundert Worte. Er geht als Blatt in den Satz - damit bleibt er Text und wird nie
 * zu einem Farbtag, das ein Spieler sich selbst ausgedacht hat.
 */
enum FreistadtSatz implements Satz {

    /** Die Ueberschrift von {@code /freistadt}. */
    KOPF("freistadt.kopf", Art.SATZ),

    /**
     * Eine Zeile der Liste - Name der Stadt, ihr Besitzer und ihre Feldnummer.
     *
     * <p>Die FELDNUMMER steht dabei und nicht die Blockkoordinate: Sie ist kurz, sie ist
     * die Adresse der Stadt, und wer hin will, tippt ohnehin {@code /warp freistadt}.
     */
    ZEILE("freistadt.zeile", Art.SATZ, "name", "besitzer", "feld"),

    /**
     * Es gibt noch keine Freistadt.
     *
     * <p>Eine eigene Zeile und nicht eine leere Liste: Wer nur die Ueberschrift sieht,
     * haelt es fuer einen Fehler. Erreichbar ab Werk - am ersten Tag ist die Welt leer.
     */
    LEER("freistadt.leer", Art.SATZ),

    /** Die Ueberschrift des {@link Verteiler}s auf dem Ankunftsfeld [E43n]. */
    VERTEILER_KOPF("freistadt.verteiler.kopf", Art.SATZ),

    /** Eine oeffentliche Stadt auf dem Verteiler - im Chat klickbar [E43n]. */
    VERTEILER_ZEILE("freistadt.verteiler.zeile", Art.SATZ, "name"),

    /** Noch keine Stadt mit Teleporter - die Tafel bleibt nicht leer stehen [E43n]. */
    VERTEILER_LEER("freistadt.verteiler.leer", Art.SATZ),

    /** Die letzte Tafelzeile: wie man hinkommt [E43n]. */
    VERTEILER_HINWEIS("freistadt.verteiler.hinweis", Art.SATZ),

    /**
     * Die Rueckfrage vor dem Gruenden - mit Name, Preis und Guthaben danach.
     *
     * <p>400.000 Mark sind kein Knopfdruck. Dieselbe Bauart wie bei
     * {@code /laden mieten}: Erst zeigen, was es kostet, dann {@code bestaetigen}.
     */
    FRAGE("freistadt.frage", Art.SATZ, "name", "preis", "danach"),

    /** Gegruendet - mit Name, Feldnummer und dem Befehl, der hinfuehrt. */
    GEGRUENDET("freistadt.gegruendet", Art.SATZ, "name", "feld"),

    /**
     * Der Name ist zu kurz oder zu lang.
     *
     * <p>Ein eigener Satz neben {@link #NAME_FALSCH}, kein Sammeltopf: Die Laenge nennt
     * zwei Zahlen, die Zeichen nennen die erlaubten. Wer beides in einen Satz legte,
     * liesse den Spieler raten, welches von beidem gemeint ist.
     */
    NAME_ZU_LANG("freistadt.absage.name-zu-lang", Art.SATZ, "kleinstens", "groesstens"),

    /** Der Name traegt Zeichen, die es nicht geben darf. */
    NAME_FALSCH("freistadt.absage.name-falsch", Art.SATZ),

    /** Der Name gehoert einer Welt - {@code /warp} waere danach mehrdeutig. */
    NAME_RESERVIERT("freistadt.absage.name-reserviert", Art.SATZ, "name"),

    /** Diesen Stadtnamen gibt es schon. */
    NAME_VERGEBEN("freistadt.absage.name-vergeben", Art.SATZ, "name"),

    /** Der Spieler hat so viele Staedte, wie sein Rang erlaubt. */
    GRENZE_ERREICHT("freistadt.absage.grenze-erreicht", Art.SATZ, "hoechstzahl"),

    /**
     * Die Zeile aus der {@code config.yml} unter {@link #GRENZE_ERREICHT}.
     *
     * <p>Nur die FARBE ist hier des Betreibers, der Wortlaut steht in
     * {@code hinweise.rang-werbung}. Gebaut wird sie in {@link Rangwerbung}. Unter
     * {@link #KEIN_FREIES_FELD} steht sie NICHT: Dort ist kein Rang der Grund, und ein
     * "mehr erlaubt ein hoeherer Rang" waere dann eine falsche Auskunft.
     */
    RANG_WERBUNG("freistadt.rang-werbung", Art.SATZ, "werbung"),

    /**
     * Alle Felder der Welt sind vergeben.
     *
     * <p>Ein eigener Satz neben {@link #GRENZE_ERREICHT}: Jener sagt "du hast genug",
     * dieser sagt "es gibt keine mehr". Wer beides gleich meldete, liesse einen Spieler
     * auf einen Rang sparen, der ihm nichts mehr bringt.
     */
    KEIN_FREIES_FELD("freistadt.absage.kein-freies-feld", Art.SATZ),

    /** Das Guthaben reicht nicht - mit Preis und dem, was fehlt. */
    ZU_WENIG_MARK("freistadt.absage.zu-wenig-mark", Art.SATZ, "preis", "fehlt"),

    /** Grundsteuerschuld des Spielers - Neukaufsperre (Gruenden und Grundstueckskauf). */
    STEUERSCHULD("freistadt.absage.steuerschuld", Art.SATZ),

    /** Es ging nicht durch: Gegruendet ist nichts, und gekostet hat es nichts. */
    GESTOERT("freistadt.absage.gestoert", Art.SATZ),

    /**
     * Ob gegruendet wurde, weiss niemand - aber Stadt und Preis gehen zusammen.
     *
     * <p>Nennt den Befehl, an dem der Spieler es selbst sieht: Ohne ihn gruendete er
     * womoeglich ein zweites Mal.
     */
    UNGEWISS("freistadt.absage.ungewiss", Art.SATZ),

    /** Die Freistaedtewelt fehlt oder ist falsch eingetragen. */
    KEINE_WELT("freistadt.absage.keine-welt", Art.SATZ),

    // --- Die Grundstuecke [Teil C2, 12.11.2026] ---------------------------------

    /**
     * Eine Ecke ist abgesteckt - und was noch fehlt.
     *
     * <p>EIN Satz fuer beide Ecken, mit {@code nummer} und {@code fehlt}: Zwei Saetze
     * waeren derselbe Satz mit einer anderen Zahl, und der Betreiber muesste beide
     * gleich halten.
     */
    ECKE("freistadt.grundstueck.ecke", Art.SATZ, "nummer", "x", "z", "zelle"),

    /** Die dritte Ecke beginnt eine NEUE Absteckung - das muss er lesen. */
    ECKE_NEU("freistadt.grundstueck.ecke-neu", Art.SATZ, "x", "z", "zelle"),

    /** Beide Ecken stehen - jetzt fehlt nur noch das Anlegen. */
    ECKEN_FERTIG("freistadt.grundstueck.ecken-fertig", Art.GEZAEHLT, "zellen"),

    /** Anlegen ohne Absteckung. */
    KEINE_ECKEN("freistadt.grundstueck.keine-ecken", Art.SATZ),

    /** Anlegen mit nur EINER Ecke. */
    EINE_ECKE("freistadt.grundstueck.eine-ecke", Art.SATZ),

    /** Zugeschnitten - mit Zuschnitt und Groesse. */
    ZUGESCHNITTEN("freistadt.grundstueck.zugeschnitten", Art.GEZAEHLT, "zuschnitt",
            "zellen", "bloecke"),

    /** Aufgeloest - die Flaeche faellt an die Stadt zurueck. */
    AUFGELOEST("freistadt.grundstueck.aufgeloest", Art.SATZ, "zuschnitt"),

    /** Die Ueberschrift der Grundstuecksliste. */
    GRUNDSTUECK_KOPF("freistadt.grundstueck.kopf", Art.SATZ, "stadt"),

    /** Eine Zeile der Grundstuecksliste. */
    GRUNDSTUECK_ZEILE("freistadt.grundstueck.zeile", Art.GEZAEHLT, "zuschnitt",
            "besitzer", "zellen"),

    /** Die Stadt hat noch kein Grundstueck. */
    GRUNDSTUECK_LEER("freistadt.grundstueck.leer", Art.SATZ),

    /** Die beiden Ecken liegen nicht im selben Stadtfeld. */
    NICHT_EIN_FELD("freistadt.grundstueck.nicht-ein-feld", Art.SATZ),

    /** Auf diesem Feld steht keine Stadt. */
    KEINE_STADT("freistadt.grundstueck.keine-stadt", Art.SATZ),

    /** Die Stadt gehoert einem anderen. */
    NICHT_DEINE_STADT("freistadt.grundstueck.nicht-deine-stadt", Art.SATZ),

    /** Die Flaeche ueberschneidet sich mit einem vorhandenen Grundstueck. */
    UEBERSCHNEIDUNG("freistadt.grundstueck.ueberschneidung", Art.SATZ),

    /** Mehr Zellen, als die Einstellung erlaubt. */
    ZU_GROSS("freistadt.grundstueck.zu-gross", Art.GEZAEHLT, "zellen", "hoechstens"),

    /** Hier liegt kein Grundstueck - beim Aufloesen. */
    KEIN_GRUNDSTUECK("freistadt.grundstueck.kein-grundstueck", Art.SATZ),

    /** Es gehoert einem anderen - beim Aufloesen. */
    NICHT_DEIN_GRUNDSTUECK("freistadt.grundstueck.nicht-dein-grundstueck", Art.SATZ),

    /** Die Ablage hat gestoert. */
    GRUNDSTUECK_GESTOERT("freistadt.grundstueck.gestoert", Art.SATZ),

    /** Ob ein Grundstueckskauf gilt, weiss niemand. */
    GRUNDSTUECK_UNGEWISS("freistadt.grundstueck.ungewiss", Art.SATZ),

    // --- Angebot und Verkauf [Teil C3, 12.11.2026] ------------------------------

    /** Zum Verkauf gestellt - mit dem Preis und dem Weg, wie ein anderer kauft. */
    ANGEBOTEN("freistadt.grundstueck.angeboten", Art.SATZ, "zuschnitt", "preis"),

    /**
     * Nach dem Angebot: der WIRKSAME Gebuehrsatz der Stadt - nur ueber 0 und nur bei einem
     * Preis, sonst waere es eine Zeile ohne Geldbewegung.
     */
    ANGEBOTEN_GEBUEHR("freistadt.grundstueck.angeboten-gebuehr", Art.SATZ, "prozent"),

    /** Zu VERSCHENKEN - ein eigener Satz, denn "fuer 0 Mark" liest sich falsch. */
    ANGEBOTEN_GRATIS("freistadt.grundstueck.angeboten-gratis", Art.SATZ, "zuschnitt"),

    /** Das Angebot ist zurueckgezogen. */
    ZURUECKGEZOGEN("freistadt.grundstueck.zurueckgezogen", Art.SATZ, "zuschnitt"),

    /** GEKAUFT - was der Kaeufer liest. */
    GEKAUFT("freistadt.grundstueck.gekauft", Art.SATZ, "zuschnitt", "preis",
            "verkaeufer"),

    /**
     * Gekauft, aber zu VERSCHENKEN - ein eigener Satz.
     *
     * <p>Wie bei {@link #ANGEBOTEN_GRATIS}: "fuer 0 Mark gekauft" liest sich wie ein
     * Fehler. Ein Geschenk ist etwas anderes als ein Kauf zum Preis null.
     */
    GEKAUFT_GRATIS("freistadt.grundstueck.gekauft-gratis", Art.SATZ, "zuschnitt",
            "verkaeufer"),

    /**
     * VERKAUFT - was der Verkaeufer liest, wenn er online ist.
     *
     * <p>Die erste Meldung dieses Bereichs an einen ZWEITEN Spieler. Ohne sie erfuehre
     * ein Verkaeufer nur aus {@code /mark verlauf}, dass sein Land weg ist - und das
     * sieht er erst, wenn er nachsieht.
     */
    VERKAUFT("freistadt.grundstueck.verkauft", Art.SATZ, "zuschnitt", "preis",
            "kaeufer"),

    /**
     * Die Kistenshops, die dem gekauften Grundstueck folgten [Prueferbefund B41] - was
     * der KAEUFER zusaetzlich liest. Ohne diesen Satz erfuhr er nichts davon, und ein
     * Ankauf des Alten haette unbemerkt von seinem Konto gezahlt. Der Ankauf ruht
     * ({@code Shopumschreibung}); der Satz sagt es und wie er ihn wieder einschaltet.
     */
    SHOPS_GEFOLGT("freistadt.grundstueck.shops-gefolgt", Art.GEZAEHLT, "anzahl"),

    /** Dieselbe Meldung ohne Geld - siehe {@link #GEKAUFT_GRATIS}. */
    VERKAUFT_GRATIS("freistadt.grundstueck.verkauft-gratis", Art.SATZ, "zuschnitt",
            "kaeufer"),

    /** Die Gebuehr, die dem Verkaeufer abgezogen wurde - nur wenn sie ueber 0 liegt. */
    VERKAUFT_GEBUEHR("freistadt.grundstueck.verkauft-gebuehr", Art.SATZ, "gebuehr",
            "prozent"),

    /** Dieses Grundstueck steht nicht zum Verkauf. */
    KEIN_ANGEBOT("freistadt.grundstueck.kein-angebot", Art.SATZ),

    /** Am eigenen Grundstueck wird nicht gekauft. */
    EIGENES_GRUNDSTUECK("freistadt.grundstueck.eigenes", Art.SATZ),

    /** Das Guthaben reicht nicht - der Satz nennt Preis UND Fehlbetrag. */
    GRUNDSTUECK_ZU_WENIG("freistadt.grundstueck.zu-wenig-mark", Art.SATZ, "preis",
            "fehlt"),

    /** Die Stadt des Besitzers hat Grundsteuerschuld - er bietet nichts an. */
    GRUNDSTUECK_STADT_STEUERSCHULD("freistadt.grundstueck.stadt-steuerschuld", Art.SATZ),
    /** Der Kaeufer vor einem Angebot des Stadtbesitzers bei Stadtschuld [08.12.2026]. */
    GRUNDSTUECK_STADT_GESPERRT("freistadt.grundstueck.stadt-gesperrt", Art.SATZ),

    /** Ein negativer Preis ist keiner. */
    PREIS_UNGUELTIG("freistadt.grundstueck.preis-ungueltig", Art.SATZ),

    /** Die Ueberschrift der Angebotsliste. */
    ANGEBOT_KOPF("freistadt.angebot.kopf", Art.SATZ),

    /** Eine Zeile der Angebotsliste - MIT Stadt, denn sie geht ueber alle Staedte. */
    ANGEBOT_ZEILE("freistadt.angebot.zeile", Art.SATZ, "zuschnitt", "preis",
            "besitzer"),

    /** Eine Zeile der Angebotsliste fuer ein Geschenk. */
    ANGEBOT_ZEILE_GRATIS("freistadt.angebot.zeile-gratis", Art.SATZ, "zuschnitt",
            "besitzer"),

    /** Es gibt kein einziges Angebot. */
    ANGEBOT_LEER("freistadt.angebot.leer", Art.SATZ),

    // --- Teil D: die Buergerrechte ---------------------------------------------

    /** Die Ueberschrift der Rechteliste - {@code stadt}. */
    RECHTE_KOPF("freistadt.rechte.kopf", Art.SATZ, "stadt"),

    /** Ein Recht, das die Buerger haben - {@code recht}. */
    RECHT_ERLAUBT("freistadt.rechte.erlaubt", Art.SATZ, "recht"),

    /** Ein Recht, das sie nicht haben - {@code recht}. */
    RECHT_GESPERRT("freistadt.rechte.gesperrt", Art.SATZ, "recht"),

    /** Die Fusszeile mit dem Weg zum Aendern. */
    RECHTE_HINWEIS("freistadt.rechte.hinweis", Art.SATZ),

    /** Ein Recht ist dazugekommen - {@code recht}. */
    RECHT_GEAENDERT("freistadt.rechte.geaendert", Art.SATZ, "recht"),

    /** Ein Recht ist weggenommen - {@code recht}. */
    RECHT_GENOMMEN("freistadt.rechte.genommen", Art.SATZ, "recht"),

    /** Es war schon so eingestellt - {@code recht}. */
    RECHT_SCHON_SO("freistadt.rechte.schon-so", Art.SATZ, "recht"),

    /** Er steht in einer fremden Stadt - {@code stadt}, {@code besitzer}. */
    RECHTE_NICHT_DEINE("freistadt.rechte.nicht-deine", Art.SATZ, "stadt", "besitzer"),

    /** Das Wort ist kein Recht - {@code wort}. */
    RECHT_UNBEKANNT("freistadt.rechte.unbekannt", Art.SATZ, "wort"),

    /**
     * Die drei Rechte als WORT - geholt ueber {@link #rechtewort(Tat)}.
     *
     * <p>Sie werden von keinem Zweig namentlich getippt, sondern ueber die
     * Familienfunktion gewaehlt - dieselbe Bauart wie die Buchungsgruende in
     * {@code MarkSatz.grundpfad}. Gedeckt sind sie darum in
     * {@code Sprachschluessel.familienDeckung}, und dass jedes Wort wirklich durch die
     * ausgelieferte Zeile geht, haelt {@code FreistadtBefehlTest}.
     */
    RECHTEWORT_BAUEN("freistadt.rechte.wort.bauen", Art.WORT),

    /** Siehe {@link #RECHTEWORT_BAUEN}. */
    RECHTEWORT_BENUTZEN("freistadt.rechte.wort.benutzen", Art.WORT),

    /** Siehe {@link #RECHTEWORT_BAUEN}. */
    RECHTEWORT_BEHAELTER("freistadt.rechte.wort.behaelter", Art.WORT),

    // --- Teil D5: die Stadtbuergerliste ----------------------------------------

    /** Die Ueberschrift der Buergerliste - {@code stadt}. */
    STADTBUERGER_KOPF("freistadt.stadtbuerger.kopf", Art.SATZ, "stadt"),

    /**
     * Die Zeile des STADTBESITZERS - {@code besitzer}.
     *
     * <p>Eine eigene Zeile und keine Buergerzeile, und das ist die Festlegung von Teil
     * D: Er ist kein Buerger seiner eigenen Stadt. Sein Recht kommt aus dem Besitz des
     * Feldes, und die Verfallsregel aus Plan 16 zaehlt ihn darum nicht mit.
     */
    STADTBUERGER_BESITZER("freistadt.stadtbuerger.besitzer", Art.SATZ, "besitzer"),

    /**
     * Ein Buerger und die Zahl seiner Grundstuecke - {@code name}, {@code anzahl}.
     *
     * <p>{@code Art.GEZAEHLT}, weil sich der WORTLAUT aendert: ein Grundstueck, zwei
     * GrundstueckE. Dieselbe Entscheidung wie bei {@link #GRUNDSTUECK_ZEILE}.
     */
    STADTBUERGER_ZEILE("freistadt.stadtbuerger.zeile", Art.GEZAEHLT, "name", "anzahl"),

    /** Die Stadt hat noch keine Buerger. */
    STADTBUERGER_LEER("freistadt.stadtbuerger.leer", Art.SATZ),

    // --- Teil E1: die Stadtkasse ----------------------------------------------

    /** Die Ueberschrift der Kasse - {@code stadt}, {@code stand}. */
    KASSE_KOPF("freistadt.kasse.kopf", Art.SATZ, "stadt", "stand"),

    // KEIN eigener Satz fuer eine VERLAUFSZEILE: Die baut Verlaufszeile, und zwar
    // dieselbe wie fuer /mark verlauf. Eine Buchung soll ueberall gleich aussehen -
    // mit einem zweiten Satz dafuer gaebe es zwei Formen derselben Zeile, und die
    // zweite bekaeme die naechste Verbesserung nicht mit.

    /**
     * In der Kasse war noch nie etwas.
     *
     * <p>Diese Zeile MUSS es geben, und zwar aus demselben Grund wie bei den
     * Stadtbuergern: Ab Werk steht {@code verkaufsgebuehr-prozent} auf 0, eine Stadt
     * nimmt also gar nichts ein. Wer nur die Ueberschrift sieht, haelt es fuer einen
     * Fehler - und das ist der Normalfall.
     */
    KASSE_LEER("freistadt.kasse.leer", Art.SATZ),

    /** Abgehoben - {@code betrag}, {@code rest}. */
    KASSE_ABGEHOBEN("freistadt.kasse.abgehoben", Art.SATZ, "betrag", "rest"),

    /**
     * Ob abgehoben wurde, weiss niemand - das Geld liegt aber auf genau einem der beiden
     * Konten. Der Verlauf der Kasse zeigt, auf welchem.
     */
    KASSE_UNGEWISS("freistadt.kasse.ungewiss", Art.SATZ),

    /** Die Stadt hat Grundsteuerschuld - Abheben gesperrt, Einzahlen frei. */
    KASSE_STEUERSCHULD("freistadt.kasse.steuerschuld", Art.SATZ),

    /**
     * So viel liegt nicht darin - {@code stand}.
     *
     * <p>Die Zahl kommt MIT, damit ein Spieler ausrechnen kann, was fehlt - dieselbe
     * Entscheidung wie bei der Absage eines Grundstueckskaufs.
     */
    KASSE_ZU_WENIG("freistadt.kasse.zu-wenig", Art.SATZ, "stand"),

    /**
     * Das STADTRECHT ist gekauft - ab jetzt darf hier gehandelt werden.
     *
     * <p>NENNT DEN REST, nicht nur den Preis: Der Besitzer hat gerade aus der
     * Stadtkasse gezahlt, und die naechste Ladengebuehr kommt daraus auch. Eine
     * Antwort ohne den Stand liesse ihn nachsehen gehen.
     */
    STADTRECHT_GEKAUFT("freistadt.stadtrecht.gekauft", Art.SATZ, "preis", "rest"),

    /** Die Stadt hat das Recht schon - ein zweites Mal zahlt niemand. */
    STADTRECHT_SCHON("freistadt.stadtrecht.schon", Art.SATZ),

    /**
     * Der Betreiber hat den Preis auf 0 gestellt - es ist nicht noetig.
     *
     * <p>Ein eigener Satz und nicht {@link #STADTRECHT_SCHON}: Jener sagt "du hast
     * bezahlt", dieser "hier zahlt niemand". Wer das zweite liest und das erste
     * erwartet, sucht eine Buchung, die es nie gab.
     */
    STADTRECHT_NICHT_NOETIG("freistadt.stadtrecht.nicht-noetig", Art.SATZ),

    /** So viel liegt nicht in der Stadtkasse - mit beiden Zahlen. */
    STADTRECHT_ZU_WENIG("freistadt.stadtrecht.zu-wenig", Art.SATZ, "preis",
            "stand"),

    /** Die Stadt hat Grundsteuerschuld - kein Stadtrecht, bis sie bezahlt ist. */
    STADTRECHT_STEUERSCHULD("freistadt.stadtrecht.steuerschuld", Art.SATZ),

    // --- Die Ausbaustufen [07.12.2026, C1] ------------------------------------

    /** Zuschnitt oder Angebot ausserhalb der nutzbaren Flaeche der Ausbaustufe. */
    AUSSERHALB_AUSBAU("freistadt.grundstueck.ausserhalb-ausbau", Art.SATZ),

    /** Der Stand: {@code stufe} von {@code hoechste}, nutzbar {@code kante}. */
    AUSBAU_STAND("freistadt.ausbau.stand", Art.SATZ, "stufe", "hoechste", "kante"),

    /** Die naechste Stufe mit Preis, Kante und Gebuehr - und wie man sie kauft. */
    AUSBAU_NAECHSTE("freistadt.ausbau.naechste", Art.SATZ, "stufe", "preis", "kante",
            "gebuehr", "stand"),

    /** Schon die hoechste Stufe - Auskunft, kein Fehler. */
    AUSBAU_HOECHST("freistadt.ausbau.hoechst", Art.SATZ),

    /** Ausgebaut - mit dem Rest der Stadtkasse. */
    AUSBAU_GEKAUFT("freistadt.ausbau.gekauft", Art.SATZ, "stufe", "kante", "preis", "rest"),

    /** Die Ansage an die Buerger der Stadt. */
    AUSBAU_ANSAGE("freistadt.ausbau.ansage", Art.SATZ, "stadt", "stufe", "kante"),

    /** Der Ausbau ist auf diesem Server abgeschaltet. */
    AUSBAU_AUS("freistadt.ausbau.aus", Art.SATZ),

    /** Die bestaetigte Stufe ist nicht die naechste - nichts gebucht. */
    AUSBAU_VERALTET("freistadt.ausbau.veraltet", Art.SATZ, "stufe"),

    /** So viel liegt nicht in der Stadtkasse. */
    AUSBAU_ZU_WENIG("freistadt.ausbau.zu-wenig", Art.SATZ, "preis", "stand"),

    /** Grundsteuerschuld - kein Ausbau. */
    AUSBAU_STEUERSCHULD("freistadt.ausbau.steuerschuld", Art.SATZ),

    /** Ob der Ausbau ankam, ist ungewiss. */
    AUSBAU_UNGEWISS("freistadt.ausbau.ungewiss", Art.SATZ),

    // --- Die Verkaufsgebuehr je Stadt [Nutzer 07.12.2026] ---------------------

    /** Der wirksame Satz und der Bereich, in dem der Besitzer setzen kann. */
    GEBUEHR_STAND("freistadt.gebuehr.stand", Art.SATZ, "stadt", "prozent", "untergrenze",
            "hoechst"),

    /** Derselbe Stand, wenn keine hoehere Stufe mehr erlaubt - ohne den Hinweis darauf. */
    GEBUEHR_STAND_HOECHST("freistadt.gebuehr.stand-hoechst", Art.SATZ, "stadt", "prozent",
            "untergrenze", "hoechst"),

    /** Gesetzt - mit dem Satz, der jetzt gilt. */
    GEBUEHR_GESETZT("freistadt.gebuehr.gesetzt", Art.SATZ, "prozent"),

    /** Ausserhalb von Untergrenze bis Hoechstgebuehr - nichts gesetzt. */
    GEBUEHR_BEREICH("freistadt.gebuehr.bereich", Art.SATZ, "untergrenze", "hoechst"),

    /** Ohne Ausbaustufen setzt keine Stadt ihre Gebuehr - es gilt der Grundwert. */
    GEBUEHR_AUS("freistadt.gebuehr.aus", Art.SATZ, "prozent"),

    /** Die Kasse einer fremden Stadt - {@code stadt}, {@code besitzer}. */
    KASSE_NICHT_DEINE("freistadt.kasse.nicht-deine", Art.SATZ, "stadt", "besitzer"),

    // --- Teil E2: der Regeltext -----------------------------------------------

    /** Die Ueberschrift der Regeln - {@code stadt}. */
    REGELN_KOPF("freistadt.regeln.kopf", Art.SATZ, "stadt"),

    /**
     * Der Regeltext selbst - {@code text}.
     *
     * <p>Eine EIGENE Zeile und nicht in den Kopf hineingesetzt, und das ist hier
     * wichtiger als sonst: Der Text ist SPIELEREINGABE. Weil die Sprache erst parst
     * und dann ersetzt, kommt ein {@code <red>} darin zeichengleich beim Leser an -
     * waere der Text in den Wortlaut gespleisst, waere er wirklich rot, und ein
     * Stadtbesitzer koennte sich eine Serverdurchsage bauen.
     */
    REGELN_ZEILE("freistadt.regeln.zeile", Art.SATZ, "text"),

    /**
     * Diese Stadt hat noch keine Regeln - {@code stadt}.
     *
     * <p>Diese Zeile MUSS es geben: Ab Werk hat jede Stadt keine, und wer nur die
     * Ueberschrift sieht, haelt es fuer einen Fehler. Sie nennt ausserdem den Befehl,
     * denn genau hier sucht ihn ein Stadtbesitzer.
     */
    REGELN_LEER("freistadt.regeln.leer", Art.SATZ, "stadt"),

    /** Die Regeln stehen jetzt. */
    REGELN_GESETZT("freistadt.regeln.gesetzt", Art.SATZ),

    /** Die Regeln sind weg. */
    REGELN_GELOESCHT("freistadt.regeln.geloescht", Art.SATZ),

    /** Genau dieser Text stand schon da. */
    REGELN_SCHON_SO("freistadt.regeln.schon-so", Art.SATZ),

    /** Es gab gar keine Regeln zu loeschen. */
    REGELN_WAR_LEER("freistadt.regeln.war-leer", Art.SATZ),

    /** Der Text ist zu lang - {@code groesstens}, {@code hat}. */
    REGELN_ZU_LANG("freistadt.regeln.zu-lang", Art.SATZ, "groesstens", "hat"),

    /** Der Text zeigt nichts oder traegt ein unsichtbares Zeichen [10.12.2026]. */
    REGELN_UNBRAUCHBAR("freistadt.regeln.unbrauchbar", Art.SATZ),

    /** Die Regeln einer fremden Stadt - {@code stadt}, {@code besitzer}. */
    REGELN_NICHT_DEINE("freistadt.regeln.nicht-deine", Art.SATZ, "stadt",
            "besitzer"),

    // --- Das Ende einer Stadt [Teil E6] ---------------------------------------

    /**
     * Die Rueckfrage beim Aufgeben - {@code stadt}, {@code erstattung}, {@code kasse},
     * {@code zusammen}, {@code danach}.
     *
     * <p><b>Alle drei Zahlen</b>, und nicht nur die Summe: Ein Besitzer soll
     * nachrechnen koennen, woher sie kommt. Mit einer einzigen Zahl haelt er die
     * Stadtkasse fuer vergessen oder die Erstattung fuer hoeher als sie ist.
     *
     * <p>{@code danach} ist der Befehl zum Bestaetigen, wie bei {@code freistadt.frage}:
     * Eine Rueckfrage ohne den Befehl, der sie beantwortet, ist eine Sackgasse.
     */
    AUFGABE_FRAGE("freistadt.aufgabe.frage", Art.SATZ, "stadt", "erstattung", "kasse",
            "zusammen", "danach"),

    /** Dieselbe Rueckfrage fuer das Team - mit {@code besitzer} statt der Anrede. */
    RAEUMUNG_FRAGE("freistadt.aufgabe.raeumung-frage", Art.SATZ, "stadt", "erstattung",
            "kasse", "zusammen", "danach"),

    /**
     * Zusatz beider Rueckfragen: ein geplantes Stadtfest wird abgesagt [E20, Pruefer 19] - je
     * Fest mit Paket und Beginn [E22].
     */
    ENDE_FEST("freistadt.aufgabe.fest", Art.SATZ, "paket", "beginn", "erstattung"),

    /**
     * Dasselbe ohne Erstattung (absage-erstattung-prozent 0 oder ein Paket ohne Preis) [E22]:
     * das Fest faellt weg, nichts geht zurueck - ein eigener Satz statt "0 Mark zurueck".
     */
    FEST_OHNE_ERSTATTUNG("freistadt.aufgabe.fest-ohne-erstattung", Art.SATZ, "paket",
            "beginn"),

    /**
     * Den getippten Stadtnamen gibt es nicht - {@code name} [Teil E6].
     *
     * <p>Ein eigener Satz und nicht freistadt.grundstueck.keine-stadt: Jener sagt "hier
     * steht keine Stadt" und gilt fuer einen STANDORT. Das Team tippt einen NAMEN, und
     * "hier steht keine" waere darauf keine Antwort - es steht vielleicht meilenweit
     * entfernt.
     */
    AUFGABE_NAME_UNBEKANNT("freistadt.aufgabe.name-unbekannt", Art.SATZ, "name"),

    /** Die Stadt ist weg - {@code stadt}, {@code zusammen}. */
    AUFGABE_BEENDET("freistadt.aufgabe.beendet", Art.SATZ, "stadt", "zusammen"),

    /**
     * In der Stadt gehoert noch jemand anderem ein Grundstueck - {@code stadt}.
     *
     * <p>Der Satz, ohne den dieser Befehl ein Diebstahl waere: Ein Stadtbuerger hat
     * sein Grundstueck BEZAHLT. Er nennt darum auch den Ausweg - zurueckkaufen kann der
     * Stadtbesitzer.
     */
    AUFGABE_NOCH_BUERGER("freistadt.aufgabe.noch-buerger", Art.SATZ, "stadt"),

    /**
     * Die Stadt hat Grundsteuerschuld - {@code stadt}. Aufgeben zahlt die Kasse aus, und
     * das ist bis zum Begleichen gesperrt. Nennt den Ausweg: /steuer zahlen.
     */
    AUFGABE_STEUERSCHULD("freistadt.aufgabe.steuerschuld", Art.SATZ, "stadt"),

    /**
     * Ein Ende, das nicht durchging - und eine Rueckfrage, die nicht lesen konnte. Es ist
     * nichts geschehen.
     *
     * <p>Ein eigener Satz und nicht {@link #GESTOERT}: Jener spricht vom Gruenden.
     */
    AUFGABE_GING_NICHT("freistadt.aufgabe.ging-nicht", Art.SATZ),

    /**
     * Ob die Stadt beendet ist, weiss niemand - aber Stadt und Geld gehen zusammen.
     *
     * <p>Darum schickt der Satz niemanden zum Betreiber, sondern zur Liste: Steht die Stadt
     * noch darin, ist nichts geschehen; fehlt sie, ist alles ausgezahlt.
     */
    AUFGABE_UNGEWISS("freistadt.aufgabe.ungewiss", Art.SATZ),

    // --- Der Verfall [Teil E5] ------------------------------------------------

    /**
     * Die erste Warnung - {@code stadt}, {@code tage} [Plan 16].
     *
     * <p><b>Zwei Stufen und nicht zwei verschickte Nachrichten</b>: Welche ein Besitzer
     * liest, entscheidet allein der Abstand zum Verfall. Die Begruendung steht bei
     * {@code Verfallsregel} - kurz: Ein Zaehler "schon gewarnt" an der Stadtzeile waere
     * eine zweite Wahrheit, er stuende falsch, sobald eine Nachricht verloren geht, und
     * er machte aus einem Besuch keine Entwarnung.
     *
     * <p>{@code tage} statt eines Datums: Ein Datum muesste in der Zone des Servers
     * gelesen werden, und der Spieler sitzt vielleicht in einer anderen. "Noch 42 Tage"
     * ist in jeder Zone dasselbe.
     */
    VERFALL_WARNUNG_FRUEH("freistadt.verfall.warnung-frueh", Art.GEZAEHLT, "stadt",
            "tage"),

    /**
     * Die zweite, dringendere Warnung - dieselben Werte.
     *
     * <p>Ein EIGENER Satz und nicht derselbe mit anderer Zahl: Wer zwei Wochen vor dem
     * Verfall denselben Ton liest wie zwei Monate davor, liest ihn nicht mehr. Dass es
     * zwei sind, ist der ganze Sinn von zwei Stufen.
     */
    VERFALL_WARNUNG_SPAET("freistadt.verfall.warnung-spaet", Art.GEZAEHLT, "stadt",
            "tage"),

    /**
     * Die Frist ist ABGELAUFEN, der Lauf hat sie aber noch nicht abgeraeumt - {@code stadt}.
     *
     * <p>Ein EIGENER Satz und nicht {@code warnung-spaet} mit 0 Tagen [23.11.2026]:
     * {@code Verfallsregel.resttage} ist fuer {@code FAELLIG} immer 0, und ein
     * {@code GEZAEHLT}-Satz nimmt bei 0 die Mehrzahlform - der Besitzer las "verfaellt in
     * 0 Tagen!". Keine der beiden Formen von {@code warnung-spaet} meint diesen Fall; die
     * ausgelieferte Datei sagt selbst, die Einzahlform stehe fuer den LETZTEN Tag.
     *
     * <p>{@code Art.SATZ} und kein {@code tage}: Es gibt hier keine Zahl, die stimmen
     * koennte. Dringender als "jetzt" wird es nicht, und die {@code VERFALLEN}-Zeile waere
     * eine Luege - die Stadt steht in diesem Augenblick noch auf {@code Zustand.AKTIV}.
     */
    VERFALL_FAELLIG("freistadt.verfall.faellig", Art.SATZ, "stadt"),

    /**
     * Die Stadt IST verfallen - {@code stadt}.
     *
     * <p>Gelesen beim Beitritt, und zwar so lange, bis der Besitzer sie betritt. Kein
     * Platzhalter fuer Tage: Es gibt keine mehr.
     *
     * <p><b>Sagt ausdruecklich, dass nichts verloren ist</b>: Feld, Name und Guthaben
     * bleiben, und Betreten weckt die Stadt. Ohne diesen Satz hielte ein Besitzer seine
     * 400.000 Mark fuer verbrannt und suchte den Betreiber.
     */
    VERFALL_VERFALLEN("freistadt.verfall.verfallen", Art.SATZ, "stadt"),

    /**
     * Sie ist wieder aufgewacht - {@code stadt}.
     *
     * <p>Gesendet in dem Augenblick, in dem der Besuchsstempel den Besitzer in seiner
     * verfallenen Stadt sieht. Ohne diese Zeile waere die Wiederbelebung unsichtbar: Er
     * steht dort, darf ploetzlich bauen und weiss nicht, warum.
     */
    VERFALL_AUFGEWACHT("freistadt.verfall.aufgewacht", Art.SATZ, "stadt"),

    /**
     * Sie kann gerade NICHT aufwachen - {@code stadt} [37d].
     *
     * <p>Ihr Schmuck liess sich vor dem Wecken nicht raeumen, und sie bleibt verfallen.
     * Ohne diese Zeile stuende der Besitzer in seiner Stadt, duerfte nicht bauen und
     * wuesste nicht, warum. Gesendet einmal je Stadt und Tag, nicht jede Minute.
     */
    VERFALL_WECKEN_GESTOERT("freistadt.verfall.wecken-gestoert", Art.SATZ, "stadt"),

    // --- Die Auflage [Teil E3] ------------------------------------------------

    /**
     * Was einer Stadt zur Auflage fehlt - die drei Worte dazu.
     *
     * <p><b>Hier und nicht bei {@code ReiseSatz}</b>, wo sie bis zum 17.11.2026
     * standen: Sie gehoeren der AUFLAGE und nicht einem ihrer beiden Riegel. Seit E3b
     * setzt sie auch die Ladenabsage an einem Shopschild als {@code was} ein - unter
     * {@code warp.} haette der naechste Leser sie beim falschen Befehl gesucht, und
     * eine zweite Kopie daneben waere die zweite Wahrheit.
     *
     * <p>Gewaehlt werden sie an EINER Stelle, {@code Sprachschluessel.auflagenwort} -
     * ein {@code switch} ohne {@code default}, also bricht ein vierter Grund die
     * Uebersetzung und nicht das Spiel.
     */
    AUFLAGE_OHNE_REGELN("freistadt.auflage.ohne-regeln", Art.WORT),
    AUFLAGE_OHNE_BUERGER("freistadt.auflage.ohne-buerger", Art.WORT),
    AUFLAGE_OHNE_BEIDES("freistadt.auflage.ohne-beides", Art.WORT),

    /**
     * Die Substanz ist da, aber das STADTRECHT ist nicht gekauft.
     *
     * <p>Ein eigenes Wort und nicht eines der drei darueber: Jene nennen fehlende
     * SUBSTANZ (Regeltext, Buerger) - hier fehlt Geld, und das ist eine andere Absage
     * mit einem anderen naechsten Schritt. Wer liest "es fehlt ein Buerger", schreibt
     * keine Regeln; wer liest "das Stadtrecht fehlt", kauft es.
     */
    AUFLAGE_OHNE_STADTRECHT("freistadt.auflage.ohne-stadtrecht", Art.WORT),

    /**
     * Die Stadt hat ihren letzten Stadtbuerger verloren (Rueckkauf, Aufloesen) und
     * erfuellt die Auflage nicht mehr [B43] - an den Stadtbesitzer, wenn er online ist.
     * {@code was} ist eines der Auflagenworte, {@code folge} eines der drei Worte darunter.
     */
    AUFLAGE_VERLOREN("freistadt.auflage-verloren", Art.SATZ, "stadt", "was", "folge"),

    /**
     * Ein Ende oder Aufloesen, das an stehenden Kistenshops scheiterte [B43 Nacharbeit] -
     * {@code orte} sind die Schildstellen "x/y/z, x/y/z". Ohne Orte (Ablage stumm) bleibt
     * der allgemeine Stoerungssatz.
     */
    SHOPS_STEHEN("freistadt.shops-stehen", Art.SATZ, "orte"),

    /** Was dann ruht - gewaehlt an EINER Stelle, {@code Sprachschluessel.auflagenfolge}. */
    AUFLAGE_FOLGE_TELEPORTER("freistadt.auflage-folge.teleporter", Art.WORT),
    AUFLAGE_FOLGE_LADENRECHT("freistadt.auflage-folge.ladenrecht", Art.WORT),
    AUFLAGE_FOLGE_BEIDES("freistadt.auflage-folge.beides", Art.WORT);

    /**
     * Das Wort zu einem Buergerrecht.
     *
     * <p>Ein {@code switch} OHNE Vorgabezweig, und das ist der Riegel: Ein viertes
     * {@link Tat} bricht die Uebersetzung, und zwar an dieser Stelle mit Zeilennummer.
     * Mit einem Vorgabezweig stuende dort eines Tages das Wort fuer "bauen" an einem
     * Recht, das etwas anderes meint.
     */
    public static FreistadtSatz rechtewort(Tat recht) {
        return switch (recht) {
            case BAUEN -> RECHTEWORT_BAUEN;
            case BENUTZEN -> RECHTEWORT_BENUTZEN;
            case BEHAELTER -> RECHTEWORT_BEHAELTER;
        };
    }

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;

    FreistadtSatz(String pfad, Art art, String... platzhalter) {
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

    /**
     * Kein Satz dieses Bereichs darf leer sein.
     *
     * <p>Jeder ist eine ganze Zeile an einen Spieler. Eine leere Absage waere ein Befehl,
     * der nichts tut und nichts sagt - und 400.000 Mark, von denen der Spieler nicht
     * weiss, ob sie weg sind.
     */
    @Override
    public boolean darfLeerSein() {
        return false;
    }
}
