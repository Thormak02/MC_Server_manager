package de.freimarken.kern;

/**
 * Die Zahlen der Buendnisse [A39] - aus {@code buendnisse:} in der config.yml.
 *
 * @param gruendung     was das Gruenden kostet - eine Senke, vom Konto des Gruenders
 * @param umbenennen    was ein neuer Name kostet - eine Senke
 * @param nameMin       kuerzester Name in Zeichen
 * @param nameMax       laengster Name in Zeichen
 * @param hoechstens    wie viele Staedte ein Buendnis hoechstens hat
 * @param einladungTage wie lange eine Einladung gilt, in Tagen [J42]
 */
public record Buendniswerte(boolean an, long gruendung, long umbenennen, int nameMin,
                            int nameMax, int hoechstens, int einladungTage) {

    /** Ab Werk. */
    public static final Buendniswerte VORGABE =
            new Buendniswerte(true, 50_000L, 10_000L, 3, 24, 5, 7);

    public Buendniswerte {
        if (gruendung < 0L || umbenennen < 0L || nameMin < 1 || nameMax < nameMin
                || hoechstens < 2 || einladungTage < 1) {
            throw new IllegalArgumentException("Ungueltige Buendniswerte");
        }
    }
}
