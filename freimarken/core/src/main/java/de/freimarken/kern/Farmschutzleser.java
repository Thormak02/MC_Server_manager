package de.freimarken.kern;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Liest den Abschnitt {@code farmschutz:} [13.12.2026, R49 Bahn C] - rein, ohne Bukkit.
 *
 * <p>Dieselbe Bauart wie {@link Gegnerleser}: Der Abschnitt kommt als Karte herein (die
 * Fassade wandelt den Bukkit-Abschnitt), gesammelte Klagen statt Ausnahmen, und jede
 * kaputte Zeile laesst die uebrigen stehen. Ein Wert, der nicht taugt, wird beklagt, und
 * es gilt seine Vorgabe - nie ein stilles {@code 0}.
 *
 * <p>Gelesen werden die Teile, die die Fassade braucht: {@code regeln}, {@code welten},
 * {@code hinweis}, {@code ertrag}, {@code dichte}, {@code herkunft} und
 * {@code farmgebiete}. Die Teile der Wachen (Entstehen, Dorf, Pflanzen) lesen deren
 * eigene Leser.
 */
public final class Farmschutzleser {

    /** Das Ergebnis: Werte, Klagen (Fehler in der Datei) und Bericht (Hinweise). */
    public record Ergebnis(Farmschutzwerte werte, List<String> klagen, List<String> bericht) {
    }

    private static final String WO = "farmschutz";

    private Farmschutzleser() {
    }

