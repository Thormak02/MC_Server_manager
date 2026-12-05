package de.freimarken.paper;

/**
 * Eine gefahrene Zeit als Text - Minuten, Sekunden und Hundertstel: {@code 1:23,45}.
 *
 * <p><b>Die Form steht im Programm und nicht in der Sprachdatei</b>, wie der Tausenderpunkt
 * eines Betrags: Ein Muster fuer eine Dauer gibt es in {@code DateTimeFormatter} nicht, und
 * eine Einstellzeile dafuer waere eine Zusage, die keine Probe halten kann. Ab einer Stunde
 * kommen die Stunden davor: {@code 1:02:03,45}.
 *
 * <p>Gemessen wird im Takt des Servers - eine Zeit ist auf etwa eine zwanzigstel Sekunde
 * genau. Die Hundertstel stehen trotzdem da: Zwei Laeufe, die im selben Takt enden, sind
 * gleich schnell, und das zeigen sie auch.
 */
final class Rennzeit {

    private Rennzeit() {
    }

    /** Die Zeit in Millisekunden als Text - negative zaehlen als 0. */
    static String text(long millisekunden) {
        long ms = Math.max(0L, millisekunden);
        long hundertstel = ms / 10L % 100L;
        long sekunden = ms / 1_000L % 60L;
        long minuten = ms / 60_000L % 60L;
        long stunden = ms / 3_600_000L;
        String rest = String.format(java.util.Locale.ROOT, "%02d,%02d", sekunden, hundertstel);
        if (stunden > 0L) {
            return stunden + ":" + String.format(java.util.Locale.ROOT, "%02d", minuten) + ":"
                    + rest;
        }
        return minuten + ":" + rest;
    }
}
