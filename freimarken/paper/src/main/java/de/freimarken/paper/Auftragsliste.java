package de.freimarken.paper;

import de.freimarken.kern.Auftragswerte;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Der Leser des Abschnitts {@code auftraege:} [09.12.2026, E8, A10] - beim Start
 * (richteAuftraegeEin) und bei jedem Neuladen (uebernimmBahnA). Alle Betraege in Mark; die
 * zwei Geldwerte mit Sprungschutz ({@code auftrag-gebuehr}, {@code auftrag-belohnung}).
 *
 * <p>{@code welt}, {@code brett} und {@code tafel} sind Bauseite (Installer) und werden hier
 * nicht gelesen: Das Brett bedient der Kontorschreiber (Figur, menue auftragsbrett).
 *
 * <p>Die Regel "die hoehere Gebuehr gilt" steht NICHT hier, sondern an einer Stelle im
 * Auftragsbuch ({@link Auftragswerte#gebuehr}), das die Handelsgebuehr je Aufruf frisch
 * liest. Der Leser klagt nur, wenn der eigene Satz darunter liegt - rechnete er das Maximum,
 * veraltete es, sobald spielerhandel allein neu geladen wird.
 *
 * <p>Ein Wert ausserhalb seines Bereichs ergibt eine Klage, und es gilt die Vorgabe.
 */
final class Auftragsliste {

    static final String PFAD = "auftraege";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_GEBUEHR_PROZENT = PFAD + ".gebuehr-prozent";
    static final String PFAD_GEBUEHR_MINDESTENS = PFAD + ".gebuehr-mindestens";
    static final String PFAD_BELOHNUNG_MINDESTENS = PFAD + ".belohnung-mindestens";
    static final String PFAD_LAUFZEIT = PFAD + ".laufzeit-tage";
    static final String PFAD_HOECHSTENS_OFFEN = PFAD + ".hoechstens-offen-je-spieler";
    static final String PFAD_ABNAHME = PFAD + ".abnahme-tage";
    static final String PFAD_HOECHSTENS_ANGENOMMEN = PFAD + ".hoechstens-angenommen-je-spieler";
    static final String PFAD_FERTIG_FRIST = PFAD + ".fertig-frist-tage";

    /** Darueber laeuft Belohnung mal Prozent nicht mehr sicher; wie der Stall. */
    static final long HOECHSTER_BETRAG = 100_000_000L;
    /** So lange haengt ein Auftrag hoechstens (zehn Jahre). */
    static final int HOECHSTE_LAUFZEIT = 3_650;
    private static final String EINHEIT = "Mark";

    record Ergebnis(Auftragswerte werte, List<String> klagen, List<String> bericht) {
    }

    private Auftragsliste() {
    }

    /**
     * Liest {@code auftraege:}; ein fehlender Abschnitt ergibt die Vorgabe und eine Zeile.
     *
     * @param handelsProzent die GELTENDE {@code spielerhandel.marktgebuehr-prozent} - nur fuer
     *                       die Klage, nie fuer den Wert
     */
    static Ergebnis ausKonfiguration(ConfigurationSection wurzel, int handelsProzent) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Auftragswerte v = Auftragswerte.VORGABE;
        Auftragswerte werte = v;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe"));
        } else {
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            int prozent = Jagdliste.ganz(wurzel, PFAD_GEBUEHR_PROZENT, v.gebuehrProzent(), 0,
                    100, klagen, bericht);
            long gebuehr = Wirtschaftsliste.betrag(wurzel, PFAD_GEBUEHR_MINDESTENS,
                    "auftrag-gebuehr", v.gebuehrMindestens(), HOECHSTER_BETRAG, EINHEIT,
                    klagen, bericht);
            long belohnung = Wirtschaftsliste.betrag(wurzel, PFAD_BELOHNUNG_MINDESTENS,
                    "auftrag-belohnung", v.belohnungMindestens(), HOECHSTER_BETRAG, EINHEIT,
                    klagen, bericht);
            if (belohnung < 1L) {
                klagen.add(PFAD_BELOHNUNG_MINDESTENS + " ist " + belohnung + " - verworfen."
                        + " Erlaubt ist ab 1; eine Belohnung von 0 Mark ist kein Auftrag."
                        + " Es gilt " + v.belohnungMindestens() + ".");
                belohnung = v.belohnungMindestens();
            }
            int laufzeit = Jagdliste.ganz(wurzel, PFAD_LAUFZEIT, v.laufzeitTage(), 1,
                    HOECHSTE_LAUFZEIT, klagen, bericht);
            int deckel = Jagdliste.ganz(wurzel, PFAD_HOECHSTENS_OFFEN,
                    v.hoechstensOffenJeSpieler(), 0, Integer.MAX_VALUE, klagen, bericht);
            // Die Abnahmefrist der Dienste [A12, wirtschaft.md E8] - wirkt erst mit Streit (A13).
            int abnahme = Jagdliste.ganz(wurzel, PFAD_ABNAHME, v.abnahmeTage(),
                    Auftragswerte.ABNAHME_MINDESTENS, Auftragswerte.ABNAHME_HOECHSTENS, klagen,
                    bericht);
            // Die Grenze je Nehmer [A26, Pruefer 24]: 0 = keine Grenze; unter 0 klagt.
            int angenommen = Jagdliste.ganz(wurzel, PFAD_HOECHSTENS_ANGENOMMEN,
                    v.hoechstensAngenommenJeSpieler(), 0, Integer.MAX_VALUE, klagen, bericht);
            // Die Fertig-Frist nach der Annahme [A26]: 0 = aus, sonst hoechstens die Laufzeit.
            int fertigFrist = Jagdliste.ganz(wurzel, PFAD_FERTIG_FRIST, v.fertigFristTage(), 0,
                    HOECHSTE_LAUFZEIT, klagen, bericht);
            werte = new Auftragswerte(an, prozent, gebuehr, belohnung, laufzeit, deckel,
                    abnahme, angenommen, fertigFrist);
        }
        if (werte.gebuehrProzent() < handelsProzent) {
            klagen.add(PFAD_GEBUEHR_PROZENT + " ist " + werte.gebuehrProzent() + " und liegt"
                    + " unter spielerhandel.marktgebuehr-prozent (" + handelsProzent + ") -"
                    + " es gilt die hoehere Gebuehr, " + handelsProzent + " %. Der eigene"
                    + " Satz wirkt erst darueber.");
        }
        bericht.add(rechenprobe(werte, handelsProzent));
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    /**
     * Die Zeilen fuer die Antwort des Neuladens [Lehre pfad-braucht-neuladezeile]: je
     * geaendertem Wert genau eine Zeile "auftraege.schluessel: alt -> neu", in der
     * Reihenfolge der Pfade; leer, wenn alles gleich ist oder {@code alt == null}.
     */
    static List<String> neuladezeilen(Auftragswerte alt, Auftragswerte neu) {
        List<String> zeilen = new ArrayList<>();
        if (alt == null || neu == null) {
            return List.of();
        }
        nenne(zeilen, PFAD_AN, alt.an(), neu.an());
        nenne(zeilen, PFAD_GEBUEHR_PROZENT, alt.gebuehrProzent(), neu.gebuehrProzent());
        nenne(zeilen, PFAD_GEBUEHR_MINDESTENS, alt.gebuehrMindestens(),
                neu.gebuehrMindestens());
        nenne(zeilen, PFAD_BELOHNUNG_MINDESTENS, alt.belohnungMindestens(),
                neu.belohnungMindestens());
        nenne(zeilen, PFAD_LAUFZEIT, alt.laufzeitTage(), neu.laufzeitTage());
        nenne(zeilen, PFAD_HOECHSTENS_OFFEN, alt.hoechstensOffenJeSpieler(),
                neu.hoechstensOffenJeSpieler());
        nenne(zeilen, PFAD_ABNAHME, alt.abnahmeTage(), neu.abnahmeTage());
        nenne(zeilen, PFAD_HOECHSTENS_ANGENOMMEN, alt.hoechstensAngenommenJeSpieler(),
                neu.hoechstensAngenommenJeSpieler());
        nenne(zeilen, PFAD_FERTIG_FRIST, alt.fertigFristTage(), neu.fertigFristTage());
        return List.copyOf(zeilen);
    }

    private static void nenne(List<String> zeilen, String pfad, Object alt, Object neu) {
        if (!alt.equals(neu)) {
            zeilen.add(pfad + ": " + alt + " -> " + neu);
        }
    }

    /** Die Zeile im Zusammenhang - mit der kleinsten Belohnung als Rechenprobe. */
    static String rechenprobe(Auftragswerte w, int handelsProzent) {
        long b = w.belohnungMindestens();
        return "Auftragsbrett: " + (w.an() ? "an" : "AUS (" + PFAD_AN + ")") + ", Gebuehr "
                + w.gebuehrProzent() + " % (Handel " + handelsProzent + " %, die hoehere"
                + " gilt), mindestens " + w.gebuehrMindestens() + " Mark, Belohnung ab " + b
                + ", " + w.laufzeitTage() + " Tage offen, "
                + (w.hoechstensOffenJeSpieler() == 0 ? "kein Deckel"
                : "hoechstens " + w.hoechstensOffenJeSpieler() + " offen je Spieler")
                + (w.hoechstensAngenommenJeSpieler() == 0 ? ", Dienste ohne Annahmegrenze"
                : w.hoechstensAngenommenJeSpieler() == 1
                ? ", hoechstens 1 angenommener Dienst je Spieler"
                : ", hoechstens " + w.hoechstensAngenommenJeSpieler()
                + " angenommene Dienste je Spieler")
                + (w.fertigFristTage() == 0 ? ", ohne Fertig-Frist"
                : ", fertig binnen " + w.fertigFristTage() + " Tagen nach der Annahme")
                + " - Rechenprobe: der kleinste Auftrag kostet " + b + " + "
                + w.gebuehr(b, handelsProzent) + " Mark.";
    }
}
