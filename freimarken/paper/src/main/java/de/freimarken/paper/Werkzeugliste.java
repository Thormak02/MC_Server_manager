package de.freimarken.paper;

import de.freimarken.kern.Werkzeugart;
import de.freimarken.kern.Werkzeugwerte;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code spezialwerkzeuge:} [08.12.2026, E3, J5a] - NUR BEIM START, wie der Schmied.
 * Fehlt der Abschnitt, gilt die Vorgabe. Eine Art, die das Programm nicht kennt, ist eine
 * Klage und faellt weg; eine kaputte Art ebenso. Preise, Reparatur je Punkt und der
 * Ersatz-Prozentsatz sind Geldwerte mit Sprungschutz ({@code werkzeug-<art>},
 * {@code werkzeug-<art>-reparatur}, {@code werkzeug-ersatz-prozent}).
 */
final class Werkzeugliste {

    /** Was gelesen wurde. */
    record Ergebnis(Werkzeugwerte werte, List<String> klagen, List<String> bericht) {
    }

    private Werkzeugliste() {
    }

    /** Der Sprungname des Kaufpreises einer Art. */
    static String sprungPreis(Werkzeugart art) {
        return "werkzeug-" + art.schluessel();
    }

    /** Der Sprungname der Reparatur je Punkt einer Art. */
    static String sprungReparatur(Werkzeugart art) {
        return "werkzeug-" + art.schluessel() + "-reparatur";
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Werkzeugwerte v = Werkzeugwerte.VORGABE;
        Werkzeugwerte werte = v;
        if (wurzel == null || !wurzel.contains(Werkzeugwerte.PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(Werkzeugwerte.PFAD, "die Vorgabe"));
        } else {
            boolean an = Jagdliste.janein(wurzel, Werkzeugwerte.PFAD_AN, v.an(), klagen,
                    bericht);
            // Der Ersatz ist ein Preis [Gutachten J5a]: Sprungschutz wie die Geldwerte, und
            // nie 0 - sonst waere der Ersatz ein Gratis-Neustueck.
            long gelesen = Wirtschaftsliste.betrag(wurzel, Werkzeugwerte.PFAD_ERSATZ,
                    "werkzeug-ersatz-prozent", v.ersatzProzent(), 100L, "Prozent", klagen,
                    bericht);
            if (gelesen < 1L) {
                klagen.add(Werkzeugwerte.PFAD_ERSATZ + " ist " + gelesen + " - der Ersatz waere"
                        + " ein Gratis-Neustueck (wer sein Stueck weitergibt, holt sofort ein"
                        + " neues). Erlaubt sind 1 bis 100. Es gilt " + v.ersatzProzent() + ".");
                gelesen = v.ersatzProzent();
            }
            int ersatz = (int) gelesen;
            Map<Werkzeugart, Werkzeugwerte.Art> arten = new EnumMap<>(Werkzeugart.class);
            ConfigurationSection block = wurzel.getConfigurationSection(
                    Werkzeugwerte.PFAD_ARTEN);
            if (block == null) {
                bericht.add(Wirtschaftsliste.fehltText(Werkzeugwerte.PFAD_ARTEN, "die Vorgabe"));
                arten.putAll(v.arten());
            } else {
                for (String name : block.getKeys(false)) {
                    Werkzeugart art = Werkzeugart.von(name).orElse(null);
                    if (art == null) {
                        klagen.add(Werkzeugwerte.PFAD_ARTEN + "." + name + " ist kein"
                                + " Spezialwerkzeug - es gibt " + namen() + ". Uebersprungen.");
                        continue;
                    }
                    Werkzeugwerte.Art a = art(wurzel, art, v.art(art), klagen, bericht);
                    if (a != null) {
                        arten.put(art, a);
                    }
                }
            }
            werte = new Werkzeugwerte(an, ersatz, arten, rute(wurzel, klagen, bericht),
                    licht(wurzel, klagen, bericht), rahmen(wurzel, klagen, bericht),
                    beutel(wurzel, klagen, bericht));
        }
        bericht.add(rechenprobe(werte));
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    private static String namen() {
        List<String> n = new ArrayList<>();
        for (Werkzeugart a : Werkzeugart.values()) {
            n.add(a.schluessel());
        }
        return String.join(", ", n);
    }

    private static Werkzeugwerte.Art art(ConfigurationSection wurzel, Werkzeugart art,
                                         Werkzeugwerte.Art v, List<String> klagen,
                                         List<String> bericht) {
        String pfad = Werkzeugwerte.pfad(art);
        String aussehen = wurzel.getString(pfad + ".aussehen", v.aussehen());
        long preis = Wirtschaftsliste.betrag(wurzel, pfad + ".preis", sprungPreis(art),
                v.preis(), Werkzeugwerte.HOECHSTER_PREIS, "Mark", klagen, bericht);
        int haltbarkeit = Jagdliste.ganz(wurzel, pfad + ".haltbarkeit", v.haltbarkeit(), 1,
                Werkzeugwerte.HOECHSTE_HALTBARKEIT, klagen, bericht);
        int jeNutzung = Jagdliste.ganz(wurzel, pfad + ".abnutzung-je-nutzung",
                v.abnutzungJeNutzung(), 0, haltbarkeit, klagen, bericht);
        long jePunkt = Wirtschaftsliste.betrag(wurzel, pfad + ".reparatur-je-punkt",
                sprungReparatur(art), v.reparaturJePunkt(), Werkzeugwerte.HOECHSTER_JE_PUNKT,
                "Mark", klagen, bericht);
        if (aussehen == null || aussehen.isBlank()
                || !aussehen.matches("[a-z0-9_]+")) {
            klagen.add(pfad + ".aussehen ist \"" + aussehen + "\" - erwartet wird ein"
                    + " Gegenstandsname wie stick. Es gilt " + v.aussehen() + ".");
            aussehen = v.aussehen();
        }
        return new Werkzeugwerte.Art(aussehen, preis, haltbarkeit, jeNutzung, jePunkt);
    }

    /** Die Suche der Wuenschelrute [J6] - fehlt der Block, gilt die Vorgabe. */
    private static Werkzeugwerte.Rute rute(ConfigurationSection wurzel, List<String> klagen,
                                           List<String> bericht) {
        Werkzeugwerte.Rute v = Werkzeugwerte.Rute.VORGABE;
        String p = Werkzeugwerte.PFAD_RUTE;
        if (!wurzel.contains(p, true)) {
            bericht.add(Wirtschaftsliste.fehltText(p, "die Vorgabe"));
            return v;
        }
        int radius = Jagdliste.ganz(wurzel, p + ".radius", v.radius(), 1,
                Werkzeugwerte.Rute.HOECHSTER_RADIUS, klagen, bericht);
        int hoechstens = Jagdliste.ganz(wurzel, p + ".hoechstens-bloecke", v.hoechstens(), 1,
                Werkzeugwerte.Rute.HOECHSTE_BLOECKE, klagen, bericht);
        // Untergrenze 1 [08.12.2026, F3]: Jeder Ausschlag kostet einen Datenbankzugriff, und
        // die Pause ist das einzige, was die Zahl der Zugriffe je Spieler begrenzt.
        int pause = Jagdliste.ganz(wurzel, p + ".pause", (int) (v.pauseMs() / 1_000L), 1, 60,
                klagen, bericht);
        List<String> erze = new ArrayList<>();
        if (!wurzel.isList(p + ".erze")) {
            erze.addAll(v.erze());
        } else {
            for (String e : wurzel.getStringList(p + ".erze")) {
                String n = e == null ? "" : e.trim().toLowerCase(java.util.Locale.ROOT);
                if (Werkzeugwerte.Rute.erlaubtesErz(n)) {
                    erze.add(n);
                } else {
                    klagen.add(p + ".erze: \"" + e + "\" ist kein Erz - die Rute zeigt nur"
                            + " *_ore und ancient_debris, sonst fuehrte sie zu Truhen oder"
                            + " Fundorten. Uebersprungen.");
                }
            }
        }
        return new Werkzeugwerte.Rute(radius, hoechstens, pause * 1_000L, erze);
    }

    /**
     * Die Laterne [08.12.2026, F5] - fehlt der Block, gilt die Vorgabe; ein falscher Wert ist
     * eine Klage und es gilt seine Vorgabe.
     */
    private static Werkzeugwerte.Licht licht(ConfigurationSection wurzel, List<String> klagen,
                                             List<String> bericht) {
        Werkzeugwerte.Licht v = Werkzeugwerte.Licht.VORGABE;
        String p = Werkzeugwerte.PFAD_LATERNE;
        if (!wurzel.contains(p, true)) {
            bericht.add(Wirtschaftsliste.fehltText(p, "die Vorgabe"));
            return v;
        }
        return new Werkzeugwerte.Licht(
                Jagdliste.ganz(wurzel, p + ".takt-ticks", v.taktTicks(), 1, 20, klagen, bericht),
                Jagdliste.ganz(wurzel, p + ".wegweisung-abnutzung", v.wegweisungAbnutzung(), 1,
                        1_000, klagen, bericht),
                Jagdliste.ganz(wurzel, p + ".weg-sekunden", v.wegSekunden(), 1, 120, klagen,
                        bericht),
                Jagdliste.ganz(wurzel, p + ".lichtstufe", v.lichtstufe(), 1, 15, klagen,
                        bericht));
    }

    /** Der Messrahmen des Vermesserstabs [08.12.2026, F5]. */
    private static Werkzeugwerte.Rahmen rahmen(ConfigurationSection wurzel,
                                               List<String> klagen, List<String> bericht) {
        Werkzeugwerte.Rahmen v = Werkzeugwerte.Rahmen.VORGABE;
        String p = Werkzeugwerte.PFAD_VERMESSERSTAB;
        if (!wurzel.contains(p, true)) {
            bericht.add(Wirtschaftsliste.fehltText(p, "die Vorgabe"));
            return v;
        }
        return new Werkzeugwerte.Rahmen(
                Jagdliste.ganz(wurzel, p + ".rahmen-sekunden", v.sekunden(), 1, 120, klagen,
                        bericht),
                Jagdliste.ganz(wurzel, p + ".rahmen-punkte-je-seite", v.punkteJeSeite(), 4,
                        256, klagen, bericht),
                Jagdliste.ganz(wurzel, p + ".pause", v.pauseSekunden(), 1, 60, klagen,
                        bericht));
    }

    /** Der Sammelbeutel [08.12.2026, F5]. */
    private static Werkzeugwerte.Beutel beutel(ConfigurationSection wurzel,
                                               List<String> klagen, List<String> bericht) {
        Werkzeugwerte.Beutel v = Werkzeugwerte.Beutel.VORGABE;
        String p = Werkzeugwerte.PFAD_SAMMELBEUTEL;
        if (!wurzel.contains(p, true)) {
            bericht.add(Wirtschaftsliste.fehltText(p, "die Vorgabe"));
            return v;
        }
        return new Werkzeugwerte.Beutel(Jagdliste.ganz(wurzel, p + ".gegenstaende-je-nutzung",
                v.jeNutzung(), 1, 2_304, klagen, bericht));
    }

    private static String rechenprobe(Werkzeugwerte w) {
        if (!w.an()) {
            return "Spezialwerkzeuge: aus (" + Werkzeugwerte.PFAD_AN + "). NUR BEIM START"
                    + " gelesen.";
        }
        List<String> teile = new ArrayList<>();
        w.arten().forEach((art, a) -> teile.add(art.schluessel() + " " + a.preis()
                + " (Ersatz " + w.ersatzpreis(art) + ", voll reparieren "
                + w.reparaturpreis(art, a.haltbarkeit()) + ")"));
        return "Spezialwerkzeuge: " + (teile.isEmpty() ? "keine Art" : String.join(", ", teile))
                + "; Ersatz " + w.ersatzProzent() + " % des Kaufpreises. Wuenschelrute: Radius "
                + w.rute().radius() + " (wirksam " + de.freimarken.kern.Rutensuche.radius(
                w.rute().radius(), w.rute().hoechstens()) + "), " + w.rute().erze().size()
                + " Erze. Laterne (" + Werkzeugwerte.PFAD_LATERNE + "): Takt "
                + w.licht().taktTicks() + " Ticks, Wegweisung " + w.licht().wegweisungAbnutzung()
                + " Nutzungen fuer " + w.licht().wegSekunden() + " s, Lichtstufe "
                + w.licht().lichtstufe() + ". Vermesserstab (" + Werkzeugwerte.PFAD_VERMESSERSTAB
                + "): Rahmen " + w.rahmen().sekunden() + " s, " + w.rahmen().punkteJeSeite()
                + " Punkte je Seite, Pause " + w.rahmen().pauseSekunden() + " s. Sammelbeutel ("
                + Werkzeugwerte.PFAD_SAMMELBEUTEL + "): 1 Nutzung je " + w.beutel().jeNutzung()
                + " Gegenstaende. NUR BEIM START gelesen.";
    }
}
