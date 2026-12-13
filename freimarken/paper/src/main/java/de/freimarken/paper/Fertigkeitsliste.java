package de.freimarken.paper;

import de.freimarken.kern.Berufsverzeichnis;
import de.freimarken.kern.Fertigkeitsart;
import de.freimarken.kern.Fertigkeitswerte;
import de.freimarken.kern.Taetigkeit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code fertigkeiten:} [11.12.2026, C39] - beim Start und bei jedem Neuladen. Ein
 * falscher Wert klagt, und es gilt die Vorgabe; eine falsche Faehigkeit faellt weg (nie eine
 * halbe), ein fehlender Beruf behaelt seine Vorgabe-Liste.
 */
final class Fertigkeitsliste {

    static final String PFAD = "fertigkeiten";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_ERFAHRUNG = PFAD + ".erfahrung";
    static final String PFAD_BASIS = PFAD + ".kurve.basis";
    static final String PFAD_ZUWACHS = PFAD + ".kurve.zuwachs";
    static final String PFAD_HOECHSTSTUFE = PFAD + ".kurve.hoechststufe";
    static final String PFAD_BERUFE = PFAD + ".berufe";
    static final String PFAD_ABKLING_JE_STUFE = PFAD + ".abklingzeit.je-stufe-promille";
    static final String PFAD_ABKLING_HOECHSTENS = PFAD + ".abklingzeit.hoechstens-promille";

    record Ergebnis(Fertigkeitswerte werte, List<String> klagen, List<String> bericht) {
    }

    private Fertigkeitsliste() {
    }

