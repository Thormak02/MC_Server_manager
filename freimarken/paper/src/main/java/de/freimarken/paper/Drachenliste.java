package de.freimarken.paper;

import de.freimarken.kern.Drachenwerte;
import de.freimarken.kern.Flugbahn;
import de.freimarken.kern.Reisekostenwerte;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code drachenfluege:} [11.12.2026, E40] - beim Start und bei jedem Neuladen. Ein
 * falscher Wert klagt, und es gilt die Vorgabe; eine kaputte Route klagt und faellt weg.
 * Die Routen kommen von der Bauseite ({@code routen:}).
 *
 * <p><b>Die Preisregel</b> (Nutzer 11.12.2026: teurer als ein Teleport) steht HIER und
 * nirgends sonst: Jede Route muss mehr kosten als die Warp-Reisekosten ihres Ziels
 * ({@code vergleich-welt}, sonst der allgemeine Warp). Eine billigere Route klagt beim Start
 * und beim Neuladen - der Preis gilt trotzdem, entscheiden soll der Betreiber.
 */
final class Drachenliste {

    static final String PFAD = "drachenfluege";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_FREISCHALTUNG = PFAD + ".freischaltung-goldmark";
    static final String PFAD_PREIS = PFAD + ".preis-vorgabe";
    static final String PFAD_MIN = PFAD + ".sekunden-mindestens";
    static final String PFAD_MAX = PFAD + ".sekunden-hoechstens";
    static final String PFAD_KAMPF = PFAD + ".kampf-sekunden";
    static final String PFAD_GLEICHZEITIG = PFAD + ".hoechstens-gleichzeitig";
    static final String PFAD_LANDESCHUTZ = PFAD + ".landeschutz-sekunden";
    static final String PFAD_REICHWEITE = PFAD + ".reichweite";
    static final String PFAD_MODELL = PFAD + ".modell";
    static final String PFAD_GROESSE = PFAD + ".modell-groesse";
    static final String PFAD_ROUTEN = PFAD + ".routen";
    static final String PFAD_TEMPO = PFAD + ".bloecke-je-sekunde";

    private static final Pattern KENNUNG = Pattern.compile("[a-z0-9-]+");
    private static final Pattern GEGENSTAND = Pattern.compile("[a-z0-9_]+");

    record Ergebnis(Drachenwerte werte, List<String> klagen, List<String> bericht) {
    }

