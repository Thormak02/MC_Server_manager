package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Titel mit Teamrollen-Woertern sind nicht waehlbar und nicht kaufbar [K44, Nutzer
 * 12.12.2026]. Ein Spieler mit dem Titel "Admin" oder "Moderator" am Namen gibt sich als
 * Team aus - und genau dem wird dann geglaubt.
 *
 * <p>Die Woerter stehen in der {@code config.yml} unter {@code titelsperre.woerter}.
 * Verglichen wird ohne Gross-/Kleinschreibung, Umlaute wie ae/oe/ue/ss:
 * <ul>
 *   <li>ein Wort mit mindestens {@value #MINDESTLAENGE_TEILWORT} Zeichen trifft auch als
 *       TEIL eines Wortes ("Oberadmin", "Teamleiter", "Supporter"),</li>
 *   <li>ein kuerzeres ("mod", "op") nur als ganzes Wort - sonst traefe "op" jedes
 *       "Europa".</li>
 * </ul>
 * Geprueft werden der Postenname aus der {@code config.yml} UND das Titelwort aus der
 * Sprachdatei, denn das Wort ist, was am Namen steht.
 */
public final class Titelsperre {

    /** Ab dieser Laenge trifft ein Sperrwort auch als Teil eines Wortes. */
    public static final int MINDESTLAENGE_TEILWORT = 4;

    /**
     * Die Vorgabe des Programms, wenn die Datei nichts nennt.
     *
     * <p>OHNE "baumeister" [K44 Behebung]: Das Wort ist auch ein Beruf, und der
     * Muenzhaus-Titel titel-baumeister wird verkauft (auch gegen Goldmark). Ein
     * Sperrwort, das einen ausgelieferten Posten trifft, nimmt bezahlte Ware weg -
     * TitelsperreTest 44k-14 haelt die Vorgabe gegen alle Titel der Vorgabe.
     */
    public static final List<String> VORGABE = List.of("admin", "administrator",
            "moderator", "mod", "team", "support", "supporter", "helfer", "verwalter",
            "betreiber", "owner", "staff", "op", "eventleiter");

    private Titelsperre() {
    }

    /**
     * Das erste Sperrwort, das einen der Texte trifft - leer, wenn keiner getroffen ist.
     *
     * @param woerter die Sperrwoerter; null oder leer heisst: nichts gesperrt
     * @param texte   Postenname, Titelwort ...; null-Eintraege werden uebergangen
     */
    public static Optional<String> trifft(List<String> woerter, String... texte) {
        if (woerter == null || woerter.isEmpty() || texte == null) {
            return Optional.empty();
        }
        for (String text : texte) {
            if (text == null) {
                continue;
            }
            List<String> teile = woerterIn(text);
            for (String roh : woerter) {
                if (roh == null || roh.isBlank()) {
                    continue;
                }
                String sperr = falte(roh.trim());
                for (String teil : teile) {
                    if (teil.equals(sperr) || (sperr.length() >= MINDESTLAENGE_TEILWORT
                            && teil.contains(sperr))) {
                        return Optional.of(roh.trim());
                    }
                }
            }
        }
        return Optional.empty();
    }

    /** Klein, Umlaute gefaltet. */
    static String falte(String text) {
        return text.toLowerCase(Locale.ROOT).replace("\u00e4", "ae").replace("\u00f6", "oe")
                .replace("\u00fc", "ue").replace("\u00df", "ss");
    }

    /** Die Woerter eines Textes - getrennt an allem, was kein Buchstabe und keine Ziffer ist. */
    static List<String> woerterIn(String text) {
        List<String> teile = new ArrayList<>();
        StringBuilder wort = new StringBuilder();
        String gefaltet = falte(text);
        for (int i = 0; i < gefaltet.length(); i++) {
            char zeichen = gefaltet.charAt(i);
            if (Character.isLetterOrDigit(zeichen)) {
                wort.append(zeichen);
            } else if (wort.length() > 0) {
                teile.add(wort.toString());
                wort.setLength(0);
            }
        }
        if (wort.length() > 0) {
            teile.add(wort.toString());
        }
        return teile;
    }
}
