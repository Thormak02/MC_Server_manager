package de.freimarken.kern;

import java.util.Optional;

/**
 * EIN Lauf auf einer Strecke - vom Start bis ins Ziel. Reine Rechnerei ohne Bukkit: Die
 * Wache gibt jeden Schritt als Zahlen herein, die Uhr als Millisekunden.
 *
 * <p><b>Drei Phasen.</b> {@link Phase#BEREIT}: der Spieler steht im Startbereich, die Zeit
 * laeuft noch nicht. {@link Phase#LAEUFT}: Er hat den Startbereich verlassen - ab diesem
 * Schritt zaehlt die Zeit, beim Lauf wie beim Boot ("ab dem Durchfahren des Startbereichs",
 * Vorgabe vom 05.12.2026). {@link Phase#ZIEL}: nach dem letzten Tor im Ziel. Beim
 * geplanten Bootsrennen gilt DIESELBE Regel: Die Liegeplaetze liegen verschieden weit von
 * der Startlinie, also laeuft die Uhr jedes Bootes erst, wenn es den Start verlaesst, und
 * gewertet wird die Zeit - nicht, wer zuerst ankommt (Vorgabe der Bauseite, 05.12.2026).
 *
 * <p><b>Ein Tor zaehlt nur, wenn alle vorigen durchfahren sind</b>, und gefragt wird die
 * STRECKE zwischen zwei Schritten und nicht nur der Zielblock: Ein Boot, das eine einen
 * Block duenne Bojengasse in einem Takt ueberspringt, hat sie trotzdem durchfahren.
 *
 * <p>Nicht nebenlaeufigkeitsfest - jeder Lauf gehoert einem Spieler und wird nur im
 * Hauptfaden gefragt.
 */
public final class Rennlauf {

    /** Wo ein Lauf steht. */
    public enum Phase {

        /** Im Startbereich, die Zeit laeuft noch nicht. */
        BEREIT,

        /** Unterwegs - die Zeit laeuft. */
        LAEUFT,

        /** Im Ziel - die Zeit steht. */
        ZIEL
    }

    /** Was ein Schritt ausgeloest hat - das Groesste davon. */
    public enum Ereignis {

        /** Nichts Neues. */
        NICHTS,

        /** Der Startbereich ist verlassen, die Zeit laeuft. */
        GESTARTET,

        /** Ein Tor (oder mehrere) ist durchfahren. */
        TOR,

        /** Im Ziel - die Zeit steht. */
        ZIEL
    }

    private final Rennstrecke strecke;
    private Phase phase;
    private long startMs;
    private long zielzeit;
    private int naechstesTor;
    /** Nur beim Schiessstand: welche Scheiben schon getroffen sind. */
    private final boolean[] getroffen;

    private Rennlauf(Rennstrecke strecke, Phase phase, long startMs) {
        if (strecke == null) {
            throw new IllegalArgumentException("Ein Lauf ohne Strecke ist keiner");
        }
        this.strecke = strecke;
        this.phase = phase;
        this.startMs = startMs;
        this.getroffen = new boolean[strecke.tore().size()];
    }

    /**
     * Ein Lauf - bereit im Startbereich, die Zeit laeuft ab dem Verlassen. Fuer das
     * Zeitfahren und, ab dem Startsignal, fuer jedes Boot im geplanten Rennen.
     */
    public static Rennlauf zeitfahren(Rennstrecke strecke) {
        return new Rennlauf(strecke, Phase.BEREIT, 0L);
    }

    /**
     * Ein Durchgang am Schiessstand - die Zeit laeuft ab {@code startMs}, dem Ende des
     * Countdowns; gezaehlt wird nur ueber {@link #treffer(int, long)}.
     */
    public static Rennlauf schiessen(Rennstrecke strecke, long startMs) {
        if (strecke == null || strecke.art() != Rennstrecke.Art.SCHIESSEN) {
            throw new IllegalArgumentException("Ein Durchgang am Schiessstand braucht einen"
                    + " Schiessstand");
        }
        return new Rennlauf(strecke, Phase.LAEUFT, startMs);
    }

    /**
     * Ein Treffer auf die Scheibe mit dieser Nummer. Jede Scheibe zaehlt beim ERSTEN Treffer,
     * in beliebiger Reihenfolge; die letzte ist das Ziel.
     *
     * @return {@link Ereignis#TOR} fuer eine neue Scheibe, {@link Ereignis#ZIEL} fuer die
     *         letzte, sonst {@link Ereignis#NICHTS}
     */
    public Ereignis treffer(int scheibe, long jetztMs) {
        if (strecke.art() != Rennstrecke.Art.SCHIESSEN || phase != Phase.LAEUFT
                || scheibe < 0 || scheibe >= getroffen.length || getroffen[scheibe]) {
            return Ereignis.NICHTS;
        }
        getroffen[scheibe] = true;
        naechstesTor++;
        if (naechstesTor == getroffen.length) {
            phase = Phase.ZIEL;
            zielzeit = Math.max(0L, jetztMs - startMs);
            return Ereignis.ZIEL;
        }
        return Ereignis.TOR;
    }

    public Rennstrecke strecke() {
        return strecke;
    }

    public Phase phase() {
        return phase;
    }

