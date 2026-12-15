package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;

/**
 * DIE HANDSPUR [13.12.2026, R49 Plan 2.5, Bahn E] - eine kurze Spur je Spielerhandlung.
 *
 * <p>Bricht ein Spieler das zweite Zuckerrohr, faellt das dritte einen Tick spaeter OHNE
 * Spieler ({@code BlockDestroyEvent}). Die Spur legt diesen Nachbruch als Spielerhand
 * aus: Sie deckt die Saeule (Hoehe nach oben und unten, seitlich nur {@code weite}) fuer
 * {@code ticks}. Ohne sie gaebe jede Handernte von Bambus oder Chorus nur die Haelfte.
 *
 * <p><b>Kolbenbrueche fragen die Spur nie</b> - sie laufen ueber {@code BlockBreakBlockEvent}
 * und kennen keine Spielerhand. Wer die Spur fragt, ist allein der Nachbruch.
 *
 * <p>Die Liste liegt im Speicher, altert beim Zugriff und ist gedeckelt: Ein Spieler, der
 * neben einer Farm Bloecke bricht, oeffnet nur seine eine Saeule und fuellt nie den
 * Speicher. Eine Spur ist nach einem Neustart weg - die sichere Richtung.
 *
 * <p>Nicht fuer mehrere Faeden: alle Aufrufe kommen vom Haupt-Faden des Servers.
 */
public final class Handspur {

    /** Mehr Spuren gleichzeitig gibt es nicht - die aeltesten fallen zuerst. */
    public static final int HOECHSTENS = 512;

    private record Eintrag(String welt, int x, int y, int z, int weite, int hoehe, long bis) {
    }

    private final List<Eintrag> liste = new ArrayList<>();

    /**
     * Legt eine Spur.
     *
     * @param jetzt  die Tickzeit
     * @param ticks  wie lange sie deckt
     * @param hoehe  Bloecke nach oben UND nach unten
     * @param weite  Bloecke seitlich (Wuerfelabstand)
     */
    public void lege(String welt, int x, int y, int z, int weite, int hoehe, long jetzt,
            int ticks) {
        altern(jetzt);
        if (liste.size() >= HOECHSTENS) {
            liste.remove(0);
        }
        liste.add(new Eintrag(welt, x, y, z, Math.max(0, weite), Math.max(0, hoehe),
                jetzt + Math.max(0, ticks)));
    }

    /** Deckt eine Spur diesen Ort zu dieser Zeit? */
    public boolean deckt(String welt, int x, int y, int z, long jetzt) {
        altern(jetzt);
        for (Eintrag e : liste) {
            if (e.welt.equals(welt) && Math.abs(x - e.x) <= e.weite
                    && Math.abs(z - e.z) <= e.weite && Math.abs(y - e.y) <= e.hoehe) {
                return true;
            }
        }
        return false;
    }

    /** Wie viele Spuren gerade stehen (nach dem Altern) - fuer Proben. */
    public int anzahl(long jetzt) {
        altern(jetzt);
        return liste.size();
    }

    private void altern(long jetzt) {
        liste.removeIf(e -> jetzt > e.bis);
    }
}
