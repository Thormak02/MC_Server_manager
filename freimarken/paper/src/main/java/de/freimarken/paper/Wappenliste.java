package de.freimarken.paper;

import de.freimarken.kern.Wappen;
import de.freimarken.kern.Wappenwerte;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Der Leser des Abschnitts {@code wappen:} [08.12.2026, E6, J6] - beim Start und bei jedem
 * Neuladen (uebernimmBahnA). Alle Preise Goldmark, kein Sprungschutz.
 *
 * <p>{@code welt}, {@code rolle} und {@code tafel} sind Bauseite (Installer aus
 * config-altfurt.yml) und werden hier nicht gelesen: Die Wappenrolle bedient der
 * Wappenmeister (Figur, menue wappenrolle). {@code stadt.*} gilt erst mit dem Stadtwappen.
 *
 * <p>Ein Wert ausserhalb seines Bereichs ergibt eine Klage, und es gilt die Vorgabe.
 */
final class Wappenliste {

    static final String PFAD = "wappen";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_EINTRAGEN = PFAD + ".eintragen";
    static final String PFAD_AENDERN = PFAD + ".aendern";
    static final String PFAD_GEWOEHNLICH = PFAD + ".gewoehnlich-bis";
    static final String PFAD_HOECHSTENS = PFAD + ".hoechstens-zeichen";
    static final String PFAD_PRUNK = PFAD + ".prunk-je-ebene";
    static final String PFAD_BANNER = PFAD + ".banner-stueck";
    static final String PFAD_STADT_EINTRAGEN = PFAD + ".stadt.eintragen";
    static final String PFAD_STADT_AENDERN = PFAD + ".stadt.aendern";
    /** Das Wappen auf einen Schild beim Ruestungsschmied [A18]. */
    static final String PFAD_SCHILD = PFAD + ".schildwappen";

    record Ergebnis(Wappenwerte werte, List<String> klagen, List<String> bericht) {
    }

    private Wappenliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Wappenwerte v = Wappenwerte.VORGABE;
        Wappenwerte werte = v;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe"));
        } else {
            int bis = (int) Wappenwerte.PREIS_BIS;
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            int eintragen = Jagdliste.ganz(wurzel, PFAD_EINTRAGEN, (int) v.eintragen(), 0, bis,
                    klagen, bericht);
            int aendern = Jagdliste.ganz(wurzel, PFAD_AENDERN, (int) v.aendern(), 0, bis,
                    klagen, bericht);
            int hoechstens = Jagdliste.ganz(wurzel, PFAD_HOECHSTENS, v.hoechstensZeichen(), 1,
                    Wappen.HOECHSTE_ZEICHEN, klagen, bericht);
            int gewoehnlich = Jagdliste.ganz(wurzel, PFAD_GEWOEHNLICH,
                    Math.min(v.gewoehnlichBis(), hoechstens), 1, hoechstens, klagen, bericht);
            int prunk = Jagdliste.ganz(wurzel, PFAD_PRUNK, (int) v.prunkJeEbene(), 0, bis,
                    klagen, bericht);
            int banner = Jagdliste.ganz(wurzel, PFAD_BANNER, (int) v.bannerStueck(), 0, bis,
                    klagen, bericht);
            int stadtEintragen = Jagdliste.ganz(wurzel, PFAD_STADT_EINTRAGEN,
                    (int) v.stadtEintragen(), 0, bis, klagen, bericht);
            int stadtAendern = Jagdliste.ganz(wurzel, PFAD_STADT_AENDERN,
                    (int) v.stadtAendern(), 0, bis, klagen, bericht);
            int schild = Jagdliste.ganz(wurzel, PFAD_SCHILD, (int) v.schildwappen(), 0, bis,
                    klagen, bericht);
            werte = new Wappenwerte(an, eintragen, aendern, gewoehnlich, hoechstens, prunk,
                    banner, stadtEintragen, stadtAendern, schild);
        }
        bericht.add(rechenprobe(werte));
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    /**
     * Die Zeilen fuer die Antwort des Neuladens [09.12.2026, A4 Block 0, Lehre
     * pfad-braucht-neuladezeile]: je geaendertem Wert genau eine Zeile
     * "wappen.schluessel: alt -> neu", in der Reihenfolge der Pfade; leer, wenn alles gleich
     * ist. Ohne sie wechselte ein Preis beim Neuladen stumm. {@code alt == null} (vor dem
     * Start) ergibt keine Zeile.
     */
    static List<String> neuladezeilen(Wappenwerte alt, Wappenwerte neu) {
        List<String> zeilen = new ArrayList<>();
        if (alt == null || neu == null) {
            return List.of();
        }
        nenne(zeilen, PFAD_AN, alt.an(), neu.an());
        nenne(zeilen, PFAD_EINTRAGEN, alt.eintragen(), neu.eintragen());
        nenne(zeilen, PFAD_AENDERN, alt.aendern(), neu.aendern());
        nenne(zeilen, PFAD_GEWOEHNLICH, alt.gewoehnlichBis(), neu.gewoehnlichBis());
        nenne(zeilen, PFAD_HOECHSTENS, alt.hoechstensZeichen(), neu.hoechstensZeichen());
        nenne(zeilen, PFAD_PRUNK, alt.prunkJeEbene(), neu.prunkJeEbene());
        nenne(zeilen, PFAD_BANNER, alt.bannerStueck(), neu.bannerStueck());
        nenne(zeilen, PFAD_STADT_EINTRAGEN, alt.stadtEintragen(), neu.stadtEintragen());
        nenne(zeilen, PFAD_STADT_AENDERN, alt.stadtAendern(), neu.stadtAendern());
        nenne(zeilen, PFAD_SCHILD, alt.schildwappen(), neu.schildwappen());
        return List.copyOf(zeilen);
    }

    private static void nenne(List<String> zeilen, String pfad, Object alt, Object neu) {
        if (!alt.equals(neu)) {
            zeilen.add(pfad + ": " + alt + " -> " + neu);
        }
    }

    /** Die Zeile im Zusammenhang - mit dem teuersten Wappen als Rechenprobe. */
    static String rechenprobe(Wappenwerte w) {
        long teuerstes = w.eintragen()
                + w.prunkJeEbene() * (w.hoechstensZeichen() - w.gewoehnlichBis());
        return "Wappenrolle: " + (w.an() ? "an" : "AUS (" + PFAD_AN + ")") + ", Eintragen "
                + w.eintragen() + " Goldmark, Aendern " + w.aendern() + ", bis "
                + w.gewoehnlichBis() + " Zeichen gewoehnlich, hoechstens "
                + w.hoechstensZeichen() + ", Prunk je Ebene " + w.prunkJeEbene()
                + ", Banner " + w.bannerStueck() + " - Rechenprobe: das teuerste Wappen kostet "
                + teuerstes + " Goldmark.";
    }
}
