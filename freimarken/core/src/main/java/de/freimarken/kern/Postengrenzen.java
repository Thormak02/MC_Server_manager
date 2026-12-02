package de.freimarken.kern;

import java.util.EnumMap;
import java.util.Map;

/**
 * Was ein Katalogposten UND ein Kosmetikposten gemeinsam einhalten - Schluessel, Preis und
 * Bedingungen (Plan 15 Zeile 18a).
 *
 * <p><b>Eine Stelle fuer beide</b>: Beide Posten stehen im selben Abschnitt
 * {@code muenzhaus:}, werden mit demselben Befehl gekauft und teilen einen Namensraum. Ein
 * Betreiber soll EINE Regel fuer den Namen lernen, und eine zweite Abschrift liefe beim
 * naechsten Umbau von der ersten weg.
 *
 * <p><b>Warum eine eigene Klasse und nicht {@link Muenzwerte}</b>: Die Klassenvorbereitung.
 * {@code Muenzwerte.VORGABE} braucht {@code Kosmetikwerte.VORGABE}, und die Vorgabe der
 * Kosmetik baut Kosmetikposten. Riefe deren Konstruktor eine Methode von {@code Muenzwerte},
 * liefe die Vorbereitung im Kreis - wer zuerst die Kosmetik anfasst, bekaeme eine Muenzwerte-
 * Vorgabe, deren Kosmetik noch {@code null} ist, und jede weitere Probe nur noch
 * {@code NoClassDefFoundError}. Diese Klasse haengt an nichts als an den Konstanten von
 * {@code Muenzwerte}, und die setzt der Uebersetzer als Wert ein.
 */
final class Postengrenzen {

    private Postengrenzen() {
    }

    /** Ob dieser Schluessel taugt - siehe {@link Muenzwerte#brauchbarerSchluessel}. */
    static boolean schluessel(String schluessel) {
        return schluessel != null && schluessel.matches(Muenzwerte.MUSTER)
                && schluessel.length() <= Muenzwerte.HOECHSTE_SCHLUESSELLAENGE;
    }

    /** Ob dieser Preis taugt - siehe {@link Muenzwerte#brauchbarerPreis}. */
    static boolean preis(long preis) {
        return preis >= 0L && preis <= Muenzwerte.HOECHSTER_PREIS;
    }

    /**
     * Die Bedingungen eines Postens, geprueft - oder ein Wurf.
     *
     * <p>Die untere Grenze ist 1 und nicht 0, wie bei der Rangstufe: Eine 0 ist keine
     * Bedingung, sondern eine Zeile, die nie wirkt. Wer keine Bedingung will, laesst die
     * Zeile weg. {@code null} heisst: keine.
     *
     * @param schluessel der Posten - nur fuer die Meldung
     */
    static Map<Bedingungsart, Long> bedingungen(String schluessel,
                                                Map<Bedingungsart, Long> bedingungen) {
        Map<Bedingungsart, Long> geprueft = new EnumMap<>(Bedingungsart.class);
        if (bedingungen != null) {
            for (var zeile : bedingungen.entrySet()) {
                if (zeile.getKey() == null) {
                    throw new IllegalArgumentException("Eine Bedingung ohne Art in \""
                            + schluessel + "\"");
                }
                long wert = zeile.getValue() == null ? 0L : zeile.getValue();
                if (wert < 1L || wert > zeile.getKey().hoechsterWert()) {
                    throw new IllegalArgumentException("Die Bedingung "
                            + zeile.getKey().schluessel() + " von \"" + schluessel
                            + "\" ist " + wert + " und liegt nicht zwischen 1 und "
                            + zeile.getKey().hoechsterWert() + ".");
                }
                geprueft.put(zeile.getKey(), wert);
            }
        }
        return Map.copyOf(geprueft);
    }
}
