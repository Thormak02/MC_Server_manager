package de.freimarken.paper;

import de.freimarken.kern.Taetigkeit;
import java.util.Set;

/**
 * Die Saetze von {@code /beruf}.
 *
 * <p>Acht Dateien statt einer, eine je Bauschritt: So teilen zwei gleichzeitig arbeitende
 * Haende nie dieselbe Datei. Die Dateien dieses Schrittes sind {@code Beruftext} und
 * {@code BerufeBefehle}.
 *
 * <p><b>Was hier steht, ist der Vertrag und kein Wort.</b> Pfad, Art und die Namen der
 * Werte - der Wortlaut steht NUR in {@code sprache-vorlage.yml}. Deshalb ist die
 * Platzhalterprobe nicht selbstbezueglich: Wer beim Abschreiben einem Satz seinen
 * {@code {name}} wegnimmt, bekommt eine rote Probe und keinen stummen Fehler.
 *
 * <p><b>Die Eigenheit dieses Bereichs: Der Name eines Berufes steht NICHT hier.</b> Er hat
 * eine eigene Datei, {@link Berufsname}, und zwar weil er kein fester Schluessel ist -
 * welche Berufe es gibt, entscheidet die {@code config.yml}, und der Betreiber darf dort
 * einen hinzufuegen. Eine Konstante je Beruf waere ein Plugin, das man neu bauen muss, um
 * einen Beruf anzulegen. Jeder Satz hier, der {@code {name}} einsetzt, bekommt sein Wort
 * von dort.
 *
 * <p><b>Kein eigenes Wort fuer eine DAUER.</b> Die Sperrfrist wird mit
 * {@code Spielzeittext.dauer} geschrieben, also mit denselben vier Formen wie jede andere
 * Dauer dieses Plugins ({@code spielzeit.dauer.*}). Ein zweiter Satz "{stunden} Stunden"
 * waere eine zweite Rechnung fuer dieselbe Frage, und zwei Rechnungen laufen eines Tages
 * auseinander - dann liest ein Spieler an einer Stelle "2 h 05 min" und an der anderen
 * "2 Stunden" fuer dieselbe Frist.
 *
 * <p><b>Kein {@link Art#GEZAEHLT} und kein {@link Art#HANDBALKEN}</b>, und das ist
 * nachgezaehlt. Vier Saetze tragen eine Zahl, und keiner braucht dafuer zwei Formen: Die
 * Platzzeilen nennen zwei Zahlen ({@code {gehalten}} von {@code {erlaubt}}) und lesen
 * sich in beiden Faellen gleich, und die zwei Absagen zu vollen Plaetzen stellen die Zahl
 * in eine Klammer ("kein Platz mehr fuer einen Grundberuf (erlaubt: 2)") statt sie an ein
 * gezaehltes Hauptwort zu haengen. Letzteres war der erste Entwurf - "Du haeltst schon 1
 * Spezialisierungen" - und die Wahl stand dann zwischen einer erfundenen Einzahlform und
 * einem falschen Satz. Die Klammer loest beides, und die Datei bleibt bei einer Zeile je
 * Absage. {@code sendActionBar} benutzt {@code /beruf} nicht; ein Beruf wird im Chat
 * gewaehlt und nicht im Augenwinkel.
 *
 * <p><b>Marke {@code HALB IN KRAFT (Verdienst):}</b> Solange Teil E fehlt, sagt kein Satz
 * dieses Bereichs, was ein Beruf EINBRINGT. Das ist keine Luecke in der Datei, sondern
 * eine Luecke im Spiel - und solange sie besteht, muss die Datei es sagen, damit der
 * Betreiber nicht nach einer Zeile sucht, die es noch nicht gibt.
 */
enum BerufSatz implements Satz {

    // --- /beruf liste ----------------------------------------------------------

    /** Die Ueberschrift ueber der Liste aller Berufe. */
    LISTE_KOPF("beruf.liste.kopf", Art.SATZ),

