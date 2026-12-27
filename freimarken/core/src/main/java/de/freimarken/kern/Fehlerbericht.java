package de.freimarken.kern;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * Ein Fehlerbericht aus {@code /bugreport} [27.12.2026].
 *
 * <p>Eine eigene Tabelle und nicht {@link Meldung}: Jene braucht einen Betroffenen und wird
 * von Moderatoren im Spiel bearbeitet, dieser im Manager.
 *
 * @param umgebung was das Plugin selbst dazuschreibt (Fassung, Spielmodus, Gegenstand)
 * @param antwort  der Text an den Spieler, leer solange keiner da ist
 * @param gelesen  ob es fuer den Spieler nichts Neues gibt
 */
public record Fehlerbericht(long nummer, UUID melder, String text, String welt, int x, int y,
                            int z, String umgebung, Instant gemeldetAm, Fehlerstand stand,
                            String antwort, boolean gelesen) {

    public static final int KUERZESTER_TEXT = 10;

    /** Die Laenge der Spalten text, umgebung und antwort; laenger ist auch keine Chatzeile. */
    public static final int LAENGSTER_TEXT = 256;

    public Fehlerbericht {
        if (nummer <= 0L) {
            throw new IllegalArgumentException("Ein Fehlerbericht ohne Nummer: " + nummer);
        }
        if (melder == null || gemeldetAm == null || stand == null) {
            throw new IllegalArgumentException("Ein Fehlerbericht braucht Melder, Zeit und"
                    + " Stand");
        }
        if (welt == null || welt.isBlank()) {
            throw new IllegalArgumentException("Ein Fehlerbericht ohne Welt");
        }
        welt = welt.trim().toLowerCase(Locale.ROOT);
        text = Klartext.geprueft(text, LAENGSTER_TEXT, "Text");
        umgebung = umgebung == null ? "" : umgebung;
        antwort = antwort == null ? "" : antwort;
    }

    public static boolean brauchbarerText(String text) {
        return Klartext.eingabeBrauchbar(text, KUERZESTER_TEXT, LAENGSTER_TEXT);
    }
}
