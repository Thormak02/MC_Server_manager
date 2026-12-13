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
        NICHT_OFFEN, EIGENER, NICHT_DEINER, FALSCHE_WARE, ABGELAUFEN, VERALTET, UNGEWISS,
        /** Ein Teammitglied ist selbst Geber oder Nehmer des Streits [A15, Pruefer 14]. */
        SELBST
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

    /**
     * Ob dieser Text ein Dienst-Text sein kann [A26, Pruefer 24] - DIE eine Regel fuer das
     * Buch (stelleEin), das Eingabefenster und den Entwurf: hoechstens {@link #TEXT_HOECHSTENS}
     * Zeichen, kein Steuer- oder Abschnittszeichen, nichts Unsichtbares (Umkehrzeichen,
     * Nullbreite) und mindestens ein Zeichen, das kein Leerraum ist - ein Text nur aus
     * geschuetzten Leerzeichen sagt so wenig wie ein leerer. Was als sichtbar zaehlt
     * (Fueller, kombinierende Zeichen, Variantenwaehler nicht), sagt seit Pruefer 28 die EINE
     * Regel {@link Klartext#eingabeBrauchbar} - ein Text nur aus ihnen steht sonst als leeres
     * "Dienst: " am Brett. Auch die Auftragstafel fragt hier, fuer ihren gekuerzten Text.
     */
    public static boolean dienstTextBrauchbar(String text) {
        return Klartext.eingabeBrauchbar(text, 1, TEXT_HOECHSTENS);
    }

    /**
     * Ob dieser Text der Text einer Ware sein kann [Pruefer 28] - fuer Buch (stelleEin) und
     * Eingabefenster: leer bleibt erlaubt, ein nicht leerer muss sichtbar brauchbar sein
     * (kein Umkehrzeichen, nicht nur Fueller), sonst dreht er die Zeile in fremder Lore.
     */
    public static boolean warenTextBrauchbar(String text) {
        return Klartext.eingabeBrauchbar(text, 0, TEXT_HOECHSTENS);
    }

    /** Hoechstlaenge eines Streitgrunds und eines Team-Vermerks [A13]. */
    public static final int GRUND_HOECHSTENS = 200;

    /**
     * Ob dieser Grund (Ablehnen, Entfernen, Vermerk) brauchbar ist [Pruefer 28] - fuer Buch und
     * Fenster dieselbe Frage an {@link Klartext#eingabeBrauchbar}: drei geschuetzte
     * Leerzeichen oder Fueller sind kein Grund, das Team wuesste nicht, was fehlt.
     */
    public static boolean grundBrauchbar(String grund, int kuerzestens) {
        return Klartext.eingabeBrauchbar(grund, kuerzestens, GRUND_HOECHSTENS);
    }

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

    /**
     * Die offenen Auftraege, aelteste zuerst - fuer das Brett [A9]; seit A24 auch Dienste
     * (das Menue stellt sie ein und nimmt sie an). Ein angenommener Dienst ist nicht offen.
     */
    public List<Auftrag> offene() {
        return ablage.offene();
    }

    /**
     * Die laufenden Dienste dieses Spielers (Geber oder Nehmer; angenommen, fertig, im Streit)
     * - fuer "Meine Auftraege" am Kontorschreiber [A25].
     */
    public List<Auftrag> laufendeVon(UUID wer) {
        return ablage.laufendeVon(wer);
    }

    /** Was fuer diesen Geber seit seinem letzten Lesen geschah - fuer den Beitritt [A10]. */
    public List<Auftrag> ungeleseneFuer(UUID geber) {
        return ablage.ungeleseneFuer(geber);
    }

    /**
     * Vermerkt "gelesen" - erst NACH dem Senden, und nur im GELESENEN Zustand: eine neuere
     * Entscheidung bleibt ungelesen [A10, A16]. Ohne Zustand (null) vermerkt es nichts.
     */
    public boolean gelesen(long nr, UUID geber, Auftrag.Zustand zustand) {
        return zustand != null && ablage.gelesen(nr, geber, zustand);
    }

    /** Was fuer diesen Nehmer seit seinem letzten Lesen geschah, aelteste zuerst [A15]. */
    public List<Auftrag> ungeleseneFuerNehmer(UUID nehmer) {
        return ablage.ungeleseneFuerNehmer(nehmer);
    }

    /**
     * Vermerkt "gelesen" fuer den Nehmer - erst NACH dem Senden, und nur im GELESENEN
     * Zustand: eine neuere Entscheidung bleibt ungelesen [A15].
     */
    public boolean nehmerGelesen(long nr, UUID nehmer, Auftrag.Zustand zustand) {
        return ablage.nehmerGelesen(nr, nehmer, zustand);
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
        // Ein Dienst ohne Text sagt nicht, was zu tun ist [A24]: Pflicht, nur fuer den Dienst;
        // dieselbe Regel wie im Fenster [A26].
        if (Auftrag.DIENST.equals(art) ? !dienstTextBrauchbar(text)
                : !warenTextBrauchbar(text)) {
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
        Ergebnis ergebnis;
        try {
            ergebnis = zug.fuehreAus(() -> {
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
        if (letzte && ergebnis.bescheid() == Bescheid.GUT) {
            try {
                erfuellt.accept(lieferer, ergebnis.auftrag());
            } catch (RuntimeException fehler) {
                // Die Auszahlung steht schon fest - der Lohn faellt dann aus, mehr nicht.
            }
        }
        return ergebnis;
    }

    /**
     * Der Haken nach der Lieferung, die einen Lieferauftrag ERFUELLT [J44-Behebung,
     * Verdienst-Ereignis vorratshaltung] - mit dem Lieferer dieser letzten Lieferung (der
     * Auftrag selbst nennt bei Ware keinen Nehmer). Gerufen NACH dem Zug, also nur fuer
     * eine festgeschriebene Auszahlung; ein Wurf des Hakens aendert an ihr nichts. Ob die
     * Ware als Vorrat zaehlt, entscheidet der Haken (der Kern kennt nur den Stuecktext).
     */
    private volatile java.util.function.BiConsumer<UUID, Auftrag> erfuellt = (w, a) -> { };

    /** Setzt den Erfuellungs-Haken [J44-Behebung] - einmal beim Start; {@code null} = keiner. */
    public void gibErfuellungshaken(java.util.function.BiConsumer<UUID, Auftrag> haken) {
        erfuellt = haken == null ? (w, a) -> { } : haken;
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
        return schliesse(a, Auftrag.Zustand.ZURUECK, null, null);
    }

    /**
     * Das Team nimmt einen anstoessigen Auftrag vom Brett [A21]: aus {@code offen} (Liefer-
     * und Dienstauftrag vor der Annahme, auch mit Teillieferungen) und seit A22 auch ein
     * ANGENOMMENER Dienst - ueber DIESELBE Schliessung wie {@link #zurueckziehen}: der offene
     * Rest geht an den Geber (AUFTRAG_ERSTATTET), die Gebuehr bleibt weg. Der Grund wird der
     * Vermerk, der Geber bekommt seine Marke im Zug (antwort-als-zustand), beim angenommenen
     * Dienst auch der Nehmer. Aus jedem anderen Zustand (fertig, Streit, geschlossen):
     * {@link Bescheid#NICHT_OFFEN} mit dem Auftrag - der Befehl nennt den wahren Weg.
     *
     * @param team wer entfernt; {@code null} = die Konsole
     * @param grund Pflicht, hoechstens {@link #GRUND_HOECHSTENS} sichtbare Zeichen
     */
    public Ergebnis entferne(UUID team, long nr, String grund) {
        String text = grund == null ? "" : grund.trim();
        if (!grundBrauchbar(text, 1)) {
            return Ergebnis.nur(Bescheid.UNGUELTIG);
        }
        Auftrag a = ablage.hole(nr).orElse(null);
        if (a == null) {
            return Ergebnis.nur(Bescheid.UNBEKANNT);
        }
        // Einen angenommenen Dienst in eigener Sache entfernt ein ANDERES Teammitglied - wie
        // beim Entscheid; sonst holte sich ein Geber im Team die Belohnung am Nehmer vorbei
        // zurueck. Die Konsole (null) bleibt erlaubt [A22].
        if (a.zustand() == Auftrag.Zustand.ANGENOMMEN && team != null
                && (team.equals(a.geber()) || team.equals(a.nehmer()))) {
            return new Ergebnis(Bescheid.SELBST, a, 0, 0L, 0L);
        }
        return schliesse(a, Auftrag.Zustand.ZURUECK, team, text);
    }

    /** Alle offenen Auftraege mit abgelaufener Frist: Rest an den Geber zurueck. */
    public List<Ergebnis> ablaufen(Instant jetzt) {
        List<Ergebnis> erledigt = new ArrayList<>();
        List<Auftrag> laufend = new ArrayList<>(ablage.offene());
        // Die Laufzeit gilt fuer einen Dienst bis "fertig" - danach nur die Abnahmefrist.
        laufend.addAll(ablage.mitZustand(Auftrag.Zustand.ANGENOMMEN));
        for (Auftrag a : laufend) {
            if (!a.frist().isAfter(jetzt)) {
                erledigt.add(schliesse(a, Auftrag.Zustand.ABGELAUFEN, null, null));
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
        // Die Grenze je Nehmer [A26, Pruefer 24]: nur ANGENOMMEN zaehlt - ein fertig
        // gemeldeter Dienst zahlt die Abnahmefrist von selbst aus.
        int grenze = werte.get().hoechstensAngenommenJeSpieler();
        if (grenze > 0 && angenommenVon(nehmer) >= grenze) {
            return new Ergebnis(Bescheid.HOECHSTZAHL, a, 0, 0L, grenze);
        }
        // Im Zug wie jede andere Tat des Buchs [A27] - ein Wurf geht wie bisher an den
        // Aufrufer ("vielleicht angenommen"); der Zug des Plugins stoesst die Auftragstafel an.
        if (!zug.fuehreAus(() -> ablage.nimmAn(a.id(), nehmer, fertigBis()))) {
            return new Ergebnis(Bescheid.VERALTET, a, 0, 0L, 0L);
        }
        return new Ergebnis(Bescheid.GUT, ablage.hole(a.id()).orElse(a), 0, 0L, 0L);
    }

    /**
     * Bis wann ein jetzt angenommener Dienst fertig sein muss [A26] - {@code null} bei
     * {@code auftraege.fertig-frist-tage: 0}. Die Ablage nimmt das Fruehere aus dieser Zeit
     * und der Laufzeit; ohne Fertigmeldung schliesst {@link #ablaufen} wie bisher.
     */
    public Instant fertigBis() {
        int tage = werte.get().fertigFristTage();
        return tage == 0 ? null
                : uhr.get().truncatedTo(ChronoUnit.MILLIS).plus(Duration.ofDays(tage));
    }

    /** Wie viele Dienste dieser Spieler als Nehmer angenommen und noch nicht fertig hat [A26]. */
    private long angenommenVon(UUID nehmer) {
        return ablage.laufendeVon(nehmer).stream()
                .filter(x -> x.zustand() == Auftrag.Zustand.ANGENOMMEN
                        && nehmer.equals(x.nehmer()))
                .count();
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
     * der Takt nach der Abnahmefrist ({@link #abnahmefrist}) ruft dieselbe Auszahlung (mit
     * der Marke fuer den Geber, A27). Nur aus
     * {@code fertig}, nur mit dem Geber in der Bedingung; Treuhand -> Nehmer in EINEM Zug,
     * dazu die Marke fuer den Nehmer.
     */
    public Ergebnis abnehmen(UUID geber, long nr) {
        return abnehmen(geber, nr, false);
    }

    /**
     * Der Haken nach einer GUTEN Abnahme [J44, Verdienst-Ereignis auftragsbau] - der
     * Nehmer verdient an seinem Beruf. Gerufen NACH dem Zug, also nur fuer eine
     * festgeschriebene Auszahlung; ein Wurf des Hakens aendert an ihr nichts.
     */
    private volatile java.util.function.Consumer<Auftrag> abgenommen = a -> { };

    /** Setzt den Abnahme-Haken [J44] - einmal beim Start; {@code null} heisst keiner. */
    public void gibAbnahmehaken(java.util.function.Consumer<Auftrag> haken) {
        abgenommen = haken == null ? a -> { } : haken;
    }

    /**
     * Die Auszahlung selbst; nimmt der Takt ab ({@code geberMarke}), bekommt auch der Geber
     * seine Marke im Zug - er hat nichts getan und hoert es live oder beim Beitritt [A27].
     */
    private Ergebnis abnehmen(UUID geber, long nr, boolean geberMarke) {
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
        Ergebnis ergebnis;
        try {
            ergebnis = zug.fuehreAus(() -> {
                if (!ablage.nimmAb(a.id(), geber)) {
                    return new Ergebnis(Bescheid.VERALTET, a, 0, 0L, 0L);
                }
                if (!ablage.merkeNehmerUngelesen(a.id(), a.nehmer())) {
                    throw new IllegalStateException("Auftrag " + a.id() + ": Marke fuer den"
                            + " Nehmer nicht gesetzt");
                }
                if (geberMarke) {
                    merke(a);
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
        if (ergebnis.bescheid() == Bescheid.GUT && Auftrag.DIENST.equals(a.art())) {
            try {
                abgenommen.accept(ergebnis.auftrag());
            } catch (RuntimeException fehler) {
                // Die Auszahlung steht schon fest - der Lohn faellt dann aus, mehr nicht.
            }
        }
        return ergebnis;
    }

    /**
     * Der Takt [A12]: jeder fertige Dienst, dessen Abnahmefrist ({@code fertig_am} plus
     * {@code auftraege.abnahme-tage}) erreicht ist, wird abgenommen - ueber {@link #abnehmen},
     * keine zweite Auszahlung. Ein zweiter Lauf findet nichts mehr in {@code fertig}.
     */
    public List<Ergebnis> abnahmefrist(Instant jetzt) {
        List<Ergebnis> erledigt = new ArrayList<>();
        for (Auftrag a : ablage.mitZustand(Auftrag.Zustand.FERTIG)) {
            if (!abnahmeBis(a).isAfter(jetzt)) {
                erledigt.add(abnehmen(a.geber(), a.id(), true));
            }
        }
        return erledigt;
    }

    /**
     * Bis wann der Geber einen fertigen Dienst abnehmen oder ablehnen kann - DIE eine
     * Rechnung fuer den Takt, das Ablehnen und den Beitrittshinweis [A15].
     */
    public Instant abnahmeBis(Auftrag a) {
        return a.fertigAm().plus(Duration.ofDays(werte.get().abnahmeTage()));
    }

    /**
     * Der Geber lehnt die Abnahme ab [A13] - die EINE Stelle, die einen Streit ausloest. Nur
     * der Geber, nur aus {@code fertig}, nur vor Ende der Abnahmefrist (danach ist der Nehmer
     * durch die Frist geschuetzt), Grund Pflicht. Bucht nichts: der Rest bleibt in der
     * Treuhand, die Frist steht (abnahmefrist fragt nur {@code fertig}). Danach geht der
     * Streit ueber den eingesteckten {@link Streitmelder} an das Team.
     */
    public Ergebnis ablehnen(UUID geber, long nr, String grund) {
        if (!grundBrauchbar(grund, GRUND_KUERZESTENS)) {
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
        if (!abnahmeBis(a).isAfter(uhr.get())) {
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
        if (prozent < 0 || prozent > 100 || !grundBrauchbar(zusatz, 0)) {
            return Ergebnis.nur(Bescheid.UNGUELTIG);
        }
        Auftrag a = ablage.hole(nr).orElse(null);
        if (a == null) {
            return Ergebnis.nur(Bescheid.UNBEKANNT);
        }
        if (a.zustand() != Auftrag.Zustand.STREIT) {
            return new Ergebnis(Bescheid.NICHT_OFFEN, a, 0, 0L, 0L);
        }
        // Streit in eigener Sache entscheidet ein ANDERES Teammitglied (Muster
        // Meldebuch.Bescheid.SELBST); die Konsole (null) bleibt erlaubt [A15, Pruefer 14].
        if (team != null && (team.equals(a.geber()) || team.equals(a.nehmer()))) {
            return new Ergebnis(Bescheid.SELBST, a, 0, 0L, 0L);
        }
        Teilung t = teile(a.rest(), prozent);
        String anhang = ANHANG_VOR + prozent + ANHANG_NACH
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

    /** Der Anhang des Entscheids im Vermerk: {@code " | Team <n>% an den Nehmer"} [A13]. */
    static final String ANHANG_VOR = " | Team ";
    static final String ANHANG_NACH = "% an den Nehmer";

    /**
     * Wie ein entschiedener Streit aufgeteilt wurde - fuer die Beitrittshinweise [A15]. Ohne
     * eigene Spalte (kein Schema-Schritt) aus dem Vermerk: der Prozentsatz des LETZTEN
     * Entscheid-Anhangs (der Geber schreibt seinen Grund VOR den Anhang und koennte dort
     * einen falschen pflanzen), gerechnet mit {@link #teile} ueber die Belohnung (ein Dienst
     * hat bis zum Streit {@code rest == belohnung}). Leer, wenn nicht entschieden oder kein
     * Anhang lesbar ist.
     */
    public java.util.Optional<Teilung> teilungNachEntscheid(Auftrag a) {
        if (a == null || a.zustand() != Auftrag.Zustand.ENTSCHIEDEN) {
            return java.util.Optional.empty();
        }
        return teilungAus(a.belohnung(), ablage.vermerk(a.id()));
    }

    /** Der letzte Entscheid-Anhang im Vermerk, geteilt; sonst leer [A15]. */
    static java.util.Optional<Teilung> teilungAus(long belohnung, String vermerk) {
        if (vermerk == null) {
            return java.util.Optional.empty();
        }
        int ab = vermerk.length();
        while ((ab = vermerk.lastIndexOf(ANHANG_VOR, ab - 1)) >= 0) {
            int von = ab + ANHANG_VOR.length();
            int bis = vermerk.indexOf(ANHANG_NACH, von);
            if (bis > von && bis - von <= 3 && vermerk.substring(von, bis).chars()
                    .allMatch(c -> c >= '0' && c <= '9')) {
                int prozent = Integer.parseInt(vermerk.substring(von, bis));
                if (prozent <= 100) {
                    return java.util.Optional.of(teile(belohnung, prozent));
                }
            }
            if (ab == 0) {
                break;
            }
        }
        return java.util.Optional.empty();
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

    /**
     * Die eine Schliessung (zurueckziehen, ablaufen, entfernen): offener Rest aus der
     * Treuhand an den Geber, in EINEM Zug.
     *
     * @param grund {@code null}: Geber oder Ablauf; sonst entfernt das Team ({@code team},
     *     null = Konsole) mit diesem Grund [A21]
     */
    private Ergebnis schliesse(Auftrag a, Auftrag.Zustand neu, UUID team, String grund) {
        boolean laeuftAb = a.zustand() == Auftrag.Zustand.ANGENOMMEN
                && neu == Auftrag.Zustand.ABGELAUFEN;
        // Das Team entfernt einen angenommenen Dienst [A22]; Liefer kennt kein ANGENOMMEN.
        boolean entferntAngenommen = a.zustand() == Auftrag.Zustand.ANGENOMMEN
                && grund != null && Auftrag.DIENST.equals(a.art());
        boolean angenommen = laeuftAb || entferntAngenommen;
        if (a.zustand() != Auftrag.Zustand.OFFEN && !angenommen) {
            return new Ergebnis(Bescheid.NICHT_OFFEN, a, 0, 0L, 0L);
        }
        long rest = a.rest();
        try {
            return zug.fuehreAus(() -> {
                boolean geschlossen;
                if (grund != null) {
                    geschlossen = ablage.entferne(a.id(), a.geliefert(), a.nehmer(), team,
                            grund);
                } else if (laeuftAb) {
                    geschlossen = ablage.laufeAb(a.id(), a.nehmer());
                } else {
                    geschlossen = ablage.schliesse(a.id(), a.geliefert(), neu);
                }
                if (!geschlossen) {
                    return new Ergebnis(Bescheid.VERALTET, a, 0, 0L, 0L);
                }
                // Der Geber erfaehrt Ablauf UND Entfernen auch abwesend [A10, A21].
                if (neu == Auftrag.Zustand.ABGELAUFEN || grund != null) {
                    merke(a);
                }
                // Der Nehmer verliert den Dienst nicht still [A15, A22]: seine Marke im
                // selben Zug.
                if (angenommen && !ablage.merkeNehmerUngelesen(a.id(), a.nehmer())) {
                    throw new IllegalStateException("Auftrag " + a.id() + ": Marke fuer den"
                            + " Nehmer nicht gesetzt");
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