    /** Ein Grundberuf, zu dem es keine Spezialisierung gibt. */
    LISTE_BERUF("beruf.liste.beruf", Art.SATZ, "name"),

    /**
     * Ein Grundberuf MIT seinen Spezialisierungen.
     *
     * <p>Zwei Saetze und nicht einer mit leerem Wert: Ein Grundberuf ohne Spezialisierung
     * bekaeme sonst einen Gedankenstrich und dahinter nichts, und der Betreiber koennte
     * das nicht abstellen, ohne den Satz fuer alle anderen zu verstuemmeln.
     */
    LISTE_BERUF_MIT("beruf.liste.beruf-mit", Art.SATZ, "name", "spezialisierungen"),

    /**
     * Was zwischen zwei Spezialisierungen steht.
     *
     * <p>{@link Satz#LEER_ERLAUBT}, wie die zwei Trenner der Weltenliste: Ein Trenner
     * sendet keine Zeile, sondern laesst zwei Namen aneinanderstossen. Wer ihn leer
     * laesst, bekommt "steinmetzjuwelier" - haesslich, aber seine Entscheidung und kein
     * verstummter Satz.
     */
    LISTE_TRENNER("beruf.liste.trenner", Art.WORT, Satz.LEER_ERLAUBT),

    /**
     * Es gibt gar keine Berufe.
     *
     * <p>Erreichbar bleibt dieser Satz nur fuer einen Server, der die Liste erst noch
     * fuellt: Ist sie leer, bleibt Freimarken aus - aber {@code /beruf liste} laeuft dann
     * auch nicht. Er steht trotzdem in der Datei, weil ein Satz, den das Plugin kennt,
     * dort stehen MUSS; und weil die Liste mit Teil E auch wieder kuerzer werden kann.
     */
    LISTE_LEER("beruf.liste.leer", Art.SATZ),

    /** Die Fusszeile der Liste: wie man einen waehlt. */
    LISTE_FUSS("beruf.liste.fuss", Art.SATZ),

    // --- /beruf stand ----------------------------------------------------------

    /** Die Ueberschrift ueber dem eigenen Stand. */
    STAND_KOPF("beruf.stand.kopf", Art.SATZ),

    /**
     * Er hat noch nie einen Beruf gewaehlt.
     *
     * <p>Nicht dasselbe wie "du haeltst gerade keinen": Wer alles abgelegt hat, hat eine
     * leere Liste UND eine laufende Sperrfrist, und der liest {@link #STAND_FRIST} dazu.
     */
    STAND_KEINER("beruf.stand.keiner", Art.SATZ),

    /** Ein gehaltener Grundberuf. */
    STAND_GRUNDBERUF("beruf.stand.grundberuf", Art.SATZ, "name"),

    /** Eine gehaltene Spezialisierung - mit dem Grundberuf, auf dem sie aufbaut. */
    STAND_SPEZIALISIERUNG("beruf.stand.spezialisierung", Art.SATZ, "name", "grundberuf"),

    /**
     * Wie viele Grundberufsplaetze belegt sind.
     *
     * <p>Je Rolle ein eigener Satz, nicht einer mit vier Zahlen: So kann der Betreiber die
     * zwei Zeilen umstellen, und so steht nirgends eine Zeile ueber Spezialisierungen bei
     * einem Server, der keine hat.
     */
    STAND_PLAETZE_GRUNDBERUFE("beruf.stand.plaetze.grundberufe", Art.SATZ, "gehalten",
            "erlaubt"),

    /** Dasselbe fuer die Spezialisierungen. */
    STAND_PLAETZE_SPEZIALISIERUNGEN("beruf.stand.plaetze.spezialisierungen", Art.SATZ,
            "gehalten", "erlaubt"),

    /**
     * Die Sperrfrist laeuft noch - mit der Restzeit.
     *
     * <p>Die Zahl kommt aus {@code Berufsregel.restfrist}, derselben Rechnung, die auch
     * die Absage benutzt. Zwei Rechnungen fuer dieselbe Frist liefen eines Tages
     * auseinander, und der Spieler las eine Zahl, nach der er trotzdem abgewiesen wird.
     */
    STAND_FRIST("beruf.stand.frist", Art.SATZ, "dauer"),

