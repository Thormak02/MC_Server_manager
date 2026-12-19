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
 * <p><b>Zwei Quellen [09.12.2026, C11, wirtschaft.md]: der Besitz (die Auswahl) und die Leihe
 * der Mitgliedsstufe. Der Besitz geht vor</b> - je Art zeigt die Leihe nur, wo der Besitz
 * nichts Gezeigtes traegt. Die Leihe gilt nur, SOLANGE eine Stufe hereinkommt; laeuft sie ab,
 * ruht die Leihe, und der Besitz bleibt. Ein Posten mit {@code nur-mitglied} wird ohne Stufe
 * nicht gezeigt, auch wenn er gekauft ist. Stadtarten kommen hier nicht vor: Sie gehoeren
 * einer Kasse, nicht einem Spieler.
 *
 * @param titel       der angelegte Titel - sein Wort ist der Name des Postens
 * @param namensfarbe die angelegte Namensfarbe
 * @param chatfarbe   die angelegte Chatfarbe
 * @param laufspur    die angelegte Laufspur
 * @param feuerwerk   das angelegte Beitrittsfeuerwerk
 * @param pfeilspur   die angelegte Pfeilspur [08.12.2026, E7]
 * @param flugspur    die angelegte Flugspur
 * @param reitspur    die angelegte Reitspur
 * @param aura        die angelegte Aura im Stand [18.12.2026, R55 A55]
 */
