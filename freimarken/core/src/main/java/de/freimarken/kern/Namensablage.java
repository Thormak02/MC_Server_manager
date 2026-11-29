package de.freimarken.kern;

import java.util.Optional;
import java.util.UUID;

/**
 * Wo die zuletzt gesehenen Namen liegen - der Vertrag, den beide Umsetzungen halten
 * (Schritt 17, Plan 12b.6).
 *
 * <p><b>Drei Wege fuehren einen Namen herein</b>, alle ueber die Namenswache im Plugin:
 *
 * <ol>
 *   <li><b>Jeder Beitritt</b>, und zwar jedes Mal ({@link #schreibe}): Der Name ist eine
 *       Anzeige, und die Seite soll den heutigen zeigen.</li>
 *   <li><b>Ein im Vorab-Ereignis mit {@code KICK_BANNED} abgewiesener
 *       Anmeldeversuch</b>, ebenfalls ueber {@link #schreibe} - und KEIN anders
 *       abgewiesener. Im Plugin setzt das nur die Strafwache (Plugin-Bann); ein
 *       Nachbarplugin, das mit {@code KICK_BANNED} abweist, zaehlt mit - das Ergebnis
 *       sagt nicht, wer es gesetzt hat. Ein Gebannter tritt nie bei und stuende sonst auf
 *       der Bannliste fuer immer unter dem Namen, den er abgelegt hat. Ein Bann allein in
 *       {@code banned-players.json} (Zugangslisten des Managers, {@code /ban}) schreibt
 *       KEINE Zeile: Paper prueft ihn erst nach dem Vorab-Ereignis. Die Bannliste der
 *       Seite zeigt ohnehin nur Plugin-Strafen. Wer nur an der Whitelist oder am vollen
 *       Server scheitert, war womoeglich nie Spieler hier; sein Name gehoert nicht in
 *       diese Ablage.</li>
 *   <li><b>Einmal beim Start das Nachtragen</b> aus den Spielern, die der Server kennt
 *       ({@link #schreibeWennNeu}) - nur fuer den, der noch keine Zeile hat.</li>
 * </ol>
 *
 * <p>Darum steht hier jeder, den der Server mit Namen kennt - auch wer zuletzt vor dem
 * Einspielen der Tabelle da war -, und nicht nur, wer seitdem beigetreten ist. Bricht
 * das Nachtragen ab (es endet beim ersten Fehler der Ablage), fehlen die uebrigen bis
 * zum naechsten Start. Gelesen wird im Plugin nicht - der Verbraucher ist die
 * Spielerseite mit ihrem Leserecht.
 *
 * <p>Drei Zusagen:
 *
 * <ol>
 *   <li><b>Eine Zeile je Spieler, und die letzte Sichtung gewinnt.</b> Beitritt und
 *       gebannter Anmeldeversuch ueberschreiben ({@link #schreibe}), das Nachtragen nie
 *       ({@link #schreibeWennNeu}). Ein Namenswechsel ueberschreibt den alten Namen; es
 *       gibt keinen Verlauf. Wer den Verlauf braucht, bekommt eine zweite Tabelle und
 *       nicht eine zweite Bedeutung fuer diese.</li>
 *   <li><b>KEINE Zeile heisst: kein Name eingetragen</b> - nicht unbedingt nie gesehen
 *       (abgebrochenes Nachtragen, ein Spieler ohne gueltigen Namen). Ein {@code lies}
 *       gibt dann {@link Optional#empty()} und nie einen erfundenen Namen.</li>
 *   <li><b>Die Ablage entscheidet nie, was "jetzt" ist.</b> Der Zeitpunkt kommt im
 *       {@link Namenseintrag} von aussen, wie bei {@link Anmeldeablage}.</li>
 * </ol>
 */
public interface Namensablage {

    /**
     * Der zuletzt eingetragene Name dieses Spielers - leer, wenn fuer ihn keiner
     * eingetragen ist; das heisst nicht unbedingt, dass er nie gesehen wurde (Zusage 2).
     */
    Optional<Namenseintrag> lies(UUID spieler);

    /**
     * Traegt Namen und Zeitpunkt ein - einfuegen oder die vorhandene Zeile
     * ueberschreiben, in EINEM Zug.
     */
    void schreibe(Namenseintrag eintrag);

    /**
     * Traegt Namen und Zeitpunkt NUR ein, wenn fuer diesen Spieler noch keine Zeile
     * steht - eine vorhandene bleibt unberuehrt, auch wenn sie aelter ist.
     *
     * <p>Fuer das Nachtragen beim Start aus dem Namensspeicher des Servers: Der kennt
     * Spieler, die seit dem Einspielen der Tabelle nicht mehr da waren (allen voran
     * Gebannte, die nie wieder beitreten). Eine Zeile aus einem Beitritt ist juenger
     * und richtiger als alles, was dort steht - darum darf das Nachtragen sie nie
     * ueberschreiben.
     *
     * @return {@code true}, wenn eingetragen wurde; {@code false}, wenn schon eine
     *     Zeile stand
     */
    boolean schreibeWennNeu(Namenseintrag eintrag);

    /** Die eine Pruefung, die beide Umsetzungen von {@link #schreibe} machen. */
    static void pruefePflichten(Namenseintrag eintrag) {
        if (eintrag == null) {
            throw new IllegalArgumentException("Ohne Eintrag gibt es nichts zu schreiben");
        }
    }
}