    /** Was ein Wechsel kostet - damit es nicht erst in der Absage steht. */
    STAND_GEBUEHR("beruf.stand.gebuehr", Art.SATZ, "betrag"),

    // --- Die zwei Zusagen ------------------------------------------------------

    /** Gewaehlt. Ohne Betrag: Waehlen ist immer gratis. */
    GEWAEHLT("beruf.gewaehlt", Art.SATZ, "name"),

    /** Abgelegt - mit dem Betrag, der dafuer gebucht wurde. */
    VERLASSEN("beruf.verlassen.getan", Art.SATZ, "name", "betrag"),

    /**
     * Die Rueckfrage VOR dem kostenpflichtigen Ablegen - wie bei {@code /parzelle aufgeben}.
     *
     * <p>{@code {name}} ist das WORT, {@code {schluessel}} das, was er tippen muss. Zwei
     * Werte und nicht einer: Der Satz enthaelt die Befehlszeile zum Abschreiben, und dort
     * steht der Schluessel aus der {@code config.yml}; im Text davor steht das Wort aus
     * dieser Datei. Mit nur einem Wert waere entweder die Befehlszeile falsch oder der
     * Text technisch.
     */
    VERLASSEN_WARNUNG("beruf.verlassen.warnung", Art.SATZ, "name", "schluessel", "betrag",
            "dauer"),

    // --- Die Absagen, eine je Ausgang des Urteils ------------------------------

    /**
     * Diesen Beruf gibt es nicht - mit der Eingabe, wie sie getippt wurde.
     *
     * <p>{@code {eingabe}} und nicht {@code {name}}: Hier gibt es kein Wort aus der
     * Sprachdatei, denn es gibt den Beruf nicht. Der Spieler soll lesen, was er getippt
     * hat.
     */
    ABSAGE_UNBEKANNT("beruf.absage.unbekannt", Art.SATZ, "eingabe"),

    /** Er haelt ihn schon. */
    ABSAGE_SCHON_GEHALTEN("beruf.absage.schon-gehalten", Art.SATZ, "name"),

    /** Er haelt ihn nicht - es gibt nichts abzulegen. */
    ABSAGE_NICHT_GEHALTEN("beruf.absage.nicht-gehalten", Art.SATZ, "name"),

    /** Alle Grundberufsplaetze sind besetzt - mit der Platzgrenze. */
    ABSAGE_GRUNDBERUFE_VOLL("beruf.absage.grundberufe-voll", Art.SATZ, "erlaubt"),

    /** Alle Spezialisierungsplaetze sind besetzt - mit deren eigener Grenze. */
    ABSAGE_SPEZIALISIERUNG_VOLL("beruf.absage.spezialisierung-voll", Art.SATZ, "erlaubt"),

    /**
     * Ihm fehlt das Recht, ueberhaupt eine Spezialisierung zu halten.
     *
     * <p>OHNE den Namen des Rechts: Ein Spieler kann mit {@code freimarken.beruf.*}
     * nichts anfangen, und wer ihm das Recht gibt, liest es in der Datei des
     * Rechteplugins. Die Rangwerbung aus {@code hinweise.rang-werbung} haengt der Satz
     * nicht selbst an - sie gehoert in den Satz, wenn der Betreiber sie dort will.
     */
    ABSAGE_OHNE_RECHT("beruf.absage.ohne-recht", Art.SATZ),

    /** Ihm fehlt der Grundberuf, den diese Spezialisierung voraussetzt - sein Wort. */
    ABSAGE_GRUNDBERUF_FEHLT("beruf.absage.grundberuf-fehlt", Art.SATZ, "name"),

