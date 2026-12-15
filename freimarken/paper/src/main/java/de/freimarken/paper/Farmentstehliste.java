package de.freimarken.paper;

import de.freimarken.kern.Farmentstehwerte;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;

/**
 * Der Leser der Werte des Entstehens [13.12.2026, R49 Bahn D]: {@code farmschutz.entstehen},
 * {@code .spawner} und {@code .waerter}. Die {@code farmgebiete} liest der Farmschutzleser
 * (Kern) - EIN Leser, EIN Datentyp.
 *
 * <p>Ein Wert, den die Datei nicht sagt oder falsch sagt, gibt eine Klage MIT dem Pfad,
 * und es gilt die Vorgabe - nie ein stilles Aus. Ein unbekannter Spawngrund, eine
 * unbekannte Art oder Kategorie faellt mit einer Zeile weg.
 */
final class Farmentstehliste {

    static final String PFAD = "farmschutz";
    static final String PFAD_GRUENDE = PFAD + ".entstehen.gruende";
    static final String PFAD_BODEN_GRUENDE = PFAD + ".entstehen.boden-gruende";
    static final String PFAD_BODEN_KATEGORIEN = PFAD + ".entstehen.boden-kategorien";
    static final String PFAD_VORRAT = PFAD + ".spawner.vorrat";
    static final String PFAD_RUHE = PFAD + ".waerter.ruhe-minuten";
    static final String PFAD_UMKREIS = PFAD + ".waerter.umkreis";

    record Ergebnis(Farmentstehwerte werte, List<String> klagen, List<String> bericht) {
    }

    private Farmentstehliste() {
    }

