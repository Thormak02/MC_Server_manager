package de.freimarken.kern;

import java.util.List;

/**
 * Die Preise des Schmieds in Altfurt [07.12.2026, C2] - Reparatur und das Zuruecksetzen des
 * "Zu teuer"-Zaehlers. Ohne Bukkit: nur Zahlen und Namen.
 *
 * <p>Der Preis einer Reparatur ist {@code aufrunden(Schaden x jePunkt x Prozent / 100)},
 * mindestens {@code mindestpreis}. Das Prozent kommt aus der ERSTEN passenden Zeile der
 * Aufschlaege, sonst 100. Eine volle Diamantspitzhacke (1.561 Punkte) kostet ab Werk 3.122,
 * eine volle Netheritspitzhacke (2.031 Punkte, 150 %) 6.093.
 *
 * @param an           ob der Schmied arbeitet
 * @param radius       so nah an der Theke gelten die Befehle, in Bloecken
 * @param jePunkt      Mark je fehlendem Haltbarkeitspunkt
 * @param mindestpreis die billigste Reparatur
 * @param aufschlaege  Prozent je Gegenstandsmuster; die erste passende Zeile gilt
 * @param zaehlerPreis was das Zuruecksetzen des Zaehlers kostet
 */
public record Schmiedewerte(boolean an, int radius, long jePunkt, long mindestpreis,
                            List<Aufschlag> aufschlaege, long zaehlerPreis) {

    /** Der hoechste Preis je Punkt - darueber liefe die Rechnung ueber. */
    public static final long HOECHSTER_JE_PUNKT = 1_000_000L;
    /** Der hoechste Mindestpreis und Zaehlerpreis. */
    public static final long HOECHSTER_BETRAG = 1_000_000_000L;
    /** Der hoechste Aufschlag in Prozent. */
    public static final int HOECHSTES_PROZENT = 1_000;

    /** Die Werte ab Werk. */
    public static final Schmiedewerte VORGABE = new Schmiedewerte(true, 6, 2L, 10L,
            List.of(new Aufschlag("netherite_*", 150)), 5_000L);

    public Schmiedewerte {
        aufschlaege = List.copyOf(aufschlaege);
    }

    /**
     * Ein Aufschlag: {@code muster} ist ein Gegenstandsname wie {@code elytra} oder ein
     * Anfang mit Stern am Ende wie {@code netherite_*}; ein Stern allein trifft alles.
     */
    public record Aufschlag(String muster, int prozent) {

        /** Ob dieser Gegenstand getroffen ist. */
        public boolean trifft(String art) {
            if (art == null) {
                return false;
            }
            if (muster.endsWith("*")) {
                return art.startsWith(muster.substring(0, muster.length() - 1));
            }
            return art.equals(muster);
        }
    }

    /** Das Prozent fuer diesen Gegenstand - die erste passende Zeile, sonst 100. */
    public int prozent(String art) {
        for (Aufschlag a : aufschlaege) {
            if (a.trifft(art)) {
                return a.prozent();
            }
        }
        return 100;
    }

    /**
     * Was die Reparatur kostet. Ohne Schaden 0 - eine Reparatur ohne Schaden gibt es nicht,
     * die Absage steht im {@link Schmiedebuch}.
     */
    public long reparaturpreis(String art, int schaden) {
        if (schaden <= 0) {
            return 0L;
        }
        long roh = (long) schaden * jePunkt * prozent(art);
        long preis = (roh + 99L) / 100L;
        return Math.max(preis, mindestpreis);
    }
}
