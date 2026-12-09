package de.freimarken.kern;

import java.util.UUID;
import java.util.function.Supplier;

/**
 * Die Regel des Schmieds [07.12.2026, C2]: was er annimmt, was es kostet und das Bezahlen
 * zum GENANNTEN Preis - wie {@code /warp kaufen}.
 *
 * <p>Ein Angebot merkt sich den Gegenstand, wie er beim Angebot war ({@link Stueck}, mit dem
 * Platz in der Schnellleiste). Beim Bestaetigen wird er neu gelesen: Ist es nicht mehr
 * derselbe, oder kostet er jetzt etwas anderes, wird NICHT gebucht - es braucht ein neues
 * Angebot. So bezahlt niemand die Reparatur eines Stuecks, das er nicht mehr haelt.
 *
 * <p>Abgewiesen wird ohne Buchung: Leihgaben, markierte Spezialwerkzeuge, Gegenstaende ohne
 * Haltbarkeit, unzerbrechliche und unbeschaedigte; beim Zaehler einer, der keinen hat.
 *
 * <p><b>Spezialwerkzeuge</b> (Teil 4): Ihre Abnutzung steht spaeter in der Datenbank, ein
 * Nullsetzen des Balkens aenderte daran nichts. Bis ihr eigener Reparaturweg steht, weist der
 * normale Weg sie ab ({@link Bescheid#SPEZIALWERKZEUG}); dann fragt die Theke zuerst die
 * Werkzeugmarke und reicht weiter.
 */
public final class Schmiedebuch {

    /** Was der Schmied tut. */
    public enum Tat {
        REPARATUR, ZAEHLER
    }

    /** Was dabei herauskam. */
    public enum Bescheid {
        /** Angebot steht bzw. ist bezahlt. */
        GUT,
        /** Grundsteuerschuld - auch eine Dienstleistung ist ein Kauf beim Bund [08.12.2026]. */
        STEUERSCHULD,
        AUS,
        KEIN_GEGENSTAND,
        LEIHGABE,
        /** Ein markiertes Spezialwerkzeug - der Haken fuer Teil 4. */
        SPEZIALWERKZEUG,
        OHNE_HALTBARKEIT,
        UNZERBRECHLICH,
        UNBESCHAEDIGT,
        OHNE_ZAEHLER,
        /** Hand oder Preis haben sich seit dem Angebot geaendert - nichts gebucht. */
        NEUES_ANGEBOT,
        ZU_WENIG_GELD
    }

    /**
     * Der Gegenstand in der Haupthand, wie ihn der Schmied sieht.
     *
     * @param art            der Gegenstandsname ohne Namensraum; {@code null} = leere Hand
     * @param hoechst        die volle Haltbarkeit; 0 = keine
     * @param schaden        fehlende Haltbarkeitspunkte
     * @param unzerbrechlich ob er nie Schaden nimmt
     * @param leihgabe       eine Leihgabe des Plugins
     * @param werkzeug       ein markiertes Spezialwerkzeug
     * @param zaehler        der "Zu teuer"-Zaehler des Ambosses
     * @param platz          der Platz in der Schnellleiste
     */
    public record Stueck(String art, int hoechst, int schaden, boolean unzerbrechlich,
                         boolean leihgabe, boolean werkzeug, int zaehler, int platz) {

        /** Die leere Hand. */
        public static Stueck leer(int platz) {
            return new Stueck(null, 0, 0, false, false, false, 0, platz);
        }
    }

    /** Ein genanntes Angebot - erst es macht "bestaetigen" gueltig. */
    public record Angebot(Tat tat, Stueck stueck, long preis) {
    }

    /** Ein Bescheid mit dem Preis, der galt. */
    public record Ergebnis(Bescheid bescheid, long preis) {
    }

    private final Kasse kasse;
    private final Supplier<Schmiedewerte> werte;

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt, siehe {@link Steuersperre}. */
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    /** Die echte Sperre hereingeben - einmal beim Start [08.12.2026, Gesamtgutachten E3]. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    public Schmiedebuch(Kasse kasse, Supplier<Schmiedewerte> werte) {
        if (kasse == null || werte == null) {
            throw new IllegalArgumentException("Der Schmied braucht Kasse und Werte");
        }
        this.kasse = kasse;
        this.werte = werte;
    }

    public Schmiedewerte werte() {
        return werte.get();
    }

    /** Nennt den Preis - ohne zu buchen. */
    public Ergebnis biete(Tat tat, Stueck stueck) {
        Schmiedewerte w = werte.get();
        Bescheid absage = pruefe(w, tat, stueck);
        if (absage != Bescheid.GUT) {
            return new Ergebnis(absage, 0L);
        }
        return new Ergebnis(Bescheid.GUT, preis(w, tat, stueck));
    }

    /**
     * Bezahlt zum GENANNTEN Preis. Der Aufrufer setzt den Gegenstand erst bei {@link
     * Bescheid#GUT} - im selben Tick, darum braucht es keinen Erstattungsgrund.
     *
     * @param jetzt der Gegenstand, wie er JETZT in der Hand liegt
     */
    public Ergebnis bezahle(UUID spieler, Angebot angebot, Stueck jetzt) {
        Ergebnis neu = biete(angebot.tat(), jetzt);
        if (neu.bescheid() != Bescheid.GUT) {
            return neu;
        }
        if (!angebot.stueck().equals(jetzt) || neu.preis() != angebot.preis()) {
            return new Ergebnis(Bescheid.NEUES_ANGEBOT, neu.preis());
        }
        Buchungsgrund grund = angebot.tat() == Tat.REPARATUR ? Buchungsgrund.SCHMIED_REPARATUR
                : Buchungsgrund.SCHMIED_ZAEHLER;
        if (angebot.preis() > 0L && steuersperre.bundkaufGesperrt(spieler)) {
            return new Ergebnis(Bescheid.STEUERSCHULD, angebot.preis());
        }
        if (!kasse.abbuchen(spieler, angebot.preis(), grund)) {
            return new Ergebnis(Bescheid.ZU_WENIG_GELD, angebot.preis());
        }
        return new Ergebnis(Bescheid.GUT, angebot.preis());
    }

    private static Bescheid pruefe(Schmiedewerte w, Tat tat, Stueck s) {
        if (!w.an()) {
            return Bescheid.AUS;
        }
        if (s == null || s.art() == null) {
            return Bescheid.KEIN_GEGENSTAND;
        }
        if (s.leihgabe()) {
            return Bescheid.LEIHGABE;
        }
        if (s.werkzeug()) {
            return Bescheid.SPEZIALWERKZEUG;
        }
        if (tat == Tat.ZAEHLER) {
            return s.zaehler() > 0 ? Bescheid.GUT : Bescheid.OHNE_ZAEHLER;
        }
        if (s.hoechst() <= 0) {
            return Bescheid.OHNE_HALTBARKEIT;
        }
        if (s.unzerbrechlich()) {
            return Bescheid.UNZERBRECHLICH;
        }
        return s.schaden() > 0 ? Bescheid.GUT : Bescheid.UNBESCHAEDIGT;
    }

    private static long preis(Schmiedewerte w, Tat tat, Stueck s) {
        return tat == Tat.ZAEHLER ? w.zaehlerPreis() : w.reparaturpreis(s.art(), s.schaden());
    }
}
