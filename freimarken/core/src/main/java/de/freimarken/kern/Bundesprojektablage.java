package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Wo Bundesprojekte und ihre Spenden liegen [07.12.2026, B2].
 *
 * <p>Jeder Zustandswechsel ist ein Riegel: Er gelingt nur aus dem erwarteten Zustand und
 * gehoert in denselben {@link Zug} wie die Buchung. So zahlt ein doppeltes Bestaetigen nie
 * zweimal, und "erreicht" wird genau einmal gemeldet.
 */
public interface Bundesprojektablage {

    /** Die Summe eines Spielers in einem Projekt. */
    record Spender(UUID spieler, long summe) {
    }

    /** Eine erstattete Spende, die der Spieler noch nicht gelesen hat. */
    record Erstattung(long projekt, String name, long summe) {
    }

    /** Alle Projekte, die neuesten zuerst. */
    List<Bundesprojekt> alle();

    Optional<Bundesprojekt> projekt(String schluessel);

    /** @return die neue Nummer, -1 wenn der Schluessel schon vergeben ist */
    long lege(String schluessel, String name, String beschreibung, long ziel, Instant jetzt);

    /** @return {@code false}, wenn es das Projekt nicht gibt */
    boolean beschreibe(long projekt, String beschreibung);

    /** Erhoeht den Stand - nur, solange das Projekt Spenden nimmt (offen oder erreicht). */
    boolean erhoehe(long projekt, long betrag);

    /** offen -> erreicht, nur wenn der Stand das Ziel erreicht hat. Gelingt genau einmal. */
    boolean markiereErreicht(long projekt, Instant jetzt);

    /** erreicht -> gebaut. */
    boolean markiereGebaut(long projekt, Instant jetzt);

    /** offen oder erreicht -> geschlossen, mit dem Vermerk "erstattet". */
    boolean schliesse(long projekt, Instant jetzt);

    /** Rechnet eine Spende auf die Summe des Spielers in diesem Projekt. */
    void bucheSpende(long projekt, UUID spieler, long betrag, Instant jetzt);

    /** Die Summe des Spielers in diesem Projekt, 0 ohne Spende. */
    long summe(long projekt, UUID spieler);

    /** Die Summe des Spielers ueber alle Projekte, deren Spenden NICHT erstattet sind. */
    long summeGesamt(UUID spieler);

    /** Die Spender eines Projekts, die groessten zuerst (Gleichstand: der fruehere). */
    List<Spender> spender(long projekt, int hoechstens);

    /** Wie viele Spieler fuer dieses Projekt gespendet haben. */
    int spenderzahl(long projekt);

    /** Merkt bei jedem Spender des Projekts: erstattet, noch nicht gemeldet. */
    void merkeErstattung(long projekt);

    /** Die erstatteten, noch nicht gemeldeten Spenden des Spielers. */
    List<Erstattung> offeneErstattungen(UUID spieler);

    /** @return {@code false}, wenn die Erstattung schon gemeldet war */
    boolean quittiere(long projekt, UUID spieler);
}