    /**
     * Der Grundberuf bleibt, solange seine Spezialisierung steht - mit DEREN Wort.
     *
     * <p>{@code {name}} ist hier die Spezialisierung und nicht der Beruf, den er ablegen
     * wollte: Sie ist das, was er zuerst ablegen muss. Der Name des Grundberufes stuende
     * schon in seinem eigenen Befehl.
     */
    ABSAGE_TRAEGT_SPEZIALISIERUNG("beruf.absage.traegt-spezialisierung", Art.SATZ, "name"),

    /** Die Sperrfrist laeuft noch - dieselbe Zahl wie in {@link #STAND_FRIST}. */
    ABSAGE_SPERRFRIST("beruf.absage.sperrfrist", Art.SATZ, "dauer"),

    /** Das Geld reicht nicht - die Gebuehr und was er hat. */
    ABSAGE_GELD_FEHLT("beruf.absage.geld-fehlt", Art.SATZ, "betrag", "guthaben"),

    // --- Drei Absagen, die nicht aus dem Urteil kommen -------------------------

    /**
     * Die Konsole hat keinen Beruf.
     *
     * <p>Sie bekommt keine Absage, die wie ein unbekannter Befehl klingt, sondern den
     * Grund: Ein Beruf haengt an einem Spieler. Grau und nicht rot - es ist nichts kaputt.
     */
    ABSAGE_KEINE_KONSOLE("beruf.absage.keine-konsole", Art.SATZ),

    /**
     * Zwei Befehle in derselben Sekunde - der Stand, auf dem geurteilt wurde, gilt nicht
     * mehr.
     *
     * <p>Das ist die sichtbare Seite der Zusage "geschrieben wird gegen einen erwarteten
     * Stand": Die Ablage hat NICHTS getan, und der Spieler soll es noch einmal versuchen.
     * Ohne diesen Satz schwiege der Befehl - und ein Spieler, der nichts liest, haelt ihn
     * fuer kaputt.
     */
    ABSAGE_GLEICHZEITIG("beruf.absage.gleichzeitig", Art.SATZ),

    // --- Die Berufsstufen [08.12.2026, E2, J1] ----------------------------------

    /** Die Ueberschrift von /beruf stufe. */
    STUFE_KOPF("beruf.stufe.kopf", Art.SATZ),
    /** Er haelt keinen Grundberuf - nichts zu steigern. */
    STUFE_KEINER("beruf.stufe.keiner", Art.SATZ),
    /** Ein Grundberuf mit Stufe und der naechsten samt Preis. */
    STUFE_ZEILE("beruf.stufe.zeile", Art.SATZ, "name", "stufe", "prozent", "naechste",
            "preis", "lohn"),
    /** Ein Grundberuf auf der hoechsten Stufe. */
    STUFE_ZEILE_HOECHSTE("beruf.stufe.zeile-hoechste", Art.SATZ, "name", "stufe", "prozent"),
    /** Das Angebot vor dem Kauf - Bestaetigen bucht. */
    STUFE_ANGEBOT("beruf.stufe.angebot", Art.SATZ, "name", "naechste", "preis", "lohn",
            "schluessel"),
    /** Gekauft. */
    STUFE_GEKAUFT("beruf.stufe.gekauft", Art.SATZ, "name", "stufe", "lohn", "betrag"),
    /** Kauf ist aus (berufsstufen.an: false). */
    STUFE_ABSAGE_AUS("beruf.stufe.absage.aus", Art.SATZ),
    /** Kein Grundberuf - Stufen gibt es nur fuer Grundberufe. */
    STUFE_ABSAGE_KEIN_GRUNDBERUF("beruf.stufe.absage.kein-grundberuf", Art.SATZ, "eingabe"),
    /** Er haelt den Beruf nicht. */
    STUFE_ABSAGE_NICHT_GEHALTEN("beruf.stufe.absage.nicht-gehalten", Art.SATZ, "name"),
    /** Schon die hoechste Stufe. */
    STUFE_ABSAGE_HOECHSTE("beruf.stufe.absage.hoechste", Art.SATZ, "name"),
    /** Das Geld reicht nicht. */
    STUFE_ABSAGE_GELD("beruf.stufe.absage.geld-fehlt", Art.SATZ, "betrag", "guthaben"),
    /** Ob die Buchung ankam, ist ungewiss. */
    STUFE_ABSAGE_UNGEWISS("beruf.stufe.absage.ungewiss", Art.SATZ),
    /** Kaufen nur beim Zunftmeister [J2-Nachzug] - der Stand geht ueberall. */
    STUFE_ABSAGE_ORT("beruf.stufe.absage.ort", Art.SATZ),
    /** Die Tafel am Aushang im Zunfthaus [08.12.2026, J1-Rest]: Kopf, je Stufe, Fuss. */
    STUFE_TAFEL_KOPF("beruf.stufe.tafel.kopf", Art.SATZ),
    /** {nr} {stufe} {preis} {lohn} - eine Stufe auf der Tafel. */
    STUFE_TAFEL_ZEILE("beruf.stufe.tafel.zeile", Art.SATZ, "nr", "stufe", "preis", "lohn"),
    STUFE_TAFEL_FUSS("beruf.stufe.tafel.fuss", Art.SATZ),

