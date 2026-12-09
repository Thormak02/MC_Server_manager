package de.freimarken.kern;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Die Faehigkeiten der Berufsstufen [08.12.2026, E2, J2] aus {@code berufsstufen:} der
 * config.yml - Teil der {@link Berufsstufenwerte}, also neuladbar wie sie.
 *
 * @param zuordnung     je GRUNDBERUF: Stufe -&gt; Art; eine Art hoechstens einmal
 * @param werkzeug      je Grundberuf die Materialmuster, mit denen die Geste ausloest
 *                      ({@code *_pickaxe}, {@code fishing_rod}, {@code leer})
 * @param nurLinks      Berufe, deren Werkzeug den Rechtsklick selbst braucht (Angel, Bogen):
 *                      dort ist Stufe 1 Schleichen+Links, Stufe 2 zweimal binnen einer Sekunde
 * @param einstellungen je Art Dauer, Abklingzeit, Zahlen und Liste; fehlt eine, gilt die
 *                      Vorgabe der Art
 */
public record Faehigkeitswerte(Map<String, Map<Integer, Faehigkeitsart>> zuordnung,
                               Map<String, List<String>> werkzeug, Set<String> nurLinks,
                               Map<Faehigkeitsart, Einstellung> einstellungen) {

    public static final String PFAD_ZUORDNUNG = "berufsstufen.faehigkeiten";
    public static final String PFAD_WERKZEUG = "berufsstufen.werkzeug";
    public static final String PFAD_NUR_LINKS = "berufsstufen.nur-links";
    public static final String PFAD_WERTE = "berufsstufen.werte";

    /**
     * Die Werte einer Art.
     *
     * @param dauer        Wirkdauer in Sekunden (1 bis {@link Faehigkeitsart#HOECHSTE_DAUER});
     *                     0 nur fuer {@link Faehigkeitsart#sofort()} - der Leser haelt das
     * @param abklingzeit  Sekunden bis zur naechsten Nutzung, ab der Aktivierung; 0 = keine
     * @param zahlen       die Zahlen der Art ({@link Faehigkeitsart#zahlen()}), alle da
     * @param liste        die Materialliste der Art (leer, wenn sie keine hat)
     * @param imWettbewerb nur fuer Angel-Arten: ob sie waehrend eines Angelwettbewerbs fuer
     *                     dessen Teilnehmer wirken
     * @param welten       die Welten (Namen der config.yml), in denen die Art wirkt - LEER
     *                     heisst: die ganze Rahmenmenge. Die Liste verengt nur, sie oeffnet
     *                     nie eine Welt, die der Rahmen sperrt
     * @param tabelle      die Gewichtstabelle der Art ({@link Faehigkeitsart#tabellenname()},
     *                     Name -&gt; Gewicht) - leer, wenn sie keine hat
     */
    public record Einstellung(int dauer, int abklingzeit, Map<String, Integer> zahlen,
                              List<String> liste, boolean imWettbewerb, Set<String> welten,
                              Map<String, Integer> tabelle) {
        public Einstellung {
            if (dauer < 0 || dauer > Faehigkeitsart.HOECHSTE_DAUER || abklingzeit < 0
                    || abklingzeit > Faehigkeitsart.HOECHSTE_ABKLINGZEIT || zahlen == null
                    || liste == null || welten == null || tabelle == null) {
                throw new IllegalArgumentException("Unbrauchbare Einstellung " + dauer + "/"
                        + abklingzeit);
            }
            zahlen = java.util.Collections.unmodifiableMap(new TreeMap<>(zahlen));
            liste = List.copyOf(liste);
            welten = java.util.Collections.unmodifiableSet(new TreeSet<>(welten));
            tabelle = java.util.Collections.unmodifiableMap(new TreeMap<>(tabelle));
        }

        /** Ohne Gewichtstabelle. */
        public Einstellung(int dauer, int abklingzeit, Map<String, Integer> zahlen,
                           List<String> liste, boolean imWettbewerb, Set<String> welten) {
            this(dauer, abklingzeit, zahlen, liste, imWettbewerb, welten, Map.of());
        }

        /**
         * Die Weltliste, die NIRGENDS gilt: Eine Liste stand in der Datei, aber keiner ihrer
         * Namen ist eine Welt. Leer hiesse "die ganze Rahmenmenge" - ein Tippfehler oeffnete
         * die Art ueberall. Das Zeichen {@code !} kommt in keinem Weltnamen vor.
         */
        public static final Set<String> NIRGENDS = Set.of("!nirgends");

        /** Ohne eigene Weltliste - es gilt die Rahmenmenge. */
        public Einstellung(int dauer, int abklingzeit, Map<String, Integer> zahlen,
                           List<String> liste, boolean imWettbewerb) {
            this(dauer, abklingzeit, zahlen, liste, imWettbewerb, Set.of());
        }

        /** Ob die Art in dieser Welt (Name der config.yml) wirken darf - nur die Liste. */
        public boolean wirktIn(String welt) {
            return welten.isEmpty() || (welt != null && welten.contains(welt));
        }

        /** Eine Zahl der Art - wirft bei einem Namen, den die Art nicht kennt. */
        public int zahl(String name) {
            Integer z = zahlen.get(name);
            if (z == null) {
                throw new IllegalArgumentException("Keine Zahl " + name);
            }
            return z;
        }

        /** Die Vorgabe einer Art. */
        public static Einstellung vorgabe(Faehigkeitsart art) {
            Map<String, Integer> z = new LinkedHashMap<>();
            art.zahlen().forEach(x -> z.put(x.name(), x.vorgabe()));
            return new Einstellung(art.vorgabeDauer(), art.vorgabeAbklingzeit(), z,
                    art.vorgabeListe(), false, art.vorgabeWelten(), art.vorgabeTabelle());
        }
    }

    /** Wo eine Art haengt: Grundberuf und Stufe. */
    public record Stelle(String beruf, int stufe) {
    }

    /** Die Vorgabe - so steht es in der ausgelieferten config.yml. */
    public static final Faehigkeitswerte VORGABE = new Faehigkeitswerte(
            vorgabeZuordnung(),
            Map.of("bergmann", List.of("*_pickaxe"), "holzfaeller", List.of("*_axe"),
                    "bauer", List.of("*_hoe"), "fischer", List.of("fishing_rod"),
                    "jaeger", List.of("*_sword", "bow", "crossbow", "*_spear"),
                    "baumeister", List.of("leer")),
            Set.of("fischer", "jaeger"),
            vorgabeEinstellungen());

    private static Map<String, Map<Integer, Faehigkeitsart>> vorgabeZuordnung() {
        Map<String, Map<Integer, Faehigkeitsart>> z = new TreeMap<>();
        z.put("bergmann", Map.of(1, Faehigkeitsart.ERZSPUERSINN, 2, Faehigkeitsart.ADERABBAU,
                3, Faehigkeitsart.GRUBENLICHT));
        z.put("holzfaeller", Map.of(1, Faehigkeitsart.GANZER_STAMM,
                2, Faehigkeitsart.NACHPFLANZEN, 3, Faehigkeitsart.KRAFTSCHLAG));
        z.put("bauer", Map.of(1, Faehigkeitsart.ERNTESICHEL, 2, Faehigkeitsart.GIESSKANNE,
                3, Faehigkeitsart.ERNTESEGEN));
        z.put("fischer", Map.of(1, Faehigkeitsart.GLUECKSKOEDER, 2, Faehigkeitsart.SCHNELLBISS,
                3, Faehigkeitsart.TIEFSEEFANG));
        z.put("jaeger", Map.of(1, Faehigkeitsart.FAEHRTE, 2, Faehigkeitsart.SAUBERE_BEUTE,
                3, Faehigkeitsart.LOCKRUF));
        z.put("baumeister", Map.of(1, Faehigkeitsart.GERUEST, 2, Faehigkeitsart.MESSBAND,
                3, Faehigkeitsart.FELDWERKBANK));
        return z;
    }

    private static Map<Faehigkeitsart, Einstellung> vorgabeEinstellungen() {
        Map<Faehigkeitsart, Einstellung> e = new EnumMap<>(Faehigkeitsart.class);
        for (Faehigkeitsart a : Faehigkeitsart.values()) {
            e.put(a, Einstellung.vorgabe(a));
        }
        return e;
    }

    public Faehigkeitswerte {
        if (zuordnung == null || werkzeug == null || nurLinks == null || einstellungen == null) {
            throw new IllegalArgumentException("Faehigkeitswerte ohne Teil - leer heisst Map.of()");
        }
        Map<String, Map<Integer, Faehigkeitsart>> z = new TreeMap<>();
        Set<Faehigkeitsart> gesehen = java.util.EnumSet.noneOf(Faehigkeitsart.class);
        zuordnung.forEach((beruf, stufen) -> {
            Map<Integer, Faehigkeitsart> je = new TreeMap<>(stufen);
            for (Faehigkeitsart a : je.values()) {
                if (!gesehen.add(a)) {
                    throw new IllegalArgumentException("Faehigkeit " + a.schluessel()
                            + " haengt an zwei Stellen");
                }
            }
            z.put(beruf, java.util.Collections.unmodifiableMap(je));
        });
        zuordnung = java.util.Collections.unmodifiableMap(z);
        werkzeug = Map.copyOf(werkzeug);
        nurLinks = Set.copyOf(new TreeSet<>(nurLinks));
        Map<Faehigkeitsart, Einstellung> e = new EnumMap<>(Faehigkeitsart.class);
        e.putAll(einstellungen);
        einstellungen = java.util.Collections.unmodifiableMap(e);
    }

    /** Die Art an Beruf und Stufe - oder {@code null}. */
    public Faehigkeitsart art(String beruf, int stufe) {
        Map<Integer, Faehigkeitsart> je = zuordnung.get(beruf);
        return je == null ? null : je.get(stufe);
    }

    /** Wo eine Art haengt - leer, wenn sie keinem Beruf zugeordnet ist. */
    public Optional<Stelle> stelle(Faehigkeitsart art) {
        for (Map.Entry<String, Map<Integer, Faehigkeitsart>> b : zuordnung.entrySet()) {
            for (Map.Entry<Integer, Faehigkeitsart> s : b.getValue().entrySet()) {
                if (s.getValue() == art) {
                    return Optional.of(new Stelle(b.getKey(), s.getKey()));
                }
            }
        }
        return Optional.empty();
    }

    /** Die Werte einer Art; fehlt sie, die Vorgabe. */
    public Einstellung einstellung(Faehigkeitsart art) {
        Einstellung e = einstellungen.get(art);
        return e == null ? Einstellung.vorgabe(art) : e;
    }

    /**
     * Ob das Material in der Hand (klein, {@code air} fuer leer) ein Werkzeug dieses Berufs
     * ist. Ein Muster ist ein Name, {@code leer}, oder ein Name mit {@code *} am Anfang oder
     * Ende.
     */
    public boolean passtWerkzeug(String beruf, String material) {
        List<String> muster = werkzeug.get(beruf);
        if (muster == null || material == null) {
            return false;
        }
        String m = material.toLowerCase(Locale.ROOT);
        for (String x : muster) {
            if (passt(x, m)) {
                return true;
            }
        }
        return false;
    }

    /** Ob das Material (klein) eines der Muster trifft - dieselbe Mustersprache. */
    public static boolean passtMuster(List<String> muster, String material) {
        if (muster == null || material == null) {
            return false;
        }
        String m = material.toLowerCase(Locale.ROOT);
        for (String x : muster) {
            if (passt(x, m)) {
                return true;
            }
        }
        return false;
    }

    static boolean passt(String muster, String material) {
        if (muster.equals("leer")) {
            return material.equals("air");
        }
        if (muster.startsWith("*")) {
            return material.endsWith(muster.substring(1));
        }
        if (muster.endsWith("*")) {
            return material.startsWith(muster.substring(0, muster.length() - 1));
        }
        return material.equals(muster);
    }
}
