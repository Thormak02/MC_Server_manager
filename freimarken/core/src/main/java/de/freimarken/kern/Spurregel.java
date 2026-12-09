package de.freimarken.kern;

import java.util.HashMap;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;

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

    /**
     * Welche Spur zur Bewegung gehoert - der VORRANG an EINER Stelle [08.12.2026, E7].
     *
     * <p>Wer gleitet, zieht die Flugspur, wer sitzt, die Reitspur, sonst die Laufspur - nie
     * zwei auf einmal. Die Laufspur fragt dieselbe Stelle und schweigt darum beim Gleiten
     * und Reiten; ob das Tier, auf dem er sitzt, ein Reittier aus {@code reittiere:} ist,
     * entscheidet erst der Spurtakt (in einem Boot gibt es keine Spur, auch keine Laufspur).
     *
     * @param gleitet ob er mit Elytren gleitet
     * @param sitzt   ob er auf etwas sitzt - Tier, Boot, Lore
     */
    public static Kosmetikart welcheArt(boolean gleitet, boolean sitzt) {
        if (gleitet) {
            return Kosmetikart.FLUGSPUR;
        }
        if (sitzt) {
            return Kosmetikart.REITSPUR;
        }
        return Kosmetikart.LAUFSPUR;
    }

    /**
     * Die Drossel des Spurtakts nach dem WEG, je Spieler UND Art getrennt.
     *
     * <p>Getrennt, weil ein Spieler vom Pferd steigt und losgleitet: Die Flugspur misst ab
     * ihrem eigenen letzten Punkt, nicht ab dem letzten Hufschlag. Ein Weltwechsel zaehlt als
     * erster Punkt. Nicht threadsicher - nur der Haupttakt ruft.
     */
    public static final class Wegmerker {

        private record Punkt(String welt, double x, double y, double z) {
        }

        private final Map<UUID, Map<Kosmetikart, Punkt>> letzte = new HashMap<>();

        /**
         * Ob jetzt gezeichnet wird - und wenn ja, ist dieser Punkt der neue letzte.
         *
         * @param mindestweg wie weit er seit dem letzten Punkt DIESER Art gekommen sein muss
         */
        public boolean weiter(UUID wer, Kosmetikart art, String welt, double x, double y,
                              double z, double mindestweg) {
            Map<Kosmetikart, Punkt> seine = letzte.computeIfAbsent(wer, w -> new HashMap<>());
            Punkt vorher = seine.get(art);
            if (vorher != null && vorher.welt().equals(welt)) {
                double dx = x - vorher.x();
                double dy = y - vorher.y();
                double dz = z - vorher.z();
                if (dx * dx + dy * dy + dz * dz < mindestweg * mindestweg) {
                    return false;
                }
            }
            seine.put(art, new Punkt(welt, x, y, z));
            return true;
        }

        /** Vergisst einen Spieler - beim Verlassen. */
        public void vergiss(UUID wer) {
            letzte.remove(wer);
        }

        /** Wie viele Spieler gemerkt sind - fuer Proben. */
        public int gemerkt() {
            return letzte.size();
        }
    }
}
