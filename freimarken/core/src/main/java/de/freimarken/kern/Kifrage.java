package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Eine beantwortete Frage an die Auskunft, wie sie zugestellt wird [19.12.2026, R56] - eine
 * Zeile aus {@code ki_fragen} ohne den Fragetext (den braucht die Zustellung nicht, und was
 * nicht gelesen wird, kann nicht versehentlich im Chat oder Protokoll landen).
 *
 * @param nummer        die Nummer der Frage ({@code AUTO_INCREMENT})
 * @param spieler       wer gefragt hat - der EINZIGE Empfaenger
 * @param zustand       was der Manager gemeldet hat
 * @param antwort       die Antwort, leer ausser bei {@link KiZustand#BEANTWORTET}
 * @param seite         leer oder ein Wiki-Name
 * @param beantwortetAm wann die Antwort eintraf - ab hier laeuft die Zustellfrist
 */
public record Kifrage(long nummer, UUID spieler, KiZustand zustand, String antwort,
                      String seite, Instant beantwortetAm) {

    public Kifrage {
        if (nummer < 1L || spieler == null || zustand == null || beantwortetAm == null) {
            throw new IllegalArgumentException("Eine beantwortete Frage braucht Nummer,"
                    + " Spieler, Zustand und Zeitpunkt");
        }
        antwort = antwort == null ? "" : antwort;
        seite = seite == null ? "" : seite;
    }
}
