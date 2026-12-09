package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Wo die Spezialwerkzeuge liegen [08.12.2026, E3, J5a]. Die Wahrheit ueber ein Stueck steht
 * HIER, nicht am Gegenstand: Besitzer, Generation und Abnutzung je Nummer. Eine Kopie des
 * Gegenstands traegt dieselbe Nummer und teilt sich darum dieselbe Abnutzung.
 *
 * <p>Jede schreibende Methode nennt den Besitzer in der Bedingung - eine Nummer kommt nach
 * einem Neustart der Datenbank womoeglich wieder.
 */
public interface Werkzeugablage {

    /** Ein Stueck, wie es in der Ablage steht. */
    record Stueck(long nummer, UUID besitzer, Werkzeugart art, int generation, int abnutzung) {
    }

    /** Alle Stuecke dieses Spielers, eines je Art. */
    List<Stueck> von(UUID besitzer);

    /** Das Stueck mit dieser Nummer. */
    Optional<Stueck> nummer(long nummer);

    /**
     * Legt ein neues Stueck an (Generation 1, Abnutzung 0) - NUR wenn der Spieler diese Art
     * noch nicht hat. Gehoert in den Zug der Abbuchung.
     *
     * @return die neue Nummer, oder -1, wenn er sie schon hat
     */
    long lege(UUID besitzer, Werkzeugart art, Instant am);

    /** Hebt die Generation um eins - NUR wenn sie noch {@code bisher} ist. */
    boolean ersetze(long nummer, UUID besitzer, int bisher, Instant am);

    /** Setzt die Abnutzung auf 0 - NUR wenn sie noch {@code bisher} ist. */
    boolean repariere(long nummer, UUID besitzer, int bisher, Instant am);

    /**
     * Zaehlt Abnutzung dazu, hoechstens bis {@code hoechst} - NUR fuer diesen Besitzer, die
     * gueltige Generation und solange sie noch UNTER {@code hoechst} liegt (stumpf nutzt
     * nichts). Fuer die Funktionen der Werkzeuge (J6), nur ueber {@link Werkzeugbuch#nutze}.
     *
     * @return ob abgenutzt wurde - false heisst: stumpf, fremd, erloschen oder keine Zeile
     */
    boolean nutze(long nummer, UUID besitzer, int generation, int punkte, int hoechst,
                  Instant am);
}
