package de.freimarken.paper;

import de.freimarken.kern.Weltregel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Der Leser von {@code weltschutz} [13.12.2026, R49 Bahn B]: der Besitzschutz der
 * Weltwache und die Spielregeln je Welt.
 *
 * <p>Als Namen und nicht als Bukkit-Werte, wie {@link Stadtfrieden.Werte}: So ist der
 * Leser ohne Server zu pruefen. Die Spielregeln selbst loest erst das Schreiben in die
 * Welt auf ({@code Registry.GAME_RULE}) - ein unbekannter Name wird dort beklagt.
 *
 * <p>Fehlt der Abschnitt (oder eine Haelfte) in der Datei, gilt die Vorgabe aus dem Jar -
 * ausdruecklich ueber {@code getDefaults()}: {@code getConfigurationSection} legte sonst
 * einen LEEREN Abschnitt an, und die Vorgabe der Spielregeln fiele stumm weg (dieselbe
 * Falle wie bei {@code frieden.spielregeln}).
 */
final class Weltschutzliste {

    static final String PFAD = "weltschutz";
    static final String PFAD_BESITZ = PFAD + ".besitz";
    static final String PFAD_SPIELREGELN = PFAD + ".spielregeln";
    static final String PFAD_WESEN_FREI = PFAD + ".wesen-frei";

    /** Die Wesen, die ab Werk auch im Besitz Bloecke aendern duerfen (Zucht). */
    static final Set<String> WESEN_FREI_VORGABE = Set.of("turtle", "frog", "bee", "sniffer");

    /**
     * Was gilt.
     *
     * @param besitz      welche weltweiten Regeln Besitz schuetzen
     * @param spielregeln je Weltname (kurz) die Spielregeln, Name -> Wert, in Dateireihenfolge
     * @param wesenFrei   Wesensarten (klein, wie {@code turtle}), deren Blockaenderung auch im
     *                    Besitz frei ist
     */
    record Werte(Set<Weltregel> besitz, Map<String, Map<String, Object>> spielregeln,
                 Set<String> wesenFrei) {

        /** Ohne Datei: Besitzschutz fuer alle drei, keine Spielregeln, Zucht frei. */
        static final Werte VORGABE = new Werte(
                EnumSet.of(Weltregel.EXPLOSION, Weltregel.FEUER, Weltregel.WESEN), Map.of(),
                WESEN_FREI_VORGABE);

        Werte {
            EnumSet<Weltregel> kopie = EnumSet.noneOf(Weltregel.class);
            kopie.addAll(besitz);
            besitz = Collections.unmodifiableSet(kopie);
            wesenFrei = Collections.unmodifiableSet(new java.util.TreeSet<>(wesenFrei));
            Map<String, Map<String, Object>> sauber = new LinkedHashMap<>();
            spielregeln.forEach((welt, regeln) -> sauber.put(welt,
                    Collections.unmodifiableMap(new LinkedHashMap<>(regeln))));
            spielregeln = Collections.unmodifiableMap(sauber);
        }

        /** Die Regeln wie in der Datei, fuer Bericht und Neuladezeile. */
        String besitzText() {
            List<String> namen = new ArrayList<>();
            for (Weltregel regel : besitz) {
                namen.add(regel.schluessel());
            }
            return "[" + String.join(", ", namen) + "]";
        }
    }

    /** Die Werte und was beim Lesen beklagt wurde. */
    record Ergebnis(Werte werte, List<String> klagen) {
    }

    private Weltschutzliste() {
    }

