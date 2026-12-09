package de.freimarken.paper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code ratsherr:} [09.12.2026, E13] - der Dorfbewohner am Landepunkt jeder
 * Freistadt. Beim Start und bei jedem Neuladen; ein falscher Wert klagt, und es gilt die
 * Vorgabe. Der Name folgt derselben Regel wie {@code figuren:}: Friedrich, Wilhelm und
 * Johann tragen die Statuen, nie eine Figur.
 *
 * <p>Der Ort ist der Landepunkt des Warps PLUS {@code versatz} - nie der Landepunkt selbst
 * (dort stuende der Ankommende in der Figur), und hoechstens {@link #HOECHSTER_VERSATZ}
 * Bloecke daneben, damit die Figur sicher im Feld ihrer Stadt steht.
 */
final class Ratsherrliste {

    static final String PFAD = "ratsherr";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_NAME = PFAD + ".name";
    static final String PFAD_BERUF = PFAD + ".beruf";
    static final String PFAD_TYP = PFAD + ".typ";
    static final String PFAD_VERSATZ = PFAD + ".versatz";
    static final String PFAD_BLICK = PFAD + ".blick";

    /** So weit darf die Figur hoechstens neben dem Landepunkt stehen, je Achse. */
    static final int HOECHSTER_VERSATZ = 16;

    /** Die Werte des Ratsherrn - Name, Beruf und Typ wie bei {@code figuren:}. */
    record Werte(boolean an, String name, String beruf, String typ, int versatzX,
                 int versatzZ, float blick) {

        /** Ab Werk: zwei Bloecke suedoestlich des Landepunkts, Blick zu ihm hin. */
        static final Werte VORGABE = new Werte(true, "Ratsherr Reinhold", "librarian",
                "plains", 2, 2, 135.0F);
    }

    record Ergebnis(Werte werte, List<String> klagen, List<String> bericht) {
    }

    private Ratsherrliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Werte v = Werte.VORGABE;
        Werte werte = v;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe"));
        } else {
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            String name = name(wurzel, v.name(), klagen, bericht);
            String beruf = wort(wurzel, PFAD_BERUF, v.beruf(), Figurenliste.BERUFE, klagen,
                    bericht);
            String typ = wort(wurzel, PFAD_TYP, v.typ(), Figurenliste.TYPEN, klagen, bericht);
            int[] versatz = versatz(wurzel, v, klagen, bericht);
            float blick = blick(wurzel, v.blick(), klagen, bericht);
            werte = new Werte(an, name, beruf, typ, versatz[0], versatz[1], blick);
        }
        bericht.add("Ratsherr: " + (werte.an() ? "an" : "AUS (" + PFAD_AN + ")") + ", "
                + werte.name() + " (" + werte.beruf() + ", " + werte.typ() + "), Landepunkt"
                + " + [" + werte.versatzX() + ", " + werte.versatzZ() + "], Blick "
                + werte.blick() + ".");
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    /** Je geaendertem Wert eine Zeile fuer die Neulade-Antwort. */
    static List<String> neuladezeilen(Werte alt, Werte neu) {
        if (alt == null || neu == null) {
            return List.of();
        }
        List<String> zeilen = new ArrayList<>();
        nenne(zeilen, PFAD_AN, alt.an(), neu.an());
        nenne(zeilen, PFAD_NAME, alt.name(), neu.name());
        nenne(zeilen, PFAD_BERUF, alt.beruf(), neu.beruf());
        nenne(zeilen, PFAD_TYP, alt.typ(), neu.typ());
        nenne(zeilen, PFAD_VERSATZ, "[" + alt.versatzX() + ", " + alt.versatzZ() + "]",
                "[" + neu.versatzX() + ", " + neu.versatzZ() + "]");
        nenne(zeilen, PFAD_BLICK, alt.blick(), neu.blick());
        return List.copyOf(zeilen);
    }

    private static void nenne(List<String> zeilen, String pfad, Object alt, Object neu) {
        if (!alt.equals(neu)) {
            zeilen.add(pfad + ": " + alt + " -> " + neu);
        }
    }

    private static String name(ConfigurationSection wurzel, String vorgabe,
                               List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(PFAD_NAME, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_NAME, vorgabe));
            return vorgabe;
        }
        Object roh = wurzel.get(PFAD_NAME);
        String name = roh instanceof String s ? s.trim() : "";
        if (name.isEmpty() || name.length() > 32) {
            klagen.add(PFAD_NAME + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erwartet"
                    + " wird ein Name mit 1 bis 32 Zeichen. Es gilt " + vorgabe + ".");
            return vorgabe;
        }
        for (String teil : name.toLowerCase(Locale.ROOT).split("[^a-z]+")) {
            if (Figurenliste.VERBOTENE_NAMEN.contains(teil)) {
                klagen.add(PFAD_NAME + ": " + teil + " tragen die Statuen, nie eine Figur."
                        + " Es gilt " + vorgabe + ".");
                return vorgabe;
            }
        }
        return name;
    }

    private static String wort(ConfigurationSection wurzel, String pfad, String vorgabe,
                               java.util.Set<String> erlaubt, List<String> klagen,
                               List<String> bericht) {
        if (!wurzel.contains(pfad, true)) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, vorgabe));
            return vorgabe;
        }
        Object roh = wurzel.get(pfad);
        String wert = roh instanceof String s ? s.trim().toLowerCase(Locale.ROOT) : "";
        if (!erlaubt.contains(wert)) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - das kennt"
                    + " der Vertrag nicht. Es gilt " + vorgabe + ".");
            return vorgabe;
        }
        return wert;
    }

    private static int[] versatz(ConfigurationSection wurzel, Werte v, List<String> klagen,
                                 List<String> bericht) {
        int[] vorgabe = {v.versatzX(), v.versatzZ()};
        String alsText = "[" + v.versatzX() + ", " + v.versatzZ() + "]";
        if (!wurzel.contains(PFAD_VERSATZ, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_VERSATZ, alsText));
            return vorgabe;
        }
        Object roh = wurzel.get(PFAD_VERSATZ);
        if (roh instanceof List<?> liste && liste.size() == 2
                && liste.get(0) instanceof Integer x && liste.get(1) instanceof Integer z
                && Math.abs(x) <= HOECHSTER_VERSATZ && Math.abs(z) <= HOECHSTER_VERSATZ
                && (x != 0 || z != 0)) {
            return new int[] {x, z};
        }
        klagen.add(PFAD_VERSATZ + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erwartet"
                + " wird [x, z], je -" + HOECHSTER_VERSATZ + " bis " + HOECHSTER_VERSATZ
                + " und nicht [0, 0] (dort landet der Ankommende). Es gilt " + alsText + ".");
        return vorgabe;
    }

    private static float blick(ConfigurationSection wurzel, float vorgabe,
                               List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(PFAD_BLICK, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_BLICK, String.valueOf(vorgabe)));
            return vorgabe;
        }
        Object roh = wurzel.get(PFAD_BLICK);
        if (roh instanceof Number n
                && n.doubleValue() >= -180.0 && n.doubleValue() <= 360.0) {
            return n.floatValue();
        }
        klagen.add(PFAD_BLICK + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erwartet"
                + " wird eine Gradzahl von -180 bis 360. Es gilt " + vorgabe + ".");
        return vorgabe;
    }
}
