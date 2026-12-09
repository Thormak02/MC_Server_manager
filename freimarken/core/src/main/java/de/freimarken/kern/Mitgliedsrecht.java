package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Ein Mitgliedsrecht, das das Plugin selbst fuehrt [08.12.2026, Teil 8 M1] - eine Zeile in
 * {@code mitgliedsrechte}, Schluessel (spieler, knoten).
 *
 * <p>{@code bis} ist das Ende, wie der Manager es gesendet hat - die Ablage rechnet kein
 * Maximum. Ein Recht mit {@code bis} in der Vergangenheit bleibt als Zeile stehen und gilt
 * nicht mehr ({@link Mitgliedsablage#gueltige}).
 *
 * @param spieler    wem das Recht gehoert
 * @param knoten     der Rechteknoten, gegen die Weissliste geprueft
 * @param bis        bis wann es gilt (ausschliesslich)
 * @param beleg      der Beleg, der es zuletzt gesetzt hat
 * @param geaendertAm wann - von aussen, die Ablage hat keine Uhr
 */
public record Mitgliedsrecht(UUID spieler, String knoten, Instant bis, String beleg,
                             Instant geaendertAm) {

    public Mitgliedsrecht {
        if (spieler == null || knoten == null || bis == null || beleg == null
                || geaendertAm == null) {
            throw new IllegalArgumentException("Ein Mitgliedsrecht braucht Spieler, Knoten,"
                    + " Ende, Beleg und Zeitpunkt");
        }
    }

    /** Ob es zu diesem Zeitpunkt gilt - {@code bis} ist ausschliesslich. */
    public boolean giltAm(Instant jetzt) {
        return bis.isAfter(jetzt);
    }
}
