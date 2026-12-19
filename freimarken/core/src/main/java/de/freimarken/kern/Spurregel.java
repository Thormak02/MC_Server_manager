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
     * Welche Spur zur Lage gehoert, mit dem STAND [18.12.2026, R55 A55] - die Aura steht an
     * derselben Stelle wie der Vorrang der Spuren.
     *
     * <p>Wer gleitet oder sitzt, bekommt seine Spur wie oben - auch still auf dem Pferd keine
     * Aura. Nur wer zu Fuss lange genug still steht ({@link Stillstandmerker}), bekommt die
     * Aura, wer geht, die Laufspur. So doppelt sich nie etwas.
     *
     * @param gleitet    ob er mit Elytren gleitet
     * @param sitzt      ob er auf etwas sitzt - Tier, Boot, Lore
     * @param stehtStill ob er lange genug still steht
     */
    public static Kosmetikart welcheArt(boolean gleitet, boolean sitzt, boolean stehtStill) {
        Kosmetikart bewegung = welcheArt(gleitet, sitzt);
        if (bewegung == Kosmetikart.LAUFSPUR && stehtStill) {
            return Kosmetikart.AURA;
        }
        return bewegung;
    }

    /** Die Aura: wie weit ihr Kreis um die Mitte des Spielers reicht, in Bloecken [R55 A55]. */
    public static final double AURA_HALBMESSER = 0.6;

    /** Die Aura: wie hoch ueber den Fuessen ihr Kreis liegt - auf Hoehe des Rumpfes. */
    public static final double AURA_HOEHE = 1.0;

    /** Die Aura: um wie viel sich ihr Kreis je Takt weiterdreht - ein Sechzehntel. */
    public static final double AURA_DREHUNG = Math.PI / 8;

    /**
     * Wo der Partikel {@code nummer} von {@code anzahl} der Aura liegt - sein Versatz zur
     * Mitte des Spielers in x und z, gleich verteilt auf einem Kreis und je Takt
     * ({@code runde}) ein Stueck weitergedreht.
     */
    public static double[] auraVersatz(int nummer, int anzahl, long runde) {
        if (anzahl < 1 || nummer < 0 || nummer >= anzahl) {
            throw new IllegalArgumentException("Den Partikel " + nummer + " von " + anzahl
                    + " gibt es nicht.");
        }
        double winkel = 2 * Math.PI * nummer / anzahl + runde * AURA_DREHUNG;
        return new double[] {AURA_HALBMESSER * Math.cos(winkel),
                AURA_HALBMESSER * Math.sin(winkel)};
    }

    /**
     * Seit wann ein Spieler STILL steht [18.12.2026, R55 A55] - je Spieler der Ort, an dem
     * er zuletzt ankam, und wann.
     *
     * <p>Gefragt nur im Takt der Aura und nur fuer ihre Traeger, nie je Bewegung. Eine
     * Kopfdrehung ist kein Schritt; ein Weltwechsel und jeder Weg ueber {@link #TOLERANZ}
     * vom gemerkten Ort beginnen den Stillstand neu. Der erste Blick auf einen Spieler
     * zaehlt nicht als Stillstand - erst der zweite Takt am selben Ort. Nicht threadsicher -
     * nur der Haupttakt ruft.
     */
    public static final class Stillstandmerker {

        /** Wie weit er sich ruehren darf und doch still steht, in Bloecken. */
        public static final double TOLERANZ = 0.1;

        private record Stand(String welt, double x, double y, double z, long seitMs) {
        }

        private final Map<UUID, Stand> letzte = new HashMap<>();

        /**
         * Ob er jetzt lange genug still steht - und wenn er sich bewegt hat, ist dieser Ort
         * der neue Anfang.
         *
         * @param jetztMs      die stetige Uhr in Millisekunden
         * @param stillstandMs wie lange er still stehen muss
         */
        public boolean stehtStill(UUID wer, String welt, double x, double y, double z,
                                  long jetztMs, long stillstandMs) {
            Stand vorher = letzte.get(wer);
            if (vorher == null || !vorher.welt().equals(welt)) {
                letzte.put(wer, new Stand(welt, x, y, z, jetztMs));
                return false;
            }
            double dx = x - vorher.x();
            double dy = y - vorher.y();
            double dz = z - vorher.z();
            if (dx * dx + dy * dy + dz * dz > TOLERANZ * TOLERANZ) {
                letzte.put(wer, new Stand(welt, x, y, z, jetztMs));
                return false;
            }
            return jetztMs - vorher.seitMs() >= stillstandMs;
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
