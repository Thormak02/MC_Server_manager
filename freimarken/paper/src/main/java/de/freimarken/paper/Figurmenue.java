package de.freimarken.paper;

import java.util.ArrayList;
import java.util.List;

/**
 * Die Seiten der Ortsmenues ausser dem Schmied [07.12.2026, O2]: Spendenverwalter,
 * Jagdmeister, Rennleiter und Stadtfuehrerin - reine Rechnung aus einer Lage, ohne Server.
 *
 * <p>Dieselbe Regel wie beim {@link Schmiedmenue}: Was bucht oder dauerhaft aendert, ist ein
 * {@link Menuetafel.Ziel.Befehl} und laeuft durch denselben Befehlszweig wie von Hand.
 * Ein Seitenname traegt seinen Zustand selbst ({@code ja-spende:brunnen:500}): Projekt- und
 * Streckenschluessel sind Woerter aus a-z, 0-9 und Bindestrich - ein Doppelpunkt kommt darin
 * nicht vor.
 */
final class Figurmenue {

    static final String START = "start";
    static final String SP_PROJEKT = "sp-projekt:";
    static final String SP_EIGEN = "sp-eigen:";
    static final String SP_JA = "ja-spende:";
    static final String JAGD_START = "jagd-start";
    static final String RN_JA_TRAINING = "ja-training";
    static final String RN_JA_WERTUNG = "ja-wertung";
    static final String RG_JA_NEU = "ja-neu";
    static final String KF_FACH = "kf-fach:";
    /** Oeffnet das Fachfenster [J5] - die Figur prueft Reichweite, Besitz und Sperre. */
    static final String KF_OEFFNEN = "kf-oeffnen:";
    static final String KF_JA_MIETEN = "ja-mieten:";
    static final String KF_JA_KUENDIGEN = "ja-kuendigen:";
    /** Bankfach-Ware abholen [08.12.2026, E1] - nur beim Kaemmerer. */
    static final String KF_ABHOLEN = "kf-abholen";
    /** Das Fach der Hausschuld beim Kaemmerer [B6] - neben Bankfach-Zahlen (22). */
    static final int KF_HAUSSCHULD = 20;
    /** Das Meisterbuch [08.12.2026, J1-Rest]: ein Grundberuf und seine Stufen. */
    static final String MB_BERUF = "mb-beruf:";
    /** Die naechste Stufe bestaetigen - die Seite MERKT das Angebot beim Zeichnen. */
    static final String MB_JA = "ja-stufe:";

    /** Wie viele Zeichen der Balken einer Spende hat. */
    static final int BALKEN = 10;

    record Projekt(String schluessel, String name, String stand, String ziel, long prozent,
                   String eigene) {
    }

    record Betrag(long zahl, String text, boolean frage) {
    }

    record Spender(String name, String betrag) {
    }

    record Spendenlage(String figur, List<Projekt> projekte, String mindest, String ab) {
    }

    record Jagdlage(String figur, int stempel, int von, String bester, String zeit) {
    }

    record Platz(String name, String zeit) {
    }

    record Rennlage(String figur, String strecke, String titel, String startgeld,
                    String eigene, List<Platz> beste, Platz woche, boolean faehrt) {
    }

    /** Ein Fach beim Kaemmerer; {@code schuld} nur, wenn es gesperrt ist. */
    record Fachzeile(int nr, String groesse, int plaetze, String miete, String tag,
                     String schuld) {
    }

    record Mietgroesse(String name, int plaetze, String miete) {
    }

    /** Die Lage beim Kaemmerer: Faecher, mietbare Groessen (leer, wenn aus), offene Miete. */
    record Kammerlage(String figur, List<Fachzeile> faecher, List<Mietgroesse> groessen,
                      String schuld, int wochen) {
    }

    /**
     * Eine Stufe im Meisterbuch; {@code faehigkeit} ist {@code null}, wenn keine Zeile da ist.
     * {@code gebaut} kommt aus {@link de.freimarken.kern.Faehigkeitsart#gebaut()} - derselben
     * Frage, nach der die Faehigkeit wirkt [J2]; sonst steht "(kommt bald)" dabei.
     */
    record Meisterstufe(int nr, String name, String preis, int lohn, String faehigkeit,
                        boolean gebaut) {
        Meisterstufe(int nr, String name, String preis, int lohn, String faehigkeit) {
            this(nr, name, preis, lohn, faehigkeit, false);
        }
    }