    /**
     * @param wurzel    die ganze Konfiguration, darf {@code null} sein
     */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Farmentstehwerte vorgabe = Farmentstehwerte.VORGABE;
        if (wurzel == null) {
            return fertig(vorgabe, klagen, bericht);
        }
        Map<String, Set<String>> gruende = gruende(wurzel, vorgabe, klagen);
        Set<String> bodenGruende = grundliste(wurzel, PFAD_BODEN_GRUENDE,
                vorgabe.bodenGruende(), klagen);
        Set<String> kategorien = kategorien(wurzel, vorgabe.bodenKategorien(), klagen);
        int vorrat = Jagdliste.ganz(wurzel, PFAD_VORRAT, vorgabe.vorrat(), 1,
                Farmentstehwerte.HOECHSTER_VORRAT, klagen, new ArrayList<>());
        int ruhe = Jagdliste.ganz(wurzel, PFAD_RUHE, vorgabe.ruheMinuten(), 1,
                Farmentstehwerte.HOECHSTE_RUHE_MINUTEN, klagen, new ArrayList<>());
        int umkreis = Jagdliste.ganz(wurzel, PFAD_UMKREIS,
                vorgabe.ruheUmkreis(), 1, Farmentstehwerte.HOECHSTER_UMKREIS, klagen,
                new ArrayList<>());
        Farmentstehwerte werte = new Farmentstehwerte(gruende, bodenGruende, kategorien,
                vorrat, ruhe, umkreis);
        return fertig(werte, klagen, bericht);
    }

    private static Ergebnis fertig(Farmentstehwerte werte, List<String> klagen,
            List<String> bericht) {
        bericht.add(probe(werte));
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    private static Map<String, Set<String>> gruende(ConfigurationSection wurzel,
            Farmentstehwerte vorgabe, List<String> klagen) {
        String pfad = PFAD_GRUENDE;
        if (!wurzel.contains(pfad, true)) {
            return vorgabe.gruende();
        }
        ConfigurationSection abschnitt = wurzel.getConfigurationSection(pfad);
        if (abschnitt == null) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(wurzel.get(pfad))
                    + " - erwartet wird ein Abschnitt (Grund: [Arten]). Es gilt die Vorgabe.");
            return vorgabe.gruende();
        }
        Map<String, Set<String>> raus = new LinkedHashMap<>();
        for (String roh : abschnitt.getKeys(false)) {
            String grund = roh.trim().toLowerCase(Locale.ROOT);
            if (!Chunkgrenze.spawngrund(grund)) {
                klagen.add(pfad + ": \"" + roh + "\" ist kein Spawngrund von Minecraft - er"
                        + " faellt weg.");
                continue;
            }
            if (Farmentstehwerte.GRUND_PLUGIN.equals(grund)) {
                klagen.add(pfad + ": \"" + grund + "\" setzt das Plugin selbst (Figuren,"
                        + " Statuen, Pferde) - er faellt weg.");
                continue;
            }
            String pfadGrund = pfad + "." + roh;
            Object wert = abschnitt.get(roh);
            Set<String> arten = new LinkedHashSet<>();
            if (wert == null) {
                // "grund:" ohne Liste - gemeint ist: alle Arten.
            } else if (wert instanceof List<?> liste) {
                for (Object a : liste) {
                    String art = a == null ? "" : String.valueOf(a).trim()
                            .toLowerCase(Locale.ROOT);
                    if (art(art)) {
                        arten.add(art);
                    } else {
                        klagen.add(pfadGrund + ": " + Wirtschaftsliste.wieGetippt(a)
                                + " ist keine Wesenart von Minecraft - sie faellt weg.");
                    }
                }
            } else {
                klagen.add(pfadGrund + " ist " + Wirtschaftsliste.wieGetippt(wert)
                        + " - erwartet wird eine Liste von Arten. Der Grund sperrt alle"
                        + " Arten.");
            }
            raus.put(grund, arten);
        }
        return raus;
    }

    /** Ist das eine Wesenart von Minecraft (klein, ohne Namensraum)? */
    static boolean art(String name) {
        if (name == null || !name.matches("[a-z0-9_]+")) {
            return false;
        }
        for (EntityType t : EntityType.values()) {
            if (t != EntityType.UNKNOWN && t.getKey().getKey().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> grundliste(ConfigurationSection wurzel, String pfad,
            Set<String> vorgabe, List<String> klagen) {
        List<String> namen = namen(wurzel, pfad, klagen);
        if (namen == null) {
            return vorgabe;
        }
        Set<String> raus = new LinkedHashSet<>();
        for (String grund : namen) {
            if (!Chunkgrenze.spawngrund(grund)) {
                klagen.add(pfad + ": \"" + grund + "\" ist kein Spawngrund von Minecraft - er"
                        + " faellt weg.");
            } else if (Farmentstehwerte.GRUND_PLUGIN.equals(grund)) {
                klagen.add(pfad + ": \"" + grund + "\" setzt das Plugin selbst - er faellt"
                        + " weg.");
            } else {
                raus.add(grund);
            }
        }
        return raus;
    }

    private static Set<String> kategorien(ConfigurationSection wurzel, Set<String> vorgabe,
            List<String> klagen) {
        String pfad = PFAD_BODEN_KATEGORIEN;
        List<String> namen = namen(wurzel, pfad, klagen);
        if (namen == null) {
            return vorgabe;
        }
        Set<String> raus = new LinkedHashSet<>();
        for (String name : namen) {
            boolean bekannt = false;
            for (org.bukkit.entity.SpawnCategory k : org.bukkit.entity.SpawnCategory.values()) {
                bekannt |= k.name().toLowerCase(Locale.ROOT).equals(name);
            }
            if (bekannt) {
                raus.add(name);
            } else {
                klagen.add(pfad + ": \"" + name + "\" ist keine Spawnkategorie von Minecraft"
                        + " - sie faellt weg.");
            }
        }
        return raus;
    }

    /** Eine Namensliste (klein) - {@code null}, wenn der Pfad fehlt oder keine Liste ist. */
    private static List<String> namen(ConfigurationSection wurzel, String pfad,
            List<String> klagen) {
        if (!wurzel.contains(pfad, true)) {
            return null;
        }
        if (!wurzel.isList(pfad)) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(wurzel.get(pfad))
                    + " - erwartet wird eine Liste. Es gilt die Vorgabe.");
            return null;
        }
        List<String> raus = new ArrayList<>();
        for (Object roh : wurzel.getList(pfad)) {
            String name = roh == null ? "" : String.valueOf(roh).trim().toLowerCase(Locale.ROOT);
            if (name.matches("[a-z0-9_]+")) {
                raus.add(name);
            } else {
                klagen.add(pfad + ": " + Wirtschaftsliste.wieGetippt(roh) + " ist kein Name"
                        + " aus Kleinbuchstaben, Ziffern und _ - er faellt weg.");
            }
        }
        return raus;
    }

    /** Die Berichtzeile der geltenden Werte - beim Start und beim Neuladen. */
    static String probe(Farmentstehwerte w) {
        return "Farmschutz Entstehen: Gruende " + w.gruendeBericht() + "; Boden "
                + new java.util.TreeSet<>(w.bodenGruende()) + " "
                + new java.util.TreeSet<>(w.bodenKategorien()) + "; Spawner-Vorrat "
                + w.vorrat() + "; Waerter-Ruhe " + w.ruheMinuten() + " Minuten im Umkreis "
                + w.ruheUmkreis() + ".";
    }

    /** Beim Neuladen je geaenderter Wert eine Zeile - kein Wert wechselt stumm. */
    static List<String> neuladezeilen(Farmentstehwerte alt, Farmentstehwerte neu) {
        List<String> zeilen = new ArrayList<>();
        nenne(zeilen, PFAD_GRUENDE, alt.gruendeBericht(),
                neu.gruendeBericht());
        nenne(zeilen, PFAD_BODEN_GRUENDE,
                new java.util.TreeSet<>(alt.bodenGruende()),
                new java.util.TreeSet<>(neu.bodenGruende()));
        nenne(zeilen, PFAD_BODEN_KATEGORIEN,
                new java.util.TreeSet<>(alt.bodenKategorien()),
                new java.util.TreeSet<>(neu.bodenKategorien()));
        nenne(zeilen, PFAD_VORRAT, alt.vorrat(), neu.vorrat());
        nenne(zeilen, PFAD_RUHE, alt.ruheMinuten(), neu.ruheMinuten());
        nenne(zeilen, PFAD_UMKREIS, alt.ruheUmkreis(), neu.ruheUmkreis());
        return zeilen;
    }

    private static void nenne(List<String> zeilen, String pfad, Object alt, Object neu) {
        if (!alt.equals(neu)) {
            zeilen.add("Neu geladen: " + pfad + " " + alt + " -> " + neu + ".");
        }
    }
}
