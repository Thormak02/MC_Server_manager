package de.freimarken.kern;

import de.freimarken.kern.Gegnerwerte.Anteilwerte;
import de.freimarken.kern.Gegnerwerte.Art;
import de.freimarken.kern.Gegnerwerte.Auftritt;
import de.freimarken.kern.Gegnerwerte.Baustein;
import de.freimarken.kern.Gegnerwerte.Beutetabelle;
import de.freimarken.kern.Gegnerwerte.Beutezeile;
import de.freimarken.kern.Gegnerwerte.Ortsregel;
import de.freimarken.kern.Gegnerwerte.Stufe;
import de.freimarken.kern.Gegnerwerte.Tageszeit;
import de.freimarken.kern.Gegnerwerte.Truhenwache;
import de.freimarken.kern.Gegnerwerte.Wild;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Liest {@code gegner.yml} [12.12.2026, Q45] - aus einfachen Maps und Listen, wie YAML sie
 * liefert, ohne Bukkit. Jede Klage nennt den Pfad; die betroffene Zeile faellt GANZ weg,
 * der Rest gilt.
 *
 * <p><b>Die Riegel, die keine Datei aufheben kann</b> (sie stehen hier und nicht in der
 * Datei, sonst waeren sie eine Einstellung):
 * <ul>
 *   <li>Kein Schluessel, der mit {@code gold} beginnt - Goldmark ist nie Beute, nie Topf.</li>
 *   <li>Keine Verzauberung {@code mending}, kein Gegenstand {@code *_smithing_template}.</li>
 *   <li>Keine Gegner in Welten der Art {@link #WELTARTEN_OHNE_GEGNER} oder im Frieden -
 *       erkannt an der ART der Welt, nicht an ihrem Namen.</li>
 *   <li>Ein unbekannter Baustein-Typ, eine unbekannte Basis oder Beute klagt.</li>
 *   <li>Ein Lockmittel kostet nie weniger als der Topf (Entscheidung 12.12.: Preis wie
 *       Topf - ein beschworener Kampf schafft kein neues Geld).</li>
 * </ul>
 */
public final class Gegnerleser {

    /** Weltarten ohne Gegner: Parzellenraster, flache Stadt, Stadtfelder (klein). */
    public static final Set<String> WELTARTEN_OHNE_GEGNER = Set.of("raster", "flach",
            "stadtfelder");
    /** Nie als Beute: diese Verzauberungen. */
    public static final Set<String> VERZAUBERUNGEN_GESPERRT = Set.of("mending");
    /** Nie als Beute: Gegenstaende mit dieser Endung (Schmiede- und Verzierungsvorlagen). */
    public static final String VORLAGE_ENDUNG = "_smithing_template";
    /** Hoechster Topf je Sieg in Mark. */
    public static final long TOPF_HOECHSTENS = 100_000L;
    /** Der Gegenstand eines Lockmittels ohne eigene Angabe [Q45 G3]. */
    public static final String LOCKMITTEL_GEGENSTAND = "paper";
    /** Hoechster Lockmittelpreis in Mark. */
    public static final long PREIS_HOECHSTENS = 1_000_000L;
    private static final String NAME = "[a-z0-9_-]+";

    private Gegnerleser() {
    }

    /** Was die Datei sagt, was daran falsch war, und die Berichtzeilen fuer den Start. */
    public record Ergebnis(Gegnerwerte werte, List<String> klagen, List<String> bericht) {
        public Ergebnis {
            klagen = List.copyOf(klagen);
            bericht = List.copyOf(bericht);
        }
    }

    /**
     * Die Welten, wie die config.yml sie kennt: Name -> Weltart (klein), dazu die Welten im
     * Frieden ({@code frieden.welten}).
     */
    public record Weltlage(Map<String, String> arten, Set<String> frieden) {
        public Weltlage {
            arten = Map.copyOf(arten);
            frieden = Set.copyOf(frieden);
        }

        /** Warum diese Welt keine Gegner haben darf - oder null. */
        String verbot(String welt) {
            String art = arten.get(welt);
            if (art == null) {
                return "diese Welt steht nicht unter welten: in der config.yml";
            }
            if (WELTARTEN_OHNE_GEGNER.contains(art)) {
                return "Welten der Art " + art + " haben keine Gegner";
            }
            if (frieden.contains(welt)) {
                return "die Welt steht im Frieden (frieden.welten)";
            }
            return null;
        }
    }

    /**
     * Liest die ganze Datei.
     *
     * @param wurzel            die Datei als Map (null = keine Datei: aus)
     * @param bausteinTypen     die Typen der Bausteintafel
     * @param wesenBekannt      ob ein Vanilla-Wesen (klein) existiert
     * @param gegenstandBekannt ob ein Vanilla-Gegenstand (klein) existiert
     * @param partikelBekannt   ob ein Partikel (klein) existiert UND ohne Daten auskommt
     *                          [Q45 G4] - ein Partikel mit Datenpflicht (dust, block ...)
     *                          wirft beim Zeigen
     */
    public static Ergebnis lies(Map<String, Object> wurzel, Weltlage lage,
                                Set<String> bausteinTypen, Predicate<String> wesenBekannt,
                                Predicate<String> gegenstandBekannt,
                                Predicate<String> partikelBekannt) {
        List<String> klagen = new ArrayList<>();
        if (wurzel == null) {
            return new Ergebnis(Gegnerwerte.AUS, List.of("gegner.yml fehlt - es erscheinen"
                    + " keine Gegner."), List.of());
        }
        for (String k : wurzel.keySet()) {
            // Oberste Ebene: nur melden - die Zeilen darunter pruefen sich selbst.
            if (k.toLowerCase(Locale.ROOT).startsWith("gold")) {
                klagen.add("gegner.yml " + k + ": Goldmark gibt es bei Gegnern nie - der"
                        + " Schluessel wirkt nicht.");
            }
        }
        boolean an = jaNein(wurzel.get("an"), true);
        int takt = zahl(wurzel, "takt-ticks", 10, 1, 100, klagen);
        int hoechstens = zahl(wurzel, "hoechstens-gleichzeitig", 8, 0, 64, klagen);
        int radius = zahl(wurzel, "ankuendigung-radius", 160, 8, 512, klagen);
        int leine = zahl(wurzel, "leine", 24, 6, 128, klagen);
        int rueckzug = zahl(wurzel, "rueckzug-sekunden", 60, 5, 3600, klagen);
        int zuschlag = zahl(wurzel, "gruppenzuschlag-prozent", 25, 0, 200, klagen);
        int zuschlagBis = zahl(wurzel, "gruppenzuschlag-bis", 4, 1, 32, klagen);
        int vorlauf = zahl(wurzel, "vorlauf-sekunden", 10, 0, 60, klagen);
        Map<String, Object> netz = map(wurzel.get("rettungsnetz"));
        int netzHoechstens = zahl(netz, "hoechstens", 3, 0, 20, klagen);
        int netzSchaden = zahl(netz, "schaden", 2, 0, 19, klagen);
        Set<String> netzWelten = new LinkedHashSet<>();
        for (Object o : liste(netz.get("welten"))) {
            netzWelten.add(String.valueOf(o).trim().toLowerCase(Locale.ROOT));
        }
        Anteilwerte anteil = anteil(map(wurzel.get("anteil")), klagen);

        Map<String, Beutetabelle> beute = new LinkedHashMap<>();
        map(wurzel.get("beute")).forEach((name, roh) -> {
            Beutetabelle t = tabelle(name, map(roh), gegenstandBekannt, klagen);
            if (t != null) {
                beute.put(name, t);
            }
        });

        Map<String, Art> arten = new LinkedHashMap<>();
        map(wurzel.get("arten")).forEach((name, roh) -> {
            Art a = art(name, map(roh), bausteinTypen, wesenBekannt, gegenstandBekannt,
                    partikelBekannt, beute.keySet(), klagen);
            if (a != null) {
                arten.put(name, a);
            }
        });

        Map<String, Map<String, Auftritt>> welten = new LinkedHashMap<>();
        map(wurzel.get("welten")).forEach((welt, roh) -> {
            String verbot = lage.verbot(welt);
            if (verbot != null) {
                klagen.add("gegner.yml welten." + welt + ": " + verbot + " - die Welt faellt"
                        + " weg.");
                return;
            }
            Map<String, Auftritt> liste = new LinkedHashMap<>();
            map(roh).forEach((artname, eintrag) -> {
                Auftritt a = auftritt(welt, artname, map(eintrag), arten, klagen);
                if (a != null) {
                    liste.put(artname, a);
                }
            });
            welten.put(welt, liste);
        });

        Gegnerwerte.Titelwerte titel = titel(map(wurzel.get("titel")), klagen);
        Gegnerwerte werte = new Gegnerwerte(an, takt, hoechstens, radius, leine, rueckzug,
                zuschlag, zuschlagBis, netzHoechstens, netzSchaden, netzWelten, vorlauf, anteil,
                arten,
                welten, beute, titel, chronik(map(wurzel.get("chronik")), klagen));
        return new Ergebnis(werte, klagen, bericht(werte));
    }

    /** Die laengste Vorlage einer Chronikzeile - gekuerzt wird die fertige Zeile. */
    static final int CHRONIK_NAME_HOECHSTENS = 120;

    /**
     * Die Chronik der Siege [Y47]: {@code je-tag} (0 bis 100, 0 = keine Zeilen),
     * {@code je-tag-gesamt} (0 bis 100, 0 = ohne Gesamtgrenze) und {@code name} (die Vorlage
     * der Zeile mit {gegner} und {welt}).
     */
    private static Gegnerwerte.Chronikwerte chronik(Map<String, Object> m,
                                                    List<String> klagen) {
        Gegnerwerte.Chronikwerte v = Gegnerwerte.Chronikwerte.VORGABE;
        int jeTag = zahl(m, "je-tag", v.jeTag(), 0, 100, klagen);
        int jeTagGesamt = zahl(m, "je-tag-gesamt", v.jeTagGesamt(), 0, 100, klagen);
        Object roh = m.get("name");
        String name = roh == null ? v.name() : String.valueOf(roh).trim();
        if (name.isEmpty() || name.length() > CHRONIK_NAME_HOECHSTENS
                || !name.contains("{gegner}")) {
            klagen.add("gegner.yml chronik.name: braucht {gegner} und hoechstens "
                    + CHRONIK_NAME_HOECHSTENS + " Zeichen - es gilt \"" + v.name() + "\".");
            name = v.name();
        }
        return new Gegnerwerte.Chronikwerte(jeTag, jeTagGesamt, name);
    }

    /**
     * Welten aus gegner.yml, die nicht geladen sind [Y47] - je Welt eine Warnzeile. Ihre
     * Gegner erscheinen nie; meist ein Tippfehler oder eine abgeschaltete Welt.
     *
     * @param geladen die Namen (wie unter welten: der config.yml) der geladenen Welten
     */
    public static List<String> nichtGeladen(Gegnerwerte w, Set<String> geladen) {
        List<String> zeilen = new ArrayList<>();
        for (Map.Entry<String, Map<String, Auftritt>> e : w.welten().entrySet()) {
            if (!geladen.contains(e.getKey())) {
                zeilen.add("Gegner: WARNUNG - die Welt " + e.getKey() + " aus gegner.yml ist"
                        + " nicht geladen; ihre " + e.getValue().size() + " Gegner ("
                        + String.join(", ", e.getValue().keySet()) + ") erscheinen nicht.");
            }
        }
        return zeilen;
    }

    /** Die Berichtzeilen: Umfang und die Obergrenze neuen Geldes je Tag. */
    public static List<String> bericht(Gegnerwerte w) {
        int auftritte = w.welten().values().stream().mapToInt(Map::size).sum();
        List<String> zeilen = new ArrayList<>();
        zeilen.add("Gegner: " + (w.an() ? "an" : "AUS") + ", " + w.arten().size() + " Arten, "
                + auftritte + " Auftritte in " + w.welten().size() + " Welten.");
        zeilen.add("Gegner: hoechstens " + obergrenzeJeTag(w) + " Mark neues Geld je Tag"
                + " (wild und Truhenwache, jeder Boss sofort nach seiner Abklingzeit;"
                + " Lockmittel schaffen kein Geld, sie kosten den Topf).");
        return zeilen;
    }

    /**
     * Die Obergrenze neuen Geldes je Tag: je wildem oder Truhenwachen-Auftritt eines Bosses
     * mit Topf {@code topf * (1440 / abklingzeit)}, aufgerundet. Lockmittel zaehlen nicht:
     * Der Preis ist nie unter dem Topf.
     */
    public static long obergrenzeJeTag(Gegnerwerte w) {
        long summe = 0L;
        for (Map<String, Auftritt> liste : w.welten().values()) {
            for (Auftritt a : liste.values()) {
                Art art = w.arten().get(a.art());
                if (art == null || !art.stufe().istBoss() || art.topf() <= 0L) {
                    continue;
                }
                if (a.wild() == null && a.truhenwache() == null) {
                    continue;
                }
                long minuten = Math.max(1L, a.abklingzeitMinuten());
                long runden = (1440L + minuten - 1L) / minuten;
                summe += art.topf() * runden;
            }
        }
        return summe;
    }

    // ------------------------------------------------------------------ Ebenen

    private static Anteilwerte anteil(Map<String, Object> m, List<String> klagen) {
        Anteilwerte v = Anteilwerte.VORGABE;
        return new Anteilwerte(
                zahl(m, "gewicht-schaden", v.gewichtSchaden(), 0, 1000, klagen),
                zahl(m, "gewicht-heilung", v.gewichtHeilung(), 0, 1000, klagen),
                zahl(m, "gewicht-abgewehrt", v.gewichtAbgewehrt(), 0, 1000, klagen),
                zahl(m, "anwesenheit-je-minute", v.anwesenheitJeMinute(), 0, 1000, klagen),
                zahl(m, "anwesenheit-hoechstens-prozent", v.anwesenheitHoechstensProzent(),
                        0, 50, klagen),
                zahl(m, "mindest-prozent", v.mindestProzent(), 0, 50, klagen),
                zahl(m, "spieler-schaden-mindest-prozent", v.spielerSchadenMindestProzent(),
                        0, 100, klagen),
                zahl(m, "jaeger-faktor-prozent", v.jaegerFaktorProzent(), 100, 300, klagen),
                jaegerBeruf(m.get("jaeger-beruf"), v.jaegerBeruf(), klagen));
    }

    /**
     * Die Titelstufen [Q45 G3]: {@code zaehlt-als} (Welt -> Welt) und je Welt eine Liste
     * {@code {ab, kosmetik}}. Eine kaputte Zeile klagt und faellt weg; ob es den Posten in
     * der config.yml gibt, fragt erst die Vergabe (sie nennt ihn sonst im Protokoll).
     */
    private static Gegnerwerte.Titelwerte titel(Map<String, Object> m, List<String> klagen) {
        Map<String, String> zaehltAls = new LinkedHashMap<>();
        map(m.get("zaehlt-als")).forEach((von, nach) -> {
            String n = klein(nach);
            if (von.matches(NAME) && n != null && n.matches(NAME) && !von.equals(n)) {
                zaehltAls.put(von, n);
            } else {
                klagen.add("gegner.yml titel.zaehlt-als." + von + ": " + nach
                        + " ist keine andere Welt - die Zeile faellt weg.");
            }
        });
        Map<String, List<Gegnerwerte.Titelstufe>> welten = new LinkedHashMap<>();
        map(m.get("welten")).forEach((welt, roh) -> {
            List<Gegnerwerte.Titelstufe> stufen = new ArrayList<>();
            for (Object o : liste(roh)) {
                Map<String, Object> z = map(o);
                Object ab = z.get("ab");
                String kosmetik = klein(z.get("kosmetik"));
                if (ab instanceof Number n && n.intValue() >= 1 && n.intValue() <= 100_000
                        && kosmetik != null && kosmetik.matches(NAME)) {
                    stufen.add(new Gegnerwerte.Titelstufe(n.intValue(), kosmetik));
                } else {
                    klagen.add("gegner.yml titel.welten." + welt + ": " + o + " braucht ab (1"
                            + " bis 100000) und kosmetik - die Stufe faellt weg.");
                }
            }
            if (zaehltAls.containsKey(welt)) {
                klagen.add("gegner.yml titel.welten." + welt + ": diese Welt zaehlt als "
                        + zaehltAls.get(welt) + " - ihre Stufen wirken nicht.");
                return;
            }
            welten.put(welt, stufen);
        });
        return new Gegnerwerte.Titelwerte(zaehltAls, welten);
    }

    /** Der Jaeger-Beruf [Q45 G4]: ein Schluessel wie unter berufe: - sonst die Vorgabe. */
    private static String jaegerBeruf(Object roh, String vorgabe, List<String> klagen) {
        String s = klein(roh);
        if (s == null) {
            return vorgabe;
        }
        if (!s.matches(NAME)) {
            klagen.add("gegner.yml anteil.jaeger-beruf: " + s + " ist kein Berufsschluessel"
                    + " - es gilt " + vorgabe + ".");
            return vorgabe;
        }
        return s;
    }

    private static Beutetabelle tabelle(String name, Map<String, Object> m,
                                        Predicate<String> gegenstandBekannt,
                                        List<String> klagen) {
        String pfad = "gegner.yml beute." + name;
        if (!name.matches(NAME)) {
            klagen.add(pfad + ": der Name ist nicht klein geschrieben - die Tabelle faellt weg.");
            return null;
        }
        Map<String, Object> ohneZeilen = new LinkedHashMap<>(m);
        ohneZeilen.remove("zeilen");
        // Die Zeilen pruefen sich selbst - eine schlechte Zeile nimmt nicht die Tabelle mit.
        if (goldSchluessel(ohneZeilen, pfad, klagen, true)) {
            return null;
        }
        int wuerfe = zahl(m, "wuerfe", 1, 0, 10, klagen);
        List<Beutezeile> zeilen = new ArrayList<>();
        map(m.get("zeilen")).forEach((zname, roh) -> {
            Beutezeile z = zeile(pfad + ".zeilen." + zname, zname, map(roh),
                    gegenstandBekannt, klagen);
            if (z != null) {
                zeilen.add(z);
            }
        });
        return new Beutetabelle(name, wuerfe, zeilen);
    }

    private static Beutezeile zeile(String pfad, String name, Map<String, Object> m,
                                    Predicate<String> gegenstandBekannt, List<String> klagen) {
        if (goldSchluessel(m, pfad, klagen, true)) {
            return null;
        }
        int gewicht = zahl(m, "gewicht", 1, 0, 100_000, klagen);
        if (jaNein(m.get("nichts"), false)) {
            return new Beutezeile(name, null, 0, 0, gewicht, "", Map.of());
        }
        String gegenstand = klein(m.get("gegenstand"));
        if (gegenstand == null || !gegenstandBekannt.test(gegenstand)) {
            klagen.add(pfad + ": unbekannter Gegenstand " + gegenstand + " - die Zeile faellt"
                    + " weg.");
            return null;
        }
        if (gegenstand.endsWith(VORLAGE_ENDUNG)) {
            klagen.add(pfad + ": " + gegenstand + " ist gesperrt (nie Schmiedevorlagen als"
                    + " Beute) - die Zeile faellt weg.");
            return null;
        }
        Map<String, Integer> verz = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : map(m.get("verzauberungen")).entrySet()) {
            String v = e.getKey().toLowerCase(Locale.ROOT);
            if (VERZAUBERUNGEN_GESPERRT.contains(v)) {
                klagen.add(pfad + ": die Verzauberung " + v + " ist gesperrt (nie Mending als"
                        + " Beute) - die Zeile faellt weg.");
                return null;
            }
            verz.put(v, e.getValue() instanceof Number n ? Math.max(1, n.intValue()) : 1);
        }
        int von = 1;
        int bis = 1;
        Object menge = m.get("menge");
        if (menge instanceof List<?> l && l.size() == 2 && l.get(0) instanceof Number a
                && l.get(1) instanceof Number b) {
            von = a.intValue();
            bis = b.intValue();
        } else if (menge instanceof Number n) {
            von = n.intValue();
            bis = von;
        }
        if (von < 1 || bis < von || bis > 64) {
            klagen.add(pfad + ": menge muss [von, bis] mit 1 <= von <= bis <= 64 sein - die"
                    + " Zeile faellt weg.");
            return null;
        }
        String anzeige = m.get("anzeige") == null ? "" : String.valueOf(m.get("anzeige"));
        return new Beutezeile(name, gegenstand, von, bis, gewicht, anzeige, verz);
    }

    private static Art art(String name, Map<String, Object> m, Set<String> bausteinTypen,
                           Predicate<String> wesenBekannt, Predicate<String> gegenstandBekannt,
                           Predicate<String> partikelBekannt, Set<String> tabellen,
                           List<String> klagen) {
        String pfad = "gegner.yml arten." + name;
        if (!name.matches(NAME)) {
            klagen.add(pfad + ": der Name ist nicht klein geschrieben - die Art faellt weg.");
            return null;
        }
        if (goldSchluessel(m, pfad, klagen, true)) {
            return null;
        }
        Stufe stufe;
        try {
            stufe = Stufe.valueOf(String.valueOf(m.get("stufe")).trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException fehler) {
            klagen.add(pfad + ".stufe: " + m.get("stufe") + " ist keine Stufe (elite,"
                    + " glueckstier, miniboss) - die Art faellt weg.");
            return null;
        }
        String basis = klein(m.get("basis"));
        if (basis == null || !wesenBekannt.test(basis)) {
            klagen.add(pfad + ".basis: unbekanntes Wesen " + basis + " - die Art faellt weg.");
            return null;
        }
        String anzeige = m.get("anzeige") == null ? name : String.valueOf(m.get("anzeige"));
        Map<String, Double> attribute = new LinkedHashMap<>();
        map(m.get("attribute")).forEach((k, v) -> {
            if (v instanceof Number n && n.doubleValue() >= 0.0) {
                attribute.put(k.toLowerCase(Locale.ROOT), n.doubleValue());
            } else {
                klagen.add(pfad + ".attribute." + k + ": keine Zahl ab 0 - der Wert faellt weg.");
            }
        });
        Map<String, String> ausruestung = new LinkedHashMap<>();
        map(m.get("ausruestung")).forEach((k, v) -> {
            String g = klein(v);
            if (g != null && gegenstandBekannt.test(g)) {
                ausruestung.put(k, g);
            } else {
                klagen.add(pfad + ".ausruestung." + k + ": unbekannter Gegenstand " + g
                        + " - der Platz bleibt leer.");
            }
        });
        Set<String> immun = new LinkedHashSet<>();
        for (Object o : liste(m.get("immun"))) {
            immun.add(String.valueOf(o).trim().toLowerCase(Locale.ROOT));
        }
        long topf = zahl(m, "topf", 0, 0, (int) TOPF_HOECHSTENS, klagen);
        long preis = zahl(m, "lockmittel-preis", 0, 0, (int) PREIS_HOECHSTENS, klagen);
        if (stufe != Stufe.MINIBOSS && (topf > 0L || preis > 0L)) {
            klagen.add(pfad + ": Topf und Lockmittel gibt es nur fuer Minibosse - beide 0.");
            topf = 0L;
            preis = 0L;
        }
        if (preis > 0L && preis < topf) {
            klagen.add(pfad + ".lockmittel-preis: " + preis + " liegt unter dem Topf " + topf
                    + " - ein Lockmittel kostet nie weniger als der Topf; es gibt keins.");
            preis = 0L;
        }
        String beute = klein(m.get("beute"));
        if (beute != null && !tabellen.contains(beute)) {
            klagen.add(pfad + ".beute: keine Tabelle " + beute + " unter beute: - ohne Beute.");
            beute = null;
        }
        String partikel = klein(m.get("partikel"));
        if (partikel != null && !partikelBekannt.test(partikel)) {
            klagen.add(pfad + ".partikel: " + partikel + " gibt es nicht oder braucht Daten"
                    + " - ohne Partikel.");
            partikel = null;
        }
        // Das Lockmittel als Gegenstand [Q45 G3]: Vanilla-Gegenstand und Name.
        String lockGegenstand = klein(m.get("lockmittel-gegenstand"));
        if (lockGegenstand == null) {
            lockGegenstand = LOCKMITTEL_GEGENSTAND;
        } else if (!gegenstandBekannt.test(lockGegenstand)) {
            klagen.add(pfad + ".lockmittel-gegenstand: unbekannter Gegenstand " + lockGegenstand
                    + " - es gilt " + LOCKMITTEL_GEGENSTAND + ".");
            lockGegenstand = LOCKMITTEL_GEGENSTAND;
        }
        Object lockRoh = m.get("lockmittel-name");
        String lockName = lockRoh == null || String.valueOf(lockRoh).isBlank()
                ? anzeige : String.valueOf(lockRoh).trim();
        int lebensdauer = zahl(m, "lebensdauer-sekunden", 0, 0, 3600, klagen);
        int lohnFaktor = zahl(m, "lohn-faktor", stufe == Stufe.ELITE ? 3 : 0, 0, 10, klagen);
        if (stufe != Stufe.ELITE) {
            lohnFaktor = 0;
        }
        List<Baustein> bausteine = new ArrayList<>();
        map(m.get("bausteine")).forEach((bname, roh) -> {
            Map<String, Object> b = map(roh);
            String typ = klein(b.get("typ"));
            if (typ == null || !bausteinTypen.contains(typ)) {
                klagen.add(pfad + ".bausteine." + bname + ": unbekannter Baustein " + typ
                        + " - die Zeile faellt weg.");
                return;
            }
            Map<String, Object> werte = new LinkedHashMap<>(b);
            werte.remove("typ");
            String bp = klein(werte.get("partikel"));
            if (bp != null && !partikelBekannt.test(bp)) {
                klagen.add(pfad + ".bausteine." + bname + ".partikel: " + bp + " gibt es nicht"
                        + " oder braucht Daten - es gilt die Vorgabe des Bausteins.");
                werte.remove("partikel");
            }
            bausteine.add(new Baustein(bname, typ, werte));
        });
        return new Art(name, anzeige, stufe, basis, attribute, ausruestung, immun, topf, preis,
                beute, partikel, lebensdauer, lohnFaktor, bausteine, lockGegenstand, lockName);
    }

    private static Auftritt auftritt(String welt, String artname, Map<String, Object> m,
                                     Map<String, Art> arten, List<String> klagen) {
        String pfad = "gegner.yml welten." + welt + "." + artname;
        Art art = arten.get(artname);
        if (art == null) {
            klagen.add(pfad + ": keine Art " + artname + " unter arten: - die Zeile faellt weg.");
            return null;
        }
        if (goldSchluessel(m, pfad, klagen, true)) {
            return null;
        }
        Ortsregel ort;
        try {
            ort = Ortsregel.valueOf(String.valueOf(m.getOrDefault("ort", "offen")).trim()
                    .toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException fehler) {
            klagen.add(pfad + ".ort: " + m.get("ort") + " ist keine Ortsregel (offen, meer,"
                    + " eigene-einheit) - die Zeile faellt weg.");
            return null;
        }
        int abkling = zahl(m, "abklingzeit-minuten", 720, 1, 100_000, klagen);
        Wild wild = null;
        if (m.get("wild") != null) {
            Map<String, Object> w = map(m.get("wild"));
            Set<String> ersetzt = new LinkedHashSet<>();
            for (Object o : liste(w.get("ersetzt"))) {
                ersetzt.add(String.valueOf(o).trim().toLowerCase(Locale.ROOT));
            }
            Set<String> biome = new LinkedHashSet<>();
            for (Object o : liste(w.get("biome"))) {
                biome.add(String.valueOf(o).trim().toLowerCase(Locale.ROOT));
            }
            List<?> hoehe = liste(w.get("hoehe"));
            int von = -64;
            int bis = 320;
            if (hoehe.size() == 2 && hoehe.get(0) instanceof Number a
                    && hoehe.get(1) instanceof Number b) {
                von = a.intValue();
                bis = b.intValue();
            }
            Tageszeit zeit;
            try {
                zeit = Tageszeit.valueOf(String.valueOf(w.getOrDefault("zeit", "egal")).trim()
                        .toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException fehler) {
                klagen.add(pfad + ".wild.zeit: " + w.get("zeit") + " ist keine Tageszeit"
                        + " (egal, nacht, tag) - egal.");
                zeit = Tageszeit.EGAL;
            }
            if (ersetzt.isEmpty()) {
                klagen.add(pfad + ".wild.ersetzt: leer - kein wildes Erscheinen.");
            } else {
                wild = new Wild(ersetzt, zahl(w, "chance-promille", 1, 0, 1000, klagen), biome,
                        von, bis, zeit, jaNein(w.get("nur-gewitter"), false));
            }
        }
        boolean lockmittel = jaNein(m.get("lockmittel"), false);
        if (lockmittel && !art.hatLockmittel()) {
            klagen.add(pfad + ".lockmittel: die Art " + artname + " hat keinen"
                    + " lockmittel-preis - kein Lockmittel.");
            lockmittel = false;
        }
        Truhenwache truhe = null;
        if (m.get("truhenwache") != null) {
            Map<String, Object> t = map(m.get("truhenwache"));
            Set<String> truhen = new LinkedHashSet<>();
            for (Object o : liste(t.get("truhen"))) {
                truhen.add(String.valueOf(o).trim().toLowerCase(Locale.ROOT));
            }
            if (!art.stufe().istBoss() || truhen.isEmpty()) {
                klagen.add(pfad + ".truhenwache: nur fuer Minibosse und mit truhen - keine.");
            } else {
                truhe = new Truhenwache(truhen, zahl(t, "prozent", 10, 0, 100, klagen));
            }
        }
        if (art.stufe().istBoss() && wild == null && !lockmittel && truhe == null) {
            klagen.add(pfad + ": weder wild noch Lockmittel noch Truhenwache - die Zeile"
                    + " faellt weg.");
            return null;
        }
        if (!art.stufe().istBoss() && wild == null) {
            klagen.add(pfad + ": besondere Mobs und Glueckstiere brauchen wild: - die Zeile"
                    + " faellt weg.");
            return null;
        }
        int inselstufe = zahl(m, "mindest-inselstufe", 0, 0, 100, klagen);
        return new Auftritt(welt, artname, ort, abkling, wild, lockmittel, truhe, inselstufe);
    }

    // ------------------------------------------------------------------ Helfer

    /**
     * Ob irgendwo in dieser Zeile (auch verschachtelt) ein Schluessel mit {@code gold}
     * beginnt. Werte zaehlen NICHT: {@code gold_ingot} ist Beute, {@code goldmark:} nie.
     */
    static boolean goldSchluessel(Map<String, Object> m, String pfad, List<String> klagen,
                                  boolean melden) {
        for (Map.Entry<String, Object> e : m.entrySet()) {
            String k = e.getKey().toLowerCase(Locale.ROOT);
            if (k.startsWith("gold")) {
                if (melden) {
                    klagen.add(pfad + "." + e.getKey() + ": Goldmark gibt es bei Gegnern nie -"
                            + " die Zeile faellt weg.");
                }
                return true;
            }
            if (!(e.getValue() instanceof Map<?, ?> unter)) {
                continue;
            }
            if (NAMENSLISTEN.contains(k)) {
                // Darunter stehen NAMEN von Eintraegen (eine Beutezeile "gold" ist kein
                // Goldmark-Schluessel) - geprueft werden die Werte jedes Eintrags.
                for (Map.Entry<String, Object> kind : map(unter).entrySet()) {
                    if (kind.getValue() instanceof Map<?, ?> eintrag && goldSchluessel(
                            map(eintrag), pfad + "." + k + "." + kind.getKey(), klagen, melden)) {
                        return true;
                    }
                }
            } else if (goldSchluessel(map(unter), pfad + "." + e.getKey(), klagen, melden)) {
                return true;
            }
        }
        return false;
    }

    /** Schluessel, unter denen Eintragsnamen stehen und keine Einstellungen. */
    private static final Set<String> NAMENSLISTEN = Set.of("zeilen", "bausteine");

    @SuppressWarnings("unchecked")
    static Map<String, Object> map(Object o) {
        if (!(o instanceof Map<?, ?> m)) {
            return Map.of();
        }
        Map<String, Object> aus = new LinkedHashMap<>();
        ((Map<Object, Object>) m).forEach((k, v) -> aus.put(String.valueOf(k), v));
        return aus;
    }

    private static List<?> liste(Object o) {
        return o instanceof List<?> l ? l : List.of();
    }

    private static String klein(Object o) {
        if (o == null) {
            return null;
        }
        String s = String.valueOf(o).trim().toLowerCase(Locale.ROOT);
        return s.isEmpty() ? null : s;
    }

    private static boolean jaNein(Object o, boolean vorgabe) {
        return o instanceof Boolean b ? b : vorgabe;
    }

    private static int zahl(Map<String, Object> m, String schluessel, int vorgabe, int min,
                            int max, List<String> klagen) {
        Object o = m.get(schluessel);
        if (o == null) {
            return vorgabe;
        }
        if (!(o instanceof Number n) || n.doubleValue() != Math.rint(n.doubleValue())) {
            klagen.add("gegner.yml " + schluessel + ": " + o + " ist keine ganze Zahl - "
                    + vorgabe + ".");
            return vorgabe;
        }
        long w = n.longValue();
        if (w < min || w > max) {
            klagen.add("gegner.yml " + schluessel + ": " + w + " liegt nicht zwischen " + min
                    + " und " + max + " - " + vorgabe + ".");
            return vorgabe;
        }
        return (int) w;
    }
}
