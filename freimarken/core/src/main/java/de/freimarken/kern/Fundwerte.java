package de.freimarken.kern;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * Was ein Fundstueck einbringt - je Stufe und fuer "alle gefunden".
 *
 * <p>Entscheidung des Bauherrn vom 05.12.2026: leicht ein kleiner Betrag, mittel mehr,
 * schwer Mark und eine Kosmetik, und wer ALLE findet, bekommt einen eigenen Titel. Jeder
 * Wert steht in der {@code config.yml} unter {@code fundstuecke}; hier steht nur, was ohne
 * Datei gilt - gleich der ausgelieferten Datei.
 *
 * <p><b>Die Kosmetik ist ein Schluessel aus {@code muenzhaus.kosmetik.posten}</b> - dieselbe
 * Ware wie im Muenzhaus, nur ohne Goldmark. Ob es den Posten gibt und ob er einem Spieler
 * gehoeren kann (und nicht einer Freistadt), prueft der Leser beim Start gegen die
 * Kosmetik; beim Fund fragt das {@link Fundbuch} noch einmal, denn die Kosmetik ist
 * neuladbar.
 *
 * @param stufen je Stufe die Belohnung - jede Stufe steht darin
 * @param alle   die Belohnung fuer den, der alle gefunden hat - einmal
 */
public record Fundwerte(Map<Fundstelle.Stufe, Belohnung> stufen, Belohnung alle) {

    /** So viel Mark darf ein Fund hoechstens bringen - eine Schranke gegen Tippfehler. */
    public static final long HOECHSTER_BETRAG = 1_000_000L;

    /**
     * Eine Belohnung - Mark und hoechstens eine Kosmetik.
     *
     * @param mark     wie viel Mark, 0 heisst keine
     * @param kosmetik der Schluessel eines Kosmetikpostens, leer heisst keine
     */
    public record Belohnung(long mark, Optional<String> kosmetik) {

        /** Eine Belohnung nur aus Mark. */
        public Belohnung(long mark) {
            this(mark, Optional.empty());
        }

        public Belohnung {
            if (mark < 0L || mark > HOECHSTER_BETRAG) {
                throw new IllegalArgumentException("Eine Belohnung von " + mark + " Mark"
                        + " liegt nicht zwischen 0 und " + HOECHSTER_BETRAG + ".");
            }
            if (kosmetik == null) {
                throw new IllegalArgumentException("Keine Kosmetik ist Optional.empty(),"
                        + " null nicht");
            }
            kosmetik = kosmetik.map(String::trim).filter(text -> !text.isEmpty());
            if (kosmetik.isPresent() && !Muenzwerte.brauchbarerSchluessel(kosmetik.get())) {
                throw new IllegalArgumentException("\"" + kosmetik.get() + "\" ist kein"
                        + " brauchbarer Schluessel eines Kosmetikpostens.");
            }
        }
    }

    /** Was ohne Datei gilt - gleich der ausgelieferten {@code config.yml}. */
    public static final Fundwerte VORGABE = new Fundwerte(Map.of(
            Fundstelle.Stufe.LEICHT, new Belohnung(250L),
            Fundstelle.Stufe.MITTEL, new Belohnung(750L),
            Fundstelle.Stufe.SCHWER, new Belohnung(2_000L, Optional.of("titel-spurensucher"))),
            new Belohnung(5_000L, Optional.of("titel-entdecker")));

    public Fundwerte {
        if (stufen == null || alle == null) {
            throw new IllegalArgumentException("Fundwerte ohne Stufen oder ohne die"
                    + " Belohnung fuer alle");
        }
        Map<Fundstelle.Stufe, Belohnung> geprueft = new EnumMap<>(Fundstelle.Stufe.class);
        for (Fundstelle.Stufe stufe : Fundstelle.Stufe.values()) {
            Belohnung belohnung = stufen.get(stufe);
            if (belohnung == null) {
                throw new IllegalArgumentException("Die Stufe " + stufe.schluessel()
                        + " hat keine Belohnung.");
            }
            geprueft.put(stufe, belohnung);
        }
        stufen = Map.copyOf(geprueft);
    }

    /** Die Belohnung dieser Stufe. */
    public Belohnung fuer(Fundstelle.Stufe stufe) {
        return stufen.get(stufe);
    }

    /** Dieselben Werte mit einer anderen Belohnung fuer diese Stufe. */
    public Fundwerte mit(Fundstelle.Stufe stufe, Belohnung belohnung) {
        Map<Fundstelle.Stufe, Belohnung> neu = new EnumMap<>(stufen);
        neu.put(stufe, belohnung);
        return new Fundwerte(neu, alle);
    }

    /** Dieselben Werte mit einer anderen Belohnung fuer "alle gefunden". */
    public Fundwerte mitAlle(Belohnung belohnung) {
        return new Fundwerte(stufen, belohnung);
    }
}