    /**
     * Liest {@code weltschutz}.
     *
     * @param datei     die ganze config.yml (mit der Jar-Vorgabe als Defaults)
     * @param weltnamen die kurzen Namen aus {@code welten:} - leer heisst: nicht pruefen
     */
    static Ergebnis aus(ConfigurationSection datei, Set<String> weltnamen) {
        List<String> klagen = new ArrayList<>();
        if (datei == null) {
            return new Ergebnis(Werte.VORGABE, List.of());
        }
        EnumSet<Weltregel> besitz = EnumSet.noneOf(Weltregel.class);
        for (String name : datei.getStringList(PFAD_BESITZ)) {
            Weltregel regel = Weltregel.ausSchluessel(name);
            if (regel == null) {
                klagen.add("config.yml " + PFAD_BESITZ + ": unbekannte Regel \"" + name
                        + "\" - sie wirkt nicht. Erlaubt: explosion, feuer, wesen.");
            } else if (!regel.giltWeltweit()) {
                klagen.add("config.yml " + PFAD_BESITZ + ": \"" + name + "\" ist eine"
                        + " Grenzregel - sie schuetzt Besitz unter weltregeln schon von"
                        + " selbst und wirkt hier nicht.");
            } else {
                besitz.add(regel);
            }
        }
        java.util.TreeSet<String> wesenFrei = new java.util.TreeSet<>();
        for (String name : datei.getStringList(PFAD_WESEN_FREI)) {
            String klein = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
            if (istWesensart(klein)) {
                wesenFrei.add(klein);
            } else {
                klagen.add("config.yml " + PFAD_WESEN_FREI + ": unbekanntes Wesen \"" + name
                        + "\" - es wirkt nicht. Erwartet: Namen wie turtle, frog, bee.");
            }
        }
        ConfigurationSection spiel = abschnitt(datei, PFAD_SPIELREGELN);
        Map<String, Map<String, Object>> spielregeln = new LinkedHashMap<>();
        if (spiel != null) {
            for (String welt : spiel.getKeys(false)) {
                String name = welt.trim().toLowerCase(Locale.ROOT);
                if (!weltnamen.isEmpty() && !weltnamen.contains(name)) {
                    klagen.add("config.yml " + PFAD_SPIELREGELN + "." + welt + ": diese Welt"
                            + " steht nicht unter welten: - ihre Spielregeln werden nicht"
                            + " geschrieben.");
                    continue;
                }
                ConfigurationSection regeln = spiel.getConfigurationSection(welt);
                if (regeln == null) {
                    klagen.add("config.yml " + PFAD_SPIELREGELN + "." + welt + ": erwartet"
                            + " wird je Spielregel eine Zeile (name: wert).");
                    continue;
                }
                Map<String, Object> eintrag = new LinkedHashMap<>();
                for (String regel : regeln.getKeys(false)) {
                    Object wert = regeln.get(regel);
                    if (wert instanceof Boolean || wert instanceof Number) {
                        eintrag.put(regel.trim().toLowerCase(Locale.ROOT), wert);
                    } else {
                        klagen.add("config.yml " + PFAD_SPIELREGELN + "." + welt + "."
                                + regel + ": \"" + wert + "\" ist weder true/false noch"
                                + " eine Zahl - nicht geschrieben.");
                    }
                }
                spielregeln.put(name, eintrag);
            }
        }
        return new Ergebnis(new Werte(besitz, spielregeln, wesenFrei), List.copyOf(klagen));
    }

    /** Ein Name aus {@code EntityType} (klein geschrieben, wie in der Datei)? */
    private static boolean istWesensart(String klein) {
        if (klein.isEmpty()) {
            return false;
        }
        try {
            org.bukkit.entity.EntityType.valueOf(klein.toUpperCase(Locale.ROOT));
            return true;
        } catch (IllegalArgumentException unbekannt) {
            return false;
        }
    }

    /** Der Abschnitt aus der Datei, sonst aus der Jar-Vorgabe - nie ein angelegter leerer. */
    private static ConfigurationSection abschnitt(ConfigurationSection datei, String pfad) {
        // isSet und nicht isConfigurationSection: Jenes saehe die Vorgabe, und
        // getConfigurationSection legte fuer sie einen leeren Abschnitt an.
        if (datei.isSet(pfad)) {
            return datei.getConfigurationSection(pfad);
        }
        if (datei.getRoot() == null || datei.getRoot().getDefaults() == null) {
            return null;
        }
        return datei.getRoot().getDefaults().getConfigurationSection(pfad);
    }

    /**
     * Die Zeilen der Antwort auf das Neuladen: was sich geaendert hat (leer = nichts).
     * Die Spielregeln schreibt das Plugin nur bei einer Aenderung neu.
     */
    static List<String> neuladezeilen(Werte alt, Werte neu) {
        List<String> zeilen = new ArrayList<>();
        if (!neu.besitz().equals(alt.besitz())) {
            zeilen.add(PFAD_BESITZ + ": " + alt.besitzText() + " -> " + neu.besitzText());
        }
        if (!neu.wesenFrei().equals(alt.wesenFrei())) {
            zeilen.add(PFAD_WESEN_FREI + ": " + alt.wesenFrei() + " -> " + neu.wesenFrei());
        }
        if (!neu.spielregeln().equals(alt.spielregeln())) {
            zeilen.add(PFAD_SPIELREGELN + ": " + alt.spielregeln() + " -> "
                    + neu.spielregeln() + " (in die Welten geschrieben)");
        }
        return zeilen;
    }

    /** Die Zeilen fuer Start- und Neuladebericht. */
    static List<String> bericht(Werte werte, List<String> geschrieben) {
        List<String> zeilen = new ArrayList<>();
        zeilen.add("Weltschutz: Besitz (Einheiten und Hochwald-Sicherungen) gegen "
                + (werte.besitz().isEmpty() ? "nichts - weltschutz.besitz ist leer"
                        : werte.besitzText()) + "; Spielregeln je Welt: "
                + (geschrieben.isEmpty() ? "keine" : String.join("; ", geschrieben)) + ".");
        return zeilen;
    }
}
