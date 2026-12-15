package de.freimarken.kern;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * DIE WERTE DES ENTSTEHENS [13.12.2026, R49 Bahn D] - was Farmen speist, entsteht nicht.
 *
 * <p>Gelesen aus {@code farmschutz.entstehen}, {@code farmschutz.spawner},
 * und {@code farmschutz.waerter}; die Entscheidungen stehen hier, ohne Server pruefbar.
 * Die FARMGEBIETE liest NUR der Farmschutzleser ({@link Farmschutzwerte#farmgebiete()}) - ein
 * Datentyp, ein Leser fuer alle. Ob eine REGEL in einer Welt gilt, fragt die Wache die
 * Fassade des Farmschutzes - diese Klasse kennt nur die Zahlen und Namen.
 *
 * <p>Alles ist aus der Datei einstellbar: die Gruende samt Arten, der Boden, der Vorrat
 * der Spawner und die Kreischer-Ruhe.
 *
 * @param gruende         Spawngrund (klein) auf die gesperrten Arten (klein, ohne
 *                        Namensraum); eine LEERE Artenliste heisst "alle Arten"
 * @param bodenGruende    die Gruende, bei denen auf gebautem Boden nichts entsteht
 * @param bodenKategorien die Spawnkategorien (klein), die der Boden trifft
 * @param vorrat          so viele Wesen gibt ein natuerlicher Spawner
 * @param ruheMinuten     so lange erwacht nach dem Tod eines Waerters keiner
 * @param ruheUmkreis     im Umkreis (Bloecke, waagerecht) gilt die Ruhe
 */
public record Farmentstehwerte(Map<String, Set<String>> gruende, Set<String> bodenGruende,
        Set<String> bodenKategorien, int vorrat, int ruheMinuten, int ruheUmkreis) {

    /** Was das Plugin selbst setzt (Figuren, Statuen, Pferde) - wird NIE gesperrt. */
    public static final String GRUND_PLUGIN = "custom";

    public static final int HOECHSTER_VORRAT = 10000;
    public static final int HOECHSTE_RUHE_MINUTEN = 1440;
    public static final int HOECHSTER_UMKREIS = 2000;

    /** Die Werte ohne jede Zeile in der Datei - dieselben wie die ausgelieferte. */
    public static final Farmentstehwerte VORGABE = vorgabe();

    private static Farmentstehwerte vorgabe() {
        Map<String, Set<String>> gruende = new LinkedHashMap<>();
        gruende.put("village_defense", Set.of("iron_golem"));
        gruende.put("nether_portal", Set.of());
        gruende.put("breeding", Set.of("shulker"));
        gruende.put("dispense_egg", Set.of());
        return new Farmentstehwerte(gruende, Set.of("natural"), Set.of("monster"), 64, 30, 128);
    }

    public Farmentstehwerte {
        Map<String, Set<String>> kopie = new LinkedHashMap<>();
        for (Map.Entry<String, Set<String>> e : gruende.entrySet()) {
            kopie.put(e.getKey().toLowerCase(Locale.ROOT), Set.copyOf(e.getValue()));
        }
        gruende = java.util.Collections.unmodifiableMap(kopie);
        bodenGruende = Set.copyOf(bodenGruende);
        bodenKategorien = Set.copyOf(bodenKategorien);
        if (vorrat < 1 || vorrat > HOECHSTER_VORRAT) {
            throw new IllegalArgumentException("Der Vorrat liegt zwischen 1 und "
                    + HOECHSTER_VORRAT + ": " + vorrat);
        }
        if (ruheMinuten < 1 || ruheMinuten > HOECHSTE_RUHE_MINUTEN) {
            throw new IllegalArgumentException("Die Ruhe liegt zwischen 1 und "
                    + HOECHSTE_RUHE_MINUTEN + " Minuten: " + ruheMinuten);
        }
        if (ruheUmkreis < 1 || ruheUmkreis > HOECHSTER_UMKREIS) {
            throw new IllegalArgumentException("Der Umkreis liegt zwischen 1 und "
                    + HOECHSTER_UMKREIS + ": " + ruheUmkreis);
        }
    }

    /** Was der Spawner-Zaehler nach einem erzeugten Wesen tut. */
    public enum Schritt {
        /** Es ist noch Vorrat da - weiterzaehlen. */
        FREI,
        /** Dieses Wesen war das letzte - jetzt stilllegen. */
        LETZTES,
        /** Schon erschoepft - das Wesen entsteht nicht mehr. */
        ERSCHOEPFT
    }

    /**
     * Der Zaehlschritt eines natuerlichen Spawners.
     *
     * @param verbraucht so viele Wesen hat der Spawner schon erzeugt (ohne dieses)
     */
    public Schritt schritt(int verbraucht) {
        if (verbraucht >= vorrat) {
            return Schritt.ERSCHOEPFT;
        }
        return verbraucht + 1 >= vorrat ? Schritt.LETZTES : Schritt.FREI;
    }

    /** Ob ein Spawner mit so vielen erzeugten Wesen erschoepft ist. */
    public boolean erschoepft(int verbraucht) {
        return verbraucht >= vorrat;
    }

    /**
     * Sperrt dieser Spawngrund diese Art? {@code custom} nie; eine leere Artenliste heisst
     * alle Arten dieses Grundes.
     */
    public boolean grundGesperrt(String grund, String art) {
        if (grund == null || GRUND_PLUGIN.equals(grund)) {
            return false;
        }
        Set<String> arten = gruende.get(grund);
        return arten != null && (arten.isEmpty() || (art != null && arten.contains(art)));
    }

    /** Ob dieser Grund in der Liste der Gruende steht - die billige erste Frage. */
    public boolean kenntGrund(String grund) {
        return grund != null && gruende.containsKey(grund);
    }

    /**
     * Sperrt der gebaute Boden dieses Wesen? Nur der Grund aus {@code boden-gruende}, nur
     * die Kategorie aus {@code boden-kategorien}, nur auf einem Block mit Blockmarke.
     */
    public boolean bodenGesperrt(String grund, String kategorie, boolean gebaut) {
        return gebaut && grund != null && !GRUND_PLUGIN.equals(grund)
                && bodenGruende.contains(grund) && kategorie != null
                && bodenKategorien.contains(kategorie);
    }

    /**
     * Ein Fingerabdruck der Werte, an denen das Stilllegen haengt (Vorrat und Gebiete).
     * Er steht in der Weltdatei neben dem stillen Spawner: Stimmt er beim Laden nicht
     * mehr, hat sich die Regel geaendert, und der Chunk wird einmal durchgesehen. Aus den
     * WERTEN gerechnet und kein Zaehler - ein Neustart setzt ihn nicht zurueck. Die Gebiete
     * kommen aus dem EINEN Leser ({@link Farmschutzwerte}).
     */
    public int fingerabdruck(Farmschutzwerte gebiete) {
        long h = 17;
        h = h * 31 + vorrat;
        h = gebiete.gebieteAbdruck(h);
        return (int) (h ^ (h >>> 32));
    }

    /** Wie die Gruende in der Datei stuenden - fuer den Bericht. */
    public String gruendeBericht() {
        List<String> teile = new ArrayList<>();
        for (Map.Entry<String, Set<String>> e : gruende.entrySet()) {
            teile.add(e.getKey() + (e.getValue().isEmpty() ? ""
                    : new java.util.TreeSet<>(e.getValue()).toString()));
        }
        return String.join(", ", teile);
    }
}
