package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Ein ausgestellter Verknuepfungscode, wie er abgelegt wird - als HASH und nie als
 * Klartext (Schritt 17, Tabelle {@code verknuepfcodes}).
 *
 * @param codeHash     SHA-256 des Codes, hexadezimal klein ({@link Verknuepfcode#hash})
 * @param spieler      wem der Code gehoert
 * @param ausgestelltAm wann er ausgestellt wurde - von aussen, die Ablage hat keine Uhr
 * @param giltBis      bis wann er gilt, AUSSCHLIESSLICH: ab diesem Zeitpunkt ist er
 *                     abgelaufen. Dieselbe Grenze wie auf der Seite
 *                     ({@code gilt_bis > jetzt}) und im Aufraeumen
 *                     ({@code gilt_bis <= jetzt})
 */
public record Verknuepfeintrag(String codeHash, UUID spieler, Instant ausgestelltAm,
                               Instant giltBis) {

    public Verknuepfeintrag {
        if (spieler == null || ausgestelltAm == null || giltBis == null) {
            throw new IllegalArgumentException("Spieler und beide Zeitpunkte sind"
                    + " Pflicht; die Ablage hat keine eigene Uhr");
        }
        if (!Verknuepfcode.istHash(codeHash)) {
            // Hier und nicht erst in der Datenbank: Ein Klartext an dieser Stelle waere
            // genau das, was nie gespeichert werden darf - und die Speicherfassung
            // kennt keine Spaltenbreite, die ihn abwiese.
            throw new IllegalArgumentException("Ein Verknuepfeintrag traegt den Hash des"
                    + " Codes - " + Verknuepfcode.HASHLAENGE + " Zeichen 0-9 und a-f -"
                    + " und nie den Code selbst.");
        }
        if (!giltBis.isAfter(ausgestelltAm)) {
            throw new IllegalArgumentException("Ein Code, der bei der Ausstellung schon"
                    + " abgelaufen ist, waere einer, den niemand einloesen kann.");
        }
    }

    /** Ob der Code zu diesem Zeitpunkt noch gilt. */
    public boolean giltNoch(Instant jetzt) {
        if (jetzt == null) {
            throw new IllegalArgumentException("Ohne Zeitpunkt keine Antwort");
        }
        return giltBis.isAfter(jetzt);
    }
}