    /** Ein gehaltener Grundberuf mit seiner erreichten Stufe und ALLEN Stufen der Datei. */
    record Meisterberuf(String schluessel, String name, int stufe, String stufenname,
                        int prozent, List<Meisterstufe> stufen) {
        /** Die naechste Stufe - {@code null}, wenn die hoechste erreicht ist. */
        Meisterstufe naechste() {
            return stufe >= 0 && stufe < stufen.size() ? stufen.get(stufe) : null;
        }
    }

    /**
     * Der Fertigkeitsstand eines Grundberufs [C39]; {@code faehigkeiten} ist schon der fertige
     * Text (Sprachdatei).
     */
    record Meisterfertigkeit(int stufe, long erfahrung, long bis, boolean hoechste,
                             String faehigkeiten) {
    }

    /**
     * Die Lage beim Zunftmeister: je gehaltener Grundberuf eine Zeile, dazu je Grundberuf
     * der Fertigkeitsstand [C39] - leer, wenn die Fertigkeiten ruhen oder nicht lesbar sind.
     */
    record Meisterlage(String figur, List<Meisterberuf> berufe,
                       java.util.Map<String, Meisterfertigkeit> fertigkeiten) {
        Meisterlage {
            fertigkeiten = fertigkeiten == null ? java.util.Map.of()
                    : java.util.Map.copyOf(fertigkeiten);
        }

        Meisterlage(String figur, List<Meisterberuf> berufe) {
            this(figur, berufe, java.util.Map.of());
        }
    }

    private Figurmenue() {
    }

    private static Menuetafel.Eintrag e(int fach, Satz name, Satz erklaerung, String ding,
                                        Menuetafel.Ziel ziel, Einsatz werte) {
        return new Menuetafel.Eintrag(fach, name, erklaerung, ding, ziel, werte);
    }

    private static Menuetafel.Eintrag schliessen(int fach) {
        return e(fach, MenueSatz.ORT_SCHLIESSEN_NAME, MenueSatz.ORT_SCHLIESSEN_ERKLAERUNG,
                "barrier", new Menuetafel.Ziel.Schliessen(), Einsatz.keine());
    }

    private static Menuetafel tafel(String figur, int zeilen, List<Menuetafel.Eintrag> e) {
        return new Menuetafel(MenueSatz.FG_TITEL, zeilen, e, Einsatz.von("name", figur));
    }

