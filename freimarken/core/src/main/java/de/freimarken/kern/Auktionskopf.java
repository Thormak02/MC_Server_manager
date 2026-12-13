package de.freimarken.kern;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Der Kopf einer Auktion fuer Listen und Menues [12.12.2026, H44b, Prueferbefund]: alles
 * ausser dem Inhalt der Ware. Eine Liste mit vielen Auktionen laedt so nie die Spalte
 * {@code ware} (Buchtexte, Kopfdaten) - die braucht nur, wer ausliefert, und der liest die
 * ganze {@link Auktion}.
 *
 * @param beschriftung die Beschriftung der Ware (Anzeige)
 * @param bieter       der Hoechstbietende, {@code null} ohne Gebot
 */
public record Auktionskopf(UUID kennung, UUID einsteller, String beschriftung, String art,
                           long startgebot, long sofortkauf, Instant ende, UUID bieter,
                           long gebot) {

    public Auktionskopf {
        Objects.requireNonNull(kennung, "kennung");
        Objects.requireNonNull(einsteller, "einsteller");
        Objects.requireNonNull(beschriftung, "beschriftung");
        Objects.requireNonNull(art, "art");
        Objects.requireNonNull(ende, "ende");
    }

    /** Der Kopf einer ganzen Auktion - fuer die Speicherfassung. */
    public static Auktionskopf von(Auktion a) {
        return new Auktionskopf(a.kennung(), a.einsteller(), a.ware().beschriftung(), a.art(),
                a.startgebot(), a.sofortkauf(), a.ende(), a.bieter(), a.gebot());
    }
}
