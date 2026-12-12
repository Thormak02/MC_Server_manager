package de.freimarken.kern;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Die Heirat [11.12.2026, B39, Plan Anhang B] - Antrag, Verlobung, Trauung, Scheidung und der
 * gemeinsame Heimatpunkt. Alle Regeln stehen HIER; Befehl und Pfarrer-Menue waehlen nur den
 * Satz.
 *
 * <p><b>Antrag und Verlobung leben nur im Speicher</b> und laufen ab ({@link Ehewerte}): Ein
 * Neustart verliert hoechstens einen offenen Antrag. Je Spieler hoechstens EIN offener Antrag
 * an ihn; ein neuer Antrag desselben Antragstellers ersetzt seinen alten. Hat der Gefragte
 * selbst schon um den Fragenden angehalten, wird nichts Neues gestellt - der Fragende nimmt
 * an (Wettlauf zweier gleichzeitiger Antraege).
 *
 * <p><b>Die Trauung</b> schliesst die Ehe in der Ablage (beide Zeilen oder keine) und bucht
 * die Gebuehr, beides in EINEM {@link Zug}. <b>Jeder Zahler bestaetigt seinen EIGENEN
 * Anteil</b> [B39-Behebung]: Der erste Klick legt eine Zusage ab (Verlobung und Anteil), erst
 * wenn jeder mit einem Anteil ueber 0 zugesagt hat, wird gebucht. Eine Zusage zu einem
 * anderen Anteil (Neuladen dazwischen) zaehlt nicht. Die Vorpruefung der Guthaben ist die tragende
 * Zeile: Der Speicherzug rollt nichts zurueck. Die Steuerschuld sperrt die Trauung je Zahler
 * (wie jeden Kauf) - und seit dem 12.12.2026 [41f, Nutzer] auch den VOLLZUG der Scheidung
 * fuer den, der ihn vollzieht und eine Gebuehr ueber 0 zahlt (dieselbe Regel
 * {@link Steuersperre#bundkaufGesperrt}). Einreichen und Zuruecknehmen sperrt sie nicht; der
 * Partner ohne Schuld darf nach der Bedenkzeit vollziehen und zahlen.
 *
 * <p><b>Die Scheidung</b> ist einseitig: Wer sie einreicht, setzt die Bedenkzeit in Gang und
 * zahlt dabei NICHTS; die Gebuehr ist erst beim Vollzug nach der Bedenkzeit faellig [41f,
 * Nutzer 12.12.2026], und zwar von dem, der vollzieht. Reicht sein Guthaben dann nicht, wird
 * abgelehnt und nichts gebucht - Ehe und Antrag bleiben stehen, er kann spaeter vollziehen.
 * Zuruecknehmen kann nur, wer eingereicht hat. Ein Partner, der nie wiederkommt (gebannt,
 * verschwunden), haelt also nichts auf. Mit der Ehe geht der gemeinsame Heimatpunkt.
 */
public final class Ehebuch {

    /** Ein offener Antrag. */
    public record Antrag(UUID von, UUID an, Instant bis) {
    }

    /** Eine angenommene Verlobung - die Voraussetzung der Trauung. */
    public record Verlobung(UUID antragsteller, UUID annehmender, Instant bis) {

        /** Der andere der beiden. */
        public UUID anderer(UUID wer) {
            return antragsteller.equals(wer) ? annehmender : antragsteller;
        }
    }

    public enum Antragbescheid { GESTELLT, AUS, SELBST, SCHON_VERHEIRATET, PARTNER_VERHEIRATET,
        SCHON_VERLOBT, PARTNER_VERLOBT, PARTNER_HAT_ANTRAG, GEGENANTRAG }

    public record Antwort(Antragbescheid bescheid, Optional<Antrag> antrag) {
    }

    public enum Annahmebescheid { VERLOBT, KEIN_ANTRAG, SCHON_VERHEIRATET, AUS }

    public record Annahme(Annahmebescheid bescheid, Optional<Verlobung> verlobung) {
    }

    public enum Trauungsbescheid { GETRAUT, AUS, NICHT_VERLOBT, PARTNER_FEHLT, STEUERSCHULD,
        ZU_WENIG_GELD, PREIS_GEAENDERT, SCHON_VERHEIRATET,
        /** Die eigene Zusage steht, der Partner muss seinen Anteil noch bestaetigen. */
        WARTET,
        /** Ob die Trauung ankam, ist offen - vielleicht gebucht, nie "nichts". */
        UNGEWISS }

    /**
     * Der Ausgang einer Trauung.
     *
     * @param partner  der andere der beiden, {@code null} ohne Verlobung
     * @param betroffen wer bei STEUERSCHULD, ZU_WENIG_GELD oder WARTET gemeint ist
     * @param betrag   bei ZU_WENIG_GELD und WARTET dessen Anteil, bei PREIS_GEAENDERT der
     *                 eigene Anteil, sonst die ganze Gebuehr
     */
    public record Trauung(Trauungsbescheid bescheid, UUID partner, UUID betroffen,
                          long betrag) {
    }

    public enum Scheidungsbescheid { EINGEREICHT, SCHON_EINGEREICHT, NICHT_VERHEIRATET,
        KEIN_ANTRAG, NICHT_DEIN_ANTRAG, ZURUECKGENOMMEN, ZU_FRUEH, ZU_WENIG_GELD,
        PREIS_GEAENDERT, GESCHIEDEN, UNGEWISS,
        /** Wer vollziehen will, hat Steuerschuld [41f] - nichts gebucht, Antrag bleibt. */
        STEUERSCHULD }

    /**
     * Der Ausgang eines Scheidungsschritts.
     *
     * @param ab    ab wann sie vollzogen werden darf (EINGEREICHT, SCHON_EINGEREICHT, ZU_FRUEH)
     * @param preis die Gebuehr
     */
    public record Scheidung(Scheidungsbescheid bescheid, UUID partner, Instant ab, long preis) {
    }

    public enum Heimbescheid { GESETZT, ERSETZT, NICHT_VERHEIRATET }

    private final Eheablage ablage;
    private final Supplier<Ehewerte> werte;
    private final Kasse kasse;
    private final Zug zug;

    /** Offene Antraege, je GEFRAGTEM. */
    private final Map<UUID, Antrag> antraege = new HashMap<>();
    /** Verlobungen, je Partner (beide Schluessel zeigen auf dieselbe). */
    private final Map<UUID, Verlobung> verlobungen = new HashMap<>();

    /** Eine Zusage zur Trauung: zu DIESER Verlobung, mit DIESEM eigenen Anteil. */
    private record Zusage(Verlobung verlobung, long anteil) {
    }

    /** Die Zusagen, je Zusagendem - nur im Speicher, wie die Verlobung. */
    private final Map<UUID, Zusage> zusagen = new HashMap<>();

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt. */
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    public Ehebuch(Eheablage ablage, Supplier<Ehewerte> werte, Kasse kasse, Zug zug) {
        if (ablage == null || werte == null || kasse == null || zug == null) {
            throw new IllegalArgumentException("Das Ehebuch braucht Ablage, Werte, Kasse und"
                    + " Zug");
        }
        this.ablage = ablage;
        this.werte = werte;
        this.kasse = kasse;
        this.zug = zug;
    }

    /** Die echte Sperre hereingeben - einmal beim Start. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    public Ehewerte werte() {
        return werte.get();
    }

    /** Die Ehe dieses Spielers. Wirft, wenn die Ablage nicht lesbar ist. */
    public Optional<Eheablage.Ehe> ehe(UUID spieler) {
        return ablage.ehe(spieler);
    }

    /** Der offene Antrag AN diesen Spieler, falls einer gilt. */
    public synchronized Optional<Antrag> antragAn(UUID spieler, Instant jetzt) {
        raeume(jetzt);
        return Optional.ofNullable(antraege.get(spieler));
    }

    /** Der offene Antrag VON diesem Spieler, falls einer gilt. */
    public synchronized Optional<Antrag> antragVon(UUID spieler, Instant jetzt) {
        raeume(jetzt);
        return antraege.values().stream().filter(a -> a.von().equals(spieler)).findFirst();
    }

    /** Die Verlobung dieses Spielers, falls eine gilt. */
    public synchronized Optional<Verlobung> verlobung(UUID spieler, Instant jetzt) {
        raeume(jetzt);
        return Optional.ofNullable(verlobungen.get(spieler));
    }

    private void raeume(Instant jetzt) {
        antraege.values().removeIf(a -> !jetzt.isBefore(a.bis()));
        verlobungen.values().removeIf(v -> !jetzt.isBefore(v.bis()));
        zusagen.values().removeIf(z -> !jetzt.isBefore(z.verlobung().bis()));
    }

    /** Ob die Zusage zu dieser Verlobung und genau diesem Anteil steht. */
    private boolean hatZugesagt(UUID wer, Verlobung v, long anteil) {
        Zusage z = zusagen.get(wer);
        return z != null && z.verlobung() == v && z.anteil() == anteil;
    }

    /** {@code /heirat antrag <spieler>} - beide sind online, das fragt der Aufrufer. */
    public synchronized Antwort antrag(UUID von, UUID an, Instant jetzt) {
        Ehewerte w = werte.get();
        if (!w.an()) {
            return new Antwort(Antragbescheid.AUS, Optional.empty());
        }
        if (von.equals(an)) {
            return new Antwort(Antragbescheid.SELBST, Optional.empty());
        }
        raeume(jetzt);
        if (ablage.ehe(von).isPresent()) {
            return new Antwort(Antragbescheid.SCHON_VERHEIRATET, Optional.empty());
        }
        if (ablage.ehe(an).isPresent()) {
            return new Antwort(Antragbescheid.PARTNER_VERHEIRATET, Optional.empty());
        }
        if (verlobungen.containsKey(von)) {
            return new Antwort(Antragbescheid.SCHON_VERLOBT, Optional.empty());
        }
        if (verlobungen.containsKey(an)) {
            return new Antwort(Antragbescheid.PARTNER_VERLOBT, Optional.empty());
        }
        Antrag gegen = antraege.get(von);
        if (gegen != null && gegen.von().equals(an)) {
            return new Antwort(Antragbescheid.GEGENANTRAG, Optional.of(gegen));
        }
        Antrag offen = antraege.get(an);
        if (offen != null && !offen.von().equals(von)) {
            return new Antwort(Antragbescheid.PARTNER_HAT_ANTRAG, Optional.of(offen));
        }
        antraege.values().removeIf(a -> a.von().equals(von));
        Antrag neu = new Antrag(von, an, jetzt.plus(Duration.ofMinutes(w.antragMinuten())));
        antraege.put(an, neu);
        return new Antwort(Antragbescheid.GESTELLT, Optional.of(neu));
    }

    /** {@code /heirat annehmen} - der Antrag an {@code an} wird zur Verlobung. */
    public synchronized Annahme annehmen(UUID an, Instant jetzt) {
        Ehewerte w = werte.get();
        raeume(jetzt);
        Antrag antrag = antraege.get(an);
        if (antrag == null) {
            return new Annahme(Annahmebescheid.KEIN_ANTRAG, Optional.empty());
        }
        if (!w.an()) {
            return new Annahme(Annahmebescheid.AUS, Optional.empty());
        }
        if (ablage.ehe(an).isPresent() || ablage.ehe(antrag.von()).isPresent()) {
            antraege.remove(an);
            return new Annahme(Annahmebescheid.SCHON_VERHEIRATET, Optional.empty());
        }
        vergiss(antrag.von(), an);
        Verlobung v = new Verlobung(antrag.von(), an,
                jetzt.plus(Duration.ofMinutes(w.verlobungMinuten())));
        verlobungen.put(antrag.von(), v);
        verlobungen.put(an, v);
        return new Annahme(Annahmebescheid.VERLOBT, Optional.of(v));
    }

    /** {@code /heirat ablehnen} - der abgelehnte Antrag, falls einer offen war. */
    public synchronized Optional<Antrag> ablehnen(UUID an, Instant jetzt) {
        raeume(jetzt);
        return Optional.ofNullable(antraege.remove(an));
    }

    /** Alle Antraege von und an beide - nach Annahme und Trauung. */
    private void vergiss(UUID a, UUID b) {
        antraege.values().removeIf(x -> x.von().equals(a) || x.von().equals(b)
                || x.an().equals(a) || x.an().equals(b));
    }

    /**
     * Die Trauung beim Pfarrer (oder {@code /heirat trauung}).
     *
     * @param partnerDa ob der andere online ist und nah genug steht - die Naht fragt es
     * @param erwartet  der EIGENE Anteil, den der Spieler gesehen hat; -1 ohne Preispruefung
     *                  (nur Proben - der Befehl nimmt keine negative Zahl)
     */
    public Trauung traue(UUID wer, boolean partnerDa, long erwartet, Instant jetzt) {
        Ehewerte w = werte.get();
        Verlobung v;
        synchronized (this) {
            raeume(jetzt);
            v = verlobungen.get(wer);
        }
        if (v == null) {
            return new Trauung(Trauungsbescheid.NICHT_VERLOBT, null, null, 0L);
        }
        UUID partner = v.anderer(wer);
        // Nach einem UNGEWISS steht die Ehe womoeglich schon - samt Gebuehr, ein Zug. Frisch
        // nachlesen, sonst meldete die Wiederholung SCHON_VERHEIRATET statt GETRAUT.
        if (verheiratet(wer, partner)) {
            raeumeNachTrauung(v, true);
            return new Trauung(Trauungsbescheid.GETRAUT, partner, null, w.trauungGebuehr());
        }
        if (!w.an()) {
            return new Trauung(Trauungsbescheid.AUS, partner, null, 0L);
        }
        long[] anteile = w.anteile();
        UUID[] zahler = {v.antragsteller(), v.annehmender()};
        int ich = zahler[0].equals(wer) ? 0 : 1;
        if (erwartet >= 0L && erwartet != anteile[ich]) {
            return new Trauung(Trauungsbescheid.PREIS_GEAENDERT, partner, wer, anteile[ich]);
        }
        if (!partnerDa) {
            return new Trauung(Trauungsbescheid.PARTNER_FEHLT, partner, partner, 0L);
        }
        for (int i = 0; i < 2; i++) {
            if (anteile[i] > 0L && steuersperre.bundkaufGesperrt(zahler[i])) {
                return new Trauung(Trauungsbescheid.STEUERSCHULD, partner, zahler[i],
                        anteile[i]);
            }
        }
        // Die Vorpruefung ist die tragende Zeile: Speicherzug rollt nichts zurueck.
        for (int i = 0; i < 2; i++) {
            if (kasse.guthaben(zahler[i]) < anteile[i]) {
                return new Trauung(Trauungsbescheid.ZU_WENIG_GELD, partner, zahler[i],
                        anteile[i]);
            }
        }
        synchronized (this) {
            // Die eigene Zusage gilt ab jetzt; gebucht wird erst, wenn auch der Partner
            // seinen HEUTIGEN Anteil zugesagt hat - oder keinen hat.
            zusagen.put(wer, new Zusage(v, anteile[ich]));
            if (anteile[1 - ich] > 0L && !hatZugesagt(partner, v, anteile[1 - ich])) {
                return new Trauung(Trauungsbescheid.WARTET, partner, partner, anteile[1 - ich]);
            }
            zusagen.remove(zahler[0]);
            zusagen.remove(zahler[1]);
        }
        Trauungsbescheid ausgang;
        try {
            ausgang = zug.fuehreAus(() -> {
                if (!ablage.schliesse(zahler[0], zahler[1], jetzt)) {
                    return Trauungsbescheid.SCHON_VERHEIRATET;
                }
                for (int i = 0; i < 2; i++) {
                    if (anteile[i] > 0L && !kasse.abbuchen(zahler[i], anteile[i],
                            Buchungsgrund.TRAUUNG)) {
                        // Wirft, damit der Zug die Ehe zuruecknimmt.
                        throw new IllegalStateException("Trauungsgebuehr nicht gedeckt trotz"
                                + " Pruefung: " + zahler[i]);
                    }
                }
                return Trauungsbescheid.GETRAUT;
            });
        } catch (Zug.Ungewiss ungewiss) {
            // Vielleicht gebucht: frisch nachlesen. Steht die Ehe, ist sie geschlossen und
            // die Gebuehr gebucht (ein Zug) - dann wie GETRAUT ausliefern.
            if (!verheiratet(zahler[0], zahler[1])) {
                return new Trauung(Trauungsbescheid.UNGEWISS, partner, null,
                        w.trauungGebuehr());
            }
            ausgang = Trauungsbescheid.GETRAUT;
        }
        raeumeNachTrauung(v, ausgang == Trauungsbescheid.GETRAUT);
        return new Trauung(ausgang, partner, null, w.trauungGebuehr());
    }

    /** Die Verlobung endet; nach einer Trauung auch alle Antraege und Zusagen beider. */
    private synchronized void raeumeNachTrauung(Verlobung v, boolean getraut) {
        UUID a = v.antragsteller();
        UUID b = v.annehmender();
        if (verlobungen.get(a) == v) {
            verlobungen.remove(a);
        }
        if (verlobungen.get(b) == v) {
            verlobungen.remove(b);
        }
        if (getraut) {
            vergiss(a, b);
            zusagen.remove(a);
            zusagen.remove(b);
        }
    }

    /** Frisch gelesen: sind diese zwei miteinander verheiratet? Eine Stoerung heisst nein. */
    private boolean verheiratet(UUID a, UUID b) {
        try {
            return ablage.ehe(a).map(e -> e.partner().equals(b)).orElse(false);
        } catch (RuntimeException stumm) {
            return false;
        }
    }

    /** {@code /heirat scheidung} - einreichen; die Bedenkzeit beginnt. */
    public Scheidung reicheEin(UUID wer, Instant jetzt) {
        Ehewerte w = werte.get();
        Optional<Eheablage.Ehe> ehe = ablage.ehe(wer);
        if (ehe.isEmpty()) {
            return new Scheidung(Scheidungsbescheid.NICHT_VERHEIRATET, null, null,
                    w.scheidungGebuehr());
        }
        Eheablage.Ehe e = ehe.get();
        if (e.scheidungAb() != null) {
            return new Scheidung(Scheidungsbescheid.SCHON_EINGEREICHT, e.partner(),
                    e.scheidungAb(), w.scheidungGebuehr());
        }
        Instant ab = jetzt.plus(Duration.ofHours(w.bedenkzeitStunden()));
        if (!ablage.setzeScheidung(wer, wer, ab)) {
            return new Scheidung(Scheidungsbescheid.NICHT_VERHEIRATET, null, null,
                    w.scheidungGebuehr());
        }
        return new Scheidung(Scheidungsbescheid.EINGEREICHT, e.partner(), ab,
                w.scheidungGebuehr());
    }

    /** {@code /heirat scheidung zuruecknehmen} - nur, wer eingereicht hat. */
    public Scheidung nimmZurueck(UUID wer) {
        Ehewerte w = werte.get();
        Optional<Eheablage.Ehe> ehe = ablage.ehe(wer);
        if (ehe.isEmpty()) {
            return new Scheidung(Scheidungsbescheid.NICHT_VERHEIRATET, null, null,
                    w.scheidungGebuehr());
        }
        Eheablage.Ehe e = ehe.get();
        if (e.scheidungVon() == null) {
            return new Scheidung(Scheidungsbescheid.KEIN_ANTRAG, e.partner(), null,
                    w.scheidungGebuehr());
        }
        if (!e.scheidungVon().equals(wer)) {
            return new Scheidung(Scheidungsbescheid.NICHT_DEIN_ANTRAG, e.partner(),
                    e.scheidungAb(), w.scheidungGebuehr());
        }
        ablage.setzeScheidung(wer, null, null);
        return new Scheidung(Scheidungsbescheid.ZURUECKGENOMMEN, e.partner(), null,
                w.scheidungGebuehr());
    }

    /**
     * {@code /heirat scheidung bestaetigen} - nach der Bedenkzeit; jeder der beiden darf, wer
     * es tut, zahlt die Gebuehr. Steuerschuld des Vollziehenden sperrt (bei Gebuehr ueber 0).
     *
     * @param erwartet die Gebuehr, die der Spieler gesehen hat; -1 ohne Bestaetigung
     */
    public Scheidung vollziehe(UUID wer, long erwartet, Instant jetzt) {
        Ehewerte w = werte.get();
        long preis = w.scheidungGebuehr();
        Optional<Eheablage.Ehe> ehe = ablage.ehe(wer);
        if (ehe.isEmpty()) {
            return new Scheidung(Scheidungsbescheid.NICHT_VERHEIRATET, null, null, preis);
        }
        Eheablage.Ehe e = ehe.get();
        if (e.scheidungAb() == null) {
            return new Scheidung(Scheidungsbescheid.KEIN_ANTRAG, e.partner(), null, preis);
        }
        if (jetzt.isBefore(e.scheidungAb())) {
            return new Scheidung(Scheidungsbescheid.ZU_FRUEH, e.partner(), e.scheidungAb(),
                    preis);
        }
        if (erwartet >= 0L && erwartet != preis) {
            return new Scheidung(Scheidungsbescheid.PREIS_GEAENDERT, e.partner(),
                    e.scheidungAb(), preis);
        }
        if (preis > 0L && steuersperre.bundkaufGesperrt(wer)) {
            return new Scheidung(Scheidungsbescheid.STEUERSCHULD, e.partner(),
                    e.scheidungAb(), preis);
        }
        if (kasse.guthaben(wer) < preis) {
            return new Scheidung(Scheidungsbescheid.ZU_WENIG_GELD, e.partner(),
                    e.scheidungAb(), preis);
        }
        Scheidungsbescheid ausgang;
        try {
            ausgang = zug.fuehreAus(() -> {
                if (!ablage.loese(wer, jetzt)) {
                    return Scheidungsbescheid.NICHT_VERHEIRATET;
                }
                if (preis > 0L && !kasse.abbuchen(wer, preis, Buchungsgrund.SCHEIDUNG)) {
                    throw new IllegalStateException("Scheidungsgebuehr nicht gedeckt trotz"
                            + " Pruefung: " + wer);
                }
                return Scheidungsbescheid.GESCHIEDEN;
            });
        } catch (Zug.Ungewiss ungewiss) {
            // Vielleicht gebucht: frisch nachlesen. Ist die Ehe weg, ist auch die Gebuehr
            // gebucht und der Vermerk abgelegt (ein Zug) - dann wie GESCHIEDEN ausliefern.
            if (!geloest(wer, e.partner())) {
                return new Scheidung(Scheidungsbescheid.UNGEWISS, e.partner(), null, preis);
            }
            ausgang = Scheidungsbescheid.GESCHIEDEN;
        }
        return new Scheidung(ausgang, e.partner(), null, preis);
    }

    /** Frisch gelesen: ist die Ehe mit diesem Partner weg? Eine Stoerung heisst nein. */
    private boolean geloest(UUID wer, UUID partner) {
        try {
            return ablage.ehe(wer).map(e -> !e.partner().equals(partner)).orElse(true);
        } catch (RuntimeException stumm) {
            return false;
        }
    }

    /** Der wartende Scheidungsvermerk - die Wache beim Beitritt liefert ihn aus. */
    public Optional<Eheablage.Vermerk> vermerk(UUID wer) {
        return ablage.vermerk(wer);
    }

    /** Den Vermerk wegnehmen - erst NACH dem Senden (lesen, senden, vermerken). */
    public boolean quittiere(UUID wer) {
        return ablage.quittiere(wer);
    }

    /** Der gemeinsame Heimatpunkt [Block 2] - leer ohne Ehe oder ohne Punkt. */
    public Optional<Eheablage.Heim> heim(UUID wer) {
        return ablage.heim(wer);
    }

    /** Setzt den gemeinsamen Heimatpunkt [Block 2] - jeder der beiden darf. */
    public Heimbescheid setzeHeim(UUID wer, String welt, double x, double y, double z,
                                  float yaw, float pitch, Instant jetzt) {
        boolean ersetzt = ablage.heim(wer).isPresent();
        if (!ablage.setzeHeim(wer, new Eheablage.Heim(wer, welt, x, y, z, yaw, pitch,
                jetzt))) {
            return Heimbescheid.NICHT_VERHEIRATET;
        }
        return ersetzt ? Heimbescheid.ERSETZT : Heimbescheid.GESETZT;
    }
}
