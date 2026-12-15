package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Ein Beitrittshinweis an einen Stadtbesitzer [13.12.2026, N48, Nutzerentscheid] (Tabelle
 * {@code stadt_hinweise}): Seine Freistadt hat ihr letztes vergebenes Grundstueck verloren,
 * und Teleporter und Ladenrecht ruhen. Er liest es sofort, wenn er online ist, sonst beim
 * naechsten Beitritt - EINMAL. Gelesen wird erst NACH dem Senden vermerkt (Muster
 * {@link Haushinweis}, Lehre antwort-als-zustand).
 *
 * <p>Ohne Weltspalte mit Absicht: Die Stadt steht als Nummer da, und der Weltumzug muss
 * diese Tabelle darum nicht kennen.
 *
 * @param id      die Nummer - steigt; beim Vermerken steht der Spieler mit in der Bedingung
 * @param spieler der Stadtbesitzer zur Zeit der Tat
 * @param stadt   die Nummer der Stadt ({@link Parzelle#id()})
 * @param name    der Name der Stadt zur Zeit der Tat - fuer Auskunft und Protokoll; der
 *                Satz an den Spieler nennt den HEUTIGEN Namen
 * @param art     was geschah
 * @param am      wann
 */
public record Stadthinweis(long id, UUID spieler, long stadt, String name, Art art,
                           Instant am) {

    /** Hoechstlaenge des Namens - die der Spalte {@code parzellen.name}. */
    public static final int NAME_HOECHSTENS = 32;

    /** Was geschah - das Wort steht in der Spalte {@code art}. */
    public enum Art {
        /** Die Auflage ist nicht mehr erfuellt: das letzte vergebene Grundstueck ist weg. */
        AUFLAGE("auflage");

        private final String wort;

        Art(String wort) {
            this.wort = wort;
        }

        public String wort() {
            return wort;
        }

        /** Die Art zum Wort - wirft bei einem unbekannten. */
        public static Art ausWort(String wort) {
            for (Art a : values()) {
                if (a.wort.equals(wort)) {
                    return a;
                }
            }
            throw new IllegalArgumentException("Unbekannte Hinweisart: " + wort);
        }
    }

    public Stadthinweis {
        if (id < 1L || spieler == null || stadt < 1L || art == null || am == null) {
            throw new IllegalArgumentException("Ein Stadthinweis braucht Nummer, Spieler,"
                    + " Stadt, Art und Zeitpunkt");
        }
        pruefeName(name);
    }

    /** Ein Name ist nicht leer und passt in die Spalte - wirft sonst. */
    public static String pruefeName(String name) {
        if (name == null || name.isBlank() || name.length() > NAME_HOECHSTENS) {
            throw new IllegalArgumentException("Ein Stadtname hat 1 bis " + NAME_HOECHSTENS
                    + " Zeichen: " + name);
        }
        return name;
    }
}
