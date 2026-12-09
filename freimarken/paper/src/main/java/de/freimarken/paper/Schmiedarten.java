package de.freimarken.paper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Welcher Schmied welche Gegenstaende repariert [07.12.2026, O1] - {@code schmied.arten}
 * in der {@code config.yml}. Rein, ohne Server.
 *
 * <p>Je Gruppe ({@code werkzeug}, {@code waffen}, {@code ruestung}) eine Liste: ein Name
 * ({@code elytra}), ein Ende mit Stern davor ({@code *_pickaxe}) oder ein Anfang mit Stern
 * dahinter ({@code netherite_*}). Die ERSTE Gruppe in Dateireihenfolge, die passt, ist
 * zustaendig.
 */
record Schmiedarten(Map<String, List<String>> gruppen) {

    static final String PFAD_ARTEN = "schmied.arten";

    Schmiedarten {
        Map<String, List<String>> kopie = new LinkedHashMap<>();
        gruppen.forEach((g, l) -> kopie.put(g, List.copyOf(l)));
        gruppen = java.util.Collections.unmodifiableMap(kopie);
    }

    /** Die Vorgabe, wenn die Datei nichts sagt - dieselbe wie in der config.yml. */
    static Schmiedarten vorgabe() {
        Map<String, List<String>> g = new LinkedHashMap<>();
        g.put("werkzeug", List.of("*_pickaxe", "*_axe", "*_shovel", "*_hoe", "shears",
                "fishing_rod", "flint_and_steel", "brush", "carrot_on_a_stick",
                "warped_fungus_on_a_stick"));
        g.put("waffen", List.of("*_sword", "*_spear", "bow", "crossbow", "trident", "mace"));
        g.put("ruestung", List.of("*_helmet", "*_chestplate", "*_leggings", "*_boots",
                "elytra", "shield", "wolf_armor"));
        return new Schmiedarten(g);
    }

    static Schmiedarten ausKonfiguration(ConfigurationSection wurzel, List<String> klagen) {
        ConfigurationSection a = wurzel == null ? null
                : wurzel.getConfigurationSection(PFAD_ARTEN);
        if (a == null) {
            return vorgabe();
        }
        Map<String, List<String>> g = new LinkedHashMap<>();
        for (String gruppe : a.getKeys(false)) {
            List<String> liste = new ArrayList<>();
            for (String m : a.getStringList(gruppe)) {
                String klein = m.trim().toLowerCase(Locale.ROOT);
                if (!klein.isEmpty()) {
                    liste.add(klein);
                }
            }
            if (liste.isEmpty()) {
                klagen.add(PFAD_ARTEN + "." + gruppe + " ist leer - dieser Schmied"
                        + " repariert nichts.");
            }
            g.put(gruppe.toLowerCase(Locale.ROOT), liste);
        }
        return new Schmiedarten(g);
    }

    /** Ob ein Muster auf eine Art passt. */
    static boolean passt(String muster, String art) {
        if (muster.startsWith("*")) {
            return art.endsWith(muster.substring(1));
        }
        if (muster.endsWith("*")) {
            return art.startsWith(muster.substring(0, muster.length() - 1));
        }
        return art.equals(muster);
    }

    /** Die zustaendige Gruppe - {@code null}, wenn keine. */
    String gruppeVon(String art) {
        if (art == null) {
            return null;
        }
        for (Map.Entry<String, List<String>> e : gruppen.entrySet()) {
            for (String m : e.getValue()) {
                if (passt(m, art)) {
                    return e.getKey();
                }
            }
        }
        return null;
    }

    /** Was eine Gruppe repariert, fuer die Anzeige. */
    String liste(String gruppe) {
        return String.join(", ", gruppen.getOrDefault(gruppe, List.of()));
    }
}
