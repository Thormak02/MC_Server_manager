package de.freimarken.paper;

import java.util.Set;

/**
 * Der Name EINER Berufsstufe [08.12.2026, J1-Rest] - eine offene Satzfamilie wie
 * {@link Berufsname}: Wie viele Stufen es gibt, steht in {@code berufsstufen.stufen} der
 * {@code config.yml}, und der Betreiber darf dort eine vierte anlegen.
 *
 * <p>Pfad {@code beruf.stufe.name.<n>}. Fehlt die Zeile, gilt der Name aus der
 * {@code config.yml} (gross geschrieben) - die Startpruefung nennt die Luecke, schaltet
 * aber nichts ab. Darum fragt der Verbraucher {@link Sprache#hat} und nicht blind
 * {@link Sprache#wort}: Sonst laese ein Spieler den Pfad.
 *
 * @param nummer die Stufe, 1 bis 9
 */
record Stufenname(int nummer) implements Satz {

    /** Die Vorsilbe - sie steht hier und in {@link Sprachschluessel} nirgends sonst. */
    static final String VORSILBE = "beruf.stufe.name.";

    Stufenname {
        if (nummer < 1 || nummer > 9) {
            throw new IllegalArgumentException("Eine Berufsstufe 1 bis 9, nicht " + nummer);
        }
    }

    @Override
    public String pfad() {
        return VORSILBE + nummer;
    }

    @Override
    public Art art() {
        // Ein WORT: Der Name wird in andere Saetze eingesetzt (Menue, Aushang, Stand).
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

    /** Ob dieser Pfad zu einem Stufennamen gehoert - der Rest ist genau eine Ziffer 1-9. */
    static boolean passt(String pfad) {
        return pfad != null && pfad.startsWith(VORSILBE)
                && pfad.substring(VORSILBE.length()).matches("[1-9]");
    }

    /** Aus einem passenden Pfad wieder der Satz - siehe {@link #passt}. */
    static Stufenname ausPfad(String pfad) {
        return new Stufenname(Integer.parseInt(pfad.substring(VORSILBE.length())));
    }
}
