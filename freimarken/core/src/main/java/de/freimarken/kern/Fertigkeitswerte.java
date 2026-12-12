package de.freimarken.kern;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Die Einstellungen der Fertigkeiten [11.12.2026, C39] - gelesen aus {@code fertigkeiten:}.
 * Erfahrung je Spieler UND Grundberuf; sie entsteht nur an der Zaehlstelle des Lohns.
 *
 * @param an           ob Erfahrung waechst und Faehigkeiten wirken (aus = alles ruht, die
 *                     gespeicherte Erfahrung bleibt)
 * @param erfahrung    Erfahrung je gezaehlter Taetigkeit; fehlt eine, gibt sie keine
 * @param basis        Erfahrung fuer Stufe 1
 * @param zuwachs      so viel mehr kostet jede weitere Stufe
 * @param hoechststufe die hoechste Stufe
 * @param berufe       je Grundberuf die Faehigkeiten in der Reihenfolge der Datei
 */
public record Fertigkeitswerte(boolean an, Map<Taetigkeit, Integer> erfahrung, int basis,
                               int zuwachs, int hoechststufe,
                               Map<String, List<Faehigkeit>> berufe) {

    /** Die hoechste einstellbare Stufe. */
    public static final int HOECHSTE_STUFE = 1_000;
    /** Promille: 1000 = immer. */
    public static final int VOLL = 1_000;

    /**
     * Eine Faehigkeit eines Berufs.
     *
     * @param art          die Art
     * @param an           der Abschalter je Faehigkeit
     * @param abStufe      ab dieser Fertigkeitsstufe frei
     * @param startPromille die Chance bei der Freischaltstufe, in Promille
     * @param jeStufePromille so viel mehr je Stufe darueber, in Promille
     * @param hoechstPromille die hoechste Chance, in Promille
     * @param materialien  wofuer sie gilt (Namen wie in der Lohnliste)
     */
    public record Faehigkeit(Fertigkeitsart art, boolean an, int abStufe, int startPromille,
                             int jeStufePromille, int hoechstPromille,
                             List<String> materialien) {
        public Faehigkeit {
            if (art == null || abStufe < 0 || startPromille < 0 || startPromille > VOLL
                    || jeStufePromille < 0 || jeStufePromille > VOLL || hoechstPromille < 0
                    || hoechstPromille > VOLL || materialien == null) {
                throw new IllegalArgumentException("Unbrauchbare Fertigkeit " + art);
            }
            materialien = List.copyOf(materialien);
        }

        /** Die Chance in Promille bei dieser Stufe - 0 unter der Freischaltstufe. */
        public int chance(int stufe) {
            if (stufe < abStufe) {
                return 0;
            }
            long c = (long) startPromille + (long) (stufe - abStufe) * jeStufePromille;
            return (int) Math.min(hoechstPromille, c);
        }
    }

    /** Die Vorgabe - so steht es in der ausgelieferten config.yml. */
    public static final Fertigkeitswerte VORGABE = vorgabe();

    public Fertigkeitswerte {
        if (erfahrung == null || berufe == null) {
            throw new IllegalArgumentException("Ohne Erfahrung und Berufe keine Fertigkeiten");
        }
        if (basis < 1 || zuwachs < 0 || hoechststufe < 1 || hoechststufe > HOECHSTE_STUFE) {
            throw new IllegalArgumentException("Kurve: basis >= 1, zuwachs >= 0, hoechststufe"
                    + " 1.." + HOECHSTE_STUFE);
        }
        for (int menge : erfahrung.values()) {
            if (menge < 0) {
                throw new IllegalArgumentException("Erfahrung je Taetigkeit >= 0");
            }
        }
        Map<Taetigkeit, Integer> e = new EnumMap<>(Taetigkeit.class);
        e.putAll(erfahrung);
        erfahrung = java.util.Collections.unmodifiableMap(e);
        Map<String, List<Faehigkeit>> b = new LinkedHashMap<>();
        berufe.forEach((k, v) -> b.put(k, List.copyOf(v)));
        berufe = java.util.Collections.unmodifiableMap(b);
    }

    private static Fertigkeitswerte vorgabe() {
        Map<Taetigkeit, Integer> e = new EnumMap<>(Taetigkeit.class);
        e.put(Taetigkeit.ABBAUEN, 1);
        e.put(Taetigkeit.ERNTEN, 1);
        e.put(Taetigkeit.FISCHEN, 10);
        e.put(Taetigkeit.TOETEN, 5);
        e.put(Taetigkeit.ZUECHTEN, 3);
        e.put(Taetigkeit.SETZEN, 1);
        Map<String, List<Faehigkeit>> b = new LinkedHashMap<>();
        b.put("bergmann", List.of(doppelt(List.of("coal_ore", "deepslate_coal_ore",
                "iron_ore", "deepslate_iron_ore", "copper_ore", "deepslate_copper_ore",
                "gold_ore", "deepslate_gold_ore", "redstone_ore", "deepslate_redstone_ore",
                "lapis_ore", "deepslate_lapis_ore", "diamond_ore", "deepslate_diamond_ore",
                "emerald_ore", "deepslate_emerald_ore", "nether_gold_ore",
                "nether_quartz_ore"))));
        b.put("holzfaeller", List.of(doppelt(List.of("oak_log", "spruce_log", "birch_log",
                "jungle_log", "acacia_log", "dark_oak_log", "mangrove_log",
                "cherry_log"))));
        b.put("bauer", List.of(doppelt(List.of("wheat", "carrots", "potatoes", "beetroots",
                "melon", "pumpkin"))));
        b.put("fischer", List.of(doppelt(List.of("cod", "salmon", "tropical_fish",
                "pufferfish"))));
        b.put("jaeger", List.of());
        b.put("baumeister", List.of());
        return new Fertigkeitswerte(true, e, 100, 50, 100, b);
    }

    private static Faehigkeit doppelt(List<String> materialien) {
        return new Faehigkeit(Fertigkeitsart.DOPPELTER_ERTRAG, true, 1, 10, 5, 500,
                materialien);
    }

    /** Die Erfahrung fuer eine gezaehlte Taetigkeit - 0, wenn sie keine gibt. */
    public int erfahrungFuer(Taetigkeit taetigkeit) {
        return erfahrung.getOrDefault(taetigkeit, 0);
    }

    /** Die Erfahrung, die Stufe {@code stufe} insgesamt verlangt (Stufe 0 = 0). */
    public long erfahrungBis(int stufe) {
        if (stufe <= 0) {
            return 0L;
        }
        long s = stufe;
        return s * basis + (long) zuwachs * s * (s - 1) / 2L;
    }

    /** Die Kurve allein [J42] - so steht sie in der Tabelle fertigkeit_kurve. */
    public Fertigkeitsablage.Kurve kurve() {
        return new Fertigkeitsablage.Kurve(basis, zuwachs, hoechststufe);
    }

    /** Die Stufe zu einer Erfahrung - 0 bis {@link #hoechststufe}. */
    public int stufe(long erfahrung) {
        int stufe = 0;
        while (stufe < hoechststufe && erfahrungBis(stufe + 1) <= erfahrung) {
            stufe++;
        }
        return stufe;
    }

    /** Die Faehigkeiten eines Grundberufs - leer, wenn er keine hat. */
    public List<Faehigkeit> faehigkeiten(String beruf) {
        return berufe.getOrDefault(beruf, List.of());
    }

    /**
     * Die Faehigkeit, die bei dieser Stufe an dieser Taetigkeit und diesem Material wirkt -
     * die erste der Liste; leer, wenn die Fertigkeiten aus sind oder keine passt.
     */
    public Optional<Faehigkeit> wirkende(String beruf, int stufe, Taetigkeit taetigkeit,
                                         String material) {
        if (!an) {
            return Optional.empty();
        }
        for (Faehigkeit f : faehigkeiten(beruf)) {
            if (f.an() && stufe >= f.abStufe() && f.art().wirktBei(taetigkeit)
                    && f.materialien().contains(material)) {
                return Optional.of(f);
            }
        }
        return Optional.empty();
    }

    /** Die naechste noch nicht freie Faehigkeit dieses Berufs - leer, wenn keine mehr. */
    public Optional<Faehigkeit> naechste(String beruf, int stufe) {
        Faehigkeit beste = null;
        for (Faehigkeit f : faehigkeiten(beruf)) {
            if (f.an() && f.abStufe() > stufe && (beste == null || f.abStufe() < beste.abStufe())) {
                beste = f;
            }
        }
        return Optional.ofNullable(beste);
    }
}