    /** Die Bestaetigungsseite: oben die Sache, Ja tippt GENAU einen Befehl, Nein geht zurueck. */
    static Menuetafel ja(String figur, Menuetafel.Eintrag sache, Satz jaName, Satz jaErklaerung,
                         Einsatz werte, String befehl, String zurueck) {
        return tafel(figur, 3, List.of(sache,
                e(Schmiedmenue.FACH_JA, jaName, jaErklaerung, "lime_concrete",
                        new Menuetafel.Ziel.Befehl(befehl), werte),
                e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME, MenueSatz.ORT_NEIN_ERKLAERUNG,
                        "red_concrete", new Menuetafel.Ziel.Seite(zurueck), Einsatz.keine())));
    }

    // --- Spendenstock -------------------------------------------------------------------

    /** Der Balken einer Spende - gefuellt und leer, als zwei Werte fuer zwei Farben. */
    static String[] balken(long prozent) {
        int voll = (int) Math.max(0L, Math.min(BALKEN, prozent * BALKEN / 100L));
        return new String[] {"|".repeat(voll), "|".repeat(BALKEN - voll)};
    }

    static Einsatz projektwerte(Projekt p) {
        String[] b = balken(p.prozent());
        return Einsatz.von("name", p.name()).mit("prozent", p.prozent())
                .mit("stand", p.stand()).mit("ziel", p.ziel()).mit("voll", b[0])
                .mit("leer", b[1]).mit("eigene", p.eigene());
    }

    /** Die Startseite: je offenes Projekt ein Knopf. */
    static Menuetafel spenden(Spendenlage lage) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(e(4, MenueSatz.SP_INFO_NAME, MenueSatz.SP_INFO_ERKLAERUNG, "barrel",
                new Menuetafel.Ziel.Nichts(), Einsatz.von("mindest", lage.mindest())
                        .mit("ab", lage.ab())));
        e.add(schliessen(49));
        if (lage.projekte().isEmpty()) {
            e.add(e(22, MenueSatz.SP_LEER_NAME, MenueSatz.SP_LEER_ERKLAERUNG, "gray_dye",
                    new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        }
        List<Projekt> erste = Menuetafel.seite(lage.projekte(), 0,
                Schmiedmenue.INNEN.size()).stuecke();
        for (int i = 0; i < erste.size(); i++) {
            Projekt p = erste.get(i);
            e.add(e(Schmiedmenue.INNEN.get(i), MenueSatz.SP_PROJEKT_NAME,
                    MenueSatz.SP_PROJEKT_ERKLAERUNG, "gold_block",
                    new Menuetafel.Ziel.Seite(SP_PROJEKT + p.schluessel()), projektwerte(p)));
        }
        return tafel(lage.figur(), 6, e);
    }

    /**
     * Die Betragsseite eines Projekts: Betraege aus der config - unter {@code bestaetigen-ab}
     * spendet der Klick sofort ({@code spenden <n> <projekt>}), ab dort fuehrt er zur
     * Bestaetigungsseite. Dazu der eigene Betrag (Dialog) und die groessten Spender.
     */
    static Menuetafel projekt(Spendenlage lage, Projekt p, List<Betrag> betraege,
                              List<Spender> spender) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(e(4, MenueSatz.SP_PROJEKT_NAME, MenueSatz.SP_PROJEKT_ERKLAERUNG, "gold_block",
                new Menuetafel.Ziel.Nichts(), projektwerte(p)));
        int fach = 19;
        for (Betrag b : betraege) {
            if (fach > 25) {
                break;
            }
            Menuetafel.Ziel ziel = b.frage()
                    ? new Menuetafel.Ziel.Seite(SP_JA + p.schluessel() + ":" + b.zahl())
                    : new Menuetafel.Ziel.Befehl(spendenBefehl(p.schluessel(), b.zahl(),
                            false));
            e.add(e(fach++, MenueSatz.SP_BETRAG_NAME, b.frage() ? MenueSatz.SP_BETRAG_FRAGE
                    : MenueSatz.SP_BETRAG_ERKLAERUNG, "gold_nugget", ziel,
                    Einsatz.von("betrag", b.text()).mit("name", p.name())));
        }
        e.add(e(31, MenueSatz.SP_EIGEN_NAME, MenueSatz.SP_EIGEN_ERKLAERUNG, "writable_book",
                new Menuetafel.Ziel.Seite(SP_EIGEN + p.schluessel()),
                Einsatz.von("mindest", lage.mindest())));
        for (int i = 0; i < spender.size() && i < 3; i++) {
            e.add(e(36 + i, MenueSatz.SP_SPENDER_NAME, MenueSatz.SP_SPENDER_ERKLAERUNG,
                    "player_head", new Menuetafel.Ziel.Nichts(), Einsatz.von("platz", i + 1)
                            .mit("spieler", spender.get(i).name())
                            .mit("betrag", spender.get(i).betrag())));
        }
        e.add(e(40, MenueSatz.FG_ZURUECK_NAME, MenueSatz.FG_ZURUECK_ERKLAERUNG, "arrow",
                new Menuetafel.Ziel.Seite(START), Einsatz.keine()));
        e.add(schliessen(44));
        return tafel(lage.figur(), 5, e);
    }

    /**
     * Der Befehl einer Spende - nur aus der geprueften Zahl und dem Schluessel gebaut, nie
     * aus rohem Text.
     */
    static String spendenBefehl(String projekt, long betrag, boolean bestaetigt) {
        return "spenden " + betrag + " " + projekt
                + (bestaetigt ? " " + SpendenBefehle.BESTAETIGEN : "");
    }

    /** Die Bestaetigungsseite einer Spende; {@code frage}: ab bestaetigen-ab. */
    static Menuetafel spendeJa(Spendenlage lage, Projekt p, long betrag, String text,
                               boolean frage) {
        return ja(lage.figur(), e(4, MenueSatz.SP_PROJEKT_NAME,
                        MenueSatz.SP_PROJEKT_ERKLAERUNG, "gold_block",
                        new Menuetafel.Ziel.Nichts(), projektwerte(p)),
                MenueSatz.SP_JA_NAME, MenueSatz.SP_JA_ERKLAERUNG,
                Einsatz.von("betrag", text).mit("name", p.name()),
                spendenBefehl(p.schluessel(), betrag, frage), SP_PROJEKT + p.schluessel());
    }

    // --- Schnitzeljagd ------------------------------------------------------------------

    static Menuetafel jagd(Jagdlage lage) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(e(4, MenueSatz.JG_REGELN_NAME, MenueSatz.JG_REGELN_ERKLAERUNG, "book",
                new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        e.add(e(10, MenueSatz.JG_PASS_NAME, MenueSatz.JG_PASS_ERKLAERUNG, "map",
                new Menuetafel.Ziel.Befehl("jagd"), Einsatz.von("stempel", lage.stempel())
                        .mit("von", lage.von())));
        e.add(e(12, MenueSatz.JG_START_NAME, MenueSatz.JG_START_ERKLAERUNG, "compass",
                new Menuetafel.Ziel.Seite(JAGD_START), Einsatz.keine()));
        e.add(e(14, MenueSatz.JG_TIPP_NAME, MenueSatz.JG_TIPP_ERKLAERUNG, "spyglass",
                new Menuetafel.Ziel.Befehl("jagd " + JagdBefehle.TIPP), Einsatz.keine()));
        e.add(lage.bester() == null
                ? e(16, MenueSatz.JG_BESTE_LEER, MenueSatz.JG_BESTE_ERKLAERUNG, "clock",
                        new Menuetafel.Ziel.Nichts(), Einsatz.keine())
                : e(16, MenueSatz.JG_BESTE_NAME, MenueSatz.JG_BESTE_ERKLAERUNG, "clock",
                        new Menuetafel.Ziel.Nichts(), Einsatz.von("name", lage.bester())
                                .mit("zeit", lage.zeit())));
        e.add(schliessen(22));
        return tafel(lage.figur(), 3, e);
    }

    // --- Rennleiter ---------------------------------------------------------------------

    static Menuetafel rennen(Rennlage lage) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(lage.eigene() == null
                ? e(4, MenueSatz.RN_INFO_NAME, MenueSatz.RN_INFO_OHNE, "oak_sign",
                        new Menuetafel.Ziel.Nichts(), Einsatz.von("titel", lage.titel()))
                : e(4, MenueSatz.RN_INFO_NAME, MenueSatz.RN_INFO_ERKLAERUNG, "oak_sign",
                        new Menuetafel.Ziel.Nichts(), Einsatz.von("titel", lage.titel())
                                .mit("zeit", lage.eigene())));
        e.add(e(19, MenueSatz.RN_TRAINING_NAME, MenueSatz.RN_TRAINING_ERKLAERUNG, "feather",
                new Menuetafel.Ziel.Seite(RN_JA_TRAINING), Einsatz.keine()));
        e.add(e(21, MenueSatz.RN_WERTUNG_NAME, MenueSatz.RN_WERTUNG_ERKLAERUNG, "gold_ingot",
                new Menuetafel.Ziel.Seite(RN_JA_WERTUNG), Einsatz.von("betrag",
                        lage.startgeld())));
        e.add(e(23, MenueSatz.RN_NOCHMAL_NAME, MenueSatz.RN_NOCHMAL_ERKLAERUNG, "repeater",
                new Menuetafel.Ziel.Befehl("rennen " + RennBefehle.NOCHMAL), Einsatz.keine()));
        e.add(e(25, MenueSatz.RN_START_NAME, MenueSatz.RN_START_ERKLAERUNG, "ender_pearl",
                new Menuetafel.Ziel.Befehl("rennen " + RennBefehle.ZURUECK), Einsatz.keine()));
        for (int i = 0; i < lage.beste().size() && i < 5; i++) {
            Platz p = lage.beste().get(i);
            e.add(e(29 + i, MenueSatz.RN_PLATZ_NAME, MenueSatz.RN_PLATZ_ERKLAERUNG,
                    i == 0 ? "gold_ingot" : "iron_ingot", new Menuetafel.Ziel.Nichts(),
                    Einsatz.von("platz", i + 1).mit("name", p.name()).mit("zeit", p.zeit())));
        }
        e.add(lage.woche() == null
                ? e(36, MenueSatz.RN_WOCHE_LEER, MenueSatz.RN_WOCHE_ERKLAERUNG, "clock",
                        new Menuetafel.Ziel.Nichts(), Einsatz.von("zeit", "-"))
                : e(36, MenueSatz.RN_WOCHE_NAME, MenueSatz.RN_WOCHE_ERKLAERUNG, "clock",
                        new Menuetafel.Ziel.Nichts(), Einsatz.von("name", lage.woche().name())
                                .mit("zeit", lage.woche().zeit())));
        e.add(e(38, MenueSatz.RN_REGELN_NAME, MenueSatz.RN_REGELN_ERKLAERUNG, "book",
                new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        e.add(schliessen(40));
        if (lage.faehrt()) {
            e.add(e(44, MenueSatz.RN_STOP_NAME, MenueSatz.RN_STOP_ERKLAERUNG, "red_concrete",
                    new Menuetafel.Ziel.Befehl("rennen " + RennBefehle.STOP), Einsatz.keine()));
        }
        return tafel(lage.figur(), 5, e);
    }

    /** Training: kostet nichts, Ja tippt {@code rennen training <strecke>}. */
    static Menuetafel trainingJa(Rennlage lage) {
        return ja(lage.figur(), info(lage), MenueSatz.RN_LOS_NAME, MenueSatz.RN_LOS_ERKLAERUNG,
                Einsatz.keine(), "rennen " + RennBefehle.TRAINING + " " + lage.strecke(), START);
    }

    /** Wertungslauf: Ja tippt {@code rennen wertung <strecke>} - das Startgeld bucht der Start. */
    static Menuetafel wertungJa(Rennlage lage) {
        return ja(lage.figur(), info(lage), MenueSatz.ORT_JA_NAME, MenueSatz.RN_JA_ERKLAERUNG,
                Einsatz.von("preis", lage.startgeld()),
                "rennen " + RennBefehle.WERTUNG + " " + lage.strecke(), START);
    }

    private static Menuetafel.Eintrag info(Rennlage lage) {
        return lage.eigene() == null
                ? e(4, MenueSatz.RN_INFO_NAME, MenueSatz.RN_INFO_OHNE, "oak_sign",
                        new Menuetafel.Ziel.Nichts(), Einsatz.von("titel", lage.titel()))
                : e(4, MenueSatz.RN_INFO_NAME, MenueSatz.RN_INFO_ERKLAERUNG, "oak_sign",
                        new Menuetafel.Ziel.Nichts(), Einsatz.von("titel", lage.titel())
                                .mit("zeit", lage.eigene()));
    }

    // --- Stadtfuehrerin -----------------------------------------------------------------

    static Menuetafel rundgang(String figur) {
        return tafel(figur, 3, List.of(
                e(10, MenueSatz.RG_STAND_NAME, MenueSatz.RG_STAND_ERKLAERUNG, "map",
                        new Menuetafel.Ziel.Befehl("rundgang"), Einsatz.keine()),
                e(12, MenueSatz.RG_AN_NAME, MenueSatz.RG_AN_ERKLAERUNG, "compass",
                        new Menuetafel.Ziel.Befehl("rundgang " + RundgangBefehle.AN),
                        Einsatz.keine()),
                e(14, MenueSatz.RG_AUS_NAME, MenueSatz.RG_AUS_ERKLAERUNG, "gray_dye",
                        new Menuetafel.Ziel.Befehl("rundgang " + RundgangBefehle.AUS),
                        Einsatz.keine()),
                e(16, MenueSatz.RG_NEU_NAME, MenueSatz.RG_NEU_ERKLAERUNG, "clock",
                        new Menuetafel.Ziel.Seite(RG_JA_NEU), Einsatz.keine()),
                schliessen(22)));
    }

    // --- Kaemmerer: die Bankfaecher [07.12.2026, C3] -------------------------------------

    private static Menuetafel.Eintrag fachknopf(int fach, Fachzeile f, Menuetafel.Ziel ziel) {
        Einsatz w = Einsatz.von("nr", f.nr()).mit("groesse", f.groesse())
                .mit("plaetze", f.plaetze()).mit("miete", f.miete()).mit("tag", f.tag());
        return f.schuld() == null
                ? e(fach, MenueSatz.KF_FACH_NAME, MenueSatz.KF_FACH_ERKLAERUNG, "chest", ziel, w)
                : e(fach, MenueSatz.KF_FACH_NAME, MenueSatz.KF_FACH_GESPERRT, "iron_bars", ziel,
                        w.mit("schuld", f.schuld()));
    }

    private static Menuetafel.Eintrag zahlknopf(int fach, String schuld) {
        return e(fach, MenueSatz.KF_ZAHLEN_NAME, MenueSatz.KF_ZAHLEN_ERKLAERUNG, "gold_ingot",
                new Menuetafel.Ziel.Befehl(BankfachBefehle.ARGUMENT + " "
                        + BankfachBefehle.ZAHLEN), Einsatz.von("schuld", schuld));
    }

    /** Die Uebersicht: oben die Regeln, je Groesse ein Mietknopf, darunter die Faecher. */
    static Menuetafel kaemmerer(Kammerlage lage) {
        return kaemmerer(lage, null);
    }

    /**
     * Wie {@link #kaemmerer(Kammerlage)}, dazu die Hausschuld [B6] in Fach {@link #KF_HAUSSCHULD}
     * - {@code hausschuld} ist {@code null}, wenn keine offen ist.
     */
    static Menuetafel kaemmerer(Kammerlage lage, Menuetafel.Eintrag hausschuld) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        if (hausschuld != null) {
            e.add(hausschuld);
        }
        e.add(e(4, MenueSatz.KF_INFO_NAME, MenueSatz.KF_INFO_ERKLAERUNG, "book",
                new Menuetafel.Ziel.Nichts(), Einsatz.von("wochen", lage.wochen())));
        for (int i = 0; i < lage.groessen().size() && i < 7; i++) {
            Mietgroesse g = lage.groessen().get(i);
            e.add(e(10 + i, MenueSatz.KF_MIETEN_NAME, MenueSatz.KF_MIETEN_ERKLAERUNG,
                    i == 0 ? "barrel" : "chest", new Menuetafel.Ziel.Seite(KF_JA_MIETEN
                            + g.name()), Einsatz.von("groesse", g.name())
                            .mit("plaetze", g.plaetze()).mit("miete", g.miete())));
        }
        if (lage.schuld() != null) {
            e.add(zahlknopf(22, lage.schuld()));
        }
        e.add(e(24, MenueSatz.KF_ABHOLEN_NAME, MenueSatz.KF_ABHOLEN_ERKLAERUNG, "hopper",
                new Menuetafel.Ziel.Seite(KF_ABHOLEN), Einsatz.keine()));
        List<Fachzeile> erste = Menuetafel.seite(lage.faecher(), 0,
                Schmiedmenue.INNEN.size()).stuecke();
        for (int i = 0; i < erste.size() && 27 + i < 45; i++) {
            Fachzeile f = erste.get(i);
            e.add(fachknopf(27 + i, f, new Menuetafel.Ziel.Seite(KF_FACH + f.nr())));
        }
        e.add(schliessen(49));
        return tafel(lage.figur(), 6, e);
    }

    /**
     * Ein Fach: oben das Fach, "Fach oeffnen" (das Fenster, J5 - nicht bei Sperre),
     * Kuendigen - oder bei Sperre Zahlen.
     */
    static Menuetafel fach(Kammerlage lage, int nr) {
        Fachzeile f = lage.faecher().stream().filter(x -> x.nr() == nr).findFirst()
                .orElse(null);
        if (f == null) {
            return kaemmerer(lage);
        }
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(fachknopf(4, f, new Menuetafel.Ziel.Nichts()));
        if (f.schuld() != null) {
            e.add(zahlknopf(24, f.schuld()));
        } else {
            e.add(e(20, MenueSatz.KF_OEFFNEN_NAME, MenueSatz.KF_OEFFNEN_ERKLAERUNG,
                    "ender_chest", new Menuetafel.Ziel.Seite(KF_OEFFNEN + nr), Einsatz.keine()));
            e.add(e(24, MenueSatz.KF_KUENDIGEN_NAME, MenueSatz.KF_KUENDIGEN_ERKLAERUNG,
                    "red_dye", new Menuetafel.Ziel.Seite(KF_JA_KUENDIGEN + nr),
                    Einsatz.von("nr", nr)));
        }
        e.add(e(40, MenueSatz.FG_ZURUECK_NAME, MenueSatz.FG_ZURUECK_ERKLAERUNG, "arrow",
                new Menuetafel.Ziel.Seite(START), Einsatz.keine()));
        e.add(schliessen(44));
        return tafel(lage.figur(), 5, e);
    }

    /** Mieten bestaetigen: Ja tippt {@code bankfach mieten <groesse> bestaetigen}. */
    static Menuetafel mietenJa(Kammerlage lage, String groesse) {
        Mietgroesse g = lage.groessen().stream().filter(x -> x.name().equals(groesse))
                .findFirst().orElse(null);
        if (g == null) {
            return kaemmerer(lage);
        }
        return ja(lage.figur(), e(4, MenueSatz.KF_MIETEN_NAME, MenueSatz.KF_MIETEN_ERKLAERUNG,
                        "barrel", new Menuetafel.Ziel.Nichts(), Einsatz.von("groesse",
                                g.name()).mit("plaetze", g.plaetze()).mit("miete", g.miete())),
                MenueSatz.ORT_JA_NAME, MenueSatz.KF_JA_MIETEN,
                Einsatz.von("preis", g.miete()).mit("groesse", g.name()),
                BankfachBefehle.ARGUMENT + " " + BankfachBefehle.MIETEN + " " + g.name() + " "
                        + BankfachBefehle.BESTAETIGEN, START);
    }

    /** Kuendigen bestaetigen: Ja tippt {@code bankfach kuendigen <nr> bestaetigen}. */
    static Menuetafel kuendigenJa(Kammerlage lage, int nr) {
        Fachzeile f = lage.faecher().stream().filter(x -> x.nr() == nr).findFirst()
                .orElse(null);
        if (f == null) {
            return kaemmerer(lage);
        }
        return ja(lage.figur(), fachknopf(4, f, new Menuetafel.Ziel.Nichts()),
                MenueSatz.KF_JA_KUENDIGEN_NAME, MenueSatz.KF_JA_KUENDIGEN,
                Einsatz.von("nr", nr), BankfachBefehle.ARGUMENT + " "
                        + BankfachBefehle.KUENDIGEN + " " + nr + " "
                        + BankfachBefehle.BESTAETIGEN, KF_FACH + nr);
    }

    // --- Zunftmeister: das Meisterbuch [08.12.2026, J1-Rest] ------------------------------

    private static Menuetafel.Eintrag berufknopf(int fach, Meisterberuf b, Menuetafel.Ziel ziel) {
        Meisterstufe n = b.naechste();
        Einsatz w = Einsatz.von("name", b.name()).mit("stufe", b.stufenname())
                .mit("prozent", b.prozent());
        return n == null
                ? e(fach, MenueSatz.MB_BERUF_NAME, MenueSatz.MB_BERUF_HOECHSTE, "nether_star",
                        ziel, w)
                : e(fach, MenueSatz.MB_BERUF_NAME, MenueSatz.MB_BERUF_ERKLAERUNG, "book", ziel,
                        w.mit("naechste", n.name()).mit("preis", n.preis())
                                .mit("lohn", n.lohn()));
    }

    private static Menuetafel.Eintrag stufenknopf(int fach, Meisterstufe s, String ding) {
        Einsatz w = Einsatz.von("nr", s.nr()).mit("stufe", s.name()).mit("preis", s.preis())
                .mit("lohn", s.lohn());
        return s.faehigkeit() == null
                ? e(fach, MenueSatz.MB_STUFE_NAME, MenueSatz.MB_STUFE_OHNE, ding,
                        new Menuetafel.Ziel.Nichts(), w)
                : e(fach, MenueSatz.MB_STUFE_NAME, s.gebaut() ? MenueSatz.MB_STUFE_GEBAUT
                        : MenueSatz.MB_STUFE_ERKLAERUNG, ding,
                        new Menuetafel.Ziel.Nichts(), w.mit("faehigkeit", s.faehigkeit()));
    }

    private static Meisterberuf beruf(Meisterlage lage, String schluessel) {
        return lage.berufe().stream().filter(b -> b.schluessel().equals(schluessel))
                .findFirst().orElse(null);
    }

    /** Die Startseite: oben die Regel, je gehaltener Grundberuf ein Knopf. */
    static Menuetafel meisterbuch(Meisterlage lage) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(e(4, MenueSatz.MB_INFO_NAME, MenueSatz.MB_INFO_ERKLAERUNG, "lectern",
                new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        if (lage.berufe().isEmpty()) {
            e.add(e(13, MenueSatz.MB_KEINER_NAME, MenueSatz.MB_KEINER_ERKLAERUNG, "paper",
                    new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        }
        for (int i = 0; i < lage.berufe().size() && i < 7; i++) {
            Meisterberuf b = lage.berufe().get(i);
            e.add(berufknopf(10 + i, b, new Menuetafel.Ziel.Seite(MB_BERUF + b.schluessel())));
        }
        e.add(schliessen(22));
        return tafel(lage.figur(), 3, e);
    }

    /**
     * Ein Grundberuf: alle Stufen mit Lohn und Faehigkeit (erreicht gruen, die naechste als
     * Buch, spaetere grau), darunter "Stufe kaufen" - nur, wenn es eine naechste gibt.
     */
    static Menuetafel berufseite(Meisterlage lage, String schluessel) {
        Meisterberuf b = beruf(lage, schluessel);
        if (b == null) {
            return meisterbuch(lage);
        }
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(berufknopf(4, b, new Menuetafel.Ziel.Nichts()));
        for (int i = 0; i < b.stufen().size() && i < 7; i++) {
            Meisterstufe s = b.stufen().get(i);
            String ding = s.nr() <= b.stufe() ? "lime_dye"
                    : s.nr() == b.stufe() + 1 ? "enchanted_book" : "gray_dye";
            e.add(stufenknopf(10 + i, s, ding));
        }
        Meisterfertigkeit f = lage.fertigkeiten().get(b.schluessel());
        if (f != null) {
            Einsatz w = Einsatz.von("stufe", f.stufe()).mit("erfahrung", f.erfahrung())
                    .mit("faehigkeiten", f.faehigkeiten());
            e.add(f.hoechste()
                    ? e(20, MenueSatz.MB_FERTIG_NAME, MenueSatz.MB_FERTIG_HOECHSTE,
                            "experience_bottle", new Menuetafel.Ziel.Nichts(), w)
                    : e(20, MenueSatz.MB_FERTIG_NAME, MenueSatz.MB_FERTIG_ERKLAERUNG,
                            "experience_bottle", new Menuetafel.Ziel.Nichts(),
                            w.mit("bis", f.bis())));
        }
        Meisterstufe n = b.naechste();
        if (n != null) {
            e.add(e(22, MenueSatz.MB_KAUFEN_NAME, MenueSatz.MB_KAUFEN_ERKLAERUNG,
                    "emerald", new Menuetafel.Ziel.Seite(MB_JA + b.schluessel()),
                    Einsatz.von("naechste", n.name()).mit("preis", n.preis())
                            .mit("lohn", n.lohn())));
        }
        e.add(e(27, MenueSatz.FG_ZURUECK_NAME, MenueSatz.FG_ZURUECK_ERKLAERUNG, "arrow",
                new Menuetafel.Ziel.Seite(START), Einsatz.keine()));
        e.add(schliessen(31));
        return tafel(lage.figur(), 4, e);
    }

    /** Der Befehl, den Ja tippt: {@code beruf stufe kaufen <beruf> bestaetigen}. */
    static String stufenBefehl(String beruf) {
        return "beruf " + BerufeBefehle.STUFE + " " + BerufeBefehle.KAUFEN + " " + beruf + " "
                + BerufeBefehle.BESTAETIGEN;
    }

    /** Die naechste Stufe bestaetigen: Ja tippt GENAU {@link #stufenBefehl}. */
    static Menuetafel stufeJa(Meisterlage lage, String schluessel) {
        Meisterberuf b = beruf(lage, schluessel);
        Meisterstufe n = b == null ? null : b.naechste();
        if (n == null) {
            return b == null ? meisterbuch(lage) : berufseite(lage, schluessel);
        }
        return ja(lage.figur(), stufenknopf(4, n, "enchanted_book"), MenueSatz.ORT_JA_NAME,
                MenueSatz.MB_JA_ERKLAERUNG, Einsatz.von("preis", n.preis())
                        .mit("name", b.name()).mit("naechste", n.name()).mit("lohn", n.lohn()),
                stufenBefehl(b.schluessel()), MB_BERUF + b.schluessel());
    }

    static Menuetafel rundgangJa(String figur) {
        return ja(figur, e(4, MenueSatz.RG_NEU_NAME, MenueSatz.RG_NEU_ERKLAERUNG, "clock",
                        new Menuetafel.Ziel.Nichts(), Einsatz.keine()),
                MenueSatz.RG_JA_NAME, MenueSatz.RG_JA_ERKLAERUNG, Einsatz.keine(),
                "rundgang " + RundgangBefehle.NEU, START);
    }
}
