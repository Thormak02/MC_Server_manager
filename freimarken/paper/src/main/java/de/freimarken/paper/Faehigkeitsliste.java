package de.freimarken.paper;

import de.freimarken.kern.Faehigkeitsart;
import de.freimarken.kern.Faehigkeitswerte;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest die Faehigkeiten unter {@code berufsstufen:} [08.12.2026, E2, J2] - aufgerufen von
 * {@link Berufsstufenliste}, also auch beim Neuladen. Ein fehlender Teil laesst dessen
 * Vorgabe gelten; ein falscher Eintrag faellt mit Klage weg, der Rest gilt.
 */
final class Faehigkeitsliste {

    private static final Pattern BERUF = Pattern.compile("[a-z][a-z0-9_-]{0,31}");
    private static final Pattern MATERIAL = Pattern.compile("\\*?[a-z0-9_]+\\*?");

    private Faehigkeitsliste() {
    }

    /**
     * @param gilt das Berufsverzeichnis, das JETZT gilt: Jeder Beruf der Zuordnung muss
     *             darin ein GRUNDBERUF sein - ein Tippfehler oder eine Spezialisierung
     *             machte die Faehigkeit sonst stumm unerreichbar
     */
    static Faehigkeitswerte lies(ConfigurationSection wurzel,
                                 de.freimarken.kern.Berufsverzeichnis gilt,
                                 List<String> klagen, List<String> bericht) {
        if (gilt == null) {
            throw new IllegalArgumentException("Ohne Berufsverzeichnis keine Zuordnung");
        }
        Faehigkeitswerte v = Faehigkeitswerte.VORGABE;
        return new Faehigkeitswerte(zuordnung(wurzel, v, gilt, klagen, bericht),
                werkzeug(wurzel, v, klagen, bericht), nurLinks(wurzel, v, klagen, bericht),
                werte(wurzel, klagen, bericht));
    }

    private static Map<String, Map<Integer, Faehigkeitsart>> zuordnung(
            ConfigurationSection wurzel, Faehigkeitswerte v,
            de.freimarken.kern.Berufsverzeichnis gilt, List<String> klagen,
            List<String> bericht) {
        ConfigurationSection a = wurzel.getConfigurationSection(Faehigkeitswerte.PFAD_ZUORDNUNG);
        if (a == null) {
            bericht.add(Faehigkeitswerte.PFAD_ZUORDNUNG + " fehlt - es gilt die Zuordnung der"
                    + " Vorgabe.");
            // Auch die Vorgabe durch DENSELBEN Riegel: Ein Server ohne Bauer hat keinen.
            // Bericht statt Klage - der Betreiber hat diese Zeile nicht geschrieben.
            Map<String, Map<Integer, Faehigkeitsart>> z = new TreeMap<>();
            v.zuordnung().forEach((beruf, stufen) -> {
                if (grundberuf(Faehigkeitswerte.PFAD_ZUORDNUNG + "." + beruf, beruf, gilt,
                        bericht)) {
                    z.put(beruf, stufen);
                }
            });
            return z;
        }
        Map<String, Map<Integer, Faehigkeitsart>> z = new TreeMap<>();
        Set<Faehigkeitsart> gesehen = EnumSet.noneOf(Faehigkeitsart.class);
        for (String beruf : new TreeSet<>(a.getKeys(false))) {
            String pfad = Faehigkeitswerte.PFAD_ZUORDNUNG + "." + beruf;
            ConfigurationSection je = a.getConfigurationSection(beruf);
            if (!BERUF.matcher(beruf).matches() || je == null) {
                klagen.add(pfad + ": kein Beruf mit Stufen (je Stufe 1 bis 9 eine Faehigkeit)"
                        + " - Eintrag faellt weg.");
                continue;
            }
            if (!grundberuf(pfad, beruf, gilt, klagen)) {
                continue;
            }
            Map<Integer, Faehigkeitsart> stufen = new TreeMap<>();
            for (String stufe : new TreeSet<>(je.getKeys(false))) {
                String name = je.getString(stufe, "");
                Optional<Faehigkeitsart> art = Faehigkeitsart.von(name);
                if (!stufe.matches("[1-9]")) {
                    klagen.add(pfad + "." + stufe + ": Schluessel ist die Stufe 1 bis 9 -"
                            + " Eintrag faellt weg.");
                } else if (art.isEmpty()) {
                    klagen.add(pfad + "." + stufe + ": \"" + name + "\" ist keine Faehigkeit."
                            + " Es gibt: " + alleNamen() + " - Eintrag faellt weg.");
                } else if (!gesehen.add(art.get())) {
                    klagen.add(pfad + "." + stufe + ": " + name + " haengt schon an einer"
                            + " anderen Stelle - Eintrag faellt weg.");
                } else {
                    stufen.put(Integer.parseInt(stufe), art.get());
                }
            }
            z.put(beruf, stufen);
        }
        return z;
    }