    /** Das naechste Tor, 0-basiert; gleich {@link Rennstrecke#anzahlTore()}, wenn alle durch sind. */
    public int naechstesTor() {
        return naechstesTor;
    }

    /** Wie viele Tore schon durchfahren sind. */
    public int toreGeschafft() {
        return naechstesTor;
    }

    /**
     * Der Abschnitt, in dem der Spieler gerade ist - der des naechsten Tores, nach dem
     * letzten der des letzten. 0 bei einer Bootsstrecke.
     */
    public int abschnitt() {
        if (strecke.tore().isEmpty()) {
            // Ein Lauf ohne Tor (das Labyrinth) hat keinen Abschnitt.
            return 0;
        }
        int index = Math.min(naechstesTor, strecke.tore().size() - 1);
        return strecke.tore().get(index).abschnitt();
    }

    /**
     * Wohin ein Absturz (oder im Ringflug eine Landung) fuehrt - der Punkt des zuletzt
     * erreichten Tores, das einen traegt. Beim Lauf hat jedes Tor einen; beim Ringflug
     * duerfen Ringe ohne sein, dann gilt der eines frueheren. Leer heisst: noch vor dem
     * ersten Punkt, also an den Start.
     */
    public Optional<Rennstrecke.Punkt> zurueck() {
        for (int nummer = naechstesTor - 1; nummer >= 0; nummer--) {
            Optional<Rennstrecke.Punkt> punkt = strecke.tore().get(nummer).zurueck();
            if (punkt.isPresent()) {
                return punkt;
            }
        }
        return Optional.empty();
    }

    /** Die gelaufene Zeit in Millisekunden - 0, solange der Lauf bereit steht. */
    public long zeit(long jetztMs) {
        return switch (phase) {
            case BEREIT -> 0L;
            case LAEUFT -> Math.max(0L, jetztMs - startMs);
            case ZIEL -> zielzeit;
        };
    }

    /**
     * Ein Schritt von {@code von} nach {@code zu} - Fuesse beim Lauf, das Boot beim Boot.
     *
     * @return das Groesste, was dieser Schritt ausgeloest hat
     */
    public Ereignis schritt(double vonX, double vonY, double vonZ, double zuX, double zuY,
                            double zuZ, long jetztMs) {
        if (phase == Phase.ZIEL || strecke.art() == Rennstrecke.Art.SCHIESSEN) {
            // Am Schiessstand zaehlen nur Treffer - das "Ziel" ist dort der Stand selbst.
            return Ereignis.NICHTS;
        }
        Ereignis ergebnis = Ereignis.NICHTS;
        if (phase == Phase.BEREIT) {
            if (strecke.imStart(block(zuX), block(zuY), block(zuZ))) {
                return Ereignis.NICHTS;
            }
            phase = Phase.LAEUFT;
            startMs = jetztMs;
            ergebnis = Ereignis.GESTARTET;
        }
        // Mehrere Tore in einem Schritt sind erlaubt - zwei Gassen direkt hintereinander
        // durchfaehrt man in einem Takt, und keine soll dabei verloren gehen.
        while (naechstesTor < strecke.tore().size()
                && beruehrt(strecke.tore().get(naechstesTor).bereich(), vonX, vonY, vonZ,
                        zuX, zuY, zuZ)) {
            naechstesTor++;
            ergebnis = Ereignis.TOR;
        }
        if (naechstesTor == strecke.tore().size()
                && beruehrt(strecke.ziel(), vonX, vonY, vonZ, zuX, zuY, zuZ)) {
            phase = Phase.ZIEL;
            zielzeit = Math.max(0L, jetztMs - startMs);
            return Ereignis.ZIEL;
        }
        return ergebnis;
    }

    /**
     * Ob die Strecke von {@code a} nach {@code b} den Quader beruehrt - die Bloecke als
     * Wuerfel von {@code von} bis {@code bis + 1}.
     *
     * <p>Das Plattenverfahren: Je Achse das Stueck der Strecke, das zwischen den beiden
     * Waenden liegt, und am Ende muessen sich die drei Stuecke ueberlappen. Ein Schritt ohne
     * Weg (stehen) fragt nur den Punkt.
     */
    static boolean beruehrt(Quader bereich, double ax, double ay, double az, double bx,
                            double by, double bz) {
        double[] anfang = {ax, ay, az};
        double[] weg = {bx - ax, by - ay, bz - az};
        double[] unten = {bereich.vonX(), bereich.vonY(), bereich.vonZ()};
        double[] oben = {bereich.bisX() + 1.0, bereich.bisY() + 1.0, bereich.bisZ() + 1.0};
        double rein = 0.0;
        double raus = 1.0;
        for (int achse = 0; achse < 3; achse++) {
            if (weg[achse] == 0.0) {
                if (anfang[achse] < unten[achse] || anfang[achse] >= oben[achse]) {
                    return false;
                }
                continue;
            }
            double t1 = (unten[achse] - anfang[achse]) / weg[achse];
            double t2 = (oben[achse] - anfang[achse]) / weg[achse];
            rein = Math.max(rein, Math.min(t1, t2));
            raus = Math.min(raus, Math.max(t1, t2));
            if (rein > raus) {
                return false;
            }
        }
        return true;
    }

    private static int block(double wert) {
        return (int) Math.floor(wert);
    }
}
