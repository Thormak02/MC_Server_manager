package de.freimarken.kern;

import java.time.Duration;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Die Werte der Verbrauchsware [10.12.2026, A31, A7 Stufe 2] - aus dem Abschnitt
 * {@code vorrat:} der config.yml, je {@link Vorratsart} eine {@link Ware}. Alle Preise in
 * GOLDMARK (Kosmetik ist ganz Goldmark, wirtschaft.md).
 *
 * @param waren je Art die Ware; jede Art steht genau einmal darin
 * @param kiste wie eine Ladung der Feuerwerkskiste aussieht (Form und Farben)
 * @param ausruf Laenge und serverweiter Abstand des Ausrufs [A32]
 */
public record Vorratswerte(Map<Vorratsart, Ware> waren, Kosmetikposten.Feuerwerk kiste,
                           Ausruf ausruf) {

    /** Ein Preis darueber ist ein Tippfehler und keine Ware (eine Million Goldmark). */
    public static final long HOECHSTER_PREIS = 1_000_000L;
    /** So viele Ladungen hoechstens je Packung und je Vorrat. */
    public static final int HOECHSTE_LADUNGEN = 10_000;

    /**
     * Eine Art im Muenzhaus.
     *
     * @param an            ob sie verkauft wird; aus heisst NUR: kein Kauf - vorhandene
     *                      Ladungen bleiben nutzbar, wie gekaufte Kosmetik
     * @param preis         Goldmark je Packung, 0 bis {@link #HOECHSTER_PREIS}
     * @param ladungen      Ladungen je Packung, 1 bis {@link #HOECHSTE_LADUNGEN}
     * @param hoechstvorrat so viele Ladungen darf ein Spieler hoechstens haben; 0 = kein
     *                      Deckel
     */
    public record Ware(boolean an, long preis, int ladungen, int hoechstvorrat) {

        public Ware {
            if (preis < 0L || preis > HOECHSTER_PREIS) {
                throw new IllegalArgumentException("Preis " + preis + " liegt nicht in 0 bis "
                        + HOECHSTER_PREIS);
            }
            if (ladungen < 1 || ladungen > HOECHSTE_LADUNGEN) {
                throw new IllegalArgumentException("Ladungen je Packung " + ladungen
                        + " liegen nicht in 1 bis " + HOECHSTE_LADUNGEN);
            }
            if (hoechstvorrat < 0 || hoechstvorrat > HOECHSTE_LADUNGEN) {
                throw new IllegalArgumentException("Hoechstvorrat " + hoechstvorrat
                        + " liegt nicht in 0 bis " + HOECHSTE_LADUNGEN);
            }
        }

        /** Ob eine Packung mehr den Deckel reisst - bei 0 nie. */
        public boolean ueberDeckel(int bestand) {
            return hoechstvorrat > 0 && (long) bestand + ladungen > hoechstvorrat;
        }
    }

    /**
     * Der Ausruf [10.12.2026, A32]: wie lang ein Ausruf hoechstens ist und wie lange nach
     * einem Ausruf SERVERWEIT kein zweiter geht (ein Spamschutz, kein Einkommensdeckel).
     *
     * @param laenge  Zeichen hoechstens, 1 bis {@link #HOECHSTE_LAENGE}
     * @param abstand Mindestabstand zwischen zwei Ausrufen, 0 bis {@link #HOECHSTER_ABSTAND};
     *                0 = kein Abstand
     */
    public record Ausruf(int laenge, Duration abstand) {

        /** Laenger nimmt das Eingabefenster keinen Text (Texteingabe.GROESSTE). */
        public static final int HOECHSTE_LAENGE = 256;
        /** Ein Abstand ueber einen Tag ist ein Tippfehler. */
        public static final Duration HOECHSTER_ABSTAND = Duration.ofDays(1);
        /** 80 Zeichen, zwei Minuten Abstand. */
        public static final Ausruf VORGABE = new Ausruf(80, Duration.ofSeconds(120));

        public Ausruf {
            if (laenge < 1 || laenge > HOECHSTE_LAENGE) {
                throw new IllegalArgumentException("Ausruflaenge " + laenge
                        + " liegt nicht in 1 bis " + HOECHSTE_LAENGE);
            }
            if (abstand == null || abstand.isNegative()
                    || abstand.compareTo(HOECHSTER_ABSTAND) > 0) {
                throw new IllegalArgumentException("Ausrufabstand " + abstand
                        + " liegt nicht in 0 bis " + HOECHSTER_ABSTAND);
            }
        }
    }

    /**
     * Die Vorgabe, wenn nichts in der Datei steht: Feuerwerkskiste 10 Ladungen fuer 5
     * Goldmark, hoechstens 50; Ausruf [A32] 1 Ladung fuer 3 Goldmark, hoechstens 5; Konfetti
     * [A33] 5 Ladungen fuer 3 Goldmark, hoechstens 25.
     */
    public static final Vorratswerte VORGABE = new Vorratswerte(vorgabeWaren(),
            new Kosmetikposten.Feuerwerk("burst", List.of("#c6a15b", "#8c3431"), List.of(),
                    false, false), Ausruf.VORGABE);

    /** Ohne eigene Ausrufwerte - es gilt {@link Ausruf#VORGABE}. */
    public Vorratswerte(Map<Vorratsart, Ware> waren, Kosmetikposten.Feuerwerk kiste) {
        this(waren, kiste, Ausruf.VORGABE);
    }

    public Vorratswerte {
        if (waren == null || kiste == null || ausruf == null) {
            throw new IllegalArgumentException("Vorratswerte brauchen Waren, Kiste und"
                    + " Ausruf");
        }
        EnumMap<Vorratsart, Ware> kopie = new EnumMap<>(Vorratsart.class);
        kopie.putAll(waren);
        for (Vorratsart art : Vorratsart.values()) {
            if (kopie.get(art) == null) {
                throw new IllegalArgumentException("Die Ware " + art.posten() + " fehlt");
            }
        }
        waren = java.util.Collections.unmodifiableMap(kopie);
    }

    /** Die Ware dieser Art - nie null. */
    public Ware ware(Vorratsart art) {
        return waren.get(art);
    }

    private static Map<Vorratsart, Ware> vorgabeWaren() {
        EnumMap<Vorratsart, Ware> w = new EnumMap<>(Vorratsart.class);
        w.put(Vorratsart.FEUERWERKSKISTE, new Ware(true, 5L, 10, 50));
        w.put(Vorratsart.AUSRUF, new Ware(true, 3L, 1, 5));
        w.put(Vorratsart.KONFETTI, new Ware(true, 3L, 5, 25));
        return w;
    }
}
