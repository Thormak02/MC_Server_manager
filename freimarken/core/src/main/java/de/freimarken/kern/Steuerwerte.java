package de.freimarken.kern;

/**
 * Die Saetze der Grundsteuer [06.12.2026, Entscheidung des Nutzers B1] - je Woche, in Mark.
 *
 * <p>Die erste Parzelle ist steuerfrei. {@code 0} heisst bei jedem Satz: diese Art kostet
 * nichts. Sind alle Saetze 0, laeuft keine Steuer.
 *
 * @param feld           je weitere Parzelle (jedes Feld ab dem zweiten)
 * @param insel          je Meerinsel (Werder)
 * @param wolke          je Wolkeninsel
 * @param stadtzelle     je belegte Zelle einer Freistadt, aus der Stadtkasse
 * @param nachholwochen  so viele verpasste Wochen holt der Lauf hoechstens nach (1 bis 52)
 */
public record Steuerwerte(long feld, long insel, long wolke, long stadtzelle,
                          int nachholwochen) {

    public static final String PFAD_FELD = "grundsteuer.feld";

    public static final String PFAD_INSEL = "grundsteuer.insel";

    public static final String PFAD_WOLKE = "grundsteuer.wolke";

    public static final String PFAD_STADTZELLE = "grundsteuer.stadtzelle";

    public static final String PFAD_NACHHOLWOCHEN = "grundsteuer.nachholwochen";

    /** Der hoechste Satz - wie bei den anderen Wochenpreisen weit unter dem Ueberlauf. */
    public static final long HOECHSTER_SATZ = 1_000_000_000L;

    /** Was ab Werk gilt. */
    public static final Steuerwerte VORGABE = new Steuerwerte(1_000L, 1_500L, 0L, 50L, 4);

    public Steuerwerte {
        if (feld < 0L || insel < 0L || wolke < 0L || stadtzelle < 0L) {
            throw new IllegalArgumentException("Ein Steuersatz ist nie negativ");
        }
        if (nachholwochen < 1 || nachholwochen > 52) {
            throw new IllegalArgumentException("nachholwochen liegt zwischen 1 und 52: "
                    + nachholwochen);
        }
    }

    /** Ob ueberhaupt etwas erhoben wird. */
    public boolean an() {
        return feld > 0L || insel > 0L || wolke > 0L || stadtzelle > 0L;
    }

    /** Der Wochensatz eines Spielers aus seinem Besitz. */
    public long spielersatz(int felder, int inseln, int wolken) {
        return Math.max(0, felder - 1) * feld + (long) inseln * insel
                + (long) wolken * wolke;
    }

    /** Der Wochensatz einer Stadt. */
    public long stadtsatz(int belegteZellen) {
        return (long) Math.max(0, belegteZellen) * stadtzelle;
    }
}
