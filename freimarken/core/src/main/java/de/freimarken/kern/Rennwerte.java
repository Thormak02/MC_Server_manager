package de.freimarken.kern;

import java.time.Duration;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Was die Rennen einbringen - das erste Ziel und der Wochenbeste, je Art der Strecke und auf
 * Wunsch je einzelner Strecke.
 *
 * <p>Entscheidung des Bauherrn vom 05.12.2026: einmalig Mark fuer den ERSTEN Zieleinlauf je
 * Strecke; eine neue persoenliche Bestzeit bringt nichts extra; der WOCHENBESTE je Strecke
 * bekommt einen Preis und einen Titel (Kosmetik mit {@code nur-belohnung: true}, wie bei
 * den Fundstuecken). Jeder Wert steht in der {@code config.yml} unter {@code rennen}; hier
 * steht nur, was ohne Datei gilt - gleich der ausgelieferten Datei.
 *
 * <p><b>Je Art und nicht je Strecke</b> als Grundlage: Die Strecken traegt die Bauseite ein,
 * und ihre Namen kennt die ausgelieferte Datei nicht. Wer fuer eine Strecke etwas anderes
 * will, schreibt sie unter {@code je-strecke}.
 *
 * <p>Die Kosmetik ist ein Schluessel aus {@code muenzhaus.kosmetik.posten}; ob es ihn gibt,
 * prueft der Leser beim Start, und das {@link Rennbuch} fragt beim Vergeben noch einmal,
 * denn die Kosmetik ist neuladbar.
 *
 * @param jeArt     je Art der Strecke die zwei Belohnungen - jede Art steht darin
 * @param jeStrecke abweichende Belohnungen einzelner Strecken, nach ihrem Namen
 * @param zeitlimit wie lange ein Zeitfahren hoechstens dauern darf - danach wird es
 *                  abgebrochen, damit kein Lauf ewig offen steht
 * @param startgeld was ein WERTUNGSLAUF kostet [07.12.2026, B4] - 0 heisst gratis; ein
 *                  Trainingslauf kostet nie etwas
 * @param startgeldJeStrecke abweichendes Startgeld einzelner Strecken, nach ihrem Namen
 */
