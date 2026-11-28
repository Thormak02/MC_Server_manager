package de.freimarken.kern;

import java.util.Optional;
import java.util.UUID;

/**
 * Wo die zuletzt gesehenen Namen liegen - der Vertrag, den beide Umsetzungen halten
 * (Schritt 17, Plan 12b.6).
 *
 * <p><b>Geschrieben wird beim Beitritt</b>, und zwar jedes Mal: Der Name ist eine
 * Anzeige, und die Seite soll den heutigen zeigen. Gelesen wird im Plugin nicht - der
 * Verbraucher ist die Spielerseite mit ihrem Leserecht.
 *
 * <p>Drei Zusagen:
 *
 * <ol>
 *   <li><b>Eine Zeile je Spieler, und der letzte Beitritt gewinnt.</b> Ein Namenswechsel
 *       ueberschreibt den alten Namen; es gibt keinen Verlauf. Wer den Verlauf braucht,
 *       bekommt eine zweite Tabelle und nicht eine zweite Bedeutung fuer diese.</li>
 *   <li><b>KEINE Zeile heisst: nie gesehen.</b> Ein {@code lies} gibt dann
 *       {@link Optional#empty()} und nicht einen erfundenen Namen.</li>
 *   <li><b>Die Ablage entscheidet nie, was "jetzt" ist.</b> Der Zeitpunkt kommt im
 *       {@link Namenseintrag} von aussen, wie bei {@link Anmeldeablage}.</li>
 * </ol>
 */
public interface Namensablage {

    /** Der zuletzt gesehene Name dieses Spielers - leer, wenn er nie beigetreten ist. */
    Optional<Namenseintrag> lies(UUID spieler);

    /**
     * Traegt Namen und Zeitpunkt ein - einfuegen oder die vorhandene Zeile
     * ueberschreiben, in EINEM Zug.
     */
    void schreibe(Namenseintrag eintrag);

    /** Die eine Pruefung, die beide Umsetzungen von {@link #schreibe} machen. */
    static void pruefePflichten(Namenseintrag eintrag) {
        if (eintrag == null) {
            throw new IllegalArgumentException("Ohne Eintrag gibt es nichts zu schreiben");
        }
    }
}
