package de.freimarken.paper;

import de.freimarken.kern.Gravurwerte;
import de.freimarken.kern.Rennstrecke;
import de.freimarken.kern.Schmiedewerte;
import de.freimarken.kern.Verzierungswerte;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code schmied:} aus der {@code config.yml} [07.12.2026, C2] - NUR BEIM START, wie
 * {@code bundesprojekte:}: Theke und Preistafel sind ORTE, und die Preise stehen auf der
 * Tafel. Ein halb neuladbarer Abschnitt wirkte nur halb.
 *
 * <p><b>Datenvertrag mit der Bauseite</b> (Installer aus {@code config-altfurt.yml}, Abschnitt
 * {@code schmied}): {@code welt}, {@code theke: [x, y, z]} (ein Amboss) und
 * {@code tafel: [x, y, z, blick]}. Ohne Theke gibt es keinen Schmied, ohne Tafel keine Tafel.
 */
final class Schmiedeliste {

    static final String PFAD = "schmied";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_RADIUS = PFAD + ".radius";
    static final String PFAD_JE_PUNKT = PFAD + ".reparatur.je-punkt";
    static final String PFAD_MINDEST = PFAD + ".reparatur.mindestpreis";
    static final String PFAD_AUFSCHLAEGE = PFAD + ".reparatur.aufschlaege";
    static final String PFAD_ZAEHLER = PFAD + ".zaehler-zuruecksetzen";
    static final String PFAD_WELT = PFAD + ".welt";
    static final String PFAD_THEKE = PFAD + ".theke";
    static final String PFAD_TAFEL = PFAD + ".tafel";
    static final String PFAD_VERZIERUNG = PFAD + ".verzierung";
    static final String PFAD_ANWENDEN = PFAD_VERZIERUNG + ".anwenden-gebuehr";
    static final String PFAD_ENTFERNEN = PFAD_VERZIERUNG + ".entfernen-gebuehr";
    static final String PFAD_MATERIALIEN = PFAD_VERZIERUNG + ".materialien";
    static final String PFAD_MUSTER = PFAD_VERZIERUNG + ".muster";
    static final String PFAD_GRAVUR = PFAD + ".gravur";
    static final String PFAD_GRAVUR_PREIS = PFAD_GRAVUR + ".preis";
    static final String PFAD_GRAVUR_ENTFERNEN = PFAD_GRAVUR + ".entfernen-gebuehr";
    static final String PFAD_GRAVUR_LAENGE = PFAD_GRAVUR + ".hoechstlaenge";
    static final String PFAD_GRAVUR_FARBEN = PFAD_GRAVUR + ".farben";
    /** Ein Literal neben dem Musterargument von /schmied verzieren - kein Mustername. */
    static final String VERBOTENER_MUSTERNAME = "entfernen";
    /** Naeher als 3 Bloecke laege die Theke schon ausserhalb der Klickweite. */
    static final int KLEINSTER_RADIUS = 3;
    static final int GROESSTER_RADIUS = 64;

    /**
     * Was gelesen wurde.
     *
     * @param theke die Theke - leer, wenn keine eingetragen ist
     * @param tafel der Ort der Preistafel - leer, wenn keiner eingetragen ist
     */
    record Ergebnis(Schmiedewerte werte, String welt, Optional<Jagdliste.Knopf> theke,
                    Optional<Rennstrecke.Punkt> tafel, List<String> klagen,
                    List<String> bericht, Verzierungswerte verzierung, Gravurwerte gravur) {
    }

