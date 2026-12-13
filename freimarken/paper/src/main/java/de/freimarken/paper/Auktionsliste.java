package de.freimarken.paper;

import de.freimarken.kern.Auktionswerte;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Der Leser des Abschnitts {@code auktionen:} [12.12.2026, H44b] - beim Start
 * (richteAuktionEin) und bei jedem Neuladen (uebernimmAuktion). Ein Wert ausserhalb seines
 * Bereichs ergibt eine Klage, und es gilt die Vorgabe ({@link Auktionswerte#VORGABE}).
 *
 * <p>Die Marktgebuehr auf den Erloes steht NICHT hier: Sie ist die des Spielerhandels
 * ({@code spielerhandel.marktgebuehr-prozent}) - eine Regel an einer Stelle.
 */
final class Auktionsliste {

    static final String PFAD = "auktionen";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_EINSTELLGEBUEHR = PFAD + ".einstellgebuehr";
    static final String PFAD_MINDEST_STARTGEBOT = PFAD + ".mindest-startgebot";
    static final String PFAD_LAUFZEITEN = PFAD + ".laufzeiten-stunden";
    static final String PFAD_SCHRITT_PROZENT = PFAD + ".mindestschritt-prozent";
    static final String PFAD_SCHRITT_MARK = PFAD + ".mindestschritt-mark";
    static final String PFAD_HOECHSTENS = PFAD + ".hoechstens-je-spieler";
    static final String PFAD_SOFORTKAUF = PFAD + ".sofortkauf";
    static final String PFAD_VERBOTEN = PFAD + ".verbotene-gegenstaende";

    record Ergebnis(Auktionswerte werte, List<String> klagen, List<String> bericht) {
    }

    private Auktionsliste() {
    }

    /** Liest {@code auktionen:}; ein fehlender Abschnitt ergibt die Vorgabe und eine Zeile. */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Auktionswerte v = Auktionswerte.VORGABE;
        Auktionswerte werte = v;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe"));
        } else {
            int hoechster = (int) Auktionswerte.HOECHSTER_BETRAG;
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            int gebuehr = Jagdliste.ganz(wurzel, PFAD_EINSTELLGEBUEHR,
                    (int) v.einstellgebuehr(), 0, hoechster, klagen, bericht);
            int start = Jagdliste.ganz(wurzel, PFAD_MINDEST_STARTGEBOT,
                    (int) v.mindestStartgebot(), 1, hoechster, klagen, bericht);
            List<Integer> laufzeiten = laufzeiten(wurzel, v.laufzeitenStunden(), klagen,
                    bericht);
            int prozent = Jagdliste.ganz(wurzel, PFAD_SCHRITT_PROZENT, v.schrittProzent(), 0,
                    Auktionswerte.HOECHSTER_SCHRITT_PROZENT, klagen, bericht);
            int mark = Jagdliste.ganz(wurzel, PFAD_SCHRITT_MARK, (int) v.schrittMark(), 1,
                    hoechster, klagen, bericht);
            int hoechstens = Jagdliste.ganz(wurzel, PFAD_HOECHSTENS, v.hoechstensJeSpieler(),
                    1, Auktionswerte.HOECHSTENS_AUKTIONEN, klagen, bericht);
            boolean sofort = Jagdliste.janein(wurzel, PFAD_SOFORTKAUF, v.sofortkauf(), klagen,
                    bericht);
            Set<String> verboten = verboten(wurzel, v.verboten(), klagen, bericht);
            werte = new Auktionswerte(an, gebuehr, start, laufzeiten, prozent, mark,
                    hoechstens, sofort, verboten);
        }
        bericht.add("Auktionen: " + werte.rechenprobe() + ".");
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    /** Die waehlbaren Laufzeiten - 1 bis 9 ganze Stunden von 1 bis 168, sonst die Vorgabe. */
    private static List<Integer> laufzeiten(ConfigurationSection wurzel, List<Integer> vorgabe,
                                            List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(PFAD_LAUFZEITEN, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_LAUFZEITEN, String.valueOf(vorgabe)));
            return vorgabe;
        }
        Object roh = wurzel.get(PFAD_LAUFZEITEN);
        if (roh instanceof List<?> liste && !liste.isEmpty()
                && liste.size() <= Auktionswerte.HOECHSTENS_LAUFZEITEN) {
            TreeSet<Integer> gelesen = new TreeSet<>();
            boolean gut = true;
            for (Object o : liste) {
                if (o instanceof Integer h && h >= 1 && h <= Auktionswerte.LAENGSTE_LAUFZEIT) {
                    gelesen.add(h);
                } else {
                    gut = false;
                }
            }
            if (gut) {
                return List.copyOf(gelesen);
            }
        }
        klagen.add(PFAD_LAUFZEITEN + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erwartet"
                + " wird eine Liste von 1 bis " + Auktionswerte.HOECHSTENS_LAUFZEITEN
                + " ganzen Stunden zwischen 1 und " + Auktionswerte.LAENGSTE_LAUFZEIT
                + ". Es gilt " + vorgabe + ".");
        return vorgabe;
    }

    /**
     * Die verbotenen Gegenstaende - Materialnamen wie {@code bedrock}, klein, ohne
     * {@code minecraft:}. Ob ein Name ein Gegenstand ist, prueft der Leser NICHT (ohne
     * Server wirft das, Lehre material-ist-kein-gegenstand); ein Tippfehler verbietet nichts.
     */
    private static Set<String> verboten(ConfigurationSection wurzel, Set<String> vorgabe,
                                        List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(PFAD_VERBOTEN, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_VERBOTEN, "keine"));
            return vorgabe;
        }
        Object roh = wurzel.get(PFAD_VERBOTEN);
        if (roh instanceof List<?> liste) {
            TreeSet<String> namen = new TreeSet<>();
            for (Object o : liste) {
                if (o instanceof String s && s.trim().matches("(minecraft:)?[A-Za-z0-9_]+")) {
                    namen.add(art(s));
                } else {
                    klagen.add(PFAD_VERBOTEN + " enthaelt " + Wirtschaftsliste.wieGetippt(o)
                            + " - erwartet wird ein Materialname wie bedrock. Der Eintrag"
                            + " zaehlt nicht.");
                }
            }
            return Set.copyOf(namen);
        }
        klagen.add(PFAD_VERBOTEN + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erwartet"
                + " wird eine Liste von Materialnamen. Es gilt die Vorgabe.");
        return vorgabe;
    }

    /** Ein Materialname als Art der Auktion: klein, ohne {@code minecraft:}. */
    static String art(String name) {
        String s = name.trim().toLowerCase(Locale.ROOT);
        return s.startsWith("minecraft:") ? s.substring("minecraft:".length()) : s;
    }

    /**
     * Die Zeilen fuer die Antwort des Neuladens [Lehre pfad-braucht-neuladezeile]: je
     * geaendertem Wert genau eine Zeile "auktionen.schluessel: alt -> neu"; leer, wenn alles
     * gleich ist oder {@code alt == null}.
     */
    static List<String> neuladezeilen(Auktionswerte alt, Auktionswerte neu) {
        if (alt == null || neu == null) {
            return List.of();
        }
        List<String> zeilen = new ArrayList<>();
        nenne(zeilen, PFAD_AN, alt.an(), neu.an());
        nenne(zeilen, PFAD_EINSTELLGEBUEHR, alt.einstellgebuehr(), neu.einstellgebuehr());
        nenne(zeilen, PFAD_MINDEST_STARTGEBOT, alt.mindestStartgebot(),
                neu.mindestStartgebot());
        nenne(zeilen, PFAD_LAUFZEITEN, alt.laufzeitenStunden(), neu.laufzeitenStunden());
        nenne(zeilen, PFAD_SCHRITT_PROZENT, alt.schrittProzent(), neu.schrittProzent());
        nenne(zeilen, PFAD_SCHRITT_MARK, alt.schrittMark(), neu.schrittMark());
        nenne(zeilen, PFAD_HOECHSTENS, alt.hoechstensJeSpieler(), neu.hoechstensJeSpieler());
        nenne(zeilen, PFAD_SOFORTKAUF, alt.sofortkauf(), neu.sofortkauf());
        nenne(zeilen, PFAD_VERBOTEN, new TreeSet<>(alt.verboten()),
                new TreeSet<>(neu.verboten()));
        return List.copyOf(zeilen);
    }

    private static void nenne(List<String> zeilen, String pfad, Object alt, Object neu) {
        if (!alt.equals(neu)) {
            zeilen.add(pfad + ": " + alt + " -> " + neu);
        }
    }
}