    /**
     * Der ganze Abschnitt.
     *
     * @param abschnitt          {@code farmschutz:} als Karte, darf {@code null} sein (dann
     *                           gilt die Vorgabe, mit einer Berichtzeile)
     * @param weltnamen          die Weltnamen aus {@code welten:}
     * @param weltschluessel     Weltname zu Schluessel ({@code nether -> freimarken:nether})
     * @param partikelBekannt    ob ein Partikelname taugt (ohne Zusatzdaten)
     * @param ursacheBekannt     ob eine Schadensursache bekannt ist (klein)
     * @param wesenBekannt       ob eine Wesensart bekannt ist (klein)
     * @param gegenstandBekannt  ob ein Gegenstand bekannt ist (klein)
     */
    public static Ergebnis lies(Map<String, Object> abschnitt, Set<String> weltnamen,
                                Function<String, String> weltschluessel,
                                Predicate<String> partikelBekannt,
                                Predicate<String> ursacheBekannt,
                                Predicate<String> wesenBekannt,
                                Predicate<String> gegenstandBekannt) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        if (abschnitt == null) {
            bericht.add("config.yml " + WO + " fehlt - es gilt die Vorgabe des Programms "
                    + Farmschutzwerte.wieEingetragen(Farmschutzwerte.VORGABE.vorgabe())
                    + ".");
            return new Ergebnis(Farmschutzwerte.VORGABE, klagen, bericht);
        }
        Set<String> welten = new LinkedHashSet<>();
        if (weltnamen != null) {
            for (String n : weltnamen) {
                welten.add(n.trim().toLowerCase(Locale.ROOT));
            }
        }
        Set<Farmregel> vorgabe = regeln(abschnitt.get("regeln"), WO + ".regeln",
                Farmschutzwerte.VORGABE.vorgabe(), klagen, bericht);
        Map<String, Set<Farmregel>> jeWelt = jeWelt(abschnitt.get("welten"), welten,
                weltschluessel, klagen);
        Farmschutzwerte.Hinweis hinweis = hinweis(karte(abschnitt.get("hinweis"),
                WO + ".hinweis", klagen), partikelBekannt, klagen);
        Farmschutzwerte.Ertrag ertrag = ertrag(karte(abschnitt.get("ertrag"),
                WO + ".ertrag", klagen), ursacheBekannt, wesenBekannt, gegenstandBekannt,
                klagen);
        Map<String, Object> d = karte(abschnitt.get("dichte"), WO + ".dichte", klagen);
        Farmschutzwerte.Dichte vd = Farmschutzwerte.DICHTE_VORGABE;
        Farmschutzwerte.Dichte dichte = new Farmschutzwerte.Dichte(
                zahl(d, "tode", WO + ".dichte", vd.tode(), 1, 100_000, klagen),
                zahl(d, "umkreis", WO + ".dichte", vd.umkreis(), 1, 512, klagen),
                zahl(d, "minuten", WO + ".dichte", vd.minuten(), 1, 1440, klagen));
        Map<String, Object> h = karte(abschnitt.get("herkunft"), WO + ".herkunft", klagen);
        Farmschutzwerte.Herkunft herkunft = new Farmschutzwerte.Herkunft(zahl(h, "bloecke",
                WO + ".herkunft", Farmschutzwerte.HERKUNFT_VORGABE.bloecke(), 1, 100_000,
                klagen));
        List<Farmschutzwerte.Farmgebiet> gebiete = farmgebiete(abschnitt.get("farmgebiete"),
                welten, weltschluessel, klagen);
        Farmschutzwerte werte = new Farmschutzwerte(vorgabe, jeWelt, hinweis, ertrag, dichte,
                herkunft, gebiete);
        klagen.addAll(werte.ueberschneidungen());
        return new Ergebnis(werte, klagen, bericht);
    }

    /** Eine Namensliste von Regeln - unbekannte Namen beklagt, die uebrigen gelten. */
    private static Set<Farmregel> regeln(Object roh, String wo, Set<Farmregel> vorgabe,
                                         List<String> klagen, List<String> bericht) {
        if (roh == null) {
            bericht.add("config.yml " + wo + " fehlt - es gilt "
                    + Farmschutzwerte.wieEingetragen(vorgabe) + " aus dem Programm.");
            return vorgabe;
        }
        if (!(roh instanceof List<?> liste)) {
            klagen.add("config.yml " + wo + ": keine Liste (" + roh + ") - es gilt "
                    + Farmschutzwerte.wieEingetragen(vorgabe) + ". Erwartet wird eine Liste"
                    + " von Namen in eckigen Klammern, etwa [ertrag, dichte].");
            return vorgabe;
        }
        Set<Farmregel> s = EnumSet.noneOf(Farmregel.class);
        for (Object e : liste) {
            Farmregel r = Farmregel.vonName(e == null ? null : String.valueOf(e), wo, klagen);
            if (r != null) {
                s.add(r);
            }
        }
        return s;
    }

    private static Map<String, Set<Farmregel>> jeWelt(Object roh, Set<String> welten,
                                                      Function<String, String> schluessel,
                                                      List<String> klagen) {
        Map<String, Set<Farmregel>> aus = new LinkedHashMap<>();
        if (roh == null) {
            return aus;
        }
        Map<String, Object> karte = karte(roh, WO + ".welten", klagen);
        for (Map.Entry<String, Object> e : karte.entrySet()) {
            String name = e.getKey().trim().toLowerCase(Locale.ROOT);
            String wo = WO + ".welten." + e.getKey();
            if (!welten.contains(name)) {
                klagen.add("config.yml " + wo + ": Die Welt \"" + e.getKey() + "\" steht"
                        + " nicht unter welten: - uebersprungen.");
                continue;
            }
            String s = schluessel == null ? null : schluessel.apply(name);
            if (s == null || s.indexOf(':') < 0) {
                klagen.add("config.yml " + wo + ": kein Weltschluessel zu \"" + name
                        + "\" - ein Fehler im Plugin, die Welt wird uebersprungen.");
                continue;
            }
            if (!(e.getValue() instanceof List<?>)) {
                klagen.add("config.yml " + wo + ": keine Liste (" + e.getValue()
                        + ") - uebersprungen, dort gilt die Vorgabe. [] schaltet den"
                        + " Farmschutz in einer Welt ab.");
                continue;
            }
            aus.put(s, regeln(e.getValue(), wo, Set.of(), klagen, new ArrayList<>()));
        }
        return aus;
    }

    private static Farmschutzwerte.Hinweis hinweis(Map<String, Object> h,
                                                   Predicate<String> partikelBekannt,
                                                   List<String> klagen) {
        Farmschutzwerte.Hinweis v = Farmschutzwerte.HINWEIS_VORGABE;
        String wo = WO + ".hinweis";
        String partikel = v.partikel();
        Object p = h.get("partikel");
        if (p != null) {
            String name = String.valueOf(p).trim().toLowerCase(Locale.ROOT);
            if (partikelBekannt == null || partikelBekannt.test(name)) {
                partikel = name;
            } else {
                klagen.add("config.yml " + wo + ".partikel: \"" + p + "\" ist kein Partikel"
                        + " ohne Zusatzdaten - es gilt " + v.partikel() + ".");
            }
        }
        return new Farmschutzwerte.Hinweis(
                zahl(h, "umkreis", wo, v.umkreis(), 1, 128, klagen),
                zahl(h, "chunk-sekunden", wo, v.chunkSekunden(), 0, 86_400, klagen),
                zahl(h, "spieler-sekunden", wo, v.spielerSekunden(), 0, 86_400, klagen),
                partikel);
    }

    private static Farmschutzwerte.Ertrag ertrag(Map<String, Object> e,
                                                 Predicate<String> ursacheBekannt,
                                                 Predicate<String> wesenBekannt,
                                                 Predicate<String> gegenstandBekannt,
                                                 List<String> klagen) {
        Farmschutzwerte.Ertrag v = Farmschutzwerte.ERTRAG_VORGABE;
        String wo = WO + ".ertrag";
        return new Farmschutzwerte.Ertrag(
                zahl(e, "spieler-schaden-mindest-prozent", wo, v.mindestProzent(), 0, 100,
                        klagen),
                zahl(e, "nachwirkung-ticks", wo, v.nachwirkungTicks(), 0, 1200, klagen),
                namen(e, "nachwirkung-ursachen", wo, v.nachwirkungUrsachen(), ursacheBekannt,
                        "Schadensursache", klagen),
                namen(e, "frei-arten", wo, v.freiArten(), wesenBekannt, "Wesensart", klagen),
                namen(e, "frei-gegenstaende", wo, v.freiGegenstaende(), gegenstandBekannt,
                        "Gegenstand", klagen),
                nieBesitz(e.get("nie-besitz"), wo + ".nie-besitz", v.nieBesitz(),
                        wesenBekannt, gegenstandBekannt, klagen));
    }

    /**
     * {@code ertrag.nie-besitz} [Behebung C49]: je Wesensart eine Liste von Gegenstaenden.
     * Fehlt der Schluessel, gilt die Vorgabe; {@code {}} schaltet die Ausnahme ab. Eine
     * unbekannte Art wird beklagt und uebersprungen, die uebrigen gelten.
     */
    private static Map<String, Set<String>> nieBesitz(Object roh, String wo,
                                                      Map<String, Set<String>> vorgabe,
                                                      Predicate<String> wesenBekannt,
                                                      Predicate<String> gegenstandBekannt,
                                                      List<String> klagen) {
        if (roh == null) {
            return vorgabe;
        }
        if (!(roh instanceof Map<?, ?>)) {
            klagen.add("config.yml " + wo + ": kein Abschnitt (" + roh + ") - es gilt die"
                    + " Vorgabe. Erwartet wird je Wesensart eine Liste, etwa"
                    + " drowned: [nautilus_shell].");
            return vorgabe;
        }
        Map<String, Set<String>> aus = new LinkedHashMap<>();
        Map<String, Object> k = karte(roh, wo, klagen);
        for (Map.Entry<String, Object> e : k.entrySet()) {
            String art = e.getKey().trim().toLowerCase(Locale.ROOT);
            if (art.startsWith("minecraft:")) {
                art = art.substring("minecraft:".length());
            }
            if (art.isEmpty() || (wesenBekannt != null && !wesenBekannt.test(art))) {
                klagen.add("config.yml " + wo + ": \"" + e.getKey() + "\" ist keine bekannte"
                        + " Wesensart - uebersprungen.");
                continue;
            }
            Map<String, Object> eine = new LinkedHashMap<>();
            eine.put(art, e.getValue());
            aus.put(art, namen(eine, art, wo, Set.of(), gegenstandBekannt, "Gegenstand",
                    klagen));
        }
        return aus;
    }

    /**
     * Die Farmgebiete. Zwei Formen werden gelesen, weil beide naheliegen: eine Karte
     * (Name als Schluessel, so steht es ab Werk {@code farmgebiete: {}}) oder eine Liste
     * von Eintraegen mit {@code name:}. Je Gebiet {@code welt}, {@code von} und
     * {@code bis} - je drei Zahlen x, y, z (ein Quader) oder je zwei Zahlen x, z (ein
     * Rechteck ueber die ganze Hoehe).
     */
    private static List<Farmschutzwerte.Farmgebiet> farmgebiete(
            Object roh, Set<String> welten, Function<String, String> schluessel,
            List<String> klagen) {
        List<Farmschutzwerte.Farmgebiet> aus = new ArrayList<>();
        if (roh == null) {
            return aus;
        }
        Map<String, Object> eintraege = new LinkedHashMap<>();
        if (roh instanceof List<?> liste) {
            int i = 0;
            for (Object e : liste) {
                i++;
                Map<String, Object> k = karte(e, WO + ".farmgebiete[" + i + "]", klagen);
                Object name = k.get("name");
                if (name == null || String.valueOf(name).isBlank()) {
                    klagen.add("config.yml " + WO + ".farmgebiete[" + i + "]: ohne name -"
                            + " uebersprungen.");
                    continue;
                }
                eintraege.put(String.valueOf(name).trim(), k);
            }
        } else {
            eintraege.putAll(karte(roh, WO + ".farmgebiete", klagen));
        }
        Set<String> gesehen = new LinkedHashSet<>();
        for (Map.Entry<String, Object> e : eintraege.entrySet()) {
            String name = e.getKey().trim().toLowerCase(Locale.ROOT);
            String wo = WO + ".farmgebiete." + e.getKey();
            if (name.isEmpty()) {
                // [R49b G49b] Ein Name nur aus Leerzeichen: wie im Listenzweig eine Klage,
                // nicht die Ausnahme des Gebiets (die risse den ganzen Abschnitt mit).
                klagen.add("config.yml " + WO + ".farmgebiete: ein Gebiet ohne Namen"
                        + " (nur Leerzeichen) - uebersprungen.");
                continue;
            }
            if (!gesehen.add(name)) {
                klagen.add("config.yml " + wo + ": der Name steht zweimal - uebersprungen.");
                continue;
            }
            Map<String, Object> k = karte(e.getValue(), wo, klagen);
            Object w = k.get("welt");
            String welt = w == null ? "" : String.valueOf(w).trim().toLowerCase(Locale.ROOT);
            if (!welten.contains(welt)) {
                klagen.add("config.yml " + wo + ".welt: \"" + (w == null ? "" : w) + "\""
                        + " steht nicht unter welten: - das Gebiet gilt nicht.");
                continue;
            }
            String s = schluessel == null ? null : schluessel.apply(welt);
            if (s == null || s.indexOf(':') < 0) {
                klagen.add("config.yml " + wo + ": kein Weltschluessel zu \"" + welt
                        + "\" - ein Fehler im Plugin, das Gebiet gilt nicht.");
                continue;
            }
            int[] von = ecke(k.get("von"), wo + ".von", klagen);
            int[] bis = ecke(k.get("bis"), wo + ".bis", klagen);
            if (von == null || bis == null) {
                continue;
            }
            if (von.length != bis.length) {
                klagen.add("config.yml " + wo + ": von und bis brauchen gleich viele Zahlen"
                        + " (beide [x, z] oder beide [x, y, z]) - das Gebiet gilt nicht.");
                continue;
            }
            boolean hoehe = von.length == 3;
            aus.add(new Farmschutzwerte.Farmgebiet(name, s, von[0], hoehe ? von[1] : 0,
                    von[hoehe ? 2 : 1], bis[0], hoehe ? bis[1] : 0, bis[hoehe ? 2 : 1],
                    hoehe));
        }
        return aus;
    }

    /** Eine Ecke: [x, z] oder [x, y, z] als ganze Zahlen - sonst {@code null} mit Klage. */
    private static int[] ecke(Object roh, String wo, List<String> klagen) {
        if (!(roh instanceof List<?> liste) || (liste.size() != 2 && liste.size() != 3)) {
            klagen.add("config.yml " + wo + ": erwartet [x, z] oder [x, y, z] (" + roh
                    + ") - das Gebiet gilt nicht.");
            return null;
        }
        int[] z = new int[liste.size()];
        for (int i = 0; i < z.length; i++) {
            Long l = ganz(liste.get(i));
            if (l == null || l < -30_000_000L || l > 30_000_000L) {
                klagen.add("config.yml " + wo + ": \"" + liste.get(i) + "\" ist keine"
                        + " Koordinate - das Gebiet gilt nicht.");
                return null;
            }
            z[i] = (int) (long) l;
        }
        return z;
    }

    private static Set<String> namen(Map<String, Object> k, String schluessel, String wo,
                                     Set<String> vorgabe, Predicate<String> bekannt,
                                     String was, List<String> klagen) {
        Object roh = k.get(schluessel);
        if (roh == null) {
            return vorgabe;
        }
        if (!(roh instanceof List<?> liste)) {
            klagen.add("config.yml " + wo + "." + schluessel + ": keine Liste (" + roh
                    + ") - es gilt die Vorgabe " + new java.util.TreeSet<>(vorgabe) + ".");
            return vorgabe;
        }
        Set<String> aus = new LinkedHashSet<>();
        for (Object e : liste) {
            String n = e == null ? "" : String.valueOf(e).trim().toLowerCase(Locale.ROOT);
            if (n.startsWith("minecraft:")) {
                n = n.substring("minecraft:".length());
            }
            if (n.isEmpty() || (bekannt != null && !bekannt.test(n))) {
                klagen.add("config.yml " + wo + "." + schluessel + ": \"" + e + "\" ist keine"
                        + " bekannte " + was + " - uebersprungen.");
                continue;
            }
            aus.add(n);
        }
        return aus;
    }

    /** Eine ganze Zahl in Grenzen - sonst die Vorgabe mit Klage. Fehlt sie: Vorgabe. */
    private static int zahl(Map<String, Object> k, String schluessel, String wo, int vorgabe,
                            int min, int max, List<String> klagen) {
        Object roh = k.get(schluessel);
        if (roh == null) {
            return vorgabe;
        }
        Long l = ganz(roh);
        if (l == null || l < min || l > max) {
            klagen.add("config.yml " + wo + "." + schluessel + ": \"" + roh + "\" ist keine"
                    + " ganze Zahl von " + min + " bis " + max + " - es gilt " + vorgabe
                    + ".");
            return vorgabe;
        }
        return (int) (long) l;
    }

    private static Long ganz(Object roh) {
        if (roh instanceof Integer || roh instanceof Long || roh instanceof Short
                || roh instanceof Byte) {
            return ((Number) roh).longValue();
        }
        if (roh instanceof Number n) {
            double d = n.doubleValue();
            return d == Math.rint(d) && !Double.isInfinite(d) ? (long) d : null;
        }
        if (roh instanceof String s) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException kaputt) {
                return null;
            }
        }
        return null;
    }

    /** Ein Unterabschnitt als Karte - fehlt er, die leere Karte; ist er keine, mit Klage. */
    private static Map<String, Object> karte(Object roh, String wo, List<String> klagen) {
        if (roh == null) {
            return Map.of();
        }
        if (roh instanceof Map<?, ?> m) {
            Map<String, Object> aus = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : m.entrySet()) {
                aus.put(String.valueOf(e.getKey()), e.getValue());
            }
            return aus;
        }
        klagen.add("config.yml " + wo + ": kein Abschnitt (" + roh + ") - es gilt die"
                + " Vorgabe.");
        return Map.of();
    }
}
