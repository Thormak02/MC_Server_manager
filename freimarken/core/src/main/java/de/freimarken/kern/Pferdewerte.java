package de.freimarken.kern;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Die Zahlen des Stalls [08.12.2026, Teil 7 D5, C3] - Abschnitt {@code stall:} der config.
 *
 * <p><b>EINE Rechnung fuer die Wirkung:</b> {@link #werteFuer} legt jede Eigenschaft linear
 * zwischen {@code stufe-0} und {@code stufe-5} und kappt am Wildpferd
 * ({@link #WILD_TEMPO}, {@link #WILD_SPRUNG}, {@link #WILD_LEBEN}) - ein eigenes Pferd ist
 * nie besser als das beste wilde. Die Kappung steht hier und nur hier.
 *
 * <p><b>Preise:</b> Die k-te Stufe kostet {@code stufenpreis * 2^(k-1)}; Ruestungen,
 * Felle und Abzeichen sind LISTEN aus der Datei (Reihenfolge bleibt). Der erste Name ist
 * frei, jeder weitere kostet {@code umbenennen}. Der Tierarzt ({@code grund + je-stufe *
 * Stufensumme}) wird schon gerechnet, wirkt aber erst mit C4.
 */
public record Pferdewerte(boolean an, long kaufpreis, int stufenHoechstens,
                          Wirkung stufe0, Wirkung stufe5,
                          Map<Pferdestand.Eigenschaft, Long> stufenpreis,
                          Map<String, Long> ruestung, List<String> felle,
                          List<String> abzeichen, long tierarztGrund, long tierarztJeStufe,
                          long umbenennen, int reichweite) {

    /** Hoechstes Tempo eines Wildpferdes (Attribut movement_speed). */
    public static final double WILD_TEMPO = 0.3375;

    /** Hoechste Sprungkraft eines Wildpferdes (Attribut jump_strength). */
    public static final double WILD_SPRUNG = 1.0;

    /** Hoechstes Leben eines Wildpferdes (Attribut max_health). */
    public static final double WILD_LEBEN = 30.0;

    /** Die Attributwerte eines Pferdes. */
    public record Wirkung(double tempo, double sprung, double leben) {
    }

    /** Die Vorgabe - dieselben Zahlen wie {@code stall:} in der config.yml des Jars. */
    public static final Pferdewerte VORGABE = vorgabe();

    public Pferdewerte {
        if (kaufpreis < 0 || tierarztGrund < 0 || tierarztJeStufe < 0 || umbenennen < 0) {
            throw new IllegalArgumentException("Ein Stallpreis ist negativ");
        }
        if (stufenHoechstens < 0 || stufenHoechstens > Pferdestand.HOECHSTE_STUFE) {
            throw new IllegalArgumentException("stufen-hoechstens ausserhalb 0.."
                    + Pferdestand.HOECHSTE_STUFE + ": " + stufenHoechstens);
        }
        if (stufe0 == null || stufe5 == null || stufenpreis == null || ruestung == null
                || felle == null || abzeichen == null) {
            throw new IllegalArgumentException("Den Stallwerten fehlt ein Teil");
        }
        for (Pferdestand.Eigenschaft e : Pferdestand.Eigenschaft.values()) {
            Long preis = stufenpreis.get(e);
            if (preis == null || preis < 0) {
                throw new IllegalArgumentException("Kein Stufenpreis fuer " + e.schluessel());
            }
        }
        if (felle.isEmpty() || abzeichen.isEmpty()) {
            throw new IllegalArgumentException("Felle und Abzeichen brauchen je einen Eintrag");
        }
        if (reichweite < 1) {
            throw new IllegalArgumentException("reichweite unter 1: " + reichweite);
        }
        stufenpreis = new EnumMap<>(stufenpreis);
        ruestung = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(ruestung));
        felle = List.copyOf(felle);
        abzeichen = List.copyOf(abzeichen);
    }

    /** Die Wirkung eines Standes - linear zwischen Stufe 0 und 5, gekappt am Wildpferd. */
    public Wirkung werteFuer(Pferdestand stand) {
        return new Wirkung(
                Math.min(WILD_TEMPO, zwischen(stufe0.tempo(), stufe5.tempo(), stand.tempo())),
                Math.min(WILD_SPRUNG, zwischen(stufe0.sprung(), stufe5.sprung(),
                        stand.sprung())),
                Math.min(WILD_LEBEN, zwischen(stufe0.leben(), stufe5.leben(), stand.leben())));
    }

    private static double zwischen(double unten, double oben, int stufe) {
        return unten + (oben - unten) * stufe / Pferdestand.HOECHSTE_STUFE;
    }

    /**
     * Was die k-te Stufe dieser Eigenschaft kostet ({@code k} ab 1) - {@code -1}, wenn es
     * sie nicht gibt (unter 1 oder ueber {@code stufen-hoechstens}).
     */
    public long stufenpreis(Pferdestand.Eigenschaft eigenschaft, int k) {
        if (k < 1 || k > stufenHoechstens) {
            return -1L;
        }
        return Math.multiplyExact(stufenpreis.get(eigenschaft), 1L << (k - 1));
    }

    /** Was diese Ruestung kostet - {@code -1} fuer eine unbekannte. */
    public long ruestungspreis(String art) {
        Long preis = art == null ? null : ruestung.get(art);
        return preis == null ? -1L : preis;
    }

    /** Was der Name kostet: der erste ist frei. */
    public long namenspreis(Pferdestand stand) {
        return stand.umbenannt() == 0 ? 0L : umbenennen;
    }

    /** Was der Tierarzt kostet - wirkt erst mit C4. */
    public long tierarzt(Pferdestand stand) {
        return tierarztGrund + tierarztJeStufe * (stand.tempo() + stand.sprung()
                + stand.leben());
    }

    /**
     * Das Pferd auf der Rennbahn [C10, D5]: immer ein frisches Leihpferd, mit Fell und
     * Abzeichen des eigenen.
     *
     * @param stufe die Tempostufe des eigenen Pferdes - 0 ohne Pferd oder verletzt
     * @param fell  {@code null}, wenn das Leihpferd sein eigenes Fell behaelt
     */
    public record Rennpferd(Rennwerte.Pferd werte, int stufe, String fell, String abzeichen) {
    }

    /**
     * DIE EINE Rechnung des Rennpferdes [C10]: tempo = Leihtempo + min(Tempostufe *
     * eigen-bonus-je-stufe, eigen-bonus-hoechstens), hoechstens {@link Rennwerte.Pferd#TEMPO_BIS};
     * Sprung und Leben IMMER die des Leihpferdes. Kein oder ein verletztes Pferd: die
     * Leihwerte und Stufe 0.
     */
    public static Rennpferd rennpferd(Rennwerte.Pferd leih, Pferdestand stand) {
        if (stand == null || stand.istVerletzt()) {
            return new Rennpferd(leih, 0, null, null);
        }
        int stufe = stand.tempo();
        double bonus = Math.min(stufe * leih.eigenBonusJeStufe(), leih.eigenBonusHoechstens());
        double tempo = Math.min(Rennwerte.Pferd.TEMPO_BIS, leih.tempo() + Math.max(0.0, bonus));
        return new Rennpferd(new Rennwerte.Pferd(tempo, leih.sprung(), leih.leben(),
                leih.eigenBonusJeStufe(), leih.eigenBonusHoechstens()), stufe, stand.fell(),
                stand.abzeichen());
    }

    private static Pferdewerte vorgabe() {
        Map<Pferdestand.Eigenschaft, Long> stufen = new EnumMap<>(Pferdestand.Eigenschaft.class);
        stufen.put(Pferdestand.Eigenschaft.TEMPO, 4000L);
        stufen.put(Pferdestand.Eigenschaft.SPRUNG, 3000L);
        stufen.put(Pferdestand.Eigenschaft.LEBEN, 2000L);
        Map<String, Long> ruestungen = new LinkedHashMap<>();
        ruestungen.put("leather_horse_armor", 2000L);
        ruestungen.put("iron_horse_armor", 6000L);
        ruestungen.put("golden_horse_armor", 10000L);
        ruestungen.put("diamond_horse_armor", 25000L);
        return new Pferdewerte(true, 10000L, 5, new Wirkung(0.225, 0.5, 20.0),
                new Wirkung(WILD_TEMPO, WILD_SPRUNG, WILD_LEBEN), stufen, ruestungen,
                List.of("white", "creamy", "chestnut", "brown", "black", "gray", "dark_brown"),
                List.of("none", "white", "white_field", "white_dots", "black_dots"),
                1000L, 400L, 2500L, 6);
    }
}
