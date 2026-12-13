package de.freimarken.paper;

import de.freimarken.kern.Pferdestand;
import de.freimarken.kern.Pferdewerte;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code stall:} [09.12.2026, Teil 7 D5, C5] - beim Start und bei jedem Neuladen
 * (uebernimmBahnC). Jeder falsche Wert: Klage, es gilt die Vorgabe. Die Bauseite (welt,
 * theke, tafel, boxen, auslauf) liest der Leser nicht und klagt nicht darueber.
 *
 * <p>Die Ruestungen prueft {@link Material#getMaterial(String)} und nicht die Registry:
 * Jene fragt den laufenden Server, dieser Leser bleibt ohne Server pruefbar (wie
 * Truhenliste).
 */
final class Stallliste {

    static final String PFAD = "stall";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_KAUFPREIS = PFAD + ".kaufpreis";
    static final String PFAD_STUFEN_HOECHSTENS = PFAD + ".stufen-hoechstens";
    static final String PFAD_STUFE_0 = PFAD + ".stufe-0";
    static final String PFAD_STUFE_5 = PFAD + ".stufe-5";
    static final String PFAD_STUFENPREIS = PFAD + ".stufenpreis";
    static final String PFAD_STUFENPREIS_TEMPO = PFAD_STUFENPREIS + ".tempo";
    static final String PFAD_STUFENPREIS_SPRUNG = PFAD_STUFENPREIS + ".sprung";
    static final String PFAD_STUFENPREIS_LEBEN = PFAD_STUFENPREIS + ".leben";
    static final String PFAD_RUESTUNG = PFAD + ".ruestung";
    static final String PFAD_FELLE = PFAD + ".felle";
    static final String PFAD_ABZEICHEN = PFAD + ".abzeichen";
    static final String PFAD_TIERARZT = PFAD + ".tierarzt";
    static final String PFAD_UMBENENNEN = PFAD + ".umbenennen";
    static final String PFAD_REICHWEITE = PFAD + ".reichweite";
    /** Das Rufen [C8]: Preis und Abklingzeit (0 = frei bzw. keine), dazu die Welten. */
    static final String PFAD_RUFEN_PREIS = PFAD + ".rufen.preis";
    static final String PFAD_RUFEN_ABKLINGZEIT = PFAD + ".rufen.abklingzeit-sekunden";
    static final String PFAD_RUF_WELTEN = PFAD + ".ruf-welten";
    /** Ab welchem Abstand das Haustier neben dem Spieler neu steht [C15]. */
    static final String PFAD_HAUSTIER_ABSTAND = PFAD + ".haustier-abstand";
    static final int HOECHSTER_HAUSTIER_ABSTAND = 64;
    /** Der Pferd-Takt [C17]: Leerlauf (0 = nie), Abstand zum Besitzer, Sperre nach Kampf. */
    static final String PFAD_LEERLAUF = PFAD + ".leerlauf-minuten";
    static final String PFAD_ABSTAND = PFAD + ".abstand-bloecke";
    static final String PFAD_KAMPF = PFAD + ".kampf-sekunden";
    /** Der Hof-Stall [O44n]: so nah am Stallplatz des eigenen Hofs ruft man ohne Abklingzeit. */
    static final String PFAD_HOF_ABSTAND = PFAD + ".hof-abstand";
    static final int HOECHSTER_HOF_ABSTAND = 64;
    /** Hoechste Abklingzeit des Rufens - ein Tag. */
    static final int HOECHSTE_ABKLINGZEIT = 86_400;
    private static final String WELTWORT = "[a-z0-9_-]{1,32}";
    /** Hoechster Preis in Mark - weit unter jedem Ueberlauf von preis * 2^4. */
    static final long HOECHSTER_PREIS = 100_000_000L;
    /** Hoechste Reichweite in Bloecken. */
    static final int HOECHSTE_REICHWEITE = 64;
    private static final String EINHEIT = "Mark";
    private static final String WORT = "[a-z_]{1,24}";

    record Ergebnis(Pferdewerte werte, Begleiterwache.Rufwerte ruf, List<String> klagen,
                    List<String> bericht) {
    }

    private Stallliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Pferdewerte v = Pferdewerte.VORGABE;
        Pferdewerte werte = v;
        Begleiterwache.Rufwerte ruf = Begleiterwache.Rufwerte.VORGABE;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe"));
        } else {
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            long kaufpreis = Wirtschaftsliste.betrag(wurzel, PFAD_KAUFPREIS, "stall-kauf",
                    v.kaufpreis(), HOECHSTER_PREIS, EINHEIT, klagen, bericht);
            int hoechstens = Jagdliste.ganz(wurzel, PFAD_STUFEN_HOECHSTENS,
                    v.stufenHoechstens(), 0, Pferdestand.HOECHSTE_STUFE, klagen, bericht);
            Pferdewerte.Wirkung stufe0 = wirkung(wurzel, PFAD_STUFE_0, v.stufe0(), klagen,
                    bericht);
            Pferdewerte.Wirkung stufe5 = wirkung(wurzel, PFAD_STUFE_5, v.stufe5(), klagen,
                    bericht);
            Map<Pferdestand.Eigenschaft, Long> stufen =
                    new EnumMap<>(Pferdestand.Eigenschaft.class);
            // Je Eigenschaft ein fester Sprungschluessel AM AUFRUF (Tafel 31am liest ihn).
            stufen.put(Pferdestand.Eigenschaft.TEMPO, Wirtschaftsliste.betrag(wurzel,
                    PFAD_STUFENPREIS_TEMPO, "stall-stufe-tempo",
                    v.stufenpreis().get(Pferdestand.Eigenschaft.TEMPO), HOECHSTER_PREIS,
                    EINHEIT, klagen, bericht));
            stufen.put(Pferdestand.Eigenschaft.SPRUNG, Wirtschaftsliste.betrag(wurzel,
                    PFAD_STUFENPREIS_SPRUNG, "stall-stufe-sprung",
                    v.stufenpreis().get(Pferdestand.Eigenschaft.SPRUNG), HOECHSTER_PREIS,
                    EINHEIT, klagen, bericht));
            stufen.put(Pferdestand.Eigenschaft.LEBEN, Wirtschaftsliste.betrag(wurzel,
                    PFAD_STUFENPREIS_LEBEN, "stall-stufe-leben",
                    v.stufenpreis().get(Pferdestand.Eigenschaft.LEBEN), HOECHSTER_PREIS,
                    EINHEIT, klagen, bericht));
            Map<String, Long> ruestung = ruestung(wurzel, v.ruestung(), klagen, bericht);
            List<String> felle = woerter(wurzel, PFAD_FELLE, v.felle(), klagen, bericht);
            List<String> abzeichen = woerter(wurzel, PFAD_ABZEICHEN, v.abzeichen(), klagen,
                    bericht);
            // Der Tierarzt bucht seit C9 echtes Geld [C10]: Sprungschutz wie die Stufen, je
            // Zahl ein fester Schluessel AM AUFRUF (Tafel 31am liest ihn; der Pfad darum
            // vorher in einer Variablen - ein Text davor verdeckte den Schluessel).
            String grundPfad = PFAD_TIERARZT + ".grund";
            String jeStufePfad = PFAD_TIERARZT + ".je-stufe";
            long tierarztGrund = Wirtschaftsliste.betrag(wurzel, grundPfad, "stall-tierarzt",
                    v.tierarztGrund(), HOECHSTER_PREIS, EINHEIT, klagen, bericht);
            long tierarztJeStufe = Wirtschaftsliste.betrag(wurzel, jeStufePfad,
                    "stall-tierarzt-je-stufe", v.tierarztJeStufe(), HOECHSTER_PREIS, EINHEIT,
                    klagen, bericht);
            long umbenennen = preis(wurzel, PFAD_UMBENENNEN, v.umbenennen(), klagen, bericht);
            int reichweite = Jagdliste.ganz(wurzel, PFAD_REICHWEITE, v.reichweite(), 1,
                    HOECHSTE_REICHWEITE, klagen, bericht);
            werte = new Pferdewerte(an, kaufpreis, hoechstens, stufe0, stufe5, stufen,
                    ruestung, felle, abzeichen, tierarztGrund, tierarztJeStufe, umbenennen,
                    reichweite);
            ruf = ruf(wurzel, klagen, bericht);
        }
        // Die Rufzeile VOR der Stallzeile: Die Stallzeile bleibt die letzte des Berichts.
        bericht.add(rufprobe(ruf));
        bericht.add(rechenprobe(werte));
        return new Ergebnis(werte, ruf, List.copyOf(klagen), List.copyOf(bericht));
    }

    /** {@code stall.rufen} und {@code stall.ruf-welten} [C8] - je falscher Wert Klage + Vorgabe. */
    private static Begleiterwache.Rufwerte ruf(ConfigurationSection wurzel, List<String> klagen,
                                               List<String> bericht) {
        Begleiterwache.Rufwerte v = Begleiterwache.Rufwerte.VORGABE;
        long preis = preis(wurzel, PFAD_RUFEN_PREIS, v.preis(), klagen, bericht);
        int abklingzeit = Jagdliste.ganz(wurzel, PFAD_RUFEN_ABKLINGZEIT,
                (int) v.abklingzeitSekunden(), 0, HOECHSTE_ABKLINGZEIT, klagen, bericht);
        List<String> welten = v.welten();
        if (!wurzel.contains(PFAD_RUF_WELTEN, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_RUF_WELTEN, "die Vorgabe"));
        } else {
            List<?> roh = wurzel.getList(PFAD_RUF_WELTEN);
            List<String> sauber = new ArrayList<>();
            if (roh == null) {
                klagen.add(PFAD_RUF_WELTEN + " ist keine Liste - es gilt die Vorgabe.");
            } else {
                for (Object eintrag : roh) {
                    String wort = eintrag == null ? "" : eintrag.toString().trim();
                    if (!wort.matches(WELTWORT)) {
                        klagen.add(PFAD_RUF_WELTEN + ": " + Wirtschaftsliste.wieGetippt(eintrag)
                                + " ist kein Weltname. Eintrag faellt.");
                    } else if (!sauber.contains(wort)) {
                        sauber.add(wort);
                    }
                }
                if (sauber.isEmpty()) {
                    klagen.add(PFAD_RUF_WELTEN + " hat keinen gueltigen Eintrag - es gilt die"
                            + " Vorgabe.");
                } else {
                    welten = sauber;
                }
            }
        }
        int abstand = Jagdliste.ganz(wurzel, PFAD_HAUSTIER_ABSTAND, v.haustierAbstand(), 4,
                HOECHSTER_HAUSTIER_ABSTAND, klagen, bericht);
        int leerlauf = Jagdliste.ganz(wurzel, PFAD_LEERLAUF, v.leerlaufMinuten(), 0, 60, klagen,
                bericht);
        int fern = Jagdliste.ganz(wurzel, PFAD_ABSTAND, v.abstandBloecke(), 16, 256, klagen,
                bericht);
        int kampf = Jagdliste.ganz(wurzel, PFAD_KAMPF, v.kampfSekunden(), 0, 120, klagen,
                bericht);
        // Der Hof-Stall [O44n]: 0 = aus, sonst so nah am Stallplatz des eigenen Hofs.
        int hof = Jagdliste.ganz(wurzel, PFAD_HOF_ABSTAND, v.hofAbstand(), 0,
                HOECHSTER_HOF_ABSTAND, klagen, bericht);
        return new Begleiterwache.Rufwerte(preis, abklingzeit, welten, abstand, leerlauf, fern,
                kampf, hof);
    }

    /** Die Startberichtzeile des Rufens - bei jedem Start und Neuladen. */
    static String rufprobe(Begleiterwache.Rufwerte r) {
        return "Stall rufen: " + (r.preis() == 0L ? "frei" : r.preis() + " " + EINHEIT)
                + ", Abklingzeit " + (r.abklingzeitSekunden() == 0L ? "keine"
                        : r.abklingzeitSekunden() + " s")
                + ", Welten " + String.join(", ", r.welten());
    }

    /** Die Neuladezeilen des Rufens - je Pfad eine, leer bei gleichen Werten. */
    static List<String> aenderungen(Begleiterwache.Rufwerte alt, Begleiterwache.Rufwerte neu) {
        return neuladezeilen(Pferdewerte.VORGABE, Pferdewerte.VORGABE, alt, neu);
    }

    /** Drei Kommazahlen; ueber dem Wildpferd gekappt mit Klage, kaputt -> Vorgabe. */
    private static Pferdewerte.Wirkung wirkung(ConfigurationSection wurzel, String pfad,
                                               Pferdewerte.Wirkung vorgabe,
                                               List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(pfad, true)) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, "die Vorgabe"));
            return vorgabe;
        }
        double tempo = komma(wurzel, pfad + ".tempo", vorgabe.tempo(),
                Pferdewerte.WILD_TEMPO, klagen);
        double sprung = komma(wurzel, pfad + ".sprung", vorgabe.sprung(),
                Pferdewerte.WILD_SPRUNG, klagen);
        double leben = komma(wurzel, pfad + ".leben", vorgabe.leben(),
                Pferdewerte.WILD_LEBEN, klagen);
        return new Pferdewerte.Wirkung(tempo, sprung, leben);
    }

    private static double komma(ConfigurationSection wurzel, String pfad, double vorgabe,
                                double wild, List<String> klagen) {
        Object roh = wurzel.get(pfad);
        if (!(roh instanceof Number zahl) || !(zahl.doubleValue() > 0.0)
                || Double.isInfinite(zahl.doubleValue())) {
            klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erwartet wird"
                    + " eine Zahl ueber 0. Es gilt " + vorgabe + ".");
            return vorgabe;
        }
        double wert = zahl.doubleValue();
        if (wert > wild) {
            klagen.add(pfad + " ist " + wert + " - mehr als das Wildpferd (" + wild + ")."
                    + " Gekappt auf " + wild + ".");
            return wild;
        }
        return wert;
    }

    /** Ein Preis ohne Sprungschutz (Ruestung, Tierarzt, Name), 0 bis HOECHSTER_PREIS. */
    private static long preis(ConfigurationSection wurzel, String pfad, long vorgabe,
                              List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(pfad, true)) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, String.valueOf(vorgabe)));
            return vorgabe;
        }
        Object roh = wurzel.get(pfad);
        if (roh instanceof Integer || roh instanceof Long) {
            long wert = ((Number) roh).longValue();
            if (wert >= 0L && wert <= HOECHSTER_PREIS) {
                return wert;
            }
        }
        klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erwartet wird"
                + " eine ganze Zahl von 0 bis " + HOECHSTER_PREIS + " " + EINHEIT + ". Es gilt "
                + vorgabe + ".");
        return vorgabe;
    }

    private static Map<String, Long> ruestung(ConfigurationSection wurzel,
                                              Map<String, Long> vorgabe,
                                              List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(PFAD_RUESTUNG, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_RUESTUNG, "die Vorgabe"));
            return vorgabe;
        }
        ConfigurationSection block = wurzel.getConfigurationSection(PFAD_RUESTUNG);
        if (block == null) {
            klagen.add(PFAD_RUESTUNG + " fehlt oder ist kein Abschnitt - es gilt die"
                    + " Vorgabe.");
            return vorgabe;
        }
        Map<String, Long> gelesen = new LinkedHashMap<>();
        for (String name : block.getKeys(false)) {
            String pfad = PFAD_RUESTUNG + "." + name;
            if (!istPferderuestung(name)) {
                klagen.add(pfad + ": " + name + " ist keine Pferderuestung (ein Gegenstand,"
                        + " dessen Name auf _horse_armor endet) - Eintrag faellt.");
                continue;
            }
            gelesen.put(name, preis(wurzel, pfad, vorgabe.getOrDefault(name, 0L), klagen,
                    bericht));
        }
        return gelesen;
    }

    /** Ein Gegenstand, dessen Name auf _horse_armor endet - ohne Server pruefbar. */
    static boolean istPferderuestung(String name) {
        return name != null && name.matches(WORT) && name.endsWith("_horse_armor")
                && Material.getMaterial(name.toUpperCase(Locale.ROOT)) != null;
    }

    private static List<String> woerter(ConfigurationSection wurzel, String pfad,
                                        List<String> vorgabe, List<String> klagen,
                                        List<String> bericht) {
        if (!wurzel.contains(pfad, true)) {
            bericht.add(Wirtschaftsliste.fehltText(pfad, "die Vorgabe"));
            return vorgabe;
        }
        List<?> roh = wurzel.getList(pfad);
        if (roh == null) {
            klagen.add(pfad + " fehlt oder ist keine Liste - es gilt die Vorgabe.");
            return vorgabe;
        }
        List<String> sauber = new ArrayList<>();
        for (Object eintrag : roh) {
            String wort = eintrag == null ? "" : eintrag.toString().trim();
            if (!vorgabe.contains(wort)) {
                klagen.add(pfad + ": " + Wirtschaftsliste.wieGetippt(eintrag) + " kennt das"
                        + " Pferd nicht - erlaubt sind " + String.join(", ", vorgabe)
                        + ". Eintrag faellt.");
            } else if (!sauber.contains(wort)) {
                sauber.add(wort);
            }
        }
        if (sauber.isEmpty()) {
            klagen.add(pfad + " hat keinen gueltigen Eintrag - es gilt die Vorgabe.");
            return vorgabe;
        }
        return sauber;
    }

    /** Die Startberichtzeile - bei jedem Start und Neuladen. */
    static String rechenprobe(Pferdewerte w) {
        StringBuilder t = new StringBuilder("Stall: ");
        t.append(w.an() ? "Kauf " + w.kaufpreis() : "aus (" + PFAD_AN + ")");
        t.append(", Stufen bis ").append(w.stufenHoechstens());
        for (Pferdestand.Eigenschaft e : Pferdestand.Eigenschaft.values()) {
            t.append(", ").append(e.schluessel()).append(' ')
                    .append(w.stufenpreis().get(e));
        }
        t.append(", Ruestung ").append(w.ruestung().isEmpty() ? "keine"
                : w.ruestung().toString());
        t.append(", Tierarzt ").append(w.tierarztGrund()).append(" + ")
                .append(w.tierarztJeStufe()).append(" je Stufe (wirkt mit dem Begleiter)");
        t.append(", Reichweite ").append(w.reichweite());
        return t.toString();
    }

    /**
     * Die Neuladezeilen: je geaenderter Wert eine Zeile, leer bei gleichen Werten.
     * Verglichen wird, was der Spieler merkt - Preise, Listen, Grenzen.
     */
    static List<String> aenderungen(Pferdewerte alt, Pferdewerte neu) {
        return neuladezeilen(alt, neu, Begleiterwache.Rufwerte.VORGABE,
                Begleiterwache.Rufwerte.VORGABE);
    }

    /**
     * DIE Neuladezeilen des Stalls [C10, F9-Auftrag] - Werte und Rufen, je geaendertem Pfad
     * eine Zeile; das Plugin nimmt sie in die Neulade-Antwort (uebernimmStall). Der
     * Stufenpreis je Eigenschaft eine Zeile.
     */
    static List<String> neuladezeilen(Pferdewerte alt, Pferdewerte neu,
                                      Begleiterwache.Rufwerte altRuf,
                                      Begleiterwache.Rufwerte neuRuf) {
        List<String> zeilen = new ArrayList<>();
        nenne(zeilen, PFAD_AN, alt.an(), neu.an());
        nenne(zeilen, PFAD_KAUFPREIS, alt.kaufpreis(), neu.kaufpreis());
        nenne(zeilen, PFAD_STUFEN_HOECHSTENS, alt.stufenHoechstens(), neu.stufenHoechstens());
        nenne(zeilen, PFAD_STUFE_0, alt.stufe0(), neu.stufe0());
        nenne(zeilen, PFAD_STUFE_5, alt.stufe5(), neu.stufe5());
        nenne(zeilen, PFAD_STUFENPREIS_TEMPO,
                alt.stufenpreis().get(Pferdestand.Eigenschaft.TEMPO),
                neu.stufenpreis().get(Pferdestand.Eigenschaft.TEMPO));
        nenne(zeilen, PFAD_STUFENPREIS_SPRUNG,
                alt.stufenpreis().get(Pferdestand.Eigenschaft.SPRUNG),
                neu.stufenpreis().get(Pferdestand.Eigenschaft.SPRUNG));
        nenne(zeilen, PFAD_STUFENPREIS_LEBEN,
                alt.stufenpreis().get(Pferdestand.Eigenschaft.LEBEN),
                neu.stufenpreis().get(Pferdestand.Eigenschaft.LEBEN));
        nenne(zeilen, PFAD_RUESTUNG, alt.ruestung(), neu.ruestung());
        nenne(zeilen, PFAD_FELLE, alt.felle(), neu.felle());
        nenne(zeilen, PFAD_ABZEICHEN, alt.abzeichen(), neu.abzeichen());
        nenne(zeilen, PFAD_TIERARZT, alt.tierarztGrund() + " + " + alt.tierarztJeStufe(),
                neu.tierarztGrund() + " + " + neu.tierarztJeStufe());
        nenne(zeilen, PFAD_UMBENENNEN, alt.umbenennen(), neu.umbenennen());
        nenne(zeilen, PFAD_REICHWEITE, alt.reichweite(), neu.reichweite());
        nenne(zeilen, PFAD_RUFEN_PREIS, altRuf.preis(), neuRuf.preis());
        nenne(zeilen, PFAD_RUFEN_ABKLINGZEIT, altRuf.abklingzeitSekunden(),
                neuRuf.abklingzeitSekunden());
        nenne(zeilen, PFAD_RUF_WELTEN, altRuf.welten(), neuRuf.welten());
        nenne(zeilen, PFAD_HAUSTIER_ABSTAND, altRuf.haustierAbstand(),
                neuRuf.haustierAbstand());
        nenne(zeilen, PFAD_LEERLAUF, altRuf.leerlaufMinuten(), neuRuf.leerlaufMinuten());
        nenne(zeilen, PFAD_ABSTAND, altRuf.abstandBloecke(), neuRuf.abstandBloecke());
        nenne(zeilen, PFAD_KAMPF, altRuf.kampfSekunden(), neuRuf.kampfSekunden());
        nenne(zeilen, PFAD_HOF_ABSTAND, altRuf.hofAbstand(), neuRuf.hofAbstand());
        return zeilen;
    }

    /**
     * Die Neulade-Antwort des Stalls [C10, F10 Offen 2]: geaenderte Werte, die Klagen und
     * jedes fehlende Blatt - NICHT die zwei Startberichtzeilen (Rufen, Rechnung), sonst
     * sagte die Antwort nie mehr "nichts geaendert".
     */
    static List<String> antwort(Pferdewerte alt, Begleiterwache.Rufwerte altRuf,
                                Ergebnis neu) {
        List<String> zeilen = new ArrayList<>(neuladezeilen(alt, neu.werte(), altRuf,
                neu.ruf()));
        zeilen.addAll(neu.klagen());
        for (String zeile : neu.bericht()) {
            if (zeile.contains(" steht nicht in deiner config.yml")) {
                zeilen.add(zeile);
            }
        }
        return zeilen;
    }

    private static void nenne(List<String> zeilen, String pfad, Object alt, Object neu) {
        if (!alt.equals(neu)) {
            zeilen.add("Neu geladen: " + pfad + " " + alt + " -> " + neu + ".");
        }
    }
}
