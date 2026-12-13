package de.freimarken.paper;

import de.freimarken.kern.Hochwaldwerte;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code hochwald.sicherung} [13.12.2026, V45] - mit den drei Schranken: am Typ
 * abgelehnt, im Bereich geprueft, der Preis gegen einen grossen Sprung gesichert.
 *
 * <p>{@code welt} und {@code feldgroesse} gelten NUR BEIM START: Eine andere Feldgroesse
 * verschoebe jedes verkaufte Feld. Das Neuladen nennt eine Aenderung, uebernimmt sie aber
 * nicht.
 */
final class Hochwaldliste {

    static final String PFAD = "hochwald.sicherung";
    static final String PFAD_WELT = PFAD + ".welt";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_PREIS = PFAD + ".preis";
    static final String PFAD_HOECHSTZAHL = PFAD + ".hoechstzahl";
    static final String PFAD_FELDGROESSE = PFAD + ".feldgroesse";
    static final String PFAD_ANKUNFT = PFAD + ".ankunftsabstand";

    /** Die Welt ab Werk - der Schluessel unter welten:. */
    static final String VORGABE_WELT = "hochwald";

    record Ergebnis(Hochwaldwerte werte, String welt, List<String> klagen,
                    List<String> bericht) {
    }

    private Hochwaldliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Hochwaldwerte v = Hochwaldwerte.VORGABE;
        Hochwaldwerte werte = v;
        String welt = VORGABE_WELT;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe"));
        } else {
            Object roh = wurzel.get(PFAD_WELT);
            if (roh == null) {
                bericht.add(Wirtschaftsliste.fehltText(PFAD_WELT, VORGABE_WELT));
            } else if (roh instanceof String text && !text.isBlank()) {
                welt = text.trim().toLowerCase(Locale.ROOT);
            } else {
                klagen.add(PFAD_WELT + " ist " + Wirtschaftsliste.wieGetippt(roh)
                        + " - es gilt " + VORGABE_WELT + ".");
            }
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            long preis = Wirtschaftsliste.betrag(wurzel, PFAD_PREIS, "hochwald-sicherung",
                    v.preis(), Hochwaldwerte.HOECHSTER_PREIS, "Mark", klagen, bericht);
            int hoechst = Jagdliste.ganz(wurzel, PFAD_HOECHSTZAHL, v.hoechstzahl(), 0,
                    Hochwaldwerte.HOECHSTE_ZAHL, klagen, bericht);
            int feld = Jagdliste.ganz(wurzel, PFAD_FELDGROESSE, v.feldgroesse(),
                    Hochwaldwerte.KLEINSTES_FELD, Hochwaldwerte.GROESSTES_FELD, klagen,
                    bericht);
            int abstand = Jagdliste.ganz(wurzel, PFAD_ANKUNFT, v.ankunftsabstand(), 0,
                    Hochwaldwerte.HOECHSTER_ABSTAND, klagen, bericht);
            werte = new Hochwaldwerte(an, preis, hoechst, feld, abstand);
        }
        bericht.add("Hochwald-Sicherung: " + (werte.an() ? "zu kaufen" : "AUS (" + PFAD_AN
                + ")") + ", Preis " + werte.preis() + ", Feld " + werte.feldgroesse() + "x"
                + werte.feldgroesse() + ", hoechstens " + (werte.hoechstzahl() == 0
                ? "unbegrenzt" : werte.hoechstzahl()) + " je Spieler, Ankunft "
                + werte.ankunftsabstand() + " Bloecke frei, Welt " + welt + ".");
        return new Ergebnis(werte, welt, List.copyOf(klagen), List.copyOf(bericht));
    }

    /**
     * Je geaendertem Wert eine Zeile. Welt und Feldgroesse werden genannt, gelten aber
     * erst nach einem Neustart.
     */
    static List<String> neuladezeilen(Hochwaldwerte alt, String altWelt, Ergebnis neu) {
        if (alt == null || neu == null) {
            return List.of();
        }
        Hochwaldwerte n = neu.werte();
        List<String> zeilen = new ArrayList<>();
        nenne(zeilen, PFAD_AN, alt.an(), n.an(), "");
        nenne(zeilen, PFAD_PREIS, alt.preis(), n.preis(), "");
        nenne(zeilen, PFAD_HOECHSTZAHL, alt.hoechstzahl(), n.hoechstzahl(), "");
        nenne(zeilen, PFAD_ANKUNFT, alt.ankunftsabstand(), n.ankunftsabstand(), "");
        nenne(zeilen, PFAD_FELDGROESSE, alt.feldgroesse(), n.feldgroesse(),
                " - gilt erst nach einem Neustart");
        nenne(zeilen, PFAD_WELT, altWelt, neu.welt(), " - gilt erst nach einem Neustart");
        return List.copyOf(zeilen);
    }

    /** Die neuen Werte mit der Feldgroesse, die seit dem Start gilt. */
    static Hochwaldwerte mitStartfeld(Hochwaldwerte neu, int startfeld) {
        return new Hochwaldwerte(neu.an(), neu.preis(), neu.hoechstzahl(), startfeld,
                neu.ankunftsabstand());
    }

    private static void nenne(List<String> zeilen, String pfad, Object alt, Object neu,
                              String zusatz) {
        if (!alt.equals(neu)) {
            zeilen.add(pfad + ": " + alt + " -> " + neu + zusatz);
        }
    }
}
