package de.freimarken.kern;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * DIE RECHNUNGEN DER EINZELFAEHIGKEITEN [13.12.2026, G47, Minibosse Rest B] - rein, ohne
 * Bukkit. Die Wirkung (Partikel, Schaden, Trankwirkung) ist eine duenne Schicht in der
 * Bausteintafel; WIE VIEL und OB steht hier und ist pruefbar.
 *
 * <p>Alle Zahlen kommen aus der Bausteinzeile in {@code gegner.yml}; hier stehen nur die
 * Grenzen, damit ein Tippfehler nichts Unsinniges macht.
 */
public final class Bausteinrechnung {

    /** Ohne {@code reichweite}: so nah muss ein Spieler sein, damit ein Elite-Takt laeuft. */
    public static final int WACH_VORGABE = 16;

    /** Hoechster Prozentwert einer Schwaeche oder eines Rueckschlags (das Zehnfache). */
    public static final int HOECHSTENS_PROZENT = 1000;

    private Bausteinrechnung() {
    }

    /**
     * "Brennt leichter": Schaden einer dieser Ursachen mal {@code prozent}/100, sonst
     * unveraendert. Ursachen klein, wie {@code immun:} (fire, fire_tick, lava ...).
     */
    public static double schwaeche(double schaden, String ursache, Collection<String> ursachen,
                                   int prozent) {
        if (ursache == null || ursachen == null
                || !ursachen.contains(ursache.toLowerCase(Locale.ROOT))) {
            return schaden;
        }
        return schaden * grenze(prozent) / 100.0;
    }

    /**
     * Ein zurueckgeschlagener Feuerball trifft den Gegner mit {@code grund} mal
     * {@code prozent}/100 - statt der 1000 Schaden, mit denen Vanilla einen Ghast sofort
     * toetet. So "trifft doppelt" (200 %) und kein Boss faellt mit einem Schlag.
     */
    public static double rueckschlag(double grund, int prozent) {
        return Math.max(0.0, grund) * grenze(prozent) / 100.0;
    }

    /**
     * Der Knall ohne Rueckstoss [Sturmkriecher]: voller Schaden in der Mitte, linear bis 0 am
     * Rand des Radius; draussen nichts.
     */
    public static double knall(double schaden, double radius, double abstand) {
        if (radius <= 0.0 || abstand >= radius || schaden <= 0.0) {
            return 0.0;
        }
        return schaden * (1.0 - Math.max(0.0, abstand) / radius);
    }

    /**
     * Ob ein Wesen jetzt unsichtbar ist [Schattenwanderer]: solange KEIN Spieler naeher als
     * {@code abstand} Bloecke ist. {@code naechster} &lt; 0 heisst: niemand in Reichweite.
     */
    public static boolean verborgen(double naechster, double abstand) {
        return naechster < 0.0 || naechster > abstand;
    }

    /**
     * Wie nah ein Spieler sein muss, damit der Takt eines besonderen Mobs laeuft: die
     * groesste {@code reichweite} seiner Takt-Bausteine, mindestens {@link #WACH_VORGABE}
     * (so weit sieht man seine Partikel auch ohne Takt-Baustein). Ist niemand so nah, kostet
     * ein besonderer Mob im Takt nur diese eine Frage.
     */
    public static int wachReichweite(List<Gegnerwerte.Baustein> imTakt) {
        int r = WACH_VORGABE;
        for (Gegnerwerte.Baustein b : imTakt) {
            r = Math.max(r, b.reichweite());
        }
        return r;
    }

    private static int grenze(int prozent) {
        return Math.max(0, Math.min(HOECHSTENS_PROZENT, prozent));
    }
}
