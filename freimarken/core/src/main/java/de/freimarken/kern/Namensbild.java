package de.freimarken.kern;

import java.util.Map;
import java.util.Optional;

/**
 * Was ein Spieler gerade SICHTBAR traegt - je Spielerart hoechstens ein Posten (Plan 15
 * Zeile 18a).
 *
 * <p><b>Die eine Stelle, an der aus der Auswahl ein Bild wird.</b> Die Ablage weiss, was
 * angelegt ist; die {@code config.yml} weiss, was es gibt. Gezeigt wird nur, was BEIDE
 * kennen - und zwar unter derselben Art. Das ist der Riegel am engsten Verbraucher: Ein
 * Posten, den die Datei nicht mehr kennt, oder einer, dessen Art der Betreiber geaendert
 * hat, wird NICHT gezeigt und bleibt trotzdem Besitz. Steht er wieder so in der Datei,
 * wie er gekauft wurde, ist er wieder da - genommen wird niemandem etwas.
 *
 * <p><b>Warum die Art mitgefragt wird:</b> Fuehrt die Datei {@code glanz} heute als
 * Namensfarbe und gestern als Titel, stuende sonst ein Farbwort als Titel am Namen - oder
 * ein Titel wuerde als Farbe gelesen. Die Ablage fuehrt die Auswahl unter der Art, unter
 * der sie gekauft wurde; nur wenn die Datei dieselbe Art nennt, passen Merkmal und Ort
 * zusammen.
 *
 * <p><b>Die Mitgliedschaft verleiht nichts</b> - es gibt genau eine Quelle, die Auswahl.
 * Stadtarten kommen hier nicht vor: Sie gehoeren einer Kasse, nicht einem Spieler.
 *
 * @param titel       der angelegte Titel - sein Wort ist der Name des Postens
 * @param namensfarbe die angelegte Namensfarbe
 * @param chatfarbe   die angelegte Chatfarbe
 * @param laufspur    die angelegte Laufspur
 * @param feuerwerk   das angelegte Beitrittsfeuerwerk
 */
public record Namensbild(Optional<Kosmetikposten> titel, Optional<Kosmetikposten> namensfarbe,
                         Optional<Kosmetikposten> chatfarbe, Optional<Kosmetikposten> laufspur,
                         Optional<Kosmetikposten> feuerwerk) {

    /** Wer nichts traegt - oder nichts, was die Datei noch so kennt. */
    public static final Namensbild NICHTS = new Namensbild(Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

    public Namensbild {
        if (titel == null || namensfarbe == null || chatfarbe == null || laufspur == null
                || feuerwerk == null) {
            throw new IllegalArgumentException("Ein Namensbild ohne einen seiner fuenf"
                    + " Teile gibt es nicht - NICHTS ist Optional.empty(), null nicht");
        }
    }

    /**
     * Das Bild aus der Auswahl eines Spielers und den geltenden Werten.
     *
     * @param auswahl je Art der angelegte Posten, wie die Ablage ihn fuehrt
     * @param werte   die Kosmetik, die gerade gilt
     */
    public static Namensbild aus(Map<Kosmetikart, String> auswahl, Kosmetikwerte werte) {
        if (auswahl == null || werte == null) {
            throw new IllegalArgumentException("Ein Namensbild braucht Auswahl und Werte");
        }
        return new Namensbild(teil(auswahl, werte, Kosmetikart.TITEL),
                teil(auswahl, werte, Kosmetikart.NAMENSFARBE),
                teil(auswahl, werte, Kosmetikart.CHATFARBE),
                teil(auswahl, werte, Kosmetikart.LAUFSPUR),
                teil(auswahl, werte, Kosmetikart.FEUERWERK));
    }

    /**
     * Der Posten, der zu dieser Auswahl GEZEIGT wird - leer, wenn die Datei ihn nicht mehr
     * kennt oder unter einer anderen Art fuehrt.
     *
     * <p>Oeffentlich, weil der Bericht ueber verwaiste Auswahlen dieselbe Frage stellt.
     * Zwei Antworten auf "wird das gezeigt?" liefen auseinander: Der Bericht nennte einen
     * Posten als verwaist, den die Anzeige zeigt, oder schwiege ueber einen, den sie
     * verschluckt.
     */
    public static Optional<Kosmetikposten> gezeigt(Kosmetikart art, String posten,
                                                    Kosmetikwerte werte) {
        if (art == null || posten == null || werte == null) {
            return Optional.empty();
        }
        return werte.posten(posten).filter(eines -> eines.art() == art);
    }

    /** Ob gar nichts zu sehen ist - dann wird der Spieler nicht angefasst. */
    public boolean leer() {
        return titel.isEmpty() && namensfarbe.isEmpty() && chatfarbe.isEmpty()
                && laufspur.isEmpty() && feuerwerk.isEmpty();
    }

    /** Der Farbname der Namensfarbe, etwa {@code gold} - leer ohne Namensfarbe. */
    public Optional<String> farbeDesNamens() {
        return namensfarbe.flatMap(eines -> eines.merkmal()
                instanceof Kosmetikposten.Namensfarbe farbe
                ? Optional.of(farbe.name()) : Optional.empty());
    }

    /** Die Chatfarbe, ein Name oder {@code #rrggbb} - leer ohne Chatfarbe. */
    public Optional<String> farbeDesChats() {
        return chatfarbe.flatMap(eines -> eines.merkmal()
                instanceof Kosmetikposten.Chatfarbe farbe
                ? Optional.of(farbe.farbe()) : Optional.empty());
    }

    /** Die Laufspur, wie sie gezeichnet wird - leer ohne Laufspur. */
    public Optional<Kosmetikposten.Laufspur> merkmalDerSpur() {
        return laufspur.flatMap(eines -> eines.merkmal()
                instanceof Kosmetikposten.Laufspur spur
                ? Optional.of(spur) : Optional.empty());
    }

    /** Das Beitrittsfeuerwerk, wie es zuendet - leer ohne Feuerwerk. */
    public Optional<Kosmetikposten.Feuerwerk> merkmalDesFeuerwerks() {
        return feuerwerk.flatMap(eines -> eines.merkmal()
                instanceof Kosmetikposten.Feuerwerk rakete
                ? Optional.of(rakete) : Optional.empty());
    }

    private static Optional<Kosmetikposten> teil(Map<Kosmetikart, String> auswahl,
                                                 Kosmetikwerte werte, Kosmetikart art) {
        return gezeigt(art, auswahl.get(art), werte);
    }
}
