package de.freimarken.paper;

import de.freimarken.kern.Parzelle;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.bukkit.entity.Player;

/**
 * Das Menue der Figur im Ankunftshaus [R61b]: zum eigenen Grund, ein zufaelliges Feld nehmen,
 * in den Farmwelten "Weit hinaus", ueberall zurueck in die Ankunftswelt.
 *
 * <p>Es tut selbst nichts: Jeder Knopf tippt den Befehl, den es auch von Hand gibt, und dort
 * liegen Recht, Preis und Riegel. Vor allem, was Geld kosten kann, steht eine Ja-Seite.
 */
final class Ankunftsmenue implements Ortsmenues.Ortsseite {

    static final String LISTE = "liste:";
    static final String STAEDTE = "staedte:";
    static final String JA_ZUFALL = "ja-zufall";
    static final String JA_WOLKE = "ja-wolke";
    static final String GRUENDEN = "gruenden";

    /** Die Faecher der Startseite (drei Reihen). */
    static final int HEIM = 10;
    static final int NEHMEN = 12;
    static final int SELBST = 14;
    static final int ALTFURT = 16;
    static final int SCHLIESSEN = 22;
    /** So viele Eintraege traegt eine Listenseite (fuenf Reihen), darunter die Knoepfe. */
    static final int JE_SEITE = 45;

    /** Die Wolkeninseln, soweit das Menue sie braucht. */
    record Wolken(Function<UUID, List<Parzelle>> meine, LongSupplier preis) {
    }

    /** Die Freistaedte, soweit das Menue sie braucht. */
    record Staedte(Function<UUID, List<String>> eigene, Supplier<List<String>> offene,
                   LongSupplier reisepreis, LongSupplier gruendungspreis,
                   BiConsumer<Player, Figurenliste.Figur> namensfenster) {
    }

    private final Supplier<Grundwahl.Grund> parzellen;
    private final Supplier<Grundwahl.Grund> inseln;
    private final Supplier<Optional<Wolken>> wolken;
    private final Supplier<Optional<Staedte>> staedte;
    private final Predicate<Figurenliste.Figur> weit;
    private final String ankunftswelt;
    private final String ankunftsname;
    private final Sprache sprache;
    private final LongFunction<String> betrag;

    Ankunftsmenue(Supplier<Grundwahl.Grund> parzellen, Supplier<Grundwahl.Grund> inseln,
                  Supplier<Optional<Wolken>> wolken, Supplier<Optional<Staedte>> staedte,
                  Predicate<Figurenliste.Figur> weit, String ankunftswelt, String ankunftsname,
                  Sprache sprache) {
        this.parzellen = parzellen;
        this.inseln = inseln;
        this.wolken = wolken;
        this.staedte = staedte;
        this.weit = weit;
        this.ankunftswelt = ankunftswelt;
        this.ankunftsname = ankunftsname;
        this.sprache = sprache;
        this.betrag = sprache::betrag;
    }