    /** Wie {@link #ausKonfiguration(ConfigurationSection, Berufsverzeichnis)} mit den
     * Grundberufen der Vorgabe. */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        return ausKonfiguration(wurzel, null);
    }

    /**
     * Liest den Abschnitt gegen die Grundberufe des Verzeichnisses ({@code null}: die der
     * Vorgabe). Ein Schluessel unter {@code berufe:}, der keiner
     * davon ist, klagt und faellt weg; ein fehlender Grundberuf steht im Bericht.
     */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel, Berufsverzeichnis gilt) {
        java.util.Collection<String> bekannt = gilt == null
                ? Fertigkeitswerte.VORGABE.berufe().keySet() : gilt.grundberufe();
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Fertigkeitswerte v = Fertigkeitswerte.VORGABE;
        Fertigkeitswerte werte = v;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe"));
        } else {
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            Map<Taetigkeit, Integer> erfahrung = new EnumMap<>(Taetigkeit.class);
            for (Taetigkeit t : Taetigkeit.values()) {
                int menge = Jagdliste.ganz(wurzel, PFAD_ERFAHRUNG + "." + t.schluessel(),
                        v.erfahrungFuer(t), 0, 1_000, klagen, bericht);
                erfahrung.put(t, menge);
            }
            int basis = Jagdliste.ganz(wurzel, PFAD_BASIS, v.basis(), 1, 1_000_000, klagen,
                    bericht);
            int zuwachs = Jagdliste.ganz(wurzel, PFAD_ZUWACHS, v.zuwachs(), 0, 1_000_000,
                    klagen, bericht);
            int hoechst = Jagdliste.ganz(wurzel, PFAD_HOECHSTSTUFE, v.hoechststufe(), 1,
                    Fertigkeitswerte.HOECHSTE_STUFE, klagen, bericht);
            int jeStufe = Jagdliste.ganz(wurzel, PFAD_ABKLING_JE_STUFE,
                    v.abklingJeStufePromille(), 0, Fertigkeitswerte.VOLL, klagen, bericht);
            int deckel = Jagdliste.ganz(wurzel, PFAD_ABKLING_HOECHSTENS,
                    v.abklingHoechstensPromille(), 0, Fertigkeitswerte.VOLL, klagen, bericht);
            werte = new Fertigkeitswerte(an, erfahrung, basis, zuwachs, hoechst,
                    berufe(wurzel, v, bekannt, klagen, bericht), jeStufe, deckel);
        }
        StringBuilder je = new StringBuilder();
        werte.berufe().forEach((beruf, liste) -> {
            long an = liste.stream().filter(Fertigkeitswerte.Faehigkeit::an).count();
            je.append(je.length() == 0 ? "" : ", ").append(beruf).append(' ').append(an)
                    .append('/').append(liste.size());
        });
        bericht.add("Fertigkeiten: " + (werte.an() ? "an" : "AUS (" + PFAD_AN + ")")
                + ", Stufe 1 ab " + werte.basis() + " Erfahrung, je Stufe +" + werte.zuwachs()
                + ", hoechstens Stufe " + werte.hoechststufe() + ", Abklingzeit je Stufe -"
                + werte.abklingJeStufePromille() + " Promille (hoechstens -"
                + werte.abklingHoechstensPromille() + "), Faehigkeiten (an/alle): "
                + (je.length() == 0 ? "keine" : je));
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    private static Map<String, List<Fertigkeitswerte.Faehigkeit>> berufe(
            ConfigurationSection wurzel, Fertigkeitswerte v, java.util.Collection<String> bekannt,
            List<String> klagen, List<String> bericht) {
        Map<String, List<Fertigkeitswerte.Faehigkeit>> berufe = new LinkedHashMap<>(v.berufe());
        ConfigurationSection abschnitt = wurzel.getConfigurationSection(PFAD_BERUFE);
        if (abschnitt == null) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_BERUFE, "die Vorgabe"));
            return berufe;
        }
        for (String beruf : bekannt) {
            if (!abschnitt.contains(beruf, true)) {
                bericht.add(Wirtschaftsliste.fehltText(PFAD_BERUFE + "." + beruf,
                        "die Vorgabe (" + v.faehigkeiten(beruf).size() + " Faehigkeiten;"
                                + " abschalten mit [] oder an: false)"));
            }
        }
        for (String beruf : abschnitt.getKeys(false)) {
            String pfad = PFAD_BERUFE + "." + beruf;
            if (!bekannt.contains(beruf)) {
                klagen.add(pfad + " ist kein Grundberuf (" + String.join(", ", bekannt)
                        + ") - der Eintrag wirkt nie und faellt weg.");
                continue;
            }
            List<?> roh = abschnitt.getList(beruf);
            if (roh == null) {
                klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(abschnitt.get(beruf))
                        + ", keine Liste - es gilt die Vorgabe.");
                continue;
            }
            List<Fertigkeitswerte.Faehigkeit> liste = new ArrayList<>();
            for (int i = 0; i < roh.size(); i++) {
                Fertigkeitswerte.Faehigkeit f = faehigkeit(pfad + "[" + i + "]", roh.get(i),
                        klagen);
                if (f != null) {
                    liste.add(f);
                }
            }
            berufe.put(beruf, List.copyOf(liste));
        }
        return berufe;
    }

    private static Fertigkeitswerte.Faehigkeit faehigkeit(String pfad, Object roh,
                                                          List<String> klagen) {
        if (!(roh instanceof Map<?, ?> m)) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh)
                    + ", kein Eintrag mit art: - er faellt weg.");
            return null;
        }
        Fertigkeitsart art = Fertigkeitsart.von(String.valueOf(m.get("art"))).orElse(null);
        if (art == null) {
            klagen.add(pfad + ".art ist unbekannt: " + m.get("art") + " - er faellt weg.");
            return null;
        }
        Object an = m.containsKey("an") ? m.get("an") : Boolean.TRUE;
        if (!(an instanceof Boolean schalter)) {
            klagen.add(pfad + ".an ist kein true/false - er faellt weg.");
            return null;
        }
        int ab = zahl(m, "ab-stufe", 0, Fertigkeitswerte.HOECHSTE_STUFE);
        int start = zahl(m, "chance-start-promille", 0, Fertigkeitswerte.VOLL);
        int jeStufe = zahl(m, "chance-je-stufe-promille", 0, Fertigkeitswerte.VOLL);
        int hoechst = zahl(m, "chance-hoechstens-promille", 0, Fertigkeitswerte.VOLL);
        Object mat = m.get("materialien");
        if (ab < 0 || start < 0 || jeStufe < 0 || hoechst < 0 || !(mat instanceof List<?> l)) {
            klagen.add(pfad + ": ab-stufe (0.." + Fertigkeitswerte.HOECHSTE_STUFE
                    + "), chance-start-promille, chance-je-stufe-promille,"
                    + " chance-hoechstens-promille (0..1000) und materialien (Liste) sind"
                    + " Pflicht - er faellt weg.");
            return null;
        }
        List<String> materialien = namen(l);
        // Reiche Beute [P44]: die Beuteliste ist Pflicht und nicht leer - ohne sie wirkte
        // der Eintrag nie, und das soll klagen, nicht schweigen.
        List<String> beute = List.of();
        if (art == Fertigkeitsart.REICHE_BEUTE) {
            if (!(m.get("beute") instanceof List<?> b) || b.isEmpty()) {
                klagen.add(pfad + ".beute fehlt oder ist leer (Liste der Drops, die ein Stueck"
                        + " mehr bekommen duerfen) - er faellt weg.");
                return null;
            }
            beute = namen(b);
        }
        return new Fertigkeitswerte.Faehigkeit(art, schalter, ab, start, jeStufe, hoechst,
                materialien, beute);
    }

    /** Die Namen einer Liste, klein und ohne Rand. */
    private static List<String> namen(List<?> l) {
        List<String> namen = new ArrayList<>();
        for (Object o : l) {
            namen.add(String.valueOf(o).trim().toLowerCase(Locale.ROOT));
        }
        return namen;
    }

    /** Eine ganze Zahl im Bereich - sonst -1. */
    private static int zahl(Map<?, ?> m, String name, int von, int bis) {
        return m.get(name) instanceof Integer w && w >= von && w <= bis ? w : -1;
    }

    /** Die Zeilen fuer die Neulade-Antwort: je geaendertem Wert eine. */
    static List<String> neuladezeilen(Fertigkeitswerte alt, Fertigkeitswerte neu) {
        if (alt == null || neu == null) {
            return List.of();
        }
        List<String> zeilen = new ArrayList<>();
        nenne(zeilen, PFAD_AN, alt.an(), neu.an());
        nenne(zeilen, PFAD_ERFAHRUNG, alt.erfahrung(), neu.erfahrung());
        nenne(zeilen, PFAD_BASIS, alt.basis(), neu.basis());
        nenne(zeilen, PFAD_ZUWACHS, alt.zuwachs(), neu.zuwachs());
        nenne(zeilen, PFAD_HOECHSTSTUFE, alt.hoechststufe(), neu.hoechststufe());
        nenne(zeilen, PFAD_ABKLING_JE_STUFE, alt.abklingJeStufePromille(),
                neu.abklingJeStufePromille());
        nenne(zeilen, PFAD_ABKLING_HOECHSTENS, alt.abklingHoechstensPromille(),
                neu.abklingHoechstensPromille());
        if (!alt.berufe().equals(neu.berufe())) {
            zeilen.add(PFAD_BERUFE + ": " + alt.berufe().size() + " -> " + neu.berufe().size()
                    + " Berufe (geaendert)");
        }
        return List.copyOf(zeilen);
    }

    private static void nenne(List<String> zeilen, String pfad, Object alt, Object neu) {
        if (!alt.equals(neu)) {
            zeilen.add(pfad + ": " + alt + " -> " + neu);
        }
    }
}
