package de.freimarken.paper;

import de.freimarken.kern.Lotteriebuch;
import de.freimarken.kern.Lotteriewerte;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.LongFunction;
import java.util.function.Supplier;

/**
 * DIE SEITE "LOTTERIE" [R50 F50] - das Ortsmenue der Lotterie: ob heute noch ein Gratislos da
 * ist, was das naechste Los kostet, ein Auszug der Gewinnliste und der Knopf "Los ziehen".
 *
 * <p><b>Der Knopf zieht nicht selbst.</b> Er ist ein {@link Menuetafel.Ziel.Befehl} auf
 * {@code lotterie ziehen}: {@link Menuewache} tippt ihn fuer den Spieler, und es laeuft
 * {@link LotterieBefehle} mit seinem Riegel vor dem Wurf, seiner Steuer- und Platzpruefung
 * und seinem einen Zug im Kern - kein zweiter Geldweg. Dazu kommt der Riegel des Menues:
 * {@code Menuehalter.ersterBefehl} laesst je Fenster hoechstens EINEN Befehl durch und das
 * Fenster schliesst - ein Doppelklick zieht also nie zwei Lose.
 *
 * <p>Zwei Orte nutzen die Seite: die Figur mit {@code menue: lotterie} (die Seite IST ihre
 * Startseite, ohne Zurueck) und der Kontorschreiber ({@code menue: auftragsbrett}), dessen
 * Liste einen Knopf "Lotterie" bekommt ({@link #mitKnopf}); dort fuehrt Zurueck zur Liste.
 * Die Seite liest {@code lotterie.*} bei JEDEM Zeichnen ({@code buch.werte()}), ein
 * {@code /freimarken neuladen} wirkt also sofort.
 */
final class Lotterieseite {

    /** Die Seiten dieser Tafel beginnen so - alles andere gehoert der Figur. */
    static final String SEITE = "lo:";
    static final String START = SEITE + "start";
    /** Das Fach des Knopfes auf der Liste des Kontorschreibers (vierte Reihe, zweite Luecke). */
    static final int KNOPF = 30;
    /** Die Faecher der Seite (drei Reihen). */
    static final int LOS = 10;
    static final int GEWINNE = 12;
    static final int ZIEHEN = 16;
    static final int ZURUECK = 22;
    /** Wie viele Gewinne der Auszug nennt - die schwersten zuerst. */
    static final int GEWINNE_IM_AUSZUG = 5;

    private final Supplier<Lotteriebuch> buch;
    private final Supplier<Instant> jetzt;
    private final LongFunction<String> betrag;

    Lotterieseite(Supplier<Lotteriebuch> buch, Supplier<Instant> jetzt,
                  LongFunction<String> betrag) {
        this.buch = buch;
        this.jetzt = jetzt;
        this.betrag = betrag;
    }