    // --- Die Faehigkeiten [08.12.2026, E2, J2] -----------------------------------

    /** Aktiviert: {name} wirkt {dauer} Sekunden. */
    FAEHIGKEIT_GUT("beruf.faehigkeiten.gut", Art.SATZ, "name", "dauer"),
    /** Aktiviert, wirkt sofort (Dauer 0): {name} - es gibt keine Dauer zu nennen. */
    FAEHIGKEIT_GUT_SOFORT("beruf.faehigkeiten.gut-sofort", Art.SATZ, "name"),
    /** Die Dauer ist um. */
    FAEHIGKEIT_ENDE("beruf.faehigkeiten.ende", Art.SATZ, "name"),
    /** Kopf von /beruf faehigkeit. */
    FAEHIGKEIT_KOPF("beruf.faehigkeiten.kopf", Art.SATZ),
    /** Er haelt keinen Beruf mit Faehigkeiten. */
    FAEHIGKEIT_KEINE("beruf.faehigkeiten.keine", Art.SATZ),
    FAEHIGKEIT_ZEILE_BEREIT("beruf.faehigkeiten.zeile.bereit", Art.SATZ, "name", "schluessel"),
    FAEHIGKEIT_ZEILE_ABKLINGEN("beruf.faehigkeiten.zeile.abklingen", Art.SATZ, "name",
            "sekunden"),
    FAEHIGKEIT_ZEILE_STUFE("beruf.faehigkeiten.zeile.stufe", Art.SATZ, "name", "stufe"),
    FAEHIGKEIT_ZEILE_BALD("beruf.faehigkeiten.zeile.kommt-bald", Art.SATZ, "name"),
    FAEHIGKEIT_ABSAGE_UNBEKANNT("beruf.faehigkeiten.absage.unbekannt", Art.SATZ, "eingabe"),
    FAEHIGKEIT_ABSAGE_BALD("beruf.faehigkeiten.absage.kommt-bald", Art.SATZ, "name"),
    FAEHIGKEIT_ABSAGE_BERUF("beruf.faehigkeiten.absage.kein-beruf", Art.SATZ, "name", "beruf"),
    FAEHIGKEIT_ABSAGE_STUFE("beruf.faehigkeiten.absage.stufe", Art.SATZ, "name", "beruf",
            "stufe"),
    FAEHIGKEIT_ABSAGE_FRIEDEN("beruf.faehigkeiten.absage.frieden", Art.SATZ, "name"),
    FAEHIGKEIT_ABSAGE_WELT("beruf.faehigkeiten.absage.welt", Art.SATZ, "name"),
    FAEHIGKEIT_ABSAGE_LAEUFT("beruf.faehigkeiten.absage.laeuft", Art.SATZ, "name"),
    FAEHIGKEIT_ABSAGE_ABKLINGEN("beruf.faehigkeiten.absage.abklingen", Art.SATZ, "name",
            "sekunden"),
    FAEHIGKEIT_ABSAGE_WETTBEWERB("beruf.faehigkeiten.absage.wettbewerb", Art.SATZ, "name"),
    /** Messband [J4]: Punkt A gesetzt - {x} {y} {z} ohne Tausenderpunkt. */
    FAEHIGKEIT_MESSBAND_A("beruf.faehigkeiten.messband.punkt-a", Art.SATZ, "x", "y", "z"),
    /** Messband: Punkt B gesetzt. */
    FAEHIGKEIT_MESSBAND_B("beruf.faehigkeiten.messband.punkt-b", Art.SATZ, "x", "y", "z"),
    /** Messband: die Masse von A bis B, beide Ecken eingeschlossen. */
    FAEHIGKEIT_MESSBAND_MASS("beruf.faehigkeiten.messband.mass", Art.SATZ, "breite", "hoehe",
            "tiefe", "bloecke"),
    /** Lockruf [J4b]: Er schaut auf kein Tier der Liste - {name}. */
    FAEHIGKEIT_LOCKRUF_ZIEL("beruf.faehigkeiten.lockruf.kein-ziel", Art.SATZ, "name"),
    /** Lockruf: Er steht auf Grund, auf dem er nicht bauen darf - {name}. */
    FAEHIGKEIT_LOCKRUF_ORT("beruf.faehigkeiten.lockruf.ort", Art.SATZ, "name"),
    /** Lockruf: Kein Tier der Art darf kommen - {name}. */
    FAEHIGKEIT_LOCKRUF_KEINE("beruf.faehigkeiten.lockruf.keine", Art.SATZ, "name"),
    /** Geruest [J4g]: Kein freier Platz in der Schnellleiste fuer den Leihstapel - {name}. */
    FAEHIGKEIT_GERUEST_PLATZ("beruf.faehigkeiten.geruest.platz", Art.SATZ, "name"),
    /** Feldwerkbank [J4b]: Titel des Wahlmenues. */
    FAEHIGKEIT_FELDWERKBANK_TITEL("beruf.faehigkeiten.feldwerkbank.titel", Art.SATZ),
    FAEHIGKEIT_FELDWERKBANK_WERKBANK("beruf.faehigkeiten.feldwerkbank.werkbank", Art.SATZ),
    FAEHIGKEIT_FELDWERKBANK_STEINSAEGE("beruf.faehigkeiten.feldwerkbank.steinsaege",
            Art.SATZ),
    FAEHIGKEIT_FELDWERKBANK_WEBSTUHL("beruf.faehigkeiten.feldwerkbank.webstuhl", Art.SATZ),
    /** Feldwerkbank: die Zeile unter jedem Knopf. */
    FAEHIGKEIT_FELDWERKBANK_ERKLAERUNG("beruf.faehigkeiten.feldwerkbank.erklaerung",
            Art.SATZ),

