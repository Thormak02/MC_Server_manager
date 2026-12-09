package de.freimarken.paper;

import java.util.ArrayList;
import java.util.List;

/**
 * Die Seiten des Marktvogts [07.12.2026, C4] - reine Rechnung aus einer Lage, ohne Server.
 * Startseite (Art waehlen, eigene laufende Werbung), Shopwahl, Dauer, Bestaetigung. Was bucht,
 * ist ein {@link Menuetafel.Ziel.Befehl} und laeuft durch {@code /werbung} wie von Hand -
 * genau eine Buchung je Ja. Ein Seitenname traegt nur Zahlen ({@code ja-markt:2:7}); der
 * Aushangtext kommt nie in einen Seitennamen, die Ja-Seite des Aushangs zeichnet der Dialog
 * direkt ({@link #aushangJa}).
 */
final class Werbemenue {

    static final String START = Figurmenue.START;
    static final String SHOPS = "wb-shops";
    static final String TAGE = "wb-tage:";
    static final String WOCHEN = "wb-wochen";
    /** Die Texteingabe des Aushangs - die Wochen haengen an. */
    static final String TEXT = "wb-text:";
    static final String VERL = "wb-verl:";
    static final String TEAM = "wb-team";
    static final String JA_MARKT = "ja-markt:";
    static final String JA_VERL = "ja-verl:";
    static final String JA_ENTFERNEN = "ja-entfernen:";

    /** Die Tagesknoepfe der Hervorhebung - nur die bis zur Hoechstdauer. */
    static final List<Integer> TAGE_KNOEPFE = List.of(1, 3, 7, 14, 30);

    record Shop(int nr, String ort) {
    }

    /** Eine eigene laufende Werbung; {@code nr} ist die Shopnummer (0, wenn er weg ist). */
    record Laufend(boolean markt, long id, int nr, String was, String tag) {
    }

    /** Eine Aushangzeile fuer das Team. */
    record Zeile(long id, String name, String text) {
    }

    record Lage(String figur, boolean an, String marktJeTag, String aushangJeWoche,
                int marktTage, int aushangWochen, List<Shop> shops, List<Laufend> laufend,
                boolean verwalter, List<Zeile> team, String eckJeTag) {

        /** Ohne Eckstand-Preis (Proben vor dem 07.12.2026). */
        Lage(String figur, boolean an, String marktJeTag, String aushangJeWoche,
             int marktTage, int aushangWochen, List<Shop> shops, List<Laufend> laufend,
             boolean verwalter, List<Zeile> team) {
            this(figur, an, marktJeTag, aushangJeWoche, marktTage, aushangWochen, shops,
                    laufend, verwalter, team, "");
        }
    }

    /** Wie ein Preis aus einer Zahl wird - in Proben ohne Sprache. */
    interface Preis {
        String von(long betrag);
    }

    private Werbemenue() {
    }

    private static Menuetafel.Eintrag e(int fach, Satz name, Satz erklaerung, String ding,
                                        Menuetafel.Ziel ziel, Einsatz werte) {
        return new Menuetafel.Eintrag(fach, name, erklaerung, ding, ziel, werte);
    }

    private static Menuetafel.Eintrag schliessen(int fach) {
        return e(fach, MenueSatz.ORT_SCHLIESSEN_NAME, MenueSatz.ORT_SCHLIESSEN_ERKLAERUNG,
                "barrier", new Menuetafel.Ziel.Schliessen(), Einsatz.keine());
    }

    private static Menuetafel.Eintrag zurueck(int fach, String seite) {
        return e(fach, MenueSatz.FG_ZURUECK_NAME, MenueSatz.FG_ZURUECK_ERKLAERUNG, "arrow",
                new Menuetafel.Ziel.Seite(seite), Einsatz.keine());
    }

    private static Menuetafel tafel(String figur, int zeilen, List<Menuetafel.Eintrag> e) {
        return new Menuetafel(MenueSatz.FG_TITEL, zeilen, e, Einsatz.von("name", figur));
    }