    /** Ob der Beruf ein Grundberuf aus berufe.liste ist - sonst Klage. */
    private static boolean grundberuf(String pfad, String beruf,
                                      de.freimarken.kern.Berufsverzeichnis gilt,
                                      List<String> klagen) {
        if (gilt.istGrundberuf(beruf)) {
            return true;
        }
        klagen.add(pfad + ": \"" + beruf + "\" ist kein Grundberuf aus berufe.liste (Stufen"
                + " und Faehigkeiten gibt es nur je Grundberuf) - Eintrag faellt weg.");
        return false;
    }

    private static Map<String, List<String>> werkzeug(ConfigurationSection wurzel,
            Faehigkeitswerte v, List<String> klagen, List<String> bericht) {
        ConfigurationSection a = wurzel.getConfigurationSection(Faehigkeitswerte.PFAD_WERKZEUG);
        if (a == null) {
            bericht.add(Faehigkeitswerte.PFAD_WERKZEUG + " fehlt - es gelten die Werkzeuge der"
                    + " Vorgabe.");
            return v.werkzeug();
        }
        Map<String, List<String>> w = new TreeMap<>();
        for (String beruf : new TreeSet<>(a.getKeys(false))) {
            List<String> gut = new ArrayList<>();
            for (String m : a.getStringList(beruf)) {
                String klein = m.trim().toLowerCase(Locale.ROOT);
                if (MATERIAL.matcher(klein).matches()) {
                    gut.add(klein);
                } else {
                    klagen.add(Faehigkeitswerte.PFAD_WERKZEUG + "." + beruf + ": \"" + m
                            + "\" ist kein Materialmuster (a-z, 0-9, _ und * vorn oder"
                            + " hinten) - faellt weg.");
                }
            }
            w.put(beruf, List.copyOf(gut));
        }
        return w;
    }

    private static Set<String> nurLinks(ConfigurationSection wurzel, Faehigkeitswerte v,
                                        List<String> klagen, List<String> bericht) {
        if (!wurzel.isList(Faehigkeitswerte.PFAD_NUR_LINKS)) {
            if (wurzel.contains(Faehigkeitswerte.PFAD_NUR_LINKS)) {
                klagen.add(Faehigkeitswerte.PFAD_NUR_LINKS + " ist keine Liste - es gilt die"
                        + " Vorgabe " + new TreeSet<>(v.nurLinks()) + ".");
            } else {
                bericht.add(Faehigkeitswerte.PFAD_NUR_LINKS + " fehlt - es gilt die Vorgabe "
                        + new TreeSet<>(v.nurLinks()) + ".");
            }
            return v.nurLinks();
        }
        Set<String> s = new TreeSet<>();
        for (String b : wurzel.getStringList(Faehigkeitswerte.PFAD_NUR_LINKS)) {
            s.add(b.trim().toLowerCase(Locale.ROOT));
        }
        return s;
    }