    private Schmiedeliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Schmiedewerte v = Schmiedewerte.VORGABE;
        Schmiedewerte werte = v;
        String welt = Jagdliste.VORGABE_WELT;
        Optional<Jagdliste.Knopf> theke = Optional.empty();
        Optional<Rennstrecke.Punkt> tafel = Optional.empty();
        Verzierungswerte verzierung = Verzierungswerte.VORGABE;
        Gravurwerte gravur = Gravurwerte.VORGABE;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe ohne Theke"));
        } else {
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            int radius = Jagdliste.ganz(wurzel, PFAD_RADIUS, v.radius(), KLEINSTER_RADIUS,
                    GROESSTER_RADIUS, klagen, bericht);
            long jePunkt = Wirtschaftsliste.betrag(wurzel, PFAD_JE_PUNKT, "schmied-je-punkt",
                    v.jePunkt(), Schmiedewerte.HOECHSTER_JE_PUNKT, "Mark", klagen, bericht);
            long mindest = Wirtschaftsliste.betrag(wurzel, PFAD_MINDEST,
                    "schmied-mindestpreis", v.mindestpreis(), Schmiedewerte.HOECHSTER_BETRAG,
                    "Mark", klagen, bericht);
            long zaehler = Wirtschaftsliste.betrag(wurzel, PFAD_ZAEHLER, "schmied-zaehler",
                    v.zaehlerPreis(), Schmiedewerte.HOECHSTER_BETRAG, "Mark", klagen, bericht);
            List<Schmiedewerte.Aufschlag> aufschlaege = aufschlaege(wurzel, v.aufschlaege(),
                    klagen, bericht);
            werte = new Schmiedewerte(an, radius, jePunkt, mindest, aufschlaege, zaehler);
            welt = Jagdliste.welt(wurzel, PFAD_WELT, klagen, bericht);
            theke = theke(wurzel, klagen);
            tafel = Jagdliste.aushang(wurzel, PFAD_TAFEL, klagen);
            verzierung = verzierung(wurzel, klagen, bericht);
            gravur = gravur(wurzel, klagen, bericht);
        }
        bericht.add(rechenprobe(werte, welt, theke, tafel));
        bericht.add(verzierungsprobe(verzierung));
        bericht.add(gravurprobe(gravur));
        return new Ergebnis(werte, welt, theke, tafel, List.copyOf(klagen),
                List.copyOf(bericht), verzierung, gravur);
    }

    /**
     * {@code schmied.gravur} [07.12.2026, E5]: Preis und Entfernen-Gebuehr (mit
     * Sprungschutz), {@code hoechstlaenge} und {@code farben: { name: aufpreis }}. Ein
     * Farbname muss einer der sechzehn Namen von Minecraft sein ({@code gold},
     * {@code light_purple}) - getippt wird er als ein Wort im Befehl. Eine falsche Zeile wird
     * beklagt und uebersprungen; fehlt ein Block, gilt seine Vorgabe.
     */
    static Gravurwerte gravur(ConfigurationSection wurzel, List<String> klagen,
                              List<String> bericht) {
        Gravurwerte v = Gravurwerte.VORGABE;
        if (!wurzel.contains(PFAD_GRAVUR, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_GRAVUR, "die Vorgabe"));
            return v;
        }
        long preis = Wirtschaftsliste.betrag(wurzel, PFAD_GRAVUR_PREIS, "gravur-preis",
                v.preis(), Gravurwerte.HOECHSTER_BETRAG, "Mark", klagen, bericht);
        long entfernen = Wirtschaftsliste.betrag(wurzel, PFAD_GRAVUR_ENTFERNEN,
                "gravur-entfernen", v.entfernenPreis(), Gravurwerte.HOECHSTER_BETRAG, "Mark",
                klagen, bericht);
        int laenge = Jagdliste.ganz(wurzel, PFAD_GRAVUR_LAENGE, v.hoechstlaenge(), 1,
                Gravurwerte.GROESSTE_LAENGE, klagen, bericht);
        Map<String, Long> farben = v.farben();
        ConfigurationSection block = wurzel.getConfigurationSection(PFAD_GRAVUR_FARBEN);
        if (block == null) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_GRAVUR_FARBEN, "die Vorgabe"));
        } else {
            farben = new LinkedHashMap<>();
            for (String name : block.getKeys(false)) {
                Object wert = block.get(name);
                if (!Farbtafel.istFarbname(name)) {
                    klagen.add(PFAD_GRAVUR_FARBEN + "." + name + " ist keine Farbe - erlaubt"
                            + " sind " + Farbtafel.farbnamen() + ". Uebersprungen.");
                } else if ((wert instanceof Integer || wert instanceof Long)
                        && ((Number) wert).longValue() >= 0L
                        && ((Number) wert).longValue() <= Gravurwerte.HOECHSTER_BETRAG) {
                    farben.put(name, ((Number) wert).longValue());
                } else {
                    klagen.add(PFAD_GRAVUR_FARBEN + "." + name + " ist "
                            + Wirtschaftsliste.wieGetippt(wert) + " - erwartet wird ein"
                            + " Aufpreis in Mark von 0 bis " + Gravurwerte.HOECHSTER_BETRAG
                            + ". Uebersprungen.");
                }
            }
            if (farben.isEmpty()) {
                klagen.add(PFAD_GRAVUR_FARBEN + " nennt keine brauchbare Farbe - der Schmied"
                        + " graviert dann nicht.");
            }
        }
        return new Gravurwerte(preis, entfernen, laenge, farben);
    }

    private static String gravurprobe(Gravurwerte g) {
        return "Schmied: Gravur " + g.preis() + " Mark plus Aufpreis " + g.farben()
                + ", entfernen " + g.entfernenPreis() + ", hoechstens " + g.hoechstlaenge()
                + " Zeichen - Rechenprobe gold: " + g.gravierPreis("gold")
                + ". NUR BEIM START gelesen.";
    }

    /**
     * {@code schmied.verzierung} [07.12.2026, E4]: Gebuehren (mit Sprungschutz),
     * {@code materialien: { name: aufpreis }} und {@code muster: { name: { waehrung: mark |
     * goldmark, preis: zahl, nur-mitglied: true | false } }}. Ein Mitgliedsmuster braucht
     * weder Waehrung noch Preis - die Mitgliedschaft schaltet es frei. Eine falsche Zeile
     * wird beklagt und uebersprungen; fehlt ein Block, gilt seine Vorgabe.
     */
    static Verzierungswerte verzierung(ConfigurationSection wurzel, List<String> klagen,
                                       List<String> bericht) {
        Verzierungswerte v = Verzierungswerte.VORGABE;
        if (!wurzel.contains(PFAD_VERZIERUNG, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_VERZIERUNG, "die Vorgabe"));
            return v;
        }
        long anwenden = Wirtschaftsliste.betrag(wurzel, PFAD_ANWENDEN, "verzierung-anwenden",
                v.anwendenGebuehr(), Verzierungswerte.HOECHSTER_BETRAG, "Mark", klagen,
                bericht);
        long entfernen = Wirtschaftsliste.betrag(wurzel, PFAD_ENTFERNEN,
                "verzierung-entfernen", v.entfernenGebuehr(), Verzierungswerte.HOECHSTER_BETRAG,
                "Mark", klagen, bericht);
        Map<String, Long> materialien = v.materialien();
        ConfigurationSection mat = wurzel.getConfigurationSection(PFAD_MATERIALIEN);
        if (mat == null) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_MATERIALIEN, "die Vorgabe"));
        } else {
            materialien = new LinkedHashMap<>();
            for (String name : mat.getKeys(false)) {
                Object wert = mat.get(name);
                if (!Verzierungswerte.GEGENSTAND.containsKey(name)) {
                    klagen.add(PFAD_MATERIALIEN + "." + name + " ist kein Trim-Material - erlaubt"
                            + " sind " + Verzierungswerte.GEGENSTAND.keySet() + ". Uebersprungen.");
                } else if (wert instanceof Integer || wert instanceof Long) {
                    long zahl = ((Number) wert).longValue();
                    if (zahl < 0L || zahl > Verzierungswerte.HOECHSTER_BETRAG) {
                        klagen.add(PFAD_MATERIALIEN + "." + name + " ist " + zahl + " - erwartet"
                                + " wird 0 bis " + Verzierungswerte.HOECHSTER_BETRAG
                                + ". Uebersprungen.");
                    } else {
                        materialien.put(name, zahl);
                    }
                } else {
                    klagen.add(PFAD_MATERIALIEN + "." + name + " ist "
                            + Wirtschaftsliste.wieGetippt(wert) + " - erwartet wird ein"
                            + " Aufpreis in Mark. Uebersprungen.");
                }
            }
        }
        Map<String, Verzierungswerte.Muster> muster = v.muster();
        ConfigurationSection block = wurzel.getConfigurationSection(PFAD_MUSTER);
        if (block == null) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_MUSTER, "die Vorgabe"));
        } else {
            muster = new LinkedHashMap<>();
            for (String name : block.getKeys(false)) {
                Verzierungswerte.Muster m = muster(block, name, klagen);
                if (m != null) {
                    muster.put(name, m);
                }
            }
        }
        return new Verzierungswerte(anwenden, entfernen, materialien, muster);
    }

    private static Verzierungswerte.Muster muster(ConfigurationSection block, String name,
                                                  List<String> klagen) {
        String ort = PFAD_MUSTER + "." + name;
        if (!name.matches("[a-z_]{1,32}") || name.equals(VERBOTENER_MUSTERNAME)) {
            klagen.add(ort + ": der Name muss klein geschrieben sein (a-z und _) und darf nicht "
                    + VERBOTENER_MUSTERNAME + " heissen. Uebersprungen.");
            return null;
        }
        ConfigurationSection zeile = block.getConfigurationSection(name);
        if (zeile == null) {
            klagen.add(ort + " ist " + Wirtschaftsliste.wieGetippt(block.get(name))
                    + " - erwartet wird { waehrung: mark oder goldmark, preis: zahl,"
                    + " nur-mitglied: true oder false }. Uebersprungen.");
            return null;
        }
        Object mitglied = zeile.get("nur-mitglied", Boolean.FALSE);
        if (!(mitglied instanceof Boolean nurMitglied)) {
            klagen.add(ort + ".nur-mitglied ist " + Wirtschaftsliste.wieGetippt(mitglied)
                    + " - erwartet wird true oder false. Uebersprungen.");
            return null;
        }
        if (nurMitglied && !zeile.contains("waehrung") && !zeile.contains("preis")) {
            return new Verzierungswerte.Muster(name, Verzierungswerte.Waehrung.MARK, 0L, true);
        }
        Object wort = zeile.get("waehrung");
        Verzierungswerte.Waehrung waehrung = "mark".equals(wort) ? Verzierungswerte.Waehrung.MARK
                : "goldmark".equals(wort) ? Verzierungswerte.Waehrung.GOLDMARK : null;
        Object preis = zeile.get("preis");
        if (waehrung == null || !(preis instanceof Integer || preis instanceof Long)
                || ((Number) preis).longValue() < 0L
                || ((Number) preis).longValue() > Verzierungswerte.HOECHSTER_BETRAG) {
            klagen.add(ort + ": waehrung ist " + Wirtschaftsliste.wieGetippt(wort) + ", preis ist "
                    + Wirtschaftsliste.wieGetippt(preis) + " - erwartet wird waehrung: mark"
                    + " oder goldmark und preis: 0 bis " + Verzierungswerte.HOECHSTER_BETRAG
                    + ". Uebersprungen.");
            return null;
        }
        return new Verzierungswerte.Muster(name, waehrung, ((Number) preis).longValue(),
                nurMitglied);
    }

    private static String verzierungsprobe(Verzierungswerte v) {
        List<String> mark = new ArrayList<>();
        List<String> gold = new ArrayList<>();
        List<String> mitglied = new ArrayList<>();
        for (Verzierungswerte.Muster m : v.muster().values()) {
            if (m.nurMitglied()) {
                mitglied.add(m.name());
            } else if (m.waehrung() == Verzierungswerte.Waehrung.GOLDMARK) {
                gold.add(m.name() + " " + m.preis());
            } else {
                mark.add(m.name() + " " + m.preis());
            }
        }
        return "Schmied: Verzierung anbringen " + v.anwendenGebuehr() + " Mark plus Aufpreis "
                + v.materialien() + ", entfernen " + v.entfernenGebuehr() + " - Rechenprobe"
                + " netherite: " + v.anwendenPreis("netherite") + ". Muster in Mark " + mark
                + ", in Goldmark " + gold + ", nur fuer Mitglieder " + mitglied
                + ". NUR BEIM START gelesen.";
    }

    /**
     * Die Aufschlaege - je Zeile {@code { gegenstaende: muster, prozent: zahl }}. Ein Stern
     * nur am Ende. Eine falsche Zeile wird beklagt und uebersprungen.
     */
    private static List<Schmiedewerte.Aufschlag> aufschlaege(ConfigurationSection wurzel,
            List<Schmiedewerte.Aufschlag> vorgabe, List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(PFAD_AUFSCHLAEGE, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_AUFSCHLAEGE, "netherite_* 150 %"));
            return vorgabe;
        }
        List<Schmiedewerte.Aufschlag> gelesen = new ArrayList<>();
        int nummer = 0;
        for (Map<?, ?> zeile : wurzel.getMapList(PFAD_AUFSCHLAEGE)) {
            nummer++;
            Object muster = zeile.get("gegenstaende");
            Object prozent = zeile.get("prozent");
            if (muster instanceof String m && !m.isBlank()
                    && m.indexOf('*') == (m.endsWith("*") ? m.length() - 1 : -1)
                    && m.equals(m.trim().toLowerCase(java.util.Locale.ROOT))
                    && prozent instanceof Integer p && p >= 0
                    && p <= Schmiedewerte.HOECHSTES_PROZENT) {
                gelesen.add(new Schmiedewerte.Aufschlag(m, p));
            } else {
                klagen.add(PFAD_AUFSCHLAEGE + " Zeile " + nummer + " ist "
                        + Wirtschaftsliste.wieGetippt(zeile) + " - erwartet wird { gegenstaende:"
                        + " name oder anfang_*, prozent: 0 bis " + Schmiedewerte.HOECHSTES_PROZENT
                        + " }. Uebersprungen.");
            }
        }
        return List.copyOf(gelesen);
    }

    private static Optional<Jagdliste.Knopf> theke(ConfigurationSection wurzel,
            List<String> klagen) {
        if (!wurzel.contains(PFAD_THEKE, true)) {
            return Optional.empty();
        }
        ConfigurationSection block = wurzel.getConfigurationSection(PFAD);
        int[] ort = block == null ? null : Fundliste.drei(block, PFAD, "theke", klagen);
        return ort == null ? Optional.empty()
                : Optional.of(new Jagdliste.Knopf(ort[0], ort[1], ort[2]));
    }

    private static String rechenprobe(Schmiedewerte werte, String welt,
            Optional<Jagdliste.Knopf> theke, Optional<Rennstrecke.Punkt> tafel) {
        if (!werte.an()) {
            return "Schmied: aus (" + PFAD_AN + "). NUR BEIM START gelesen.";
        }
        return "Schmied: Reparatur " + werte.jePunkt() + " Mark je Punkt, mindestens "
                + werte.mindestpreis() + ", Aufschlaege " + werte.aufschlaege().stream()
                        .map(a -> a.muster() + " " + a.prozent() + " %").toList()
                + " - Rechenprobe Diamantspitzhacke 1561 Punkte = "
                + werte.reparaturpreis("diamond_pickaxe", 1561) + ", Netheritspitzhacke 2031"
                + " Punkte = " + werte.reparaturpreis("netherite_pickaxe", 2031)
                + ". Zaehler zuruecksetzen " + werte.zaehlerPreis() + ". Befehle im Umkreis "
                + werte.radius() + " um die Theke in " + welt + " "
                + theke.map(Jagdliste.Knopf::text).orElse("(keine - KEIN Schmied)")
                + ", Tafel " + tafel.map(p -> p.x() + " " + p.y() + " " + p.z())
                        .orElse("keine") + ". NUR BEIM START gelesen.";
    }
}
