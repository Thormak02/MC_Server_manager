package de.freimarken.paper;

import de.freimarken.kern.Schmiedebuch;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongFunction;

/**
 * Die Seiten des Schmiedmenues an den drei Schmied-Figuren [07.12.2026, O1] - rein, ohne
 * Server. Die Lage gibt {@link SchmiedBefehle#lage} herein; jede Seite laeuft so durch eine
 * Probe.
 *
 * <p><b>Ja tippt den vorhandenen Befehl</b> {@code schmied reparieren bestaetigen}: dasselbe
 * gemerkte Angebot, derselbe Fingerabdruck, derselbe Reichweiten-Riegel wie im Chat. Das
 * Menue bucht nie selbst.
 */
final class Schmiedmenue {

    static final String START = "start";
    static final String JA_REPARATUR = "ja-reparatur";
    static final String JA_ZAEHLER = "ja-zaehler";

    static final int FACH_STUECK = 4;
    static final int FACH_REPARIEREN = 20;
    static final int FACH_ZAEHLER = 22;
    static final int FACH_EXTRA = 24;
    static final int FACH_EXTRA2 = 25;
    static final int FACH_SCHLIESSEN = 31;
    static final int FACH_JA = 11;
    static final int FACH_NEIN = 15;

    // Die Seiten aus O1b [07.12.2026]. Ein Seitenname traegt seinen Zustand selbst
    // ("ja-zier:wild:gold"): Muster- und Materialnamen sind Woerter aus a-z und _ - ein
    // Doppelpunkt kommt darin nicht vor. Was mit "ja-" beginnt, merkt das Angebot.
    static final String GRAVUR_FARBE = "gravur-farbe";
    static final String GRAVUR_TEXT = "gravur-text:";
    static final String MUSTER = "muster:";
    static final String MATERIAL = "zier-material:";
    static final String JA_FREI = "ja-frei:";
    static final String JA_ZIER = "ja-zier:";
    static final String JA_ZIER_WEG = "ja-zier-weg";
    static final String JA_GRAVUR_WEG = "ja-gravur-weg";

    // Spezialwerkzeuge [08.12.2026, E3, J5a] - nur beim Werkzeugschmied.
    /** Die Gruppe, deren Schmied die Spezialwerkzeuge fuehrt. */
    static final String WERKZEUGGRUPPE = "werkzeug";
    static final String WERKZEUGE = "werkzeuge";
    static final String JA_WKAUF = "ja-wkauf:";
    static final String JA_WERSATZ = "ja-wersatz:";
    static final String JA_WREP = "ja-wrep:";

    /**
     * Ein Spezialwerkzeug, wie dieser Spieler es sieht.
     *
     * @param art       der Schluessel der Art
     * @param preis     Kaufpreis, ersatz und reparatur fertig geschrieben; reparatur leer =
     *                  nichts abgenutzt
     */
    record Werkzeug(String art, String name, String text, String aussehen, boolean gekauft,
                    String preis, String ersatz, String reparatur, int abnutzung,
                    int haltbarkeit) {
    }

    /** Die Faecher innerhalb des Rahmens einer 6-zeiligen Seite - 4 x 7 = 28. */
    static final List<Integer> INNEN = innen();
    static final int FACH_ZURUECK = 48;
    static final int FACH_START = 49;
    static final int FACH_VOR = 50;

    /** Was ein Spieler an einem Muster tun kann. */
    enum Musterstand {
        /** Frei oder freigeschaltet - Klick fuehrt zum Material. */
        FREI,
        /** Freischaltbar - Klick fuehrt zur Bestaetigung mit Preis und Waehrung. */
        KAUFBAR,
        /** Nur fuer Mitglieder, und er ist eines - Klick fuehrt zum Material. */
        MITGLIED,
        /** Nur fuer Mitglieder, und er ist keines - grau. */
        GESPERRT
    }

    /**
     * Ein Muster, wie dieser Spieler es sieht.
     *
     * @param preis   der Preis in seiner Waehrung, fertig geschrieben (nur KAUFBAR)
     * @param vorlage der Gegenstand des Knopfes
     */
    record Muster(String name, Musterstand stand, String preis, String vorlage) {
    }