    // --- Die Fertigkeiten [11.12.2026, C39] -------------------------------------

    /** Aufstieg in der Fertigkeitsstufe eines Berufs - im Chat. */
    FERTIGKEIT_AUFSTIEG("beruf.fertigkeiten.aufstieg", Art.SATZ, "name", "stufe"),
    /** Mit dem Aufstieg ist eine Faehigkeit frei geworden. */
    FERTIGKEIT_FREI("beruf.fertigkeiten.frei", Art.SATZ, "name", "faehigkeit"),
    /** /beruf fertigkeiten: Ueberschrift. */
    FERTIGKEIT_KOPF("beruf.fertigkeiten.kopf", Art.SATZ),
    /** Er haelt keinen Beruf. */
    FERTIGKEIT_KEINER("beruf.fertigkeiten.keiner", Art.SATZ),
    /** Die Fertigkeiten sind abgeschaltet. */
    FERTIGKEIT_AUS("beruf.fertigkeiten.aus", Art.SATZ),
    /** Der Stand ist gerade nicht lesbar. */
    FERTIGKEIT_UNBEKANNT("beruf.fertigkeiten.unbekannt", Art.SATZ),
    /** Je Grundberuf: Stufe, Erfahrung und was die naechste Stufe verlangt. */
    FERTIGKEIT_ZEILE("beruf.fertigkeiten.zeile", Art.SATZ, "name", "stufe", "erfahrung",
            "bis"),
    /** Je Grundberuf auf der hoechsten Stufe. */
    FERTIGKEIT_ZEILE_HOECHSTE("beruf.fertigkeiten.zeile-hoechste", Art.SATZ, "name", "stufe",
            "erfahrung"),
    /** Eine freie Faehigkeit mit ihrer Chance. */
    FERTIGKEIT_FAEHIGKEIT("beruf.fertigkeiten.faehigkeit", Art.SATZ, "faehigkeit", "chance"),
    /** Die naechste Freischaltung. */
    FERTIGKEIT_NAECHSTE("beruf.fertigkeiten.naechste", Art.SATZ, "faehigkeit", "stufe"),
    /** Das Wort fuer die Faehigkeit Doppelter Ertrag. */
    FERTIGKEIT_ART_DOPPELTER_ERTRAG("beruf.fertigkeiten.art.doppelter-ertrag", Art.WORT),
    /** Das Wort fuer die Faehigkeit Reiche Beute [P44]. */
    FERTIGKEIT_ART_REICHE_BEUTE("beruf.fertigkeiten.art.reiche-beute", Art.WORT),

