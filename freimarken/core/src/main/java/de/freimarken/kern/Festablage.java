package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Stadtfeste [09.12.2026, E17, J3, S7] - Tabelle {@code stadtfeste}. Jede Aenderung des
 * Zustands nennt id UND alten Zustand in der Bedingung (doppelte Tat -> eine Wirkung).
 */
public interface Festablage {

    /** Gebucht, noch nicht begonnen. */
    String GEPLANT = "geplant";

    /** Begonnen, noch nicht zu Ende. */
    String LAEUFT = "laeuft";

    /** Zu Ende. */
    String VORBEI = "vorbei";

    /** Vom Besitzer abgesagt. */
    String ABGESAGT = "abgesagt";

    /** Eine Zeile. {@code stadt} ist der Name zum Zeitpunkt der Buchung. */
    record Fest(long id, UUID kasse, String stadt, String paket, long preis, String welt,
                int x, int y, int z, Instant beginn, Instant ende, String zustand) {
    }

    /** Legt ein Fest im Zustand {@link #GEPLANT} an und gibt seine Nummer. */
    long lege(UUID kasse, String stadt, String paket, long preis, String welt, int x, int y,
              int z, Instant beginn, Instant ende);

    Optional<Fest> lies(long id);

    /**
     * Die nicht abgesagten Feste, die das Fenster {@code [von, bis)} beruehren
     * ({@code ende > von AND beginn < bis}), nach Beginn.
     */
    List<Fest> imFenster(Instant von, Instant bis);

    /** Alle Feste in {@link #GEPLANT} oder {@link #LAEUFT}, nach Beginn. */
    List<Fest> offene();

    /** Setzt den Zustand nur, wenn er noch {@code vorher} ist; {@code true} = gewirkt. */
    boolean setzeZustand(long id, String vorher, String nachher);

    /**
     * [10.12.2026, Abschluss 34] Merkt fuer den Stadtbesitzer: die Erinnerung an dieses Fest
     * hielt die Drossel an. Nur beim ERSTEN Mal (Spalte {@code besitzer_hinweis} 0 -> 1, ein
     * bedingtes UPDATE) - so je Fest hoechstens EIN Hinweis, auch ueber einen Neustart.
     *
     * @return {@code true} genau dann, wenn der Hinweis jetzt gemerkt wurde
     */
    boolean merkeBesitzerhinweis(long id);

    /** Die Feste mit wartendem Besitzerhinweis, die nicht abgesagt sind, nach Beginn. */
    List<Fest> besitzerhinweise();

    /**
     * Vermerkt den Besitzerhinweis als gelesen (1 -> 2) - nur mit Nummer UND Kasse in der
     * Bedingung (eine Nummer kann nach einem Neustart wiederkommen).
     *
     * @return {@code true} genau dann, wenn er wartete und jetzt gelesen ist
     */
    boolean besitzerhinweisGelesen(long id, UUID kasse);
}