    /** Ein Material, das der Spieler dabei hat ({@code vorrat}), mit seinem Aufpreis. */
    record Material(String name, String gegenstand, String aufpreis, int vorrat) {
    }

    /** Eine Gravurfarbe mit dem Preis des Gravierens in ihr. */
    record Farbe(String name, String preis) {
    }

    /** Der Farbstoff je benannter Farbe - nur der Knopf, die Farbe selbst kommt aus der Datei. */
    private static final java.util.Map<String, String> FARBSTOFF = java.util.Map.ofEntries(
            java.util.Map.entry("black", "black_dye"),
            java.util.Map.entry("dark_blue", "blue_dye"),
            java.util.Map.entry("dark_green", "green_dye"),
            java.util.Map.entry("dark_aqua", "cyan_dye"),
            java.util.Map.entry("dark_red", "red_dye"),
            java.util.Map.entry("dark_purple", "purple_dye"),
            java.util.Map.entry("gold", "orange_dye"),
            java.util.Map.entry("gray", "light_gray_dye"),
            java.util.Map.entry("dark_gray", "gray_dye"),
            java.util.Map.entry("blue", "light_blue_dye"),
            java.util.Map.entry("green", "lime_dye"),
            java.util.Map.entry("aqua", "light_blue_dye"),
            java.util.Map.entry("red", "red_dye"),
            java.util.Map.entry("light_purple", "magenta_dye"),
            java.util.Map.entry("yellow", "yellow_dye"),
            java.util.Map.entry("white", "white_dye"));

    /**
     * Was der Schmied ueber den Spieler weiss.
     *
     * @param verweis {@code null} = dieser Schmied ist zustaendig; leer = niemand; sonst der
     *                Name des zustaendigen Schmieds
     * @param wappen  der Knopf Schildwappen [A18] - nur beim Ruestungsschmied, sonst null
     */
    record Lage(String gruppe, String name, Schmiedebuch.Stueck stueck, String verweis,
                Schmiedebuch.Ergebnis reparatur, Schmiedebuch.Ergebnis zaehler,
                boolean gravierbar, boolean graviert, boolean verziert, String arten,
                Menuetafel.Eintrag wappen) {

        /** Die Form ohne Schildwappen-Knopf. */
        Lage(String gruppe, String name, Schmiedebuch.Stueck stueck, String verweis,
             Schmiedebuch.Ergebnis reparatur, Schmiedebuch.Ergebnis zaehler,
             boolean gravierbar, boolean graviert, boolean verziert, String arten) {
            this(gruppe, name, stueck, verweis, reparatur, zaehler, gravierbar, graviert,
                    verziert, arten, null);
        }
    }

    private Schmiedmenue() {
    }

    /** Die Seite {@code seite} - eine unbekannte oder nicht mehr gueltige ist die Startseite. */
    static Menuetafel seite(Lage lage, String seite, LongFunction<String> betrag) {
        if (JA_REPARATUR.equals(seite) && kannReparieren(lage)) {
            return ja(lage, "schmied reparieren " + SchmiedBefehle.BESTAETIGEN,
                    lage.reparatur().preis(), betrag);
        }
        if (JA_ZAEHLER.equals(seite) && gut(lage.zaehler()) && hatStueck(lage)) {
            return ja(lage, "schmied zaehler " + SchmiedBefehle.BESTAETIGEN,
                    lage.zaehler().preis(), betrag);
        }
        return start(lage, betrag);
    }

    static boolean kannReparieren(Lage lage) {
        return hatStueck(lage) && lage.verweis() == null && gut(lage.reparatur());
    }

    private static boolean hatStueck(Lage lage) {
        return lage.stueck() != null && lage.stueck().art() != null;
    }

    private static boolean gut(Schmiedebuch.Ergebnis e) {
        return e != null && e.bescheid() == Schmiedebuch.Bescheid.GUT;
    }

    private static Einsatz titel(Lage lage) {
        return Einsatz.von("name", lage.name());
    }

