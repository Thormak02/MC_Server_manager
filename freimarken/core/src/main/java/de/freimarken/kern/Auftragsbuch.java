package de.freimarken.kern;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Das Auftragsbrett, Kern der Lieferauftraege [09.12.2026, A8, E8, J4].
 *
 * <p><b>Geld:</b> Beim Einstellen geht die Belohnung in die {@link Treuhand}, die Gebuehr an
 * den Bund - beides in EINEM Zug mit dem Ablegen (Muster {@code Hausbuch.mieten}). Jede
 * Bewegung bucht BEIDE Seiten: der Spieler unter UMLAUF, das Treuhandkonto unter TREUHAND.
 * Darum gilt nach jeder Tat: Stand der Treuhand == Summe {@code rest} aller Auftraege.
 *
 * <p><b>Steuerschuld</b> sperrt nur das Einstellen (die Gebuehr geht an den Bund, also ein
 * Bundkauf - wirtschaft.md 9.12.). Liefern, Zurueckziehen und Ablauf sind nie gesperrt.
 *
 * <p><b>Doppelklick:</b> Jeder Zustandswechsel vergleicht in der Ablage mit dem gelesenen
 * Stand; ein veralteter Stand bekommt {@link Bescheid#VERALTET} und bucht nichts.
 */
public final class Auftragsbuch {

    /** Wie eine Tat ausging. */
    public enum Bescheid {
        GUT, AUS, STEUERSCHULD, UNGUELTIG, ZU_KLEIN, HOECHSTZAHL, ZU_WENIG_GELD, UNBEKANNT,
        NICHT_OFFEN, EIGENER, NICHT_DEINER, FALSCHE_WARE, ABGELAUFEN, VERALTET, UNGEWISS
    }

    /**
     * @param menge  eingestellt oder genommen (liefern: so viele Stuecke nimmt das Menue)
     * @param betrag Belohnung+Gebuehr (einstellen), ausgezahlt (liefern), erstattet (sonst)
     * @param zahl   Hoechstzahl oder Mindestbelohnung, je nach Bescheid
     */
    public record Ergebnis(Bescheid bescheid, Auftrag auftrag, int menge, long betrag,
                           long zahl) {
        static Ergebnis nur(Bescheid bescheid) {
            return new Ergebnis(bescheid, null, 0, 0L, 0L);
        }
    }

    /** Hoechstlaenge des Auftragstexts - die Spalte {@code text}. */
    public static final int TEXT_HOECHSTENS = 160;

    /** Hoechstlaenge eines Streitgrunds und eines Team-Vermerks [A13]. */
    public static final int GRUND_HOECHSTENS = 200;

    /** Kuerzester Streitgrund - derselbe wie bei einer Meldung ({@code Meldung}) [A13]. */
    public static final int GRUND_KUERZESTENS = Meldung.KUERZESTER_GRUND;

    /**
     * Wohin ein neuer Streit gemeldet wird [A13] - das Plugin steckt den BESTEHENDEN
     * Meldungsweg ein. Gerufen NACH dem Zug; ein Wurf laesst den Streit stehen.
     */
    @FunctionalInterface
    public interface Streitmelder {
        /**
         * @param melder      der Geber
         * @param betroffener der Nehmer
         * @param grund       {@code auftrag:<nr> <Grund>}
         */
        void melde(UUID melder, UUID betroffener, String grund);
    }

    /** Die Aufteilung eines Streitrests: Summe == rest [A13]. */
    public record Teilung(long nehmer, long geber) {
    }

    private final Auftragsablage ablage;
    private final Kasse kasse;
    private final Treuhand treuhand;
    private final Zug zug;
    private final Supplier<Auftragswerte> werte;
    private final IntSupplier handelsProzent;
    private final Supplier<Instant> uhr;
    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt, siehe {@link Steuersperre}. */
    private volatile Steuersperre steuersperre = Steuersperre.NIE;
    /** Der Meldungsweg fuer einen neuen Streit - ab Werk keiner (Tafel im Plugin) [A13]. */
    private volatile Streitmelder streitmelder = (melder, betroffener, grund) -> { };
    /** Wohin ein gestoerter Meldungsweg klagt [A13]. */
    private volatile java.util.function.Consumer<String> streitklage = zeile -> { };

    /**
     * @param handelsProzent {@code spielerhandel.marktgebuehr-prozent} - die Gebuehr liegt nie
     *                       darunter
     */
    public Auftragsbuch(Auftragsablage ablage, Kasse kasse, Treuhand treuhand, Zug zug,
                        Supplier<Auftragswerte> werte, IntSupplier handelsProzent,
                        Supplier<Instant> uhr) {
        this.ablage = Objects.requireNonNull(ablage);
        this.kasse = Objects.requireNonNull(kasse);
        this.treuhand = Objects.requireNonNull(treuhand);
        this.zug = Objects.requireNonNull(zug);
        this.werte = Objects.requireNonNull(werte);
        this.handelsProzent = Objects.requireNonNull(handelsProzent);
        this.uhr = Objects.requireNonNull(uhr);
    }

    /**
     * Die echte Sperre hereingeben - einmal beim Start [A9]. Die Tafel
     * SteuersperreTafelTest haelt die Verdrahtung im Plugin.
     */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    /**
     * Den Meldungsweg fuer einen neuen Streit hereingeben - einmal beim Start [A13].
     *
     * @param klage nimmt die Zeile, wenn das Melden wirft (der Streit bleibt trotzdem)
     */
    public void gibStreitmelder(Streitmelder melder, java.util.function.Consumer<String> klage) {
        this.streitmelder = Objects.requireNonNull(melder);
        this.streitklage = Objects.requireNonNull(klage);
    }

    /** Ein Auftrag, frisch aus der Ablage - auch nach einem ungewissen Zug [A9]. */
    public java.util.Optional<Auftrag> hole(long nr) {
        return ablage.hole(nr);
    }

    /** Die offenen Auftraege, aelteste zuerst - fuer das Brett [A9]. */
    public List<Auftrag> offene() {
        // Dienste kommen erst mit Streit und Bedienung ans Brett (A13) [A12].
        return ablage.offene().stream().filter(a -> Auftrag.WARE.equals(a.art())).toList();
    }

    /** Was fuer diesen Geber seit seinem letzten Lesen geschah - fuer den Beitritt [A10]. */
    public List<Auftrag> ungeleseneFuer(UUID geber) {
        return ablage.ungeleseneFuer(geber);
    }

    /** Vermerkt "gelesen" - erst NACH dem Senden aufrufen [A10]. */
    public boolean gelesen(long nr, UUID geber) {
        return ablage.gelesen(nr, geber);
    }

    /** Die geltenden Werte - fuer die Seiten des Bretts [A9]. */
    public Auftragswerte werte() {
        return werte.get();
    }

    /** Was einstellen kosten wuerde: Belohnung plus Gebuehr, ohne etwas zu buchen. */
    public long gebuehr(long belohnung) {
        return werte.get().gebuehr(belohnung, handelsProzent.getAsInt());
    }

    /** Einen Lieferauftrag einstellen: Belohnung in die Treuhand, Gebuehr an den Bund. */
    public Ergebnis einstellen(UUID geber, String muster, int menge, long belohnung,
                               String text) {
        if (muster == null || muster.isBlank() || menge < 1) {
            return werte.get().an() ? Ergebnis.nur(Bescheid.UNGUELTIG)
                    : Ergebnis.nur(Bescheid.AUS);
        }
        return stelleEin(geber, Auftrag.WARE, muster, menge, belohnung, text);
    }

    /**
     * Einen Dienstauftrag einstellen [A12] - DERSELBE Weg wie die Ware (Gebuehr, Treuhand,
     * Steuersperre, Deckel im selben Zug), nur menge 0 und kein muster. Noch ohne Bedienung:
     * ohne Streit (A13) waere jeder Dienst ein Geldloch.
     */
    public Ergebnis einstellenDienst(UUID geber, long belohnung, String text) {
        return stelleEin(geber, Auftrag.DIENST, null, 0, belohnung, text);
    }

    private Ergebnis stelleEin(UUID geber, String art, String muster, int menge,
                               long belohnung, String text) {
        Auftragswerte w = werte.get();
        if (!w.an()) {
            return Ergebnis.nur(Bescheid.AUS);
        }
        if (geber == null || text == null || text.length() > TEXT_HOECHSTENS) {
            return Ergebnis.nur(Bescheid.UNGUELTIG);
        }
        if (steuersperre.bundkaufGesperrt(geber)) {
            return Ergebnis.nur(Bescheid.STEUERSCHULD);
        }
        if (belohnung < w.belohnungMindestens()) {
            return new Ergebnis(Bescheid.ZU_KLEIN, null, 0, 0L, w.belohnungMindestens());
        }
        if (w.hoechstensOffenJeSpieler() > 0
                && ablage.offeneVon(geber).size() >= w.hoechstensOffenJeSpieler()) {
            return new Ergebnis(Bescheid.HOECHSTZAHL, null, 0, 0L, w.hoechstensOffenJeSpieler());
        }
        long gebuehr = w.gebuehr(belohnung, handelsProzent.getAsInt());
        long gesamt = Math.addExact(belohnung, gebuehr);
        // Die tragende Zeile: der Speicherzug rollt nichts zurueck.
        if (kasse.guthaben(geber) < gesamt) {
            return new Ergebnis(Bescheid.ZU_WENIG_GELD, null, 0, gesamt, 0L);
        }
        Instant jetzt = uhr.get().truncatedTo(ChronoUnit.MILLIS);
        Auftrag entwurf = new Auftrag(0L, geber, art, muster, menge, 0, text,
                belohnung, belohnung, gebuehr, Auftrag.Zustand.OFFEN, jetzt,
                jetzt.plus(Duration.ofDays(w.laufzeitTage())));
        try {
            return zug.fuehreAus(() -> {
                Auftrag gelegt = ablage.lege(entwurf);
                if (!kasse.abbuchen(geber, belohnung, Buchungsgrund.AUFTRAG_HINTERLEGT)) {
                    throw new IllegalStateException("Auftragsbelohnung nicht gedeckt trotz"
                            + " Pruefung: " + geber);
                }
                treuhand.einzahlen(belohnung, Buchungsgrund.TREUHAND_EINGANG);
                if (gebuehr > 0L
                        && !kasse.abbuchen(geber, gebuehr, Buchungsgrund.AUFTRAG_GEBUEHR)) {
                    throw new IllegalStateException("Auftragsgebuehr nicht gedeckt trotz"
                            + " Pruefung: " + geber);
                }
                return new Ergebnis(Bescheid.GUT, gelegt, menge, gesamt, 0L);
            });
        } catch (Zug.Ungewiss ungewiss) {
            return new Ergebnis(Bescheid.UNGEWISS, null, menge, gesamt, 0L);
        }
    }

    /**
     * Liefern: zu viel wird auf den Rest gekuerzt ({@link Ergebnis#menge} nimmt das Menue).
     * Anteilig abgerundet; wer das Letzte liefert, bekommt den ganzen Rest.
     */
    public Ergebnis liefern(UUID lieferer, long nr, String muster, int menge) {
        if (lieferer == null || menge < 1) {
            return Ergebnis.nur(Bescheid.UNGUELTIG);
        }
        Auftrag a = ablage.hole(nr).orElse(null);
        if (a == null) {
            return Ergebnis.nur(Bescheid.UNBEKANNT);
        }
        if (a.zustand() != Auftrag.Zustand.OFFEN) {
            return new Ergebnis(Bescheid.NICHT_OFFEN, a, 0, 0L, 0L);
        }
        if (a.geber().equals(lieferer)) {
            return new Ergebnis(Bescheid.EIGENER, a, 0, 0L, 0L);
        }
        if (!a.frist().isAfter(uhr.get())) {
            return new Ergebnis(Bescheid.ABGELAUFEN, a, 0, 0L, 0L);
        }
        if (muster == null || !muster.equals(a.muster())) {
            return new Ergebnis(Bescheid.FALSCHE_WARE, a, 0, 0L, 0L);
        }
        int genommen = Math.min(menge, a.offen());
        boolean letzte = genommen == a.offen();
        long betrag = letzte ? a.rest()
                : Math.multiplyExact(a.belohnung(), (long) genommen) / a.menge();
        Instant jetzt = uhr.get().truncatedTo(ChronoUnit.MILLIS);
        try {
            return zug.fuehreAus(() -> {
                if (!ablage.liefere(a.id(), a.geliefert(), lieferer, genommen, betrag, letzte,
                        jetzt)) {
                    return new Ergebnis(Bescheid.VERALTET, a, 0, 0L, 0L);
                }
                merke(a);
                if (betrag > 0L) {
                    if (!treuhand.abbuchen(betrag, Buchungsgrund.TREUHAND_AUSGANG)) {
                        throw new IllegalStateException("Treuhand deckt die Belohnung nicht: "
                                + a.id());
                    }
                    kasse.gutschreiben(lieferer, betrag, Buchungsgrund.AUFTRAG_BELOHNUNG);
                }
                return new Ergebnis(Bescheid.GUT, ablage.hole(a.id()).orElse(a), genommen,
                        betrag, 0L);
            });
        } catch (Zug.Ungewiss ungewiss) {
            return new Ergebnis(Bescheid.UNGEWISS, a, genommen, betrag, 0L);
        }
    }

    /** Der Geber zieht zurueck: der offene Rest kommt zurueck, die Gebuehr nicht. */
    public Ergebnis zurueckziehen(UUID geber, long nr) {
        Auftrag a = ablage.hole(nr).orElse(null);
        if (a == null) {
            return Ergebnis.nur(Bescheid.UNBEKANNT);
        }
        if (!a.geber().equals(geber)) {
            return new Ergebnis(Bescheid.NICHT_DEINER, a, 0, 0L, 0L);
        }
        return schliesse(a, Auftrag.Zustand.ZURUECK);
    }

    /** Alle offenen Auftraege mit abgelaufener Frist: Rest an den Geber zurueck. */
    public List<Ergebnis> ablaufen(Instant jetzt) {
        List<Ergebnis> erledigt = new ArrayList<>();
        List<Auftrag> laufend = new ArrayList<>(ablage.offene());
        // Die Laufzeit gilt fuer einen Dienst bis "fertig" - danach nur die Abnahmefrist.
        laufend.addAll(ablage.mitZustand(Auftrag.Zustand.ANGENOMMEN));
        for (Auftrag a : laufend) {
            if (!a.frist().isAfter(jetzt)) {
                erledigt.add(schliesse(a, Auftrag.Zustand.ABGELAUFEN));
            }
        }
        return erledigt;
    }

    /**
     * Dienst annehmen [A12]: genau einer, nie der Geber, nur vor Ablauf der Laufzeit. Bucht
     * nichts - die Belohnung bleibt in der Treuhand bis zur Abnahme.
     */
    public Ergebnis annehmen(UUID nehmer, long nr) {
        Auftrag a = ablage.hole(nr).orElse(null);
        if (a == null || nehmer == null) {
            return Ergebnis.nur(a == null ? Bescheid.UNBEKANNT : Bescheid.UNGUELTIG);
        }
        if (!Auftrag.DIENST.equals(a.art())) {
            return new Ergebnis(Bescheid.UNGUELTIG, a, 0, 0L, 0L);
        }
        if (a.zustand() != Auftrag.Zustand.OFFEN) {
            return new Ergebnis(Bescheid.NICHT_OFFEN, a, 0, 0L, 0L);
        }
        if (a.geber().equals(nehmer)) {
            return new Ergebnis(Bescheid.EIGENER, a, 0, 0L, 0L);
        }
        if (!a.frist().isAfter(uhr.get())) {
            return new Ergebnis(Bescheid.ABGELAUFEN, a, 0, 0L, 0L);
        }
        if (!ablage.nimmAn(a.id(), nehmer)) {
            return new Ergebnis(Bescheid.VERALTET, a, 0, 0L, 0L);
        }
        return new Ergebnis(Bescheid.GUT, ablage.hole(a.id()).orElse(a), 0, 0L, 0L);
    }

    /**
     * Der Nehmer meldet fertig [A12]: nur er, nur aus {@code angenommen}, nur vor Ablauf der
     * Laufzeit. Ab jetzt laeuft die Abnahmefrist; der Geber bekommt die Marke im Zug.
     */
    public Ergebnis fertigMelden(UUID nehmer, long nr) {
        Auftrag a = ablage.hole(nr).orElse(null);
        if (a == null) {
            return Ergebnis.nur(Bescheid.UNBEKANNT);
        }
        if (a.zustand() != Auftrag.Zustand.ANGENOMMEN) {
            return new Ergebnis(Bescheid.NICHT_OFFEN, a, 0, 0L, 0L);
        }
        if (nehmer == null || !nehmer.equals(a.nehmer())) {
            return new Ergebnis(Bescheid.NICHT_DEINER, a, 0, 0L, 0L);
        }
        Instant jetzt = uhr.get().truncatedTo(ChronoUnit.MILLIS);
        if (!a.frist().isAfter(jetzt)) {
            return new Ergebnis(Bescheid.ABGELAUFEN, a, 0, 0L, 0L);
        }
        try {
            return zug.fuehreAus(() -> {
                if (!ablage.meldeFertig(a.id(), nehmer, jetzt)) {
                    return new Ergebnis(Bescheid.VERALTET, a, 0, 0L, 0L);
                }
                merke(a);
                return new Ergebnis(Bescheid.GUT, ablage.hole(a.id()).orElse(a), 0, 0L, 0L);
            });
        } catch (Zug.Ungewiss ungewiss) {
            return new Ergebnis(Bescheid.UNGEWISS, frisch(a), 0, 0L, 0L);
        }
    }

    /**
     * Abnehmen [A12] - die EINE Stelle, die einen Dienst auszahlt: der Geber von Hand, und
     * der Takt nach der Abnahmefrist ({@link #abnahmefrist}) ruft genau diese Methode. Nur aus
     * {@code fertig}, nur mit dem Geber in der Bedingung; Treuhand -> Nehmer in EINEM Zug,
     * dazu die Marke fuer den Nehmer.
     */
    public Ergebnis abnehmen(UUID geber, long nr) {
        Auftrag a = ablage.hole(nr).orElse(null);
        if (a == null) {
            return Ergebnis.nur(Bescheid.UNBEKANNT);
        }
        if (geber == null || !geber.equals(a.geber())) {
            return new Ergebnis(Bescheid.NICHT_DEINER, a, 0, 0L, 0L);
        }
        if (a.zustand() != Auftrag.Zustand.FERTIG) {
            return new Ergebnis(Bescheid.NICHT_OFFEN, a, 0, 0L, 0L);
        }
        long betrag = a.rest();
        try {
            return zug.fuehreAus(() -> {
                if (!ablage.nimmAb(a.id(), geber)) {
                    return new Ergebnis(Bescheid.VERALTET, a, 0, 0L, 0L);
                }
                if (!ablage.merkeNehmerUngelesen(a.id(), a.nehmer())) {
                    throw new IllegalStateException("Auftrag " + a.id() + ": Marke fuer den"
                            + " Nehmer nicht gesetzt");
                }
                if (betrag > 0L) {
                    if (!treuhand.abbuchen(betrag, Buchungsgrund.TREUHAND_AUSGANG)) {
                        throw new IllegalStateException("Treuhand deckt die Belohnung nicht: "
                                + a.id());
                    }
                    kasse.gutschreiben(a.nehmer(), betrag, Buchungsgrund.AUFTRAG_BELOHNUNG);
                }
                return new Ergebnis(Bescheid.GUT, ablage.hole(a.id()).orElse(a), 0, betrag, 0L);
            });
        } catch (Zug.Ungewiss ungewiss) {
            return new Ergebnis(Bescheid.UNGEWISS, frisch(a), 0, betrag, 0L);
        }
    }

    /**
     * Der Takt [A12]: jeder fertige Dienst, dessen Abnahmefrist ({@code fertig_am} plus
     * {@code auftraege.abnahme-tage}) erreicht ist, wird abgenommen - ueber {@link #abnehmen},
     * keine zweite Auszahlung. Ein zweiter Lauf findet nichts mehr in {@code fertig}.
     */
    public List<Ergebnis> abnahmefrist(Instant jetzt) {
        Duration frist = Duration.ofDays(werte.get().abnahmeTage());
        List<Ergebnis> erledigt = new ArrayList<>();
        for (Auftrag a : ablage.mitZustand(Auftrag.Zustand.FERTIG)) {
            if (!a.fertigAm().plus(frist).isAfter(jetzt)) {
                erledigt.add(abnehmen(a.geber(), a.id()));
            }
        }
        return erledigt;
    }

    /**
     * Der Geber lehnt die Abnahme ab [A13] - die EINE Stelle, die einen Streit ausloest. Nur
     * der Geber, nur aus {@code fertig}, nur vor Ende der Abnahmefrist (danach ist der Nehmer
     * durch die Frist geschuetzt), Grund Pflicht. Bucht nichts: der Rest bleibt in der
     * Treuhand, die Frist steht (abnahmefrist fragt nur {@code fertig}). Danach geht der
     * Streit ueber den eingesteckten {@link Streitmelder} an das Team.
     */
    public Ergebnis ablehnen(UUID geber, long nr, String grund) {
        if (grund == null || !Klartext.brauchbar(grund, GRUND_KUERZESTENS, GRUND_HOECHSTENS)
                || !Klartext.nurSichtbares(grund)) {
            return Ergebnis.nur(Bescheid.UNGUELTIG);
        }
        String rein = grund.trim();
        Auftrag a = ablage.hole(nr).orElse(null);
        if (a == null) {
            return Ergebnis.nur(Bescheid.UNBEKANNT);
        }
        if (geber == null || !geber.equals(a.geber())) {
            return new Ergebnis(Bescheid.NICHT_DEINER, a, 0, 0L, 0L);
        }
        if (a.zustand() != Auftrag.Zustand.FERTIG) {
            return new Ergebnis(Bescheid.NICHT_OFFEN, a, 0, 0L, 0L);
        }
        Duration frist = Duration.ofDays(werte.get().abnahmeTage());
        if (!a.fertigAm().plus(frist).isAfter(uhr.get())) {
            return new Ergebnis(Bescheid.ABGELAUFEN, a, 0, 0L, 0L);
        }
        Ergebnis e;
        try {
            e = zug.fuehreAus(() -> {
                if (!ablage.streite(a.id(), geber, rein)) {
                    return new Ergebnis(Bescheid.VERALTET, a, 0, 0L, 0L);
                }
                // Der Nehmer erfaehrt beim Beitritt, dass seine Belohnung festgehalten wird
                // [A14, Pruefer 13] - die Marke im Zug, wie bei entscheide.
                if (!ablage.merkeNehmerUngelesen(a.id(), a.nehmer())) {
                    throw new IllegalStateException("Auftrag " + a.id() + ": Marke fuer den"
                            + " Nehmer nicht gesetzt");
                }
                return new Ergebnis(Bescheid.GUT, ablage.hole(a.id()).orElse(a), 0, 0L, 0L);
            });
        } catch (Zug.Ungewiss ungewiss) {
            // Kein Melden: ob der Streit steht, ist unklar; die Streitliste zeigt ihn, wenn ja.
            return new Ergebnis(Bescheid.UNGEWISS, frisch(a), 0, 0L, 0L);
        }
        if (e.bescheid() == Bescheid.GUT) {
            try {
                streitmelder.melde(a.geber(), a.nehmer(), "auftrag:" + a.id() + " " + rein);
            } catch (RuntimeException fehler) {
                streitklage.accept("Auftrag " + a.id() + ": Streit steht, die Meldung ans Team"
                        + " ging nicht (" + fehler.getClass().getSimpleName() + ": "
                        + fehler.getMessage() + ") - er steht in /auftrag streitfaelle.");
            }
        }
        return e;
    }

    /** Die Streitfaelle, aelteste zuerst - fuer das Team [A13]. */
    public List<Auftrag> streitfaelle() {
        return ablage.mitZustand(Auftrag.Zustand.STREIT);
    }

    /** Der Vermerk (Streitgrund) eines Auftrags [A13]. */
    public String vermerk(long nr) {
        return ablage.vermerk(nr);
    }

    /**
     * Aufteilung eines Streitrests [A13]: der Nehmer bekommt {@code floor(rest * prozent /
     * 100)}, der Geber den Rest. Ohne Ueberlauf gerechnet (rest durch 100 zuerst).
     */
    public static Teilung teile(long rest, int prozentNehmer) {
        if (rest < 0L || prozentNehmer < 0 || prozentNehmer > 100) {
            throw new IllegalArgumentException("Teilung " + rest + " zu " + prozentNehmer
                    + " Prozent");
        }
        long nehmer = rest / 100L * prozentNehmer + rest % 100L * prozentNehmer / 100L;
        return new Teilung(nehmer, rest - nehmer);
    }

    /**
     * Das Team entscheidet einen Streit [A13]: nur aus {@code streit} (der Zustand in der
     * Bedingung ist der Riegel - zweimal entscheiden zahlt einmal). In EINEM Zug: Nehmer
     * seinen Anteil (AUFTRAG_BELOHNUNG), Geber den Rest (AUFTRAG_ERSTATTET), je aus der
     * Treuhand; ein Betrag 0 bucht nichts. Beide bekommen die Marke im Zug.
     *
     * @param team    wer entscheidet; {@code null} = die Konsole
     * @param prozent Anteil des Nehmers, 0 (ganz an den Geber) bis 100 (ganz an den Nehmer)
     * @return {@link Ergebnis#betrag} = an den Nehmer, {@link Ergebnis#zahl} = an den Geber
     */
    public Ergebnis entscheide(UUID team, long nr, int prozent, String vermerk) {
        String zusatz = vermerk == null ? "" : vermerk.trim();
        if (prozent < 0 || prozent > 100 || !Klartext.brauchbar(zusatz, 0, GRUND_HOECHSTENS)
                || !Klartext.nurSichtbares(zusatz)) {
            return Ergebnis.nur(Bescheid.UNGUELTIG);
        }
        Auftrag a = ablage.hole(nr).orElse(null);
        if (a == null) {
            return Ergebnis.nur(Bescheid.UNBEKANNT);
        }
        if (a.zustand() != Auftrag.Zustand.STREIT) {
            return new Ergebnis(Bescheid.NICHT_OFFEN, a, 0, 0L, 0L);
        }
        Teilung t = teile(a.rest(), prozent);
        String anhang = " | Team " + prozent + "% an den Nehmer"
                + (zusatz.isEmpty() ? "" : ": " + zusatz);
        try {
            return zug.fuehreAus(() -> {
                if (!ablage.entscheide(a.id(), team, anhang)) {
                    return new Ergebnis(Bescheid.VERALTET, a, 0, 0L, 0L);
                }
                merke(a);
                if (!ablage.merkeNehmerUngelesen(a.id(), a.nehmer())) {
                    throw new IllegalStateException("Auftrag " + a.id() + ": Marke fuer den"
                            + " Nehmer nicht gesetzt");
                }
                zahleAus(a, t.nehmer(), a.nehmer(), Buchungsgrund.AUFTRAG_BELOHNUNG);
                zahleAus(a, t.geber(), a.geber(), Buchungsgrund.AUFTRAG_ERSTATTET);
                return new Ergebnis(Bescheid.GUT, ablage.hole(a.id()).orElse(a), 0, t.nehmer(),
                        t.geber());
            });
        } catch (Zug.Ungewiss ungewiss) {
            return new Ergebnis(Bescheid.UNGEWISS, frisch(a), 0, t.nehmer(), t.geber());
        }
    }

    /** Treuhand -> Spieler, im Zug des Aufrufers; 0 bucht nichts [A13]. */
    private void zahleAus(Auftrag a, long betrag, UUID an, Buchungsgrund grund) {
        if (betrag <= 0L) {
            return;
        }
        if (!treuhand.abbuchen(betrag, Buchungsgrund.TREUHAND_AUSGANG)) {
            throw new IllegalStateException("Treuhand deckt den Entscheid nicht: " + a.id());
        }
        kasse.gutschreiben(an, betrag, grund);
    }

    /** Nach einem ungewissen Zug: den Auftrag frisch lesen; geht auch das nicht, den alten. */
    private Auftrag frisch(Auftrag a) {
        try {
            return ablage.hole(a.id()).orElse(a);
        } catch (RuntimeException fehler) {
            return a;
        }
    }

    /**
     * Die Marke fuer den Geber - IM Zug: rollt die Buchung zurueck, rollt sie mit, und ein
     * Absturz nach dem Festschreiben verliert sie nicht [A10, antwort-als-zustand].
     */
    private void merke(Auftrag a) {
        if (!ablage.merkeUngelesen(a.id(), a.geber())) {
            throw new IllegalStateException("Auftrag " + a.id() + ": Marke fuer den Geber"
                    + " nicht gesetzt");
        }
    }

    private Ergebnis schliesse(Auftrag a, Auftrag.Zustand neu) {
        boolean angenommen = a.zustand() == Auftrag.Zustand.ANGENOMMEN
                && neu == Auftrag.Zustand.ABGELAUFEN;
        if (a.zustand() != Auftrag.Zustand.OFFEN && !angenommen) {
            return new Ergebnis(Bescheid.NICHT_OFFEN, a, 0, 0L, 0L);
        }
        long rest = a.rest();
        try {
            return zug.fuehreAus(() -> {
                if (angenommen ? !ablage.laufeAb(a.id(), a.nehmer())
                        : !ablage.schliesse(a.id(), a.geliefert(), neu)) {
                    return new Ergebnis(Bescheid.VERALTET, a, 0, 0L, 0L);
                }
                if (neu == Auftrag.Zustand.ABGELAUFEN) {
                    merke(a);
                }
                if (rest > 0L) {
                    if (!treuhand.abbuchen(rest, Buchungsgrund.TREUHAND_AUSGANG)) {
                        throw new IllegalStateException("Treuhand deckt den Rest nicht: "
                                + a.id());
                    }
                    kasse.gutschreiben(a.geber(), rest, Buchungsgrund.AUFTRAG_ERSTATTET);
                }
                return new Ergebnis(Bescheid.GUT, ablage.hole(a.id()).orElse(a), 0, rest, 0L);
            });
        } catch (Zug.Ungewiss ungewiss) {
            return new Ergebnis(Bescheid.UNGEWISS, a, 0, rest, 0L);
        }
    }
}
