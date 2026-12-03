package de.freimarken.kern;

import java.time.Duration;
import java.util.List;

/**
 * Was am Kalender einstellbar ist - der Abschnitt {@code kalender:} der {@code config.yml}.
 *
 * @param ansageMinuten   so lange vor dem Beginn steht eine Ansage im Chat; 0 = zum Beginn,
 *                        leere Liste = keine
 * @param dauerMinuten    wie lange ein neuer Termin dauert
 * @param hoechstensOffen so viele von Hand angelegte Termine stehen gleichzeitig im Kalender,
 *                        abgesagte eingeschlossen
 * @param zeilen          so viele zeigt {@code /termine}
 * @param preisgeldJeTag  so viele Mark gehen am Tag als Preise hinaus, ueber ALLE Termine;
 *                        0 = keine Preise
 */
public record Terminwerte(List<Integer> ansageMinuten, int dauerMinuten, int hoechstensOffen,
                          int zeilen, long preisgeldJeTag) {

    public static final String PFAD_ANSAGE = "kalender.ansage-minuten";
    public static final String PFAD_DAUER = "kalender.dauer-minuten";
    public static final String PFAD_HOECHSTENS_OFFEN = "kalender.hoechstens-offen";
    public static final String PFAD_ZEILEN = "kalender.zeilen";
    public static final String PFAD_PREISGELD = "kalender.preisgeld-je-tag";

    public static final int LAENGSTER_VORLAUF = 1440;
    public static final Duration LAENGSTE_DAUER = Duration.ofDays(14);
    public static final int HOECHSTE_OFFENE = 500;
    public static final int HOECHSTE_ZEILEN = 50;
    public static final long HOECHSTES_PREISGELD = Freistadtwerte.HOECHSTER_BETRAG;

    /** Preise sind ab Werk aus: Neues Geld soll der Betreiber bewusst einschalten. */
    public static final Terminwerte VORGABE =
            new Terminwerte(List.of(60, 10, 0), 60, 50, 10, 0L);

    public Terminwerte {
        if (ansageMinuten == null) {
            throw new IllegalArgumentException(PFAD_ANSAGE + " darf leer sein, nicht fehlen");
        }
        ansageMinuten = List.copyOf(ansageMinuten);
        for (int minuten : ansageMinuten) {
            pruefe(PFAD_ANSAGE, minuten, 0L, LAENGSTER_VORLAUF);
        }
        pruefe(PFAD_DAUER, dauerMinuten, 1L, LAENGSTE_DAUER.toMinutes());
        pruefe(PFAD_HOECHSTENS_OFFEN, hoechstensOffen, 1L, HOECHSTE_OFFENE);
        pruefe(PFAD_ZEILEN, zeilen, 1L, HOECHSTE_ZEILEN);
        pruefe(PFAD_PREISGELD, preisgeldJeTag, 0L, HOECHSTES_PREISGELD);
    }

    private static void pruefe(String pfad, long wert, long von, long bis) {
        if (wert < von || wert > bis) {
            throw new IllegalArgumentException(pfad + " ist " + wert + " und liegt nicht"
                    + " zwischen " + von + " und " + bis);
        }
    }
}
