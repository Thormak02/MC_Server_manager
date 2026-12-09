package de.freimarken.kern;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Was eine Komfortreise kostet - und die EINE Regel, welche Reise etwas kostet.
 *
 * <p>Entscheidung des Nutzers vom 06.12.2026 (Senke B3, Nachentscheidung Teil 1):
 * {@code /tpa} 200, {@code /tpahere} kostet BEIDE (den Einladenden und den Geholten, je
 * ihren eigenen Preis), {@code /zurueck} 250 - immer, auch mit Ziel Altfurt -,
 * {@code /warp <welt>} je Ziel einstellbar, {@code /warp freistadt <stadt>} 150.
 * <b>Nur der Warp in die Ankunftswelt (Altfurt) kostet nie etwas</b>, und alle Tore und
 * Portale bleiben frei - sie kommen hier gar nicht vorbei, weil nur die Wege aus
 * {@link Weg} einen Preis haben. Man kann also immer umsonst hinkommen.
 *
 * <p>Jede Zahl 0 heisst: dieser Weg ist kostenlos.
 *
 * @param tpa                was {@code /tpa} (die angenommene Anfrage) dem Reisenden kostet
 * @param tpahereEinladender was {@code /tpahere} dem kostet, der einlaedt (und bleibt)
 * @param tpahereGeholter    was {@code /tpahere} dem kostet, der geholt wird (und reist)
 * @param zurueck            was {@code /zurueck} kostet
 * @param warp               was {@code /warp <welt>} kostet, wenn die Welt nicht in
 *                           {@code warpJeZiel} steht
 * @param warpJeZiel         der Preis je Weltname, kleingeschrieben
 * @param freistadt          was {@code /warp freistadt <stadt>} kostet
 * @param heim               was die Reise zum eigenen Heimatpunkt kostet [E1] - auch in
 *                           Altfurt, die Freiheit gilt nur dem Warp in die Ankunftswelt
 * @param spielerwarp        was die Reise zu einem eigenen Warp eines Spielers kostet [E1]
 * @param heimat             die Platzpreise fuer Heimatpunkte und eigene Warps [E1]
 * @param wolkeHeim          was {@code /wolke heim} kostet - wie ein Heimatpunkt, eigener
 *                           Wert [Nutzer 07.12.2026]
 */