    @Override
    public Menuetafel seite(Player wer, Figurenliste.Figur figur, String seite) {
        String welt = figur.welt();
        if (Ankunftshaus.MARKSTADT.welt().equals(welt)) {
            return grundseite(wer, figur, seite, parzellen.get(), "parzelle nehmen");
        }
        if (Ankunftshaus.HAFENWERDER.welt().equals(welt)) {
            return grundseite(wer, figur, seite, inseln.get(), "werder hafen nehmen");
        }
        if (Ankunftshaus.WOLKENWERDER.welt().equals(welt)) {
            return wolkenseite(wer, figur, seite);
        }
        if (Ankunftshaus.FREISTAEDTE.welt().equals(welt)) {
            return staedteseite(wer, figur, seite);
        }
        List<Menuetafel.Eintrag> e = fuss();
        e.add(weit.test(figur)
                ? knopf(NEHMEN, AnkunftsSatz.M_WEIT_NAME, AnkunftsSatz.M_WEIT_ERKLAERUNG,
                        "compass", befehl("warp " + Weitreise.ARGUMENT), Einsatz.keine())
                : knopf(NEHMEN, AnkunftsSatz.M_ENDE_NAME, AnkunftsSatz.M_ENDE_ERKLAERUNG,
                        "gray_dye", new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        return tafel(figur, 3, e);
    }

    // --- Markstadt und Hafenwerder -----------------------------------------------------

    private Menuetafel grundseite(Player wer, Figurenliste.Figur figur, String seite,
                                  Grundwahl.Grund grund, String vonHand) {
        List<Menuetafel.Eintrag> e = fuss();
        if (grund == null || !grund.da()) {
            return tafel(figur, 3, e);
        }
        UUID id = wer.getUniqueId();
        Einsatz was = Einsatz.von("was", sprache.wort(grund.wort(), Einsatz.keine()));
        int anzahl = grund.anzahl(id);
        long preis = grund.preis(id);
        int hoechstens = grund.hoechstens(wer);
        boolean darf = grund.darfNehmen(wer) && anzahl < hoechstens;
        if (JA_ZUFALL.equals(seite) && darf) {
            return Figurmenue.ja(figur.name(), zufall(13, was, preis,
                            new Menuetafel.Ziel.Nichts()), AnkunftsSatz.M_JA_NAME,
                    preis == 0L ? AnkunftsSatz.M_JA_GRATIS : AnkunftsSatz.M_JA_PREIS,
                    preis(preis), Grundwahl.bestaetigung(grund, anzahl, preis),
                    Figurmenue.START);
        }
        List<Parzelle> meine = grund.meine(id);
        if (seite != null && seite.startsWith(LISTE)) {
            return liste(figur, seite, LISTE, meine, (fach, p) -> heim(fach, grund, p));
        }
        if (meine.isEmpty()) {
            e.add(knopf(HEIM, AnkunftsSatz.M_KEINE_NAME, AnkunftsSatz.M_KEINE_ERKLAERUNG,
                    "gray_dye", new Menuetafel.Ziel.Nichts(), was));
        } else if (meine.size() == 1) {
            e.add(heim(HEIM, grund, meine.get(0)));
        } else {
            e.add(knopf(HEIM, AnkunftsSatz.M_LISTE_NAME, AnkunftsSatz.M_LISTE_ERKLAERUNG,
                    "red_bed", new Menuetafel.Ziel.Seite(LISTE + "0"),
                    Einsatz.von("anzahl", meine.size())));
        }
        if (darf) {
            e.add(zufall(NEHMEN, was, preis, new Menuetafel.Ziel.Seite(JA_ZUFALL)));
            e.add(knopf(SELBST, AnkunftsSatz.M_SELBST_NAME, AnkunftsSatz.M_SELBST_ERKLAERUNG,
                    "filled_map", new Menuetafel.Ziel.Nichts(),
                    Einsatz.von("befehl", vonHand)));
        } else if (grund.darfNehmen(wer)) {
            e.add(knopf(NEHMEN, AnkunftsSatz.M_ZUFALL_NAME, AnkunftsSatz.M_ZUFALL_GENUG,
                    "gray_dye", new Menuetafel.Ziel.Nichts(), Einsatz.von("was",
                            sprache.wort(grund.wort(), Einsatz.keine()))
                            .mit("hoechste", hoechstens)));
        }
        return tafel(figur, 3, e);
    }

    private Menuetafel.Eintrag heim(int fach, Grundwahl.Grund grund, Parzelle p) {
        return knopf(fach, AnkunftsSatz.M_HEIM_NAME, AnkunftsSatz.M_HEIM_ERKLAERUNG, "red_bed",
                befehl(grund.befehl() + " " + Grundwahl.HEIM + " " + p.x() + " " + p.z()),
                Einsatz.von("was", sprache.wort(grund.wort(), Einsatz.keine()))
                        .mit("feld", p.x() + "/" + p.z()));
    }

    private Menuetafel.Eintrag zufall(int fach, Einsatz was, long preis,
                                      Menuetafel.Ziel ziel) {
        return knopf(fach, AnkunftsSatz.M_ZUFALL_NAME, preis == 0L
                        ? AnkunftsSatz.M_ZUFALL_GRATIS : AnkunftsSatz.M_ZUFALL_PREIS,
                "grass_block", ziel, preis == 0L ? was : was.mit("preis", betrag.apply(preis)));
    }

    // --- Wolkenwerder ------------------------------------------------------------------

    private Menuetafel wolkenseite(Player wer, Figurenliste.Figur figur, String seite) {
        List<Menuetafel.Eintrag> e = fuss();
        Optional<Wolken> lage = wolken.get();
        if (lage.isEmpty()) {
            return tafel(figur, 3, e);
        }
        long preis = lage.get().preis().getAsLong();
        boolean darf = wer.hasPermission(WolkeBefehle.RECHT_NEHMEN);
        if (JA_WOLKE.equals(seite) && darf) {
            return Figurmenue.ja(figur.name(), wolke(13, preis, new Menuetafel.Ziel.Nichts()),
                    AnkunftsSatz.M_JA_NAME, preis == 0L ? AnkunftsSatz.M_JA_GRATIS
                            : AnkunftsSatz.M_JA_PREIS, preis(preis),
                    WolkeBefehle.ARGUMENT + " nehmen", Figurmenue.START);
        }
        List<Parzelle> meine = lage.get().meine().apply(wer.getUniqueId());
        String was = sprache.wort(AnkunftsSatz.WORT_INSEL, Einsatz.keine());
        e.add(meine.isEmpty()
                ? knopf(HEIM, AnkunftsSatz.M_KEINE_NAME, AnkunftsSatz.M_KEINE_ERKLAERUNG,
                        "gray_dye", new Menuetafel.Ziel.Nichts(), Einsatz.von("was", was))
                : knopf(HEIM, AnkunftsSatz.M_HEIM_NAME, AnkunftsSatz.M_HEIM_ERKLAERUNG,
                        "red_bed", befehl(WolkeBefehle.ARGUMENT + " heim"),
                        Einsatz.von("was", was).mit("feld",
                                meine.get(0).x() + "/" + meine.get(0).z())));
        if (darf) {
            e.add(wolke(NEHMEN, preis, new Menuetafel.Ziel.Seite(JA_WOLKE)));
        }
        return tafel(figur, 3, e);
    }

    private Menuetafel.Eintrag wolke(int fach, long preis, Menuetafel.Ziel ziel) {
        return knopf(fach, AnkunftsSatz.M_WOLKE_NAME, preis == 0L
                ? AnkunftsSatz.M_JA_GRATIS : AnkunftsSatz.M_JA_PREIS, "white_wool", ziel,
                preis(preis));
    }

    // --- Freistaedte -------------------------------------------------------------------

    private Menuetafel staedteseite(Player wer, Figurenliste.Figur figur, String seite) {
        List<Menuetafel.Eintrag> e = fuss();
        Optional<Staedte> gefunden = staedte.get();
        if (gefunden.isEmpty()) {
            return tafel(figur, 3, e);
        }
        Staedte lage = gefunden.get();
        boolean darfGruenden = wer.hasPermission(FreistadtBefehle.RECHT_GRUENDEN);
        if (GRUENDEN.equals(seite) && darfGruenden) {
            lage.namensfenster().accept(wer, figur);
            return null;
        }
        List<String> eigene = lage.eigene().apply(wer.getUniqueId());
        if (seite != null && seite.startsWith(STAEDTE)) {
            return liste(figur, seite, STAEDTE, lage.offene().get(), (fach, name) ->
                    stadt(fach, name, eigene.contains(name), lage.reisepreis().getAsLong()));
        }
        if (seite != null && seite.startsWith(LISTE)) {
            return liste(figur, seite, LISTE, eigene, (fach, name) -> stadt(fach, name, true, 0L));
        }
        if (eigene.size() == 1) {
            e.add(stadt(HEIM, eigene.get(0), true, 0L));
        } else if (eigene.size() > 1) {
            e.add(knopf(HEIM, AnkunftsSatz.M_LISTE_NAME, AnkunftsSatz.M_LISTE_ERKLAERUNG,
                    "red_bed", new Menuetafel.Ziel.Seite(LISTE + "0"),
                    Einsatz.von("anzahl", eigene.size())));
        }
        if (darfGruenden) {
            e.add(knopf(NEHMEN, AnkunftsSatz.M_GRUENDEN_NAME,
                    AnkunftsSatz.M_GRUENDEN_ERKLAERUNG, "writable_book",
                    new Menuetafel.Ziel.Seite(GRUENDEN), Einsatz.von("preis",
                            betrag.apply(lage.gruendungspreis().getAsLong()))));
        }
        e.add(knopf(SELBST, AnkunftsSatz.M_STAEDTE_NAME, AnkunftsSatz.M_STAEDTE_ERKLAERUNG,
                "oak_sign", new Menuetafel.Ziel.Seite(STAEDTE + "0"),
                Einsatz.von("anzahl", lage.offene().get().size())));
        return tafel(figur, 3, e);
    }

    private Menuetafel.Eintrag stadt(int fach, String name, boolean eigene, long preis) {
        Menuetafel.Ziel ziel = befehl("warp freistadt " + name);
        return eigene
                ? knopf(fach, AnkunftsSatz.M_STADT_NAME, AnkunftsSatz.M_HEIM_ERKLAERUNG,
                        "red_bed", ziel, Einsatz.von("name", name))
                : knopf(fach, AnkunftsSatz.M_STADT_NAME, AnkunftsSatz.M_STADT_ERKLAERUNG,
                        "oak_sign", ziel, Einsatz.von("name", name)
                                .mit("preis", betrag.apply(preis)));
    }

    /** Der Weg zurueck auf eine Seite - {@code Ortsmenues::oeffneSeite}. */
    interface Oeffner {
        boolean oeffne(Player wer, Figurenliste.Figur figur, String seite);
    }

    /**
     * Fragt den Namen in einem Fenster und tippt dann {@code /freistadt gruenden <name>} -
     * der Befehl prueft den Namen, nennt den Preis und verlangt die Bestaetigung.
     */
    static void frageStadtname(Player wer, Figurenliste.Figur figur, Dialogeingabe fenster,
                               Spaeter spaeter, Oeffner oeffner) {
        wer.closeInventory();
        spaeter.in(1L, () -> {
            if (wer.isOnline()) {
                fenster.frage(wer, stadtnamenfrage(), List.of(),
                        text -> wer.performCommand("freistadt gruenden " + text.trim()),
                        p -> oeffner.oeffne(p, figur, Figurmenue.START));
            }
        });
    }

    /** EIN Wort aus den Zeichen, die der Befehl liest - ein Leerzeichen waere ein Argument. */
    static Texteingabe stadtnamenfrage() {
        return new Texteingabe(AnkunftsSatz.FENSTER_TITEL, AnkunftsSatz.FENSTER_FELD,
                Einsatz.keine(), Stadtmenue.NAME_LAENGE, text -> text.matches("[A-Za-z0-9_-]+"),
                "");
    }

    // --- Bausteine ---------------------------------------------------------------------

    private interface Zeichner<T> {
        Menuetafel.Eintrag knopf(int fach, T stueck);
    }

    /** Eine blaetterbare Liste; {@code seite} ist Vorsilbe plus Seitenzahl. */
    private <T> Menuetafel liste(Figurenliste.Figur figur, String seite, String vorsilbe,
                                 List<T> alle, Zeichner<T> zeichner) {
        int nr;
        try {
            nr = Integer.parseInt(seite.substring(vorsilbe.length()));
        } catch (NumberFormatException keineZahl) {
            nr = 0;
        }
        var schnitt = Menuetafel.seite(alle, nr, JE_SEITE);
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        for (int i = 0; i < schnitt.stuecke().size(); i++) {
            e.add(zeichner.knopf(i, schnitt.stuecke().get(i)));
        }
        Einsatz zahlen = Einsatz.von("seite", schnitt.nr() + 1).mit("seiten", schnitt.seiten());
        if (schnitt.zurueck()) {
            e.add(knopf(48, SchmiedSatz.MENUE_BLAETTERN_ZURUECK,
                    SchmiedSatz.MENUE_BLAETTERN_ERKLAERUNG, "arrow",
                    new Menuetafel.Ziel.Seite(vorsilbe + (schnitt.nr() - 1)), zahlen));
        }
        if (schnitt.vor()) {
            e.add(knopf(50, SchmiedSatz.MENUE_BLAETTERN_VOR,
                    SchmiedSatz.MENUE_BLAETTERN_ERKLAERUNG, "arrow",
                    new Menuetafel.Ziel.Seite(vorsilbe + (schnitt.nr() + 1)), zahlen));
        }
        e.add(knopf(49, MenueSatz.FG_ZURUECK_NAME, MenueSatz.FG_ZURUECK_ERKLAERUNG, "barrier",
                new Menuetafel.Ziel.Seite(Figurmenue.START), Einsatz.keine()));
        return tafel(figur, 6, e);
    }

    /** Was auf jeder Startseite steht: zurueck in die Ankunftswelt, schliessen. */
    private List<Menuetafel.Eintrag> fuss() {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(knopf(ALTFURT, AnkunftsSatz.M_ALTFURT_NAME, AnkunftsSatz.M_ALTFURT_ERKLAERUNG,
                "ender_pearl", befehl("warp " + ankunftswelt),
                Einsatz.von("welt", ankunftsname)));
        e.add(knopf(SCHLIESSEN, MenueSatz.ORT_SCHLIESSEN_NAME,
                MenueSatz.ORT_SCHLIESSEN_ERKLAERUNG, "barrier",
                new Menuetafel.Ziel.Schliessen(), Einsatz.keine()));
        return e;
    }

    private Einsatz preis(long preis) {
        return preis == 0L ? Einsatz.keine() : Einsatz.von("preis", betrag.apply(preis));
    }

    private static Menuetafel.Ziel befehl(String text) {
        return new Menuetafel.Ziel.Befehl(text);
    }

    private static Menuetafel.Eintrag knopf(int fach, Satz name, Satz erklaerung, String ding,
                                            Menuetafel.Ziel ziel, Einsatz werte) {
        return new Menuetafel.Eintrag(fach, name, erklaerung, ding, ziel, werte);
    }

    private static Menuetafel tafel(Figurenliste.Figur figur, int zeilen,
                                    List<Menuetafel.Eintrag> e) {
        return new Menuetafel(MenueSatz.FG_TITEL, zeilen, e,
                Einsatz.von("name", figur.name()));
    }
}
