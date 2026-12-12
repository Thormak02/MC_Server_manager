package de.freimarken.paper;

import de.freimarken.kern.Ehewerte;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Liest {@code heirat:} [11.12.2026, B39] - beim Start und bei jedem Neuladen. Ein falscher
 * Wert klagt, und es gilt die Vorgabe. Die beiden Gebuehren haben den Sprungschutz
 * ({@code heirat-trauung}, {@code heirat-scheidung}).
 */
final class Heiratliste {

    static final String PFAD = "heirat";
    static final String PFAD_AN = PFAD + ".an";
    static final String PFAD_ANTRAG = PFAD + ".antrag-minuten";
    static final String PFAD_VERLOBUNG = PFAD + ".verlobung-minuten";
    static final String PFAD_TRAUUNG = PFAD + ".trauung-gebuehr";
    static final String PFAD_ZAHLT = PFAD + ".trauung-zahlt";
    static final String PFAD_ANWESEND = PFAD + ".anwesend-bloecke";
    static final String PFAD_SCHEIDUNG = PFAD + ".scheidung-gebuehr";
    static final String PFAD_BEDENKZEIT = PFAD + ".bedenkzeit-stunden";
    static final String PFAD_BEITRITT = PFAD + ".partner-beitritt";
    /** Die Ansage an alle nach einer Trauung [41f]. */
    static final String PFAD_ANSAGE = PFAD + ".ansage";
    /** So nah am Pfarrer bestaetigt man die Trauung [41f]. */
    static final String PFAD_PFARRER = PFAD + ".pfarrer-bloecke";

    record Ergebnis(Ehewerte werte, List<String> klagen, List<String> bericht) {
    }

    private Heiratliste() {
    }

