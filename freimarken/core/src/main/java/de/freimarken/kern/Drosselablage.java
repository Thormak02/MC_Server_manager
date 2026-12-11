package de.freimarken.kern;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/**
 * Die Zeiten der Drosseln, die einen Neustart ueberleben muessen [11.12.2026, A37] - Tabelle
 * {@code drossel_zeit}, je Art und Schluessel EIN Zeitpunkt. Vorher lebten sie nur im
 * Speicher, und ein Neustart setzte den Abstand zurueck: der serverweite Ausruf-Abstand
 * ({@code vorrat.ausruf.abstand}) und die letzte Fest-Ansage je Stadtkasse
 * ({@code stadtfest.ansage-abstand-stunden}).
 *
 * <p>Zugesagt fuer JEDE Umsetzung (DrosselVertrag): ein unbekannter Schluessel ist leer;
 * {@link #merke} ueberschreibt; die Zeit kommt auf die Millisekunde zurueck; Arten sind
 * getrennt; {@link #vergiss} nimmt genau einen Eintrag. Ein Fehler des Speichers geht als
 * Wurf hinaus; die Ablage faengt nichts.
 */
public interface Drosselablage {

    /** Der serverweite Ausruf [A32]; Schluessel {@link #SERVER}. */
    String AUSRUF = "ausruf";

    /** Die letzte Fest-Ansage je Stadtkasse [E25]; Schluessel die Kasse (UUID). */
    String FEST_ANSAGE = "fest_ansage";

    /**
     * Die Buchungszeit je Fest [E33]; Schluessel {@code <kasse>:<id>} - die Nummer allein
     * kann nach einem Neustart wiederkommen (AUTO_INCREMENT), mit der Kasse nicht verwechselt.
     */
    String FEST_GEBUCHT = "fest_gebucht";

    /** Der Schluessel einer serverweiten Drossel. */
    String SERVER = "server";

    /** Hoechstlaenge der Art (Spalte {@code art}). */
    int ART_LAENGE = 16;

    /** Hoechstlaenge des Schluessels (Spalte {@code schluessel}). */
    int SCHLUESSEL_LAENGE = 64;

    /** Die gemerkte Zeit - leer, wenn es keine gibt. */
    Optional<Instant> lies(String art, String schluessel);

    /** Alle Eintraege dieser Art, Schluessel -> Zeit (leer, wenn keiner). */
    Map<String, Instant> alle(String art);

    /** Merkt {@code zeit} unter Art und Schluessel; ein vorhandener Eintrag wird ersetzt. */
    void merke(String art, String schluessel, Instant zeit);

    /** Nimmt den Eintrag weg; fehlt er, geschieht nichts. */
    void vergiss(String art, String schluessel);

    /** Art und Schluessel pruefen - nicht leer, nicht zu lang; sonst IllegalArgumentException. */
    static void pruefe(String art, String schluessel) {
        if (art == null || art.isBlank() || art.length() > ART_LAENGE) {
            throw new IllegalArgumentException("Drosselart ungueltig: " + art);
        }
        if (schluessel == null || schluessel.isBlank()
                || schluessel.length() > SCHLUESSEL_LAENGE) {
            throw new IllegalArgumentException("Drosselschluessel ungueltig: " + schluessel);
        }
    }
}
