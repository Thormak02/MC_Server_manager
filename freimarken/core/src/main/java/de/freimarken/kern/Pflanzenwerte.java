package de.freimarken.kern;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * DIE PFLANZEN DES FARMSCHUTZES [13.12.2026, R49 Plan 2.5/2.6, Bahn E] - die Werte aus
 * {@code farmschutz.pflanzen}, ohne Bukkit.
 *
 * <p>Der Kern kennt nur NAMEN: Welche Blockart oder welches Sammelwort hinter
 * {@code sugar_cane} oder {@code crops} steht, loest die {@code Pflanzenwache} auf; ein
 * Name, den Minecraft nicht kennt, klagt dort mit Pfad. Hier wird gelesen, begrenzt und
 * beklagt, was ohne Server pruefbar ist: Zahlen ausserhalb ihrer Grenzen, Namen ohne
 * Kleinbuchstaben-Form, ein Abschnitt, der keine Liste ist.
 *
 * <p>Welche REGELN gelten (Kolben, Wasser, Spender ...), steht nicht hier, sondern in
 * {@code farmschutz.regeln} und {@code farmschutz.welten} - die eine Weltform des
 * Farmschutzes.
 *
 * @param arten                 die geschuetzten Pflanzen (Blocknamen oder Sammelwoerter)
 * @param spenderGegenstaende   was ein Spender nicht an Pflanzen ausgeben darf (Knochenmehl)
 * @param stockGegenstaende     was ein Spender nicht am Bienenstock benutzen darf
 * @param handspurTicks         wie lange eine Spielerhandlung den Nachbruch deckt
 * @param handspurHoehe         wie weit ueber und unter der Handlung (Bloecke)
 * @param handspurWeite         wie weit seitlich (Bloecke), ab Werk 0 = nur die Saeule
 * @param handspurChorusWeite   seitlich beim Chorus (ganze Baeume fallen)
 * @param bauhinweisMinuten     wie oft derselbe Spieler den Bauhinweis lesen darf
 * @param bauhinweisBloecke     welche Maschinen den Bauhinweis ausloesen
 * @param bauhinweisAbstand     wie nah an einer Pflanze (Bloecke)
 */
