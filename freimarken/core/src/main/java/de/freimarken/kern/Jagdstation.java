package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Eine Station der Schnitzeljagd in Altfurt [06.12.2026] - ein Block, den man ANKLICKT, dazu
 * das Raetsel, das auf ihn fuehrt, und der deutlichere Tipp.
 *
 * <p>Der Schluessel ist der Name in der Datei und steht in der Ziehung der Woche; er bleibt
 * fuer immer gleich. Der lesbare {@code ort} erscheint nur in Team-Listen und NACH dem
 * Stempel - vorher verraet die Jagd keine Station.
 *
 * @param schluessel der Name, klein, aus {@link #MUSTER}
 * @param ort        der lesbare Ortsname
 * @param bereich    Stadt oder Umland - die Ziehung nimmt mindestens so viele aus dem Umland,
 *                   wie {@link Jagdwerte#umlandMindestens()} sagt
 * @param x          der Block
 * @param y          der Block
 * @param z          der Block
 * @param raetsel    1 bis {@link #HOECHSTE_ZEILEN} Zeilen
 * @param tipp       der deutlichere Hinweis fuer {@code /jagd tipp}
 */
public record Jagdstation(String schluessel, String ort, Fundstelle.Bereich bereich, int x,
                          int y, int z, List<String> raetsel, String tipp) {

    /** So lang darf ein Schluessel hoechstens sein - so breit ist die Spalte. */
    public static final int HOECHSTE_SCHLUESSELLAENGE = 32;

    /** Erlaubte Zeichen eines Schluessels. */
    public static final String MUSTER = "[a-z0-9][a-z0-9_-]*";

    /** So viele Zeilen darf ein Raetsel haben (Vorgabe: Versform, 2 bis 4 Zeilen). */
    public static final int HOECHSTE_ZEILEN = 4;

    /** So lang darf eine Zeile, ein Ort oder ein Tipp hoechstens sein. */
    public static final int HOECHSTE_TEXTLAENGE = 200;

    public Jagdstation {
        if (schluessel == null) {
            throw new IllegalArgumentException("Eine Station ohne Namen");
        }
        schluessel = schluessel.trim().toLowerCase(Locale.ROOT);
        if (!schluessel.matches(MUSTER) || schluessel.length() > HOECHSTE_SCHLUESSELLAENGE) {
            throw new IllegalArgumentException("Der Name \"" + schluessel + "\" taugt nicht:"
                    + " erlaubt sind a-z, 0-9, _ und -, hoechstens "
                    + HOECHSTE_SCHLUESSELLAENGE + " Zeichen.");
        }
        ort = text(ort, "ort");
        if (bereich == null) {
            throw new IllegalArgumentException("Die Station " + schluessel + " hat keinen"
                    + " Bereich (stadt oder umland).");
        }
        if (raetsel == null || raetsel.isEmpty() || raetsel.size() > HOECHSTE_ZEILEN) {
            throw new IllegalArgumentException("Das Raetsel hat 1 bis " + HOECHSTE_ZEILEN
                    + " Zeilen, getrennt mit |.");
        }
        List<String> zeilen = new ArrayList<>();
        for (String zeile : raetsel) {
            zeilen.add(text(zeile, "raetsel"));
        }
        raetsel = List.copyOf(zeilen);
        tipp = text(tipp, "tipp");
    }

    /** Die Zeilen eines Raetsels aus der Datei: {@code |} trennt sie, leere fallen weg. */
    public static List<String> zeilen(String roh) {
        List<String> zeilen = new ArrayList<>();
        if (roh != null) {
            for (String teil : roh.split("\\|")) {
                if (!teil.isBlank()) {
                    zeilen.add(teil.trim());
                }
            }
        }
        return zeilen;
    }

    private static String text(String roh, String was) {
        if (roh == null || roh.isBlank()) {
            throw new IllegalArgumentException("Die Zeile " + was + " ist leer.");
        }
        String rein = roh.trim();
        if (rein.length() > HOECHSTE_TEXTLAENGE) {
            throw new IllegalArgumentException("Die Zeile " + was + " ist laenger als "
                    + HOECHSTE_TEXTLAENGE + " Zeichen.");
        }
        return rein;
    }

    /** Ob dieser Block die Station ist. */
    public boolean liegtAuf(int bx, int by, int bz) {
        return x == bx && y == by && z == bz;
    }

    /** Der Block als Text - fuer Team-Listen und Klagen. */
    public String blockText() {
        return x + " " + y + " " + z;
    }
}