    private static Menuetafel start(Lage lage, LongFunction<String> betrag) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(new Menuetafel.Eintrag(FACH_SCHLIESSEN, MenueSatz.ORT_SCHLIESSEN_NAME,
                MenueSatz.ORT_SCHLIESSEN_ERKLAERUNG, "barrier",
                new Menuetafel.Ziel.Schliessen(), Einsatz.keine()));
        if (WERKZEUGGRUPPE.equals(lage.gruppe())) {
            e.add(new Menuetafel.Eintrag(FACH_EXTRA, SchmiedSatz.MENUE_WERKZEUGE_NAME,
                    SchmiedSatz.MENUE_WERKZEUGE_ERKLAERUNG, "spyglass",
                    new Menuetafel.Ziel.Seite(WERKZEUGE), Einsatz.keine()));
        }
        if (lage.wappen() != null) {
            // Das Schildwappen [A18]: auch mit leerer Hand - dann grau mit Grund.
            e.add(lage.wappen());
        }
        if (!hatStueck(lage)) {
            e.add(new Menuetafel.Eintrag(FACH_STUECK, SchmiedSatz.MENUE_LEER_NAME,
                    SchmiedSatz.MENUE_LEER_ERKLAERUNG, "anvil", new Menuetafel.Ziel.Nichts(),
                    Einsatz.von("arten", lage.arten())));
            return new Menuetafel(SchmiedSatz.MENUE_TITEL, 4, e, titel(lage));
        }
        Schmiedebuch.Stueck s = lage.stueck();
        e.add(new Menuetafel.Eintrag(FACH_STUECK, SchmiedSatz.MENUE_STUECK_NAME,
                SchmiedSatz.MENUE_STUECK_ERKLAERUNG, "anvil", new Menuetafel.Ziel.Nichts(),
                Einsatz.von("art", s.art()).mit("schaden", s.schaden())
                        .mit("hoechst", s.hoechst()).mit("zaehler", s.zaehler())));
        if (lage.verweis() != null) {
            e.add(new Menuetafel.Eintrag(FACH_REPARIEREN, lage.verweis().isEmpty()
                    ? SchmiedSatz.MENUE_NIEMAND_NAME : SchmiedSatz.MENUE_VERWEIS_NAME,
                    SchmiedSatz.MENUE_VERWEIS_ERKLAERUNG, "gray_dye",
                    new Menuetafel.Ziel.Nichts(), Einsatz.von("name", lage.verweis())));
        } else if (gut(lage.reparatur())) {
            String preis = betrag.apply(lage.reparatur().preis());
            e.add(new Menuetafel.Eintrag(FACH_REPARIEREN, SchmiedSatz.MENUE_REPARIEREN_NAME,
                    SchmiedSatz.MENUE_REPARIEREN_ERKLAERUNG, "anvil",
                    new Menuetafel.Ziel.Seite(JA_REPARATUR), Einsatz.von("preis", preis)));
        } else if (s.werkzeug() && WERKZEUGGRUPPE.equals(lage.gruppe())) {
            // Ein Spezialwerkzeug repariert der Werkzeugschmied auf seiner eigenen Seite.
            e.add(new Menuetafel.Eintrag(FACH_REPARIEREN, SchmiedSatz.MENUE_WERKZEUGE_NAME,
                    SchmiedSatz.MENUE_WERKZEUGE_ERKLAERUNG, "anvil",
                    new Menuetafel.Ziel.Seite(WERKZEUGE), Einsatz.keine()));
        } else {
            // Grau, aber anklickbar: Der Befehl ohne "bestaetigen" sagt im Chat, WARUM.
            e.add(new Menuetafel.Eintrag(FACH_REPARIEREN, SchmiedSatz.MENUE_REPARIEREN_NICHT,
                    SchmiedSatz.MENUE_NICHT_ERKLAERUNG, "gray_dye",
                    new Menuetafel.Ziel.Befehl("schmied reparieren"), Einsatz.keine()));
        }
        if (gut(lage.zaehler())) {
            String preis = betrag.apply(lage.zaehler().preis());
            e.add(new Menuetafel.Eintrag(FACH_ZAEHLER, SchmiedSatz.MENUE_ZAEHLER_NAME,
                    SchmiedSatz.MENUE_ZAEHLER_ERKLAERUNG, "experience_bottle",
                    new Menuetafel.Ziel.Seite(JA_ZAEHLER),
                    Einsatz.von("preis", preis).mit("zaehler", s.zaehler())));
        } else {
            e.add(new Menuetafel.Eintrag(FACH_ZAEHLER, SchmiedSatz.MENUE_ZAEHLER_NICHT,
                    SchmiedSatz.MENUE_NICHT_ERKLAERUNG, "gray_dye",
                    new Menuetafel.Ziel.Befehl("schmied zaehler"), Einsatz.keine()));
        }
        if ("waffen".equals(lage.gruppe())) {
            if (lage.gravierbar()) {
                e.add(new Menuetafel.Eintrag(FACH_EXTRA, SchmiedSatz.MENUE_GRAVIEREN_NAME,
                        SchmiedSatz.MENUE_GRAVIEREN_ERKLAERUNG, "name_tag",
                        new Menuetafel.Ziel.Seite(GRAVUR_FARBE), Einsatz.keine()));
            }
            if (lage.graviert()) {
                e.add(new Menuetafel.Eintrag(FACH_EXTRA2, SchmiedSatz.MENUE_GRAVUR_WEG_NAME,
                        SchmiedSatz.MENUE_GRAVUR_WEG_ERKLAERUNG, "paper",
                        new Menuetafel.Ziel.Seite(JA_GRAVUR_WEG), Einsatz.keine()));
            }
        }
        if ("ruestung".equals(lage.gruppe())) {
            e.add(new Menuetafel.Eintrag(FACH_EXTRA, SchmiedSatz.MENUE_MUSTER_NAME,
                    SchmiedSatz.MENUE_MUSTER_ERKLAERUNG, "coast_armor_trim_smithing_template",
                    new Menuetafel.Ziel.Seite(MUSTER + "0"), Einsatz.keine()));
            if (lage.verziert()) {
                e.add(new Menuetafel.Eintrag(FACH_EXTRA2, SchmiedSatz.MENUE_ZIER_WEG_NAME,
                        SchmiedSatz.MENUE_ZIER_WEG_ERKLAERUNG, "grindstone",
                        new Menuetafel.Ziel.Seite(JA_ZIER_WEG), Einsatz.keine()));
            }
        }
        return new Menuetafel(SchmiedSatz.MENUE_TITEL, 4, e, titel(lage));
    }

    /** Die Bestaetigungsseite: Ja (Betrag) tippt den Befehl, Nein zurueck zur Startseite. */
    private static Menuetafel ja(Lage lage, String befehl, long preis,
                                 LongFunction<String> betrag) {
        Einsatz wert = Einsatz.von("preis", betrag.apply(preis));
        Schmiedebuch.Stueck s = lage.stueck();
        return new Menuetafel(SchmiedSatz.MENUE_TITEL, 3, List.of(
                new Menuetafel.Eintrag(FACH_STUECK, SchmiedSatz.MENUE_STUECK_NAME,
                        SchmiedSatz.MENUE_STUECK_ERKLAERUNG, "anvil",
                        new Menuetafel.Ziel.Nichts(), Einsatz.von("art", s.art())
                        .mit("schaden", s.schaden()).mit("hoechst", s.hoechst())
                        .mit("zaehler", s.zaehler())),
                new Menuetafel.Eintrag(FACH_JA, MenueSatz.ORT_JA_NAME,
                        MenueSatz.ORT_JA_ERKLAERUNG, "lime_concrete",
                        new Menuetafel.Ziel.Befehl(befehl), wert),
                new Menuetafel.Eintrag(FACH_NEIN, MenueSatz.ORT_NEIN_NAME,
                        MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete",
                        new Menuetafel.Ziel.Seite(START), Einsatz.keine())), titel(lage));
    }

    // --- O1b: Gravur und Verzierungen [07.12.2026] ----------------------------------------

    private static List<Integer> innen() {
        List<Integer> f = new ArrayList<>();
        for (int zeile = 1; zeile <= 4; zeile++) {
            for (int spalte = 1; spalte <= 7; spalte++) {
                f.add(zeile * Menuetafel.BREITE + spalte);
            }
        }
        return List.copyOf(f);
    }

    /** Der Farbstoff-Knopf einer Gravurfarbe - eine unbekannte bekommt Papier. */
    static String farbstoff(String farbe) {
        return FARBSTOFF.getOrDefault(farbe, "paper");
    }

    /** Das Stueck oben in der Mitte - wie auf der Startseite. */
    private static Menuetafel.Eintrag stueck(Lage lage) {
        Schmiedebuch.Stueck s = lage.stueck();
        if (!hatStueck(lage)) {
            return new Menuetafel.Eintrag(FACH_STUECK, SchmiedSatz.MENUE_LEER_NAME,
                    SchmiedSatz.MENUE_LEER_ERKLAERUNG, "anvil", new Menuetafel.Ziel.Nichts(),
                    Einsatz.von("arten", lage.arten()));
        }
        return new Menuetafel.Eintrag(FACH_STUECK, SchmiedSatz.MENUE_STUECK_NAME,
                SchmiedSatz.MENUE_STUECK_ERKLAERUNG, "anvil", new Menuetafel.Ziel.Nichts(),
                Einsatz.von("art", s.art()).mit("schaden", s.schaden())
                        .mit("hoechst", s.hoechst()).mit("zaehler", s.zaehler()));
    }

    private static Menuetafel.Eintrag zurStart() {
        return new Menuetafel.Eintrag(FACH_START, SchmiedSatz.MENUE_ZURUECK_NAME,
                SchmiedSatz.MENUE_ZURUECK_ERKLAERUNG, "arrow",
                new Menuetafel.Ziel.Seite(START), Einsatz.keine());
    }

    /** Die Seite Gravurfarbe: je Farbe der config.yml ein Knopf, ihr Name in ihrer Farbe. */
    static Menuetafel farben(Lage lage, List<Farbe> farben) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(stueck(lage));
        int i = 0;
        for (Farbe f : farben) {
            if (i >= INNEN.size()) {
                break;
            }
            e.add(new Menuetafel.Eintrag(INNEN.get(i++), SchmiedSatz.MENUE_FARBE_NAME,
                    SchmiedSatz.MENUE_FARBE_ERKLAERUNG, farbstoff(f.name()),
                    new Menuetafel.Ziel.Seite(GRAVUR_TEXT + f.name()),
                    Einsatz.von("farbe", f.name()).mit("preis", f.preis())
                            .mit(Menuetafel.GEFAERBT, f.name())
                            .mit(Menuetafel.GEFAERBT_TEXT, f.name())));
        }
        e.add(zurStart());
        return new Menuetafel(SchmiedSatz.MENUE_TITEL, 6, e, titel(lage));
    }

    /** Die Musterseite {@code nr}: freigeschaltet, freischaltbar, nur fuer Mitglieder. */
    static Menuetafel muster(Lage lage, List<Muster> muster, int nr) {
        Menuetafel.Seitenschnitt<Muster> schnitt = Menuetafel.seite(muster, nr, INNEN.size());
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(stueck(lage));
        int i = 0;
        for (Muster m : schnitt.stuecke()) {
            int fach = INNEN.get(i++);
            Einsatz name = Einsatz.von("muster", m.name()).mit("preis", m.preis());
            e.add(switch (m.stand()) {
                case FREI -> new Menuetafel.Eintrag(fach, SchmiedSatz.MENUE_MUSTER_FREI_NAME,
                        SchmiedSatz.MENUE_MUSTER_FREI_ERKLAERUNG, m.vorlage(),
                        new Menuetafel.Ziel.Seite(MATERIAL + m.name()), name);
                case MITGLIED -> new Menuetafel.Eintrag(fach,
                        SchmiedSatz.MENUE_MUSTER_FREI_NAME,
                        SchmiedSatz.MENUE_MUSTER_MITGLIED_ERKLAERUNG, m.vorlage(),
                        new Menuetafel.Ziel.Seite(MATERIAL + m.name()), name);
                case KAUFBAR -> new Menuetafel.Eintrag(fach,
                        SchmiedSatz.MENUE_MUSTER_KAUF_NAME,
                        SchmiedSatz.MENUE_MUSTER_KAUF_ERKLAERUNG, m.vorlage(),
                        new Menuetafel.Ziel.Seite(JA_FREI + m.name()), name);
                case GESPERRT -> new Menuetafel.Eintrag(fach,
                        SchmiedSatz.MENUE_MUSTER_GESPERRT_NAME,
                        SchmiedSatz.MENUE_MUSTER_GESPERRT_ERKLAERUNG, "gray_dye",
                        new Menuetafel.Ziel.Nichts(), name);
            });
        }
        if (schnitt.zurueck()) {
            e.add(new Menuetafel.Eintrag(FACH_ZURUECK, SchmiedSatz.MENUE_BLAETTERN_ZURUECK,
                    SchmiedSatz.MENUE_BLAETTERN_ERKLAERUNG, "arrow",
                    new Menuetafel.Ziel.Seite(MUSTER + (schnitt.nr() - 1)),
                    Einsatz.von("seite", schnitt.nr()).mit("seiten", schnitt.seiten())));
        }
        if (schnitt.vor()) {
            e.add(new Menuetafel.Eintrag(FACH_VOR, SchmiedSatz.MENUE_BLAETTERN_VOR,
                    SchmiedSatz.MENUE_BLAETTERN_ERKLAERUNG, "arrow",
                    new Menuetafel.Ziel.Seite(MUSTER + (schnitt.nr() + 1)),
                    Einsatz.von("seite", schnitt.nr() + 2).mit("seiten", schnitt.seiten())));
        }
        e.add(zurStart());
        return new Menuetafel(SchmiedSatz.MENUE_TITEL, 6, e, titel(lage));
    }

    /**
     * Die Materialseite eines Musters - NUR Materialien, die der Spieler dabei hat, die
     * Menge in der Erklaerung. Hat er keines, steht dort ein grauer Hinweis.
     */
    static Menuetafel materialien(Lage lage, String muster, List<Material> materialien) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(stueck(lage));
        int i = 0;
        for (Material m : materialien) {
            if (m.vorrat() <= 0 || i >= INNEN.size()) {
                continue;
            }
            e.add(new Menuetafel.Eintrag(INNEN.get(i++), SchmiedSatz.MENUE_MATERIAL_NAME,
                    SchmiedSatz.MENUE_MATERIAL_ERKLAERUNG, m.gegenstand(),
                    new Menuetafel.Ziel.Seite(JA_ZIER + muster + ":" + m.name()),
                    Einsatz.von("material", m.name()).mit("muster", muster)
                            .mit("anzahl", m.vorrat()).mit("aufpreis", m.aufpreis())));
        }
        if (i == 0) {
            e.add(new Menuetafel.Eintrag(INNEN.get(3), SchmiedSatz.MENUE_KEIN_MATERIAL_NAME,
                    SchmiedSatz.MENUE_KEIN_MATERIAL_ERKLAERUNG, "gray_dye",
                    new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        }
        e.add(new Menuetafel.Eintrag(FACH_ZURUECK, SchmiedSatz.MENUE_ZU_DEN_MUSTERN,
                SchmiedSatz.MENUE_ZU_DEN_MUSTERN_ERKLAERUNG, "arrow",
                new Menuetafel.Ziel.Seite(MUSTER + "0"), Einsatz.keine()));
        e.add(zurStart());
        return new Menuetafel(SchmiedSatz.MENUE_TITEL, 6, e, titel(lage));
    }

    /** Die Vorschau einer Gravur: der Name in seiner Farbe, darunter "Geschmiedet von". */
    static Menuetafel.Eintrag gravurVorschau(Lage lage, String farbe, String text,
                                             String spieler) {
        return new Menuetafel.Eintrag(FACH_STUECK, SchmiedSatz.MENUE_GRAVUR_VORSCHAU,
                SchmiedSatz.GRAVUR_ZEILE, hatStueck(lage) ? lage.stueck().art() : "name_tag",
                new Menuetafel.Ziel.Nichts(), Einsatz.von("text", text)
                .mit("spieler", spieler).mit(Menuetafel.GEFAERBT, farbe)
                .mit(Menuetafel.GEFAERBT_TEXT, text));
    }

    /** Die Vorschau einer Verzierung: das Stueck mit Muster und Material. */
    static Menuetafel.Eintrag zierVorschau(Lage lage, String muster, String material) {
        return new Menuetafel.Eintrag(FACH_STUECK, SchmiedSatz.MENUE_ZIER_VORSCHAU_NAME,
                SchmiedSatz.MENUE_ZIER_VORSCHAU_ERKLAERUNG,
                hatStueck(lage) ? lage.stueck().art() : "anvil", new Menuetafel.Ziel.Nichts(),
                Einsatz.von("art", hatStueck(lage) ? lage.stueck().art() : "")
                        .mit("muster", muster).mit("material", material));
    }

    /** Die Vorschau einer Freischaltung: die Vorlage des Musters. */
    static Menuetafel.Eintrag freiVorschau(String muster, String vorlage) {
        return new Menuetafel.Eintrag(FACH_STUECK, SchmiedSatz.MENUE_FREI_VORSCHAU_NAME,
                SchmiedSatz.MENUE_FREI_VORSCHAU_ERKLAERUNG, vorlage,
                new Menuetafel.Ziel.Nichts(), Einsatz.von("muster", muster));
    }

    /** Die Vorschau eines Entfernens - Verzierung oder Gravur. */
    static Menuetafel.Eintrag wegVorschau(Lage lage, boolean gravur) {
        return new Menuetafel.Eintrag(FACH_STUECK, gravur ? SchmiedSatz.MENUE_GRAVUR_WEG_NAME
                : SchmiedSatz.MENUE_ZIER_WEG_NAME, gravur
                ? SchmiedSatz.MENUE_GRAVUR_WEG_ERKLAERUNG : SchmiedSatz.MENUE_ZIER_WEG_ERKLAERUNG,
                hatStueck(lage) ? lage.stueck().art() : "anvil", new Menuetafel.Ziel.Nichts(),
                Einsatz.keine());
    }

    /**
     * Eine Bestaetigungsseite [O1b]: Vorschau oben, Ja tippt {@code befehl} - der Betrag
     * ist der des eben gemerkten Angebots -, Nein fuehrt zur Seite {@code zurueck}.
     */
    static Menuetafel bestaetige(Lage lage, Menuetafel.Eintrag vorschau, String befehl,
                                 String preis, String zurueck) {
        return new Menuetafel(SchmiedSatz.MENUE_TITEL, 3, List.of(vorschau,
                new Menuetafel.Eintrag(FACH_JA, MenueSatz.ORT_JA_NAME,
                        MenueSatz.ORT_JA_ERKLAERUNG, "lime_concrete",
                        new Menuetafel.Ziel.Befehl(befehl), Einsatz.von("preis", preis)),
                new Menuetafel.Eintrag(FACH_NEIN, MenueSatz.ORT_NEIN_NAME,
                        MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete",
                        new Menuetafel.Ziel.Seite(zurueck), Einsatz.keine())), titel(lage));
    }

    /**
     * Die Seite Spezialwerkzeuge [J5a]: je Art eine Zeile - links das Werkzeug (nicht
     * gekauft: Klick kauft), daneben Ersatz und, wenn abgenutzt, Reparatur.
     */
    static Menuetafel werkzeuge(Lage lage, List<Werkzeug> liste) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        int zeile = 1;
        for (Werkzeug w : liste) {
            if (zeile > 4) {
                break;
            }
            int links = zeile * Menuetafel.BREITE + 1;
            Einsatz text = Einsatz.von("text", w.text());
            if (!w.gekauft()) {
                e.add(new Menuetafel.Eintrag(links, SchmiedSatz.MENUE_WZ_NEU_NAME,
                        SchmiedSatz.MENUE_WZ_TEXT, w.aussehen(),
                        new Menuetafel.Ziel.Seite(JA_WKAUF + w.art()),
                        text.mit("name", w.name()).mit("preis", w.preis())));
            } else {
                e.add(new Menuetafel.Eintrag(links, SchmiedSatz.MENUE_WZ_HAT_NAME,
                        SchmiedSatz.MENUE_WZ_TEXT, w.aussehen(), new Menuetafel.Ziel.Nichts(),
                        text.mit("name", w.name()).mit("abnutzung", w.abnutzung())
                                .mit("haltbarkeit", w.haltbarkeit())));
                e.add(new Menuetafel.Eintrag(links + 3, SchmiedSatz.MENUE_WZ_ERSATZ_NAME,
                        SchmiedSatz.MENUE_WZ_ERSATZ_ERKLAERUNG, "paper",
                        new Menuetafel.Ziel.Seite(JA_WERSATZ + w.art()),
                        Einsatz.von("preis", w.ersatz())));
                if (!w.reparatur().isEmpty()) {
                    e.add(new Menuetafel.Eintrag(links + 5,
                            SchmiedSatz.MENUE_WZ_REPARATUR_NAME,
                            SchmiedSatz.MENUE_WZ_REPARATUR_ERKLAERUNG, "anvil",
                            new Menuetafel.Ziel.Seite(JA_WREP + w.art()),
                            Einsatz.von("preis", w.reparatur()).mit("abnutzung",
                                    w.abnutzung()).mit("haltbarkeit", w.haltbarkeit())));
                }
            }
            zeile++;
        }
        e.add(zurStart());
        return new Menuetafel(SchmiedSatz.MENUE_TITEL, 6, e, titel(lage));
    }

    /** Die Vorschau eines Spezialwerkzeugs auf seiner Bestaetigungsseite. */
    static Menuetafel.Eintrag werkzeugVorschau(Werkzeug w) {
        return new Menuetafel.Eintrag(FACH_STUECK, SchmiedSatz.MENUE_WZ_HAT_NAME,
                SchmiedSatz.MENUE_WZ_TEXT, w.aussehen(), new Menuetafel.Ziel.Nichts(),
                Einsatz.von("name", w.name()).mit("text", w.text())
                        .mit("abnutzung", w.abnutzung()).mit("haltbarkeit", w.haltbarkeit()));
    }

    /** Der Befehl, den Ja bei einem Spezialwerkzeug tippt - derselbe wie im Chat. */
    static String werkzeugBefehl(String tat, String art) {
        return "schmied werkzeug " + tat + " " + art + " " + SchmiedBefehle.BESTAETIGEN;
    }

    /** Der Befehl, den Ja auf der Gravurseite tippt - derselbe wie im Chat. */
    static String gravurBefehl(String farbe, String text) {
        return "schmied gravur " + farbe + " " + text + " " + SchmiedBefehle.BESTAETIGEN;
    }

    /** Der Befehl, den Ja beim Verzieren tippt. */
    static String zierBefehl(String muster, String material) {
        return "schmied verzieren " + muster + " " + material + " " + SchmiedBefehle.BESTAETIGEN;
    }

    /** Der Befehl, den Ja beim Freischalten tippt. */
    static String freiBefehl(String muster) {
        return "schmied muster freischalten " + muster + " " + SchmiedBefehle.BESTAETIGEN;
    }

    /** Der Befehl, den Ja beim Entfernen tippt. */
    static String wegBefehl(boolean gravur) {
        return "schmied " + (gravur ? "gravur " : "verzieren ")
                + Schmiedeliste.VERBOTENER_MUSTERNAME + " " + SchmiedBefehle.BESTAETIGEN;
    }

    /** Die Nummer einer Musterseite aus ihrem Namen - eine kaputte ist Seite 0. */
    static int seitenNummer(String rest) {
        try {
            return Math.max(0, Integer.parseInt(rest));
        } catch (NumberFormatException kaputt) {
            return 0;
        }
    }
}
