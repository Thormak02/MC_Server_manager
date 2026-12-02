package de.freimarken.paper;

import java.util.List;
import java.util.Set;

/**
 * Was ein Satz der Sprachdatei ueber sich weiss - ohne ein einziges Wort.
 *
 * <p>Die Entsprechung zu den {@code PFAD_}-Konstanten in
 * {@link de.freimarken.kern.Wirtschaftswerte}: Der Pfad steht hier und nicht an jeder
 * Stelle, die klagt. Der WORTLAUT steht NUR in der ausgelieferten Ressource, die
 * Pruefvorlage NUR hier - deshalb ist die Platzhalterprobe nicht selbstbezueglich. Wer
 * beim Abschreiben einem Satz seinen {@code {betrag}} wegnimmt, bekommt eine rote Probe
 * und keinen stummen Fehler.
 *
 * <p>Eine Schnittstelle und acht Aufzaehlungen dahinter, nicht eine Liste: Was
 * {@code values()} aufzaehlt, kann man nicht vergessen, und acht Dateien teilen sich
 * zwei gleichzeitig arbeitende Haende nie.
 */
interface Satz {

    /** Wofuer ein Satz gebraucht wird - und damit, was beim Laden geprueft wird. */
    enum Art {
        /** Ein ganzer Satz an einen Menschen. Traegt Farbtags. Darf eine Umbruchmarke tragen. */
        SATZ,
        /** Ein Satz mit einer Zahl: zwei Zeilen in der Datei, {@code .eins} und {@code .viele}. */
        GEZAEHLT,
        /** Ein Wortstueck, das als WERT in einen anderen Satz geht. Ohne Farbtag. */
        WORT,
        /** Ein Muster fuer {@code DateTimeFormatter}. Ohne Farbtag, beim Laden uebersetzt. */
        MUSTER,
        /**
         * Ein Satz fuer den Handbalken ueber dem Gegenstandsgurt. Traegt Farbtags, aber
         * GENAU EINE Zeile: {@code sendActionBar} nimmt ein Component und keine Liste.
         * Eine Umbruchmarke darin ist eine KLAGE mit Zeilennummer - sonst verschwindet
         * die zweite Zeile stumm. Seit Bauschritt 6 tragen die vier Handbalken der
         * Schutzwache in {@link WacheSatz} diese Art; bis dahin benutzte sie keine
         * einzige Konstante.
         */
        HANDBALKEN
    }

    /** Der Pfad in der Datei, ohne {@code .eins}/{@code .viele}. */
    String pfad();

    Art art();

    /** Die Namen, die der Satz einsetzen DARF - der Vertrag, wortlos. */
    Set<String> platzhalter();

    /**
     * Fuer den Konstruktor einer Bereichsaufzaehlung: DIESER Wert darf leer sein.
     *
     * <p>Ein benannter Wahrheitswert und kein nacktes {@code true}, weil er im
     * Konstruktoraufruf zwischen Pfad, Art und Platzhaltern steht und dort sonst niemand
     * lesen koennte, was er bedeutet.
     */
    boolean LEER_ERLAUBT = true;

    /**
     * Ob ein leerer Wert erlaubt ist.
     *
     * <p>Fast nirgends {@code true}, und der Grund steht in der Klage selbst: Ein leerer
     * SATZ sendet eine leere Chatzeile, und der Spieler sieht dann, dass etwas geschieht,
     * aber nicht was. Die Ausnahme ist ein {@link Art#WORT}, das ein TRENNER ist - es
     * sendet keine Zeile, sondern laesst zwei Eintraege aneinanderstossen. Heute sind das
     * die zwei Trenner der Weltenliste in {@link ReiseSatz}; der Rest des Projekts bleibt
     * bei {@code false}.
     */
    boolean darfLeerSein();

    /**
     * Die Namen, die der Satz NENNEN MUSS - fast immer keine.
     *
     * <p>Sonst darf ein Betreiber jeden Platzhalter weglassen; er verzichtet dann auf einen
     * Wert, und das ist seine Sache. Bei wenigen Saetzen ist ein Platzhalter aber die
     * Sache selbst: Eine Chatzeile ohne {@code {nachricht}} verschluckte jede Nachricht,
     * die ein Spieler schreibt. Fehlt eine Pflichtmarke, gilt fuer diesen EINEN Satz der
     * ausgelieferte ({@link Sprachliste}). Jede Pflichtmarke ist auch ein Platzhalter.
     */
    default Set<String> pflicht() {
        return Set.of();
    }

    /** Die Pfade in der Datei: einer, oder zwei mit {@code .eins} und {@code .viele}. */
    default List<String> pfade() {
        return art() == Art.GEZAEHLT
                ? List.of(pfad() + ".eins", pfad() + ".viele")
                : List.of(pfad());
    }
}