    static Ergebnis ausKonfiguration(ConfigurationSection wurzel) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        Ehewerte v = Ehewerte.VORGABE;
        Ehewerte werte = v;
        if (wurzel == null || !wurzel.contains(PFAD, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD, "die Vorgabe"));
        } else {
            boolean an = Jagdliste.janein(wurzel, PFAD_AN, v.an(), klagen, bericht);
            int antrag = Jagdliste.ganz(wurzel, PFAD_ANTRAG, v.antragMinuten(), 1,
                    Ehewerte.HOECHSTE_ANTRAGSMINUTEN, klagen, bericht);
            int verlobung = Jagdliste.ganz(wurzel, PFAD_VERLOBUNG, v.verlobungMinuten(), 1,
                    Ehewerte.HOECHSTE_VERLOBUNGSMINUTEN, klagen, bericht);
            long trauung = Wirtschaftsliste.betrag(wurzel, PFAD_TRAUUNG, "heirat-trauung",
                    v.trauungGebuehr(), Ehewerte.HOECHSTE_GEBUEHR, "Mark", klagen, bericht);
            Ehewerte.Zahler zahler = zahler(wurzel, v.zahler(), klagen, bericht);
            int anwesend = Jagdliste.ganz(wurzel, PFAD_ANWESEND, v.anwesendBloecke(), 0,
                    Ehewerte.HOECHSTER_ABSTAND, klagen, bericht);
            long scheidung = Wirtschaftsliste.betrag(wurzel, PFAD_SCHEIDUNG,
                    "heirat-scheidung", v.scheidungGebuehr(), Ehewerte.HOECHSTE_GEBUEHR,
                    "Mark", klagen, bericht);
            int bedenkzeit = Jagdliste.ganz(wurzel, PFAD_BEDENKZEIT, v.bedenkzeitStunden(), 0,
                    Ehewerte.HOECHSTE_BEDENKZEIT, klagen, bericht);
            boolean beitritt = Jagdliste.janein(wurzel, PFAD_BEITRITT, v.partnerBeitritt(),
                    klagen, bericht);
            boolean ansage = Jagdliste.janein(wurzel, PFAD_ANSAGE, v.ansage(), klagen, bericht);
            int pfarrer = Jagdliste.ganz(wurzel, PFAD_PFARRER, v.pfarrerBloecke(), 0,
                    Ehewerte.HOECHSTE_PFARRER_BLOECKE, klagen, bericht);
            werte = new Ehewerte(an, antrag, verlobung, trauung, zahler, anwesend, scheidung,
                    bedenkzeit, beitritt, ansage, pfarrer);
        }
        bericht.add("Heirat: " + (werte.an() ? "an" : "AUS (" + PFAD_AN + ")")
                + ", Antrag " + werte.antragMinuten() + " Min, Verlobung "
                + werte.verlobungMinuten() + " Min, Trauung " + werte.trauungGebuehr()
                + " Mark (" + werte.zahler().wort() + "), Partner "
                + (werte.anwesendBloecke() == 0 ? "nur online"
                : "hoechstens " + werte.anwesendBloecke() + " Bloecke entfernt")
                + ", Scheidung " + werte.scheidungGebuehr() + " Mark nach "
                + werte.bedenkzeitStunden() + " Std. Bedenkzeit, Hinweis beim Beitritt "
                + (werte.partnerBeitritt() ? "an" : "aus") + ", Trauung bestaetigen "
                + (werte.pfarrerBloecke() == 0 ? "ueberall"
                : "hoechstens " + werte.pfarrerBloecke() + " Bloecke vom Pfarrer")
                + ", Ansage an alle " + (werte.ansage() ? "an" : "aus") + ".");
        return new Ergebnis(werte, List.copyOf(klagen), List.copyOf(bericht));
    }

    private static Ehewerte.Zahler zahler(ConfigurationSection wurzel, Ehewerte.Zahler vorgabe,
                                          List<String> klagen, List<String> bericht) {
        if (!wurzel.contains(PFAD_ZAHLT, true)) {
            bericht.add(Wirtschaftsliste.fehltText(PFAD_ZAHLT, vorgabe.wort()));
            return vorgabe;
        }
        Object roh = wurzel.get(PFAD_ZAHLT);
        Ehewerte.Zahler z = roh instanceof String s
                ? Ehewerte.Zahler.von(s.trim().toLowerCase(Locale.ROOT)) : null;
        if (z == null) {
            klagen.add(PFAD_ZAHLT + " ist " + Wirtschaftsliste.wieGetippt(roh) + " - erlaubt"
                    + " sind teilen, antragsteller und annehmender. Es gilt " + vorgabe.wort()
                    + ".");
            return vorgabe;
        }
        return z;
    }

    /** Je geaendertem Wert eine Zeile fuer die Neulade-Antwort. */
    static List<String> neuladezeilen(Ehewerte alt, Ehewerte neu) {
        if (alt == null || neu == null) {
            return List.of();
        }
        List<String> zeilen = new ArrayList<>();
        nenne(zeilen, PFAD_AN, alt.an(), neu.an());
        nenne(zeilen, PFAD_ANTRAG, alt.antragMinuten(), neu.antragMinuten());
        nenne(zeilen, PFAD_VERLOBUNG, alt.verlobungMinuten(), neu.verlobungMinuten());
        nenne(zeilen, PFAD_TRAUUNG, alt.trauungGebuehr(), neu.trauungGebuehr());
        nenne(zeilen, PFAD_ZAHLT, alt.zahler().wort(), neu.zahler().wort());
        nenne(zeilen, PFAD_ANWESEND, alt.anwesendBloecke(), neu.anwesendBloecke());
        nenne(zeilen, PFAD_SCHEIDUNG, alt.scheidungGebuehr(), neu.scheidungGebuehr());
        nenne(zeilen, PFAD_BEDENKZEIT, alt.bedenkzeitStunden(), neu.bedenkzeitStunden());
        nenne(zeilen, PFAD_BEITRITT, alt.partnerBeitritt(), neu.partnerBeitritt());
        nenne(zeilen, PFAD_ANSAGE, alt.ansage(), neu.ansage());
        nenne(zeilen, PFAD_PFARRER, alt.pfarrerBloecke(), neu.pfarrerBloecke());
        return List.copyOf(zeilen);
    }

    private static void nenne(List<String> zeilen, String pfad, Object alt, Object neu) {
        if (!alt.equals(neu)) {
            zeilen.add(pfad + ": " + alt + " -> " + neu);
        }
    }
}