    // --- Der Verdienst: zwei Handbalken ----------------------------------------

    /**
     * Was die letzten Sekunden eingebracht haben - ueber dem Gegenstandsgurt.
     *
     * <p>{@link Art#HANDBALKEN} und nicht SATZ, und das ist die Entscheidung dieses
     * Schrittes: Eine Chatzeile je Auszahlung waere ein Regen, und gar nichts zu zeigen
     * liesse einen neuen Spieler den Fehler bei sich suchen. Der Handbalken sagt es
     * sofort und verschwindet von selbst; gesendet wird hoechstens einmal je Sekunde.
     *
     * <p>Der Betrag kommt aus {@code waehrung.pfennige} und nicht aus
     * {@code waehrung.betrag}: Es sind meistens Pfennige, und "0 Mark" waere die falsche
     * Antwort an einen, der gerade arbeitet.
     */
    VERDIENST_HANDBALKEN("beruf.verdienst.handbalken", Art.HANDBALKEN, "betrag"),

    /**
     * Der Tagesdeckel ist erreicht - ab hier bringt Arbeit nichts mehr.
     *
     * <p>Diese Zeile MUSS es geben: Am Deckel verfaellt, was gesammelt ist, und ohne eine
     * Meldung arbeitete ein Spieler weiter fuer nichts. Sie steht auf demselben
     * Handbalken und loest die andere ab, solange der Deckel haelt.
     */
    VERDIENST_DECKEL("beruf.verdienst.deckel", Art.HANDBALKEN),

    /**
     * Diese EINE Taetigkeit bringt in dieser Stunde nichts mehr ein.
     *
     * <p>Nicht dasselbe wie der Tagesdeckel, und darum ein eigener Satz: Der Deckel gilt
     * fuer alles und den ganzen Tag, die Stundenmenge nur fuer diese Arbeit und nur fuer
     * diese Stunde - wer sie erreicht hat, kann etwas anderes tun. Ein gemeinsamer Satz
     * schickte den Spieler ins Bett, obwohl er noch ernten darf.
     */
    VERDIENST_STUNDENMENGE("beruf.verdienst.stundenmenge", Art.HANDBALKEN,
            "taetigkeit"),

