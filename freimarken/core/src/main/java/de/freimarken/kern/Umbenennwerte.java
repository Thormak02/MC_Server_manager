package de.freimarken.kern;

/**
 * Was ein neuer Name kostet [08.12.2026, J7 / D4] - Teil der Wirtschaftswerte, also auch
 * beim Neuladen.
 *
 * <p>Gebucht wird vom KONTO des Besitzers (Grund {@link Buchungsgrund#UMBENENNUNG}), auch
 * bei einer Freistadt: Die Stadtkasse gehoert den Buergern, der Name ist die Sache des
 * Besitzers. Der ERSTE Name einer Meerinsel und eines Ladens ist frei, denn beide
 * entstehen ohne Namen. Eine Freistadt bekommt ihren Namen beim Gruenden, also kostet bei
 * ihr jede Aenderung.
 *
 * @param insel             was eine Aenderung des Inselnamens kostet (Mark)
 * @param laden             was eine Aenderung des Ladennamens kostet (Mark)
 * @param freistadt         was eine Aenderung des Stadtnamens kostet (Mark)
 * @param hoechstensZeichen die laengste erlaubte Namenslaenge, hoechstens
 *                          {@link Stadtname#HOECHSTENS_ZEICHEN} - so breit ist die Spalte
 */
public record Umbenennwerte(long insel, long laden, long freistadt, int hoechstensZeichen) {

    public static final String PFAD_INSEL = "umbenennen.insel";
    public static final String PFAD_LADEN = "umbenennen.laden";
    public static final String PFAD_FREISTADT = "umbenennen.freistadt";
    public static final String PFAD_HOECHSTENS_ZEICHEN = "umbenennen.hoechstens-zeichen";

    /** Hoechster Preis einer Namensaenderung. */
    public static final long HOECHSTER_BETRAG = 100_000_000L;

    /** Die Vorgabe - so steht es in der ausgelieferten config.yml. */
    public static final Umbenennwerte VORGABE = new Umbenennwerte(10_000L, 5_000L, 25_000L,
            Stadtname.HOECHSTENS_ZEICHEN);

    public Umbenennwerte {
        if (insel < 0L || laden < 0L || freistadt < 0L) {
            throw new IllegalArgumentException("Ein Name kostet nichts Negatives: " + insel
                    + "/" + laden + "/" + freistadt);
        }
        if (hoechstensZeichen < Stadtname.MINDESTENS_ZEICHEN
                || hoechstensZeichen > Stadtname.HOECHSTENS_ZEICHEN) {
            throw new IllegalArgumentException("Namenslaenge " + hoechstensZeichen
                    + " liegt nicht zwischen " + Stadtname.MINDESTENS_ZEICHEN + " und "
                    + Stadtname.HOECHSTENS_ZEICHEN);
        }
    }
}