    private static Menuetafel.Eintrag info(Lage lage) {
        return e(4, MenueSatz.WB_INFO_NAME, MenueSatz.WB_INFO_ERKLAERUNG, "oak_sign",
                new Menuetafel.Ziel.Nichts(), Einsatz.von("markt", lage.marktJeTag())
                        .mit("aushang", lage.aushangJeWoche()));
    }

    /** Die Startseite: Art waehlen, darunter die eigene laufende Werbung. */
    static Menuetafel start(Lage lage) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(info(lage));
        if (lage.an()) {
            e.add(e(20, MenueSatz.WB_MARKT_NAME, MenueSatz.WB_MARKT_ERKLAERUNG, "gold_block",
                    new Menuetafel.Ziel.Seite(SHOPS), Einsatz.von("preis", lage.marktJeTag())));
            e.add(e(22, MenueSatz.WB_AUSHANG_NAME, MenueSatz.WB_AUSHANG_ERKLAERUNG,
                    "writable_book", new Menuetafel.Ziel.Seite(WOCHEN),
                    Einsatz.von("preis", lage.aushangJeWoche())));
        }
        e.add(e(24, MenueSatz.WB_ECKSTAND_NAME, MenueSatz.WB_ECKSTAND_ERKLAERUNG, "chest",
                new Menuetafel.Ziel.Nichts(), Einsatz.von("preis", lage.eckJeTag())));
        for (int i = 0; i < lage.laufend().size() && i < 9; i++) {
            Laufend l = lage.laufend().get(i);
            Menuetafel.Ziel ziel = !lage.an() ? new Menuetafel.Ziel.Nichts()
                    : l.markt() ? (l.nr() > 0 ? new Menuetafel.Ziel.Seite(TAGE + l.nr())
                            : new Menuetafel.Ziel.Nichts())
                    : new Menuetafel.Ziel.Seite(VERL + l.id());
            e.add(l.markt()
                    ? e(36 + i, MenueSatz.WB_LAUFEND_MARKT_NAME, MenueSatz.WB_LAUFEND_ERKLAERUNG,
                            "glowstone_dust", ziel, Einsatz.von("ort", l.was()).mit("tag",
                                    l.tag()))
                    : e(36 + i, MenueSatz.WB_LAUFEND_AUSHANG_NAME,
                            MenueSatz.WB_LAUFEND_AUSHANG_ERKLAERUNG, "paper", ziel,
                            Einsatz.von("id", l.id()).mit("text", l.was()).mit("tag",
                                    l.tag())));
        }
        if (lage.verwalter()) {
            e.add(e(8, MenueSatz.WB_TEAM_NAME, MenueSatz.WB_TEAM_ERKLAERUNG, "shears",
                    new Menuetafel.Ziel.Seite(TEAM), Einsatz.keine()));
        }
        e.add(schliessen(49));
        return tafel(lage.figur(), 6, e);
    }

    /** Die eigenen stehenden Shops - je einer ein Knopf zur Dauer. */
    static Menuetafel shops(Lage lage) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(info(lage));
        if (lage.shops().isEmpty()) {
            e.add(e(22, MenueSatz.WB_LEER_NAME, MenueSatz.WB_LEER_ERKLAERUNG, "gray_dye",
                    new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        }
        List<Shop> erste = Menuetafel.seite(lage.shops(), 0, Schmiedmenue.INNEN.size())
                .stuecke();
        for (int i = 0; i < erste.size(); i++) {
            Shop s = erste.get(i);
            e.add(e(Schmiedmenue.INNEN.get(i), MenueSatz.WB_SHOP_NAME,
                    MenueSatz.WB_SHOP_ERKLAERUNG, "chest", new Menuetafel.Ziel.Seite(TAGE
                            + s.nr()), Einsatz.von("nr", s.nr()).mit("ort", s.ort())));
        }
        e.add(zurueck(45, START));
        e.add(schliessen(49));
        return tafel(lage.figur(), 6, e);
    }

    /** Die Dauer der Hervorhebung fuer Shop {@code nr}. */
    static Menuetafel tage(Lage lage, int nr, long jeTag, Preis preis) {
        Shop s = lage.shops().stream().filter(x -> x.nr() == nr).findFirst().orElse(null);
        if (s == null) {
            return shops(lage);
        }
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(e(4, MenueSatz.WB_SHOP_NAME, MenueSatz.WB_SHOP_ERKLAERUNG, "chest",
                new Menuetafel.Ziel.Nichts(), Einsatz.von("nr", s.nr()).mit("ort", s.ort())));
        int fach = 11;
        for (int t : TAGE_KNOEPFE) {
            if (t > lage.marktTage()) {
                break;
            }
            e.add(e(fach++, MenueSatz.WB_TAGE_NAME, MenueSatz.WB_DAUER_ERKLAERUNG, "clock",
                    new Menuetafel.Ziel.Seite(JA_MARKT + nr + ":" + t), Einsatz.von("tage", t)
                            .mit("preis", preis.von(jeTag * t))));
        }
        e.add(zurueck(22, SHOPS));
        return tafel(lage.figur(), 3, e);
    }

    /** Die Wochen einer neuen Aushangzeile - danach fragt der Dialog den Text. */
    static Menuetafel wochen(Lage lage, long jeWoche, Preis preis, String weiter) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(e(4, MenueSatz.WB_AUSHANG_NAME, MenueSatz.WB_AUSHANG_ERKLAERUNG, "writable_book",
                new Menuetafel.Ziel.Nichts(), Einsatz.von("preis", lage.aushangJeWoche())));
        for (int w = 1; w <= lage.aushangWochen() && w <= 7; w++) {
            e.add(e(9 + w, MenueSatz.WB_WOCHEN_NAME, MenueSatz.WB_DAUER_ERKLAERUNG, "clock",
                    new Menuetafel.Ziel.Seite(weiter + w), Einsatz.von("wochen", w)
                            .mit("preis", preis.von(jeWoche * w))));
        }
        e.add(zurueck(22, START));
        return tafel(lage.figur(), 3, e);
    }

    /** Die Bestaetigung: Ja tippt GENAU einen Befehl, Nein fuehrt zurueck. */
    static Menuetafel ja(Lage lage, Menuetafel.Eintrag sache, String preis, String befehl,
                         String zurueck) {
        return Figurmenue.ja(lage.figur(), sache, MenueSatz.ORT_JA_NAME,
                MenueSatz.WB_JA_ERKLAERUNG, Einsatz.von("preis", preis), befehl, zurueck);
    }

    static Menuetafel marktJa(Lage lage, int nr, int tage, String preis) {
        Shop s = lage.shops().stream().filter(x -> x.nr() == nr).findFirst().orElse(null);
        if (s == null) {
            return shops(lage);
        }
        return ja(lage, e(4, MenueSatz.WB_SHOP_NAME, MenueSatz.WB_SHOP_ERKLAERUNG, "chest",
                new Menuetafel.Ziel.Nichts(), Einsatz.von("nr", s.nr()).mit("ort", s.ort())),
                preis, marktBefehl(nr, tage), TAGE + nr);
    }

    static Menuetafel aushangJa(Lage lage, int wochen, String text, String preis) {
        return ja(lage, e(4, MenueSatz.WB_LAUFEND_AUSHANG_NAME,
                        MenueSatz.WB_VORSCHAU_ERKLAERUNG, "paper", new Menuetafel.Ziel.Nichts(),
                        Einsatz.von("id", "-").mit("text", text).mit("wochen", wochen)),
                preis, aushangBefehl(wochen, text), WOCHEN);
    }

    static Menuetafel verlJa(Lage lage, long id, int wochen, String preis) {
        return ja(lage, e(4, MenueSatz.WB_LAUFEND_AUSHANG_NAME,
                        MenueSatz.WB_VORSCHAU_ERKLAERUNG, "paper", new Menuetafel.Ziel.Nichts(),
                        Einsatz.von("id", id).mit("text", text(lage, id)).mit("wochen",
                                wochen)),
                preis, verlBefehl(id, wochen), START);
    }

    private static String text(Lage lage, long id) {
        return lage.laufend().stream().filter(l -> !l.markt() && l.id() == id)
                .map(Laufend::was).findFirst().orElse("-");
    }

    /** Fuers Team: jede Aushangzeile ein Knopf zum Entfernen. */
    static Menuetafel team(Lage lage) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(e(4, MenueSatz.WB_TEAM_NAME, MenueSatz.WB_TEAM_ERKLAERUNG, "shears",
                new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        List<Zeile> erste = Menuetafel.seite(lage.team(), 0, Schmiedmenue.INNEN.size())
                .stuecke();
        for (int i = 0; i < erste.size(); i++) {
            Zeile z = erste.get(i);
            e.add(e(Schmiedmenue.INNEN.get(i), MenueSatz.WB_ENTFERNEN_NAME,
                    MenueSatz.WB_ENTFERNEN_ERKLAERUNG, "paper", new Menuetafel.Ziel.Seite(
                            JA_ENTFERNEN + z.id()), Einsatz.von("id", z.id())
                            .mit("name", z.name()).mit("text", z.text())));
        }
        e.add(zurueck(45, START));
        e.add(schliessen(49));
        return tafel(lage.figur(), 6, e);
    }

    static Menuetafel entfernenJa(Lage lage, long id) {
        Zeile z = lage.team().stream().filter(x -> x.id() == id).findFirst().orElse(null);
        if (z == null || !lage.verwalter()) {
            return start(lage);
        }
        return Figurmenue.ja(lage.figur(), e(4, MenueSatz.WB_ENTFERNEN_NAME,
                        MenueSatz.WB_ENTFERNEN_ERKLAERUNG, "paper", new Menuetafel.Ziel.Nichts(),
                        Einsatz.von("id", z.id()).mit("name", z.name()).mit("text", z.text())),
                MenueSatz.WB_ENTFERNEN_NAME, MenueSatz.WB_ENTFERNEN_ERKLAERUNG,
                Einsatz.von("id", z.id()).mit("name", z.name()).mit("text", z.text()),
                WerbungBefehle.ARGUMENT + " " + WerbungBefehle.ENTFERNEN + " " + id, TEAM);
    }

    static String marktBefehl(int nr, int tage) {
        return WerbungBefehle.ARGUMENT + " " + WerbungBefehle.MARKT + " " + nr + " " + tage
                + " " + WerbungBefehle.BESTAETIGEN;
    }

    /** Nur aus dem gepruefeten, genormten Text gebaut. */
    static String aushangBefehl(int wochen, String text) {
        return WerbungBefehle.ARGUMENT + " " + WerbungBefehle.AUSHANG + " " + wochen + " "
                + text + " " + WerbungBefehle.BESTAETIGEN;
    }

    static String verlBefehl(long id, int wochen) {
        return WerbungBefehle.ARGUMENT + " " + WerbungBefehle.VERLAENGERN + " " + id + " "
                + wochen + " " + WerbungBefehle.BESTAETIGEN;
    }

    /** Zwei Zahlen aus dem Rest eines Seitennamens ({@code 2:7}) - oder null. */
    static long[] zahlen(String rest) {
        String[] t = rest.split(":", -1);
        if (t.length != 2 || Ortsmenues.nummer(t[0]) < 1 || Ortsmenues.nummer(t[1]) < 1) {
            return null;
        }
        return new long[] {Ortsmenues.nummer(t[0]), Ortsmenues.nummer(t[1])};
    }
}
