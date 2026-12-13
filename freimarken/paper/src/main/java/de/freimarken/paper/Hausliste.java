package de.freimarken.paper;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Hauswerte;
import de.freimarken.kern.Quader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code hausmiete:} aus der {@code config.yml} [08.12.2026, D1].
 *
 * <p>Die Spielwerte ({@code an}, Ausfaelle, Kaution, Deckel, Stufen) liest der Start UND
 * das Neuladen - eine neue Miete gilt nur fuer neue Vertraege (Bestandsschutz am Vertrag).
 * {@code welt} und {@code haeuser} sind ORTE und werden NUR BEIM START gelesen (Muster
 * Ladenverzeichnis); sie traegt der Installer aus config-altfurt.yml ein. Unbekannte
 * Schluessel eines Hauses werden uebergangen, nicht beklagt.
 *
 * <p>Die drei ausgelieferten Stufen haben Sprungschutz ({@code hausmiete-<stufe>}), eine
 * neue Stufe nicht (sie hat keinen ausgelieferten Wert).
 */
final class Hausliste {

    static final String PFAD = "hausmiete";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_AUSFAELLE = PFAD + ".ausfaelle-bis-raeumung";
    static final String PFAD_KAUTION = PFAD + ".kaution-wochen";
    static final String PFAD_HOECHSTENS = PFAD + ".hoechstens-je-spieler";
    static final String PFAD_GAESTE = PFAD + ".hoechstens-gaeste";
    static final String PFAD_STUFEN = PFAD + ".stufen";
    /** Wie viele Zeichen das Namensschild hoechstens hat [B7] - liest auch das Neuladen. */
    static final String PFAD_NAMENSSCHILD = PFAD + ".namensschild-laenge";
    /** Der Innenausbau [B9] - liest auch das Neuladen; false = Bauen im Haus aus. */
    static final String PFAD_INNENAUSBAU = PFAD + ".innenausbau";
    /** Orte je Rueckbau-Schlag [B10] - liest auch das Neuladen, der Takt fragt je Schlag. */
    static final String PFAD_RUECKBAU_JE_TICK = PFAD + ".rueckbau-je-tick";
    static final String PFAD_WELT = PFAD + ".welt";
    static final String PFAD_HAEUSER = PFAD + ".haeuser";
    /** Ein Hausschluessel ist ein Wort im Befehl. */
    static final String NAMENSMUSTER = "[a-z0-9-]{1,32}";
    /** Die Einheit in Klagen an den Betreiber - der Spieler liest sie nie. */
    private static final String EINHEIT = "Mark";

    record Ergebnis(Hauswerte werte, List<String> klagen, List<String> bericht) {
    }

    record Orte(List<Haus> haeuser, List<String> klagen) {
    }

