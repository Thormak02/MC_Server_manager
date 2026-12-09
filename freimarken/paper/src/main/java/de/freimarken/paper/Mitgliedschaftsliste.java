package de.freimarken.paper;

import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikposten;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Mitgliedswerte;
import java.util.EnumMap;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code mitgliedschaft:} aus der {@code config.yml} [08.12.2026, Teil 8 M1] - beim
 * Start und bei {@code /freimarken neuladen}.
 *
 * <p>{@code stufen} mit {@code name} je Stufe. Ein leerer, doppelter oder
 * ungueltiger Name wird beklagt und faellt; bleibt keine Stufe, gilt die Vorgabe. Je Stufe
 * dazu [09.12.2026, C11] {@code leihe} (Liste von Kosmetikposten; ein unbekannter Posten
 * oder ein zweiter derselben Art wird beklagt und faellt) und {@code abzeichen} (Text,
 * leer = keins). Weitere Schluessel im Abschnitt (etwa {@code stiftertafel} vom Installer)
 * liest dieser Leser NICHT und beklagt sie auch nicht.
 */
final class Mitgliedschaftsliste {

    static final String PFAD = "mitgliedschaft";
    static final String PFAD_STUFEN = PFAD + ".stufen";
    /** Tage vor dem Ende, ab denen beim Beitritt erinnert wird; 0 = nie [Teil 8 M2]. */
    static final String PFAD_ERINNERUNG_TAGE = PFAD + ".erinnerung-tage";
    static final int ERINNERUNG_VORGABE = 7;
    static final int ERINNERUNG_HOECHSTENS = 30;

    record Ergebnis(Mitgliedswerte werte, int erinnerungTage, List<String> klagen,
                    List<String> bericht) {
    }

    private Mitgliedschaftsliste() {
    }