public record Reisekostenwerte(long tpa, long tpahereEinladender, long tpahereGeholter,
                               long zurueck, long warp, Map<String, Long> warpJeZiel,
                               long freistadt, long heim, long spielerwarp,
                               Heimatwerte heimat, long wolkeHeim) {

    /** Die Wege, die etwas kosten koennen. Tore, Portale und Meldungen sind keiner. */
    public enum Weg {
        TPA, TPAHERE_EINLADENDER, TPAHERE_GEHOLTER, ZURUECK, WARP_WELT, WARP_FREISTADT, HEIM,
        SPIELERWARP, WOLKE_HEIM
    }

    public static final String PFAD_TPA = "reisekosten.tpa";

    public static final String PFAD_TPAHERE_EINLADENDER = "reisekosten.tpahere-einladender";

    public static final String PFAD_TPAHERE_GEHOLTER = "reisekosten.tpahere-geholter";

    public static final String PFAD_ZURUECK = "reisekosten.zurueck";

    public static final String PFAD_WARP = "reisekosten.warp";

    public static final String PFAD_WARP_JE_ZIEL = "reisekosten.warp-je-ziel";

    public static final String PFAD_FREISTADT = "reisekosten.freistadt";

    public static final String PFAD_HEIM = "reisekosten.heim";

    public static final String PFAD_SPIELERWARP = "reisekosten.spielerwarp";

    public static final String PFAD_WOLKE_HEIM = "reisekosten.wolke-heim";

    public static final long VORGABE_TPA = 200L;

    public static final long VORGABE_TPAHERE = 200L;

    public static final long VORGABE_ZURUECK = 250L;

    public static final long VORGABE_WARP = 250L;

    public static final long VORGABE_FREISTADT = 150L;

    public static final long VORGABE_HEIM = 150L;

    public static final long VORGABE_SPIELERWARP = 200L;

    public static final long VORGABE_WOLKE_HEIM = 150L;

    /** Dieselbe Hausgrenze wie bei den uebrigen Geldwerten. */
    public static final long HOECHSTER_BETRAG = Verdienstwerte.HOECHSTER_TAGESDECKEL;

    public static final Reisekostenwerte VORGABE = new Reisekostenwerte(VORGABE_TPA,
            VORGABE_TPAHERE, VORGABE_TPAHERE, VORGABE_ZURUECK, VORGABE_WARP, Map.of(),
            VORGABE_FREISTADT, VORGABE_HEIM, VORGABE_SPIELERWARP, Heimatwerte.VORGABE,
            VORGABE_WOLKE_HEIM);

    /** Alles frei - fuer eine Reise ohne Kasse und fuer Proben. */
    public static final Reisekostenwerte FREI = new Reisekostenwerte(0L, 0L, 0L, 0L, 0L,
            Map.of(), 0L, 0L, 0L, Heimatwerte.VORGABE, 0L);

    /** Die Fassung vor dem 07.12.2026: {@code /wolke heim} frei. */
    public Reisekostenwerte(long tpa, long tpahereEinladender, long tpahereGeholter,
                            long zurueck, long warp, Map<String, Long> warpJeZiel,
                            long freistadt, long heim, long spielerwarp,
                            Heimatwerte heimat) {
        this(tpa, tpahereEinladender, tpahereGeholter, zurueck, warp, warpJeZiel, freistadt,
                heim, spielerwarp, heimat, 0L);
    }

    /** Die Fassung vor E1: Heimatpunkt und Spielerwarp frei, Platzpreise ab Werk. */
    public Reisekostenwerte(long tpa, long tpahereEinladender, long tpahereGeholter,
                            long zurueck, long warp, Map<String, Long> warpJeZiel,
                            long freistadt) {
        this(tpa, tpahereEinladender, tpahereGeholter, zurueck, warp, warpJeZiel, freistadt,
                0L, 0L, Heimatwerte.VORGABE);
    }

    public Reisekostenwerte {
        for (long betrag : new long[] {tpa, tpahereEinladender, tpahereGeholter, zurueck,
                warp, freistadt, heim, spielerwarp, wolkeHeim}) {
            if (!brauchbarerBetrag(betrag)) {
                throw new IllegalArgumentException("Ein Reisepreis von " + betrag
                        + " - erlaubt sind 0 (kostenlos) bis " + HOECHSTER_BETRAG + ".");
            }
        }
        if (heimat == null) {
            throw new IllegalArgumentException("Ohne Heimatwerte - ab Werk heisst"
                    + " Heimatwerte.VORGABE");
        }
        if (warpJeZiel == null) {
            throw new IllegalArgumentException("Ohne Zieltafel - eine leere ist erlaubt");
        }
        Map<String, Long> klein = new LinkedHashMap<>();
        for (Map.Entry<String, Long> eintrag : warpJeZiel.entrySet()) {
            if (eintrag.getKey() == null || eintrag.getValue() == null
                    || !brauchbarerBetrag(eintrag.getValue())) {
                throw new IllegalArgumentException("Unbrauchbarer Zielpreis: " + eintrag);
            }
            klein.put(eintrag.getKey().trim().toLowerCase(Locale.ROOT), eintrag.getValue());
        }
        // Geordnet und unveraenderlich: Map.copyOf waere ungeordnet, und die Zeile beim
        // Neuladen nennte dieselbe Tafel in wechselnder Folge.
        warpJeZiel = java.util.Collections.unmodifiableMap(klein);
    }

    public static boolean brauchbarerBetrag(long mark) {
        return mark >= 0L && mark <= HOECHSTER_BETRAG;
    }

    /**
     * Was diese Reise kostet - die EINE Stelle dafuer.
     *
     * @param weg           welcher Befehl
     * @param zielwelt      der Name der Zielwelt (bei {@link Weg#WARP_WELT} das Ziel)
     * @param ankunftswelt  {@code reisen.ankunftswelt} - Altfurt; die Reise dorthin per
     *                      {@code /warp} ist immer frei
     * @return der Preis in Mark, 0 heisst kostenlos
     */
    public long preis(Weg weg, String zielwelt, String ankunftswelt) {
        if (weg == null) {
            throw new IllegalArgumentException("Ohne Weg gibt es keinen Preis");
        }
        return switch (weg) {
            case TPA -> tpa;
            case TPAHERE_EINLADENDER -> tpahereEinladender;
            case TPAHERE_GEHOLTER -> tpahereGeholter;
            case ZURUECK -> zurueck;
            case WARP_FREISTADT -> freistadt;
            // Flach und OHNE die Freiheit der Ankunftswelt: Ein Heimatpunkt oder Warp in
            // Altfurt kostet. Frei ist nur /warp altfurt und die Portale.
            case HEIM -> heim;
            case SPIELERWARP -> spielerwarp;
            case WOLKE_HEIM -> wolkeHeim;
            case WARP_WELT -> {
                String ziel = zielwelt == null ? ""
                        : zielwelt.trim().toLowerCase(Locale.ROOT);
                if (ankunftswelt != null && !ankunftswelt.isBlank()
                        && ziel.equals(ankunftswelt.trim().toLowerCase(Locale.ROOT))) {
                    yield 0L;
                }
                yield warpJeZiel.getOrDefault(ziel, warp);
            }
        };
    }
}
