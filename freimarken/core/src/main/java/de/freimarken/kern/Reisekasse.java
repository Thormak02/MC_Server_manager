package de.freimarken.kern;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Das Geld einer Komfortreise - pruefen, abbuchen, erstatten [06.12.2026, Senke B3].
 *
 * <p>Ein eigener Teil im Kern und nicht drei Zeilen in {@code Reise}: Dort liegt die
 * Abbuchung hinter der zweiten Bodenpruefung, und die geht in die Bukkit-Registry - keine
 * Probe kaeme je bis zur Buchung. Hier laeuft alles mit {@link SpeicherKasse} und
 * {@link Speicherzug}.
 *
 * <p><b>Mehrere Zahler, alles oder nichts.</b> Bei {@code /tpahere} zahlen zwei. Kann
 * einer nicht, wird fuer KEINEN gebucht. Darum prueft {@link #bezahle} erst ALLE Guthaben
 * und bucht dann - innerhalb eines {@link Zug}s. Die Vorpruefung ist die tragende Zeile:
 * {@link Speicherzug} rollt nichts zurueck, und ohne sie bliebe die Abbuchung des Ersten
 * stehen, wenn der Zweite nicht kann.
 */
public final class Reisekasse {

    /** Wer wie viel zahlt. Ein Posten von 0 Mark bucht nichts und laesst keine Zeile. */
    public record Posten(UUID wer, long betrag) {
        public Posten {
            if (wer == null) {
                throw new IllegalArgumentException("Ein Posten ohne Zahler");
            }
            if (betrag < 0L) {
                throw new IllegalArgumentException("Ein negativer Reisepreis: " + betrag);
            }
        }
    }

    private final Kasse kasse;
    private final Zug zug;

    public Reisekasse(Kasse kasse, Zug zug) {
        if (kasse == null || zug == null) {
            throw new IllegalArgumentException("Ohne Kasse und Zug kein Reisegeld");
        }
        this.kasse = kasse;
        this.zug = zug;
    }

    /** Der erste Posten, dessen Zahler nicht genug hat - oder nichts. Nur lesend. */
    public Optional<Posten> fehlt(List<Posten> posten) {
        for (Posten einer : posten) {
            if (einer.betrag() > 0L && kasse.guthaben(einer.wer()) < einer.betrag()) {
                return Optional.of(einer);
            }
        }
        return Optional.empty();
    }

    /**
     * Bucht alle Posten ab - alle oder keinen.
     *
     * @return {@code false}, wenn einer nicht (mehr) genug hat; dann ist nichts gebucht
     */
    public boolean bezahle(List<Posten> posten) {
        return zug.fuehreAus(() -> {
            if (fehlt(posten).isPresent()) {
                return false;
            }
            for (Posten einer : posten) {
                if (einer.betrag() > 0L && !kasse.abbuchen(einer.wer(), einer.betrag(),
                        Buchungsgrund.REISEKOSTEN)) {
                    // Wirft, damit der Zug zuruecknimmt, was schon gebucht ist.
                    throw new IllegalStateException("Reisekosten nicht gedeckt trotz"
                            + " Pruefung: " + einer);
                }
            }
            return true;
        });
    }

    /**
     * Gibt jedem zurueck, was er gezahlt hat - die Reise kam nicht zustande. In EINEM
     * {@link Zug} [07.12.2026]: Wirft bei {@code /tpahere} der zweite Posten, nimmt die
     * Datenbank auch die Gutschrift des ersten zurueck - beide oder keiner.
     */
    public void erstatte(List<Posten> posten) {
        zug.fuehreAus(() -> {
            for (Posten einer : posten) {
                if (einer.betrag() > 0L) {
                    kasse.gutschreiben(einer.wer(), einer.betrag(),
                            Buchungsgrund.REISEKOSTEN_ERSTATTET);
                }
            }
            return null;
        });
    }
}
