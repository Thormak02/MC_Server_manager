package de.freimarken.paper;

import de.freimarken.kern.Punktzeile;
import de.freimarken.kern.Wettbewerbsbuch;
import de.freimarken.kern.Wettbewerbswerte;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.Supplier;

/**
 * DIE SEITE "ANGELWETTBEWERB" [R50 F50] - das Ortsmenue des Wettbewerbs (die Figur mit
 * {@code menue: wettbewerb}, in Altfurt am Hafen): das Fenster heute in Ortszeit, Startgeld
 * und Topf, der Knopf "Anmelden" und die Rangliste in Kurzform.
 *
 * <p><b>Der Knopf meldet nicht selbst an.</b> Er ist ein {@link Menuetafel.Ziel.Befehl} auf
 * {@code wettbewerb anmelden}: {@link Menuewache} tippt ihn, und es laeuft
 * {@link WettbewerbBefehle} mit seinem Buch, dem Startgeld-Abzug und dem Haken nach der
 * Anmeldung (die Angel-Faehigkeiten enden) - kein zweiter Geldweg. {@code ersterBefehl} und
 * das Schliessen des Fensters lassen je Fenster hoechstens EINE Anmeldung durch.
 *
 * <p>Gezeichnet wird bei JEDEM Oeffnen aus {@code wettbewerb.*} ({@code buch.werte()}); die
 * Zeitrechnung (naechster Beginn, Uhrzeit) kommt ueber Naehte vom Befehl, damit Seite und
 * Chat dieselben Worte nennen.
 */
final class Wettbewerbsseite {

    /** Die Seiten dieser Tafel beginnen so - alles andere gehoert der Figur. */
    static final String SEITE = "wb:";
    static final String START = SEITE + "start";
    /** Die Faecher der Seite (drei Reihen). */
    static final int FENSTER = 10;
    static final int TOPF = 12;
    static final int ANMELDEN = 14;
    static final int RANGLISTE = 16;
    /** Wie viele Plaetze die Kurzliste nennt. */
    static final int PLAETZE = 3;

    /** Der Befehl, den der Knopf tippt - derselbe Zweig wie von Hand. */
    static final String BEFEHL = WettbewerbBefehle.ARGUMENT + " " + WettbewerbBefehle.ANMELDEN;

    private final Supplier<Wettbewerbsbuch> buch;
    private final Supplier<Instant> jetzt;
    private final LongFunction<String> betrag;
    private final Function<Wettbewerbswerte, String> beginn;
    private final Function<Instant, String> uhrzeit;
    private final Blocktext.Namensgeber namen;

    Wettbewerbsseite(Supplier<Wettbewerbsbuch> buch, Supplier<Instant> jetzt,
                     LongFunction<String> betrag, Function<Wettbewerbswerte, String> beginn,
                     Function<Instant, String> uhrzeit, Blocktext.Namensgeber namen) {
        this.buch = buch;
        this.jetzt = jetzt;
        this.betrag = betrag;
        this.beginn = beginn;
        this.uhrzeit = uhrzeit;
        this.namen = namen;
    }

    /** Die Seite fuer diesen Spieler. */
    Menuetafel seite(UUID wer) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        Wettbewerbsbuch b = buch.get();
        Wettbewerbswerte w = b == null ? null : b.werte();
        if (w == null || !w.greift()) {
            e.add(nur(FENSTER, WettbewerbSatz.MENUE_FENSTER_NAME,
                    WettbewerbSatz.MENUE_FENSTER_AUS, "barrier", Einsatz.keine()));
            return new Menuetafel(WettbewerbSatz.MENUE_TITEL, 3, e);
        }
        Instant nun = jetzt.get();
        Wettbewerbsbuch.Auskunft a;
        Optional<Wettbewerbswerte.Lauf> offen;
        try {
            // Dieselben Fragen wie /wettbewerb: ohne etwas zu tun.
            a = b.frage(wer, nun);
            offen = b.offenerLauf(nun);
        } catch (RuntimeException gestoert) {
            e.add(nur(FENSTER, WettbewerbSatz.MENUE_FENSTER_NAME,
                    WettbewerbSatz.MENUE_STOERUNG, "barrier", Einsatz.keine()));
            return new Menuetafel(WettbewerbSatz.MENUE_TITEL, 3, e);
        }
        if (offen.isPresent()) {
            e.add(nur(FENSTER, WettbewerbSatz.MENUE_FENSTER_NAME,
                    WettbewerbSatz.MENUE_FENSTER_OFFEN, "clock",
                    Einsatz.von("bis", uhrzeit.apply(offen.get().ende()))));
        } else {
            e.add(nur(FENSTER, WettbewerbSatz.MENUE_FENSTER_NAME,
                    WettbewerbSatz.MENUE_FENSTER_GESCHLOSSEN, "clock",
                    Einsatz.von("beginn", beginn.apply(w))));
        }
        e.add(nur(TOPF, WettbewerbSatz.MENUE_TOPF_NAME, WettbewerbSatz.MENUE_TOPF_ERKLAERUNG,
                "gold_ingot", Einsatz.von("startgeld", betrag.apply(w.startgeld()))
                        .mit("topf", betrag.apply(a.topf()))
                        .mit("teilnehmer", a.rangliste().size())));
        if (a.dabei()) {
            Punktzeile eigene = a.eigene().orElseThrow();
            e.add(nur(ANMELDEN, WettbewerbSatz.MENUE_DABEI_NAME,
                    WettbewerbSatz.MENUE_DABEI_ERKLAERUNG, "fishing_rod",
                    Einsatz.von("punkte", eigene.punkte())
                            .mit("platz", 1 + a.rangliste().indexOf(eigene))));
        } else if (offen.isPresent()) {
            e.add(new Menuetafel.Eintrag(ANMELDEN, WettbewerbSatz.MENUE_ANMELDEN_NAME,
                    WettbewerbSatz.MENUE_ANMELDEN_ERKLAERUNG, "fishing_rod",
                    new Menuetafel.Ziel.Befehl(BEFEHL),
                    Einsatz.von("startgeld", betrag.apply(w.startgeld()))));
        }
        e.add(a.rangliste().isEmpty()
                ? nur(RANGLISTE, WettbewerbSatz.MENUE_RANG_NAME,
                        WettbewerbSatz.MENUE_RANG_LEER, "book", Einsatz.keine())
                : nur(RANGLISTE, WettbewerbSatz.MENUE_RANG_NAME,
                        WettbewerbSatz.MENUE_RANG_ERKLAERUNG, "book",
                        Einsatz.von("liste", kurzliste(a.rangliste()))));
        return new Menuetafel(WettbewerbSatz.MENUE_TITEL, 3, e);
    }

    /** Die ersten {@link #PLAETZE} Plaetze als eine Zeile: "1. Anna (12), 2. Bert (7)". */
    String kurzliste(List<Punktzeile> rangliste) {
        List<String> teile = new ArrayList<>();
        for (int i = 0; i < rangliste.size() && i < PLAETZE; i++) {
            Punktzeile z = rangliste.get(i);
            teile.add((i + 1) + ". " + namen.von(z.spieler()) + " (" + z.punkte() + ")");
        }
        return String.join(", ", teile);
    }

    private static Menuetafel.Eintrag nur(int fach, Satz name, Satz erklaerung,
                                          String gegenstand, Einsatz einsatz) {
        return new Menuetafel.Eintrag(fach, name, erklaerung, gegenstand,
                new Menuetafel.Ziel.Nichts(), einsatz);
    }
}
