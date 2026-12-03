package de.freimarken.kern;

import java.time.LocalDate;

/**
 * Ein abgeschlossener Zeitraum des Wirtschaftsberichts, in der Regel Montag bis Sonntag.
 *
 * @param von       der erste Tag
 * @param bis       der letzte Tag; es gibt ihn nur einmal
 * @param geldmenge was danach alle Spieler zusammen hatten, ohne Stadtkassen
 * @param aktive    wie viele Spieler in diesen Tagen aktiv waren
 * @param bisId     die letzte Buchung, die mitgezaehlt ist
 */
public record Wirtschaftswoche(LocalDate von, LocalDate bis, long geldmenge, int aktive,
                               long bisId) {

    public Wirtschaftswoche {
        if (von == null || bis == null || bis.isBefore(von)) {
            throw new IllegalArgumentException("Kein Zeitraum: " + von + " bis " + bis);
        }
        if (aktive < 0 || bisId < 0L) {
            throw new IllegalArgumentException("Nie negativ: aktive " + aktive + ", bis Buchung "
                    + bisId);
        }
    }
}