    private static Map<Faehigkeitsart, Faehigkeitswerte.Einstellung> werte(
            ConfigurationSection wurzel, List<String> klagen, List<String> bericht) {
        Map<Faehigkeitsart, Faehigkeitswerte.Einstellung> e = new EnumMap<>(Faehigkeitsart.class);
        ConfigurationSection a = wurzel.getConfigurationSection(Faehigkeitswerte.PFAD_WERTE);
        if (a != null) {
            for (String name : a.getKeys(false)) {
                if (Faehigkeitsart.von(name).isEmpty() || !a.isConfigurationSection(name)) {
                    klagen.add(Faehigkeitswerte.PFAD_WERTE + "." + name + ": keine Faehigkeit"
                            + " mit Werten - faellt weg. Es gibt: " + alleNamen());
                }
            }
        }
        for (Faehigkeitsart art : Faehigkeitsart.values()) {
            Faehigkeitswerte.Einstellung vorgabe = Faehigkeitswerte.Einstellung.vorgabe(art);
            String pfad = Faehigkeitswerte.PFAD_WERTE + "." + art.schluessel();
            if (!wurzel.isConfigurationSection(pfad)) {
                if (art.gebaut()) {
                    bericht.add(pfad + " fehlt - es gelten die Werte der Vorgabe.");
                }
                e.put(art, vorgabe);
                continue;
            }
            int dauer;
            if (art.sofort()) {
                // Sofort heisst sofort: Eine Dauer haette keinen Ablauf, der sie beendet.
                dauer = 0;
                if (wurzel.contains(pfad + ".dauer")) {
                    klagen.add(pfad + ".dauer: " + art.schluessel() + " wirkt sofort und hat"
                            + " keine Dauer - faellt weg.");
                }
            } else {
                dauer = Jagdliste.ganz(wurzel, pfad + ".dauer", vorgabe.dauer(), 1,
                        Faehigkeitsart.HOECHSTE_DAUER, klagen, bericht);
            }
            int abkling = Jagdliste.ganz(wurzel, pfad + ".abklingzeit", vorgabe.abklingzeit(),
                    0, Faehigkeitsart.HOECHSTE_ABKLINGZEIT, klagen, bericht);
            Map<String, Integer> zahlen = new LinkedHashMap<>();
            for (Faehigkeitsart.Zahl z : art.zahlen()) {
                zahlen.put(z.name(), Jagdliste.ganz(wurzel, pfad + "." + z.name(), z.vorgabe(),
                        z.min(), z.max(), klagen, bericht));
            }
            if (zahlen.containsKey("warten-von") && zahlen.containsKey("warten-bis")
                    && zahlen.get("warten-von") > zahlen.get("warten-bis")) {
                klagen.add(pfad + ": warten-von " + zahlen.get("warten-von") + " ist groesser"
                        + " als warten-bis " + zahlen.get("warten-bis") + " - es gelten beide"
                        + " Vorgaben.");
                zahlen.put("warten-von", vorgabe.zahl("warten-von"));
                zahlen.put("warten-bis", vorgabe.zahl("warten-bis"));
            }
            List<String> liste = vorgabe.liste();
            if (art.listenname() != null) {
                String lp = pfad + "." + art.listenname();
                if (wurzel.isList(lp)) {
                    List<String> gut = new ArrayList<>();
                    for (String m : wurzel.getStringList(lp)) {
                        String klein = m.trim().toLowerCase(Locale.ROOT);
                        List<String> erlaubt = art.erlaubteListe();
                        if (erlaubt != null && klein.matches("[a-z0-9_]+")
                                && !erlaubt.contains(klein)) {
                            // Pflanzen: nur Feldfruechte, die an IHREM Platz reifen
                            // (Staengel tragen auf den Nachbarblock, Rohr/Bambus/Kaktus
                            // wachsen in neue Bloecke, Setzlinge in fremden Luftraum).
                            // Lockruf: nur Nutztiere. Feldwerkbank: nur ihre Oberflaechen.
                            klagen.add(lp + ": \"" + m + "\" ist hier nicht erlaubt (erlaubt: "
                                    + String.join(", ", erlaubt) + ") - faellt weg.");
                        } else if (klein.matches("[a-z0-9_]+")
                                || (art.listeMitMustern() && MATERIAL.matcher(klein).matches())) {
                            gut.add(klein);
                        } else {
                            klagen.add(lp + ": \"" + m + "\" ist kein Materialname - faellt"
                                    + " weg.");
                        }
                    }
                    liste = gut;
                } else {
                    bericht.add(lp + " fehlt - es gilt die Liste der Vorgabe.");
                }
            }
            boolean imWettbewerb = art.angelt() && Jagdliste.janein(wurzel,
                    pfad + ".im-wettbewerb", false, klagen, bericht);
            e.put(art, new Faehigkeitswerte.Einstellung(dauer, abkling, zahlen, liste,
                    imWettbewerb, welten(wurzel, pfad + ".welten", bekannteWelten(wurzel),
                            art.vorgabeWelten(), klagen),
                    tabelle(wurzel, art, pfad, vorgabe, klagen, bericht)));
        }
        return e;
    }

