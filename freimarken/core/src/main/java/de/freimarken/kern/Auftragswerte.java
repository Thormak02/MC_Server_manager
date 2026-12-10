package de.freimarken.kern;

/**
 * Die Zahlen des Auftragsbretts [09.12.2026, A8, E8]. Gelesen aus der config
 * {@code auftraege:} (paper Auftragsliste, A10); die {@link #VORGABE} ist der Rueckfall.
 *
 * @param gebuehrProzent         Gebuehr des Bundes auf die Belohnung; nie unter der
 *                               Handelsgebuehr - siehe {@link #gebuehr}
 * @param gebuehrMindestens      die Gebuehr betraegt mindestens so viel
 * @param belohnungMindestens    kleinere Belohnungen weist das Brett ab
 * @param laufzeitTage           so lange ist ein Auftrag offen
 * @param hoechstensOffenJeSpieler 0 = kein Deckel
 * @param abnahmeTage            so lange nach "fertig" darf der Geber einen Dienst pruefen;
 *                               danach zahlt der Takt aus [A12, wirtschaft.md E8: 3 Tage]
 * @param hoechstensAngenommenJeSpieler so viele angenommene (noch nicht fertig gemeldete)
 *                               Dienste darf ein Nehmer halten; 0 = keine Grenze [A26]
 * @param fertigFristTage        so viele Tage nach der Annahme muss ein Dienst fertig
 *                               gemeldet sein (hoechstens bis zum Ende der Laufzeit);
 *                               0 = aus, es gilt nur die Laufzeit [A26]
 */
public record Auftragswerte(boolean an, int gebuehrProzent, long gebuehrMindestens,
                            long belohnungMindestens, int laufzeitTage,
                            int hoechstensOffenJeSpieler, int abnahmeTage,
                            int hoechstensAngenommenJeSpieler, int fertigFristTage) {

    public static final Auftragswerte VORGABE = new Auftragswerte(true, 5, 100L, 100L, 14, 0,
            3, 3, 7);

    /** Kleinste und groesste Abnahmefrist in Tagen [A12]. */
    public static final int ABNAHME_MINDESTENS = 1;
    public static final int ABNAHME_HOECHSTENS = 60;

    public Auftragswerte {
        if (gebuehrProzent < 0 || gebuehrProzent > 100 || gebuehrMindestens < 0L
                || belohnungMindestens < 1L || laufzeitTage < 1
                || hoechstensOffenJeSpieler < 0 || abnahmeTage < ABNAHME_MINDESTENS
                || abnahmeTage > ABNAHME_HOECHSTENS || hoechstensAngenommenJeSpieler < 0
                || fertigFristTage < 0) {
            throw new IllegalArgumentException("Unbrauchbare Auftragswerte: " + gebuehrProzent
                    + "%, mindestens " + gebuehrMindestens + ", Belohnung ab "
                    + belohnungMindestens + ", " + laufzeitTage + " Tage, Deckel "
                    + hoechstensOffenJeSpieler + ", Abnahme " + abnahmeTage + " Tage,"
                    + " angenommen hoechstens " + hoechstensAngenommenJeSpieler
                    + ", Fertig-Frist " + fertigFristTage + " Tage");
        }
    }

    /** Ohne Fertig-Frist (0) - die Gestalt der ersten Haelfte von A26. */
    public Auftragswerte(boolean an, int gebuehrProzent, long gebuehrMindestens,
                         long belohnungMindestens, int laufzeitTage,
                         int hoechstensOffenJeSpieler, int abnahmeTage,
                         int hoechstensAngenommenJeSpieler) {
        this(an, gebuehrProzent, gebuehrMindestens, belohnungMindestens, laufzeitTage,
                hoechstensOffenJeSpieler, abnahmeTage, hoechstensAngenommenJeSpieler, 0);
    }

    /** Ohne Grenze fuer angenommene Dienste (0) - die Gestalt vor A26. */
    public Auftragswerte(boolean an, int gebuehrProzent, long gebuehrMindestens,
                         long belohnungMindestens, int laufzeitTage,
                         int hoechstensOffenJeSpieler, int abnahmeTage) {
        this(an, gebuehrProzent, gebuehrMindestens, belohnungMindestens, laufzeitTage,
                hoechstensOffenJeSpieler, abnahmeTage, 0);
    }

    /** Mit der Abnahmefrist der Vorgabe (3 Tage) - die Gestalt vor A12. */
    public Auftragswerte(boolean an, int gebuehrProzent, long gebuehrMindestens,
                         long belohnungMindestens, int laufzeitTage,
                         int hoechstensOffenJeSpieler) {
        this(an, gebuehrProzent, gebuehrMindestens, belohnungMindestens, laufzeitTage,
                hoechstensOffenJeSpieler, 3);
    }

    /**
     * Die Gebuehr auf diese Belohnung (wirtschaft.md 8.12.): der hoehere Satz aus eigenem
     * Prozent und Handelsgebuehr, AUFGERUNDET, bei einem Satz ueber 0 mindestens 1 - und nie
     * unter {@link #gebuehrMindestens}.
     *
     * @param handelsProzent {@code spielerhandel.marktgebuehr-prozent}
     */
    public long gebuehr(long belohnung, int handelsProzent) {
        int prozent = Math.max(gebuehrProzent, Math.max(0, handelsProzent));
        long roh = 0L;
        if (prozent > 0) {
            long mal = Math.multiplyExact(belohnung, (long) prozent);
            roh = Math.max(1L, mal / 100L + (mal % 100L == 0L ? 0L : 1L));
        }
        return Math.max(roh, gebuehrMindestens);
    }
}
