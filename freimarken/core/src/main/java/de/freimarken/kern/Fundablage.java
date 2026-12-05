package de.freimarken.kern;

import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Welche Fundstuecke ein Spieler gefunden hat - der Vertrag beider Umsetzungen.
 *
 * <p>Dieselbe Bauart wie {@link Rundgangsablage}, mit einem Unterschied, und der ist der
 * Grund fuer diese eigene Schnittstelle: <b>Ein Fund zahlt.</b> Darum ist die Antwort von
 * {@link #merke} der Riegel gegen die zweite Belohnung, und er steht als ERSTER Schritt in
 * dem Zug, der bucht ({@link Fundbuch}). Wer eine Stelle zweimal anklickt, bekommt beim
 * zweiten Mal {@code false} - und dann wird nichts gebucht.
 *
 * <p>Fuenf Zusagen:
 *
 * <ol>
 *   <li><b>EINE Zeile je Spieler und Stelle</b>, nicht eine Zahl je Spieler: Eine Zahl
 *       saehe nicht, WELCHE Stelle gefunden ist, und zahlte fuer jeden zweiten Klick auf
 *       dieselbe.</li>
 *   <li><b>Die Ablage weiss nicht, welche Stellen es gibt.</b> Das sagt
 *       {@link Fundverzeichnis}. Eine Zeile zu einer herausgenommenen Stelle bleibt
 *       stehen und zaehlt nicht mehr.</li>
 *   <li><b>Die Marke {@link #ALLE_GEFUNDEN} ist eine Zeile wie jede andere</b> - der Riegel
 *       gegen die zweite Belohnung fuer "alle gefunden". Fuegt der Betreiber spaeter eine
 *       Stelle hinzu und findet der Spieler auch sie, ist er wieder bei "alle" - und die
 *       Marke steht schon da.</li>
 *   <li><b>Zuruecksetzen nimmt ALLES</b> eines Spielers, die Marke eingeschlossen
 *       ({@link #vergiss}). Danach zahlt jeder Fund erneut - das ist die Sache des Teams,
 *       das zuruecksetzt, und sein Befehl sagt es.</li>
 *   <li><b>Die Ablage hat keine Uhr.</b> Der Zeitpunkt kommt von aussen.</li>
 * </ol>
 */
public interface Fundablage {

    /**
     * Die Zeile, die "alle gefunden und belohnt" heisst.
     *
     * <p>Mit einem Stern vorn, und das ist der Riegel: {@link Fundstelle#MUSTER} beginnt
     * mit einem Buchstaben, also kann keine Stelle so heissen - auch keine, die ein
     * Betreiber morgen "alle" nennt.
     */
    String ALLE_GEFUNDEN = "*alle";

    /**
     * Welche Stellen dieser Spieler gefunden hat - die Namen, kleingeschrieben, dazu
     * womoeglich {@link #ALLE_GEFUNDEN}.
     *
     * @return eine leere Menge fuer einen Spieler, von dem die Ablage nichts weiss
     */
    Set<String> gefunden(UUID spieler);

    /**
     * Traegt einen Fund ein.
     *
     * @return {@code true}, wenn er NEU war - nur dann wird belohnt
     */
    boolean merke(UUID spieler, String stelle, Instant jetzt);

    /**
     * Nimmt alle Funde dieses Spielers heraus - die Marke {@link #ALLE_GEFUNDEN}
     * eingeschlossen.
     *
     * @return wie viele Zeilen es waren
     */
    int vergiss(UUID spieler);

    /**
     * Die eine Pruefung, die beide Umsetzungen von {@link #merke} machen.
     *
     * @return der Name, kleingeschrieben - die Umsetzung legt genau diesen ab
     */
    static String pruefeUndNormalisiere(UUID spieler, String stelle, Instant jetzt) {
        if (spieler == null || jetzt == null) {
            throw new IllegalArgumentException("Spieler und Zeitpunkt sind Pflicht;"
                    + " die Ablage hat keine eigene Uhr");
        }
        if (stelle == null || stelle.isBlank()) {
            throw new IllegalArgumentException("Ein Fund ohne Stelle - der Name ist sein"
                    + " Schluessel");
        }
        String rein = stelle.trim().toLowerCase(Locale.ROOT);
        if (rein.length() > Fundstelle.HOECHSTE_SCHLUESSELLAENGE) {
            // Hier und nicht erst in der Datenbank: Sonst naehme die Speicherfassung an,
            // was MariaDB abweist.
            throw new IllegalArgumentException("Der Name \"" + rein + "\" ist laenger als "
                    + Fundstelle.HOECHSTE_SCHLUESSELLAENGE + " Zeichen - so lang ist die"
                    + " Spalte in der Ablage.");
        }
        return rein;
    }

    /** Die eine Pruefung vor {@link #gefunden} und {@link #vergiss}. */
    static void pruefePflichten(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es nichts zu lesen und"
                    + " nichts zu loeschen");
        }
    }
}
