package de.freimarken.kern;

/**
 * Die Werte der Heirat [11.12.2026, B39] - aus {@code heirat:} in der config.yml.
 *
 * @param an                 false: kein neuer Antrag und keine Trauung; Ehen bleiben,
 *                           Scheidung und gemeinsamer Heimatpunkt gehen weiter
 * @param antragMinuten      so lange gilt ein Antrag, 1 bis 60
 * @param verlobungMinuten   so lange gilt die angenommene Verlobung bis zur Trauung, 1 bis
 *                           1440
 * @param trauungGebuehr     die Gebuehr der Trauung in Mark (eine Senke), 0 heisst frei
 * @param zahler             wer sie zahlt
 * @param anwesendBloecke    so nah muss der Partner bei der Trauung stehen (gleiche Welt), 0
 *                           heisst egal, wo er ist (nur online)
 * @param scheidungGebuehr   die Gebuehr der Scheidung in Mark, faellig erst beim VOLLZUG nach
 *                           der Bedenkzeit; zahlt, wer sie vollzieht
 * @param bedenkzeitStunden  so viele Stunden nach dem Einreichen darf die Scheidung erst
 *                           vollzogen werden, 0 heisst sofort
 * @param partnerBeitritt    ob der Partner hoert, wenn der andere den Server betritt
 * @param ansage             ob nach einer Trauung alle Anwesenden davon hoeren [41f, Nutzer
 *                           12.12.2026; ab Werk an]
 * @param pfarrerBloecke     so nah am Pfarrer (Figur mit menue: trauung) muss stehen, wer die
 *                           Trauung bestaetigt [41f, Nutzer 12.12.2026], 0 bis 64; 0 heisst
 *                           ueberall
 */
public record Ehewerte(boolean an, int antragMinuten, int verlobungMinuten, long trauungGebuehr,
                       Zahler zahler, int anwesendBloecke, long scheidungGebuehr,
                       int bedenkzeitStunden, boolean partnerBeitritt, boolean ansage,
                       int pfarrerBloecke) {

    /** Wer die Trauungsgebuehr zahlt. */
    public enum Zahler {
        /** Beide je die Haelfte; eine ungerade Mark traegt, wer den Antrag gemacht hat. */
        TEILEN("teilen"),
        /** Wer den Antrag gemacht hat, alles. */
        ANTRAGSTELLER("antragsteller"),
        /** Wer den Antrag angenommen hat, alles. */
        ANNEHMENDER("annehmender");

        private final String wort;

        Zahler(String wort) {
            this.wort = wort;
        }

        /** Wie der Zahler in der config.yml steht. */
        public String wort() {
            return wort;
        }

        /** Der Zahler zu diesem Wort, oder {@code null}. */
        public static Zahler von(String wort) {
            for (Zahler z : values()) {
                if (z.wort.equals(wort)) {
                    return z;
                }
            }
            return null;
        }
    }

    public static final int HOECHSTE_ANTRAGSMINUTEN = 60;
    public static final int HOECHSTE_VERLOBUNGSMINUTEN = 1_440;
    public static final int HOECHSTE_BEDENKZEIT = 720;
    public static final int HOECHSTER_ABSTAND = 256;
    public static final long HOECHSTE_GEBUEHR = 100_000_000L;
    /** Die hoechste Reichweite des Pfarrers in Bloecken. */
    public static final int HOECHSTE_PFARRER_BLOECKE = 64;
    /** Die Vorgabe der Reichweite des Pfarrers in Bloecken. */
    public static final int VORGABE_PFARRER_BLOECKE = 8;

    public static final Ehewerte VORGABE = new Ehewerte(true, 5, 60, 5_000L, Zahler.TEILEN, 16,
            10_000L, 24, true, true, VORGABE_PFARRER_BLOECKE);

    public Ehewerte {
        if (antragMinuten < 1 || antragMinuten > HOECHSTE_ANTRAGSMINUTEN
                || verlobungMinuten < 1 || verlobungMinuten > HOECHSTE_VERLOBUNGSMINUTEN
                || bedenkzeitStunden < 0 || bedenkzeitStunden > HOECHSTE_BEDENKZEIT
                || anwesendBloecke < 0 || anwesendBloecke > HOECHSTER_ABSTAND
                || pfarrerBloecke < 0 || pfarrerBloecke > HOECHSTE_PFARRER_BLOECKE) {
            throw new IllegalArgumentException("Zeiten oder Abstand ausserhalb des Bereichs");
        }
        if (trauungGebuehr < 0L || trauungGebuehr > HOECHSTE_GEBUEHR || scheidungGebuehr < 0L
                || scheidungGebuehr > HOECHSTE_GEBUEHR) {
            throw new IllegalArgumentException("Eine Gebuehr von 0 bis " + HOECHSTE_GEBUEHR);
        }
        if (zahler == null) {
            throw new IllegalArgumentException("Wer zahlt, ist Pflicht");
        }
    }

    /**
     * Die Werte vor 41f - Ansage an, Pfarrer-Reichweite nach der Vorgabe. Fuer Proben, die
     * nur die alten neun Werte setzen.
     */
    public Ehewerte(boolean an, int antragMinuten, int verlobungMinuten, long trauungGebuehr,
                    Zahler zahler, int anwesendBloecke, long scheidungGebuehr,
                    int bedenkzeitStunden, boolean partnerBeitritt) {
        this(an, antragMinuten, verlobungMinuten, trauungGebuehr, zahler, anwesendBloecke,
                scheidungGebuehr, bedenkzeitStunden, partnerBeitritt, true,
                VORGABE_PFARRER_BLOECKE);
    }

    /**
     * Was jeder der beiden an der Trauung zahlt - die EINE Stelle fuer die Teilung.
     *
     * @return {@code [antragsteller, annehmender]}
     */
    public long[] anteile() {
        return switch (zahler) {
            case TEILEN -> new long[] {trauungGebuehr - trauungGebuehr / 2L,
                    trauungGebuehr / 2L};
            case ANTRAGSTELLER -> new long[] {trauungGebuehr, 0L};
            case ANNEHMENDER -> new long[] {0L, trauungGebuehr};
        };
    }
}