public record Pflanzenwerte(Set<String> arten, Set<String> spenderGegenstaende,
        Set<String> stockGegenstaende, int handspurTicks, int handspurHoehe,
        int handspurWeite, int handspurChorusWeite, int bauhinweisMinuten,
        Set<String> bauhinweisBloecke, int bauhinweisAbstand) {

    /** Der Pfad des Abschnitts in der config.yml - fuer Klagen. */
    public static final String PFAD = "farmschutz.pflanzen";

    /** Die Grenzen der Zahlen. */
    public static final int TICKS_MAX = 1200;
    public static final int HOEHE_MAX = 64;
    public static final int WEITE_MAX = 4;
    public static final int CHORUS_WEITE_MAX = 32;
    public static final int MINUTEN_MAX = 1440;
    public static final int ABSTAND_MAX = 4;

    private static final String NAME = "[a-z0-9_]+";

    public Pflanzenwerte {
        arten = Set.copyOf(arten);
        spenderGegenstaende = Set.copyOf(spenderGegenstaende);
        stockGegenstaende = Set.copyOf(stockGegenstaende);
        bauhinweisBloecke = Set.copyOf(bauhinweisBloecke);
    }

    /**
     * Ohne Datei: NICHTS ist geschuetzt. Die ausgelieferte config.yml traegt die Liste;
     * fehlt der Abschnitt, nennt ihn der Vorgabeabgleich - hier kein zweiter Hinweis.
     */
    public static final Pflanzenwerte VORGABE = new Pflanzenwerte(Set.of(), Set.of(),
            Set.of(), 60, 32, 0, 8, 30, Set.of(), 2);

    /** Was die Datei sagt, was daran falsch war, und die Berichtzeilen fuer den Start. */
    public record Ergebnis(Pflanzenwerte werte, List<String> klagen, List<String> bericht) {
        public Ergebnis {
            klagen = List.copyOf(klagen);
            bericht = List.copyOf(bericht);
        }
    }

    /**
     * Liest {@code farmschutz.pflanzen} aus einfachen Maps und Listen.
     *
     * @param abschnitt der Inhalt von {@code farmschutz.pflanzen}; {@code null} = fehlt
     */
    public static Ergebnis lies(Map<String, Object> abschnitt) {
        List<String> klagen = new ArrayList<>();
        List<String> bericht = new ArrayList<>();
        if (abschnitt == null) {
            bericht.add("Farmschutz Pflanzen: kein Abschnitt " + PFAD + " - nichts ist"
                    + " geschuetzt.");
            return new Ergebnis(VORGABE, klagen, bericht);
        }
        Set<String> arten = namen(abschnitt.get("arten"), PFAD + ".arten", klagen);
        Set<String> spender = namen(abschnitt.get("spender-gegenstaende"),
                PFAD + ".spender-gegenstaende", klagen);
        Set<String> stock = namen(abschnitt.get("stock-gegenstaende"),
                PFAD + ".stock-gegenstaende", klagen);
        Set<String> bau = namen(abschnitt.get("bauhinweis-bloecke"),
                PFAD + ".bauhinweis-bloecke", klagen);
        Object spur = abschnitt.get("handspur");
        Map<String, Object> hs = null;
        if (spur != null) {
            hs = map(spur);
            if (hs == null) {
                klagen.add(PFAD + ".handspur ist kein Abschnitt - es gelten die Vorgaben.");
            }
        }
        int ticks = zahl(hs, "ticks", 60, 1, TICKS_MAX, PFAD + ".handspur.ticks", klagen);
        int hoehe = zahl(hs, "hoehe", 32, 0, HOEHE_MAX, PFAD + ".handspur.hoehe", klagen);
        int weite = zahl(hs, "weite", 0, 0, WEITE_MAX, PFAD + ".handspur.weite", klagen);
        int chorus = zahl(hs, "chorus-weite", 8, 0, CHORUS_WEITE_MAX,
                PFAD + ".handspur.chorus-weite", klagen);
        int minuten = zahl(abschnitt, "bauhinweis-minuten", 30, 1, MINUTEN_MAX,
                PFAD + ".bauhinweis-minuten", klagen);
        int abstand = zahl(abschnitt, "bauhinweis-abstand", 2, 1, ABSTAND_MAX,
                PFAD + ".bauhinweis-abstand", klagen);
        Pflanzenwerte werte = new Pflanzenwerte(arten, spender, stock, ticks, hoehe, weite,
                chorus, minuten, bau, abstand);
        bericht.add("Farmschutz Pflanzen: " + arten.size() + " Arten, Handspur " + ticks
                + " Ticks / " + hoehe + " Bloecke hoch, Bauhinweis alle " + minuten
                + " Minuten.");
        return new Ergebnis(werte, klagen, bericht);
    }

    private static Set<String> namen(Object roh, String pfad, List<String> klagen) {
        Set<String> raus = new LinkedHashSet<>();
        if (roh == null) {
            return raus;
        }
        if (!(roh instanceof List<?> liste)) {
            klagen.add(pfad + " ist keine Liste - sie bleibt leer.");
            return raus;
        }
        for (Object eintrag : liste) {
            String name = eintrag == null ? "" : String.valueOf(eintrag).trim()
                    .toLowerCase(Locale.ROOT);
            if (name.matches(NAME)) {
                raus.add(name);
            } else {
                klagen.add(pfad + ": \"" + (eintrag == null ? "" : eintrag) + "\" ist kein"
                        + " Name aus Kleinbuchstaben, Ziffern und _ - er faellt weg.");
            }
        }
        return raus;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object roh) {
        return roh instanceof Map<?, ?> m ? (Map<String, Object>) m : null;
    }

    private static int zahl(Map<String, Object> m, String schluessel, int vorgabe, int min,
            int max, String pfad, List<String> klagen) {
        Object roh = m == null ? null : m.get(schluessel);
        if (roh == null) {
            return vorgabe;
        }
        if (roh instanceof Number n && n.doubleValue() == Math.rint(n.doubleValue())) {
            long wert = n.longValue();
            if (wert >= min && wert <= max) {
                return (int) wert;
            }
            klagen.add(pfad + " ist " + wert + " - erlaubt sind " + min + " bis " + max
                    + ". Es gilt " + vorgabe + ".");
            return vorgabe;
        }
        klagen.add(pfad + " ist \"" + roh + "\" - erwartet wird eine ganze Zahl von " + min
                + " bis " + max + ". Es gilt " + vorgabe + ".");
        return vorgabe;
    }

    /** Wie weit seitlich die Handspur trifft: Chorus ganze Baeume, Kakao mindestens 1. */
    public int spurWeite(boolean chorusNah, boolean kakaoNah) {
        int w = handspurWeite;
        if (kakaoNah) {
            w = Math.max(w, 1);
        }
        if (chorusNah) {
            w = Math.max(w, handspurChorusWeite);
        }
        return w;
    }
}
