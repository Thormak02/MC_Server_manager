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
 */
public record Rennwerte(Map<Rennstrecke.Art, Paar> jeArt, Map<String, Paar> jeStrecke,
                        Duration zeitlimit) {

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
                    new Belohnung(1_500L, Optional.of("titel-turmlaeufer")))),
            Map.of(), VORGABE_LIMIT);

    public Rennwerte {
        if (jeArt == null || jeStrecke == null || zeitlimit == null) {
            throw new IllegalArgumentException("Rennwerte ohne Belohnungen oder Zeitlimit");
        }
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

    /** Dieselben Werte mit anderen Belohnungen fuer diese Art. */
    public Rennwerte mitArt(Rennstrecke.Art art, Paar paar) {
        Map<Rennstrecke.Art, Paar> neu = new EnumMap<>(jeArt);
        neu.put(art, paar);
        return new Rennwerte(neu, jeStrecke, zeitlimit);
    }

    /** Dieselben Werte mit anderen Belohnungen je Strecke. */
    public Rennwerte mitStrecken(Map<String, Paar> strecken) {
        return new Rennwerte(jeArt, strecken, zeitlimit);
    }
}
