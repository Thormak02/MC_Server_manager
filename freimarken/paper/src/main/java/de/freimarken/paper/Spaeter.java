package de.freimarken.paper;

/**
 * Die Naht zum Zeitplaner von Bukkit: etwas nach einigen Ticks im Hauptfaden tun (Plan 15
 * Zeile 18a, K6).
 *
 * <p>Eine Naht, damit die Feuerwerkswache ohne Server pruefbar ist: Eine Probe haelt die
 * geplante Tat fest und ruft sie, wann sie will - also auch erst, nachdem der Spieler die
 * Welt gewechselt hat oder gegangen ist. Im Plugin steht dahinter
 * {@code runTaskLater}.
 */
@FunctionalInterface
interface Spaeter {

    /**
     * Fuehrt {@code was} nach so vielen Ticks im Hauptfaden aus.
     *
     * @return was die geplante Tat wieder abbricht - beim Abschalten und wenn derselbe
     *         Spieler vorher noch einmal beitritt
     */
    Runnable in(long ticks, Runnable was);
}
