package de.freimarken.kern;

import java.util.Optional;

/**
 * Die Regeln der Schnitzeljagd [06.12.2026] - alles aus {@code jagd:} der {@code config.yml}.
 * Hier steht nur, was ohne Datei gilt - gleich der ausgelieferten Datei.
 *
 * @param an               ob gejagt wird
 * @param stationenJeWoche so viele Stationen zieht jede Woche (1 bis {@link #HOECHSTENS})
 * @param umlandMindestens so viele davon aus dem Umland, wenn der Vorrat reicht
 * @param tippNachMinuten  so lange nach Start oder letztem Stempel gibt es den Tipp
 * @param zeitlimitMinuten 0 = ohne Limit (der Lauf gilt die ganze Woche)
 * @param geschafft        wer alle Stationen stempelt - einmal je Woche
 * @param wochenbester     der Schnellste der Woche - beim Wochenwechsel
 * @param tafelBreite      die Zeilenbreite der Aushang-Tafel in Pixeln
 */
public record Jagdwerte(boolean an, int stationenJeWoche, int umlandMindestens,
                        int tippNachMinuten, int zeitlimitMinuten, Fundwerte.Belohnung geschafft,
                        Fundwerte.Belohnung wochenbester, int tafelBreite) {

    /** So viele Stationen darf eine Woche hoechstens haben - die Ziehungsspalte traegt sie. */
    public static final int HOECHSTENS = 10;

    /** Laengstes Zeitlimit: eine Woche. */
    public static final int HOECHSTES_LIMIT = 7 * 24 * 60;

    /** Laengste Wartezeit auf den Tipp. */
    public static final int HOECHSTE_TIPPWARTE = 240;

    /** Was ohne Datei gilt - gleich der ausgelieferten {@code config.yml}. */
    public static final Jagdwerte VORGABE = new Jagdwerte(true, 5, 3, 5, 0,
            new Fundwerte.Belohnung(1_000L),
            new Fundwerte.Belohnung(1_500L, Optional.of("titel-faehrtenleser")), 220);

    public Jagdwerte {
        if (stationenJeWoche < 1 || stationenJeWoche > HOECHSTENS) {
            throw new IllegalArgumentException("stationen-je-woche ist " + stationenJeWoche
                    + " - erlaubt sind 1 bis " + HOECHSTENS + ".");
        }
        if (umlandMindestens < 0 || umlandMindestens > stationenJeWoche) {
            throw new IllegalArgumentException("umland-mindestens ist " + umlandMindestens
                    + " - erlaubt sind 0 bis stationen-je-woche.");
        }
        if (tippNachMinuten < 0 || tippNachMinuten > HOECHSTE_TIPPWARTE) {
            throw new IllegalArgumentException("tipp-nach-minuten ist " + tippNachMinuten
                    + " - erlaubt sind 0 bis " + HOECHSTE_TIPPWARTE + ".");
        }
        if (zeitlimitMinuten < 0 || zeitlimitMinuten > HOECHSTES_LIMIT) {
            throw new IllegalArgumentException("zeitlimit-minuten ist " + zeitlimitMinuten
                    + " - erlaubt sind 0 bis " + HOECHSTES_LIMIT + ".");
        }
        if (geschafft == null || wochenbester == null) {
            throw new IllegalArgumentException("Jagdwerte ohne Belohnung");
        }
        if (tafelBreite < 60 || tafelBreite > 600) {
            throw new IllegalArgumentException("tafel.breite ist " + tafelBreite
                    + " - erlaubt sind 60 bis 600.");
        }
    }

    /** Dieselben Werte mit anderen Belohnungen - fuer die Pruefung der Kosmetik. */
    public Jagdwerte mitBelohnungen(Fundwerte.Belohnung neuGeschafft,
                                    Fundwerte.Belohnung neuBester) {
        return new Jagdwerte(an, stationenJeWoche, umlandMindestens, tippNachMinuten,
                zeitlimitMinuten, neuGeschafft, neuBester, tafelBreite);
    }
}
