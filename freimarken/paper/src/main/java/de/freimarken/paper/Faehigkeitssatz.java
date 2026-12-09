package de.freimarken.paper;

import de.freimarken.kern.Berufsangabe;
import java.util.Locale;
import java.util.Set;

/**
 * Die Faehigkeit, die ein Grundberuf mit einer Stufe bekommt [08.12.2026, E2, J1-Rest] -
 * eine offene Satzfamilie wie {@link Berufsname}: Berufe UND Stufen stehen in der
 * {@code config.yml}.
 *
 * <p>Pfad {@code beruf.faehigkeit.<beruf>.<n>}. Fehlt die Zeile, bleibt die Faehigkeit im
 * Meisterbuch weg (nie ein Pfad) - die Startpruefung nennt die Luecke.
 *
 * @param beruf  der Grundberuf, kleingeschrieben wie in der Datei
 * @param nummer die Stufe, 1 bis 9
 */
record Faehigkeitssatz(String beruf, int nummer) implements Satz {

    /** Die Vorsilbe - sie steht hier und in {@link Sprachschluessel} nirgends sonst. */
    static final String VORSILBE = "beruf.faehigkeit.";

    Faehigkeitssatz {
        if (beruf == null || beruf.isBlank() || nummer < 1 || nummer > 9) {
            throw new IllegalArgumentException("Eine Faehigkeit braucht Beruf und Stufe 1-9");
        }
    }

    @Override
    public String pfad() {
        return VORSILBE + beruf + "." + nummer;
    }

    @Override
    public Art art() {
        // Ein WORT: Der Text wird in die Zeile des Meisterbuchs eingesetzt.
        return Art.WORT;
    }

    @Override
    public Set<String> platzhalter() {
        return Set.of();
    }

    @Override
    public boolean darfLeerSein() {
        return false;
    }

    /** Ob dieser Pfad zu einer Faehigkeit gehoert - Beruf nach der Regel der Berufsnamen. */
    static boolean passt(String pfad) {
        if (pfad == null || !pfad.startsWith(VORSILBE)) {
            return false;
        }
        String rest = pfad.substring(VORSILBE.length());
        int punkt = rest.lastIndexOf('.');
        if (punkt < 1 || !rest.substring(punkt + 1).matches("[1-9]")) {
            return false;
        }
        String beruf = rest.substring(0, punkt);
        return Berufsangabe.brauchbareLaenge(beruf) && Berufsangabe.brauchbareZeichen(beruf)
                && beruf.equals(beruf.trim().toLowerCase(Locale.ROOT));
    }

    /** Aus einem passenden Pfad wieder der Satz - siehe {@link #passt}. */
    static Faehigkeitssatz ausPfad(String pfad) {
        String rest = pfad.substring(VORSILBE.length());
        int punkt = rest.lastIndexOf('.');
        return new Faehigkeitssatz(rest.substring(0, punkt),
                Integer.parseInt(rest.substring(punkt + 1)));
    }
}
