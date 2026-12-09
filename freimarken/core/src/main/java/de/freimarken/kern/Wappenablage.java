package de.freimarken.kern;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Wo die eingetragenen Wappen liegen [08.12.2026, E6] - eine Zeile je Traeger, das Bild
 * (Fingerabdruck) hoechstens einmal.
 *
 * <p>Der Riegel "dasselbe Bild nur einmal" gehoert an die Ablage (in der Datenbank ein
 * UNIQUE-Schluessel): Zwei Spieler, die gleichzeitig dasselbe Bild eintragen, prallen dort
 * ab und nicht an einer Frage davor. Eine Verletzung ist kein Wurf, sondern
 * {@link Lage#BELEGT}.
 */
public interface Wappenablage {

    /** Ein Spieler-Wappen; {@code art} ist "spieler" oder (ab B8) "stadt". */
    String ART_SPIELER = "spieler";

    /** Wie gross das Bild fuer die Spielerseite gezeichnet wird (80 mal 160 Punkte). */
    int BILDGROESSE = 4;

    /**
     * Ein eingetragenes Wappen.
     *
     * @param version zaehlt jede Aenderung - die Bedingung beim Ersetzen
     */
    record Eintrag(UUID traeger, String art, Wappen wappen, Instant eingetragen,
                   Instant geaendert, long version) {

        public Eintrag {
            if (traeger == null || art == null || wappen == null || eingetragen == null
                    || geaendert == null) {
                throw new IllegalArgumentException("Ein Wappeneintrag braucht alle Felder");
            }
        }
    }

    /** Wie ein Legen ausging. */
    enum Lage {
        /** Liegt jetzt so in der Ablage. */
        GELEGT,
        /** Dasselbe Bild traegt schon ein anderer - nichts geaendert. */
        BELEGT,
        /** Der Eintrag hat sich seit dem Lesen geaendert - nichts geaendert. */
        VERALTET
    }

    /** Das Wappen dieses Traegers. */
    Optional<Eintrag> lies(UUID traeger);

    /** Wer dieses Bild traegt. */
    Optional<UUID> traegerVon(String fingerabdruck);

    /**
     * Legt ein neues Wappen oder ersetzt das alte.
     *
     * @param vorher was beim Lesen da war - leer heisst "es gab keins" (Einfuegen),
     *               sonst wird nur ersetzt, wenn die Version noch dieselbe ist
     * <p>Eine Ablage mit Spielerseite legt das Bild dazu ({@link Wappen#png}, Groesse
     * {@link #BILDGROESSE}).
     */
    Lage lege(UUID traeger, String art, Wappen wappen, Optional<Eintrag> vorher, Instant jetzt);

    /**
     * Nimmt ein gerade gelegtes Wappen zurueck - die Zahlung ist gescheitert. War vorher
     * keins da, ist die Zeile weg; sonst steht das alte Bild wieder.
     *
     * @return ob zurueckgenommen wurde (false: inzwischen von anderer Stelle geaendert)
     */
    boolean nimmZurueck(UUID traeger, Optional<Eintrag> vorher);
}