    private Drachenliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel, Reisekostenwerte reise,
                                     String ankunftswelt) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Drachenwerte v = Drachenwerte.VORGABE;
        Drachenwerte werte = v;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe"));
        } else {
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            long gold = Wirtschaftsliste.betrag(wurzel, PFAD_FREISCHALTUNG,
                    "drachenflug-freischaltung", v.freischaltGoldmark(),
                    Drachenwerte.HOECHSTE_GOLDMARK, "Goldmark", klagen, bericht);
            long preis = Wirtschaftsliste.betrag(wurzel, PFAD_PREIS, "drachenflug-preis",
                    v.preisVorgabe(), Drachenwerte.HOECHSTER_PREIS, "Mark", klagen, bericht);
            int min = Jagdliste.ganz(wurzel, PFAD_MIN, v.sekundenMindestens(),
                    Drachenwerte.KUERZESTE_SEKUNDEN, Drachenwerte.LAENGSTE_SEKUNDEN, klagen,
                    bericht);
            int max = Jagdliste.ganz(wurzel, PFAD_MAX, v.sekundenHoechstens(),
                    Drachenwerte.KUERZESTE_SEKUNDEN, Drachenwerte.LAENGSTE_SEKUNDEN, klagen,
                    bericht);
            if (max < min) {
                klagen.add(PFAD_MAX + " (" + max + ") liegt unter " + PFAD_MIN + " (" + min
                        + ") - es gilt " + min + " fuer beide.");
                max = min;
            }
            int kampf = Jagdliste.ganz(wurzel, PFAD_KAMPF, (int) v.kampfSekunden(), 0, 600,
                    klagen, bericht);
            int gleichzeitig = Jagdliste.ganz(wurzel, PFAD_GLEICHZEITIG,
                    v.hoechstensGleichzeitig(), 0, 1000, klagen, bericht);
            int schutz = Jagdliste.ganz(wurzel, PFAD_LANDESCHUTZ, v.landeschutzSekunden(), 0,
                    60, klagen, bericht);
            int reichweite = Jagdliste.ganz(wurzel, PFAD_REICHWEITE, v.reichweite(), 1, 64,
                    klagen, bericht);
            String modell = modell(wurzel, v.modell(), klagen, bericht);
            double groesse = kommazahl(wurzel, PFAD_GROESSE, v.groesse(), 0.1, 16.0, klagen,
                    bericht);
            double tempo = kommazahl(wurzel, PFAD_TEMPO, v.bloeckeJeSekunde(),
                    Drachenwerte.LANGSAMSTE_BLOECKE, Drachenwerte.SCHNELLSTE_BLOECKE, klagen,
                    bericht);
            Map<String, Drachenwerte.Route> routen = routen(wurzel, preis, min, max, tempo,
                    klagen);
            werte = new Drachenwerte(an, gold, preis, min, max, kampf, gleichzeitig, schutz,
                    reichweite, modell, groesse, tempo, routen);
        }
        klagen.addAll(preisregel(werte, reise, ankunftswelt));
        bericht.add("Drachenfluege: " + (werte.an() ? "an" : "AUS (" + PFAD_AN + ")")
                + ", Freischaltung " + werte.freischaltGoldmark() + " Goldmark, "
                + werte.routen().size() + " Routen, " + werte.sekundenMindestens() + " bis "
                + werte.sekundenHoechstens() + " s, hoechstens "
                + (werte.hoechstensGleichzeitig() == 0 ? "unbegrenzt"
                : werte.hoechstensGleichzeitig()) + " zugleich.");
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    /**
     * Die Preisregel - die EINE Stelle: Jede Route kostet mehr als der Warp zu ihrem Ziel.
     *
     * @return je zu billiger Route eine Klage
     */
    static List<String> preisregel(Drachenwerte werte, Reisekostenwerte reise,
                                   String ankunftswelt) {
        List<String> klagen = new ArrayList<>();
        if (werte == null || reise == null) {
            return klagen;
        }
        for (Drachenwerte.Route r : werte.routen().values().stream()
                .sorted(java.util.Comparator.comparing(Drachenwerte.Route::id)).toList()) {
            long warp = vergleichspreis(r, reise, ankunftswelt);
            if (r.preis() <= warp) {
                klagen.add(PFAD_ROUTEN + "." + r.id() + ": Der Flug kostet " + r.preis()
                        + " Mark und damit nicht mehr als die Reise per Warp (" + warp
                        + " Mark) - ein Drachenflug soll teurer sein als ein Teleport."
                        + " Preis anheben (" + PFAD_ROUTEN + "." + r.id() + ".preis oder "
                        + PFAD_PREIS + ").");
            }
        }
        return klagen;
    }

    /** Der Warp-Preis zum Ziel dieser Route - ohne Vergleichswelt der allgemeine Warp. */
    static long vergleichspreis(Drachenwerte.Route r, Reisekostenwerte reise,
                                String ankunftswelt) {
        if (r.vergleichWelt().isEmpty()) {
            return reise.warp();
        }
        return reise.preis(Reisekostenwerte.Weg.WARP_WELT, r.vergleichWelt(), ankunftswelt);
    }

    private static String modell(ConfigurationSection wurzel, String vorgabe,
                                 List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(PFAD_MODELL, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_MODELL, vorgabe));
            return vorgabe;
        }
        String roh = wurzel.getString(PFAD_MODELL, "");
        String s = roh == null ? "" : roh.trim().toLowerCase(java.util.Locale.ROOT);
        if (!GEGENSTAND.matcher(s).matches()) {
            klagen.add(PFAD_MODELL + " ist " + Wirtschaftsliste.wieGetippt(roh)
                    + " - erwartet ist ein Gegenstand wie dragon_head. Es gilt " + vorgabe
                    + ".");
            return vorgabe;
        }
        return s;
    }

    private static double kommazahl(ConfigurationSection wurzel, String pfad, double vorgabe,
                                    double kleinste, double groesste, List<String> klagen,
                                    List<String> bericht) {
        if (!wurzel.contains(pfad, true)) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, String.valueOf(vorgabe)));
            return vorgabe;
        }
        Object roh = wurzel.get(pfad);
        if (!(roh instanceof Number n) || !(n.doubleValue() >= kleinste)
                || !(n.doubleValue() <= groesste)) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh)
                    + " - erlaubt ist eine Zahl von " + kleinste + " bis " + groesste
                    + ". Es gilt " + vorgabe + ".");
            return vorgabe;
        }
        return n.doubleValue();
    }

    private static Map<String, Drachenwerte.Route> routen(ConfigurationSection wurzel,
                                                         long preisVorgabe, int min, int max,
                                                         double tempo, List<String> klagen) {
        Map<String, Drachenwerte.Route> routen = new LinkedHashMap<>();
        ConfigurationSection abschnitt = wurzel.getConfigurationSection(PFAD_ROUTEN);
        if (abschnitt == null) {
            return routen;
        }
        for (String id : abschnitt.getKeys(false)) {
            String pfad = PFAD_ROUTEN + "." + id;
            ConfigurationSection r = abschnitt.getConfigurationSection(id);
            if (!KENNUNG.matcher(id).matches() || r == null) {
                klagen.add(pfad + ": Kennung nur aus a-z, 0-9 und - und mit Werten darunter"
                        + " - die Route faellt weg.");
                continue;
            }
            try {
                routen.put(id, route(id, pfad, r, preisVorgabe, min, max, tempo, klagen));
            } catch (IllegalArgumentException kaputt) {
                klagen.add(pfad + ": " + kaputt.getMessage() + " - die Route faellt weg.");
            }
        }
        return routen;
    }

    private static Drachenwerte.Route route(String id, String pfad, ConfigurationSection r,
                                           long preisVorgabe, int min, int max,
                                           double tempo, List<String> klagen) {
        String name = text(r, "name");
        String figur = text(r, "figur");
        String welt = text(r, "welt");
        if (name.isEmpty() || !KENNUNG.matcher(figur).matches() || welt.isEmpty()) {
            throw new IllegalArgumentException("name, figur (Kennung der Flugstelle) und welt"
                    + " sind Pflicht");
        }
        List<Drachenwerte.Punkt> punkte = new ArrayList<>();
        for (Object roh : r.getList("punkte", List.of())) {
            punkte.add(punkt(roh, 3));
        }
        if (punkte.size() < 2) {
            throw new IllegalArgumentException("punkte braucht mindestens zwei [x, y, z]");
        }
        List<?> landeroh = r.getList("landung", List.of());
        if (landeroh.size() != 4) {
            throw new IllegalArgumentException("landung braucht [x, y, z, blick]");
        }
        Drachenwerte.Punkt landung = punkt(landeroh.subList(0, 3), 3);
        float blick = zahl(landeroh.get(3)).floatValue();
        long preis = preisVorgabe;
        if (r.contains("preis", true)) {
            Object p = r.get("preis");
            if (!(p instanceof Number n) || n.longValue() < 0L
                    || n.longValue() > Drachenwerte.HOECHSTER_PREIS
                    || n.doubleValue() != Math.floor(n.doubleValue())) {
                klagen.add(pfad + ".preis ist " + Wirtschaftsliste.wieGetippt(p) + " - erlaubt"
                        + " sind 0 bis " + Drachenwerte.HOECHSTER_PREIS + " Mark. Es gilt "
                        + PFAD_PREIS + " (" + preisVorgabe + ").");
            } else {
                preis = n.longValue();
            }
        }
        int sekunden = (int) Math.round(new Flugbahn(punkte).laenge() / tempo);
        if (r.contains("sekunden", true)) {
            Object s = r.get("sekunden");
            if (!(s instanceof Number n) || n.doubleValue() != Math.floor(n.doubleValue())
                    || n.longValue() < 1L || n.longValue() > Drachenwerte.LAENGSTE_SEKUNDEN) {
                klagen.add(pfad + ".sekunden ist " + Wirtschaftsliste.wieGetippt(s)
                        + " - erlaubt sind ganze Sekunden von 1 bis "
                        + Drachenwerte.LAENGSTE_SEKUNDEN + ". Es gilt die Bahnlaenge mit "
                        + PFAD_TEMPO + " (" + sekunden + " s).");
            } else {
                sekunden = n.intValue();
            }
        }
        int geklemmt = Math.max(min, Math.min(max, sekunden));
        String vergleich = text(r, "vergleich-welt").toLowerCase(java.util.Locale.ROOT);
        String ding = text(r, "gegenstand");
        if (ding.isEmpty() || !GEGENSTAND.matcher(ding).matches()) {
            ding = "elytra";
        }
        return new Drachenwerte.Route(id, name, figur, welt, preis, geklemmt, vergleich,
                punkte, landung, blick, ding);
    }

    private static String text(ConfigurationSection r, String schluessel) {
        String s = r.getString(schluessel, "");
        return s == null ? "" : s.trim();
    }

    private static Drachenwerte.Punkt punkt(Object roh, int laenge) {
        if (!(roh instanceof List<?> l) || l.size() != laenge) {
            throw new IllegalArgumentException("ein Punkt ist kein [x, y, z]: "
                    + Wirtschaftsliste.wieGetippt(roh));
        }
        return new Drachenwerte.Punkt(zahl(l.get(0)).doubleValue(),
                zahl(l.get(1)).doubleValue(), zahl(l.get(2)).doubleValue());
    }

    private static Number zahl(Object roh) {
        if (roh instanceof Number n) {
            return n;
        }
        throw new IllegalArgumentException("keine Zahl: " + Wirtschaftsliste.wieGetippt(roh));
    }

    /** Je geaendertem Wert eine Zeile fuer die Neulade-Antwort. */
    static List<String> neuladezeilen(Drachenwerte alt, Drachenwerte neu) {
        if (alt == null || neu == null) {
            return List.of();
        }
        List<String> zeilen = new ArrayList<>();
        nenne(zeilen, PFAD_AN, alt.an(), neu.an());
        nenne(zeilen, PFAD_FREISCHALTUNG, alt.freischaltGoldmark(), neu.freischaltGoldmark());
        nenne(zeilen, PFAD_PREIS, alt.preisVorgabe(), neu.preisVorgabe());
        nenne(zeilen, PFAD_MIN, alt.sekundenMindestens(), neu.sekundenMindestens());
        nenne(zeilen, PFAD_MAX, alt.sekundenHoechstens(), neu.sekundenHoechstens());
        nenne(zeilen, PFAD_KAMPF, alt.kampfSekunden(), neu.kampfSekunden());
        nenne(zeilen, PFAD_GLEICHZEITIG, alt.hoechstensGleichzeitig(),
                neu.hoechstensGleichzeitig());
        nenne(zeilen, PFAD_LANDESCHUTZ, alt.landeschutzSekunden(), neu.landeschutzSekunden());
        nenne(zeilen, PFAD_REICHWEITE, alt.reichweite(), neu.reichweite());
        nenne(zeilen, PFAD_MODELL, alt.modell(), neu.modell());
        nenne(zeilen, PFAD_GROESSE, alt.groesse(), neu.groesse());
        nenne(zeilen, PFAD_TEMPO, alt.bloeckeJeSekunde(), neu.bloeckeJeSekunde());
        nenne(zeilen, PFAD_ROUTEN, alt.routen().size(), neu.routen().size());
        return List.copyOf(zeilen);
    }

    private static void nenne(List<String> zeilen, String pfad, Object alt, Object neu) {
        if (!alt.equals(neu)) {
            zeilen.add(pfad + ": " + alt + " -> " + neu);
        }
    }
}
