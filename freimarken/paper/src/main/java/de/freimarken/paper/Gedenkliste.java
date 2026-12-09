package de.freimarken.paper;

import de.freimarken.kern.Gedenkwerte;
import de.freimarken.kern.Rennstrecke;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Der Leser des Abschnitts {@code gedenken:} [09.12.2026, D2, D11] - beim Start und bei
 * jedem Neuladen (uebernimmBahnD). Der Preis in Mark ueber {@link Wirtschaftsliste#betrag}
 * mit dem Sprungschluessel {@code gedenken-tafel}.
 *
 * <p>Die Platznamen sind die Schluessel von {@code gedenken.tafeln} - BAUSEITE (Installer
 * aus config-altfurt.yml), gelesen nur beim Start: Die Plaetze verschieben sich sonst unter
 * stehenden Tafeln. Fehlt die Bauseite, gibt es keine Plaetze (Klage), und das Stiften sagt
 * "keine Plaetze". Ein falscher Wert: Klage, es gilt die Vorgabe.
 */
final class Gedenkliste {

    static final String PFAD = "gedenken";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_TAFEL_PREIS = PFAD + ".tafel-preis";
    static final String PFAD_ERSTATTEN_ABLEHNUNG = PFAD + ".erstatten-bei-ablehnung";
    static final String PFAD_ERSTATTEN_ENTFERNUNG = PFAD + ".erstatten-bei-entfernung";
    /** Bauseite: die Plaetze der Tafeln - nur beim Start. */
    static final String PFAD_TAFELN = PFAD + ".tafeln";
    /** Bauseite: die Welt der Tafeln - nur beim Start [D12]. */
    static final String PFAD_WELT = PFAD + ".welt";
    /** Bauseite: die Sockel der Statuen - nur beim Start [D14]. */
    static final String PFAD_SOCKEL = PFAD + ".sockel";
    /** Die Drehungen eines Sockels in Grad (Nord-Normlage) [D14]. */
    private static final java.util.Set<Integer> DREHUNGEN = java.util.Set.of(0, 90, 180, 270);
    /** Hoechster Preis in Mark. */
    static final long HOECHSTER_PREIS = 100_000_000L;
    private static final String EINHEIT = "Mark";
    /** Ein Platzname passt in die Spalte {@code platz} (VARCHAR 32). */
    private static final String PLATZWORT = "[a-z0-9_-]{1,32}";

    record Ergebnis(Gedenkwerte werte, List<String> klagen, List<String> bericht) {
    }

    /**
     * Ein Sockel [D14]: die Mitte der Statue {@code ort}, die Drehung in Grad (Nord-Normlage)
     * und der Ort der Inschrift {@code [x, y, z, blick]}.
     */
    record Sockelort(int x, int y, int z, int drehung, Rennstrecke.Punkt inschrift) {
    }

    /**
     * Die Orte der Tafeln [D12]: die Welt und je Platz {@code [x, y, z, blick]}; dazu die
     * Sockel der Statuen [D14]. Nur Plaetze mit lesbarem Ort - dieselben wie in
     * {@link Gedenkwerte#plaetze()} und {@link Gedenkwerte#sockel()}.
     */
    record Tafelorte(String welt, Map<String, Rennstrecke.Punkt> orte,
                     Map<String, Sockelort> sockel) {
    }

    private Gedenkliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Gedenkwerte v = Gedenkwerte.VORGABE;
        Gedenkwerte werte = v;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe"));
        } else {
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            long preis = Wirtschaftsliste.betrag(wurzel, PFAD_TAFEL_PREIS, "gedenken-tafel",
                    v.tafelPreis(), HOECHSTER_PREIS, EINHEIT, klagen, bericht);
            boolean ablehnung = Jagdliste.janein(wurzel, PFAD_ERSTATTEN_ABLEHNUNG,
                    v.erstattenBeiAblehnung(), klagen, bericht);
            boolean entfernung = Jagdliste.janein(wurzel, PFAD_ERSTATTEN_ENTFERNUNG,
                    v.erstattenBeiEntfernung(), klagen, bericht);
            // [D14, Gutachten 5 Befund 0] EINE Quelle: ein Platz zaehlt nur mit lesbarem Ort,
            // sonst wuerde er vergeben und bezahlt, und die Tafel erschiene nie.
            werte = new Gedenkwerte(an, preis, ablehnung, entfernung,
                    List.copyOf(orte(wurzel, klagen).keySet()), v.statuePreis(),
                    List.copyOf(sockel(wurzel, klagen).keySet()), v.vorlagen());
        }
        if (werte.plaetze().isEmpty() && (wurzel == null || !wurzel.contains(PFAD_TAFELN,
                true))) {
            klagen.add(PFAD_TAFELN + " fehlt (Bauseite, Installer) - es gibt keine Plaetze,"
                    + " Gedenktafeln koennen nicht gestiftet werden.");
        }
        bericht.add(rechenprobe(werte));
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    /**
     * Die Orte der Tafeln [D12] und Sockel [D14] - Bauseite, nur beim Start gelesen (wie die
     * Plaetze), aus DERSELBEN Quelle wie {@link #ausKonfiguration}. Die Klagen ueber falsche
     * Orte kommen dort (beim Start schon geloggt) und hier nicht noch einmal.
     */
    static Tafelorte tafelorte(ConfigurationSection wurzel, List<String> klagen,
                               List<String> bericht) {
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            return new Tafelorte(Jagdliste.VORGABE_WELT, Map.of(), Map.of());
        }
        String welt = Jagdliste.welt(wurzel, PFAD_WELT, klagen, bericht);
        return new Tafelorte(welt,
                java.util.Collections.unmodifiableMap(orte(wurzel, new ArrayList<>())),
                java.util.Collections.unmodifiableMap(sockel(wurzel, new ArrayList<>())));
    }

    /**
     * Die Tafelplaetze mit lesbarem Ort {@code [x, y, z, blick]} in ihrer Reihenfolge - DIE
     * Quelle der Plaetze [D14]. Ein Platz ohne lesbaren Ort klagt und faellt weg.
     */
    private static Map<String, Rennstrecke.Punkt> orte(ConfigurationSection wurzel,
                                                        List<String> klagen) {
        Map<String, Rennstrecke.Punkt> orte = new LinkedHashMap<>();
        for (String platz : namen(wurzel, PFAD_TAFELN, klagen)) {
            // Eine falsche Form klagt der Leser selbst ("Kein Aushang").
            Jagdliste.aushang(wurzel, PFAD_TAFELN + "." + platz, klagen)
                    .ifPresent(ort -> orte.put(platz, ort));
        }
        return orte;
    }

    /**
     * Die Sockel mit lesbarem {@code ort} [x, y, z], {@code drehung} 0|90|180|270 und
     * {@code inschrift} [x, y, z, blick] in ihrer Reihenfolge [D14]. Sonst Klage, und der
     * Sockel faellt weg.
     */
    private static Map<String, Sockelort> sockel(ConfigurationSection wurzel,
                                                  List<String> klagen) {
        Map<String, Sockelort> sockel = new LinkedHashMap<>();
        for (String name : namen(wurzel, PFAD_SOCKEL, klagen)) {
            String pfad = PFAD_SOCKEL + "." + name;
            ConfigurationSection s = wurzel.getConfigurationSection(pfad);
            if (s == null) {
                klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(wurzel.get(pfad))
                        + " - erwartet wird {ort: [x, y, z], drehung: 0|90|180|270, inschrift:"
                        + " [x, y, z, blick]}. Der Sockel faellt weg.");
                continue;
            }
            int[] ort = Fundliste.drei(s, pfad, "ort", klagen);
            Object drehung = s.get("drehung");
            boolean gedreht = drehung instanceof Integer grad && DREHUNGEN.contains(grad);
            if (!gedreht) {
                klagen.add(pfad + ".drehung ist " + Wirtschaftsliste.wieGetippt(drehung)
                        + " - erwartet wird 0, 90, 180 oder 270. Der Sockel faellt weg.");
            }
            java.util.Optional<Rennstrecke.Punkt> inschrift = java.util.Optional.empty();
            if (s.contains("inschrift", true)) {
                inschrift = Jagdliste.aushang(wurzel, pfad + ".inschrift", klagen);
            } else {
                klagen.add(pfad + ".inschrift fehlt - erwartet wird [x, y, z, blick]. Der"
                        + " Sockel faellt weg.");
            }
            if (ort != null && gedreht && inschrift.isPresent()) {
                sockel.put(name, new Sockelort(ort[0], ort[1], ort[2], (Integer) drehung,
                        inschrift.get()));
            }
        }
        return sockel;
    }

    /** Die Schluessel unter {@code pfad} in ihrer Reihenfolge; falsche mit Klage. */
    private static List<String> namen(ConfigurationSection wurzel, String pfad,
                                      List<String> klagen) {
        ConfigurationSection abschnitt = wurzel.getConfigurationSection(pfad);
        if (abschnitt == null) {
            if (wurzel.contains(pfad, true)) {
                klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(
                        wurzel.get(pfad)) + " - erwartet wird ein Abschnitt mit einem"
                        + " Schluessel je Platz. Es gibt keine Plaetze.");
            }
            return List.of();
        }
        List<String> namen = new ArrayList<>();
        for (String name : abschnitt.getKeys(false)) {
            if (name.matches(PLATZWORT)) {
                namen.add(name);
            } else {
                klagen.add(pfad + "." + name + " ist kein Platzname (a-z, 0-9, _ und -,"
                        + " hoechstens 32 Zeichen) - der Platz faellt weg.");
            }
        }
        return List.copyOf(namen);
    }

    /**
     * Die Klagen ueber stehende Eintraege auf einem Platz, den die Bauseite nicht mehr
     * nennt [D14] - beim Start: Der Eintrag bleibt bezahlt, ist aber unsichtbar.
     */
    static List<String> verwaiste(Gedenkwerte w, List<de.freimarken.kern.Gedenkablage.Eintrag>
            stehende) {
        List<String> klagen = new ArrayList<>();
        for (de.freimarken.kern.Gedenkablage.Eintrag e : stehende) {
            if (e.platz() == null || !w.plaetze(e.art()).contains(e.platz())) {
                klagen.add("Gedenken: Nr. " + e.id() + " (" + e.art() + ") steht auf Platz "
                        + e.platz() + ", den die Bauseite (" + PFAD_TAFELN + " / " + PFAD_SOCKEL
                        + ") nicht mehr lesbar nennt - er bleibt bezahlt und ist unsichtbar."
                        + " Das Team entfernt ihn (Erstattung nach "
                        + PFAD_ERSTATTEN_ENTFERNUNG + ") oder stellt den Platz wieder her.");
            }
        }
        return List.copyOf(klagen);
    }

    /**
     * Die Zeilen fuer die Antwort des Neuladens: je geaendertem Wert genau eine Zeile
     * "gedenken.schluessel: alt -> neu". Die Plaetze gelten nur beim Start und haben keine.
     */
    static List<String> neuladezeilen(Gedenkwerte alt, Gedenkwerte neu) {
        if (alt == null || neu == null) {
            return List.of();
        }
        List<String> zeilen = new ArrayList<>();
        nenne(zeilen, PFAD_AN, alt.an(), neu.an());
        nenne(zeilen, PFAD_TAFEL_PREIS, alt.tafelPreis(), neu.tafelPreis());
        nenne(zeilen, PFAD_ERSTATTEN_ABLEHNUNG, alt.erstattenBeiAblehnung(),
                neu.erstattenBeiAblehnung());
        nenne(zeilen, PFAD_ERSTATTEN_ENTFERNUNG, alt.erstattenBeiEntfernung(),
                neu.erstattenBeiEntfernung());
        return List.copyOf(zeilen);
    }

    private static void nenne(List<String> zeilen, String pfad, Object alt, Object neu) {
        if (!alt.equals(neu)) {
            zeilen.add(pfad + ": " + alt + " -> " + neu);
        }
    }

    /** Die Zeile im Zusammenhang - mit den Plaetzen als Rechenprobe. */
    static String rechenprobe(Gedenkwerte w) {
        return "Gedenktafeln: " + (w.an() ? "an" : "AUS (" + PFAD_AN + ")") + ", Preis "
                + w.tafelPreis() + " Mark, Ablehnung " + (w.erstattenBeiAblehnung()
                ? "erstattet" : "ohne Erstattung") + ", Entfernung "
                + (w.erstattenBeiEntfernung() ? "erstattet" : "ohne Erstattung") + ", "
                + w.plaetze().size() + " Plaetze - Rechenprobe: alle Plaetze bringen "
                + w.tafelPreis() * w.plaetze().size() + " Mark.";
    }
}
