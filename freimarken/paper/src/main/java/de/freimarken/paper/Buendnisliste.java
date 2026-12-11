package de.freimarken.paper;

import de.freimarken.kern.Buendniswerte;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code buendnisse:} [11.12.2026, A39] - beim Start und bei jedem Neuladen; ein
 * falscher Wert klagt, und es gilt die Vorgabe.
 */
final class Buendnisliste {

    static final String PFAD = "buendnisse";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_GRUENDUNG = PFAD + ".gruendung";
    static final String PFAD_UMBENENNEN = PFAD + ".umbenennen";
    static final String PFAD_NAME_MIN = PFAD + ".name-min";
    static final String PFAD_NAME_MAX = PFAD + ".name-max";
    static final String PFAD_HOECHSTENS = PFAD + ".hoechstens";
    static final String PFAD_EINLADUNG = PFAD + ".einladung-minuten";

    /** Die Obergrenze fuer beide Gebuehren - ein Tippfehler soll kein Vermoegen kosten. */
    static final long HOECHSTE_GEBUEHR = 100_000_000L;

    record Ergebnis(Buendniswerte werte, List<String> klagen, List<String> bericht) {
    }

    private Buendnisliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Buendniswerte v = Buendniswerte.VORGABE;
        Buendniswerte werte = v;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe"));
        } else {
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            long gruendung = Wirtschaftsliste.betrag(wurzel, PFAD_GRUENDUNG,
                    "buendnis-gruendung", v.gruendung(), HOECHSTE_GEBUEHR, "Mark", klagen,
                    bericht);
            long umbenennen = Wirtschaftsliste.betrag(wurzel, PFAD_UMBENENNEN,
                    "buendnis-umbenennen", v.umbenennen(), HOECHSTE_GEBUEHR, "Mark", klagen,
                    bericht);
            int min = Jagdliste.ganz(wurzel, PFAD_NAME_MIN, v.nameMin(), 1, 32, klagen,
                    bericht);
            int max = Jagdliste.ganz(wurzel, PFAD_NAME_MAX, v.nameMax(), 1, 64, klagen,
                    bericht);
            if (max < min) {
                klagen.add(PFAD_NAME_MAX + " (" + max + ") ist kleiner als " + PFAD_NAME_MIN
                        + " (" + min + "). Es gelten " + v.nameMin() + " und " + v.nameMax()
                        + ".");
                min = v.nameMin();
                max = v.nameMax();
            }
            int hoechstens = Jagdliste.ganz(wurzel, PFAD_HOECHSTENS, v.hoechstens(), 2, 100,
                    klagen, bericht);
            int einladung = Jagdliste.ganz(wurzel, PFAD_EINLADUNG, v.einladungMinuten(), 1,
                    10_080, klagen, bericht);
            werte = new Buendniswerte(an, gruendung, umbenennen, min, max, hoechstens,
                    einladung);
        }
        bericht.add("Buendnisse: " + (werte.an() ? "an" : "AUS (" + PFAD_AN + ")")
                + ", Gruendung " + werte.gruendung() + " Mark, Umbenennen "
                + werte.umbenennen() + " Mark, Name " + werte.nameMin() + "-"
                + werte.nameMax() + " Zeichen, hoechstens " + werte.hoechstens()
                + " Staedte, Einladung " + werte.einladungMinuten() + " Minuten.");
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    /** Je geaendertem Wert eine Zeile fuer die Neulade-Antwort. */
    static List<String> neuladezeilen(Buendniswerte alt, Buendniswerte neu) {
        if (alt == null || neu == null) {
            return List.of();
        }
        List<String> zeilen = new ArrayList<>();
        nenne(zeilen, PFAD_AN, alt.an(), neu.an());
        nenne(zeilen, PFAD_GRUENDUNG, alt.gruendung(), neu.gruendung());
        nenne(zeilen, PFAD_UMBENENNEN, alt.umbenennen(), neu.umbenennen());
        nenne(zeilen, PFAD_NAME_MIN, alt.nameMin(), neu.nameMin());
        nenne(zeilen, PFAD_NAME_MAX, alt.nameMax(), neu.nameMax());
        nenne(zeilen, PFAD_HOECHSTENS, alt.hoechstens(), neu.hoechstens());
        nenne(zeilen, PFAD_EINLADUNG, alt.einladungMinuten(), neu.einladungMinuten());
        return List.copyOf(zeilen);
    }

    private static void nenne(List<String> zeilen, String pfad, Object alt, Object neu) {
        if (!alt.equals(neu)) {
            zeilen.add(pfad + ": " + alt + " -> " + neu);
        }
    }
}
