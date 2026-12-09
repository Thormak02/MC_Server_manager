package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Wo die Bankfaecher liegen [07.12.2026, C3] - Tabelle {@code bankfaecher}.
 *
 * <p><b>Jede Aenderung ist bedingt</b> auf den Zustand, den der Aufrufer gelesen hat, und
 * sagt mit {@code false}, dass sich die Zeile inzwischen geaendert hat. Das ist der Riegel
 * gegen eine zweite Abbuchung derselben Woche: Wer zu spaet kommt, aendert nichts und
 * bucht darum nichts (die Abbuchung steht im selben Zug DAHINTER).
 */
public interface Bankfachablage {

    /** Alle laufenden Faecher aller Spieler, nach id. */
    List<Bankfach> aktive();

    /** Alle Zeilen eines Spielers - laufende UND geraeumte -, nach Nummer. */
    List<Bankfach> vonSpieler(UUID spieler);

    /**
     * Legt ein neues Fach an ({@code id} wird vergeben).
     *
     * @return das Fach mit id - leer, wenn die Nummer beim Spieler schon belegt ist
     */
    Optional<Bankfach> lege(Bankfach neu);

    /**
     * Setzt Miete und Ausfaelle - nur, wenn bezahlt-bis und Ausfaelle noch die von
     * {@code alt} sind und das Fach laeuft.
     */
    boolean setzeMiete(Bankfach alt, LocalDate bezahltBis, int ausfaelle);

    /**
     * Raeumt das Fach: Inhalt leer, {@code geraeumtAm} gesetzt - nur, wenn die Version noch
     * die von {@code alt} ist und das Fach laeuft. Die Zeile bleibt fuer die Nachricht.
     */
    boolean raeume(Bankfach alt, Instant am);

    /** Loescht ein laufendes Fach (Kuendigung) - nur bei unveraenderter Version. */
    boolean loesche(Bankfach alt);

    /** Loescht eine GERAEUMTE Zeile, nachdem der Spieler die Nachricht hat. */
    boolean vergiss(Bankfach geraeumt);

    /**
     * Schreibt den Inhalt aus dem Fenster [07.12.2026, J5] - nur, wenn die Version noch die
     * von {@code alt} ist und das Fach laeuft. Zaehlt die Version hoch.
     *
     * <p>Bewusst OHNE Frage nach der Sperre: Die Sperre aendert die Version nicht, und ein
     * Fenster, das danach nicht mehr zurueckschreiben duerfte, liesse Herausgenommenes
     * doppelt liegen. Gegen Sperre, Raeumung und Kuendigung bei offenem Fenster schuetzt der
     * {@link Bankfachbuch.Fachriegel}: Er schliesst das Fenster VORHER.
     *
     * @return das Fach mit neuem Inhalt und neuer Version - leer, wenn sich die Zeile
     *         inzwischen geaendert hat oder das Fach nicht mehr laeuft
     */
    Optional<Bankfach> schreibeInhalt(Bankfach alt, String inhalt);

    /**
     * Die offene Miete aus GERAEUMTEN Faechern [07.12.2026, C3-Nachentscheidung] - 0, wenn
     * keine. Sie bleibt nach der Raeumung stehen, bis sie bezahlt ist; bis dahin kein neues
     * Fach.
     */
    long restschuld(UUID spieler);

    /** Legt {@code betrag} auf die Restschuld des Spielers - im Zug der Raeumung. */
    void mehreRestschuld(UUID spieler, long betrag);

    /**
     * Tilgt die Restschuld ganz - nur, wenn sie noch {@code gelesen} betraegt.
     *
     * @return ob getilgt wurde
     */
    boolean tilgeRestschuld(UUID spieler, long gelesen);
}
