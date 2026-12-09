package de.freimarken.kern;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Wo Besitz dauerhaft liegt - als Schnittstelle, damit der Kern die Datenbank nicht kennt.
 *
 * <p>Das ist die Umsetzung von E7 aus dem Plan: Der Zugriff liegt hinter einer
 * Schnittstelle, der Umstieg von einer Ablage auf eine andere ist dann ein
 * Konfigurationswert statt einer Wanderung durch den Spielcode.
 *
 * <p>Zwei Zusagen, auf die sich der Kern verlaesst und die jede Umsetzung einhalten muss:
 *
 * <ul>
 *   <li>Was {@link #anlegen} zurueckgibt, ist dauerhaft gespeichert. Kein "wird schon
 *       irgendwann geschrieben" - sonst verliert ein Absturz Besitz, und das ist der
 *       Fehler, den Spieler nie verzeihen.
 *   <li>{@link #finde} ist die Wahrheit. Ein Zwischenspeicher darueber ist erlaubt, aber
 *       er muss bei jeder Aenderung ungueltig werden - sobald ein zweiter Server dazukommt,
 *       ist alles andere falsch.
 * </ul>
 */
public interface BesitzLager {

    /** Die Parzelle an dieser Stelle, falls vergeben. */
    Optional<Parzelle> finde(String welt, int x, int z);

    /** Alle Parzellen dieses Spielers in dieser Welt, nach Nummer sortiert. */
    List<Parzelle> vonSpieler(String welt, UUID spieler);

    /** Wie viele Parzellen dieser Spieler in dieser Welt haelt. */
    int anzahlVon(String welt, UUID spieler);

    /**
     * Eine Parzelle vergeben.
     *
     * @throws IllegalStateException wenn die Stelle schon vergeben ist - der Aufrufer
     *                               haette vorher fragen muessen, und ein stilles
     *                               Ueberschreiben waere Besitzverlust
     */
    Parzelle anlegen(String welt, int x, int z, UUID eigentuemer, long preis);

    /**
     * Eine Freistadt gruenden - ein ganzes Stadtfeld auf einmal.
     *
     * <p>Ein EIGENER Weg und kein {@code art}-Parameter an {@link #anlegen}: Beide
     * Umsetzungen fuehren ihre Art als Literal und begruenden das im Quelltext. Ein
     * durchgereichter Parameter kippte diese Entscheidung still - danach koennte jeder
     * Aufrufer jede Art erzeugen, auch eine GRUPPE ohne Kinder.
     *
     * <p><b>x und z sind FELDnummern</b>, keine Blockkoordinaten - genau wie bei
     * {@link #anlegen} Parzellennummern stehen. Die Umrechnung macht der
     * {@link Stadtfeldplan}. Dadurch bleibt {@link #finde} auch fuer eine Freistadt eine
     * Punktabfrage, und die Schutzwache braucht keinen zweiten Weg.
     *
     * @param name der genormte Stadtname, siehe {@link Stadtname#genormt}
     * @throws IllegalStateException wenn das Feld schon vergeben oder der Name schon
     *                               benutzt ist - BEIDES ist ein Riegel der Ablage und
     *                               keine Pruefung des Aufrufers. Eine Pruefung davor
     *                               haette zwischen Fragen und Schreiben eine Luecke,
     *                               und zwei Spieler, die gleichzeitig tippen, bekaemen
     *                               denselben Namen.
     */
    Parzelle freistadtAnlegen(String welt, int feldX, int feldZ, UUID eigentuemer,
                              long preis, String name);

    /**
     * Eine Meerinsel nehmen - ein ganzes Inselfeld auf einmal [Schritt 10].
     *
     * <p>Der DRITTE Weg neben {@link #anlegen} und {@link #freistadtAnlegen}, und aus
     * demselben Grund wie jener: Jede Umsetzung fuehrt ihre Art als LITERAL. Ein
     * durchgereichter {@code art}-Parameter liesse jeden Aufrufer jede Art erzeugen, auch
     * eine GRUPPE ohne Kinder.
     *
     * <p><b>x und z sind FELDnummern</b>, keine Blockkoordinaten - wie bei
     * {@link #freistadtAnlegen}. Die Umrechnung macht der {@link Inselplan}. Dadurch
     * bleibt {@link #finde} auch fuer eine Insel eine Punktabfrage, und die Schutzwache
     * braucht keinen zweiten Weg.
     *
     * <p><b>Eine Insel hat KEINEN Namen und KEINE Kasse</b>, und darum hat dieser Weg
     * auch kein Namensargument: Sie ist Eigentum und keine Siedlung. Die vier Spalten,
     * die nur eine Freistadt fuellt - Name, Kasse, Regeln, Besuchstag -, bleiben leer;
     * {@link Parzelle} weist eine Zeile ab, die sie trotzdem traegt.
     *
     * @throws IllegalStateException wenn das Feld schon vergeben ist - ein Riegel der
     *                               Ablage und keine Pruefung des Aufrufers. Eine
     *                               Pruefung davor haette zwischen Fragen und Schreiben
     *                               eine Luecke, und zwei Spieler, die gleichzeitig
     *                               tippen, bekaemen dasselbe Feld
     */
    Parzelle werderAnlegen(String welt, int feldX, int feldZ, UUID eigentuemer,
                           long preis);

    /**
     * Eine Skyblockinsel nehmen - ein ganzes Wolkenfeld auf einmal [Schritt 11].
     *
     * <p>Der VIERTE Weg, und Wort fuer Wort wie {@link #werderAnlegen}: Die Art steht als
     * LITERAL, x und z sind FELDnummern, und die vier Spalten einer Freistadt - Name,
     * Kasse, Regeln, Besuchstag - bleiben leer.
     *
     * <p><b>Warum er trotzdem nicht derselbe Weg ist</b>: Die Art in der Spalte ist eine
     * andere, und nur darum laesst sich nach Wolkeninseln FRAGEN
     * ({@link #besitzIn}). Die Zuteilung in einer leeren Welt braucht genau das - dort
     * kann niemand auf dem Feld stehen, das er haben will.
     *
     * <p><b>Der Preis ist ab Werk 0</b>, und das ist kein Sonderfall: {@code abbuchen(0)}
     * geht immer durch und schreibt trotzdem eine Buchung. Die Zeile im Kontobuch ist die
     * Spur, wann die Insel genommen wurde.
     *
     * @throws IllegalStateException wenn das Feld schon vergeben ist - ein Riegel der
     *                               Ablage und keine Pruefung des Aufrufers. Eine
     *                               Pruefung davor haette zwischen Fragen und Schreiben
     *                               eine Luecke, und zwei Spieler, die gleichzeitig
     *                               tippen, bekaemen dasselbe Feld
     */
    Parzelle wolkeAnlegen(String welt, int feldX, int feldZ, UUID eigentuemer,
                          long preis);

    /**
     * Aller Besitz EINER Art in dieser Welt, in zugesagter Reihenfolge.
     *
     * <p>Die EINE Frage, aus der alles Weitere faellt: welches Feld noch frei ist, wo ein
     * Name hinfuehrt, was die Liste zeigt. Ein eigener Weg je Frage waere dieselbe
     * Abfrage mehrfach, mit ebenso vielen Gelegenheiten, auseinanderzulaufen.
     *
     * <p><b>Mit der Art als Argument und nicht als Methodenname</b> [18.11.2026]: Bis zu
     * diesem Tag hiess sie {@code staedteIn} und fragte {@code art = 'freistadt'}. Mit
     * Wolkenwerder kam die zweite Art dazu, die so gefragt werden muss - die Zuteilung in
     * einer leeren Welt sucht das naechste freie Feld aus der Liste der vergebenen. Zwei
     * Methoden mit demselben SQL und zwei Sortierungen waeren der naechste Ort, an dem
     * eine davon stehen bleibt.
     *
     * <p><b>Gefragt wird nach der ART und nicht nach der Lage</b>: Eine Freistadt liegt
     * sehr wohl auf einem Raster, nur auf einem anderen - ein Lagefilter traefe auch jede
     * Parzelle, falls je beide in derselben Welt staenden.
     *
     * <p>Die Reihenfolge ist zugesagt: erst der NAME, dann die Nummer. Fuer Freistaedte
     * heisst das alphabetisch (ihre Namen sind eindeutig), fuer namenlose Arten wie
     * {@link Art#WOLKE} nach dem Alter. Eine Liste, die mal so und mal anders kommt, ist
     * im Spiel nicht zu lesen - und eine Zuteilung, die ihr folgt, gaebe zweimal
     * hintereinander ein anderes Feld.
     *
     * <p><b>Ohne Filter auf den Zustand</b>, aus demselben Grund wie {@link #finde}: Eine
     * verfallene Stadt belegt ihr Feld weiter. Wer bei der Zuteilung nur die aktiven
     * zaehlt, vergibt ein belegtes Feld, und der Spieler zahlt in den eindeutigen
     * Schluessel hinein.
     */
    List<Parzelle> besitzIn(String welt, Art art);

    /**
     * Die Mitbauer setzen.
     *
     * <p>Ist die Nummer eine GRUPPE, wird dieselbe Liste in einem Zug auf die Gruppe und
     * auf jedes ihrer Kinder geschrieben. Das ist das Durchschreiben aus Plan 6.1: Jede
     * Zeile traegt ihre Mitbauer vollstaendig, damit {@code darfBauen} eine Punktabfrage
     * ohne Umweg bleibt - und genau deshalb muss der Schreibweg alle Zeilen auf einmal
     * treffen. Alles oder nichts.
     *
     * <p>Gibt nichts zurueck: Eine Gruppenzeile hat keine Rasterzelle, ein
     * {@link Parzelle}-Objekt ohne x und z gibt es nicht, und kein Aufrufer hat den
     * frueheren Rueckgabewert je benutzt.
     */
    void mitbauerSetzen(long id, Set<UUID> mitbauer);

    /**
     * Die Buergerrechte einer FREISTADT setzen - ersetzend, nicht ergaenzend.
     *
     * <p>Ersetzend aus demselben Grund wie bei {@link #mitbauerSetzen}: Der Befehl, der
     * sie aendert, kennt den Stand, den der Spieler sieht. Ein Ergaenzen braeuchte
     * daneben ein Entfernen, und zwei Wege zu einer Menge sind zwei Wege, auf denen sie
     * auseinanderlaufen kann.
     *
     * <p><b>Nur eine Freistadt hat Buergerrechte.</b> Auf einer Marktstadtparzelle wirft
     * das - nicht, weil es technisch nicht gehen wuerde, sondern weil es dort nie eine
     * Wirkung haette: Buerger hat nur eine Stadt. Ein stilles Hinnehmen waere eine
     * Einstellung, die der Betreiber setzt und die lautlos nichts tut.
     *
     * <p>Gibt nichts zurueck, wie {@link #mitbauerSetzen}: Wer die neue Zeile braucht,
     * liest sie mit {@link #finde}. Ein Rueckgabewert waere eine zweite Quelle fuer
     * denselben Stand.
     *
     * @param rechte was die Stadtbuerger duerfen; leer heisst "nur ihr eigenes
     *               Grundstueck" und ist die Vorgabe
     * @throws IllegalStateException wenn es die Nummer nicht gibt oder sie keine
     *                               Freistadt ist
     */
    void buergerrechteSetzen(long id, Set<Tat> rechte);

    /**
     * Den Regeltext einer Freistadt setzen - oder loeschen.
     *
     * <p>ERSETZEND und nicht ergaenzend, wie die Buergerrechte: Der neue Text ist der
     * ganze Text. Ein {@code null} oder ein leerer Text loescht ihn, und das ist der
     * Weg zurueck in den Anfangszustand - ohne ihn koennte ein Stadtbesitzer eine Regel
     * aufstellen und nie wieder zurueckziehen.
     *
     * <p>Der Text wird NICHT geprueft: Seine Laenge prueft {@link Parzelle}, seine Form
     * der Befehl. Eine dritte Pruefung hier waere eine dritte Meinung darueber, was ein
     * Regeltext ist.
     *
     * @throws IllegalArgumentException wenn das keine Freistadt ist - nur eine Stadt
     *                                  hat Regeln, und der Riegel dafuer steht in
     *                                  {@link Parzelle}
     * @throws IllegalStateException    wenn es die Nummer nicht gibt
     */
    void regelnSetzen(long id, String regeln);

    /**
     * Einen Namen setzen oder aendern [J7] - nur an einer Freistadt oder Meerinsel.
     *
     * <p><b>Mit Riegel auf den ALTEN Namen</b> ({@code name <=> alt}): Geschrieben wird
     * nur, wenn die Zeile noch so heisst, wie der Aufrufer sie gelesen hat. Zwei
     * Bestaetigungen hintereinander aendern den Namen also genau einmal, und der zweite
     * Zug erfaehrt es an {@code false}, bevor er Geld anfasst.
     *
     * @param alt der gelesene Name, {@code null} fuer "noch keiner"
     * @param neu der genormte neue Name, siehe {@link Stadtname#genormt}
     * @return ob geschrieben wurde - {@code false}, wenn die Nummer fehlt, keine
     *         Freistadt oder Meerinsel ist oder der Name inzwischen ein anderer ist
     * @throws Namenskonflikt wenn der neue Name in dieser Welt schon vergeben ist - ein
     *                        Riegel der Ablage (eindeutiger Schluessel), keine Frage davor
     */
    boolean umbenennen(long id, String alt, String neu);

    /**
     * Setzt den TAG des letzten Besuchs einer Freistadt [Teil E4].
     *
     * <p><b>Der Tag kommt herein und wird nicht hier gerechnet.</b> Ein Lager hat keine
     * Uhr und keine Zone; "heute" bestimmt der Aufrufer ueber
     * {@code Tagesgrenze.tagVon}. Eine Umsetzung, die {@code CURDATE()} schriebe, legte
     * die Tagesgrenze in die Datenbanksitzung - und die steht auf UTC, also naennte sie
     * zwischen Mitternacht und ein Uhr Ortszeit noch den Vortag.
     *
     * <p><b>Nur fuer eine Freistadt</b>, wie {@code regelnSetzen}: Eine Marktstadtzeile
     * wird nicht besucht, und ein Stempel darauf waere ein Tag, den niemand liest.
     * Jede Umsetzung wirft fuer eine andere Art.
     *
     * @param tag der Besuchstag, oder {@code null} fuer "noch nie" - letzteres braucht
     *            die Wiederbelebung aus Teil E5 nicht, aber eine Umsetzung, die nur
     *            setzen und nie loeschen kann, ist die Haelfte eines Setzers
     */
    void besuchSetzen(long id, java.time.LocalDate tag);

    /**
     * Setzt den ZUSTAND einer Freistadt [Teil E5].
     *
     * <p>Gebraucht vom Verfallslauf, der eine unbesuchte Stadt auf
     * {@link Zustand#VERFALLEN} setzt, und vom Besuchsstempel, der sie wieder belebt.
     *
     * <p><b>Nur fuer eine Freistadt</b>, wie die zwei Setzer darueber - und das ist
     * hier eine Einschraenkung mit Grund: Marktstadtparzellen haben einen Zustand, aber
     * ihren setzt der MIETLAUF ueber eine ganz andere Tabelle. Zwei Schreibwege auf
     * dieselbe Spalte liefen auseinander, und der eine wuerde dem anderen seine
     * gekuendigten Laeden wieder aufwecken.
     */
    void zustandSetzen(long id, Zustand zustand);

    /**
     * Den Eigentuemer wechseln - und dabei die Mitbauer leeren.
     *
     * <p><b>Ein Vorgang und nicht zwei.</b> Der Aufrufer koennte den Eigentuemer setzen
     * und danach {@link #mitbauerSetzen} mit einer leeren Liste rufen; bricht es
     * zwischen beiden ab, bauen die Mitbauer des Vorbesitzers auf fremdem Grund weiter,
     * und es faellt niemandem auf. Darum gehoert beides in diese eine Methode, deren
     * Umsetzung in der Datenbank es in EINER Transaktion haelt.
     *
     * <p>Ist die Nummer eine GRUPPE, wird auf die Gruppe UND jedes ihrer Kinder
     * geschrieben - das Durchschreiben aus Plan 6.1, wie bei {@link #mitbauerSetzen}.
     * Alles oder nichts.
     *
     * <p>Die PRUEFUNG, ob der Wechsel erlaubt ist, steht nicht hier: Das Lager ist die
     * Ablage. Wer fragt, ist {@code Besitzbuch.betreiberUebertragen}.
     *
     * @throws IllegalArgumentException wenn kein neuer Eigentuemer genannt ist - eine
     *                                  Parzelle ohne Eigentuemer ist keine, und sie
     *                                  waere ueber kein Befehl mehr erreichbar
     */
    void eigentuemerSetzen(long id, UUID neuerEigentuemer);

    /**
     * Eine Parzelle freigeben.
     *
     * @return ob es sie noch gab. Eine unbekannte Nummer ist kein Fehler - wer Geld daran
     *         haengt, muss den Unterschied aber sehen, sonst zahlt er zweimal
     */
    boolean entfernen(long id);

    /**
     * Die Felder dieser Gruppe, nach Lage sortiert. Leer, wenn es die Gruppe nicht gibt.
     *
     * <p>Die eine Frage "welche Rasterfelder stecken in dieser Gruppe". Bewusst nicht
     * ueber {@link #vonSpieler} mit anschliessendem Filtern: Das haengt daran, dass Kind
     * und Gruppe denselben Eigentuemer fuehren, und liest alle Parzellen des Spielers,
     * um ein paar davon zu behalten.
     */
    List<Parzelle> kinderVon(long gruppeId);

    /**
     * Eine Gruppe anlegen oder erweitern - alles oder nichts.
     *
     * <p>Gibt die NUMMER zurueck und keine {@link Parzelle}: Die Gruppenzeile liegt auf
     * keiner Rasterzelle. Wie eine Umsetzung das Alles-oder-nichts erreicht, bleibt ihre
     * Sache - eine Transaktion gehoert nicht in diese Schnittstelle, denn das Lager im
     * Arbeitsspeicher hat keine.
     *
     * @param gruppeId {@link Parzelle#KEIN_ELTERNTEIL} legt eine neue Gruppe an, jede
     *                 andere Nummer erweitert die bestehende
     * @param mitbauer die Liste, die danach fuer die Gruppe UND JEDES Kind gilt, auch die
     *                 schon vorhandenen - beim Zusammenlegen ist das die Vereinigung
     * @param gebuehr  was dieser Schritt gekostet hat; wird auf den Preis der Gruppe
     *                 addiert, damit eine Gruppe ihren wahren Wert kennt
     * @param felder   die Nummern der neu anzuhaengenden Felder, nie leer
     * @return die Nummer der Gruppe
     * @throws IllegalStateException wenn die Gruppe fehlt, ein Feld nicht dem Eigentuemer
     *                               gehoert, nicht auf dem Raster liegt oder schon zu
     *                               einer Gruppe gehoert - dann ist nichts passiert
     */
    long gruppeSetzen(long gruppeId, String welt, UUID eigentuemer, Set<UUID> mitbauer,
                      long gebuehr, List<Long> felder);

    /**
     * Eine Gruppe aufloesen: Die Felder werden wieder eigenstaendig, die Gruppenzeile
     * geht weg. Alles oder nichts.
     *
     * <p>Plan 6.3 verlangt das ausdruecklich - "sonst ist jeder Fehlgriff endgueltig".
     *
     * @throws IllegalStateException wenn die Nummer keine Gruppe ist
     */
    void auftrennen(long gruppeId);

    /**
     * Ein einzelnes Feld aus seiner Gruppe loesen - es wird wieder eigenstaendig, die
     * Gruppe bleibt mit ihren uebrigen Feldern bestehen.
     *
     * <p>Getrennt von {@link #auftrennen}, weil es etwas anderes ist: Wer vier Felder
     * verbunden hat und eines abgeben will, verlor sonst alle Wege dazwischen und musste
     * dreimal neu zusammenlegen, Gebuehr inbegriffen.
     *
     * <p>Der Preis der Gruppe bleibt, wie er ist. Beim Auftrennen gibt es kein Geld
     * zurueck, und beim Herausloesen eines Feldes genauso wenig - eine Rueckrechnung waere
     * eine zweite Preisregel neben der Staffel.
     *
     * @param feldId die Nummer des Feldes, nicht die der Gruppe
     * @throws IllegalStateException wenn es das Feld nicht gibt oder es zu keiner Gruppe
     *                               gehoert - dann ist nichts passiert
     */
    void ausGruppeLoesen(long feldId);
}
