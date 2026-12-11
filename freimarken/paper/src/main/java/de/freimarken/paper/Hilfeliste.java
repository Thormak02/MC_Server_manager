package de.freimarken.paper;

import de.freimarken.kern.Verknuepfwerte;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest den Abschnitt {@code hilfe:} [10.12.2026, F32] - Wiki-Adresse, die Umlenkung von
 * {@code /help} und die Themen des Mini-Wikis.
 *
 * <p>Dieselbe Bauart wie {@link Verknuepfliste}: Ein unbrauchbarer Wert faellt auf die
 * Vorgabe zurueck und verwirft nicht den Abschnitt; ein unbrauchbares Thema oder ein
 * unbekannter Befehl darin faellt einzeln weg. Die Adresse prueft dieselbe Regel wie
 * {@code verknuepfung.adresse} ({@link Verknuepfwerte#brauchbareAdresse}) - eine zweite
 * Fassung derselben Frage liefe auseinander.
 *
 * <p><b>Ein Befehl in einem Thema muss im {@link Hilfeplan} stehen</b>: Nur dort steht
 * sein Recht, und {@code /hilfe <thema>} filtert mit genau diesem Recht - wie die
 * Befehlsliste und das Hauptmenue.
 */
final class Hilfeliste {

    static final String PFAD = "hilfe";
    static final String PFAD_ADRESSE = PFAD + ".wiki-adresse";
    static final String PFAD_UMLENKEN = PFAD + ".help-umlenken";
    static final String PFAD_THEMEN = PFAD + ".themen";

    record Ergebnis(Hilfewerte werte, List<String> klagen, List<String> bericht) {
    }

    private Hilfeliste() {
    }

    /**
     * Der Abschnitt {@code hilfe:}.
     *
     * @param wurzel die ganze Konfiguration, darf {@code null} sein
     */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Hilfewerte v = Hilfewerte.VORGABE;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe (keine Themen)"));
            return fertig(v, klagen, bericht);
        }
        String adresse = v.wikiAdresse();
        if (!wurzel.contains(PFAD_ADRESSE, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_ADRESSE, adresse));
        } else {
            Object roh = wurzel.get(PFAD_ADRESSE);
            if (!(roh instanceof String text)
                    || !Verknuepfwerte.brauchbareAdresse(text.trim())) {
                klagen.add(PFAD_ADRESSE + " ist " + Wirtschaftsliste.wieGetippt(roh)
                        + " - erwartet wird eine Adresse, die mit https:// beginnt, ohne"
                        + " Leerzeichen und hoechstens " + Verknuepfwerte.LAENGSTE_ADRESSE
                        + " Zeichen. Sie steht in jeder Antwort auf /wiki. "
                        + Wirtschaftsliste.esBleibt(adresse));
            } else {
                adresse = text.trim();
            }
        }
        boolean umlenken = Jagdliste.janein(wurzel, PFAD_UMLENKEN, v.helpUmlenken(), klagen,
                bericht);
        Map<String, List<String>> themen = themen(wurzel, klagen, bericht);
        return fertig(new Hilfewerte(adresse, umlenken, themen), klagen, bericht);
    }

    private static Map<String, List<String>> themen(ConfigurationSection wurzel,
            List<String> klagen, List<String> bericht) {
        Map<String, List<String>> themen = new LinkedHashMap<>();
        if (!wurzel.contains(PFAD_THEMEN, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_THEMEN, "keine Themen"));
            return themen;
        }
        ConfigurationSection abschnitt = wurzel.getConfigurationSection(PFAD_THEMEN);
        if (abschnitt == null) {
            klagen.add(PFAD_THEMEN + " ist " + Wirtschaftsliste.wieGetippt(
                    wurzel.get(PFAD_THEMEN)) + " - erwartet wird je Thema eine Zeile"
                    + " 'name: [befehl, befehl]'. Es gibt keine Themen.");
            return themen;
        }
        for (String thema : abschnitt.getKeys(false)) {
            String pfad = PFAD_THEMEN + "." + thema;
            if (!Hilfewerte.brauchbaresThema(thema)) {
                klagen.add(pfad + ": '" + thema + "' ist kein Thema - erlaubt sind kleine"
                        + " Buchstaben, Ziffern und Striche wie im Namen einer Wiki-Seite,"
                        + " und '" + Hilfewerte.BEFEHLE + "' ist der Zweig mit der"
                        + " Befehlsliste. Das Thema faellt weg.");
                continue;
            }
            if (themen.size() >= Hilfewerte.HOECHSTENS_THEMEN) {
                klagen.add(pfad + ": mehr als " + Hilfewerte.HOECHSTENS_THEMEN + " Themen -"
                        + " die Uebersicht ist eine Chatseite. Das Thema faellt weg.");
                continue;
            }
            List<?> roh = abschnitt.getList(thema);
            if (roh == null) {
                klagen.add(pfad + " ist " + Wirtschaftsliste.wieGetippt(abschnitt.get(thema))
                        + ", keine Liste - ein Thema ohne Befehle schreibt []. Das Thema"
                        + " faellt weg.");
                continue;
            }
            List<String> befehle = new ArrayList<>();
            for (Object eintrag : roh) {
                if (!(eintrag instanceof String befehl)
                        || Hilfeplan.ALLE.recht(befehl.trim()) == null) {
                    klagen.add(pfad + " nennt " + Wirtschaftsliste.wieGetippt(eintrag)
                            + " - das ist kein Befehl aus /hilfe befehle (ohne"
                            + " Schraegstrich). Der Eintrag faellt weg.");
                    continue;
                }
                if (befehle.contains(befehl.trim())) {
                    continue;
                }
                if (befehle.size() >= Hilfewerte.HOECHSTENS_BEFEHLE) {
                    klagen.add(pfad + ": mehr als " + Hilfewerte.HOECHSTENS_BEFEHLE
                            + " Befehle - " + befehl.trim() + " faellt weg.");
                    continue;
                }
                befehle.add(befehl.trim());
            }
            themen.put(thema, befehle);
        }
        return themen;
    }

    /** Die Rechenprobe fuer den Startbericht. */
    static String rechenprobe(Hilfewerte werte) {
        return "Hilfe: /wiki zeigt " + werte.wikiAdresse() + "; " + werte.themen().size()
                + " Themen (" + String.join(", ", werte.themenliste()) + "); /help "
                + (werte.helpUmlenken() ? "zeigt /hilfe" : "bleibt beim Server") + ".";
    }

    /** Je geaendertem Wert eine Zeile - fuer {@code /freimarken neuladen}. */
    static List<String> neuladezeilen(Hilfewerte alt, Hilfewerte neu) {
        if (alt == null || neu == null) {
            return List.of();
        }
        List<String> zeilen = new ArrayList<>();
        if (!alt.wikiAdresse().equals(neu.wikiAdresse())) {
            zeilen.add(PFAD_ADRESSE + ": " + alt.wikiAdresse() + " -> " + neu.wikiAdresse());
        }
        if (alt.helpUmlenken() != neu.helpUmlenken()) {
            zeilen.add(PFAD_UMLENKEN + ": " + alt.helpUmlenken() + " -> "
                    + neu.helpUmlenken());
        }
        if (!alt.themen().equals(neu.themen())) {
            zeilen.add(PFAD_THEMEN + ": " + alt.themen().size() + " -> "
                    + neu.themen().size() + " Themen (geaendert)");
        }
        return List.copyOf(zeilen);
    }

    private static Ergebnis fertig(Hilfewerte werte, List<String> klagen,
                                   List<String> bericht) {
        if (werte.wikiAdresse().startsWith("http://")) {
            bericht.add(PFAD_ADRESSE + " beginnt mit http:// - der Browser des Spielers"
                    + " warnt dann vor der Seite.");
        }
        bericht.add(rechenprobe(werte));
        return new Ergebnis(werte, klagen, bericht);
    }
}