    /**
     * Die sechs Taetigkeiten als WORT - eingesetzt in den Satz darueber.
     *
     * <p><b>Konstanten und keine offene Familie</b>, anders als bei {@link Berufsname}:
     * Welche Taetigkeiten es gibt, entscheidet das PROGRAMM und nicht die
     * {@code config.yml} - jede braucht einen eigenen Ereigniszweig. Was man nicht
     * eintragen kann, soll auch nicht aussehen wie ein Eintrag.
     *
     * <p>Gefunden werden sie ueber {@link #taetigkeitswort}, also ueber den Namen der
     * Aufzaehlung und nicht ueber eine Zuordnungstabelle daneben. Dass zu JEDER
     * Taetigkeit eine Konstante gehoert, prueft {@code BerufslisteTest} - sonst faellt
     * eine fehlende erst dann auf, wenn ein Spieler die Grenze erreicht.
     */
    TAETIGKEIT_ABBAUEN("beruf.taetigkeit.abbauen", Art.WORT),
    TAETIGKEIT_SETZEN("beruf.taetigkeit.setzen", Art.WORT),
    TAETIGKEIT_ERNTEN("beruf.taetigkeit.ernten", Art.WORT),
    TAETIGKEIT_FISCHEN("beruf.taetigkeit.fischen", Art.WORT),
    TAETIGKEIT_TOETEN("beruf.taetigkeit.toeten", Art.WORT),
    TAETIGKEIT_ZUECHTEN("beruf.taetigkeit.zuechten", Art.WORT),
    /** Das Wort fuer die Verdienst-Ereignisse [J44]. */
    TAETIGKEIT_EREIGNIS("beruf.taetigkeit.ereignis", Art.WORT),

    /**
     * Die Ablage antwortet nicht.
     *
     * <p>Wie {@code spielzeit.nicht-lesbar} und aus demselben Grund: Die Zahl fehlt, der
     * Server laeuft weiter, und der Spieler soll nicht raten, warum nichts kommt. Im
     * Protokoll steht daneben die Ausnahme mit der UUID.
     */
    ABSAGE_NICHT_LESBAR("beruf.absage.nicht-lesbar", Art.SATZ);

    private final String pfad;
    private final Art art;
    private final Set<String> platzhalter;
    private final boolean leerErlaubt;

    BerufSatz(String pfad, Art art, String... platzhalter) {
        this(pfad, art, false, platzhalter);
    }

    BerufSatz(String pfad, Art art, boolean leerErlaubt, String... platzhalter) {
        this.pfad = pfad;
        this.art = art;
        this.platzhalter = Set.of(platzhalter);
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

    /**
     * Das Wort zu einer Taetigkeit.
     *
     * <p><b>Ein erschoepfender {@code switch} und kein zusammengebauter Name.</b> Der
     * naheliegende Weg - {@code valueOf("TAETIGKEIT_" + taetigkeit.name())} - hat zwei
     * Nachteile, und beide sind handfest: Eine fehlende Konstante faellt erst auf, wenn
     * ein Spieler die Grenze erreicht, und keine der Konstanten steht dann woertlich im
     * Quelltext - {@code GrenzeTest} meldet sie als unbenutzt und kann einen echten
     * Fund nicht mehr von diesem unterscheiden.
     *
     * <p>So ist eine neue Taetigkeit ein BAUFEHLER: Der {@code switch} ist ein Ausdruck
     * ohne {@code default}, und der Uebersetzer verlangt jeden Fall. Das ist die
     * frueheste Stelle, an der dieser Fehler auffallen kann.
     *
     * <p>Das ist auch der Unterschied zu den BERUFEN: Jene stehen in der
     * {@code config.yml} und koennen darum nicht abgezaehlt werden ({@link Berufsname}).
     * Taetigkeiten stehen im Programm.
     */
    static BerufSatz taetigkeitswort(Taetigkeit taetigkeit) {
        if (taetigkeit == null) {
            throw new IllegalArgumentException("Ohne Taetigkeit gibt es kein Wort");
        }
        return switch (taetigkeit) {
            case ABBAUEN -> TAETIGKEIT_ABBAUEN;
            case SETZEN -> TAETIGKEIT_SETZEN;
            case ERNTEN -> TAETIGKEIT_ERNTEN;
            case FISCHEN -> TAETIGKEIT_FISCHEN;
            case TOETEN -> TAETIGKEIT_TOETEN;
            case ZUECHTEN -> TAETIGKEIT_ZUECHTEN;
            case EREIGNIS -> TAETIGKEIT_EREIGNIS;
        };
    }
}