    /**
     * Die Gewichtstabelle einer Art [J4b, Tiefseefang: {@code schaetze}] - Name -&gt; Gewicht
     * 1 bis {@link de.freimarken.kern.Angelwerte#HOECHSTES_GEWICHT}. Nur nackte
     * Materialnamen (ein Name mit Komponenten wie {@code [enchantments=...]} ist keiner),
     * und nie etwas Verzauberbares ({@link Faehigkeitsart#verzauberbar}): Klage, die Zeile
     * faellt weg. Fehlt die Tabelle, gilt die Vorgabe; bleibt nichts, ist sie leer (dann
     * tauscht die Art nichts).
     */
    private static Map<String, Integer> tabelle(ConfigurationSection wurzel,
            Faehigkeitsart art, String pfad, Faehigkeitswerte.Einstellung vorgabe,
            List<String> klagen, List<String> bericht) {
        if (art.tabellenname() == null) {
            return Map.of();
        }
        String tp = pfad + "." + art.tabellenname();
        ConfigurationSection t = wurzel.getConfigurationSection(tp);
        if (t == null) {
            if (wurzel.contains(tp)) {
                klagen.add(tp + " ist keine Tabelle Name: Gewicht - es gilt die Vorgabe.");
            } else {
                bericht.add(tp + " fehlt - es gilt die Tabelle der Vorgabe.");
            }
            return vorgabe.tabelle();
        }
        Map<String, Integer> gut = new TreeMap<>();
        for (String name : new TreeSet<>(t.getKeys(false))) {
            String klein = name.trim().toLowerCase(Locale.ROOT);
            Object roh = t.get(name);
            String warum = klein.matches("[a-z0-9_]+") ? Verdienstliste.warumKeinMaterial(klein)
                    : "ist kein nackter Materialname";
            if (warum != null) {
                klagen.add(tp + "." + name + " " + warum + " - faellt weg.");
            } else if (Faehigkeitsart.verzauberbar(klein)) {
                klagen.add(tp + "." + name + " laesst sich verzaubern - ein Schatz ist nie"
                        + " verzaubert und nie verzauberbar. Faellt weg.");
            } else if (!(roh instanceof Number zahl) || zahl.longValue() < 1L
                    || zahl.longValue() > de.freimarken.kern.Angelwerte.HOECHSTES_GEWICHT) {
                klagen.add(tp + "." + name + ": erwartet wird ein Gewicht von 1 bis "
                        + de.freimarken.kern.Angelwerte.HOECHSTES_GEWICHT + " - faellt weg.");
            } else {
                gut.put(klein, (int) zahl.longValue());
            }
        }
        return gut;
    }

