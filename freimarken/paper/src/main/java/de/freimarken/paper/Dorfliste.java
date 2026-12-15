package de.freimarken.paper;

import de.freimarken.kern.Dorfwerte;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Der Leser der Werte des Dorfschutzes [13.12.2026, R49 Bahn D]: {@code farmschutz.dorf}
 * mit den Gewichten des Rufs und der Erfahrung gegen das Neuwuerfeln.
 *
 * <p>Ein falscher Wert gibt eine Klage mit dem Pfad, und es gilt die Vorgabe; fehlt eine
 * Rufart, gilt ihr Vanilla-Gewicht.
 */
final class Dorfliste {

    static final String PFAD = "farmschutz.dorf";
    static final String PFAD_GEWICHTE = PFAD + ".ruf-gewichte";
    static final String PFAD_NEUWURF = PFAD + ".neuwurf-erfahrung";

    record Ergebnis(Dorfwerte werte, List<String> klagen, List<String> bericht) {
    }

    private Dorfliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        if (wurzel == null) {
            return fertig(Dorfwerte.VORGABE, klagen, bericht);
        }
        Map<String, Integer> gewichte = new LinkedHashMap<>(Dorfwerte.VORGABE.rufGewichte());
        if (wurzel.contains(PFAD_GEWICHTE, true)) {
            ConfigurationSection g = wurzel.getConfigurationSection(PFAD_GEWICHTE);
            if (g == null) {
                klagen.add(PFAD_GEWICHTE + " ist " + Wirtschaftsliste.wieGetippt(
                        wurzel.get(PFAD_GEWICHTE)) + " - erwartet wird ein Abschnitt"
                        + " mit den fuenf Rufarten. Es gelten die Vanilla-Gewichte.");
            } else {
                for (String roh : g.getKeys(false)) {
                    String art = roh.trim().toLowerCase(Locale.ROOT);
                    if (!Dorfwerte.RUFARTEN.contains(art)) {
                        klagen.add(PFAD_GEWICHTE + ": \"" + roh + "\" ist keine"
                                + " Rufart - erlaubt: " + String.join(", ",
                                Dorfwerte.RUFARTEN) + ". Sie faellt weg.");
                        continue;
                    }
                    Object wert = g.get(roh);
                    if (wert instanceof Integer i && Math.abs(i) <= Dorfwerte.HOECHSTES_GEWICHT) {
                        gewichte.put(art, i);
                    } else {
                        klagen.add(PFAD_GEWICHTE + "." + roh + " ist "
                                + Wirtschaftsliste.wieGetippt(wert) + " - erwartet wird eine"
                                + " ganze Zahl von -" + Dorfwerte.HOECHSTES_GEWICHT + " bis "
                                + Dorfwerte.HOECHSTES_GEWICHT + ". Es gilt "
                                + gewichte.get(art) + ".");
                    }
                }
            }
        }
        int erfahrung = Jagdliste.ganz(wurzel, PFAD_NEUWURF,
                Dorfwerte.VORGABE.neuwurfErfahrung(), 1, Dorfwerte.HOECHSTE_ERFAHRUNG, klagen,
                new ArrayList<>());
        return fertig(new Dorfwerte(gewichte, erfahrung), klagen, bericht);
    }

    private static Ergebnis fertig(Dorfwerte werte, List<String> klagen, List<String> bericht) {
        bericht.add(probe(werte));
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    static String probe(Dorfwerte w) {
        return "Farmschutz Dorf: Ruf-Gewichte " + w.rufGewichte() + ", Neuwurf-Erfahrung "
                + w.neuwurfErfahrung() + ".";
    }

    static List<String> neuladezeilen(Dorfwerte alt, Dorfwerte neu) {
        List<String> zeilen = new ArrayList<>();
        if (!alt.rufGewichte().equals(neu.rufGewichte())) {
            zeilen.add("Neu geladen: " + PFAD_GEWICHTE + " " + alt.rufGewichte()
                    + " -> " + neu.rufGewichte() + ".");
        }
        if (alt.neuwurfErfahrung() != neu.neuwurfErfahrung()) {
            zeilen.add("Neu geladen: " + PFAD_NEUWURF + " " + alt.neuwurfErfahrung()
                    + " -> " + neu.neuwurfErfahrung() + ".");
        }
        return zeilen;
    }
}
