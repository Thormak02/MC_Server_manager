package de.freimarken.kern;

import java.util.OptionalLong;
import java.util.Set;

/**
 * Ob hinter einem Spieler gerade eine Laufspur gezeichnet wird (Plan 15 Zeile 18a).
 *
 * <p><b>Eine reine Entscheidung:</b> Hereingegeben werden die {@link Effektlage}, die Uhr
 * und die Werte - die Wache fragt Bukkit, diese Klasse rechnet. Ob der Spieler eine
 * Laufspur angelegt hat, fragt die Wache vorher: Ohne Spur gibt es nichts zu entscheiden.
 *
 * <p><b>Die Drossel je Spieler</b> ist {@code abstand-ms}: Ein Spieler, der rennt oder
 * fliegt, wechselt mehrmals je Sekunde den Block, und jede Spur ist Last fuer jeden, der
 * zusieht. Die Uhr ist eine STETIGE in Millisekunden, die nicht zurueckspringt - darum ist
 * hier ein Rueckwaertslauf kein Fall.
 */
public final class Spurregel {

    private Spurregel() {
    }

    /**
     * Ob jetzt eine Spur gezeichnet wird.
     *
     * @param lage    wo er steht und ob ihn jemand sieht
     * @param jetztMs die stetige Uhr in Millisekunden
     * @param letzte  wann seine letzte Spur gezeichnet wurde - leer, wenn noch keine
     * @param werte   die Werte der Laufspur, die GELTEN
     * @param welten  die SCHLUESSEL zu {@code werte.welten()} - die Werte tragen die Namen
     *                der Datei, die Welt ihren Schluessel; umgewandelt wird einmal je
     *                Neuladen und nicht je Schritt
     */
    public static boolean zeichne(Effektlage lage, long jetztMs, OptionalLong letzte,
                                  Kosmetikwerte.Spurwerte werte, Set<String> welten) {
        if (!lage.erlaubtIn(welten)) {
            return false;
        }
        return letzte.isEmpty() || jetztMs - letzte.getAsLong() >= werte.abstandMs();
    }
}
