package de.freimarken.kern;

import java.util.EnumMap;
import java.util.Map;

/**
 * Die Spezialwerkzeuge [08.12.2026, E3, J5a] aus {@code spezialwerkzeuge:} der config.yml -
 * nur beim Start gelesen. Ohne Bukkit: nur Zahlen und Namen.
 *
 * <p>Ein Stueck je Art und Spieler, an den Kaeufer gebunden. Der Ersatz kostet
 * {@code ersatzProzent} des Kaufpreises (aufgerundet), die Reparatur {@code reparaturJePunkt}
 * je Abnutzungspunkt.
 *
 * @param an            ob der Werkzeugschmied verkauft, ersetzt und repariert
 * @param ersatzProzent der Preis des Ersatzes in Prozent des Kaufpreises
 * @param arten         je Art ihre Werte - fehlt eine, gibt es sie nicht zu kaufen
 * @param licht         Takt und Wegweisung der Laterne [08.12.2026, F5]
 * @param rahmen        der Messrahmen des Vermesserstabs [F5]
 * @param beutel        die Abrechnung des Sammelbeutels [F5]
 */
public record Werkzeugwerte(boolean an, int ersatzProzent, Map<Werkzeugart, Art> arten,
                            Rute rute, Licht licht, Rahmen rahmen, Beutel beutel) {

    public static final String PFAD = "spezialwerkzeuge";
    public static final String PFAD_AN = PFAD + ".an";
    public static final String PFAD_ERSATZ = PFAD + ".ersatz-prozent";
    public static final String PFAD_ARTEN = PFAD + ".arten";
    public static final String PFAD_RUTE = PFAD + ".wuenschelrute";
    public static final String PFAD_LATERNE = PFAD + ".laterne";
    public static final String PFAD_VERMESSERSTAB = PFAD + ".vermesserstab";
    public static final String PFAD_SAMMELBEUTEL = PFAD + ".sammelbeutel";

    /**
     * Die Laterne [08.12.2026, F5].
     *
     * @param taktTicks           so viele Ticks zwischen zwei Lichtschritten (1 bis 20)
     * @param wegweisungAbnutzung so viele Nutzungen kostet eine Wegweisung (1 bis 1000)
     * @param wegSekunden         so lange zeigt der Pfad (1 bis 120)
     * @param lichtstufe          die Helligkeit des Lichts beim Spieler (1 bis 15)
     */
    public record Licht(int taktTicks, int wegweisungAbnutzung, int wegSekunden,
                        int lichtstufe) {
        public static final Licht VORGABE = new Licht(4, 5, 20, 15);

        public Licht {
            if (taktTicks < 1 || taktTicks > 20 || wegweisungAbnutzung < 1
                    || wegweisungAbnutzung > 1_000 || wegSekunden < 1 || wegSekunden > 120
                    || lichtstufe < 1 || lichtstufe > 15) {
                throw new IllegalArgumentException("Unbrauchbare Laterne " + taktTicks + " "
                        + wegweisungAbnutzung + " " + wegSekunden + " " + lichtstufe);
            }
        }

        /** So viele Takte sind eine Leuchtminute (60 s mal 20 Ticks durch den Takt). */
        public int takteJeMinute() {
            return 1_200 / taktTicks;
        }
    }

    /**
     * Der Messrahmen des Vermesserstabs [08.12.2026, F5].
     *
     * @param sekunden      so lange steht der Rahmen (1 bis 120)
     * @param punkteJeSeite so viele Partikel hoechstens je Seite (4 bis 256)
     * @param pauseSekunden so lange nach einer Messung misst er fuer denselben Spieler nicht
     *                      (1 bis 60) - jede Messung kostet einen Datenbankzugriff
     */
    public record Rahmen(int sekunden, int punkteJeSeite, int pauseSekunden) {
        public static final Rahmen VORGABE = new Rahmen(30, 48, 1);

        public Rahmen {
            if (sekunden < 1 || sekunden > 120 || punkteJeSeite < 4 || punkteJeSeite > 256
                    || pauseSekunden < 1 || pauseSekunden > 60) {
                throw new IllegalArgumentException("Unbrauchbarer Vermesserstab " + sekunden
                        + " " + punkteJeSeite + " " + pauseSekunden);
            }
        }
    }

    /**
     * Der Sammelbeutel [08.12.2026, F5].
     *
     * @param jeNutzung so viele umgeleitete Gegenstaende kosten eine Nutzung (1 bis 2304)
     */
    public record Beutel(int jeNutzung) {
        public static final Beutel VORGABE = new Beutel(128);

        public Beutel {
            if (jeNutzung < 1 || jeNutzung > 2_304) {
                throw new IllegalArgumentException("Unbrauchbarer Sammelbeutel " + jeNutzung);
            }
        }
    }

    /**
     * Die Suche der Wuenschelrute [J6].
     *
     * @param radius     so weit sucht sie (Bloecke)
     * @param hoechstens so viele Bloecke besucht sie HOECHSTENS - darueber wird der Radius
     *                   kleiner (Schutz vor Ruckeln)
     * @param pauseMs    so lange nach einem Ausschlag sucht sie fuer denselben Spieler nicht
     *                   - mindestens {@link #KUERZESTE_PAUSE_MS}, denn jeder Ausschlag
     *                   kostet einen Datenbankzugriff
     * @param erze       die Erze, nach denen sie ausschlaegt - nur {@code *_ore} und
     *                   {@code ancient_debris}
     */
    public record Rute(int radius, int hoechstens, long pauseMs, java.util.List<String> erze) {
        public static final int HOECHSTER_RADIUS = 48;
        public static final int HOECHSTE_BLOECKE = 1_000_000;
        /** Die kuerzeste Pause [08.12.2026, F3] - eine Sekunde. */
        public static final long KUERZESTE_PAUSE_MS = 1_000L;

        public static final Rute VORGABE = new Rute(32, 300_000, 2_000L, java.util.List.of(
                "diamond_ore", "deepslate_diamond_ore", "emerald_ore", "deepslate_emerald_ore",
                "ancient_debris", "gold_ore", "deepslate_gold_ore", "nether_gold_ore"));

        public Rute {
            if (radius < 1 || radius > HOECHSTER_RADIUS || hoechstens < 1
                    || hoechstens > HOECHSTE_BLOECKE || pauseMs < KUERZESTE_PAUSE_MS || erze == null) {
                throw new IllegalArgumentException("Unbrauchbare Wuenschelrute " + radius
                        + " " + hoechstens + " " + pauseMs);
            }
            for (String e : erze) {
                if (!erlaubtesErz(e)) {
                    throw new IllegalArgumentException("Kein Erz: " + e);
                }
            }
            erze = java.util.List.copyOf(erze);
        }

        /** Nur Erze - sonst zeigte die Rute andere Bloecke (Truhen, Fundorte). */
        public static boolean erlaubtesErz(String name) {
            return name != null && (name.equals("ancient_debris")
                    || name.matches("[a-z_]+_ore"));
        }
    }

    /** Hoechster Kaufpreis. */
    public static final long HOECHSTER_PREIS = 100_000_000L;
    /** Hoechster Reparaturpreis je Punkt. */
    public static final long HOECHSTER_JE_PUNKT = 1_000_000L;
    /** Hoechste Haltbarkeit - die Spalte ist ein INT, die Rechnung bleibt klein. */
    public static final int HOECHSTE_HALTBARKEIT = 100_000;

    /**
     * Die Werte einer Art.
     *
     * @param aussehen          der Gegenstand, als der das Stueck erscheint
     * @param preis             der Kaufpreis in Mark
     * @param haltbarkeit       so viele Abnutzungspunkte, bis es stumpf ist
     * @param abnutzungJeNutzung Punkte je Nutzung (wirkt erst mit den Funktionen, J6)
     * @param reparaturJePunkt  Mark je Abnutzungspunkt beim Schmied
     */
    public record Art(String aussehen, long preis, int haltbarkeit, int abnutzungJeNutzung,
                      long reparaturJePunkt) {
        public Art {
            if (aussehen == null || aussehen.isBlank() || preis < 0L || preis > HOECHSTER_PREIS
                    || haltbarkeit < 1 || haltbarkeit > HOECHSTE_HALTBARKEIT
                    || abnutzungJeNutzung < 0 || abnutzungJeNutzung > haltbarkeit
                    || reparaturJePunkt < 0L || reparaturJePunkt > HOECHSTER_JE_PUNKT) {
                throw new IllegalArgumentException("Unbrauchbares Spezialwerkzeug " + aussehen
                        + " " + preis + " " + haltbarkeit + " " + abnutzungJeNutzung + " "
                        + reparaturJePunkt);
            }
        }
    }

    /** Die Werte ab Werk - so steht es in der ausgelieferten config.yml. */
    public static final Werkzeugwerte VORGABE = new Werkzeugwerte(true, 25, Map.of(
            Werkzeugart.WUENSCHELRUTE, new Art("stick", 40_000L, 200, 1, 200L),
            Werkzeugart.VERMESSERSTAB, new Art("spyglass", 15_000L, 300, 1, 20L),
            Werkzeugart.LATERNE, new Art("lantern", 20_000L, 600, 1, 10L),
            Werkzeugart.SAMMELBEUTEL, new Art("bundle", 50_000L, 500, 1, 20L)), Rute.VORGABE);

    /** Ohne eigene Rutenwerte - es gilt {@link Rute#VORGABE}. */
    public Werkzeugwerte(boolean an, int ersatzProzent, Map<Werkzeugart, Art> arten) {
        this(an, ersatzProzent, arten, Rute.VORGABE);
    }

    /** Ohne Laterne, Vermesserstab und Sammelbeutel - es gelten deren Vorgaben [F5]. */
    public Werkzeugwerte(boolean an, int ersatzProzent, Map<Werkzeugart, Art> arten,
                         Rute rute) {
        this(an, ersatzProzent, arten, rute, Licht.VORGABE, Rahmen.VORGABE, Beutel.VORGABE);
    }

    public Werkzeugwerte {
        if (arten == null || ersatzProzent < 0 || ersatzProzent > 100 || rute == null
                || licht == null || rahmen == null || beutel == null) {
            throw new IllegalArgumentException("Ersatz 0 bis 100 Prozent, Arten, Rute,"
                    + " Laterne, Vermesserstab und Sammelbeutel Pflicht");
        }
        Map<Werkzeugart, Art> geordnet = new EnumMap<>(Werkzeugart.class);
        geordnet.putAll(arten);
        arten = java.util.Collections.unmodifiableMap(geordnet);
    }

    /** Der Pfad einer Art in der Datei. */
    public static String pfad(Werkzeugart art) {
        return PFAD_ARTEN + "." + art.schluessel();
    }

    /** Die Werte einer Art - oder {@code null}, wenn es sie nicht gibt. */
    public Art art(Werkzeugart art) {
        return arten.get(art);
    }

    /** Der Ersatzpreis: Prozent des Kaufpreises, aufgerundet. */
    public long ersatzpreis(Werkzeugart art) {
        Art a = arten.get(art);
        return a == null ? 0L : (a.preis() * ersatzProzent + 99L) / 100L;
    }

    /** Der Reparaturpreis fuer so viele Abnutzungspunkte. */
    public long reparaturpreis(Werkzeugart art, int abnutzung) {
        Art a = arten.get(art);
        return a == null || abnutzung <= 0 ? 0L : abnutzung * a.reparaturJePunkt();
    }
}