public record Rennwerte(Map<Rennstrecke.Art, Paar> jeArt, Map<String, Paar> jeStrecke,
                        Duration zeitlimit, Pferd pferd, Flug flug, Duration rueckweg,
                        long startgeld, Map<String, Long> startgeldJeStrecke) {

    /** Das Startgeld eines Wertungslaufs ab Werk [07.12.2026, B4]. */
    public static final long VORGABE_STARTGELD = 100L;

    /** Werte ohne Startgeld - jeder Lauf ist gratis und zaehlt, wie vor dem 07.12.2026. */
    public Rennwerte(Map<Rennstrecke.Art, Paar> jeArt, Map<String, Paar> jeStrecke,
                     Duration zeitlimit, Pferd pferd, Flug flug, Duration rueckweg) {
        this(jeArt, jeStrecke, zeitlimit, pferd, flug, rueckweg, 0L, Map.of());
    }

    /**
     * Die Technik des Ringflugs [06.12.2026] - {@code rennen.flug} in der config.yml.
     *
     * @param schuebe        wie viele F-Schuebe ein Lauf hat (0 heisst keiner)
     * @param schubStaerke   die Geschwindigkeit eines F-Schubs in Bloecken je Tick, in
     *                       Blickrichtung (eine Rakete bringt rund 1.5-1.7)
     * @param aufwindStaerke wie schnell ein Aufwind ohne eigene Staerke nach oben drueckt -
     *                       Bloecke je Tick, das Hoechste, was er erreicht
     * @param landung        was eine Landung vor dem Ziel tut
     */
    public record Flug(int schuebe, double schubStaerke, double aufwindStaerke,
                       Landung landung) {

        public static final int SCHUEBE_BIS = 20;
        public static final double SCHUB_VON = 0.5;
        public static final double SCHUB_BIS = 3.0;
        public static final double AUFWIND_VON = 0.1;
        public static final double AUFWIND_BIS = Rennstrecke.HOECHSTER_AUFWIND;

        /** Ab Werk - gleich der ausgelieferten Datei. */
        public static final Flug VORGABE = new Flug(3, 1.6, 0.6, Landung.ZURUECK);

        public Flug {
            if (schuebe < 0 || schuebe > SCHUEBE_BIS
                    || !(schubStaerke >= SCHUB_VON && schubStaerke <= SCHUB_BIS)
                    || !(aufwindStaerke >= AUFWIND_VON && aufwindStaerke <= AUFWIND_BIS)
                    || landung == null) {
                throw new IllegalArgumentException("Flugwerte ausserhalb der Grenzen: schuebe "
                        + schuebe + ", schub-staerke " + schubStaerke + ", aufwind-staerke "
                        + aufwindStaerke + ", landung " + landung);
            }
        }
    }

    /** Was eine Landung im Ringflug tut. */
    public enum Landung {

        /** Zurueck zum letzten Ruecksetzpunkt, der Gleitflug beginnt neu, die Zeit laeuft. */
        ZURUECK("zurueck"),

        /** Der Flug ist vorbei - das Verhalten bis 06.12.2026. */
        ABBRUCH("abbruch");

        private final String schluessel;

        Landung(String schluessel) {
            this.schluessel = schluessel;
        }

        public String schluessel() {
            return schluessel;
        }

        /** Die Landung zu diesem Wort - leer, wenn es sie nicht gibt. */
        public static Optional<Landung> ausSchluessel(String roh) {
            for (Landung landung : values()) {
                if (landung.schluessel.equals(roh)) {
                    return Optional.of(landung);
                }
            }
            return Optional.empty();
        }
    }

    /** Wie lange nach dem Ziel [Nochmal] und [Zurueck] gelten - ab Werk. */
    public static final Duration VORGABE_RUECKWEG = Duration.ofMinutes(10);

    /** Die Grenzen des Rueckwegs - eine Minute bis eine Stunde. */
    public static final Duration KUERZESTER_RUECKWEG = Duration.ofMinutes(1);
    public static final Duration LAENGSTER_RUECKWEG = Duration.ofHours(1);

    /** Werte mit Flug und Rueckweg ab Werk. */
    public Rennwerte(Map<Rennstrecke.Art, Paar> jeArt, Map<String, Paar> jeStrecke,
                     Duration zeitlimit, Pferd pferd) {
        this(jeArt, jeStrecke, zeitlimit, pferd, Flug.VORGABE, VORGABE_RUECKWEG);
    }

    /**
     * Die festen Werte des geliehenen Pferdes - gleich fuer alle, damit nur der Reiter
     * zaehlt [06.12.2026].
     *
     * @param tempo  das Attribut der Bewegung, wie Minecraft es zaehlt (ein Wildpferd hat
     *               0.1125 bis 0.3375)
     * @param sprung die Sprungkraft (0.4 bis 1.0)
     * @param leben  die Lebenspunkte (ein Herz sind 2)
     */
    public record Pferd(double tempo, double sprung, double leben, double eigenBonusJeStufe,
                        double eigenBonusHoechstens) {

        /** Die Grenzen - die eines Wildpferdes, etwas weiter. */
        public static final double TEMPO_VON = 0.1;
        public static final double TEMPO_BIS = 0.5;
        public static final double SPRUNG_VON = 0.4;
        public static final double SPRUNG_BIS = 1.2;
        public static final double LEBEN_VON = 1.0;
        public static final double LEBEN_BIS = 60.0;

        /** Die Grenzen des Bonus fuer das eigene Pferd [C10] - 0 heisst kein Bonus. */
        public static final double BONUS_JE_STUFE_BIS = 0.05;
        public static final double BONUS_HOECHSTENS_BIS = 0.1;

        /** Der Bonus ab Werk: je Tempostufe 0.005, zusammen hoechstens 0.025 (+11 %). */
        public static final double VORGABE_BONUS_JE_STUFE = 0.005;
        public static final double VORGABE_BONUS_HOECHSTENS = 0.025;

        /**
         * Ab Werk: ein gutes, aber kein Spitzenpferd. Sprung 0.45 sind rund 1.35 Bloecke -
         * eine Stufe hinauf, aber nicht ueber den Koppelzaun (1.5) und quer durchs
         * Innenfeld [06.12.2026; 0.7 waren fast drei Bloecke].
         */
        public static final Pferd VORGABE = new Pferd(0.225, 0.45, 20.0,
                VORGABE_BONUS_JE_STUFE, VORGABE_BONUS_HOECHSTENS);

        public Pferd {
            if (!(tempo >= TEMPO_VON && tempo <= TEMPO_BIS)
                    || !(sprung >= SPRUNG_VON && sprung <= SPRUNG_BIS)
                    || !(leben >= LEBEN_VON && leben <= LEBEN_BIS)
                    || !(eigenBonusJeStufe >= 0.0 && eigenBonusJeStufe <= BONUS_JE_STUFE_BIS)
                    || !(eigenBonusHoechstens >= 0.0
                            && eigenBonusHoechstens <= BONUS_HOECHSTENS_BIS)) {
                throw new IllegalArgumentException("Pferdewerte ausserhalb der Grenzen: tempo "
                        + tempo + ", sprung " + sprung + ", leben " + leben + ", bonus "
                        + eigenBonusJeStufe + "/" + eigenBonusHoechstens);
            }
        }

        /** Ein Leihpferd mit dem Bonus ab Werk. */
        public Pferd(double tempo, double sprung, double leben) {
            this(tempo, sprung, leben, VORGABE_BONUS_JE_STUFE, VORGABE_BONUS_HOECHSTENS);
        }
    }

    /** Werte mit dem Pferd ab Werk. */
    public Rennwerte(Map<Rennstrecke.Art, Paar> jeArt, Map<String, Paar> jeStrecke,
                     Duration zeitlimit) {
        this(jeArt, jeStrecke, zeitlimit, Pferd.VORGABE);
    }

    /** So viel Mark darf eine Belohnung hoechstens bringen - eine Schranke gegen Tippfehler. */
    public static final long HOECHSTER_BETRAG = 1_000_000L;

    /** Das kuerzeste Zeitlimit - eine Minute; kuerzer schafft niemand einen Kurs. */
    public static final Duration KUERZESTES_LIMIT = Duration.ofMinutes(1);

    /** Das laengste Zeitlimit - zwei Stunden. */
    public static final Duration LAENGSTES_LIMIT = Duration.ofHours(2);

    /** Das Zeitlimit ab Werk - 20 Minuten. */
    public static final Duration VORGABE_LIMIT = Duration.ofMinutes(20);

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

        /** Ob es ueberhaupt etwas gibt. */
        public boolean leer() {
            return mark == 0L && kosmetik.isEmpty();
        }
    }

    /**
     * Die zwei Belohnungen einer Strecke.
     *
     * @param erstesZiel  der erste Zieleinlauf eines Spielers - einmal je Strecke
     * @param wochenbester die beste Zeit einer Woche - einmal je Strecke und Woche
     */
    public record Paar(Belohnung erstesZiel, Belohnung wochenbester) {

        public Paar {
            if (erstesZiel == null || wochenbester == null) {
                throw new IllegalArgumentException("Eine Strecke braucht beide Belohnungen -"
                        + " keine ist new Belohnung(0)");
            }
        }
    }

    /** Was ohne Datei gilt - gleich der ausgelieferten {@code config.yml}. */
    public static final Rennwerte VORGABE = new Rennwerte(Map.of(
            Rennstrecke.Art.BOOT, new Paar(new Belohnung(500L),
                    new Belohnung(1_500L, Optional.of("titel-hafenkapitaen"))),
            Rennstrecke.Art.LAUF, new Paar(new Belohnung(750L),
                    new Belohnung(1_500L, Optional.of("titel-turmlaeufer"))),
            // Die neuen Strecken [06.12.2026]: Pferderennen, Ringflug, Schiessstand.
            Rennstrecke.Art.PFERD, new Paar(new Belohnung(500L),
                    new Belohnung(1_500L, Optional.of("titel-reiter"))),
            Rennstrecke.Art.FLUG, new Paar(new Belohnung(750L),
                    new Belohnung(1_500L, Optional.of("titel-himmelsstuermer"))),
            Rennstrecke.Art.SCHIESSEN, new Paar(new Belohnung(500L),
                    new Belohnung(1_500L, Optional.of("titel-meisterschuetze")))),
            Map.of(), VORGABE_LIMIT).mitStartgeld(VORGABE_STARTGELD, Map.of());

    public Rennwerte {
        if (flug == null || rueckweg == null || rueckweg.compareTo(KUERZESTER_RUECKWEG) < 0
                || rueckweg.compareTo(LAENGSTER_RUECKWEG) > 0) {
            throw new IllegalArgumentException("Rennwerte ohne Flugwerte oder mit einem"
                    + " Rueckweg ausserhalb von " + KUERZESTER_RUECKWEG + " bis "
                    + LAENGSTER_RUECKWEG + ": " + rueckweg);
        }
        if (jeArt == null || jeStrecke == null || zeitlimit == null || pferd == null) {
            throw new IllegalArgumentException("Rennwerte ohne Belohnungen oder Zeitlimit");
        }
        if (startgeldJeStrecke == null) {
            throw new IllegalArgumentException("Kein Startgeld je Strecke ist Map.of()");
        }
        Map<String, Long> eigenes = new LinkedHashMap<>();
        for (Map.Entry<String, Long> eintrag : startgeldJeStrecke.entrySet()) {
            if (eintrag.getKey() == null || eintrag.getValue() == null) {
                throw new IllegalArgumentException("Ein Startgeld je Strecke ohne Namen oder"
                        + " Betrag");
            }
            pruefeStartgeld(eintrag.getValue());
            eigenes.put(eintrag.getKey(), eintrag.getValue());
        }
        startgeldJeStrecke = Map.copyOf(eigenes);
        pruefeStartgeld(startgeld);
        Map<Rennstrecke.Art, Paar> geprueft = new EnumMap<>(Rennstrecke.Art.class);
        for (Rennstrecke.Art art : Rennstrecke.Art.values()) {
            Paar paar = jeArt.get(art);
            if (paar == null) {
                throw new IllegalArgumentException("Die Art " + art.schluessel() + " hat"
                        + " keine Belohnungen.");
            }
            geprueft.put(art, paar);
        }
        jeArt = Map.copyOf(geprueft);
        Map<String, Paar> strecken = new LinkedHashMap<>();
        for (Map.Entry<String, Paar> eintrag : jeStrecke.entrySet()) {
            if (eintrag.getKey() == null || eintrag.getValue() == null) {
                throw new IllegalArgumentException("Eine Belohnung je Strecke ohne Namen"
                        + " oder ohne Werte");
            }
            strecken.put(eintrag.getKey(), eintrag.getValue());
        }
        jeStrecke = Map.copyOf(strecken);
        if (zeitlimit.compareTo(KUERZESTES_LIMIT) < 0
                || zeitlimit.compareTo(LAENGSTES_LIMIT) > 0) {
            throw new IllegalArgumentException("Das Zeitlimit ist " + zeitlimit + " und liegt"
                    + " nicht zwischen " + KUERZESTES_LIMIT + " und " + LAENGSTES_LIMIT
                    + ".");
        }
    }

    /** Die Belohnungen dieser Strecke - die eigenen, sonst die ihrer Art. */
    public Paar fuer(Rennstrecke strecke) {
        Paar eigene = jeStrecke.get(strecke.schluessel());
        return eigene != null ? eigene : jeArt.get(strecke.art());
    }

    private static void pruefeStartgeld(long betrag) {
        if (betrag < 0L || betrag > HOECHSTER_BETRAG) {
            throw new IllegalArgumentException("Ein Startgeld von " + betrag + " Mark liegt"
                    + " nicht zwischen 0 und " + HOECHSTER_BETRAG + ".");
        }
    }

    /** Was ein Wertungslauf auf dieser Strecke kostet - das eigene, sonst das allgemeine. */
    public long startgeldFuer(Rennstrecke strecke) {
        Long eigenes = startgeldJeStrecke.get(strecke.schluessel());
        return eigenes != null ? eigenes : startgeld;
    }

    /** Dieselben Werte mit anderen Belohnungen fuer diese Art. */
    public Rennwerte mitArt(Rennstrecke.Art art, Paar paar) {
        Map<Rennstrecke.Art, Paar> neu = new EnumMap<>(jeArt);
        neu.put(art, paar);
        return new Rennwerte(neu, jeStrecke, zeitlimit, pferd, flug, rueckweg, startgeld,
                startgeldJeStrecke);
    }

    /** Dieselben Werte mit anderen Belohnungen je Strecke. */
    public Rennwerte mitStrecken(Map<String, Paar> strecken) {
        return new Rennwerte(jeArt, strecken, zeitlimit, pferd, flug, rueckweg, startgeld,
                startgeldJeStrecke);
    }

    /** Dieselben Werte mit anderem Startgeld fuer Wertungslaeufe [07.12.2026, B4]. */
    public Rennwerte mitStartgeld(long allgemein, Map<String, Long> jeStreckeEigenes) {
        return new Rennwerte(jeArt, jeStrecke, zeitlimit, pferd, flug, rueckweg, allgemein,
                jeStreckeEigenes);
    }
}