    private Hausliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Hauswerte v = Hauswerte.VORGABE;
        Hauswerte werte = v;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe"));
        } else {
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            int ausfaelle = Jagdliste.ganz(wurzel, PFAD_AUSFAELLE, v.ausfaelleBisRaeumung(), 0,
                    Hauswerte.HOECHSTE_ZAHL, klagen, bericht);
            int kaution = Jagdliste.ganz(wurzel, PFAD_KAUTION, v.kautionWochen(), 0,
                    Hauswerte.HOECHSTE_ZAHL, klagen, bericht);
            int hoechstens = Jagdliste.ganz(wurzel, PFAD_HOECHSTENS, v.hoechstensJeSpieler(),
                    0, Hauswerte.HOECHSTE_ZAHL, klagen, bericht);
            int gaeste = Jagdliste.ganz(wurzel, PFAD_GAESTE, v.hoechstensGaeste(), 0,
                    Hauswerte.HOECHSTE_ZAHL, klagen, bericht);
            int schild = Jagdliste.ganz(wurzel, PFAD_NAMENSSCHILD, v.namensschildLaenge(), 1,
                    Hauswerte.HOECHSTES_NAMENSSCHILD, klagen, bericht);
            boolean innenausbau = Jagdliste.janein(wurzel, PFAD_INNENAUSBAU, v.innenausbau(),
                    klagen, bericht);
            int jeTick = Jagdliste.ganz(wurzel, PFAD_RUECKBAU_JE_TICK, v.rueckbauJeTick(), 1,
                    Hauswerte.HOECHSTER_RUECKBAU_JE_TICK, klagen, bericht);
            werte = new Hauswerte(an, ausfaelle, kaution, hoechstens, gaeste,
                    stufen(wurzel, klagen, bericht), schild, innenausbau, jeTick);
        }
        bericht.add(rechenprobe(werte));
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    private static Map<String, Long> stufen(ConfigurationSection wurzel, List<String> klagen,
                                            List<String> bericht) {
        Map<String, Long> vorgabe = Hauswerte.VORGABE.stufen();
        ConfigurationSection block = wurzel.getConfigurationSection(PFAD_STUFEN);
        if (block == null) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_STUFEN, "die Vorgabe"));
            return vorgabe;
        }
        Map<String, Long> gelesen = new LinkedHashMap<>();
        for (String name : block.getKeys(false)) {
            String pfad = PFAD_STUFEN + "." + name + ".miete-je-woche";
            Long alt = vorgabe.get(name);
            // Die drei ausgelieferten Stufen mit Sprungschutz - je ein fester Schluessel
            // (GrenzeTest 31am liest ihn aus dem Aufruf); eine neue Stufe hat keinen.
            if ("patrizier".equals(name)) {
                gelesen.put(name, Wirtschaftsliste.betrag(wurzel, pfad, "hausmiete-patrizier",
                        alt, Hauswerte.HOECHSTE_MIETE, EINHEIT, klagen, bericht));
            } else if ("stadthaus".equals(name)) {
                gelesen.put(name, Wirtschaftsliste.betrag(wurzel, pfad, "hausmiete-stadthaus",
                        alt, Hauswerte.HOECHSTE_MIETE, EINHEIT, klagen, bericht));
            } else if ("hof".equals(name)) {
                gelesen.put(name, Wirtschaftsliste.betrag(wurzel, pfad, "hausmiete-hof",
                        alt, Hauswerte.HOECHSTE_MIETE, EINHEIT, klagen, bericht));
            } else if (!(block.get(name + ".miete-je-woche") instanceof Number zahl)
                    || zahl instanceof Double || zahl instanceof Float
                    || zahl.longValue() < 0L || zahl.longValue() > Hauswerte.HOECHSTE_MIETE) {
                klagen.add(pfad + " fehlt oder liegt nicht zwischen 0 und "
                        + Hauswerte.HOECHSTE_MIETE + " " + EINHEIT + ". Stufe " + name
                        + " uebersprungen.");
            } else {
                gelesen.put(name, zahl.longValue());
            }
        }
        if (gelesen.isEmpty()) {
            klagen.add(PFAD_STUFEN + " hat keine gueltige Stufe - es gilt die Vorgabe.");
            return vorgabe;
        }
        return gelesen;
    }

    /**
     * Die Klagen fuer die Neulade-Antwort [B10]: nach den geaenderten Werten jede Klage
     * des Lesers - sonst sieht der Betreiber nur "nichts geaendert", waehrend sein Wert
     * verworfen wurde.
     */
    static List<String> klagezeilen(Ergebnis neu) {
        List<String> z = new ArrayList<>();
        for (String klage : neu.klagen()) {
            z.add("Klage: " + klage);
        }
        return z;
    }

    /**
     * Die "fehlt"-Zeilen des Berichts fuer die Neulade-Antwort [B12, B10 halb erledigt]:
     * jeder Wert, der nicht in der Datei steht - ohne die Rechenprobe (die nennt der Start).
     */
    static List<String> fehltzeilen(Ergebnis neu) {
        List<String> z = new ArrayList<>(neu.bericht());
        z.remove(rechenprobe(neu.werte()));
        return z;
    }

    /**
     * Die Zeilen fuer /freimarken neuladen [B7]: was sich an den Werten der Hausmiete
     * geaendert hat - jeder Wert, den das Neuladen uebernimmt [B10: alle, F9-Auftrag].
     */
    static List<String> neuladezeilen(Hauswerte alt, Hauswerte neu) {
        List<String> z = new ArrayList<>();
        if (alt.an() != neu.an()) {
            z.add(PFAD_AN + ": " + alt.an() + " -> " + neu.an());
        }
        if (alt.ausfaelleBisRaeumung() != neu.ausfaelleBisRaeumung()) {
            z.add(PFAD_AUSFAELLE + ": " + alt.ausfaelleBisRaeumung() + " -> "
                    + neu.ausfaelleBisRaeumung());
        }
        if (alt.kautionWochen() != neu.kautionWochen()) {
            z.add(PFAD_KAUTION + ": " + alt.kautionWochen() + " -> " + neu.kautionWochen());
        }
        if (alt.hoechstensJeSpieler() != neu.hoechstensJeSpieler()) {
            z.add(PFAD_HOECHSTENS + ": " + alt.hoechstensJeSpieler() + " -> "
                    + neu.hoechstensJeSpieler());
        }
        if (alt.hoechstensGaeste() != neu.hoechstensGaeste()) {
            z.add(PFAD_GAESTE + ": " + alt.hoechstensGaeste() + " -> "
                    + neu.hoechstensGaeste());
        }
        if (!alt.stufen().equals(neu.stufen())) {
            z.add(PFAD_STUFEN + ": " + alt.stufen().size() + " -> " + neu.stufen().size()
                    + " Zeilen (geaendert)");
        }
        if (alt.rueckbauJeTick() != neu.rueckbauJeTick()) {
            z.add(PFAD_RUECKBAU_JE_TICK + ": " + alt.rueckbauJeTick() + " -> "
                    + neu.rueckbauJeTick());
        }
        if (alt.namensschildLaenge() != neu.namensschildLaenge()) {
            z.add(PFAD_NAMENSSCHILD + ": " + alt.namensschildLaenge() + " -> "
                    + neu.namensschildLaenge());
        }
        if (alt.innenausbau() != neu.innenausbau()) {
            z.add(PFAD_INNENAUSBAU + ": " + alt.innenausbau() + " -> " + neu.innenausbau());
        }
        return z;
    }

    /** Die Haeuser - NUR BEIM START. Ohne Abschnitt oder leer: keine Haeuser, keine Klage. */
    static Orte orte(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<Haus> haeuser = new ArrayList<>();
        String welt = wurzel == null ? "" : wurzel.getString(PFAD_WELT, "");
        ConfigurationSection block = wurzel == null ? null
                : wurzel.getConfigurationSection(PFAD_HAEUSER);
        if (block == null) {
            return new Orte(List.of(), List.of());
        }
        for (String schluessel : block.getKeys(false)) {
            String pfad = PFAD_HAEUSER + "." + schluessel;
            ConfigurationSection h = block.getConfigurationSection(schluessel);
            if (h == null || !schluessel.matches(NAMENSMUSTER)) {
                klagen.add(pfad + ": kein Abschnitt oder der Schluessel ist kein Wort aus a-z,"
                        + " 0-9 und Bindestrich - verworfen.");
                continue;
            }
            List<Quader> bauraum = new ArrayList<>();
            for (Object q : h.getList("bauraum", List.of())) {
                int[] z = zahlen(q, 6);
                if (z == null) {
                    klagen.add(pfad + ".bauraum: ein Eintrag ist kein Quader aus sechs ganzen"
                            + " Zahlen - verworfen.");
                    bauraum = null;
                    break;
                }
                bauraum.add(new Quader(z[0], z[1], z[2], z[3], z[4], z[5]));
            }
            if (bauraum == null) {
                continue;
            }
            String stufe = h.getString("stufe", "");
            if (bauraum.isEmpty() || stufe.isBlank()) {
                klagen.add(pfad + ": ohne Stufe oder Bauraum ist es kein Haus - verworfen.");
                continue;
            }
            List<Haus.Punkt> tueren = new ArrayList<>();
            for (Object t : h.getList("tueren", List.of())) {
                int[] z = zahlen(t, 3);
                if (z != null) {
                    tueren.add(new Haus.Punkt(z[0], z[1], z[2]));
                }
            }
            int[] s = zahlen(h.get("schild"), 3);
            int[] heim = zahlen(h.get("heim"), 4);
            haeuser.add(new Haus(schluessel, stufe, h.getString("name", schluessel), welt,
                    tueren, bauraum, s == null ? null : new Haus.Punkt(s[0], s[1], s[2]),
                    heim == null ? null : new Haus.Punkt(heim[0], heim[1], heim[2]),
                    heim == null ? 0 : heim[3], wappenort(h.get("wappen"), pfad, klagen),
                    stallort(h.get("stall"), pfad, klagen)));
        }
        return new Orte(List.copyOf(haeuser), List.copyOf(klagen));
    }

    /**
     * Der Hof-Stall [13.12.2026, O44n]: {@code stall: [x, y, z]}, der Standplatz vor dem
     * Hof. Fehlt er, hat das Haus keinen Stall und es gibt keine Klage; eine falsche Form
     * klagt, und das Haus bleibt ohne Stall (es selbst wird nicht verworfen).
     */
    static Haus.Punkt stallort(Object roh, String pfad, List<String> klagen) {
        if (roh == null) {
            return null;
        }
        int[] s = zahlen(roh, 3);
        if (s == null) {
            klagen.add(pfad + ".stall: erwartet [x, y, z] aus drei ganzen Zahlen - das Haus"
                    + " bleibt ohne Stall.");
            return null;
        }
        return new Haus.Punkt(s[0], s[1], s[2]);
    }

    /**
     * Der Platz des Hauswappens [09.12.2026, B17]: {@code wappen: [x, y, z, blick]}, blick
     * 0/90/180/270. Fehlt er, gibt es kein Wappen und keine Klage; eine falsche Form klagt,
     * und das Haus bleibt ohne Wappen (es selbst wird nicht verworfen).
     */
    static Haus.Wappenort wappenort(Object roh, String pfad, List<String> klagen) {
        if (roh == null) {
            return null;
        }
        int[] w = zahlen(roh, 4);
        if (w == null || w[3] != 0 && w[3] != 90 && w[3] != 180 && w[3] != 270) {
            klagen.add(pfad + ".wappen: erwartet [x, y, z, blick] mit blick 0, 90, 180 oder"
                    + " 270 - das Haus bleibt ohne Wappen.");
            return null;
        }
        return new Haus.Wappenort(w[0], w[1], w[2], w[3]);
    }

    /** Eine Liste aus genau {@code anzahl} ganzen Zahlen - sonst null. */
    private static int[] zahlen(Object roh, int anzahl) {
        if (!(roh instanceof List<?> liste) || liste.size() != anzahl) {
            return null;
        }
        int[] z = new int[anzahl];
        for (int i = 0; i < anzahl; i++) {
            if (!(liste.get(i) instanceof Integer zahl)) {
                return null;
            }
            z[i] = zahl;
        }
        return z;
    }

    private static String rechenprobe(Hauswerte w) {
        StringBuilder t = new StringBuilder("Hausmiete: ");
        t.append(w.an() ? "vermietet" : "aus (" + PFAD_AN + ", laufende zahlen weiter)");
        w.stufen().forEach((name, miete) -> t.append(", ").append(name).append(' ')
                .append(miete).append(" je Woche"));
        // "1 Woche" und nicht "1 Wochen" [B3, Befund 4]; 0 heisst ohne Kaution.
        t.append(", Kaution ").append(w.kautionWochen() == 0 ? "keine"
                : w.kautionWochen() == 1 ? "1 Woche" : w.kautionWochen() + " Wochen");
        t.append(", hoechstens je Spieler ").append(w.hoechstensJeSpieler() == 0
                ? "unbegrenzt" : Integer.toString(w.hoechstensJeSpieler()));
        t.append(", Gaeste je Haus ").append(w.hoechstensGaeste() == 0
                ? "unbegrenzt" : Integer.toString(w.hoechstensGaeste()));
        t.append(w.ausfaelleBisRaeumung() == 0 ? ", nie geraeumt"
                : ", Raeumung nach " + w.ausfaelleBisRaeumung() + " Wochen Sperre");
        long teuerste = w.stufen().values().stream().mapToLong(Long::longValue).max()
                .orElse(0L);
        t.append(" - Rechenprobe: Einzug ins teuerste Haus = ")
                .append(teuerste + w.kaution(teuerste)).append('.');
        return t.toString();
    }
}
