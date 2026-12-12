package de.freimarken.paper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Grenzen je Chunk gegen Redstone- und Trichterlawinen [11.12.2026, F40, Plan 13].
 *
 * <p>Gelesen aus {@code chunkgrenzen:} - beim Start und bei jedem Neuladen. Hier stehen die
 * Werte und die Entscheidungen, ohne Server pruefbar; die {@link Chunkgrenzwache} zaehlt
 * und bricht ab.
 */
final class Chunkgrenze {

    static final String PFAD = "chunkgrenzen";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_WELTEN = PFAD + ".welten";
    static final String PFAD_GRUPPEN = PFAD + ".gruppen";
    static final String PFAD_WESEN_HOECHSTENS = PFAD + ".wesen-hoechstens";
    static final String PFAD_WESEN_GRUENDE = PFAD + ".wesen-gruende";

    static final int HOECHSTE_GRENZE = 4096;
    static final int HOECHSTE_WESEN = 1000;
    private static final String NAME = "[a-z0-9_]+";

    /** Was das Plugin selbst setzt (Figuren, Statuen, Pferde) - zaehlt NIE gegen die Grenze. */
    static final String GRUND_PLUGIN = "custom";

    /** Eine Gruppe: Anzeigename, hoechstens so viele je Chunk, die Blockarten (klein). */
    record Gruppe(String schluessel, String anzeige, int hoechstens, Set<String> arten) {
        Gruppe {
            arten = Set.copyOf(arten);
        }
    }

    /**
     * Die Werte aus {@code chunkgrenzen:}.
     *
     * @param welten         die Weltschluessel (nicht die Namen), in denen gezaehlt wird
     * @param wesenHoechstens lebende Wesen je Chunk, 0 = keine Grenze
     * @param wesenGruende   die Spawn-Gruende (klein), bei denen die Wesengrenze greift
     */
    record Werte(boolean an, Set<String> welten, List<Gruppe> gruppen, int wesenHoechstens,
            Set<String> wesenGruende) {

        static final Werte VORGABE = new Werte(true, Set.of(), List.of(), 0, Set.of());

        Werte {
            welten = Set.copyOf(welten);
            gruppen = List.copyOf(gruppen);
            wesenGruende = Set.copyOf(wesenGruende);
        }

        /** Die erste Gruppe, die diese Blockart (klein) fuehrt - oder {@code null}. */
        Gruppe gruppe(String art) {
            if (!an || art == null) {
                return null;
            }
            for (Gruppe g : gruppen) {
                if (g.arten().contains(art)) {
                    return g;
                }
            }
            return null;
        }

        /** Wird in dieser Welt gezaehlt? */
        boolean zaehlt(String weltschluessel) {
            return an && welten.contains(weltschluessel);
        }

        /**
         * Darf bei diesem Grund kein Wesen mehr entstehen?
         *
         * @param anzahl die lebenden Wesen im Chunk VOR dem neuen
         */
        boolean wesenGesperrt(String grund, int anzahl) {
            return an && wesenHoechstens > 0 && grund != null && !GRUND_PLUGIN.equals(grund)
                    && wesenGruende.contains(grund) && anzahl >= wesenHoechstens;
        }
    }

    /**
     * Zu viele? Gezaehlt wird NACH dem Setzen - der neue Block steht schon in der Welt.
     * Der {@code hoechstens}-te ist also erlaubt, der naechste nicht.
     */
    static boolean zuViele(int anzahlMitNeuem, int hoechstens) {
        return anzahlMitNeuem > hoechstens;
    }

    record Ergebnis(Werte werte, List<String> klagen, List<String> bericht) {
    }

    private Chunkgrenze() {
    }

