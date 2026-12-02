package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Ein gekaufter Kosmetikposten - wem er gehoert, wer ihn bezahlt hat und wann.
 *
 * <p><b>Traeger und Zahler sind zwei Felder</b>, weil sie bei der Stadtkosmetik
 * verschieden sind: Der Traeger ist die Kasse der Freistadt, gezahlt hat ihr Besitzer.
 * Bei der Spielerkosmetik steht in beiden dieselbe UUID.
 *
 * <p><b>Der Posten ist der Schluessel aus der Einstellungsdatei</b> und wird hier nach
 * derselben Regel geprueft wie dort ({@link Muenzwerte#brauchbarerSchluessel}). Das ist
 * mehr als Ordnung: Die Spalte vergleicht ohne Ruecksicht auf Gross- und Kleinschreibung
 * und auf Leerzeichen am Ende, die Fassung im Arbeitsspeicher dagegen Zeichen fuer
 * Zeichen. Nur ein Schluessel ohne Grossbuchstaben und ohne Leerzeichen ist in beiden
 * Fassungen derselbe.
 *
 * <p><b>Der Preis ist der, der gezahlt wurde</b> - 0 heisst gratis. Nach oben ist er
 * nicht begrenzt: Eine Zeile aus der Datenbank muss auch dann lesbar bleiben, wenn die
 * Grenze fuer kuenftige Preise einmal enger wird.
 *
 * <p>{@code am} kommt von aussen; eine Ablage hat keine eigene Uhr.
 */
public record Kosmetikstueck(UUID traeger, Kosmetikart art, String posten,
                             UUID bezahltVon, long preis, Instant am) {

    public Kosmetikstueck {
        if (traeger == null || art == null || bezahltVon == null || am == null) {
            throw new IllegalArgumentException("Traeger, Art, Zahler und Zeitpunkt sind"
                    + " Pflicht; die Ablage hat keine eigene Uhr");
        }
        if (!Muenzwerte.brauchbarerSchluessel(posten)) {
            throw new IllegalArgumentException("Kein brauchbarer Postenschluessel: "
                    + posten);
        }
        if (preis < 0L) {
            throw new IllegalArgumentException("Ein Preis unter 0 ist kein Kauf: "
                    + preis);
        }
    }
}
