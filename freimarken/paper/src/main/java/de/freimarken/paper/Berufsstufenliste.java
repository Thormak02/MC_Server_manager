package de.freimarken.paper;

import de.freimarken.kern.Berufsstufenwerte;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code berufsstufen:} [08.12.2026, E2, J1] - Teil der Wirtschaftswerte, also auch beim
 * Neuladen. Je Stufe ein Abschnitt unter {@code stufen} mit fester Nummer (1, 2, 3 ...), damit
 * der Sprungschutz feste Pfade hat ({@code berufsstufe-<n>}). Die Liste kennt keinen Namen.
 * Lueckenhaft oder mit fallendem Zuschlag: Klage, und die ganze Liste der Vorgabe gilt.
 * Eine NEUE Stufe (ueber der Vorgabe) mit fehlendem oder verworfenem Preis faellt mit allen
 * darueber weg - sie haette keinen Rueckfall und kostete sonst 0 Mark.
 */
final class Berufsstufenliste {

    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9-]{0,31}");
    private static final String MARK = "Mark";
    /** Die Vorsilbe des Sprungschluessels je Stufe: berufsstufe-1, berufsstufe-2 ... */
    static final String SPRUNG = "berufsstufe-";

    record Ergebnis(Berufsstufenwerte werte, List<String> klagen, List<String> bericht) {
    }

    private Berufsstufenliste() {
    }

    /**
     * @param gilt das Berufsverzeichnis, das JETZT gilt - die Faehigkeiten haengen nur an
     *             seinen Grundberufen
     */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel,
                                     de.freimarken.kern.Berufsverzeichnis gilt) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Berufsstufenwerte v = Berufsstufenwerte.VORGABE;
        boolean an = Jagdliste.janein(wurzel, Berufsstufenwerte.PFAD_AN, v.an(), klagen,
                bericht);
        de.freimarken.kern.Faehigkeitswerte faehig = Faehigkeitsliste.lies(wurzel, gilt,
                klagen, bericht);
        bericht.add(Faehigkeitsliste.rechenprobe(faehig));
        ConfigurationSection abschnitt = wurzel.getConfigurationSection(
                Berufsstufenwerte.PFAD_STUFEN);
        if (abschnitt == null) {
            bericht.add(Berufsstufenwerte.PFAD_STUFEN + " fehlt - es gelten die Stufen der"
                    + " Vorgabe.");
            Berufsstufenwerte w = new Berufsstufenwerte(an, v.stufen(), faehig);
            bericht.add(rechenprobe(w));
            return new Ergebnis(w, List.copyOf(klagen), List.copyOf(bericht));
        }
        Set<Integer> nummern = new TreeSet<>();
        for (String schluessel : abschnitt.getKeys(false)) {
            if (!schluessel.matches("[1-9]")) {
                klagen.add(Berufsstufenwerte.PFAD_STUFEN + "." + schluessel + ": Schluessel ist"
                        + " die Stufe 1 bis " + Berufsstufenwerte.HOECHSTE_STUFE
                        + " - Eintrag faellt weg.");
                continue;
            }
            nummern.add(Integer.parseInt(schluessel));
        }
        List<Berufsstufenwerte.Stufe> stufen = new ArrayList<>();
        int erwartet = 1;
        int vorher = 0;
        for (int n : nummern) {
            if (n != erwartet) {
                klagen.add(Berufsstufenwerte.PFAD_STUFEN + ": Stufe " + erwartet + " fehlt"
                        + " (gelesen " + nummern + ") - es gelten die Stufen der Vorgabe.");
                return vorgabe(an, faehig, klagen, bericht);
            }
            Berufsstufenwerte.Stufe alt = v.stufe(n);
            String name = wurzel.getString(Berufsstufenwerte.pfadName(n), "").trim();
            if (!NAME.matcher(name).matches()) {
                klagen.add(Berufsstufenwerte.pfadName(n) + ": \"" + name + "\" ist kein"
                        + " Name aus a-z, 0-9 und Bindestrich - es gelten die Stufen der"
                        + " Vorgabe.");
                return vorgabe(an, faehig, klagen, bericht);
            }
            if (alt == null && wurzel.get(Berufsstufenwerte.pfadPreis(n)) == null) {
                klagen.add(Berufsstufenwerte.pfadPreis(n) + " fehlt - Stufe " + n + " ist"
                        + " neu und hat keinen ausgelieferten Preis, auf den sie zurueckfallen"
                        + " koennte. Ohne Preis kostete sie nichts. Stufe " + n + " und alle"
                        + " darueber entfallen.");
                break;
            }
            int klagenVorher = klagen.size();
            long preis = Wirtschaftsliste.betrag(wurzel, Berufsstufenwerte.pfadPreis(n),
                    SPRUNG + n, alt == null ? 0L : alt.preis(),
                    Berufsstufenwerte.HOECHSTER_PREIS, MARK, klagen, bericht);
            if (alt == null && klagen.size() > klagenVorher) {
                // Verworfen (keine Zahl, ausser Bereich, Sprung ohne Bestaetigung): betrag
                // gaebe die Vorgabe 0 zurueck, und die neue Stufe waere umsonst zu haben.
                klagen.add(Berufsstufenwerte.pfadPreis(n) + ": der Preis der neuen Stufe " + n
                        + " ist verworfen (siehe oben), und eine ausgelieferte Vorgabe gibt es"
                        + " nicht - Stufe " + n + " und alle darueber entfallen.");
                break;
            }
            int lohn = Jagdliste.ganz(wurzel, Berufsstufenwerte.pfadLohn(n),
                    alt == null ? vorher : alt.lohnProzent(), 0,
                    Berufsstufenwerte.HOECHSTER_ZUSCHLAG, klagen, bericht);
            if (lohn < vorher) {
                klagen.add(Berufsstufenwerte.pfadLohn(n) + ": " + lohn + " % ist weniger als"
                        + " die Stufe darunter (" + vorher + " %) - der Zuschlag ist der"
                        + " GESAMTE, er steigt. Es gelten die Stufen der Vorgabe.");
                return vorgabe(an, faehig, klagen, bericht);
            }
            vorher = lohn;
            stufen.add(new Berufsstufenwerte.Stufe(n, name, preis, lohn));
            erwartet++;
        }
        if (stufen.isEmpty() && an) {
            bericht.add(Berufsstufenwerte.PFAD_STUFEN + " ist leer - es gibt keine Stufe"
                    + " zu kaufen.");
        }
        Berufsstufenwerte w = new Berufsstufenwerte(an, stufen, faehig);
        bericht.add(rechenprobe(w));
        return new Ergebnis(w, List.copyOf(klagen), List.copyOf(bericht));
    }

    private static Ergebnis vorgabe(boolean an, de.freimarken.kern.Faehigkeitswerte faehig,
                                    List<String> klagen, List<String> bericht) {
        Berufsstufenwerte w = new Berufsstufenwerte(an, Berufsstufenwerte.VORGABE.stufen(),
                faehig);
        bericht.add(rechenprobe(w));
        return new Ergebnis(w, List.copyOf(klagen), List.copyOf(bericht));
    }

    /** Die Rechenprobe: je Stufe Preis und Zuschlag, und was alle zusammen kosten. */
    static String rechenprobe(Berufsstufenwerte w) {
        StringBuilder s = new StringBuilder("Berufsstufen" + (w.an() ? "" : " (aus)") + ":");
        long summe = 0L;
        for (Berufsstufenwerte.Stufe st : w.stufen()) {
            summe += st.preis();
            s.append(' ').append(st.nummer()).append(' ').append(st.name()).append(' ')
                    .append(st.preis()).append(" Mark +").append(st.lohnProzent()).append(" %,");
        }
        return s.append(" zusammen ").append(summe).append(" Mark je Grundberuf.").toString();
    }
}
