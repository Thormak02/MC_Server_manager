package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Eine Werbung [07.12.2026, C4] - Hervorhebung in {@code /markt} ({@link Werbebuch#MARKT}, mit
 * der Schildstelle des Kistenshops) oder eine Zeile am Aushang im Kontor
 * ({@link Werbebuch#AUSHANG}, mit Text). Laeuft von {@code von} bis {@code bis}; danach ist sie
 * abgelaufen, ohne dass jemand sie anfasst.
 *
 * @param welt     Welt der Schildstelle (nur markt), sonst {@code null}
 * @param text     der Aushangtext (nur aushang), sonst {@code null}
 * @param bezahlt  was insgesamt gebucht wurde - Verlaengerungen eingerechnet
 * @param entfernt die Kennung des Teammitglieds, das sie entfernt hat; {@code null} = steht
 */
public record Werbung(long id, String art, UUID spieler, String welt, int x, int y, int z,
                      String text, Instant von, Instant bis, long bezahlt, UUID entfernt) {

    public Werbung {
        if (art == null || spieler == null || von == null || bis == null) {
            throw new IllegalArgumentException("Werbung braucht Art, Spieler und Zeiten");
        }
    }

    /** Ob sie zur Zeit {@code jetzt} laeuft: nicht entfernt und noch nicht abgelaufen. */
    public boolean laeuft(Instant jetzt) {
        return entfernt == null && jetzt.isBefore(bis);
    }

    /** Ob sie an dieser Schildstelle haengt. */
    public boolean an(String w, int sx, int sy, int sz) {
        return w != null && w.equals(welt) && x == sx && y == sy && z == sz;
    }
}
