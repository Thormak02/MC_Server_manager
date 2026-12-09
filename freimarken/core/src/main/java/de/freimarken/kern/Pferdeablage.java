package de.freimarken.kern;

import java.util.Optional;
import java.util.UUID;

/**
 * Wo die Pferde liegen [08.12.2026, C3] - Tabelle {@code pferde}, eine Zeile je Spieler.
 *
 * <p>Beide Schreibwege sind Vergleich-und-Setzen: {@link #lege} legt nur an, wenn der
 * Spieler noch keins hat, und {@link #ersetze} schreibt nur, wenn die Zeile noch den
 * {@code geaendertAm} des gelesenen Standes traegt. So kauft ein Doppelklick nie zwei Pferde
 * und bezahlt nie zweimal dieselbe Stufe.
 */
public interface Pferdeablage {

    /** Das Pferd des Spielers, leer wenn er keins hat. */
    Optional<Pferdestand> stand(java.util.UUID spieler);

    /** Legt ein neues Pferd an - {@code false}, wenn der Spieler schon eins hat. */
    boolean lege(Pferdestand neu);

    /**
     * Ersetzt den Stand - {@code false}, wenn die Zeile fehlt oder sich seit {@code alt}
     * geaendert hat ({@code geaendertAm} ist die Schranke).
     */
    boolean ersetze(Pferdestand alt, Pferdestand neu);

    /** Ob der Spieler ein Pferd hat. */
    default boolean hat(UUID spieler) {
        return stand(spieler).isPresent();
    }
}