    /** Mit der Kosmetik ab Werk - fuer Proben und den Vorgabeabgleich. */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        return ausKonfiguration(wurzel, Kosmetikwerte.VORGABE);
    }

    /**
     * @param kosmetik die GELTENDE Kosmetik - gegen sie wird jede Leihe geprueft
     */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel, Kosmetikwerte kosmetik) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Mitgliedswerte werte = Mitgliedswerte.VORGABE;
        if (wurzel == null || !wurzel.contains(PFAD_STUFEN, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_STUFEN, "foerderer, stifter"));
        } else {
            werte = stufen(wurzel, kosmetik, klagen, bericht);
        }
        int tage = erinnerungTage(wurzel, klagen);
        bericht.add("Mitgliedschaft: Stufen " + String.join(", ", werte.namen())
                + " (niedrigste zuerst) - Knoten " + Mitgliedsfrage.VORSILBE + "<name>;"
                + (tage == 0 ? " keine Erinnerung im Spiel."
                        : " Erinnerung " + tage + " Tage vor dem Ende."));
        return new Ergebnis(werte, tage, List.copyOf(klagen), List.copyOf(bericht));
    }

    /** {@code erinnerung-tage}: 0..30; fehlt -> Vorgabe, sonst Klage und Vorgabe. */
    private static int erinnerungTage(ConfigurationSection wurzel, List<String> klagen) {
        if (wurzel == null || !wurzel.contains(PFAD_ERINNERUNG_TAGE, true)) {
            return ERINNERUNG_VORGABE;
        }
        Object roh = wurzel.get(PFAD_ERINNERUNG_TAGE);
        if (!(roh instanceof Integer zahl) || zahl < 0 || zahl > ERINNERUNG_HOECHSTENS) {
            klagen.add(PFAD_ERINNERUNG_TAGE + " muss eine ganze Zahl von 0 bis "
                    + ERINNERUNG_HOECHSTENS + " sein (" + roh + ") - es gilt "
                    + ERINNERUNG_VORGABE + ".");
            return ERINNERUNG_VORGABE;
        }
        return zahl;
    }

    private static Mitgliedswerte stufen(ConfigurationSection wurzel, Kosmetikwerte kosmetik,
                                         List<String> klagen, List<String> bericht) {
        // getList und nicht getMapList: Jenes verwirft einen Eintrag, der keine Map ist
        // ("- foerderer" ohne Klammern), STILL - und die Stufe fehlte ohne Klage.
        List<?> eintraege = wurzel.getList(PFAD_STUFEN, List.of());
        Set<String> namen = new LinkedHashSet<>();
        List<Mitgliedswerte.Stufe> stufen = new ArrayList<>();
        for (int i = 0; i < eintraege.size(); i++) {
            String pfad = PFAD_STUFEN + "[" + (i + 1) + "]";
            if (!(eintraege.get(i) instanceof Map<?, ?> eintrag)) {
                klagen.add(pfad + ": ist keine Stufe mit name (" + eintraege.get(i)
                        + ") - so schreiben: - { name: foerderer }. Uebersprungen.");
                continue;
            }
            Object name = eintrag.get("name");
            if (!(name instanceof String text) || !Mitgliedswerte.istName(text)) {
                klagen.add(pfad + ": name muss ein Wort aus a-z, 0-9 und Bindestrich sein"
                        + " (hoechstens 32 Zeichen). Uebersprungen.");
            } else if (!namen.add(text)) {
                klagen.add(pfad + ": die Stufe " + text + " steht doppelt. Uebersprungen.");
            } else {
                // [C13] Ohne leihe leiht die Stufe nichts - gewollt oder eine alte Datei
                // (stufen: - { name: foerderer }); der Bericht sagt es, keine Klage.
                if (!eintrag.containsKey("leihe")) {
                    bericht.add(Wirtschaftsliste.fehltText(pfad + ".leihe", "keine Leihe"));
                }
                stufen.add(new Mitgliedswerte.Stufe(text, leihe(eintrag, pfad, kosmetik,
                        klagen), abzeichen(eintrag, pfad, klagen)));
            }
        }
        if (namen.isEmpty()) {
            klagen.add(PFAD_STUFEN + " hat keine gueltige Stufe - es gilt die Vorgabe "
                    + String.join(", ", Mitgliedswerte.VORGABE.namen()) + ".");
            return Mitgliedswerte.VORGABE;
        }
        return new Mitgliedswerte(stufen);
    }

    /**
     * {@code leihe} einer Stufe [C11]: Postennamen; fehlt sie, keine Leihe. Ein Posten, den
     * die Kosmetik nicht kennt, oder ein zweiter derselben Art faellt mit Klage.
     */
    private static List<String> leihe(Map<?, ?> eintrag, String pfad, Kosmetikwerte kosmetik,
                                      List<String> klagen) {
        Object roh = eintrag.get("leihe");
        if (roh == null) {
            return List.of();
        }
        if (!(roh instanceof List<?> liste)) {
            klagen.add(pfad + ".leihe ist keine Liste (" + roh + ") - so schreiben:"
                    + " leihe: [namensfarbe-gruen]. Keine Leihe.");
            return List.of();
        }
        List<String> leihe = new ArrayList<>();
        Map<Kosmetikart, String> jeArt = new EnumMap<>(Kosmetikart.class);
        for (Object eines : liste) {
            String name = eines == null ? "" : eines.toString().trim();
            var posten = kosmetik.posten(name);
            if (posten.isEmpty()) {
                klagen.add(pfad + ".leihe: den Kosmetikposten " + name + " gibt es nicht"
                        + " (muenzhaus.kosmetik.posten). Er faellt weg.");
                continue;
            }
            Kosmetikposten gefunden = posten.get();
            // [C13, Gutachten 4 Befund 2] Namensbild zeigt nur Spielerarten - ein
            // Stadtposten kaeme nie an und stuende doch in der Neuladezeile.
            if (gefunden.art().traeger() == Kosmetikart.Traeger.STADT) {
                klagen.add(pfad + ".leihe: " + name + " ist Stadtschmuck - er gehoert einer"
                        + " Kasse, nicht einer Stufe. Er faellt weg.");
                continue;
            }
            String schon = jeArt.putIfAbsent(gefunden.art(), gefunden.schluessel());
            if (schon != null) {
                klagen.add(pfad + ".leihe: " + name + " ist schon die zweite "
                        + gefunden.art().schluessel() + " (nach " + schon + ") - je Art"
                        + " wird nur einer getragen. Er faellt weg.");
                continue;
            }
            leihe.add(gefunden.schluessel());
        }
        return leihe;
    }

    /** {@code abzeichen} einer Stufe [C11]: Text; fehlt er, keins. */
    private static String abzeichen(Map<?, ?> eintrag, String pfad, List<String> klagen) {
        Object roh = eintrag.get("abzeichen");
        if (roh == null) {
            return "";
        }
        if (!(roh instanceof String text)) {
            klagen.add(pfad + ".abzeichen ist kein Text (" + roh + ") - kein Abzeichen.");
            return "";
        }
        String abzeichen = text.trim();
        // [C13] MiniMessage schon beim LADEN pruefen - sonst klagte erst Kosmetikstand
        // je Zeichnen, und der Spieler laese ein falsch geschriebenes Tag als Text. Die
        // Tagfrage ist die der Sprachdatei (Sprachliste.tagklage: falsch geschriebenes und
        // offenes Tag), ohne ihre Ortsangabe - die zeigte auf die Sprachdatei.
        String tag = Sprachliste.tagklage(pfad, 0, abzeichen);
        if (tag != null) {
            klagen.add(pfad + ".abzeichen, " + tag.substring(tag.indexOf("Spalte "))
                    + " Kein Abzeichen.");
            return "";
        }
        return abzeichen;
    }

    /**
     * Die Zeilen fuer die Neulade-Antwort [C11, F9-Auftrag]: je geaenderter Wert eine.
     * Die Stufen als EINE Zeile (Name, Leihe, Abzeichen) - je Stufe eine waere eine Wand.
     */
    static List<String> neuladezeilen(Mitgliedswerte alt, int altTage, Mitgliedswerte neu,
                                      int neuTage) {
        List<String> zeilen = new ArrayList<>();
        nenne(zeilen, PFAD_STUFEN, text(alt), text(neu));
        nenne(zeilen, PFAD_ERINNERUNG_TAGE, altTage, neuTage);
        return zeilen;
    }

    /** Neuladezeilen, Klagen und die fehlt-Zeilen des Berichts - die Antwort des Neuladens. */
    static List<String> antwort(Mitgliedswerte alt, int altTage, Ergebnis neu) {
        List<String> zeilen = new ArrayList<>(neuladezeilen(alt, altTage, neu.werte(),
                neu.erinnerungTage()));
        zeilen.addAll(neu.klagen());
        for (String zeile : neu.bericht()) {
            if (zeile.contains(" steht nicht in deiner config.yml")) {
                zeilen.add(zeile);
            }
        }
        return zeilen;
    }

    private static String text(Mitgliedswerte werte) {
        List<String> teile = new ArrayList<>();
        for (Mitgliedswerte.Stufe stufe : werte.stufen()) {
            teile.add(stufe.name() + " " + stufe.leihe()
                    + (stufe.abzeichen().isEmpty() ? "" : " \"" + stufe.abzeichen() + "\""));
        }
        return String.join(", ", teile);
    }

    private static void nenne(List<String> zeilen, String pfad, Object alt, Object neu) {
        if (!alt.equals(neu)) {
            zeilen.add("Neu geladen: " + pfad + " " + alt + " -> " + neu + ".");
        }
    }
}
