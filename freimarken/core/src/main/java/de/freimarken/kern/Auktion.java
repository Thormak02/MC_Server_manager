package de.freimarken.kern;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Eine laufende Auktion [12.12.2026, H44] - EIN Stapel, eingestellt von einem Spieler.
 *
 * <p><b>Die Kennung ist eine UUID und keine fortlaufende Nummer.</b> Sie entsteht VOR dem
 * Zug, der die Zeile schreibt: Wird das Festschreiben ungewiss, fragt der Aufrufer mit
 * genau dieser Kennung nach, ob die Zeile steht. Eine AUTO_INCREMENT-Nummer kennt er dann
 * nicht, und sie kommt nach einem Neustart womoeglich wieder.
 *
 * <p>Die Ware liegt als Text in der Zeile ({@link Abholgut}) - der Kern weiss nicht, was ein
 * Gegenstand ist. Ohne Gebot ist {@link #bieter} leer und {@link #gebot} 0.
 *
 * @param kennung      wer die Auktion ist
 * @param einsteller   wem die Ware gehoert und wer den Erloes bekommt
 * @param ware         der Stapel samt Beschriftung
 * @param art          die Art des Stapels in Kleinbuchstaben (fuer Verbotsliste und Anzeige)
 * @param startgebot   das kleinste erste Gebot, mindestens 1
 * @param sofortkauf   der Sofortkaufpreis, 0 = keiner; sonst ueber dem Startgebot
 * @param eingestellt  wann eingestellt
 * @param ende         wann sie endet
 * @param bieter       der Hoechstbietende, oder {@code null}
 * @param gebot        sein Gebot - liegt in der Treuhand; 0 ohne Bieter
 */
public record Auktion(UUID kennung, UUID einsteller, Abholgut ware, String art,
                      long startgebot, long sofortkauf, Instant eingestellt, Instant ende,
                      UUID bieter, long gebot) {

    /** So lang darf eine Art sein (Spalte VARCHAR(64)). */
    public static final int LAENGSTE_ART = 64;

    public Auktion {
        if (kennung == null || einsteller == null || ware == null || eingestellt == null
                || ende == null) {
            throw new IllegalArgumentException("Einer Auktion fehlt Kennung, Einsteller,"
                    + " Ware oder Zeit");
        }
        if (art == null || art.isBlank() || art.length() > LAENGSTE_ART) {
            throw new IllegalArgumentException("Eine Auktion braucht eine Art mit 1 bis "
                    + LAENGSTE_ART + " Zeichen, nicht \"" + art + "\"");
        }
        if (startgebot < 1L) {
            throw new IllegalArgumentException("Das Startgebot ist mindestens 1 Mark, nicht "
                    + startgebot);
        }
        if (sofortkauf != 0L && sofortkauf <= startgebot) {
            throw new IllegalArgumentException("Der Sofortkauf (" + sofortkauf + ") muss ueber"
                    + " dem Startgebot (" + startgebot + ") liegen oder 0 sein");
        }
        if (!ende.isAfter(eingestellt)) {
            throw new IllegalArgumentException("Eine Auktion endet nach ihrem Beginn");
        }
        if ((bieter == null) != (gebot == 0L) || gebot < 0L) {
            throw new IllegalArgumentException("Bieter und Gebot gehoeren zusammen: "
                    + bieter + " / " + gebot);
        }
        if (bieter != null && gebot < startgebot) {
            throw new IllegalArgumentException("Ein Gebot unter dem Startgebot gibt es nicht");
        }
    }

    /** Der Hoechstbietende, wenn es einen gibt. */
    public Optional<UUID> hoechstbietender() {
        return Optional.ofNullable(bieter);
    }

    /** Ob die Auktion zu diesem Zeitpunkt vorbei ist (das Ende selbst gilt als vorbei). */
    public boolean vorbei(Instant jetzt) {
        return !jetzt.isBefore(ende);
    }

    /** Dieselbe Auktion mit einem neuen Hoechstgebot. */
    public Auktion mitGebot(UUID neuerBieter, long neuesGebot) {
        return new Auktion(kennung, einsteller, ware, art, startgebot, sofortkauf, eingestellt,
                ende, neuerBieter, neuesGebot);
    }
}
