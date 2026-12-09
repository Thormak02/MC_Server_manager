package de.freimarken.kern;

import java.util.List;

/**
 * Was am direkten Handel einstellbar ist ({@code /handel}, Plan 7.3) - der Abschnitt
 * {@code spielerhandel:} der {@code config.yml}. Die Kistenshops haben {@link Shopwerte}.
 *
 * @param an             ob gehandelt werden kann
 * @param gebuehrProzent die Marktgebuehr; sie zahlt, wer die Mark bekommt
 * @param reichweite     wie nah die zwei beieinander stehen muessen, in Bloecken;
 *                       {@link #UEBERALL} heisst: auch von einer Welt in die andere
 * @param sperreSekunden wie lange "Bestaetigen" nach jeder Aenderung gesperrt ist
 * @param anfrageSekunden wie lange eine Anfrage gilt, auch die von {@code /tpa}
 * @param markTasten     die Betragstasten im Fenster, in dieser Reihenfolge; ohne sie
 *                       wechselt nur Ware den Besitzer
 */
public record Handelswerte(boolean an, int gebuehrProzent, long reichweite,
                           long sperreSekunden, long anfrageSekunden,
                           List<Long> markTasten) {

    public static final String PFAD_AN = "spielerhandel.an";
    public static final String PFAD_GEBUEHR = "spielerhandel.marktgebuehr-prozent";
    public static final String PFAD_REICHWEITE = "spielerhandel.reichweite-bloecke";
    public static final String PFAD_SPERRE = "spielerhandel.sperre-nach-aenderung-sekunden";
    public static final String PFAD_ANFRAGE = "spielerhandel.anfrage-gueltig-sekunden";
    public static final String PFAD_MARKTASTEN = "spielerhandel.mark-tasten";

    public static final long UEBERALL = 0L;
    public static final long KUERZESTE_SPERRE = 1L;
    public static final long LAENGSTE_SPERRE = 30L;
    public static final long KUERZESTE_ANFRAGE = 10L;
    public static final long LAENGSTE_ANFRAGE = 600L;

    /** So viele Faecher hat das Fenster dafuer. */
    public static final int HOECHSTENS_TASTEN = 8;

    public static final Handelswerte VORGABE = new Handelswerte(true, 5, UEBERALL, 3L, 60L,
            List.of(1L, 10L, 100L, 1_000L, 10_000L, 100_000L));

    public Handelswerte {
        markTasten = List.copyOf(markTasten);
        if (!Shopregel.brauchbareGebuehr(gebuehrProzent) || !brauchbareReichweite(reichweite)
                || !brauchbareSperre(sperreSekunden) || !brauchbareAnfrage(anfrageSekunden)
                || markTasten.size() > HOECHSTENS_TASTEN
                || !markTasten.stream().allMatch(Handelswerte::brauchbareTaste)) {
            throw new IllegalArgumentException("Unbrauchbare Handelswerte: Gebuehr "
                    + gebuehrProzent + ", Reichweite " + reichweite + ", Sperre "
                    + sperreSekunden + ", Anfrage " + anfrageSekunden + ", Tasten " + markTasten);
        }
    }

    public static boolean brauchbareReichweite(long bloecke) {
        return bloecke >= UEBERALL;
    }

    public static boolean brauchbareSperre(long sekunden) {
        return sekunden >= KUERZESTE_SPERRE && sekunden <= LAENGSTE_SPERRE;
    }

    public static boolean brauchbareAnfrage(long sekunden) {
        return sekunden >= KUERZESTE_ANFRAGE && sekunden <= LAENGSTE_ANFRAGE;
    }

    public static boolean brauchbareTaste(long betrag) {
        return betrag > 0L;
    }
}
