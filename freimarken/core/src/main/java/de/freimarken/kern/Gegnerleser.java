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
    /**
     * Nie als Beute [R49 A]: was einen Vanilla-Boss oder Ueberfall ruft - sonst naehrte
     * die Beute den naechsten Kampf (Endkristall: Drache; Unheilvolle Flasche: Ueberfall).
     */
    public static final Set<String> BEUTE_GESPERRT = Set.of("end_crystal", "ominous_bottle");
    /** Die Grundwesen der Stufe vanilla [R49 A] - nur sie werden uebernommen. */
    public static final Set<String> VANILLA_BASEN = Set.of("wither", "warden", "ender_dragon",
            "elder_guardian");
    /** Die Umgebung (welten.<w>.umgebung der config.yml) der Welten mit dem Drachen. */
    public static final String UMGEBUNG_ENDE = "ende";
    /** Die Wochentage des Termins [R49 A], wie man sie schreibt. */
    static final Map<String, java.time.DayOfWeek> WOCHENTAGE = Map.of(
            "montag", java.time.DayOfWeek.MONDAY, "dienstag", java.time.DayOfWeek.TUESDAY,
            "mittwoch", java.time.DayOfWeek.WEDNESDAY,
            "donnerstag", java.time.DayOfWeek.THURSDAY, "freitag", java.time.DayOfWeek.FRIDAY,
            "samstag", java.time.DayOfWeek.SATURDAY, "sonntag", java.time.DayOfWeek.SUNDAY);
    /** Die Schluessel der Uebernahme [R49 A] - nur bei Stufe vanilla. */
    static final List<String> UEBERNAHME_SCHLUESSEL = List.of("gruende", "ankunft-abstand",
            "je-erbauer", "hoechstens-je-welt", "erstattung", "kampf-radius", "wecken",
            "ritual-radius", "erstsieg-ei", "netz-hoechstens", "struktur", "explosionen",
            "kristall-beitrag", "ei-podest");
    /**
     * "abgewehrt" je zerstoertem Heilkristall, wenn {@code kristall-beitrag} fehlt [R49b F49d]
     * - mal {@code anteil.gewicht-abgewehrt} (ab Werk 40) so viel wie 10 Schaden.
     */
    public static final int KRISTALL_BEITRAG = 25;
    /** Die Schalter, die nur bei Stufe vanilla wirken [R49 A]. */
    static final List<String> NUR_VANILLA = List.of("bleibt", "leiste", "bloecke",
            "vanilla-beute", "erfahrung");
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
    public record Weltlage(Map<String, String> arten, Set<String> frieden, Set<String> besitz,
                           Map<String, String> umgebung) {
        /** Weltarten, die Besitzeinheiten haben (Parzellen, Grundstuecke, Inseln, Wolken). */
        public static final Set<String> WELTARTEN_MIT_BESITZ = Set.of("raster", "flach",
                "stadtfelder", "inseln", "wolken");

        /** Ohne Sicherungen und Umgebungen [Q45]: Besitz nur nach der Weltart. */
        public Weltlage(Map<String, String> arten, Set<String> frieden) {
            this(arten, frieden, Set.of(), Map.of());
        }

        public Weltlage {
            arten = Map.copyOf(arten);
            frieden = Set.copyOf(frieden);
            besitz = Set.copyOf(besitz);
            umgebung = Map.copyOf(umgebung);
        }

        /**
         * Ob diese Welt Besitzeinheiten hat [R49 A]: nach ihrer Art oder weil sie
         * ausdruecklich genannt ist (die Welt der Hochwald-Sicherungen).
         */
        public boolean hatBesitz(String welt) {
            return besitz.contains(welt) || WELTARTEN_MIT_BESITZ.contains(arten.get(welt));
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
        return lies(wurzel, lage, bausteinTypen, Set.of(), wesenBekannt, gegenstandBekannt,
                partikelBekannt, ursache -> true);
    }

    /**
     * Liest die ganze Datei - mit den Fragen an den Server [G48]: Eine Ursache unter
     * {@code immun:}, {@code anteil.brand-ursachen} und {@code anteil.schlag-ursachen}, die
     * es nicht gibt, klagt und faellt
     * weg (sonst wirkte ein Tippfehler stumm); ebenso das Wesen eines Gefolge-Bausteins
     * ({@code ruf.wesen}) und ein Gefolge-Baustein an einem Gegner, der kein Miniboss ist
     * (besondere Mobs und Glueckstiere rufen nie Gefolge).
     *
     * @param gefolgeTypen   die Bausteintypen, die Gefolge rufen (Bausteintafel: ruf)
     * @param ursacheBekannt ob eine Schadensursache (klein) existiert
     */
    public static Ergebnis lies(Map<String, Object> wurzel, Weltlage lage,
                                Set<String> bausteinTypen, Set<String> gefolgeTypen,
                                Predicate<String> wesenBekannt,
                                Predicate<String> gegenstandBekannt,
                                Predicate<String> partikelBekannt,
                                Predicate<String> ursacheBekannt) {
        return lies(wurzel, lage, bausteinTypen, gefolgeTypen, wesenBekannt, gegenstandBekannt,
                partikelBekannt, ursacheBekannt, grund -> true);
    }

    /**
     * Liest die ganze Datei - dazu die Frage nach den Spawngruenden [R49 A]: Ein Grund unter
     * {@code welten.<w>.<art>.gruende}, den es nicht gibt, klagt und faellt weg.
     *
     * @param grundBekannt ob ein Spawngrund (klein, wie Bukkit) existiert
     */
    public static Ergebnis lies(Map<String, Object> wurzel, Weltlage lage,
                                Set<String> bausteinTypen, Set<String> gefolgeTypen,
                                Predicate<String> wesenBekannt,
                                Predicate<String> gegenstandBekannt,
                                Predicate<String> partikelBekannt,
                                Predicate<String> ursacheBekannt,
                                Predicate<String> grundBekannt) {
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
        int leineTiefe = zahl(wurzel, "leine-tiefe", Gegnerwerte.LEINE_TIEFE_VORGABE, 1, 64,
                klagen);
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
        Anteilwerte anteil = anteil(map(wurzel.get("anteil")), ursacheBekannt, klagen);

        Map<String, Beutetabelle> beute = new LinkedHashMap<>();
        map(wurzel.get("beute")).forEach((name, roh) -> {
            Beutetabelle t = tabelle(name, map(roh), gegenstandBekannt, klagen);
            if (t != null) {
                beute.put(name, t);
            }
        });

        Map<String, Art> arten = new LinkedHashMap<>();
        map(wurzel.get("arten")).forEach((name, roh) -> {
            Art a = art(name, map(roh), bausteinTypen, gefolgeTypen, wesenBekannt,
                    gegenstandBekannt, partikelBekannt, ursacheBekannt, beute.keySet(), klagen);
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
                Auftritt a = auftritt(welt, artname, map(eintrag), arten, lage,
                        gegenstandBekannt, grundBekannt, klagen);
                if (a != null) {
                    liste.put(artname, a);
                }
            });
            welten.put(welt, liste);
        });

        Gegnerwerte.Ueberfallwerte ueberfall = ueberfall(wurzel.get("ueberfall"), lage, arten,
                beute.keySet(), klagen);
        Gegnerwerte.Titelwerte titel = titel(map(wurzel.get("titel")), arten, ueberfall,
                klagen);
        Gegnerwerte werte = new Gegnerwerte(an, takt, hoechstens, radius, leine, rueckzug,
                zuschlag, zuschlagBis, netzHoechstens, netzSchaden, netzWelten, vorlauf, anteil,
                arten,
                welten, beute, titel, chronik(map(wurzel.get("chronik")), klagen), leineTiefe,
                ueberfall);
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
                + " (wild, Truhenwache und Vanilla-Bosse, jeder Topf sofort nach seinem Takt;"
                + " ein Termin zaehlt als ein Topf je Tag; Lockmittel schaffen kein Geld, sie"
                + " kosten den Topf).");
        zeilen.addAll(vanillabericht(w));
        zeilen.addAll(titelbericht(w.titel()));
        return zeilen;
    }

    /**
     * Die Berichtzeilen der Vanilla-Bosse und Ueberfaelle [R49 A]: je Auftritt Welt, Topf
     * und Takt; die Ueberfaelle mit Welten, Umkreis und Grenze.
     */
    static List<String> vanillabericht(Gegnerwerte w) {
        List<String> je = new ArrayList<>();
        w.welten().forEach((welt, liste) -> liste.values().forEach(a -> {
            Art art = w.arten().get(a.art());
            if (art != null && art.stufe().istVanilla()) {
                je.add(a.art() + " in " + welt + " (Topf " + art.topf() + ", "
                        + taktText(a.takt()) + ")");
            }
        }));
        List<String> zeilen = new ArrayList<>();
        if (!je.isEmpty()) {
            zeilen.add("Gegner: Vanilla-Bosse - " + String.join(", ", je) + ".");
        }
        Gegnerwerte.Ueberfallwerte u = w.ueberfall();
        zeilen.add(u.an()
                ? "Gegner: Ueberfaelle nur in " + String.join(", ", new java.util.TreeSet<>(
                        u.welten())) + ", ohne fremden Besitz im Umkreis " + u.pruefRadius()
                        + ", hoechstens " + u.hoechstensGleichzeitig() + " zugleich; kein Topf"
                        + " (Jaegerlohn), persoenliche Beute alle " + u.abklingzeitMinuten()
                        + " Minuten je Welt."
                : "Gegner: Ueberfaelle werden nicht gefuehrt (ueberfall.an: false oder fehlt).");
        return zeilen;
    }

    /**
     * Die Zeilen der Termine [R49 A] fuer Start und Neuladen: je Vanilla-Boss mit Takt termin
     * sein Topf je Woche und der naechste Termin in Ortszeit - laeuft das Fenster gerade, bis
     * wann.
     */
    public static List<String> terminzeilen(Gegnerwerte w, java.time.Instant jetzt,
                                            java.time.ZoneId zone) {
        java.time.format.DateTimeFormatter form = java.time.format.DateTimeFormatter
                .ofPattern("dd.MM.yyyy HH:mm");
        List<String> zeilen = new ArrayList<>();
        w.welten().forEach((welt, liste) -> liste.values().forEach(a -> {
            Art art = w.arten().get(a.art());
            if (art == null || !art.stufe().istVanilla()
                    || a.takt().form() != Gegnerwerte.Taktform.TERMIN) {
                return;
            }
            Gegnerwerte.Termin t = a.takt().termin();
            Gegnerwerte.Fenster f = t.fenster(jetzt, zone, a.kampfHoechstensMinuten());
            String wann = f != null
                    ? "das Fenster laeuft bis " + form.format(f.ende().atZone(zone))
                    : "naechster Termin " + form.format(t.naechsterBeginn(jetzt, zone)
                            .atZone(zone));
            zeilen.add("Gegner: " + art.anzeige() + " (" + a.art() + ", " + welt + ") - "
                    + taktText(a.takt()) + ", Topf " + art.topf() + " Mark je Woche; " + wann
                    + " (" + zone.getId() + ").");
        }));
        return zeilen;
    }

    /** Ein Takt als Text [R49 A]. */
    public static String taktText(Gegnerwerte.Takt t) {
        return switch (t.form()) {
            case ABKLINGZEIT -> "alle " + t.minuten() + " Minuten";
            case TOEPFE_JE_TAG -> t.toepfeJeTag() + " Toepfe je Tag";
            case TERMIN -> "Termin " + WOCHENTAGE.entrySet().stream()
                    .filter(e -> e.getValue() == t.termin().wochentag()).map(Map.Entry::getKey)
                    .findFirst().orElse("?") + " " + t.termin().uhrzeit();
        };
    }

    /**
     * Die Berichtzeilen der Titel [B48]: die Stufen je Welt (eine veraltete gegner.yml ohne
     * die Stufen 10 und 50 faellt so beim Start auf) und der Wochenbeste Bezwinger mit
     * seiner Obergrenze neuen Geldes je Woche.
     */
    static List<String> titelbericht(Gegnerwerte.Titelwerte t) {
        List<String> zeilen = new ArrayList<>();
        if (!t.welten().isEmpty()) {
            List<String> je = new ArrayList<>();
            t.welten().forEach((welt, stufen) -> je.add(welt + " " + String.join("/",
                    stufen.stream().map(s -> String.valueOf(s.ab())).toList())));
            zeilen.add("Gegner: Titelstufen (Siege je Welt): " + String.join(", ", je) + ".");
        }
        Gegnerwerte.Wochenbester wb = t.wochenbester();
        zeilen.add(wb.an()
                ? "Gegner: Wochenbester Bezwinger - hoechstens " + wb.mark() + " Mark neues"
                        + " Geld je Woche" + (wb.kosmetik() == null ? ""
                        : " und der Titel " + wb.kosmetik()) + "."
                : "Gegner: kein Wochenbester Bezwinger (titel.wochenbester fehlt).");
        return zeilen;
    }

    /**
     * Die Obergrenze neuen Geldes je Tag: je wildem oder Truhenwachen-Auftritt eines Bosses
     * mit Topf {@code topf * (1440 / abklingzeit)}, aufgerundet. Lockmittel zaehlen nicht:
     * Der Preis ist nie unter dem Topf. [R49 A] Dazu jeder Vanilla-Boss mit Topf: Topf mal
     * {@link #toepfeJeTag} (ein Termin zaehlt als ein Topf - der hoechste Tag der Woche).
     */
    public static long obergrenzeJeTag(Gegnerwerte w) {
        long summe = 0L;
        for (Map<String, Auftritt> liste : w.welten().values()) {
            for (Auftritt a : liste.values()) {
                Art art = w.arten().get(a.art());
                if (art == null || art.topf() <= 0L) {
                    continue;
                }
                summe += art.topf() * toepfeJeTag(art, a);
            }
        }
        return summe;
    }

    /**
     * Wie viele Toepfe dieser Auftritt hoechstens an einem Tag zahlt [R49 A] - die EINE
     * Rechnung fuer Obergrenze und Ankaufpruefung: Miniboss nur wild oder Truhenwache (der
     * Takt ist die Abklingzeit), Vanilla-Boss nach seinem Takt, sonst 0.
     */
    public static long toepfeJeTag(Art art, Auftritt a) {
        if (art.stufe().istVanilla()) {
            return a.takt().rundenJeTag();
        }
        if (!art.stufe().istBoss() || (a.wild() == null && a.truhenwache() == null)) {
            return 0L;
        }
        return Gegnerwerte.Takt.abklingzeit(a.abklingzeitMinuten()).rundenJeTag();
    }

    // ------------------------------------------------------------------ Ebenen

    private static Anteilwerte anteil(Map<String, Object> m, Predicate<String> ursacheBekannt,
                                      List<String> klagen) {
        Anteilwerte v = Anteilwerte.VORGABE;
        // Brand [G48]: ohne Schluessel die Vorgabe; eine leere Liste heisst "kein Brand".
        Set<String> brand = new LinkedHashSet<>();
        if (m.get("brand-ursachen") == null) {
            brand.addAll(v.brandUrsachen());
        } else {
            brand.addAll(ursachen(m.get("brand-ursachen"), "gegner.yml anteil.brand-ursachen",
                    ursacheBekannt, klagen));
        }
        // Schlag [G48]: ohne Schluessel die Vorgabe; eine leere Liste heisst "kein Schlag" -
        // dann zaehlt Brand fuer niemanden.
        Set<String> schlag = new LinkedHashSet<>();
        if (m.get("schlag-ursachen") == null) {
            schlag.addAll(v.schlagUrsachen());
        } else {
            schlag.addAll(ursachen(m.get("schlag-ursachen"), "gegner.yml anteil.schlag-ursachen",
                    ursacheBekannt, klagen));
        }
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
                jaegerBeruf(m.get("jaeger-beruf"), v.jaegerBeruf(), klagen),
                zahl(m, "brand-frist-sekunden", v.brandFristSekunden(), 0, 60, klagen),
                brand, schlag);
    }

    /**
     * Eine Liste von Schadensursachen (klein) [G48]: Was es nicht gibt, klagt und faellt
     * weg - ein Tippfehler wirkte sonst stumm.
     */
    private static Set<String> ursachen(Object roh, String pfad,
                                        Predicate<String> ursacheBekannt, List<String> klagen) {
        Set<String> aus = new LinkedHashSet<>();
        if (roh != null && !(roh instanceof List<?>)) {
            klagen.add(pfad + ": " + roh + " ist keine Liste wie [fire, fire_tick] - leer.");
        }
        for (Object o : liste(roh)) {
            String u = String.valueOf(o).trim().toLowerCase(Locale.ROOT);
            if (ursacheBekannt.test(u)) {
                aus.add(u);
            } else {
                klagen.add(pfad + ": unbekannte Schadensursache " + u + " - der Eintrag"
                        + " faellt weg.");
            }
        }
        return aus;
    }

    /**
     * Die Titelstufen [Q45 G3]: {@code zaehlt-als} (Welt -> Welt) und je Welt eine Liste
     * {@code {ab, kosmetik}}. Eine kaputte Zeile klagt und faellt weg; ob es den Posten in
     * der config.yml gibt, fragt erst die Vergabe (sie nennt ihn sonst im Protokoll).
     */
    private static Gegnerwerte.Titelwerte titel(Map<String, Object> m, Map<String, Art> arten,
                                                Gegnerwerte.Ueberfallwerte ueberfall,
                                                List<String> klagen) {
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
        // Die Titelleitern je ART [R49 A]: Name einer Art mit Kampf (Miniboss, Vanilla) oder
        // der Name der Ueberfaelle (ueberfall.art) - sonst zaehlte nie ein Sieg.
        Map<String, List<Gegnerwerte.Titelstufe>> jeArt = new LinkedHashMap<>();
        map(m.get("arten")).forEach((art, roh) -> {
            Art a = arten.get(art);
            boolean gilt = (a != null && a.stufe().hatKampf()) || art.equals(ueberfall.art());
            if (!gilt) {
                klagen.add("gegner.yml titel.arten." + art + ": keine Art mit Kampf (miniboss,"
                        + " vanilla) und nicht ueberfall.art - die Leiter faellt weg.");
                return;
            }
            jeArt.put(art, stufen("gegner.yml titel.arten." + art, roh, klagen));
        });
        return new Gegnerwerte.Titelwerte(zaehltAls, welten,
                wochenbester(map(m.get("wochenbester")), klagen), jeArt);
    }

    /** Eine Liste {ab, kosmetik} [R49 A] - eine kaputte Stufe klagt und faellt weg. */
    private static List<Gegnerwerte.Titelstufe> stufen(String pfad, Object roh,
                                                       List<String> klagen) {
        List<Gegnerwerte.Titelstufe> stufen = new ArrayList<>();
        for (Object o : liste(roh)) {
            Map<String, Object> z = map(o);
            Object ab = z.get("ab");
            String kosmetik = klein(z.get("kosmetik"));
            if (ab instanceof Number n && n.intValue() >= 1 && n.intValue() <= 100_000
                    && kosmetik != null && kosmetik.matches(NAME)) {
                stufen.add(new Gegnerwerte.Titelstufe(n.intValue(), kosmetik));
            } else {
                klagen.add(pfad + ": " + o + " braucht ab (1 bis 100000) und kosmetik - die"
                        + " Stufe faellt weg.");
            }
        }
        return stufen;
    }

    /**
     * Die UEBERFAELLE [R49 A]: Block {@code ueberfall:}. Fehlt er, werden keine gefuehrt.
     * Welten muessen Gegner haben duerfen (wie welten:); hauptmann und bannerherr sind
     * Elite-Arten; beute eine Tabelle. Ein Topf ist hier nicht ausdrueckbar - der Jaegerlohn
     * ist der Geldweg.
     */
    private static Gegnerwerte.Ueberfallwerte ueberfall(Object roh, Weltlage lage,
                                                        Map<String, Art> arten,
                                                        Set<String> tabellen,
                                                        List<String> klagen) {
        if (roh == null) {
            return Gegnerwerte.Ueberfallwerte.AUS;
        }
        Map<String, Object> m = map(roh);
        String pfad = "gegner.yml ueberfall";
        if (goldSchluessel(m, pfad, klagen, true)) {
            return Gegnerwerte.Ueberfallwerte.AUS;
        }
        if (m.containsKey("topf")) {
            klagen.add(pfad + ".topf: Ueberfaelle haben keinen Topf (der Jaegerlohn ist der"
                    + " Geldweg) - der Schluessel wirkt nicht.");
        }
        Gegnerwerte.Ueberfallwerte v = Gegnerwerte.Ueberfallwerte.AUS;
        Set<String> welten = new LinkedHashSet<>();
        for (Object o : liste(m.get("welten"))) {
            String welt = String.valueOf(o).trim();
            String verbot = lage.verbot(welt);
            if (verbot != null) {
                klagen.add(pfad + ".welten: " + welt + " - " + verbot + "; faellt weg.");
            } else {
                welten.add(welt);
            }
        }
        String art = klein(m.get("art"));
        if (art == null || !art.matches(NAME) || arten.containsKey(art)) {
            if (art != null) {
                klagen.add(pfad + ".art: " + art + " ist kein freier Name (keine Art unter"
                        + " arten:) - es gilt " + v.art() + ".");
            }
            art = v.art();
        }
        String beute = klein(m.get("beute"));
        if (beute != null && !tabellen.contains(beute)) {
            klagen.add(pfad + ".beute: keine Tabelle " + beute + " unter beute: - ohne Beute.");
            beute = null;
        }
        String anzeige = m.get("anzeige") == null ? v.anzeige()
                : String.valueOf(m.get("anzeige")).trim();
        return new Gegnerwerte.Ueberfallwerte(jaNein(m.get("an"), true), welten,
                zahl(m, "pruef-radius", v.pruefRadius(), 0, 512, klagen),
                zahl(m, "hoechstens-gleichzeitig", v.hoechstensGleichzeitig(), 0, 20, klagen),
                zahl(m, "spieler-schaden-mindest-prozent", v.spielerSchadenMindestProzent(), 0,
                        100, klagen),
                zahl(m, "abklingzeit-minuten", v.abklingzeitMinuten(), 1, 100_000, klagen),
                zahl(m, "kampf-hoechstens-minuten", v.kampfHoechstensMinuten(), 1, 1440, klagen),
                art, anzeige.isEmpty() ? v.anzeige() : anzeige, beute,
                eliteArt(m.get("hauptmann"), pfad + ".hauptmann", arten, klagen),
                eliteArt(m.get("bannerherr"), pfad + ".bannerherr", arten, klagen),
                jaNein(m.get("flasche-zurueck"), true),
                zahl(m, "hoechstens-minuten", v.hoechstensMinuten(), 0, 10_080, klagen));
    }

    /** Eine Elite-Art unter arten: (leer = aus) [R49 A] - sonst Klage und aus. */
    private static String eliteArt(Object roh, String pfad, Map<String, Art> arten,
                                   List<String> klagen) {
        String name = klein(roh);
        if (name == null) {
            return null;
        }
        Art a = arten.get(name);
        if (a == null || a.stufe() != Stufe.ELITE) {
            klagen.add(pfad + ": " + name + " ist keine Art der Stufe elite - aus.");
            return null;
        }
        return name;
    }

    /** Der hoechste Wochenpreis des Bezwingers [B48] - neues Geld, darum begrenzt. */
    static final long WOCHENBESTER_HOECHSTENS = 100_000L;

    /**
     * Der Wochenbeste Bezwinger [B48]: {@code mark} (0 bis 100000) und {@code kosmetik} (ein
     * Posten, leer = keiner). Fehlt der Abschnitt, gibt es keinen Wochenabschluss.
     */
    private static Gegnerwerte.Wochenbester wochenbester(Map<String, Object> m,
                                                         List<String> klagen) {
        if (m.isEmpty()) {
            return Gegnerwerte.Wochenbester.KEINER;
        }
        long mark = 0L;
        Object roh = m.get("mark");
        if (roh instanceof Number n && n.doubleValue() == Math.rint(n.doubleValue())
                && n.longValue() >= 0L && n.longValue() <= WOCHENBESTER_HOECHSTENS) {
            mark = n.longValue();
        } else if (roh != null) {
            klagen.add("gegner.yml titel.wochenbester.mark: " + roh + " ist keine ganze Zahl"
                    + " von 0 bis " + WOCHENBESTER_HOECHSTENS + " - 0 Mark.");
        }
        String kosmetik = klein(m.get("kosmetik"));
        if (kosmetik != null && !kosmetik.matches(NAME)) {
            klagen.add("gegner.yml titel.wochenbester.kosmetik: " + kosmetik + " ist kein"
                    + " Postenname - ohne Titel.");
            kosmetik = null;
        }
        return new Gegnerwerte.Wochenbester(mark, kosmetik);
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
        if (BEUTE_GESPERRT.contains(gegenstand)) {
            klagen.add(pfad + ": " + gegenstand + " ist als Beute gesperrt (er ruft einen"
                    + " Vanilla-Boss oder Ueberfall) - die Zeile faellt weg.");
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
                           Set<String> gefolgeTypen,
                           Predicate<String> wesenBekannt, Predicate<String> gegenstandBekannt,
                           Predicate<String> partikelBekannt,
                           Predicate<String> ursacheBekannt, Set<String> tabellen,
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
                    + " glueckstier, miniboss, vanilla) - die Art faellt weg.");
            return null;
        }
        String basis = klein(m.get("basis"));
        if (basis == null || !wesenBekannt.test(basis)) {
            klagen.add(pfad + ".basis: unbekanntes Wesen " + basis + " - die Art faellt weg.");
            return null;
        }
        if (stufe.istVanilla() && !VANILLA_BASEN.contains(basis)) {
            klagen.add(pfad + ".basis: " + basis + " - die Stufe vanilla uebernimmt nur "
                    + String.join(", ", new java.util.TreeSet<>(VANILLA_BASEN))
                    + " - die Art faellt weg.");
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
        Set<String> immun = ursachen(m.get("immun"), pfad + ".immun", ursacheBekannt, klagen);
        long topf = zahl(m, "topf", 0, 0, (int) TOPF_HOECHSTENS, klagen);
        long preis = zahl(m, "lockmittel-preis", 0, 0, (int) PREIS_HOECHSTENS, klagen);
        if (stufe.istVanilla() && preis > 0L) {
            klagen.add(pfad + ".lockmittel-preis: Vanilla-Bosse ruft man wie im Spiel, nie mit"
                    + " einem Lockmittel - keins.");
            preis = 0L;
        }
        if (!stufe.hatKampf() && (topf > 0L || preis > 0L)) {
            klagen.add(pfad + ": Topf und Lockmittel gibt es nur fuer Minibosse und"
                    + " Vanilla-Bosse - beide 0.");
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
            // Gefolge [G48]: nur Minibosse rufen es (der Takt besonderer Mobs und
            // Glueckstiere ueberspringt es); sein Wesen muss es geben - sonst klagen.
            // [R49 A] Vanilla-Bosse duerfen es auch (Knochengarde des Withers).
            if (gefolgeTypen.contains(typ) && !stufe.hatKampf()) {
                klagen.add(pfad + ".bausteine." + bname + ": " + typ + " ruft Gefolge, das"
                        + " gibt es nur bei Minibossen - die Zeile faellt weg.");
                return;
            }
            String gefolge = klein(b.get("wesen"));
            if (gefolgeTypen.contains(typ) && gefolge != null && !wesenBekannt.test(gefolge)) {
                klagen.add(pfad + ".bausteine." + bname + ".wesen: unbekanntes Wesen " + gefolge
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
            // [R50 C50] schwaeche.ursachen wie immun/brand-ursachen: eine unbekannte Ursache
            // klagt und faellt weg (ein Tippfehler wirkte sonst stumm - die Schwaeche
            // griffe nie); die Liste im Baustein ist die bereinigte.
            if ("schwaeche".equals(typ) && werte.get("ursachen") != null) {
                werte.put("ursachen", new ArrayList<>(ursachen(werte.get("ursachen"),
                        pfad + ".bausteine." + bname + ".ursachen", ursacheBekannt, klagen)));
            }
            String drachenklage = drachenklage(typ, basis, b); // [R49b F49c]
            if (drachenklage != null) {
                klagen.add(pfad + ".bausteine." + bname + drachenklage);
                return;
            }
            // [R50 B50] bei-phase und ansage wirken nur bei Bausteinen im Takt.
            String phasenklage = phasenklage(typ, b);
            if (phasenklage != null) {
                klagen.add(pfad + ".bausteine." + bname + phasenklage);
                return;
            }
            String ansageklage = ansageklage(typ, b);
            if (ansageklage != null) {
                klagen.add(pfad + ".bausteine." + bname + ansageklage);
            }
            bausteine.add(new Baustein(bname, typ, werte));
        });
        return new Art(name, anzeige, stufe, basis, attribute, ausruestung, immun, topf, preis,
                beute, partikel, lebensdauer, lohnFaktor, bausteine, lockGegenstand, lockName,
                schalter(pfad, m, stufe, basis, klagen));
    }

    /**
     * Die Schalter je Art [R49 A]: leine (0 bis 128, 0 = keine), leine-tiefe (1 bis 64),
     * gruppenzuschlag, mindest-prozent (0 bis 50) gelten fuer jede Art mit Kampf; bleibt,
     * leiste, bloecke, vanilla-beute und erfahrung nur bei Stufe vanilla. bloecke: vanilla
     * nur beim Wither und [R50 B50] beim Enderdrachen (die Welt prueft der Auftritt),
     * vanilla-beute: erbauer nur beim Wither.
     */
    private static Gegnerwerte.Schalter schalter(String pfad, Map<String, Object> m, Stufe stufe,
                                                 String basis, List<String> klagen) {
        Gegnerwerte.Schalter v = Gegnerwerte.Schalter.VORGABE;
        if (!stufe.istVanilla()) {
            for (String k : NUR_VANILLA) {
                if (m.containsKey(k)) {
                    klagen.add(pfad + "." + k + ": nur bei stufe vanilla - wirkt nicht.");
                }
            }
        }
        int leine = m.containsKey("leine") ? zahl(m, "leine", v.leine(), 0, 128, klagen)
                : v.leine();
        int tiefe = m.containsKey("leine-tiefe") ? zahl(m, "leine-tiefe", v.leineTiefe(), 1, 64,
                klagen) : v.leineTiefe();
        int mindest = m.containsKey("mindest-prozent") ? zahl(m, "mindest-prozent",
                v.mindestProzent(), 0, 50, klagen) : v.mindestProzent();
        boolean zuschlag = jaNein(m.get("gruppenzuschlag"), v.gruppenzuschlag());
        if (!stufe.istVanilla()) {
            return new Gegnerwerte.Schalter(v.bleibt(), leine, tiefe, zuschlag, v.leiste(),
                    v.bloecke(), v.vanillaBeute(), v.erfahrung(), mindest);
        }
        Gegnerwerte.Leiste leiste = wahl(m.get("leiste"), Gegnerwerte.Leiste.class,
                Gegnerwerte.Leiste.EIGENE, pfad + ".leiste", klagen);
        Gegnerwerte.Bloecke bloecke = wahl(m.get("bloecke"), Gegnerwerte.Bloecke.class,
                Gegnerwerte.Bloecke.NIE, pfad + ".bloecke", klagen);
        // [R50 B50] Beim Enderdrachen schaltet vanilla den Blockschutz im Kampfgebiet aus.
        if (bloecke == Gegnerwerte.Bloecke.VANILLA && !"wither".equals(basis)
                && !"ender_dragon".equals(basis)) {
            klagen.add(pfad + ".bloecke: vanilla gibt es nur beim Wither und beim Enderdrachen"
                    + " - es gilt nie.");
            bloecke = Gegnerwerte.Bloecke.NIE;
        }
        Gegnerwerte.Vanillabeute vb = wahl(m.get("vanilla-beute"), Gegnerwerte.Vanillabeute.class,
                Gegnerwerte.Vanillabeute.BEZWINGER, pfad + ".vanilla-beute", klagen);
        if (vb == Gegnerwerte.Vanillabeute.ERBAUER && !"wither".equals(basis)) {
            klagen.add(pfad + ".vanilla-beute: erbauer gibt es nur beim Wither - es gilt"
                    + " bezwinger.");
            vb = Gegnerwerte.Vanillabeute.BEZWINGER;
        }
        Gegnerwerte.Erfahrung erfahrung = wahl(m.get("erfahrung"), Gegnerwerte.Erfahrung.class,
                Gegnerwerte.Erfahrung.ANTEIL, pfad + ".erfahrung", klagen);
        return new Gegnerwerte.Schalter(jaNein(m.get("bleibt"), false), leine, tiefe, zuschlag,
                leiste, bloecke, vb, erfahrung, mindest);
    }

    /** Ein Wort aus einer festen Wahl (klein, Bindestrich) [R49 A] - sonst Klage und Vorgabe. */
    private static <E extends Enum<E>> E wahl(Object roh, Class<E> typ, E vorgabe, String pfad,
                                              List<String> klagen) {
        String s = klein(roh);
        if (s == null) {
            return vorgabe;
        }
        try {
            return Enum.valueOf(typ, s.toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException fehler) {
            List<String> namen = new ArrayList<>();
            for (E e : typ.getEnumConstants()) {
                namen.add(e.name().toLowerCase(Locale.ROOT).replace('_', '-'));
            }
            klagen.add(pfad + ": " + s + " ist keins von " + String.join(", ", namen)
                    + " - es gilt " + vorgabe.name().toLowerCase(Locale.ROOT).replace('_', '-')
                    + ".");
            return vorgabe;
        }
    }

    private static Auftritt auftritt(String welt, String artname, Map<String, Object> m,
                                     Map<String, Art> arten, Weltlage lage,
                                     Predicate<String> gegenstandBekannt,
                                     Predicate<String> grundBekannt, List<String> klagen) {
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
        if (art.stufe().istVanilla()) {
            return vanillaAuftritt(pfad, welt, artname, art, ort, m, lage, gegenstandBekannt,
                    grundBekannt, klagen);
        }
        for (String k : List.of("toepfe-je-tag", "termin", "kampf-hoechstens-minuten")) {
            if (m.containsKey(k)) {
                klagen.add(pfad + "." + k + ": nur bei Vanilla-Bossen - es gilt"
                        + " abklingzeit-minuten.");
            }
        }
        for (String k : UEBERNAHME_SCHLUESSEL) {
            if (m.containsKey(k)) {
                klagen.add(pfad + "." + k + ": nur bei Vanilla-Bossen - wirkt nicht.");
            }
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

    /**
     * Der Auftritt eines Vanilla-Bosses [R49 A]: nie wild, Lockmittel oder Truhenwache (das
     * Plugin erzeugt ihn nicht); genau EINE Takt-Form (abklingzeit-minuten, toepfe-je-tag,
     * termin - keine heisst 720 Minuten); dazu die Uebernahme. Der Drache nur in einer Welt
     * mit der Umgebung ende; bloecke: vanilla nur in einer Welt ohne Besitzeinheiten.
     */
    private static Auftritt vanillaAuftritt(String pfad, String welt, String artname, Art art,
                                            Ortsregel ort, Map<String, Object> m,
                                            Weltlage lage, Predicate<String> gegenstandBekannt,
                                            Predicate<String> grundBekannt,
                                            List<String> klagen) {
        for (String k : List.of("wild", "lockmittel", "truhenwache", "mindest-inselstufe")) {
            if (m.containsKey(k)) {
                klagen.add(pfad + "." + k + ": Vanilla-Bosse erzeugt das Plugin nie - wirkt"
                        + " nicht.");
            }
        }
        if ("ender_dragon".equals(art.basis()) && !lage.umgebung().isEmpty()
                && !UMGEBUNG_ENDE.equals(lage.umgebung().get(welt))) {
            klagen.add(pfad + ": der Enderdrache nur in einer Welt mit umgebung: "
                    + UMGEBUNG_ENDE + " - die Zeile faellt weg.");
            return null;
        }
        if (art.schalter().bloecke() == Gegnerwerte.Bloecke.VANILLA && lage.hatBesitz(welt)) {
            klagen.add(pfad + ": bloecke: vanilla (Art " + artname + ") nur in einer Welt ohne"
                    + " Besitzeinheiten - " + welt + " hat welche; die Zeile faellt weg.");
            return null;
        }
        List<String> formen = new ArrayList<>();
        for (String k : List.of("abklingzeit-minuten", "toepfe-je-tag", "termin")) {
            if (m.get(k) != null) {
                formen.add(k);
            }
        }
        if (formen.size() > 1) {
            klagen.add(pfad + ": zwei Takt-Formen zugleich (" + String.join(", ", formen)
                    + ") - genau eine; die Zeile faellt weg.");
            return null;
        }
        Gegnerwerte.Takt takt;
        int abkling = 1440;
        int vorgabeDauer = Auftritt.KAMPF_HOECHSTENS_VORGABE;
        if (m.get("toepfe-je-tag") != null) {
            takt = Gegnerwerte.Takt.toepfeJeTag(zahl(m, "toepfe-je-tag", 1, 0, 100, klagen));
        } else if (m.get("termin") != null) {
            if (!(m.get("termin") instanceof Map<?, ?>)) {
                klagen.add(pfad + ".termin: " + m.get("termin") + " ist kein Abschnitt mit"
                        + " wochentag und uhrzeit - die Zeile faellt weg.");
                return null;
            }
            Gegnerwerte.Termin termin = termin(pfad + ".termin", map(m.get("termin")), klagen);
            if (termin == null) {
                return null;
            }
            takt = Gegnerwerte.Takt.termin(termin);
            vorgabeDauer = 60;
        } else {
            abkling = zahl(m, "abklingzeit-minuten", 720, 1, 100_000, klagen);
            takt = Gegnerwerte.Takt.abklingzeit(abkling);
        }
        int dauer = zahl(m, "kampf-hoechstens-minuten", vorgabeDauer, 1, 1440, klagen);
        return new Auftritt(welt, artname, ort, abkling, null, false, null, 0, takt, dauer,
                uebernahme(pfad, m, lage, "ender_dragon".equals(art.basis()), gegenstandBekannt,
                        grundBekannt, klagen));
    }

    /**
     * Der Termin [R49 A]: wochentag (montag bis sonntag), uhrzeit "HH:MM" (in
     * Anfuehrungszeichen - sonst liest YAML 20:00 als Zahl), vorlauf-minuten (0 bis 120).
     */
    private static Gegnerwerte.Termin termin(String pfad, Map<String, Object> m,
                                             List<String> klagen) {
        String name = klein(m.get("wochentag"));
        java.time.DayOfWeek tag = name == null ? null : WOCHENTAGE.get(name);
        if (tag == null) {
            klagen.add(pfad + ".wochentag: " + m.get("wochentag") + " ist kein Wochentag"
                    + " (montag bis sonntag) - die Zeile faellt weg.");
            return null;
        }
        Object roh = m.get("uhrzeit");
        java.time.LocalTime uhrzeit = null;
        if (roh instanceof String text && text.trim().matches("[0-9]{1,2}:[0-9]{2}")) {
            try {
                String[] teile = text.trim().split(":");
                uhrzeit = java.time.LocalTime.of(Integer.parseInt(teile[0]),
                        Integer.parseInt(teile[1]));
            } catch (java.time.DateTimeException fehler) {
                uhrzeit = null;
            }
        }
        if (uhrzeit == null) {
            klagen.add(pfad + ".uhrzeit: " + roh + " ist keine Uhrzeit wie 20:00 (in"
                    + " Anfuehrungszeichen) - die Zeile faellt weg.");
            return null;
        }
        return new Gegnerwerte.Termin(tag, uhrzeit, zahl(m, "vorlauf-minuten", 10, 0, 120,
                klagen));
    }

    /** Die Uebernahme eines Vanilla-Bosses [R49 A] - jeder Schluessel darf fehlen. */
    private static Gegnerwerte.Uebernahme uebernahme(String pfad, Map<String, Object> m,
                                                     Weltlage lage, boolean drache,
                                                     Predicate<String> gegenstandBekannt,
                                                     Predicate<String> grundBekannt,
                                                     List<String> klagen) {
        Set<String> gruende = new LinkedHashSet<>();
        for (Object o : liste(m.get("gruende"))) {
            String g = String.valueOf(o).trim().toLowerCase(Locale.ROOT);
            if (grundBekannt.test(g)) {
                gruende.add(g);
            } else {
                klagen.add(pfad + ".gruende: unbekannter Spawngrund " + g + " - faellt weg.");
            }
        }
        Map<String, Integer> erstattung = new LinkedHashMap<>();
        map(m.get("erstattung")).forEach((g, n) -> {
            String gegenstand = g.trim().toLowerCase(Locale.ROOT);
            if (gegenstandBekannt.test(gegenstand) && n instanceof Number z
                    && z.intValue() >= 1 && z.intValue() <= 64) {
                erstattung.put(gegenstand, z.intValue());
            } else {
                klagen.add(pfad + ".erstattung." + g + ": braucht einen Gegenstand und 1 bis 64"
                        + " - faellt weg.");
            }
        });
        Set<String> wecken = new LinkedHashSet<>();
        for (Object o : liste(m.get("wecken"))) {
            String w = String.valueOf(o).trim().toLowerCase(Locale.ROOT);
            if (Gegnerwerte.Uebernahme.WECKEN_NAMEN.contains(w)) {
                wecken.add(w);
            } else {
                klagen.add(pfad + ".wecken: " + w + " ist keins von abend, ritual - faellt"
                        + " weg.");
            }
        }
        String struktur = klein(m.get("struktur"));
        if (struktur != null && !struktur.matches("[a-z0-9_:/.-]+")) {
            klagen.add(pfad + ".struktur: " + struktur + " ist kein Strukturschluessel -"
                    + " ueberall.");
            struktur = null;
        }
        // [R51 E51] ausstellen braucht ein gueltiges Podest - sonst gilt vanilla (mit Klage);
        // ein Podest ohne ausstellen wirkt nicht. Beides nur beim Enderdrachen (nur er
        // bildet ein Ei) - an einem anderen Vanilla-Boss mit Klage verworfen.
        Gegnerwerte.Erstsiegei ei = wahl(m.get("erstsieg-ei"), Gegnerwerte.Erstsiegei.class,
                Gegnerwerte.Erstsiegei.BEZWINGER, pfad + ".erstsieg-ei", klagen);
        Gegnerwerte.Eipodest podest = null;
        if (!drache && (m.get("ei-podest") != null || ei == Gegnerwerte.Erstsiegei.AUSSTELLEN)) {
            klagen.add(pfad + ": erstsieg-ei: ausstellen und ei-podest gibt es nur beim"
                    + " Enderdrachen (basis ender_dragon) - wirkt nicht.");
            if (ei == Gegnerwerte.Erstsiegei.AUSSTELLEN) {
                ei = Gegnerwerte.Erstsiegei.BEZWINGER;
            }
        } else {
            podest = eiPodest(pfad + ".ei-podest", m.get("ei-podest"), lage, klagen);
        }
        if (ei == Gegnerwerte.Erstsiegei.AUSSTELLEN && podest == null) {
            klagen.add(pfad + ".erstsieg-ei: ausstellen ohne gueltiges ei-podest - es gilt"
                    + " vanilla (das Ei bleibt am Portal).");
            ei = Gegnerwerte.Erstsiegei.VANILLA;
        } else if (ei != Gegnerwerte.Erstsiegei.AUSSTELLEN && podest != null) {
            klagen.add(pfad + ".ei-podest: wirkt nur bei erstsieg-ei: ausstellen - wirkt"
                    + " nicht.");
            podest = null;
        }
        return new Gegnerwerte.Uebernahme(gruende,
                zahl(m, "ankunft-abstand", 0, 0, 100_000, klagen),
                zahl(m, "je-erbauer", 0, 0, 10, klagen),
                zahl(m, "hoechstens-je-welt", 0, 0, 20, klagen),
                erstattung,
                zahl(m, "kampf-radius", 0, 0, 1024, klagen),
                wecken,
                zahl(m, "ritual-radius", 4, 0, 64, klagen),
                ei,
                zahl(m, "netz-hoechstens", 0, 0, 20, klagen),
                struktur,
                wahl(m.get("explosionen"), Gegnerwerte.Explosionen.class,
                        Gegnerwerte.Explosionen.VANILLA, pfad + ".explosionen", klagen),
                zahl(m, "kristall-beitrag", KRISTALL_BEITRAG, 0, 1000, klagen),
                podest);
    }

    /**
     * [R51 E51] Das Ei-Podest {@code {welt, x, y, z}}: alle vier Pflicht, x/y/z ganze Zahlen
     * (auch negativ; y von -63 bis 319 - auf -64 fehlte der Traeger), welt ein Name unter
     * welten: der config.yml. Fehlt
     * der Schluessel: null ohne Klage; unvollstaendig oder ungueltig: null mit Klage.
     */
    private static Gegnerwerte.Eipodest eiPodest(String pfad, Object roh, Weltlage lage,
                                                 List<String> klagen) {
        if (roh == null) {
            return null;
        }
        if (!(roh instanceof Map<?, ?>)) {
            klagen.add(pfad + ": " + roh + " ist kein Abschnitt {welt, x, y, z} - kein"
                    + " Podest.");
            return null;
        }
        Map<String, Object> p = map(roh);
        String welt = p.get("welt") instanceof String s && !s.isBlank() ? s.trim() : null;
        List<String> falsch = new ArrayList<>();
        if (welt == null) {
            falsch.add("welt");
        }
        int[] xyz = new int[3];
        String[] achsen = {"x", "y", "z"};
        for (int i = 0; i < 3; i++) {
            Object o = p.get(achsen[i]);
            boolean ganz = o instanceof Number n && n.doubleValue() == Math.rint(n.doubleValue());
            long wert = ganz ? ((Number) o).longValue() : 0L;
            long von = i == 1 ? -63L : -30_000_000L;
            long bis = i == 1 ? 319L : 30_000_000L;
            if (ganz && wert >= von && wert <= bis) {
                xyz[i] = (int) wert;
            } else {
                falsch.add(achsen[i]);
            }
        }
        if (!falsch.isEmpty()) {
            klagen.add(pfad + ": braucht welt, x, y (-63 bis 319) und z als ganze Zahlen -"
                    + " fehlt oder ungueltig: " + String.join(", ", falsch) + "; kein Podest.");
            return null;
        }
        if (!lage.arten().isEmpty() && !lage.arten().containsKey(welt)) {
            klagen.add(pfad + ".welt: " + welt + " ist keine Welt unter welten: der"
                    + " config.yml - kein Podest.");
            return null;
        }
        return new Gegnerwerte.Eipodest(welt, xyz[0], xyz[1], xyz[2]);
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

    // ------------------------------------------- [R49b F49c] Drachen-Bausteine

    /** Die Drachenphasen fuer {@code bei-phase} - Bukkit {@code EnderDragon.Phase}, klein. */
    public static final Set<String> DRACHENPHASEN = Set.of("circling", "strafing",
            "fly_to_portal", "land_on_portal", "leave_portal", "breath_attack",
            "search_for_breath_attack_target", "roar_before_attack", "charge_player", "dying",
            "hover");

    /**
     * Die Bausteine, die NICHT im Takt wirken [R50 B50], sondern nur ueber Ereignisse (Schlag,
     * Schaden, Tod, Explosion, Anstarren, Boot) - gleich den Eintraegen der Bausteintafel mit
     * {@code imTakt() == false} (Probe B50-6). Dort fragt niemand {@code bei-phase}, und eine
     * {@code ansage} erscheint nie.
     */
    public static final Set<String> NICHT_IM_TAKT = Set.of("treffer", "beimtod", "schwaeche",
            "rueckschlag", "gelassen", "knall", "boot");

    /**
     * {@code bei-phase} an einem Baustein, der nicht im Takt wirkt [R50 B50]: er wirkte in
     * JEDER Phase - die Zeile faellt weg (wie jeder andere Fehler in {@code bei-phase}).
     */
    static String phasenklage(String typ, Map<String, Object> b) {
        return b.get("bei-phase") != null && NICHT_IM_TAKT.contains(typ)
                ? ".bei-phase: " + typ + " wirkt nicht im Takt, sondern bei jedem Ereignis -"
                + " Drachenphasen gelten dort nicht; die Zeile faellt weg." : null;
    }

    /**
     * {@code ansage} an einem Baustein, der nicht im Takt wirkt [R50 B50]: sie erschiene nie.
     * Nur die Klage - der Baustein selbst bleibt.
     */
    static String ansageklage(String typ, Map<String, Object> b) {
        return b.get("ansage") != null && NICHT_IM_TAKT.contains(typ)
                ? ".ansage: " + typ + " wirkt nicht im Takt - die Ansage erscheint nie (der"
                + " Baustein bleibt)." : null;
    }

    /** Die Geschosse des Bausteins {@code wurf} - jedes hat einen Zweig in der Bausteintafel. */
    public static final Set<String> GESCHOSSE = Set.of("snowball", "small_fireball",
            "fireball", "wind_charge", "arrow", "shulker_bullet", "llama_spit",
            "dragon_fireball");

    /**
     * Die Klage zu einem Baustein [R49b F49c] - oder null: ein unbekanntes {@code geschoss}
     * (wurf), {@code mitte} des Rufs ausser selbst/portal, {@code mitte: portal} und
     * {@code bei-phase} ausser beim Enderdrachen (basis ender_dragon), eine unbekannte oder
     * leere Phasenliste. Die Zeile faellt dann weg (sonst wirkte ein Tippfehler stumm).
     */
    static String drachenklage(String typ, String basis, Map<String, Object> b) {
        boolean drache = "ender_dragon".equals(basis);
        if ("wurf".equals(typ)) {
            String g = klein(b.get("geschoss"));
            if (g != null && !GESCHOSSE.contains(g)) {
                return ".geschoss: unbekanntes Geschoss " + g + " - die Zeile faellt weg."
                        + " Erlaubt: " + String.join(", ", new java.util.TreeSet<>(GESCHOSSE));
            }
        }
        if ("ruf".equals(typ)) {
            String mitte = klein(b.get("mitte"));
            if (mitte != null && !"selbst".equals(mitte) && !"portal".equals(mitte)) {
                return ".mitte: " + mitte + " - der Ruf kennt nur selbst oder portal; die"
                        + " Zeile faellt weg.";
            }
            if ("portal".equals(mitte) && !drache) {
                return ".mitte: portal gibt es nur beim Enderdrachen (basis ender_dragon) -"
                        + " die Zeile faellt weg.";
            }
        }
        Object phasen = b.get("bei-phase");
        if (phasen != null) {
            if (!drache) {
                return ".bei-phase: Drachenphasen gibt es nur beim Enderdrachen (basis"
                        + " ender_dragon) - die Zeile faellt weg.";
            }
            if (!(phasen instanceof List<?> liste) || liste.isEmpty()) {
                return ".bei-phase: eine Liste von Drachenphasen, z. B. [land_on_portal,"
                        + " hover] - die Zeile faellt weg.";
            }
            for (Object o : liste) {
                String p = klein(o);
                if (p == null || !DRACHENPHASEN.contains(p)) {
                    return ".bei-phase: unbekannte Drachenphase " + p + " - die Zeile faellt"
                            + " weg. Erlaubt: " + String.join(", ",
                            new java.util.TreeSet<>(DRACHENPHASEN));
                }
            }
        }
        return null;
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