    /**
     * Liest {@code chunkgrenzen:}.
     *
     * @param weltnamen  die Namen aus {@code welten:} - ein fremder Name ist eine Klage
     * @param schluessel macht aus einem Weltnamen den Weltschluessel
     */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel, Set<String> weltnamen,
            Function<String, String> schluessel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Werte werte = Werte.VORGABE;
        // Fehlt der ganze Abschnitt, nennt ihn der Vorgabeabgleich (chunkgrenzen.*) - hier
        // kein zweiter Hinweis [F8]; es gilt keine Grenze.
        if (wurzel != null && wurzel.contains(PFAD, true)) {
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, true, klagen, bericht);
            Set<String> welten = new LinkedHashSet<>();
            for (String name : namen(wurzel, PFAD_WELTEN, klagen)) {
                if (weltnamen.contains(name)) {
                    welten.add(schluessel.apply(name));
                } else {
                    klagen.add(PFAD_WELTEN + ": \"" + name + "\" steht nicht in welten: - sie"
                            + " faellt weg.");
                }
            }
            List<Gruppe> gruppen = gruppen(wurzel, klagen);
            int wesen = Jagdliste.ganz(wurzel, PFAD_WESEN_HOECHSTENS, 0, 0, HOECHSTE_WESEN,
                    klagen, bericht);
            Set<String> gruende = new LinkedHashSet<>();
            for (String grund : namen(wurzel, PFAD_WESEN_GRUENDE, klagen)) {
                if (spawngrund(grund)) {
                    gruende.add(grund);
                } else {
                    klagen.add(PFAD_WESEN_GRUENDE + ": \"" + grund + "\" ist kein Spawngrund"
                            + " von Minecraft - er faellt weg.");
                }
            }
            if (gruende.remove(GRUND_PLUGIN)) {
                klagen.add(PFAD_WESEN_GRUENDE + ": \"" + GRUND_PLUGIN + "\" setzt das Plugin"
                        + " selbst (Figuren, Statuen, Pferde) - es faellt weg.");
            }
            werte = new Werte(an, welten, gruppen, wesen, gruende);
        }
        bericht.add(probe(werte));
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    private static List<String> namen(ConfigurationSection wurzel, String pfad,
            List<String> klagen) {
        List<String> raus = new ArrayList<>();
        if (!wurzel.contains(pfad, true)) {
            return raus;
        }
        if (!wurzel.isList(pfad)) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(wurzel.get(pfad))
                    + " - erwartet wird eine Liste. Sie bleibt leer.");
            return raus;
        }
        for (Object roh : wurzel.getList(pfad)) {
            String name = roh == null ? "" : String.valueOf(roh).trim().toLowerCase(Locale.ROOT);
            if (name.matches(NAME)) {
                raus.add(name);
            } else {
                klagen.add(pfad + ": " + Wirtschaftsliste.wieGetippt(roh) + " ist kein Name"
                        + " aus Kleinbuchstaben, Ziffern und _ - er faellt weg.");
            }
        }
        return raus;
    }

    private static List<Gruppe> gruppen(ConfigurationSection wurzel, List<String> klagen) {
        List<Gruppe> raus = new ArrayList<>();
        ConfigurationSection abschnitt = wurzel.getConfigurationSection(PFAD_GRUPPEN);
        if (abschnitt == null) {
            if (wurzel.contains(PFAD_GRUPPEN, true)) {
                klagen.add(PFAD_GRUPPEN + " ist kein Abschnitt - es gilt keine Blockgrenze.");
            }
            return raus;
        }
        Set<String> vergeben = new LinkedHashSet<>();
        for (String name : abschnitt.getKeys(false)) {
            String pfad = PFAD_GRUPPEN + "." + name;
            int hoechstens = Jagdliste.ganz(wurzel, pfad + ".hoechstens", 0, 1,
                    HOECHSTE_GRENZE, klagen, new ArrayList<>());
            if (hoechstens == 0) {
                klagen.add(pfad + " hat kein gueltiges hoechstens - die Gruppe faellt weg.");
                continue;
            }
            String anzeige = wurzel.getString(pfad + ".anzeige", name).trim();
            if (anzeige.isEmpty()) {
                anzeige = name;
            }
            Set<String> arten = new LinkedHashSet<>();
            for (String art : namen(wurzel, pfad + ".arten", klagen)) {
                if (org.bukkit.Material.matchMaterial(art) == null) {
                    klagen.add(pfad + ".arten: \"" + art + "\" ist keine Blockart von"
                            + " Minecraft - sie faellt weg.");
                } else if (!vergeben.add(art)) {
                    klagen.add(pfad + ".arten: \"" + art + "\" steht schon in einer Gruppe"
                            + " davor - es zaehlt nur die erste.");
                } else {
                    arten.add(art);
                }
            }
            if (arten.isEmpty()) {
                klagen.add(pfad + " hat keine arten - die Gruppe faellt weg.");
                continue;
            }
            raus.add(new Gruppe(name, anzeige, hoechstens, arten));
        }
        return raus;
    }

    /**
     * Gibt es diesen Spawngrund (klein)? Ein Tippfehler griffe sonst stumm nie
     * [F40-Behebung, 12.12.2026].
     */
    static boolean spawngrund(String grund) {
        for (org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason r
                : org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason.values()) {
            if (r.name().toLowerCase(Locale.ROOT).equals(grund)) {
                return true;
            }
        }
        return false;
    }

    /** Die Berichtzeile der geltenden Werte - beim Start und beim Neuladen. */
    static String probe(Werte w) {
        StringBuilder s = new StringBuilder("Chunkgrenzen: ").append(w.an() ? "an" : "aus")
                .append(", ").append(w.welten().size()).append(" Welten");
        for (Gruppe g : w.gruppen()) {
            s.append(", ").append(g.schluessel()).append(" hoechstens ").append(g.hoechstens());
        }
        s.append(", Wesen ").append(w.wesenHoechstens() == 0 ? "ohne Grenze"
                : "hoechstens " + w.wesenHoechstens() + " (" + w.wesenGruende().size()
                + " Gruende)").append('.');
        return s.toString();
    }

    /** Beim Neuladen je geaenderter Wert eine Zeile - kein Wert wechselt stumm. */
    static List<String> neuladezeilen(Werte alt, Werte neu) {
        List<String> zeilen = new ArrayList<>();
        nenne(zeilen, PFAD_AN, alt.an(), neu.an());
        nenne(zeilen, PFAD_WELTEN, new java.util.TreeSet<>(alt.welten()),
                new java.util.TreeSet<>(neu.welten()));
        nenne(zeilen, PFAD_GRUPPEN, gruppentext(alt), gruppentext(neu));
        nenne(zeilen, PFAD_WESEN_HOECHSTENS, alt.wesenHoechstens(), neu.wesenHoechstens());
        nenne(zeilen, PFAD_WESEN_GRUENDE, new java.util.TreeSet<>(alt.wesenGruende()),
                new java.util.TreeSet<>(neu.wesenGruende()));
        return zeilen;
    }

    private static String gruppentext(Werte w) {
        List<String> teile = new ArrayList<>();
        for (Gruppe g : w.gruppen()) {
            teile.add(g.schluessel() + " " + g.hoechstens() + " "
                    + new java.util.TreeSet<>(g.arten()));
        }
        return teile.toString();
    }

    private static void nenne(List<String> zeilen, String pfad, Object alt, Object neu) {
        if (!alt.equals(neu)) {
            zeilen.add("Neu geladen: " + pfad + " " + alt + " -> " + neu + ".");
        }
    }
}
