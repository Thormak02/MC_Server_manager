package de.freimarken.kern;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * Der Hof-Stall [13.12.2026, O44n, Nutzerentscheid "Haus-Ausbau bauen" 12.12.]: Wer einen
 * Hof mit Stallplatz ({@code hausmiete.haeuser.<hof>.stall}) mietet, ruft sein Pferd dort
 * ohne Abklingzeit - es steht ja im eigenen Stall. Preis, Buchung und alle Riegel des Rufs
 * bleiben, wie sie sind; der Stall kostet nichts und bucht nichts.
 *
 * <p>Ohne Zustand: Die Regel fragt je Ruf den Vertrag. Endet die Miete (Kuendigung zum Ende,
 * Raeumung) oder ist das Haus gesperrt (offene Miete), gilt der Stall sofort nicht mehr, und
 * das Pferd kommt wieder aus dem Gestuet - es gibt nichts zurueckzusetzen.
 */
public final class Hofstall {

    private Hofstall() {
    }

    /**
     * DIE Hof-Stall-Frage: der Hof, an dessen Stall der Spieler steht - nur als MIETER (kein
     * Gast), nur ohne Sperre, nur innerhalb von {@code abstand} Bloecken um den Stallplatz
     * (Kugel). Die Welt prueft der Aufrufer: Alle Haeuser stehen in {@code hausmiete.welt}.
     *
     * @param vertrag der Vertrag je Hausschluessel, {@code null} wenn keiner
     * @param abstand {@code stall.hof-abstand}; 0 oder weniger = Hof-Stall aus
     * @return der Hof, oder leer
     */
    public static Optional<Haus> amStall(UUID spieler, Collection<Haus> haeuser,
                                         Function<String, Hausvertrag> vertrag,
                                         int x, int y, int z, int abstand) {
        if (spieler == null || haeuser == null || vertrag == null || abstand <= 0) {
            return Optional.empty();
        }
        long grenze = (long) abstand * abstand;
        for (Haus haus : haeuser) {
            Haus.Punkt stall = haus.stall();
            if (stall == null) {
                continue;
            }
            long dx = (long) x - stall.x();
            long dy = (long) y - stall.y();
            long dz = (long) z - stall.z();
            if (dx * dx + dy * dy + dz * dz > grenze) {
                continue;
            }
            Hausvertrag v = vertrag.apply(haus.schluessel());
            if (v != null && spieler.equals(v.mieter()) && !v.gesperrt()) {
                return Optional.of(haus);
            }
        }
        return Optional.empty();
    }
}
