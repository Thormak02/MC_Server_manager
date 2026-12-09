package de.freimarken.kern;

import java.util.List;

/**
 * Die Berufsstufen [08.12.2026, E2, J1] aus {@code berufsstufen:} der config.yml - Teil der
 * {@link Wirtschaftswerte}. {@code /freimarken neuladen} uebernimmt sie; ein neuer Preis gilt
 * fuer den NAECHSTEN Kauf, ein neuer Lohnzuschlag sofort fuer jede gekaufte Stufe.
 *
 * <p>Je GRUNDBERUF gibt es dieselben Stufen, nur der Reihe nach. Der Zuschlag ist der GESAMTE
 * der erreichten Stufe (5, 10, 15 - nicht addiert) und gilt auch fuer die Spezialisierung des
 * Grundberufs. Die Liste kennt keinen Namen: Name ist ein Sprachschluessel, Nummer ist Stelle.
 *
 * @param an     ob Stufen gekauft werden koennen; aus heisst: kein Kauf, der Zuschlag
 *               gekaufter Stufen bleibt
 * @param stufen die Stufen ab 1, lueckenlos, Zuschlag steigend
 * @param faehigkeiten die Faehigkeiten je Grundberuf und Stufe [J2]
 */
public record Berufsstufenwerte(boolean an, List<Stufe> stufen, Faehigkeitswerte faehigkeiten) {

    public static final String PFAD_AN = "berufsstufen.an";
    public static final String PFAD_STUFEN = "berufsstufen.stufen";

    /** Hoechster Preis einer Stufe. */
    public static final long HOECHSTER_PREIS = 100_000_000L;
    /** Hoechster Zuschlag einer Stufe in Prozent. */
    public static final int HOECHSTER_ZUSCHLAG = 100;
    /** Hoechstens so viele Stufen - die Spalte ist ein TINYINT. */
    public static final int HOECHSTE_STUFE = 9;

    /** Eine Stufe: Nummer ab 1, Name (Sprachschluessel), Preis in Mark, Lohnzuschlag. */
    public record Stufe(int nummer, String name, long preis, int lohnProzent) {
        public Stufe {
            if (nummer < 1 || nummer > HOECHSTE_STUFE || name == null || name.isBlank()
                    || preis < 0L || preis > HOECHSTER_PREIS || lohnProzent < 0
                    || lohnProzent > HOECHSTER_ZUSCHLAG) {
                throw new IllegalArgumentException("Unbrauchbare Berufsstufe " + nummer
                        + " " + name + " " + preis + " " + lohnProzent);
            }
        }
    }

    /** Die Vorgabe - so steht es in der ausgelieferten config.yml. */
    public static final Berufsstufenwerte VORGABE = new Berufsstufenwerte(true, List.of(
            new Stufe(1, "geselle", 25_000L, 5),
            new Stufe(2, "meister", 60_000L, 10),
            new Stufe(3, "altmeister", 120_000L, 15)), Faehigkeitswerte.VORGABE);

    /** Ohne eigene Faehigkeiten - es gilt deren Vorgabe. */
    public Berufsstufenwerte(boolean an, List<Stufe> stufen) {
        this(an, stufen, Faehigkeitswerte.VORGABE);
    }

    public Berufsstufenwerte {
        if (stufen == null || faehigkeiten == null) {
            throw new IllegalArgumentException("Ohne Stufenliste - keine Stufen heisst [];"
                    + " ohne Faehigkeiten heisst Faehigkeitswerte.VORGABE");
        }
        stufen = List.copyOf(stufen);
        int vorher = 0;
        for (int i = 0; i < stufen.size(); i++) {
            Stufe s = stufen.get(i);
            if (s.nummer() != i + 1) {
                throw new IllegalArgumentException("Berufsstufen nicht lueckenlos ab 1: "
                        + s.nummer() + " an Stelle " + (i + 1));
            }
            if (s.lohnProzent() < vorher) {
                throw new IllegalArgumentException("Lohnzuschlag faellt bei Stufe "
                        + s.nummer());
            }
            vorher = s.lohnProzent();
        }
    }

    /** Der Pfad des Preises einer Stufe - fest, damit der Sprungschutz ihn kennt. */
    public static String pfadPreis(int nummer) {
        return PFAD_STUFEN + "." + nummer + ".preis";
    }

    /** Der Pfad des Lohnzuschlags einer Stufe. */
    public static String pfadLohn(int nummer) {
        return PFAD_STUFEN + "." + nummer + ".lohn-prozent";
    }

    /** Der Pfad des Namens einer Stufe. */
    public static String pfadName(int nummer) {
        return PFAD_STUFEN + "." + nummer + ".name";
    }

    /** Die hoechste Stufe - 0, wenn es keine gibt. */
    public int hoechste() {
        return stufen.size();
    }

    /** Die Stufe mit dieser Nummer - oder {@code null}. */
    public Stufe stufe(int nummer) {
        return nummer >= 1 && nummer <= stufen.size() ? stufen.get(nummer - 1) : null;
    }

    /**
     * Der Lohnzuschlag einer erreichten Stufe in Prozent. 0 fuer Stufe 0. Steht eine
     * gekaufte Stufe nicht mehr in der Datei (Liste gekuerzt), gilt die hoechste, die noch
     * steht - gekauft bleibt gekauft, aber nie mehr als die Datei hergibt.
     */
    public int lohnProzent(int erreicht) {
        if (erreicht <= 0 || stufen.isEmpty()) {
            return 0;
        }
        return stufen.get(Math.min(erreicht, stufen.size()) - 1).lohnProzent();
    }
}
