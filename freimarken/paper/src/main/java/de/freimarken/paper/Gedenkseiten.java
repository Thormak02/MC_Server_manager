package de.freimarken.paper;

import de.freimarken.kern.Gedenkablage;
import de.freimarken.kern.Gedenkbuch;
import de.freimarken.kern.Gedenkwerte;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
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

    /** Was der Spieler gemerkt hat: genau dieser Text zu genau diesem Preis. */
    record Angebot(String text, long preis) {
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
    private final Runnable zeichne;
    private final Blocktext.Namensgeber namen;
    private final Supplier<Instant> jetzt;
    private final Function<UUID, Player> spielerVon;
    private final Map<UUID, Angebot> gemerkt = new ConcurrentHashMap<>();

    Gedenkseiten(Gedenkbuch buch, Sprache sprache, Dialogeingabe eingabe, Spaeter spaeter,
                 Stallmenue.Seitenoeffner oeffner, BooleanSupplier tafelDa, Runnable zeichne,
                 Blocktext.Namensgeber namen, Supplier<Instant> jetzt,
                 Function<UUID, Player> spielerVon) {
        this.buch = buch;
        this.sprache = sprache;
        this.eingabe = eingabe;
        this.spaeter = spaeter;
        this.oeffner = oeffner;
        this.tafelDa = tafelDa == null ? () -> false : tafelDa;
        this.zeichne = zeichne == null ? () -> { } : zeichne;
        this.namen = namen;
        this.jetzt = jetzt;
        this.spielerVon = spielerVon == null ? wer -> null : spielerVon;
    }

    /** DIE Weiche: Stiften nur, wenn eine Tafel am Ort den Text auch zeigt. */
    boolean stiftenOffen() {
        return tafelDa.getAsBoolean();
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
        Gedenkbuch.Antwort a = buch.stifte(wer, g.text(), g.preis(), jetzt.get());
        switch (a.bescheid()) {
            case ERLEDIGT -> {
                gemerkt.remove(wer, g);
                return Antwort.satz(GedenkSatz.BEANTRAGT, Einsatz.von("preis",
                        sprache.betrag(a.preis())));
            }
            case NEUES_ANGEBOT -> {
                gemerkt.put(wer, new Angebot(g.text(), a.preis()));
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
            default -> Antwort.satz(GedenkSatz.UNGUELTIG, Einsatz.von("zeilen",
                    Gedenkbuch.ZEILEN).mit("zeichen", Gedenkbuch.ZEICHEN_JE_ZEILE));
        };
    }

    // --- Team (ohne Server pruefbar) ------------------------------------------------------

    /**
     * Eine Team-Tat: {@link #FREIGEBEN}, {@link #ABLEHNEN} oder {@link #ENTFERNEN}. Ohne Recht
     * geschieht nichts ({@code null}). Nach Freigeben und Entfernen wird die Tafel gezeichnet.
     */
    Antwort teamTat(UUID team, boolean darf, String tat, long nr, String grund) {
        if (!darf) {
            return null;
        }
        Instant nun = jetzt.get();
        Gedenkbuch.Antwort a;
        if (FREIGEBEN.equals(tat)) {
            a = buch.freigeben(nr, team, nun);
        } else if (ABLEHNEN.equals(tat)) {
            a = buch.ablehnen(nr, team, nun);
        } else if (ENTFERNEN.equals(tat)) {
            a = buch.entfernen(nr, team, nun);
        } else {
            return null;
        }
        // Die Tafel am Ort folgt jeder Platz-Aenderung; bei Ungewiss liest sie frisch.
        if (!ABLEHNEN.equals(tat) && (a.bescheid() == Gedenkbuch.Bescheid.ERLEDIGT
                || a.bescheid() == Gedenkbuch.Bescheid.UNGEWISS)) {
            zeichne.run();
        }
        Einsatz n = Einsatz.von("nr", nr);
        return switch (a.bescheid()) {
            case ERLEDIGT -> {
                a.eintrag().ifPresent(e -> anStifter(e, grund, a.preis()));
                if (FREIGEBEN.equals(tat)) {
                    yield Antwort.satz(GedenkSatz.FREIGEGEBEN, n.mit("platz",
                            a.eintrag().map(Gedenkablage.Eintrag::platz).orElse("-")));
                }
                Einsatz b = n.mit("betrag", sprache.betrag(a.preis()));
                if (ABLEHNEN.equals(tat)) {
                    yield Antwort.satz(GedenkSatz.ABGELEHNT, b);
                }
                yield Antwort.satz(GedenkSatz.ENTFERNT, b);
            }
            case KEINE_PLAETZE -> Antwort.satz(GedenkSatz.TEAM_KEINE_PLAETZE, Einsatz.keine());
            case UNGEWISS -> Antwort.satz(GedenkSatz.TEAM_UNGEWISS, Einsatz.keine());
            default -> Antwort.satz(GedenkSatz.SCHON_ENTSCHIEDEN, n);
        };
    }

    /**
     * Die Entscheidung live an den Stifter, wenn er da ist - dann sofort gelesen, damit der
     * Beitritt sie nicht noch einmal bringt [D13]. Ist er fort, liefert {@link
     * #liefereHinweise} beim Beitritt. Den Ablehnungsgrund gibt es NUR hier (nicht
     * gespeichert).
     */
    private void anStifter(Gedenkablage.Eintrag e, String grund, long betrag) {
        Player da = spielerVon.apply(e.stifter());
        if (da == null || !da.isOnline()) {
            return;
        }
        Antwort a = Gedenkablage.ABGELEHNT.equals(e.zustand())
                ? Antwort.satz(GedenkSatz.ABGELEHNT_AN_STIFTER, Einsatz.von("grund",
                        grund == null || grund.isBlank() ? "-" : grund)
                        .mit("betrag", sprache.betrag(betrag)))
                : hinweis(e);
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

    /** Der Hinweis zu einer Entscheidung - je Zustand ein Satz; {@code null} ohne Entscheidung. */
    private Antwort hinweis(Gedenkablage.Eintrag e) {
        Einsatz t = Einsatz.von("text", e.text() == null ? "" : e.text().replace("|", " / "));
        return switch (e.zustand()) {
            case Gedenkablage.STEHT -> Antwort.satz(GedenkSatz.STIFTER_FREIGEGEBEN,
                    t.mit("platz", e.platz() == null ? "-" : e.platz()));
            case Gedenkablage.ABGELEHNT -> Antwort.satz(GedenkSatz.STIFTER_ABGELEHNT, t);
            case Gedenkablage.ENTFERNT -> Antwort.satz(GedenkSatz.STIFTER_ENTFERNT, t);
            default -> null;
        };
    }

    /**
     * Beim Beitritt [D13]: je ungelesener Entscheidung eine Zeile, DANN gelesen (lesen,
     * senden, vermerken - bricht das Vermerken ab, kommt sie beim naechsten Beitritt wieder).
     * Ein Fehler geht an den Aufrufer, der ihn protokolliert.
     */
    void liefereHinweise(Player wer) {
        if (wer == null) {
            return;
        }
        for (Gedenkablage.Eintrag e : buch.ungelesene(wer.getUniqueId())) {
            Antwort a = hinweis(e);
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
        return tafel(figur, 3, List.of(
                e(4, GedenkSatz.JA_SACHE_NAME, GedenkSatz.JA_SACHE_ERKLAERUNG, "oak_sign",
                        new Menuetafel.Ziel.Nichts(), werte),
                e(Schmiedmenue.FACH_JA, GedenkSatz.JA_NAME, GedenkSatz.JA_ERKLAERUNG,
                        "lime_concrete", new Menuetafel.Ziel.Seite(TU), werte),
                e(Schmiedmenue.FACH_NEIN, MenueSatz.ORT_NEIN_NAME,
                        MenueSatz.ORT_NEIN_ERKLAERUNG, "red_concrete",
                        new Menuetafel.Ziel.Seite(Figurmenue.START), Einsatz.keine())));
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
                    GedenkSatz.ANTRAG_ERKLAERUNG, "paper",
                    new Menuetafel.Ziel.Seite(ANTRAG + a.id()), eintragswerte(a)));
        }
        for (Gedenkablage.Eintrag s : buch.stehende()) {
            if (i >= Schmiedmenue.INNEN.size()) {
                break;
            }
            e.add(e(Schmiedmenue.INNEN.get(i++), GedenkSatz.STEHT_NAME,
                    GedenkSatz.STEHT_ERKLAERUNG, "oak_sign",
                    new Menuetafel.Ziel.Seite(STEHT + s.id()), eintragswerte(s)));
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
        e.add(e(4, offen ? GedenkSatz.ANTRAG_NAME : GedenkSatz.STEHT_NAME,
                offen ? GedenkSatz.ANTRAG_ERKLAERUNG : GedenkSatz.STEHT_ERKLAERUNG,
                offen ? "paper" : "oak_sign", new Menuetafel.Ziel.Nichts(),
                eintragswerte(a)));
        if (offen) {
            e.add(e(Schmiedmenue.FACH_JA, GedenkSatz.FREIGEBEN_NAME,
                    GedenkSatz.FREIGEBEN_ERKLAERUNG, "lime_concrete",
                    new Menuetafel.Ziel.Seite(FREIGEBEN + nr), Einsatz.keine()));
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

    private Einsatz eintragswerte(Gedenkablage.Eintrag a) {
        return Einsatz.von("nr", a.id()).mit("name", namen.von(a.stifter()))
                .mit("text", a.text().replace("|", " / "))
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
        long nr = nummer(seite);
        // Die Taten: der EINE Riegel ist das Recht in teamTat (ohne Recht: null).
        String tat = seite.startsWith(FREIGEBEN) ? FREIGEBEN
                : seite.startsWith(ENTFERNEN) ? ENTFERNEN : null;
        if (tat != null && nr > 0L) {
            Antwort a = teamTat(kennung, darf, tat, nr, null);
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
        if (seite.startsWith(ABLEHNEN) && eingabe != null) {
            wer.closeInventory();
            spaeter.in(1L, () -> {
                if (wer.isOnline()) {
                    eingabe.frage(wer, grundeingabe(nr), List.of(), grund -> {
                        Antwort a = teamTat(kennung, wer.hasPermission(RECHT), ABLEHNEN, nr,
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

    private Texteingabe grundeingabe(long nr) {
        return new Texteingabe(GedenkSatz.GRUND_TITEL, GedenkSatz.GRUND_FELD,
                Einsatz.von("nr", nr), 100, text -> !text.isBlank(), "");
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
        List<Component> zeilen = sprache.bau(a.satz(), 1L, a.einsatz());
        zeilen.forEach(an::sendMessage);
    }
}