    /** Die Weltnamen unter {@code welten:} - {@code null}, wenn der Abschnitt fehlt. */
    private static Set<String> bekannteWelten(ConfigurationSection wurzel) {
        ConfigurationSection w = wurzel.getConfigurationSection("welten");
        return w == null ? null : w.getKeys(false);
    }

    /**
     * Die optionale Weltliste einer Art [J2-Nachzug] - Namen wie unter {@code welten:} der
     * config.yml. Fehlt sie oder ist sie leer: die Vorgabe der Art (meist die ganze
     * Rahmenmenge; beim Geruest eine enge Liste).
     *
     * @param bekannt die Weltnamen der config.yml - {@code null}, wenn keine dastehen (dann
     *                prueft nur das Muster). Ein Name, der keine Welt ist, faellt mit Klage
     *                weg; bleibt von einer gegebenen Liste nichts, wirkt die Art NIRGENDS -
     *                nie ueberall.
     */
    private static Set<String> welten(ConfigurationSection wurzel, String pfad,
                                      Set<String> bekannt, Set<String> vorgabe,
                                      List<String> klagen) {
        if (!wurzel.contains(pfad)) {
            return vorgabe;
        }
        if (!wurzel.isList(pfad)) {
            klagen.add(pfad + " ist keine Liste von Weltnamen - es gilt die Vorgabe"
                    + (vorgabe.isEmpty() ? " (die ganze Rahmenmenge)." : " " + vorgabe + "."));
            return vorgabe;
        }
        if (wurzel.getStringList(pfad).isEmpty() && !vorgabe.isEmpty()) {
            // Das Geruest [J4g]: eine leere Liste hiesse ueberall - auch Farmwelt und Wolken.
            klagen.add(pfad + " ist leer - diese Faehigkeit wirkt nie in allen Welten, es"
                    + " gilt die Vorgabe " + vorgabe + ".");
            return vorgabe;
        }
        Set<String> s = new TreeSet<>();
        for (String w : wurzel.getStringList(pfad)) {
            String klein = w.trim().toLowerCase(Locale.ROOT);
            if (!klein.matches("[a-z0-9_-]+")) {
                klagen.add(pfad + ": \"" + w + "\" ist kein Weltname - faellt weg.");
            } else if (bekannt != null && !bekannt.contains(klein)) {
                klagen.add(pfad + ": \"" + w + "\" steht nicht unter welten: - faellt weg.");
            } else {
                s.add(klein);
            }
        }
        if (s.isEmpty() && !wurzel.getStringList(pfad).isEmpty()) {
            klagen.add(pfad + ": keine der Welten gilt - die Faehigkeit wirkt NIRGENDS, bis"
                    + " die Liste stimmt (eine leere Liste hiesse: ueberall).");
            return Faehigkeitswerte.Einstellung.NIRGENDS;
        }
        return s;
    }

    private static String alleNamen() {
        List<String> n = new ArrayList<>();
        for (Faehigkeitsart a : Faehigkeitsart.values()) {
            n.add(a.schluessel());
        }
        return String.join(", ", n);
    }

    /** Die Rechenprobe: welche Faehigkeit wo haengt und ob sie wirkt. */
    static String rechenprobe(Faehigkeitswerte w) {
        StringBuilder s = new StringBuilder("Faehigkeiten:");
        w.zuordnung().forEach((beruf, stufen) -> {
            s.append(' ').append(beruf).append(" [");
            List<String> teile = new ArrayList<>();
            stufen.forEach((n, art) -> {
                Faehigkeitswerte.Einstellung e = w.einstellung(art);
                teile.add(n + " " + art.schluessel() + (art.gebaut()
                        ? " " + (e.dauer() == 0 ? "sofort" : e.dauer() + " s") + "/"
                        + e.abklingzeit() + " s" : " kommt bald"));
            });
            s.append(String.join(", ", teile)).append(']');
        });
        return s.append('.').toString();
    }
}
