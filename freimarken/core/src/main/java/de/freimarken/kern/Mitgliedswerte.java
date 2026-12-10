package de.freimarken.kern;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Die Stufen der Mitgliedschaft aus {@code mitgliedschaft.stufen} [08.12.2026, Teil 8 M1].
 *
 * <p>Reihenfolge = Rang: die letzte Stufe ist die hoechste. Je Stufe der Name, die
 * geliehene Kosmetik und das Abzeichen [09.12.2026, C11]; der Knoten ist
 * {@code freimarken.mitgliedsstufe.<name>}.
 *
 * @param stufen die Stufen, niedrigste zuerst, ohne doppelte Namen
 */
public record Mitgliedswerte(List<Stufe> stufen) {

    /** Ein Stufenname: Kleinbuchstaben, Ziffern, Bindestrich, hoechstens 32 Zeichen. */
    public static final Pattern NAMENSFORM = Pattern.compile("[a-z0-9-]{1,32}");

    /** Was gilt, wenn der Abschnitt fehlt oder keine gueltige Stufe traegt. */
    public static final Mitgliedswerte VORGABE = new Mitgliedswerte(List.of(
            new Stufe("foerderer", List.of("namensfarbe-gruen", "laufspur-glut"), ""),
            new Stufe("stifter", List.of("namensfarbe-gold", "laufspur-glut",
                    "haustier-ferkel"),
                    "<gold>Stifter</gold>")));

    /**
     * Eine Stufe [C11].
     *
     * @param name      der Stufenname
     * @param leihe     die Kosmetikposten, die gelten, SOLANGE die Stufe gilt - ohne Kauf;
     *                  je Art hoechstens einer. Laeuft die Stufe ab, ruht die Leihe, und
     *                  der Besitz bleibt
     * @param abzeichen das Abzeichen (MiniMessage), leer heisst keins
     */
    public record Stufe(String name, List<String> leihe, String abzeichen) {
        public Stufe {
            if (!istName(name)) {
                throw new IllegalArgumentException("Kein Stufenname: " + name);
            }
            if (leihe == null || abzeichen == null) {
                throw new IllegalArgumentException("Eine Stufe ohne Leihe ist List.of(),"
                        + " ohne Abzeichen \"\" - null nicht");
            }
            leihe = List.copyOf(leihe);
        }

        /** Eine Stufe ohne Leihe und ohne Abzeichen. */
        public Stufe(String name) {
            this(name, List.of(), "");
        }
    }

    public Mitgliedswerte {
        if (stufen == null) {
            throw new IllegalArgumentException("Ohne Stufenliste gibt es keine Werte");
        }
        stufen = List.copyOf(stufen);
        if (namen(stufen).stream().distinct().count() != stufen.size()) {
            throw new IllegalArgumentException("Doppelte Stufennamen");
        }
    }

    /** Die Namen, niedrigste zuerst. */
    public List<String> namen() {
        return namen(stufen);
    }

    /** Die Stufe mit diesem Namen - leer, wenn die Liste sie nicht kennt. */
    public Optional<Stufe> stufe(String name) {
        return stufen.stream().filter(stufe -> stufe.name().equals(name)).findFirst();
    }

    /** Ob dieser Text ein Stufenname sein darf. */
    public static boolean istName(String text) {
        return text != null && NAMENSFORM.matcher(text).matches();
    }

    private static List<String> namen(List<Stufe> stufen) {
        List<String> namen = new ArrayList<>();
        stufen.forEach(stufe -> namen.add(stufe.name()));
        return List.copyOf(namen);
    }
}
