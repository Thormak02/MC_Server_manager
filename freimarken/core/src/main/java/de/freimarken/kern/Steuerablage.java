package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * Wo die Grundsteuer ihre Wochen und Schulden ablegt [06.12.2026].
 *
 * <p>Ein Konto ist ein Spieler oder die Stadtkasse einer Freistadt
 * ({@link Stadtkasse#konto}). {@link #merkeWoche} ist der Riegel gegen die doppelte
 * Erhebung: nur das erste Schreiben je Woche und Konto gilt, und es gehoert in denselben
 * {@link Zug} wie die Buchung.
 */
public interface Steuerablage {

    /** Das Konto, unter dem der Lauf selbst seine erledigten Wochen merkt. */
    UUID LAUF = new UUID(0L, 0L);

    /** Die offene Schuld dieses Kontos - 0, wenn keine. */
    long schuld(UUID konto);

    /** Setzt die Schuld; 0 nimmt die Zeile heraus. */
    void setzeSchuld(UUID konto, long betrag, Instant jetzt);

    /**
     * Merkt, dass diese Woche fuer dieses Konto erhoben ist.
     *
     * @return {@code false}, wenn sie es schon war - dann ist nichts zu tun
     */
    boolean merkeWoche(LocalDate woche, UUID konto, long betrag, Instant jetzt);

    /** Ob die Woche fuer dieses Konto schon erhoben ist. */
    boolean wocheErhoben(LocalDate woche, UUID konto);

    /** Die frueheste Woche, die der Lauf je gesehen hat - davor wird nie erhoben. */
    Optional<LocalDate> ersteLaufwoche();

    /**
     * Raeumt die Kontozeilen der Wochen VOR {@code vor} weg [06.12.2026]. Die Zeilen des
     * Laufs ({@link #LAUF}) bleiben - eine je Woche: An ihnen haengen die erste Woche und
     * der Riegel gegen ein zweites Erheben, auch wenn die Nachholwochen spaeter steigen.
     * Die Schulden liegen in einer eigenen Tabelle und bleiben.
     *
     * @return wie viele Zeilen weg sind
     */
    int raeumeWochen(LocalDate vor);

    static void pruefe(LocalDate woche, UUID konto) {
        if (woche == null || konto == null) {
            throw new IllegalArgumentException("Woche und Konto sind Pflicht");
        }
    }
}