    /**
     * Die Seite fuer diesen Spieler.
     *
     * @param mitZurueck ob unten "Zurueck" steht (beim Kontorschreiber ja, an der eigenen
     *                   Figur nein)
     */
    Menuetafel seite(UUID wer, boolean mitZurueck) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        Lotteriebuch b = buch.get();
        Lotteriewerte w = b == null ? null : b.werte();
        if (w == null || !w.greift()) {
            e.add(new Menuetafel.Eintrag(LOS, LotterieSatz.MENUE_LOS_NAME,
                    LotterieSatz.MENUE_LOS_AUS, "barrier", new Menuetafel.Ziel.Nichts(),
                    Einsatz.keine()));
        } else {
            lesen(e, b, w, wer);
        }
        if (mitZurueck) {
            e.add(new Menuetafel.Eintrag(ZURUECK, MenueSatz.FG_ZURUECK_NAME,
                    MenueSatz.FG_ZURUECK_ERKLAERUNG, "arrow",
                    new Menuetafel.Ziel.Seite(Figurmenue.START), Einsatz.keine()));
        }
        return new Menuetafel(LotterieSatz.MENUE_TITEL, 3, e);
    }

    /** Stand, Gewinnliste und Knopf - nur wenn die Lotterie greift. */
    private void lesen(List<Menuetafel.Eintrag> e, Lotteriebuch b, Lotteriewerte w, UUID wer) {
        Lotteriebuch.Auskunft a;
        try {
            // Dieselbe Frage wie /lotterie: ohne etwas zu tun.
            a = b.frage(wer, jetzt.get());
        } catch (RuntimeException gestoert) {
            e.add(new Menuetafel.Eintrag(LOS, LotterieSatz.MENUE_LOS_NAME,
                    LotterieSatz.MENUE_LOS_STOERUNG, "barrier", new Menuetafel.Ziel.Nichts(),
                    Einsatz.keine()));
            return;
        }
        Einsatz zahlen = Einsatz.von("gezogen", a.loseHeute()).mit("hoechste",
                w.hoechsteLoseJeTag());
        if (!a.nochEines()) {
            e.add(new Menuetafel.Eintrag(LOS, LotterieSatz.MENUE_LOS_NAME,
                    LotterieSatz.MENUE_LOS_GENUG, "barrier", new Menuetafel.Ziel.Nichts(),
                    Einsatz.von("hoechste", w.hoechsteLoseJeTag())));
        } else if (a.preis() == 0L) {
            e.add(new Menuetafel.Eintrag(LOS, LotterieSatz.MENUE_LOS_NAME,
                    LotterieSatz.MENUE_LOS_GRATIS, "paper", new Menuetafel.Ziel.Nichts(),
                    zahlen));
        } else {
            e.add(new Menuetafel.Eintrag(LOS, LotterieSatz.MENUE_LOS_NAME,
                    LotterieSatz.MENUE_LOS_PREIS, "gold_ingot", new Menuetafel.Ziel.Nichts(),
                    zahlen.mit("preis", betrag.apply(a.preis()))));
        }
        e.add(new Menuetafel.Eintrag(GEWINNE, LotterieSatz.MENUE_GEWINNE_NAME,
                LotterieSatz.MENUE_GEWINNE_ERKLAERUNG, "chest", new Menuetafel.Ziel.Nichts(),
                Einsatz.von("liste", auszug(w))));
        // Der Knopf nur, wenn ein Zug moeglich ist: DERSELBE Riegel wie im Befehl (greift,
        // Gewichtsumme, noch eines heute) - sonst sagt der Befehl "aus", und der Knopf lockte.
        if (a.nochEines() && w.gewichtsumme() > 0L) {
            e.add(new Menuetafel.Eintrag(ZIEHEN, LotterieSatz.MENUE_ZIEHEN_NAME,
                    LotterieSatz.MENUE_ZIEHEN_ERKLAERUNG, "emerald",
                    new Menuetafel.Ziel.Befehl(BEFEHL), Einsatz.keine()));
        }
    }

    /** Der Befehl, den der Knopf tippt - derselbe Zweig wie von Hand. */
    static final String BEFEHL = LotterieBefehle.ARGUMENT + " " + LotterieBefehle.ZIEHEN;

    /** Der Auszug der Gewinnliste: die haeufigsten zuerst, hoechstens {@link #GEWINNE_IM_AUSZUG}. */
    String auszug(Lotteriewerte w) {
        List<Lotteriewerte.Gewinn> alle = new ArrayList<>(w.gewinne());
        alle.sort(Comparator.comparingInt(Lotteriewerte.Gewinn::gewicht).reversed()
                .thenComparing(Lotteriewerte.Gewinn::schluessel));
        List<String> teile = new ArrayList<>();
        for (Lotteriewerte.Gewinn g : alle) {
            if (teile.size() >= GEWINNE_IM_AUSZUG) {
                break;
            }
            teile.add(g.art() == Lotteriewerte.Art.MARK ? betrag.apply(g.menge())
                    : g.menge() + " x " + g.imSpiel());
        }
        String text = String.join(", ", teile);
        return alle.size() > teile.size() ? text + " ..." : text;
    }

    /**
     * Die Liste des Kontorschreibers mit dem Knopf "Lotterie" - nur wenn die Lotterie greift,
     * die Liste vier Reihen hat und das Fach frei ist; sonst unveraendert (auch {@code null}).
     */
    Menuetafel mitKnopf(Menuetafel tafel) {
        Lotteriebuch b = buch.get();
        if (tafel == null || b == null || !b.werte().greift() || tafel.zeilen() < 4
                || tafel.eintraege().stream().anyMatch(e -> e.fach() == KNOPF)) {
            return tafel;
        }
        List<Menuetafel.Eintrag> alle = new ArrayList<>(tafel.eintraege());
        alle.add(new Menuetafel.Eintrag(KNOPF, LotterieSatz.MENUE_KNOPF_NAME,
                LotterieSatz.MENUE_KNOPF_ERKLAERUNG, "paper",
                new Menuetafel.Ziel.Seite(START), Einsatz.keine()));
        return new Menuetafel(tafel.titel(), tafel.zeilen(), alle, tafel.titelwerte());
    }
}