public record Namensbild(Optional<Kosmetikposten> titel, Optional<Kosmetikposten> namensfarbe,
                         Optional<Kosmetikposten> chatfarbe, Optional<Kosmetikposten> laufspur,
                         Optional<Kosmetikposten> feuerwerk, Optional<Kosmetikposten> pfeilspur,
                         Optional<Kosmetikposten> flugspur, Optional<Kosmetikposten> reitspur,
                         Optional<Kosmetikposten> aura) {

    /** Ein Bild ohne die drei neuen Spuren und ohne Aura. */
    public Namensbild(Optional<Kosmetikposten> titel, Optional<Kosmetikposten> namensfarbe,
                      Optional<Kosmetikposten> chatfarbe, Optional<Kosmetikposten> laufspur,
                      Optional<Kosmetikposten> feuerwerk) {
        this(titel, namensfarbe, chatfarbe, laufspur, feuerwerk, Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.empty());
    }

    /** Wer nichts traegt - oder nichts, was die Datei noch so kennt. */
    public static final Namensbild NICHTS = new Namensbild(Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

    public Namensbild {
        if (titel == null || namensfarbe == null || chatfarbe == null || laufspur == null
                || feuerwerk == null || pfeilspur == null || flugspur == null
                || reitspur == null || aura == null) {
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
        return aus(auswahl, werte, Optional.empty());
    }

    /**
     * Das Bild aus Besitz UND Leihe [09.12.2026, C11].
     *
     * @param auswahl je Art der angelegte Posten, wie die Ablage ihn fuehrt
     * @param werte   die Kosmetik, die gerade gilt
     * @param stufe   die Mitgliedsstufe, die GERADE gilt - leer ohne Stufe oder nach dem
     *                Ablauf; dann ruht die Leihe, und nur-mitglied wird nicht gezeigt
     */
    public static Namensbild aus(Map<Kosmetikart, String> auswahl, Kosmetikwerte werte,
                                 Optional<Mitgliedswerte.Stufe> stufe) {
        if (auswahl == null || werte == null || stufe == null) {
            throw new IllegalArgumentException("Ein Namensbild braucht Auswahl, Werte und"
                    + " die Stufe (leer ohne)");
        }
        return new Namensbild(teil(auswahl, werte, stufe, Kosmetikart.TITEL),
                teil(auswahl, werte, stufe, Kosmetikart.NAMENSFARBE),
                teil(auswahl, werte, stufe, Kosmetikart.CHATFARBE),
                teil(auswahl, werte, stufe, Kosmetikart.LAUFSPUR),
                teil(auswahl, werte, stufe, Kosmetikart.FEUERWERK),
                teil(auswahl, werte, stufe, Kosmetikart.PFEILSPUR),
                teil(auswahl, werte, stufe, Kosmetikart.FLUGSPUR),
                teil(auswahl, werte, stufe, Kosmetikart.REITSPUR),
                teil(auswahl, werte, stufe, Kosmetikart.AURA));
    }

    /**
     * Das Abzeichen vor dem Namen [09.12.2026, C12] - der Text der Stufe (MiniMessage aus
     * der config.yml), nur SOLANGE die Stufe gilt UND der Spieler es nicht abgeschaltet hat
     * ({@code mitglied_einstellung.abzeichen}). Leer ohne Stufe, ohne Text oder aus.
     *
     * @param stufe die Mitgliedsstufe, die GERADE gilt - leer ohne
     * @param an    ob der Spieler sein Abzeichen zeigt (ab Werk ja)
     */
    public static Optional<String> abzeichen(Optional<Mitgliedswerte.Stufe> stufe, boolean an) {
        if (!an || stufe == null || stufe.isEmpty() || stufe.get().abzeichen().isBlank()) {
            return Optional.empty();
        }
        return Optional.of(stufe.get().abzeichen());
    }

    /**
     * Der geliehene Posten dieser Art - der erste der Leihe, den die Datei unter dieser Art
     * kennt; leer ohne Stufe.
     */
    public static Optional<Kosmetikposten> geliehen(Kosmetikart art,
                                                     Optional<Mitgliedswerte.Stufe> stufe,
                                                     Kosmetikwerte werte) {
        if (art == null || stufe == null || stufe.isEmpty() || werte == null) {
            return Optional.empty();
        }
        for (String name : stufe.get().leihe()) {
            Optional<Kosmetikposten> posten = gezeigt(art, name, werte);
            if (posten.isPresent()) {
                return posten;
            }
        }
        return Optional.empty();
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

    /**
     * Was ein Spieler an einer Art TRAEGT - dieselbe Regel wie fuer die Teile des Bildes
     * (Besitz vor Leihe, nur-mitglied nur mit Stufe). Fuer die Pferdekosmetik [C14], die
     * nicht am Namen des Spielers steht.
     */
    public static Optional<Kosmetikposten> getragen(Map<Kosmetikart, String> auswahl,
                                                    Kosmetikwerte werte,
                                                    Optional<Mitgliedswerte.Stufe> stufe,
                                                    Kosmetikart art) {
        if (auswahl == null || werte == null || stufe == null || art == null) {
            return Optional.empty();
        }
        return teil(auswahl, werte, stufe, art);
    }

    /** Ob gar nichts zu sehen ist - dann wird der Spieler nicht angefasst. */
    public boolean leer() {
        return titel.isEmpty() && namensfarbe.isEmpty() && chatfarbe.isEmpty()
                && laufspur.isEmpty() && feuerwerk.isEmpty() && pfeilspur.isEmpty()
                && flugspur.isEmpty() && reitspur.isEmpty() && aura.isEmpty();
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

    /**
     * Die Spur dieser Art, wie sie gezeichnet wird - Pfeil-, Flug-, Reitspur oder Aura [R55
     * A55]; leer ohne sie. Die Laufspur fragt {@link #merkmalDerSpur()}.
     */
    public Optional<Kosmetikposten.Laufspur> merkmalDerSpur(Kosmetikart art) {
        Optional<Kosmetikposten> posten = switch (art) {
            case PFEILSPUR -> pfeilspur;
            case FLUGSPUR -> flugspur;
            case REITSPUR -> reitspur;
            case AURA -> aura;
            default -> Optional.empty();
        };
        return posten.flatMap(eines -> eines.merkmal()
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
                                                 Kosmetikwerte werte,
                                                 Optional<Mitgliedswerte.Stufe> stufe,
                                                 Kosmetikart art) {
        // BESITZ GEHT VOR: Erst die Auswahl, nur-mitglied nur mit Stufe; dann die Leihe.
        Optional<Kosmetikposten> besitz = gezeigt(art, auswahl.get(art), werte)
                .filter(posten -> !posten.nurMitglied() || stufe.isPresent());
        return besitz.isPresent() ? besitz : geliehen(art, stufe, werte);
    }
}
