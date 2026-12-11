package de.freimarken.paper;

import de.freimarken.kern.Gedenkablage;
import de.freimarken.kern.Gedenkbuch;
import de.freimarken.kern.Gedenkwerte;
import de.freimarken.kern.Klartext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Die Gedenktafeln im Menue des Spendenverwalters [09.12.2026, D2, D12]: die Seite
 * "Stiften" (Text per Dialog, Bestaetigen-Seite mit gemerktem Angebot) und die Team-Seite
 * "Antraege" (Recht {@link #RECHT}: freigeben, ablehnen mit Grund, entfernen).
 *
 * <p>Der Text steht NIE in einem Seitennamen oder Befehl: Er kommt aus dem Dialog und wird
 * als Angebot gemerkt; der Ja-Knopf fuehrt zur Seite {@link #TU}, die das gemerkte Angebot
 * bucht. Ein Riegel, der ablehnt, laesst das Angebot stehen; erst die gelungene Buchung
 * verbraucht es (Lehre angebot-erst-nach-dem-riegel-verbrauchen). Ungewiss heisst
 * "vielleicht gebucht" - das Angebot ist dann weg, damit niemand doppelt zahlt.
 *
 * <p>Die Weiche "kommt bald" steht an EINER Stelle ({@link #stiftenOffen}): Ohne Tafel am
 * Ort zahlte ein Spieler und saehe nach der Freigabe nichts.
 */
final class Gedenkseiten {

    static final String VORSILBE = "gd-";
    static final String STIFTEN = "gd-stiften";
    static final String JA = "gd-ja";
    static final String TU = "gd-tu";
    static final String TEAM = "gd-team";
    static final String ANTRAG = "gd-antrag:";
    static final String STEHT = "gd-steht:";
    static final String FREIGEBEN = "gd-frei:";
    static final String ABLEHNEN = "gd-ablehnen:";
    static final String ENTFERNEN = "gd-entfernen:";
    /** Das Recht der Team-Seite (plugin.yml, default op). */
    static final String RECHT = "freimarken.gedenken.verwalten";
    static final int FACH_STIFTEN = 45;
    static final int FACH_TEAM = 53;
    /** Die Statue [D15]: Knopf auf der Startseite, Vorlagen-Seite, Vorlage waehlen. */
    static final int FACH_STATUE = 46;
    static final String STATUE = "gd-statue";
    static final String VORLAGE = "gd-vorlage:";
    /** [neu setzen] [D18]: die Ja-Seite einer stehenden Statue und die Tat (Recht wie Team). */
    static final String NEU = "gd-neu:";
    static final String NEU_TU = "gd-neutu:";
    /** [raeumen] [D26]: die Tat auf einem Sockel ohne stehende Statue (Recht wie Team). */
    static final String RAEUMEN = "gd-raeumen:";

    /**
     * Was der Spieler gemerkt hat: genau dieser Text zu genau diesem Preis. Bei einer Statue
     * [D15] die Vorlage und als Text die Figur (gebucht wird ohne Text).
     */
    record Angebot(String text, long preis, String vorlage) {

        Angebot(String text, long preis) {
            this(text, preis, null);
        }
    }

    /** Die Antwort einer Tat: ein Satz - oder {@code neueSeite} (neuer Preis, neue Ja-Seite). */
    record Antwort(GedenkSatz satz, Einsatz einsatz, boolean neueSeite) {

        static Antwort satz(GedenkSatz satz, Einsatz einsatz) {
            return new Antwort(satz, einsatz, false);
        }
    }

    private final Gedenkbuch buch;
    private final Sprache sprache;
    private final Dialogeingabe eingabe;
    private final Spaeter spaeter;
    private final Stallmenue.Seitenoeffner oeffner;
    private final BooleanSupplier tafelDa;
    /** Zeichnet die Tafeln am Ort; liefert, ob gezeichnet wurde [D21]. */
    private final BooleanSupplier zeichne;
    private final Blocktext.Namensgeber namen;
    private final Supplier<Instant> jetzt;
    private final Function<UUID, Player> spielerVon;
    private final Map<UUID, Angebot> gemerkt = new ConcurrentHashMap<>();
    /** Die Statuen [D15] - {@code null}, bis das Plugin sie gibt: dann "kommt bald". */
    private volatile Statuenbau statuen;
    /**
     * Steht eine Tafel am Ort [D23] (Gedenktafel.steht)? Bis das Plugin sie gibt: ja - der
     * Beitritt meldet dann wie vor D23 (lieber zu frueh als nie).
     */
    private volatile Predicate<Gedenkablage.Eintrag> tafelSteht = e -> true;
    /**
     * Hat ein Tafelplatz einen Ort [D28] (Gedenktafel.hatOrt)? Bis das Plugin sie gibt: ja -
     * dann wie vor D28 (tafelDa allein).
     */
    private volatile Predicate<String> hatOrt = platz -> true;

    Gedenkseiten(Gedenkbuch buch, Sprache sprache, Dialogeingabe eingabe, Spaeter spaeter,
                 Stallmenue.Seitenoeffner oeffner, BooleanSupplier tafelDa,
                 BooleanSupplier zeichne,
                 Blocktext.Namensgeber namen, Supplier<Instant> jetzt,
                 Function<UUID, Player> spielerVon) {
        this.buch = buch;
        this.sprache = sprache;
        this.eingabe = eingabe;
        this.spaeter = spaeter;
        this.oeffner = oeffner;
        this.tafelDa = tafelDa == null ? () -> false : tafelDa;
        this.zeichne = zeichne == null ? () -> false : zeichne;
        this.namen = namen;
        this.jetzt = jetzt;
        this.spielerVon = spielerVon == null ? wer -> null : spielerVon;
    }

    /** DIE Weiche: Stiften nur, wenn eine Tafel am Ort den Text auch zeigt. */
    boolean stiftenOffen() {
        return tafelDa.getAsBoolean();
    }

    /** Gibt die Statuen [D15] - beim Start, aus richteBahnDEin. */
    void gibStatuen(Statuenbau s) {
        this.statuen = s;
    }

    /** Gibt die Frage "steht die Tafel am Ort?" [D23] - beim Start, aus richteBahnDEin. */
    void gibTafelfrage(Predicate<Gedenkablage.Eintrag> steht) {
        if (steht != null) {
            this.tafelSteht = steht;
        }
    }

    /** Gibt die Frage "hat der Platz einen Ort?" [D28] - beim Start, aus richteBahnDEin. */
    void gibOrtfrage(Predicate<String> ort) {
        if (ort != null) {
            this.hatOrt = ort;
        }
    }

    /**
     * DIE Weiche der Statue [D15]: Welt, Sockel, eine gueltige Vorlage UND eine Stelle fuer
     * die Inschrift (dieselbe Zeichenstelle wie die Tafel). Sonst "kommt bald".
     */
    boolean statueOffen() {
        Statuenbau s = statuen;
        return s != null && s.offen();
    }

    /**
     * Merkt die Statue nach der Vorlage {@code schluessel} [D15] - dieselben Riegel wie das
     * Stiften ohne Geld; {@code null} heisst: Ja-Seite.
     */
    Antwort merkeStatue(UUID wer, String schluessel) {
        Statuenbau s = statuen;
        if (s == null || !s.offen()) {
            return Antwort.satz(GedenkSatz.KNOPF_STATUE_BALD, Einsatz.keine());
        }
        Gedenkbuch.Antwort a = buch.bieteStatue(wer, schluessel, "");
        if (a.bescheid() != Gedenkbuch.Bescheid.ANGEBOT) {
            return absage(a.bescheid(), a.preis());
        }
        gemerkt.put(wer, new Angebot(s.figur(schluessel), a.preis(), schluessel));
        return null;
    }

    /** Das gemerkte Angebot - fuer die Proben. */
    Optional<Angebot> gemerkt(UUID wer) {
        return Optional.ofNullable(gemerkt.get(wer));
    }

    // --- Stiften (ohne Server pruefbar) ---------------------------------------------------

    /** Prueft den Text aus dem Dialog und merkt das Angebot; {@code null} heisst: Ja-Seite. */
    Antwort merke(UUID wer, String roh) {
        Optional<String> text = Gedenkbuch.pruefeText(roh);
        if (text.isEmpty()) {
            return absage(Gedenkbuch.Bescheid.UNGUELTIG, 0L);
        }
        Gedenkbuch.Antwort a = buch.biete(wer, text.get());
        if (a.bescheid() != Gedenkbuch.Bescheid.ANGEBOT) {
            return absage(a.bescheid(), a.preis());
        }
        gemerkt.put(wer, new Angebot(text.get(), a.preis()));
        return null;
    }

    /** Bucht das gemerkte Angebot; {@code null} heisst: keines gemerkt. */
    Antwort bestaetige(UUID wer) {
        Angebot g = gemerkt.get(wer);
        if (g == null) {
            return null;
        }
        Gedenkbuch.Antwort a = g.vorlage() == null
                ? buch.stifte(wer, g.text(), g.preis(), jetzt.get())
                : buch.stifteStatue(wer, g.vorlage(), "", g.preis(), jetzt.get());
        switch (a.bescheid()) {
            case ERLEDIGT -> {
                gemerkt.remove(wer, g);
                return Antwort.satz(GedenkSatz.BEANTRAGT, Einsatz.von("preis",
                        sprache.betrag(a.preis())));
            }
            case NEUES_ANGEBOT -> {
                gemerkt.put(wer, new Angebot(g.text(), a.preis(), g.vorlage()));
                return new Antwort(null, Einsatz.keine(), true);
            }
            case UNGEWISS -> {
                // Vielleicht gebucht: das Angebot weg, damit kein zweiter Klick zahlt.
                gemerkt.remove(wer, g);
                return Antwort.satz(GedenkSatz.UNGEWISS, Einsatz.keine());
            }
            default -> {
                return absage(a.bescheid(), a.preis());
            }
        }
    }

    /** Die Absage je Bescheid - die Zuordnung steht hier, beim Verbraucher der Saetze. */
    private Antwort absage(Gedenkbuch.Bescheid bescheid, long preis) {
        return switch (bescheid) {
            case AUS -> Antwort.satz(GedenkSatz.AUS, Einsatz.keine());
            case STEUERSCHULD -> Antwort.satz(GedenkSatz.STEUERSCHULD, Einsatz.keine());
            case KEINE_PLAETZE -> Antwort.satz(GedenkSatz.KEINE_PLAETZE, Einsatz.keine());
            case ZU_WENIG_GELD -> Antwort.satz(GedenkSatz.ZU_WENIG_GELD,
                    Einsatz.von("preis", sprache.betrag(preis)));
            case UNGEWISS -> Antwort.satz(GedenkSatz.UNGEWISS, Einsatz.keine());
            case VORLAGE_UNBEKANNT -> Antwort.satz(GedenkSatz.VORLAGE_UNBEKANNT,
                    Einsatz.keine());
            default -> Antwort.satz(GedenkSatz.UNGUELTIG, Einsatz.von("zeilen",
                    Gedenkbuch.ZEILEN).mit("zeichen", Gedenkbuch.ZEICHEN_JE_ZEILE));
        };
    }

    // --- Team (ohne Server pruefbar) ------------------------------------------------------

    /**
     * Eine Team-Tat: {@link #FREIGEBEN}, {@link #ABLEHNEN} oder {@link #ENTFERNEN}. Ohne Recht
     * geschieht nichts ({@code null}). Nach Freigeben und Entfernen wird die Tafel gezeichnet.
     * Misslingt das Zeichnen, sagt es dem Team ein eigener Satz [D21 Freigeben, D23 Entfernen].
     */
    Antwort teamTat(UUID team, boolean darf, String tat, long nr, String grund) {
        if (!darf) {
            return null;
        }
        if (NEU_TU.equals(tat)) {
            return neuSetzen(nr);
        }
        Instant nun = jetzt.get();
        // [D15] Der Sockel VOR dem Entfernen: danach ist der Platz frei (platz = NULL).
        Optional<Gedenkablage.Eintrag> vorher = ENTFERNEN.equals(tat) ? frisch(nr)
                : Optional.empty();
        Gedenkbuch.Antwort a;
        if (FREIGEBEN.equals(tat)) {
            // [D16, Pruefer 15] Eine Statue nur freigeben, wenn sie baubar ist - DIESELBE
            // Frage wie der graue Knopf (nichtBaubar). Ein Lesefehler gibt nichts frei.
            Optional<Gedenkablage.Eintrag> antrag;
            try {
                antrag = buch.antrag(nr);
            } catch (RuntimeException gestoert) {
                return Antwort.satz(GedenkSatz.TEAM_UNGEWISS, Einsatz.keine());
            }
            GedenkSatz hindernis = antrag.map(this::nichtBaubar).orElse(null);
            if (hindernis != null) {
                return Antwort.satz(hindernis, Einsatz.keine());
            }
            a = buch.freigeben(nr, team, nun);
        } else if (ABLEHNEN.equals(tat)) {
            a = buch.ablehnen(nr, team, nun, grund);
        } else if (ENTFERNEN.equals(tat)) {
            a = buch.entfernen(nr, team, nun, grund);
        } else {
            return null;
        }
        // Die Tafel am Ort folgt jeder Platz-Aenderung; bei Ungewiss liest sie frisch.
        Statuenbau.Misslungen bau = null;
        Optional<Gedenkablage.Eintrag> nachher = Optional.empty();
        boolean gezeichnet = false;
        if (!ABLEHNEN.equals(tat) && (a.bescheid() == Gedenkbuch.Bescheid.ERLEDIGT
                || a.bescheid() == Gedenkbuch.Bescheid.UNGEWISS)) {
            nachher = a.bescheid() == Gedenkbuch.Bescheid.ERLEDIGT ? a.eintrag() : frisch(nr);
            // [D25, D27] Ungewiss und nicht lesbar: nichts gebaut. Den Merker "nie gebaut"
            // setzte schon die Freigabe selbst (setzePlatz, im selben Schreiben wie steht) -
            // hier waere die Leitung weg; nur ein gelungener Bau loescht ihn (gebaut).
            bau = baueOderRaeume(tat, nachher, vorher);
            gezeichnet = zeichne.getAsBoolean();
        }
        // [D21] Eine freigegebene TAFEL, die sich nicht zeichnen liess: kein "steht jetzt",
        // die Merke bleibt ungelesen (der Beitritt sagt es nach dem naechsten Zeichnen).
        boolean tafelFehlt = FREIGEBEN.equals(tat) && !gezeichnet
                && a.eintrag().map(e -> !istStatue(e)).orElse(false);
        // [D20] EINE Regel: "steht jetzt" hoert der Stifter nur, wenn die Statue wirklich
        // gesetzt ist (bau == null). Misslang der Bau, gibt es keinen Hinweis, und die Merke
        // der Freigabe wird still als gelesen vermerkt - [neu setzen] meldet sie spaeter.
        if (bau != null) {
            nachher.ifPresent(this::stillGelesen);
        }
        Einsatz n = Einsatz.von("nr", nr);
        return switch (a.bescheid()) {
            case ERLEDIGT -> {
                // [D24] Live nur, wenn die Tafel am Ort steht - DIESELBE Frage wie der
                // Beitritt (wartet); sonst bleibt die Merke, der Team-Satz wie heute.
                if (bau == null && !tafelFehlt) {
                    a.eintrag().filter(e -> !wartet(e))
                            .ifPresent(e -> anStifter(e, a.preis()));
                }
                if (tafelFehlt) {
                    yield Antwort.satz(GedenkSatz.TAFEL_FREIGEGEBEN_NICHT_GEZEICHNET, n.mit(
                            "platz", a.eintrag().map(Gedenkablage.Eintrag::platz).orElse("-")));
                }
                if (FREIGEBEN.equals(tat)) {
                    yield freigabeSatz(bau, n, a.eintrag());
                }
                Einsatz b = n.mit("betrag", sprache.betrag(a.preis()));
                if (ABLEHNEN.equals(tat)) {
                    yield Antwort.satz(GedenkSatz.ABGELEHNT, b);
                }
                // [D17] Die Art waehlt den Satz - dieselbe Weiche wie der Hinweis.
                Gedenkablage.Eintrag weg = a.eintrag().orElse(null);
                if (istStatue(weg)) {
                    yield Antwort.satz(GedenkSatz.STATUE_TEAM_ENTFERNT, b.mit("text",
                            werktext(weg)));
                }
                // [D23] Liess sich nicht neu zeichnen, haengt die alte Tafel noch: eigener Satz.
                // Der Stifter hoert die Entfernung wie sonst (sie ist gebucht, auch die
                // Erstattung). Der Platz kommt von VORHER - danach ist er frei (NULL).
                if (haengtNoch(gezeichnet, vorher)) {
                    yield Antwort.satz(GedenkSatz.TAFEL_ENTFERNT_NICHT_GEZEICHNET, b.mit("platz",
                            vorher.map(Gedenkablage.Eintrag::platz).orElse("-")));
                }
                yield Antwort.satz(GedenkSatz.ENTFERNT, b);
            }
            case KEINE_PLAETZE -> Antwort.satz(GedenkSatz.TEAM_KEINE_PLAETZE, Einsatz.keine());
            // [D20, Pruefer 19] Frisch gelesen steht sie, nur der Bau misslang: derselbe Satz
            // wie nach einer gewissen Freigabe - sonst erfuehre das Team nichts von [neu setzen].
            case UNGEWISS -> bau != null ? freigabeSatz(bau, n, nachher)
                    : Antwort.satz(GedenkSatz.TEAM_UNGEWISS, Einsatz.keine());
            default -> Antwort.satz(GedenkSatz.SCHON_ENTSCHIEDEN, n);
        };
    }

    /**
     * DIE Weiche "haengt die alte Tafel noch?" [D25, Pruefer 23]: nur, wenn es Tafelorte gibt
     * ({@code tafelDa}, Welt und Orte da) und das Zeichnen trotzdem misslang - das ist ein
     * Lesefehler, die alten Tafeln bleiben stehen. Ohne Welt oder Orte liefert zeichne() auch
     * {@code false}, es hing aber nie etwas: dann der gewoehnliche Entfernt-Satz. [D28] Dazu
     * fragt sie den Platz des Eintrags VOR dem Entfernen ({@code hatOrt}): Ein Platz ohne Ort
     * (verwaist) trug nie eine Tafel - gewoehnlicher Entfernt-Satz. Ist der Eintrag davor
     * nicht lesbar, bleibt es bei tafelDa (wie vor D28).
     */
    private boolean haengtNoch(boolean gezeichnet, Optional<Gedenkablage.Eintrag> vorher) {
        return !gezeichnet && tafelDa.getAsBoolean()
                && vorher.map(e -> hatOrt.test(e.platz())).orElse(true);
    }

    /**
     * Der Team-Satz einer Freigabe [D19, D20] - DIE Weiche fuer die gewisse und die frisch
     * gelesene ungewisse Freigabe: gesetzt, kein sicherer Stand, oder nicht gesetzt mit Grund.
     */
    private static Antwort freigabeSatz(Statuenbau.Misslungen bau, Einsatz n,
                                        Optional<Gedenkablage.Eintrag> e) {
        Einsatz p = n.mit("platz", e.map(Gedenkablage.Eintrag::platz).orElse("-"));
        if (bau == null) {
            return Antwort.satz(GedenkSatz.FREIGEGEBEN, p);
        }
        if (bau.art() == Statuenbau.Fehlschlag.STAND) {
            return Antwort.satz(GedenkSatz.STATUE_FREIGEGEBEN_KEIN_STAND, p);
        }
        // Nur WURF traegt einen Grund; sonst nennt die Art ihn (welt, vorlage, sockel).
        String grund = bau.grund() == null || bau.grund().isBlank()
                ? bau.art().name().toLowerCase(java.util.Locale.ROOT) : bau.grund();
        return Antwort.satz(GedenkSatz.STATUE_FREIGEGEBEN_NICHT_GESETZT, p.mit("grund", grund));
    }

    /**
     * [D20] Die Merke der Freigabe still als gelesen - ohne Senden, denn die Statue steht
     * nicht. [D22] Still heisst: nie gemeldet - nur dann meldet [neu setzen] spaeter. Wirft
     * das, sagt der Beitritt vielleicht zu frueh "steht": eine Protokollzeile.
     */
    private void stillGelesen(Gedenkablage.Eintrag e) {
        try {
            buch.stillGelesen(e);
        } catch (RuntimeException gestoert) {
            Statuenbau s = statuen;
            if (s != null) {
                s.melde("Statue Nr. " + e.id() + ": Merke des Stifters nicht vermerkt ("
                        + gestoert.getClass().getSimpleName() + ") - der Beitritt meldet"
                        + " vielleicht zu frueh, sie stehe.");
            }
        }
    }

    /**
     * DIE Frage vor der Freigabe [D16, Pruefer 15]: der Satz des Hindernisses, wenn eine Statue
     * nicht baubar ist (ohne Statuen: keine Welt) - {@code null} fuer eine Tafel oder eine
     * baubare Statue. Fuer den Freigeben-Knopf UND die Tat.
     */
    GedenkSatz nichtBaubar(Gedenkablage.Eintrag e) {
        if (!istStatue(e)) {
            return null;
        }
        Statuenbau.Hindernis h = hindernis(e);
        if (h == null) {
            return null;
        }
        return switch (h) {
            case WELT -> GedenkSatz.NICHT_BAUBAR_WELT;
            case VORLAGE -> GedenkSatz.NICHT_BAUBAR_VORLAGE;
            case SOCKEL -> GedenkSatz.NICHT_BAUBAR_SOCKEL;
        };
    }

    /** DIE Frage nach dem Hindernis [D16, D18] - ohne Statuen: keine Welt. */
    private Statuenbau.Hindernis hindernis(Gedenkablage.Eintrag e) {
        Statuenbau s = statuen;
        return s == null ? Statuenbau.Hindernis.WELT : s.hindernis(e.vorlage());
    }

    /**
     * [neu setzen] grau? [D18] Der Satz zum Hindernis einer stehenden Statue - DIESELBE Frage
     * wie vor der Freigabe ({@link #hindernis}); {@code null}, wenn sie gesetzt werden kann.
     * Die Tat bekommt denselben Satz aus dem Fehlschlag von Statuenbau.baue.
     */
    GedenkSatz neuGrau(Gedenkablage.Eintrag e) {
        Statuenbau.Hindernis h = hindernis(e);
        if (h == null) {
            return null;
        }
        return switch (h) {
            case WELT -> GedenkSatz.NEU_NICHT_WELT;
            case VORLAGE -> GedenkSatz.NEU_NICHT_VORLAGE;
            case SOCKEL -> GedenkSatz.NEU_NICHT_SOCKEL;
        };
    }

    /**
     * [neu setzen] [D18]: setzt eine STEHENDE Statue ueber DENSELBEN Bau wie die Freigabe
     * (Statuenbau.baue, Spieler werden versetzt) - kein Buch, kein Geld, kein zweiter Zustand.
     * Der Riegel (Recht) steht davor in {@link #teamTat}. Je Ausgang ein Satz ans Team.
     * [D23] Wirft {@code stehtWieder} (Leitung), hoert ein ANWESENDER Stifter "steht jetzt"
     * wie seit D20 - auch bei einer laengst gemeldeten Statue: lieber doppelt als nie.
     * [D24, Pruefer 22] Ist die Marke noch UNGELESEN (ungewisse Freigabe, festgeschrieben,
     * oder das stille Vermerken warf), hat er es nicht gehoert: ein anwesender Stifter hoert
     * "steht jetzt" sofort und die Marke ist gelesen - der Beitritt bringt dann nichts mehr.
     */
    private Antwort neuSetzen(long nr) {
        Einsatz n = Einsatz.von("nr", nr);
        Gedenkablage.Eintrag e;
        try {
            e = buch.antrag(nr).orElse(null);
        } catch (RuntimeException gestoert) {
            return Antwort.satz(GedenkSatz.TEAM_UNGEWISS, Einsatz.keine());
        }
        if (!istStatue(e) || !Gedenkablage.STEHT.equals(e.zustand())) {
            return Antwort.satz(GedenkSatz.NEU_STEHT_NICHT, n);
        }
        // Das Hindernis fragt baue selbst (Welt, Vorlage, Sockel) - kein zweiter Riegel hier.
        Statuenbau s = statuen;
        if (s == null) {
            return Antwort.satz(GedenkSatz.NEU_NICHT_WELT, n);
        }
        Statuenbau.Misslungen f = s.baue(e, "neu setzen");
        if (f == null) {
            // [D25] Sie steht: der Beitritt darf es wieder sagen (wartet).
            gebaut(nr);
            // [D20] Sie steht jetzt: erst die Merke neu (offline: beim Beitritt), DANN der
            // Hinweis live (online: Satz und gelesen) - in dieser Folge kommt er nur einmal.
            // [D22] Nur, wenn er es nie gehoert hat (Freigabe ohne Bau); die Reparatur einer
            // laengst gemeldeten Statue bleibt still - die Merke sagt es (stehtWieder false).
            // [D24] Eine noch ungelesene Marke (e frisch gelesen) heisst: nie gehoert.
            boolean melden;
            try {
                melden = buch.stehtWieder(e) || e.stifterUngelesen();
            } catch (RuntimeException gestoert) {
                s.melde("Statue Nr. " + nr + " [neu setzen]: Merke des Stifters nicht gesetzt ("
                        + gestoert.getClass().getSimpleName() + ") - er hoert es nur, wenn er"
                        + " gerade da ist.");
                melden = true;
            }
            if (melden) {
                anStifter(e, e.preis());
            }
            return Antwort.satz(GedenkSatz.NEU_GESETZT, n.mit("text", werktext(e))
                    .mit("platz", e.platz() == null ? "-" : e.platz()));
        }
        return switch (f.art()) {
            case WELT -> Antwort.satz(GedenkSatz.NEU_NICHT_WELT, n);
            case VORLAGE -> Antwort.satz(GedenkSatz.NEU_NICHT_VORLAGE, n);
            case SOCKEL -> Antwort.satz(GedenkSatz.NEU_NICHT_SOCKEL, n);
            case KEINE -> Antwort.satz(GedenkSatz.NEU_STEHT_NICHT, n);
            case WURF -> Antwort.satz(GedenkSatz.NEU_GESCHEITERT, n.mit("grund", f.grund()));
            case STAND -> Antwort.satz(GedenkSatz.NEU_KEIN_STAND, n);
        };
    }

    /**
     * DIE Frage der Team-Seite "wo liegen Reste?" [D26]: die Sockel ohne stehende Statue
     * ({@link #belegteSockel}), in deren Kasten noch Bloecke stehen (Statuenbau.stehtEtwas -
     * laedt nie). So bekommt auch eine entfernte Statue, deren Bloecke ein gestoertes Entfernen
     * stehen liess, ihren Weg: Der Eintrag selbst kennt seinen Sockel nach dem Entfernen nicht
     * mehr (platz = NULL).
     */
    private List<String> reste(List<Gedenkablage.Eintrag> stehende) {
        Statuenbau s = statuen;
        if (s == null) {
            return List.of();
        }
        java.util.Set<String> belegt = belegteSockel(stehende);
        return s.sockelnamen().stream().filter(p -> !belegt.contains(p) && s.stehtEtwas(p))
                .toList();
    }

    /** DIE Belegung der Sockel [D26]: die Plaetze der stehenden Statuen - Seite UND Tat. */
    private static java.util.Set<String> belegteSockel(List<Gedenkablage.Eintrag> stehende) {
        java.util.Set<String> belegt = new java.util.HashSet<>();
        for (Gedenkablage.Eintrag e : stehende) {
            if (istStatue(e) && e.platz() != null) {
                belegt.add(e.platz());
            }
        }
        return belegt;
    }

    /**
     * [raeumen] [D26]: leert die Reste auf einem Sockel ohne stehende Statue - ueber DENSELBEN
     * Raeumweg wie das Entfernen (Statuenbau.raeumeReste). Kein Buch, kein Geld, kein Zustand;
     * der Stifter hoert nichts. Die Belegung wird FRISCH gelesen: Steht inzwischen eine Statue
     * auf dem Sockel, wird nichts geleert. Ohne Recht {@code null}; je Ausgang ein Satz.
     */
    Antwort raeumen(boolean darf, String platz) {
        if (!darf) {
            return null;
        }
        if (platz == null || !platz.matches(Gedenkliste.PLATZWORT)) {
            return Antwort.satz(GedenkSatz.RAEUMEN_NICHTS, Einsatz.von("platz", "-"));
        }
        Einsatz p = Einsatz.von("platz", platz);
        Statuenbau s = statuen;
        if (s == null) {
            return Antwort.satz(GedenkSatz.RAEUMEN_WELT, p);
        }
        java.util.Set<String> belegt;
        try {
            belegt = belegteSockel(buch.stehende(Gedenkwerte.STATUE));
        } catch (RuntimeException gestoert) {
            return Antwort.satz(GedenkSatz.RAEUMEN_UNLESBAR, p);
        }
        if (belegt.contains(platz)) {
            return Antwort.satz(GedenkSatz.RAEUMEN_NICHTS, p);
        }
        return switch (s.raeumeReste(platz)) {
            case GERAEUMT -> Antwort.satz(GedenkSatz.RAEUMEN_GERAEUMT, p);
            case NICHTS -> Antwort.satz(GedenkSatz.RAEUMEN_NICHTS, p);
            case WELT -> Antwort.satz(GedenkSatz.RAEUMEN_WELT, p);
            case WURF -> Antwort.satz(GedenkSatz.RAEUMEN_WURF, p);
        };
    }

    /**
     * Die Statue folgt der Team-Tat [D15]: Freigeben setzt die Bloecke, Entfernen leert den
     * Quader. Bei Ungewiss entscheidet der FRISCH gelesene Zustand ({@code e}). Gibt den
     * misslungenen Bau der Freigabe zurueck [D19] - sonst {@code null}. [D20] Eine stehende
     * Statue ohne Statuenbau ist nie gelungen (WELT): {@code null} heisst bei ihr gesetzt.
     */
    private Statuenbau.Misslungen baueOderRaeume(String tat, Optional<Gedenkablage.Eintrag> e,
                                                 Optional<Gedenkablage.Eintrag> vorher) {
        if (e.isEmpty() || !istStatue(e.get())) {
            return null;
        }
        Statuenbau s = statuen;
        if (FREIGEBEN.equals(tat) && Gedenkablage.STEHT.equals(e.get().zustand())) {
            if (s == null) {
                return new Statuenbau.Misslungen(Statuenbau.Fehlschlag.WELT, "");
            }
            Statuenbau.Misslungen f = s.baue(e.get(), "Freigabe");
            if (f == null) {
                // [D27, Pruefer 25] Gesetzt: VOR der Live-Frage (wartet) in teamTat.
                gebaut(e.get().id());
            }
            return f;
        } else if (s != null && ENTFERNEN.equals(tat)
                && Gedenkablage.ENTFERNT.equals(e.get().zustand())) {
            // Geraeumt wird der Sockel, auf dem sie STAND (vorher gelesen, im Zustand steht).
            vorher.filter(v -> Gedenkablage.STEHT.equals(v.zustand())
                    && istStatue(v)).ifPresent(s::raeume);
        }
        return null;
    }

    /**
     * DIE Stelle "Bau gelungen" [D27, Pruefer 25]: nach JEDEM gelungenen Statuenbau (Freigabe
     * und [neu setzen]) und VOR der Live-Frage - sonst verschluckt {@link #wartet} den Hinweis
     * einer spaeteren Freigabe, nachdem eine fruehere ungewiss und unlesbar war.
     */
    private void gebaut(long nr) {
        try {
            buch.gebaut(nr);
        } catch (RuntimeException gestoert) {
            // Nicht geloescht: der Stifter bleibt still bis [neu setzen] - eher nichts als
            // ein "steht" ueber leerem Sockel.
            Statuenbau s = statuen;
            if (s != null) {
                s.melde("Statue Nr. " + nr + ": gesetzt, Merker 'nie gebaut' nicht geloescht ("
                        + gestoert.getClass().getSimpleName() + ") - der Stifter hoert es erst"
                        + " nach [neu setzen].");
            }
        }
    }

    private Optional<Gedenkablage.Eintrag> frisch(long nr) {
        try {
            return buch.antrag(nr);
        } catch (RuntimeException gestoert) {
            return Optional.empty();
        }
    }

    /**
     * Die Entscheidung live an den Stifter, wenn er da ist - dann sofort gelesen, damit der
     * Beitritt sie nicht noch einmal bringt [D13]. Ist er fort, liefert {@link
     * #liefereHinweise} beim Beitritt DENSELBEN Satz: Der Ablehnungsgrund ist gespeichert
     * [D16] und kommt aus dem frisch gelesenen Eintrag ({@code e.grund()}).
     */
    private void anStifter(Gedenkablage.Eintrag e, long betrag) {
        Player da = spielerVon.apply(e.stifter());
        if (da == null || !da.isOnline()) {
            return;
        }
        Antwort a = hinweis(e, betrag);
        if (a == null) {
            return;
        }
        sende(da, a);
        try {
            buch.gelesen(e);
        } catch (RuntimeException gestoert) {
            // Nicht vermerkt: Der Hinweis kommt beim naechsten Beitritt noch einmal - von
            // zwei Fehlern der, der nichts verliert. Die Team-Tat ist schon gebucht.
        }
    }

    /**
     * Der Hinweis zu einer Entscheidung - je Zustand und Art ein Satz; {@code null} ohne
     * Entscheidung. Ablehnen und Entfernen nennen den gespeicherten Grund ("-" ohne) und
     * {@code {text}} - die Tafel oder die Figur [D17]. Den Betrag nennt nur der Live-Hinweis
     * ({@code betrag}); beim Beitritt ({@code null}) verweist der Satz auf /mark verlauf, denn
     * die tatsaechliche Erstattung ist nicht gespeichert [D17, Pruefer 16].
     */
    private Antwort hinweis(Gedenkablage.Eintrag e, Long betrag) {
        boolean statue = istStatue(e);
        Einsatz t = Einsatz.von("text", werktext(e));
        Einsatz g = t.mit("grund", e.grund() == null || e.grund().isBlank() ? "-" : e.grund());
        return switch (e.zustand()) {
            case Gedenkablage.STEHT -> Antwort.satz(statue ? GedenkSatz.STATUE_FREIGEGEBEN
                    : GedenkSatz.STIFTER_FREIGEGEBEN,
                    t.mit("platz", e.platz() == null ? "-" : e.platz()));
            case Gedenkablage.ABGELEHNT -> betrag == null
                    ? Antwort.satz(statue ? GedenkSatz.STATUE_ABGELEHNT_BEITRITT
                            : GedenkSatz.ABGELEHNT_BEITRITT, g)
                    : Antwort.satz(statue ? GedenkSatz.STATUE_ABGELEHNT
                            : GedenkSatz.ABGELEHNT_AN_STIFTER,
                            g.mit("betrag", sprache.betrag(betrag)));
            case Gedenkablage.ENTFERNT -> Antwort.satz(statue ? GedenkSatz.STATUE_ENTFERNT
                    : GedenkSatz.STIFTER_ENTFERNT, g);
            default -> null;
        };
    }

    /**
     * DIE Weiche der Art [D17]: Satzwahl, {@code {text}}-Wert, Knopfbild und Bau fragen nur
     * hier, ob ein Eintrag eine Statue ist.
     */
    private static boolean istStatue(Gedenkablage.Eintrag e) {
        return e != null && Gedenkwerte.STATUE.equals(e.art());
    }

    /**
     * DIE Frage "steht die Freigabe noch nicht?" [D23, D24, D25]: Eine TAFEL wartet, wenn das
     * letzte gelungene Zeichnen sie nicht gelesen hat (nicht gezeichnet, oder ihr Platz hat
     * keinen Ort in gedenken.tafeln). Eine STATUE wartet, solange sie seit ihrer Freigabe nie
     * gesetzt wurde [D27: der haltbare Merker der Ablage, auch nach einem Neustart] - bis ein
     * Bau gelingt ({@link #gebaut}). Solange hoert der Stifter "steht" weder live noch beim
     * Beitritt, und die Merke bleibt ungelesen. Ist der Merker nicht lesbar: sie wartet (eher
     * nichts als Falsches). Nur Statuen fragen den Merker: eine Tafel loest nichts daraus.
     */
    private boolean wartet(Gedenkablage.Eintrag e) {
        if (e == null || !Gedenkablage.STEHT.equals(e.zustand())) {
            return false;
        }
        if (!istStatue(e)) {
            return !tafelSteht.test(e);
        }
        try {
            return buch.nieGebaut(e.id());
        } catch (RuntimeException gestoert) {
            return true;
        }
    }

    /**
     * Der Wert fuer {@code {text}} [D17] - ueber DIESELBE Weiche: bei einer Statue die Figur,
     * sonst der Tafeltext wie im Menue (Zeilen mit " / ").
     */
    private String werktext(Gedenkablage.Eintrag e) {
        if (istStatue(e)) {
            return figur(e.vorlage());
        }
        return e == null || e.text() == null ? "" : e.text().replace("|", " / ");
    }

    /**
     * Beim Beitritt [D13]: je ungelesener Entscheidung eine Zeile, DANN gelesen (lesen,
     * senden, vermerken - bricht das Vermerken ab, kommt sie beim naechsten Beitritt wieder).
     * Ein Fehler geht an den Aufrufer, der ihn protokolliert. Die Erstattung ist nicht
     * gespeichert: Die Ablehnung nennt beim Beitritt keinen Betrag [D17, Pruefer 16].
     * [D23] Eine freigegebene TAFEL meldet "steht" erst, wenn sie gezeichnet ist - dieselbe
     * Regel wie live [D21]; bis dahin still, und die Merke bleibt ungelesen.
     * [D24, D25] Die Frage stellt {@link #wartet} - fuer den Beitritt UND live.
     */
    void liefereHinweise(Player wer) {
        if (wer == null) {
            return;
        }
        for (Gedenkablage.Eintrag e : buch.ungelesene(wer.getUniqueId())) {
            if (wartet(e)) {
                continue;
            }
            Antwort a = hinweis(e, null);
            if (a != null) {
                sende(wer, a);
            }
            buch.gelesen(e);
        }
    }

    /** Beim Gehen faellt das gemerkte Angebot [Pruefer 12, last-4]. */
    void vergiss(UUID wer) {
        if (wer != null) {
            gemerkt.remove(wer);
        }
    }

    // --- Knoepfe und Seiten ---------------------------------------------------------------

    /** Die Knoepfe auf der Startseite des Spendenverwalters; der Team-Knopf nur mit Recht. */
    List<Menuetafel.Eintrag> knoepfe(boolean darf) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        if (stiftenOffen()) {
            Gedenkwerte w = buch.werte();
            // [D14] Dieselbe Rechnung wie der Riegel vor dem Geld (Gedenkbuch.frei).
            long frei = buch.frei(Gedenkwerte.TAFEL);
            e.add(e(FACH_STIFTEN, GedenkSatz.KNOPF_NAME, GedenkSatz.KNOPF_ERKLAERUNG,
                    "writable_book", new Menuetafel.Ziel.Seite(STIFTEN),
                    Einsatz.von("preis", sprache.betrag(w.tafelPreis())).mit("frei", frei)));
        } else {
            e.add(e(FACH_STIFTEN, GedenkSatz.KNOPF_NAME, GedenkSatz.KNOPF_BALD,
                    "writable_book", new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        }
        // [D15] Die Statue: nur mit Bau dahinter, sonst "kommt bald".
        if (statueOffen()) {
            e.add(e(FACH_STATUE, GedenkSatz.KNOPF_STATUE_NAME,
                    GedenkSatz.KNOPF_STATUE_ERKLAERUNG, "armor_stand",
                    new Menuetafel.Ziel.Seite(STATUE), Einsatz.von("preis",
                            sprache.betrag(buch.werte().statuePreis()))
                            .mit("frei", buch.frei(Gedenkwerte.STATUE))));
        } else {
            e.add(e(FACH_STATUE, GedenkSatz.KNOPF_STATUE_NAME, GedenkSatz.KNOPF_STATUE_BALD,
                    "armor_stand", new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        }
        if (darf) {
            e.add(e(FACH_TEAM, GedenkSatz.TEAM_NAME, GedenkSatz.TEAM_ERKLAERUNG, "name_tag",
                    new Menuetafel.Ziel.Seite(TEAM), Einsatz.von("offen",
                            buch.antraege().size()).mit("stehen", buch.stehende().size())));
        }
        return e;
    }

    /** Die Bestaetigen-Seite des gemerkten Angebots - oder {@code null} ohne Angebot. */
    Menuetafel jaSeite(String figur, UUID wer) {
        Angebot g = gemerkt.get(wer);
        if (g == null) {
            return null;
        }
        Einsatz werte = Einsatz.von("text", g.text()).mit("preis", sprache.betrag(g.preis()));
        // [D17] Eine Statue (gemerkt mit Vorlage, Text = Figur) nennt Statue und Figur.
        boolean statue = g.vorlage() != null;
        return tafel(figur, 3, List.of(
                statue ? e(4, GedenkSatz.STATUE_JA_NAME, GedenkSatz.VORLAGE_ERKLAERUNG,
                        "armor_stand", new Menuetafel.Ziel.Nichts(), werte)
                        : e(4, GedenkSatz.JA_SACHE_NAME, GedenkSatz.JA_SACHE_ERKLAERUNG,
                        "oak_sign", new Menuetafel.Ziel.Nichts(), werte),
                e(Schmiedmenue.FACH_JA, GedenkSatz.JA_NAME, GedenkSatz.JA_ERKLAERUNG,
                        "lime_concrete", new Menuetafel.Ziel.Seite(TU), werte),
                e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME,
                        MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete",
                        new Menuetafel.Ziel.Seite(Figurmenue.START), Einsatz.keine())));
    }

    /** Die Vorlagen-Seite [D15]: je gueltiger Vorlage ein Knopf (Figur, Preis). */
    Menuetafel vorlagenSeite(String figur) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        Statuenbau s = statuen;
        if (s != null && s.offen()) {
            Einsatz preis = Einsatz.von("preis", sprache.betrag(buch.werte().statuePreis()));
            int i = 0;
            for (Statuenbau.Vorlage v : s.vorlagen()) {
                if (i >= Schmiedmenue.INNEN.size()) {
                    break;
                }
                e.add(e(Schmiedmenue.INNEN.get(i++), GedenkSatz.VORLAGE_NAME,
                        GedenkSatz.VORLAGE_ERKLAERUNG, "armor_stand",
                        new Menuetafel.Ziel.Seite(VORLAGE + v.schluessel()),
                        preis.mit("figur", v.figur())));
            }
        }
        e.add(e(49, MenueSatz.ORT_NEIN_NAME, MenueSatz.ORT_NEIN_ERKLAERUNG, "barrier",
                new Menuetafel.Ziel.Seite(Figurmenue.START), Einsatz.keine()));
        return tafel(figur, 6, e);
    }

    /** Die Team-Seite: offene Antraege, dann stehende Tafeln. */
    Menuetafel teamSeite(String figur) {
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        int i = 0;
        for (Gedenkablage.Eintrag a : buch.antraege()) {
            if (i >= Schmiedmenue.INNEN.size()) {
                break;
            }
            e.add(e(Schmiedmenue.INNEN.get(i++), GedenkSatz.ANTRAG_NAME,
                    GedenkSatz.ANTRAG_ERKLAERUNG, ding(a, "paper"),
                    new Menuetafel.Ziel.Seite(ANTRAG + a.id()), eintragswerte(a)));
        }
        List<Gedenkablage.Eintrag> stehende = buch.stehende();
        for (Gedenkablage.Eintrag s : stehende) {
            if (i >= Schmiedmenue.INNEN.size()) {
                break;
            }
            e.add(e(Schmiedmenue.INNEN.get(i++), stehtName(s),
                    GedenkSatz.STEHT_ERKLAERUNG, ding(s, "oak_sign"),
                    new Menuetafel.Ziel.Seite(STEHT + s.id()), eintragswerte(s)));
        }
        // [D26] Reste auf Sockeln ohne stehende Statue: [raeumen].
        for (String platz : reste(stehende)) {
            if (i >= Schmiedmenue.INNEN.size()) {
                break;
            }
            e.add(e(Schmiedmenue.INNEN.get(i++), GedenkSatz.RAEUMEN_NAME,
                    GedenkSatz.RAEUMEN_ERKLAERUNG, "brush",
                    new Menuetafel.Ziel.Seite(RAEUMEN + platz), Einsatz.von("platz", platz)));
        }
        e.add(e(49, MenueSatz.ORT_NEIN_NAME, MenueSatz.ORT_NEIN_ERKLAERUNG, "barrier",
                new Menuetafel.Ziel.Seite(Figurmenue.START), Einsatz.keine()));
        return tafel(figur, 6, e);
    }

    /** Ein Antrag (freigeben/ablehnen) oder eine stehende Tafel (entfernen). */
    Menuetafel eintragSeite(String figur, long nr) {
        Gedenkablage.Eintrag a = buch.antrag(nr).orElse(null);
        if (a == null) {
            return teamSeite(figur);
        }
        boolean offen = Gedenkablage.BEANTRAGT.equals(a.zustand());
        boolean steht = Gedenkablage.STEHT.equals(a.zustand());
        List<Menuetafel.Eintrag> e = new ArrayList<>();
        e.add(e(4, offen ? GedenkSatz.ANTRAG_NAME : stehtName(a),
                offen ? GedenkSatz.ANTRAG_ERKLAERUNG : GedenkSatz.STEHT_ERKLAERUNG,
                ding(a, offen ? "paper" : "oak_sign"), new Menuetafel.Ziel.Nichts(),
                eintragswerte(a)));
        // [D16] Nicht baubar: der Knopf grau, mit DEMSELBEN Satz wie die Tat.
        GedenkSatz hindernis = offen ? nichtBaubar(a) : null;
        if (offen && hindernis != null) {
            e.add(e(Schmiedmenue.FACH_JA, GedenkSatz.FREIGEBEN_NAME, hindernis, "gray_concrete",
                    new Menuetafel.Ziel.Nichts(), Einsatz.keine()));
        } else if (offen) {
            e.add(e(Schmiedmenue.FACH_JA, GedenkSatz.FREIGEBEN_NAME,
                    GedenkSatz.FREIGEBEN_ERKLAERUNG, "lime_concrete",
                    new Menuetafel.Ziel.Seite(FREIGEBEN + nr), Einsatz.keine()));
        }
        if (steht && istStatue(a)) {
            // [D18] [neu setzen]: grau mit DEMSELBEN Satz wie die Tat; eine Tafel hat keinen.
            GedenkSatz grau = neuGrau(a);
            e.add(grau != null
                    ? e(Schmiedmenue.FACH_JA, GedenkSatz.NEU_NAME, grau, "gray_concrete",
                            new Menuetafel.Ziel.Nichts(), Einsatz.von("nr", nr))
                    : e(Schmiedmenue.FACH_JA, GedenkSatz.NEU_NAME, GedenkSatz.NEU_ERKLAERUNG,
                            "lime_concrete", new Menuetafel.Ziel.Seite(NEU + nr),
                            Einsatz.von("nr", nr)));
        }
        // [D19] Ohne Dialogeingabe gibt es keinen Grund: grau mit dem Satz, kein Ziel.
        if ((offen || steht) && eingabe == null) {
            e.add(e(13, offen ? GedenkSatz.ABLEHNEN_NAME : GedenkSatz.ENTFERNEN_NAME,
                    GedenkSatz.TEAM_OHNE_EINGABE, "gray_concrete", new Menuetafel.Ziel.Nichts(),
                    Einsatz.keine()));
        } else if (offen) {
            e.add(e(13, GedenkSatz.ABLEHNEN_NAME, GedenkSatz.ABLEHNEN_ERKLAERUNG,
                    "red_concrete", new Menuetafel.Ziel.Seite(ABLEHNEN + nr),
                    Einsatz.keine()));
        } else if (steht) {
            e.add(e(13, GedenkSatz.ENTFERNEN_NAME, GedenkSatz.ENTFERNEN_ERKLAERUNG,
                    "red_concrete", new Menuetafel.Ziel.Seite(ENTFERNEN + nr),
                    Einsatz.keine()));
        }
        e.add(e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME, MenueSatz.ORT_NEIN_ERKLAERUNG,
                "barrier", new Menuetafel.Ziel.Seite(TEAM), Einsatz.keine()));
        return tafel(figur, 3, e);
    }

    /** Die Ja-Seite zu [neu setzen] [D18] - nur fuer eine stehende Statue, sonst die Team-Seite. */
    Menuetafel neuJaSeite(String figur, long nr) {
        Gedenkablage.Eintrag a = buch.antrag(nr).orElse(null);
        if (!istStatue(a) || !Gedenkablage.STEHT.equals(a.zustand())) {
            return teamSeite(figur);
        }
        Einsatz werte = eintragswerte(a);
        return tafel(figur, 3, List.of(
                e(4, stehtName(a), GedenkSatz.STEHT_ERKLAERUNG, "armor_stand",
                        new Menuetafel.Ziel.Nichts(), werte),
                e(Schmiedmenue.FACH_JA, GedenkSatz.NEU_JA_NAME, GedenkSatz.NEU_ERKLAERUNG,
                        "lime_concrete", new Menuetafel.Ziel.Seite(NEU_TU + nr), werte),
                e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME,
                        MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete",
                        new Menuetafel.Ziel.Seite(STEHT + nr), Einsatz.keine())));
    }

    /** Die Art im Knopf [D15]: eine Statue zeigt den Ruestungsstaender. */
    private static String ding(Gedenkablage.Eintrag a, String sonst) {
        return istStatue(a) ? "armor_stand" : sonst;
    }

    /** Der Name einer stehenden Tafel oder Statue im Team-Knopf [D17] - die Art waehlt. */
    private static GedenkSatz stehtName(Gedenkablage.Eintrag a) {
        return istStatue(a) ? GedenkSatz.STATUE_STEHT_NAME : GedenkSatz.STEHT_NAME;
    }

    /** Die Figur einer Vorlage, ohne Statuen der Schluessel - nie leer, nie "null" [D17]. */
    private String figur(String vorlage) {
        if (vorlage == null || vorlage.isBlank()) {
            return "-";
        }
        Statuenbau s = statuen;
        return s == null ? vorlage : s.figur(vorlage);
    }

    private Einsatz eintragswerte(Gedenkablage.Eintrag a) {
        return Einsatz.von("nr", a.id()).mit("name", namen.von(a.stifter()))
                .mit("text", werktext(a))
                .mit("preis", sprache.betrag(a.preis()))
                .mit("platz", a.platz() == null ? "-" : a.platz());
    }

    // --- Am Spieler ------------------------------------------------------------------------

    /**
     * Eine Seite mit {@link #VORSILBE} - oder {@code null}, wenn sie selbst gehandelt hat
     * (Dialog offen, Antwort im Chat). {@code start} zeichnet die Startseite.
     */
    Menuetafel seite(Player wer, Figurenliste.Figur figur, String seite,
                     Supplier<Menuetafel> start) {
        UUID kennung = wer.getUniqueId();
        boolean darf = wer.hasPermission(RECHT);
        if (STIFTEN.equals(seite) && stiftenOffen() && eingabe != null) {
            wer.closeInventory();
            spaeter.in(1L, () -> {
                if (wer.isOnline()) {
                    eingabe.frage(wer, texteingabe(), List.of(), text -> {
                        Antwort a = merke(kennung, text);
                        if (a != null) {
                            sende(wer, a);
                        } else {
                            oeffner.oeffne(wer, figur, JA);
                        }
                    }, p -> oeffner.oeffne(p, figur, Figurmenue.START));
                }
            });
            return null;
        }
        if (JA.equals(seite)) {
            Menuetafel ja = jaSeite(figur.name(), kennung);
            return ja == null ? start.get() : ja;
        }
        if (TU.equals(seite)) {
            Antwort a = bestaetige(kennung);
            if (a == null) {
                return start.get();
            }
            if (a.neueSeite()) {
                return jaSeite(figur.name(), kennung);
            }
            wer.closeInventory();
            sende(wer, a);
            return null;
        }
        // [D15] Die Statue: Vorlagen-Seite, dann die Ja-Seite mit gemerktem Preis.
        if (STATUE.equals(seite)) {
            return statueOffen() ? vorlagenSeite(figur.name()) : start.get();
        }
        if (seite.startsWith(VORLAGE)) {
            String schluessel = seite.substring(VORLAGE.length());
            Antwort a = schluessel.matches(Gedenkwerte.VORLAGENWORT)
                    ? merkeStatue(kennung, schluessel)
                    : Antwort.satz(GedenkSatz.VORLAGE_UNBEKANNT, Einsatz.keine());
            if (a == null) {
                Menuetafel ja = jaSeite(figur.name(), kennung);
                return ja == null ? start.get() : ja;
            }
            wer.closeInventory();
            sende(wer, a);
            return null;
        }
        long nr = nummer(seite);
        // Die Taten: der EINE Riegel ist das Recht in teamTat (ohne Recht: null). Ablehnen
        // und Entfernen [D17] fragen erst nach dem Grund (unten, derselbe Dialog).
        if (seite.startsWith(FREIGEBEN) && nr > 0L) {
            Antwort a = teamTat(kennung, darf, FREIGEBEN, nr, null);
            if (a == null) {
                return start.get();
            }
            sende(wer, a);
            return teamSeite(figur.name());
        }
        // [D18] [neu setzen]: wie beim Freigeben ist der EINE Riegel das Recht in teamTat.
        if (seite.startsWith(NEU_TU) && nr > 0L) {
            Antwort a = teamTat(kennung, darf, NEU_TU, nr, null);
            if (a == null) {
                return start.get();
            }
            sende(wer, a);
            return eintragSeite(figur.name(), nr);
        }
        // [D26] [raeumen]: der EINE Riegel ist das Recht in raeumen (ohne Recht: null).
        if (seite.startsWith(RAEUMEN)) {
            Antwort a = raeumen(darf, seite.substring(RAEUMEN.length()));
            if (a == null) {
                return start.get();
            }
            sende(wer, a);
            return teamSeite(figur.name());
        }
        if (!darf) {
            // Ohne Recht gibt es keinen Team-Knopf und keine Team-Seite.
            return start.get();
        }
        if (TEAM.equals(seite)) {
            return teamSeite(figur.name());
        }
        if (seite.startsWith(ANTRAG) || seite.startsWith(STEHT)) {
            return eintragSeite(figur.name(), nr);
        }
        if (seite.startsWith(NEU) && nr > 0L) {
            return neuJaSeite(figur.name(), nr);
        }
        String mitGrund = seite.startsWith(ABLEHNEN) ? ABLEHNEN
                : seite.startsWith(ENTFERNEN) ? ENTFERNEN : null;
        if (mitGrund != null && nr > 0L && eingabe != null) {
            wer.closeInventory();
            spaeter.in(1L, () -> {
                if (wer.isOnline()) {
                    eingabe.frage(wer, grundeingabe(mitGrund, nr), List.of(), grund -> {
                        Antwort a = teamTat(kennung, wer.hasPermission(RECHT), mitGrund, nr,
                                Texteingabe.genormt(grund));
                        if (a != null) {
                            sende(wer, a);
                        }
                        oeffner.oeffne(wer, figur, TEAM);
                    }, p -> oeffner.oeffne(p, figur, TEAM));
                }
            });
            return null;
        }
        return start.get();
    }

    private Texteingabe texteingabe() {
        return new Texteingabe(GedenkSatz.EINGABE_TITEL, GedenkSatz.EINGABE_FELD,
                Einsatz.von("zeilen", Gedenkbuch.ZEILEN).mit("zeichen",
                        Gedenkbuch.ZEICHEN_JE_ZEILE),
                Gedenkbuch.ZEILEN * (Gedenkbuch.ZEICHEN_JE_ZEILE + 3),
                text -> Gedenkbuch.pruefeText(text).isPresent(), "");
    }

    /** Wie viele Zeichen der Grund im Dialog haben darf [F31]. */
    private static final int GRUND_HOECHSTENS = 100;

    /** Der Grund-Dialog fuer Ablehnen UND Entfernen [D17] - nur der Titel unterscheidet. */
    private Texteingabe grundeingabe(String tat, long nr) {
        return new Texteingabe(ENTFERNEN.equals(tat) ? GedenkSatz.GRUND_TITEL_ENTFERNEN
                : GedenkSatz.GRUND_TITEL, GedenkSatz.GRUND_FELD,
                Einsatz.von("nr", nr), GRUND_HOECHSTENS,
                text -> Klartext.eingabeBrauchbar(text, 1, GRUND_HOECHSTENS), "");
    }

    private static long nummer(String seite) {
        int doppel = seite.indexOf(':');
        String zahl = doppel < 0 ? "" : seite.substring(doppel + 1);
        return zahl.matches("[0-9]{1,18}") ? Long.parseLong(zahl) : -1L;
    }

    private static Menuetafel.Eintrag e(int fach, Satz name, Satz erklaerung, String ding,
                                        Menuetafel.Ziel ziel, Einsatz werte) {
        return new Menuetafel.Eintrag(fach, name, erklaerung, ding, ziel, werte);
    }

    private static Menuetafel tafel(String figur, int zeilen, List<Menuetafel.Eintrag> e) {
        return new Menuetafel(MenueSatz.FG_TITEL, zeilen, e, Einsatz.von("name", figur));
    }

    /** Die EINE Sendestelle fuer Saetze dieser Klasse. */
    private void sende(Player an, Antwort a) {
        sende(sprache, an, a);
    }

    /** DIE Sendestelle der Gedenk-Saetze - auch fuer den Satz an den Besitzer [D21]. */
    private static void sende(Sprache sprache, Player an, Antwort a) {
        List<Component> zeilen = sprache.bau(a.satz(), 1L, a.einsatz());
        zeilen.forEach(an::sendMessage);
    }

    /**
     * Der Satz an den Besitzer eines Begleiters, der vor dem Setzen einer Statue heim ging
     * [D21, Gutachten 12]: nur online, genau einmal; offline nichts.
     */
    static void meldeBegleiterHeim(Sprache sprache, Function<UUID, Player> spielerVon,
                                   UUID besitzer, String platz) {
        Player p = spielerVon == null ? null : spielerVon.apply(besitzer);
        if (p == null || !p.isOnline() || sprache == null) {
            return;
        }
        sende(sprache, p, Antwort.satz(GedenkSatz.STATUE_BEGLEITER_HEIM,
                Einsatz.von("platz", platz == null ? "-" : platz)));
    }
}
