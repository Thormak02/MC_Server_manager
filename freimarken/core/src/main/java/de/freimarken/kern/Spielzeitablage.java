package de.freimarken.kern;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Die gemessene Spielzeit je Spieler und Tag.
 *
 * <p>Sechs Versprechen, auf die sich die Regeln verlassen - und die der
 * {@code SpielzeitVertrag} fuer JEDE Umsetzung prueft:
 * <ul>
 *   <li><b>Fortschreiben ist ADDITIV.</b> Ein Zuschlag wird auf die vorhandene Zahl
 *       aufgeschlagen, nie gesetzt. Zwei Gruende: Nur so fuellen zwei Backend-Server dieselbe
 *       Zeile widerspruchsfrei (lesen-rechnen-schreiben verschluckt den Zuwachs des anderen),
 *       und nur so steht in der Ablage immer schon VERSTRICHENE Zeit und nie ein laufender
 *       Zeitpunkt. Darum kann kein Absturz eine offene Sitzung hinterlassen, und es gibt kein
 *       Aufraeumen beim Start.</li>
 *   <li><b>Ein Aufruf darf nicht wiederholt werden.</b> Additiv heisst: Eine Wiederholung
 *       zaehlt doppelt. Nach einem unklaren Fehler wird deshalb nicht erneut geschrieben,
 *       sondern der Verlust protokolliert - zu viel Spielzeit gibt einen Rang zu frueh, zu
 *       wenig nur zu spaet.</li>
 *   <li><b>Eine LISTE in einem Aufruf, alles oder nichts.</b> Deshalb nimmt
 *       {@link #schreibeFort} eine Liste und nicht einen Zuschlag: Die Datenschicht legt sie
 *       in EINE Transaktion. Ein Takt, der die Haelfte seiner Spieler geschrieben hat und
 *       dann abbricht, waere nicht nachvollziehbar.</li>
 *   <li><b>Ein Zuschlag mit neuem Tag legt eine neue Zeile an und laesst die alten stehen.</b>
 *       Die Vergangenheit laesst sich nicht nachtraeglich in Tage aufteilen; ein einzelner
 *       Zaehler je Spieler waere spaeter nicht nachzuholen.</li>
 *   <li><b>Es gibt kein Setzen.</b> Ein absoluter Wert passt nicht zu einer additiven
 *       Schnittstelle, waere gegen den laufenden Takt rennbar und haette keinen Zeugen: Anders
 *       als beim Geld, wo die Summe aller Buchungen den Stand ergeben muss, widerspricht einer
 *       verfaelschten Spielzeit nichts.</li>
 *   <li><b>Die taetige Zeit ist eine ZWEITE Zahl in derselben Zeile.</b> Jeder Zuschlag
 *       nennt neben den gemessenen Sekunden, wie viele davon taetig waren, und beide werden
 *       im selben Zug aufgeschlagen. Keine zweite Tabelle und kein zweiter Schreibweg: Die
 *       Zusage {@code taetig <= gesamt} muss in EINER Zeile stehen, sonst haelt sie kein
 *       Zurueckrollen zusammen - und Plan 8.8 verbietet einen zweiten Schreibweg fuer
 *       Spielzeit ausdruecklich. Was "taetig" heisst, entscheidet
 *       {@link Messregel#taetig} und nicht die Ablage.</li>
 *   <li><b>Die Ablage entscheidet nie, was "heute" ist.</b> {@link #lies} bekommt den Tag von
 *       aussen. Sonst braeuchte sie eine zweite Zone oder ein {@code CURDATE()} - und dann
 *       waere die eingestellte Tagesgrenze stumm wirkungslos, weil die Datenbanksitzung auf
 *       UTC steht.</li>
 * </ul>
 *
 * <p>Alle Zeiten in Sekunden und nie negativ. Jeder Spieler faengt bei 0 an; aus der
 * Bukkit-Statistik wird nichts uebernommen - sie ist fuer jedes Plugin schreibbar, nicht
 * weltgebunden und von einer Weltkopie verdoppelt, kann also die Zusage "die Datenbank ist
 * die Wahrheit" nicht halten.
 */
public interface Spielzeitablage {

    /**
     * Der Fehlschlag, bei dem BEWEISBAR nichts geschrieben ist: Die Ablage kam gar nicht
     * erst an ihre Verbindung [13.12.2026, H49-Behebung].
     *
     * <p>Nur dieser Fall darf noch einmal geschickt werden - eine Liste, die keine Zeile
     * erreicht hat, kann nicht doppelt zaehlen. Jeder spaetere Fehler (Anweisung, Commit,
     * Zuruecksetzen) bleibt die gewoehnliche {@link IllegalStateException} und gilt als
     * unklar: nie wiederholt, als Verlust protokolliert.
     *
     * <p>Eine Unterklasse und kein eigener Typ daneben: Die Zusage unten ("JEDE Umsetzung
     * wirft {@link IllegalStateException}") bleibt wahr, und wer den Unterschied nicht
     * braucht, faengt weiter nur den Oberbegriff.
     */
    final class OhneVerbindung extends IllegalStateException {

        private static final long serialVersionUID = 1L;

        public OhneVerbindung(String nachricht, Throwable ursache) {
            super(nachricht, ursache);
        }
    }

    /**
     * Was einem Spieler an EINEM Tag zugeschlagen wird.
     *
     * <p>Der Tag ist Pflicht und kommt aus {@link Tagesgrenze#tagVon} - nie aus der
     * Datenbank und nie aus der Systemzone.
     *
     * @param spieler        wessen Zeit
     * @param tag            der Tag in der eingestellten Zone
     * @param sekunden       volle Sekunden, nie negativ; 0 ist erlaubt und aendert nichts
     * @param taetigSekunden wie viele dieser Sekunden taetig waren - nie negativ und nie
     *                       mehr als {@code sekunden}. Ein Taktschlag ist ganz taetig oder
     *                       gar nicht ({@link Messregel#taetig}); dass hier trotzdem eine
     *                       eigene Zahl steht und kein ja/nein, liegt an Mitternacht: Ein
     *                       geteilter Takt wird zu zwei Zuschlaegen, und jeder traegt seinen
     *                       ANTEIL
     */
    record Zuschlag(UUID spieler, LocalDate tag, long sekunden, long taetigSekunden) {

        public Zuschlag {
            if (spieler == null) {
                throw new IllegalArgumentException("Ohne Spieler gibt es keinen Zuschlag");
            }
            if (tag == null) {
                throw new IllegalArgumentException("Ohne Tag gibt es keine Zeile");
            }
            // Geprueft beim BAUEN und nicht beim Schreiben: So kann keine Umsetzung einen
            // negativen Zuschlag anders behandeln als die andere, und ein Rechenfehler faellt
            // an seiner Quelle auf und nicht erst in der Datenbank.
            if (sekunden < 0) {
                throw new IllegalArgumentException("Ein negativer Zuschlag waere ein Abzug,"
                        + " und den gibt es nicht: " + sekunden);
            }
            if (taetigSekunden < 0) {
                throw new IllegalArgumentException("Negative taetige Zeit waere ein Abzug,"
                        + " und den gibt es nicht: " + taetigSekunden);
            }
            // Die Zusage, auf die sich jede Anzeige und jede kuenftige Rangschwelle
            // verlaesst. Hier und nicht in der Ablage: Ein Satz, der sie bricht, soll an
            // seiner Quelle auffallen und nicht erst, wenn die Summe aus vielen Zeilen
            // schon in der Datenbank steht - dort ist sie nicht mehr zurueckzurechnen.
            if (taetigSekunden > sekunden) {
                throw new IllegalArgumentException("Taetig kann nicht mehr sein als"
                        + " gemessen: " + taetigSekunden + " > " + sekunden);
            }
        }

        /**
         * Ein Zuschlag, von dem nichts taetig war.
         *
         * <p>Ein NAME und kein zweiter Konstruktor mit drei Argumenten: Ein Aufruf, der
         * aussieht wie der alte und stumm eine 0 einsetzt, ist genau die Falle, die beim
         * Wachsen dieses Satzes entsteht. So steht an jeder Stelle, die keine taetige Zeit
         * meint, dass sie keine meint.
         */
        public static Zuschlag nurAnwesend(UUID spieler, LocalDate tag, long sekunden) {
            return new Zuschlag(spieler, tag, sekunden, 0L);
        }

        /** Ein Zuschlag, dessen ganze Zeit taetig war - das Gegenstueck. */
        public static Zuschlag ganzTaetig(UUID spieler, LocalDate tag, long sekunden) {
            return new Zuschlag(spieler, tag, sekunden, sekunden);
        }
    }

    /**
     * Schreibt die gemessene Zeit fort - additiv, in einem Zug.
     *
     * @param zuschlaege darf leer sein, dann geschieht nichts; mehrere Zuschlaege fuer
     *                   denselben Spieler und Tag addieren sich
     * @throws IllegalArgumentException wenn die Liste oder ein Eintrag {@code null} ist -
     *         und zwar bevor irgendetwas geschrieben ist
     * @throws IllegalStateException wenn nichts geschrieben werden konnte: eine
     *         unerreichbare Datenbank ebenso wie ein Ueberlauf der Sekundensumme. Der Typ
     *         ist fuer JEDE Umsetzung derselbe und nicht die Ausnahme, die der Rechenweg
     *         gerade hergibt - sonst muesste der Aufrufer wissen, welche Fassung hinter der
     *         Schnittstelle steht. Geprueft in {@code SpielzeitVertrag.ueberlaufBrichtAb}.
     *         Der Aufrufer faengt den Fehlschlag, protokolliert die verlorenen Sekunden und
     *         wiederholt NICHT - siehe die zweite Zusage oben. Einzige Ausnahme ist die
     *         Unterklasse {@link OhneVerbindung}: Da kam keine Verbindung zustande, und
     *         die Liste darf ein zweites Mal geschickt werden
     */
    void schreibeFort(List<Zuschlag> zuschlaege);

    /**
     * Was von diesem Spieler gemessen wurde.
     *
     * @param heute der Tag, dessen Zeit getrennt genannt werden soll - von aussen, weil die
     *              Ablage die Tagesgrenze nicht kennen darf
     * @return der Stand; fuer einen unbekannten Spieler
     *         {@link Spielzeitstand#leer(UUID, LocalDate)}
     */
    Spielzeitstand lies(UUID spieler, LocalDate heute);

    /**
     * Was von JEDEM gemessen ist, von dem diese Ablage etwas weiss.
     *
     * <p><b>Wofuer es diese Methode gibt</b> [19.11.2026, Schritt 12 Teil D]: Der
     * Nachstufungslauf muss die Spieler einstufen, die schon da waren, bevor es die
     * Rangleiter gab - und dafuer braucht er ueberhaupt erst eine Liste. Es gab keine:
     * Jede Methode dieser Ablage nimmt eine {@code UUID}, und
     * {@code Bukkit.getOfflinePlayers()} ist im Plugin an zwei Stellen ausdruecklich
     * verboten, weil es die Liste aller je angemeldeten Spieler bei JEDEM Aufruf neu
     * aufbaut. Diese Tabelle ist die richtige Quelle: Wer gemessene Zeit hat, hat
     * gespielt.
     *
     * <p><b>EINE Abfrage und nicht eine je Spieler.</b> Der Lauf steht im Start, und
     * zwanzig Rundlaeufe ueber das Netz waeren dort zwanzig Fristen hintereinander.
     * Dieselbe Entscheidung wie bei {@code MariaGrundstuecke}, das die Mitbauer aller
     * Grundstuecke in EINER zweiten Abfrage holt statt je Zeile.
     *
     * <p><b>Die Reihenfolge ist ZUGESAGT</b>: nach der Zeichenfolge der Kennung,
     * aufsteigend. Nicht aus Schoenheit - ohne Zusage gaebe eine Gruppierung in MariaDB
     * je Lauf eine andere Reihenfolge, und der Startbericht und jede Probe darueber
     * waeren mal so und mal anders. Derselbe Grund, aus dem
     * {@link Rangwerte#buendel(String)} sortiert.
     *
     * <p>Ein Spieler OHNE Zeile kommt nicht vor; dafuer gibt es
     * {@link Spielzeitstand#leer(UUID, LocalDate)}. Eine leere Liste heisst: Es hat noch
     * nie jemand gespielt.
     *
     * @param heute derselbe Tag wie bei {@link #lies}, und aus demselben Grund von aussen
     * @throws IllegalStateException wie bei {@link #lies}, wenn eine Summe ueberlaeuft -
     *         EIN Verhalten fuer beide Lesewege und nicht zwei
     */
    List<Spielzeitstand> alleStaende(LocalDate heute);
}
