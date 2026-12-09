package de.freimarken.kern;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Einen Namen gegen Gebuehr setzen oder aendern [08.12.2026, J7 / D4] - fuer Meerinsel,
 * Laden und Freistadt an EINER Stelle.
 *
 * <p>Zwei Schritte wie bei der Werbung: {@link #biete} nennt Name und Preis und merkt das
 * Angebot, {@link #bestaetige} bucht - aber nur, wenn Ziel, alter Name, neuer Name und
 * Preis noch dieselben sind. Sonst gibt es ein NEUES Angebot und kein Geld fliesst.
 *
 * <p><b>Die Reihenfolge im Zug</b>: erst der Name mit Riegel auf den alten (ein
 * vergebener Name faellt hier, ohne Buchung; eine zweite Bestaetigung findet den alten
 * Namen nicht mehr), dann die Abbuchung vom KONTO des Besitzers, und reicht das Geld
 * nicht, wird der Name im selben Zug zurueckgesetzt.
 *
 * <p>Der Aufrufer prueft den BESITZ (er kennt Stelle und Art) und reicht das Ziel samt
 * dem GELESENEN alten Namen herein; die Ablage schreibt ueber den {@link Schreiber}.
 */
public final class Umbenennung {

    /** Was einen Namen bekommt. */
    public enum Was { INSEL, LADEN, FREISTADT }

    /** Was beim Fragen oder Bestaetigen herauskam. */
    public enum Bescheid {
        /** Name und Preis stehen, das Angebot ist gemerkt. */
        ANGEBOT,
        /** Der Name steht neu, der Preis ist gebucht. */
        UMBENANNT,
        /** Zu kurz oder zu lang. */
        NAME_LAENGE,
        /** Andere Zeichen als a-z, 0-9 und Bindestrich, oder vorne kein Buchstabe. */
        NAME_ZEICHEN,
        /** Heisst wie ein Warpziel (nur Freistadt). */
        NAME_RESERVIERT,
        /** In dieser Welt (bzw. unter den Laeden) schon vergeben. */
        NAME_VERGEBEN,
        /** Heisst schon so. */
        SCHON_SO,
        /** Kein offenes Angebot, oder der Name hat sich inzwischen geaendert. */
        KEIN_ANGEBOT,
        /** Name, Ziel oder Preis haben sich seit dem Angebot geaendert - neu gemerkt. */
        NEUES_ANGEBOT,
        /** Der Besitzer hat Grundsteuerschuld - ein bezahltes Umbenennen ist ein Kauf beim Bund. */
        STEUERSCHULD,
        /** Das Konto reicht nicht; der Name ist unveraendert. */
        ZU_WENIG_MARK,
        /** Die Ablage war stumm. */
        GESTOERT,
        /** Ob das Festschreiben ankam, ist ungewiss - nicht nachbuchen. */
        UNGEWISS
    }

    /** Das Ergebnis: Bescheid, genormter Name (falls brauchbar) und Preis. */
    public record Entscheid(Bescheid bescheid, String name, long preis) {
    }

    /**
     * Was umbenannt wird.
     *
     * @param was       die Art
     * @param schluessel Nummer der Parzelle oder Name der Ladeneinheit
     * @param besitzer  wer zahlt - der Besitzer, vom Aufrufer geprueft
     * @param alt       der gelesene Name, {@code null} fuer "noch keiner"
     */
    public record Ziel(Was was, String schluessel, UUID besitzer, String alt) {
    }

    /** Der Schreibweg der Ablage, mit Riegel auf den alten Namen. */
    @FunctionalInterface
    public interface Schreiber {
        /**
         * @return ob geschrieben wurde
         * @throws Namenskonflikt wenn der neue Name schon vergeben ist
         */
        boolean umbenenne(String alt, String neu);
    }

    private record Angebot(Ziel ziel, String neu, long preis) {
    }

    private final Kasse kasse;
    private final Wirtschaftsstand wirtschaft;
    private final Zug zug;
    /** Wer schon einmal benannt hat [J7-Rest] - ueberlebt Kuendigen und Inselverlust. */
    private final Namensmerker merker;
    private final Map<UUID, Angebot> offen = new ConcurrentHashMap<>();

    /** Die Neukaufsperre der Grundsteuer - ab Werk nie gesperrt, siehe {@link Steuersperre}. */
    private volatile Steuersperre steuersperre = Steuersperre.NIE;

    /** Die echte Sperre hereingeben - einmal beim Start [08.12.2026, Gesamtgutachten E3]. */
    public void gibSteuersperre(Steuersperre sperre) {
        this.steuersperre = Steuersperre.pruefe(sperre);
    }

    public Umbenennung(Kasse kasse, Wirtschaftsstand wirtschaft, Zug zug,
                       Namensmerker merker) {
        this.kasse = Objects.requireNonNull(kasse, "kasse");
        this.wirtschaft = Objects.requireNonNull(wirtschaft, "wirtschaft");
        this.zug = Objects.requireNonNull(zug, "zug");
        this.merker = Objects.requireNonNull(merker, "merker");
    }

    /**
     * Was dieser Name JETZT kostet: der ERSTE Name von Insel und Laden ist frei - EINMAL je
     * Spieler und Art (Nutzerentscheidung 08.12.2026), nicht je Vertrag: Wer schon einmal
     * benannt hat, zahlt auch nach Kuendigen und Neumieten. Sonst der Preis aus
     * {@code umbenennen.*}. Eine Freistadt hat immer schon einen Namen. Wirft, wenn der
     * Merker nicht antwortet - nie "frei" aus einem Fehler.
     */
    public long preis(Ziel ziel) {
        Umbenennwerte w = wirtschaft.werte().umbenennen();
        return switch (ziel.was()) {
            case INSEL -> frei(ziel) ? 0L : w.insel();
            case LADEN -> frei(ziel) ? 0L : w.laden();
            case FREISTADT -> w.freistadt();
        };
    }

    private boolean frei(Ziel ziel) {
        return ziel.alt() == null && !merker.hatSchon(ziel.besitzer(), ziel.was());
    }

    /** Die eingestellte Hoechstlaenge - fuer die Absage. */
    public int namensregelHoechstens() {
        return wirtschaft.werte().umbenennen().hoechstensZeichen();
    }

    /**
     * Die Namensregel - Laenge und Zeichen aus {@link Stadtname}, die Obergrenze aus
     * {@code umbenennen.hoechstens-zeichen}. {@code null} heisst: brauchbar.
     */
    public Bescheid namensregel(String roh) {
        if (!Stadtname.brauchbareLaenge(roh, wirtschaft.werte().umbenennen()
                .hoechstensZeichen())) {
            return Bescheid.NAME_LAENGE;
        }
        if (!Stadtname.brauchbareZeichen(roh)) {
            return Bescheid.NAME_ZEICHEN;
        }
        return null;
    }

    /**
     * Name pruefen, Preis nennen, Angebot merken. Bucht nichts.
     *
     * @param reserviert welche Namen nicht gehen (Warpziele bei der Freistadt), sonst
     *                   {@code n -> false}
     */
    public Entscheid biete(UUID spieler, Ziel ziel, String roh, Predicate<String> reserviert) {
        Entscheid vorab = vorpruefe(ziel, roh, reserviert);
        if (vorab != null) {
            return vorab;
        }
        String neu = Stadtname.genormt(roh);
        long preis;
        try {
            preis = preis(ziel);
        } catch (RuntimeException stumm) {
            return new Entscheid(Bescheid.GESTOERT, neu, 0L);
        }
        Bescheid sperre = sperre(ziel, preis);
        if (sperre != null) {
            return new Entscheid(sperre, neu, preis);
        }
        offen.put(spieler, new Angebot(ziel, neu, preis));
        return new Entscheid(Bescheid.ANGEBOT, neu, preis);
    }

    /**
     * Nur ein BEZAHLTES Umbenennen sperrt; der zahlende Besitzer zaehlt. {@code null} heisst
     * frei; eine Stoerung beim Lesen ist GESTOERT und nie "Steuerschuld". Wirft nie.
     */
    private Bescheid sperre(Ziel ziel, long preis) {
        try {
            return preis > 0L && steuersperre.bundkaufGesperrt(ziel.besitzer())
                    ? Bescheid.STEUERSCHULD : null;
        } catch (RuntimeException stoerung) {
            return Bescheid.GESTOERT;
        }
    }

    /**
     * Das gemerkte Angebot einloesen - genau einmal ({@code remove}).
     *
     * <p>Weicht etwas ab (anderer Name getippt, Preis neu geladen, Ziel anders benannt),
     * gibt es ein NEUES Angebot und keine Buchung.
     */
    public Entscheid bestaetige(UUID spieler, Ziel ziel, String roh,
                                Predicate<String> reserviert, Schreiber schreiber) {
        Entscheid vorab = vorpruefe(ziel, roh, reserviert);
        if (vorab != null) {
            return vorab;
        }
        String neu = Stadtname.genormt(roh);
        long preis;
        try {
            preis = preis(ziel);
        } catch (RuntimeException stumm) {
            return new Entscheid(Bescheid.GESTOERT, neu, 0L);
        }
        Bescheid sperre = sperre(ziel, preis);
        if (sperre != null) {
            return new Entscheid(sperre, neu, preis);
        }
        Angebot gemerkt = offen.remove(spieler);
        if (gemerkt == null) {
            return new Entscheid(Bescheid.KEIN_ANGEBOT, neu, preis);
        }
        Angebot jetzt = new Angebot(ziel, neu, preis);
        if (!gemerkt.equals(jetzt)) {
            offen.put(spieler, jetzt);
            return new Entscheid(Bescheid.NEUES_ANGEBOT, neu, preis);
        }
        Bescheid ergebnis;
        try {
            ergebnis = zug.fuehreAus(() -> {
                if (!schreiber.umbenenne(ziel.alt(), neu)) {
                    return Bescheid.KEIN_ANGEBOT;
                }
                // Der Merker im SELBEN Zug [J7-Rest]: Rollt der Zug zurueck, ist auch er weg.
                if (ziel.was() != Was.FREISTADT) {
                    merker.merke(ziel.besitzer(), ziel.was());
                }
                if (preis > 0L && !kasse.abbuchen(ziel.besitzer(), preis,
                        Buchungsgrund.UMBENENNUNG)) {
                    // Im selben Zug zurueck - der Riegel steht jetzt auf dem NEUEN Namen.
                    schreiber.umbenenne(neu, ziel.alt());
                    return Bescheid.ZU_WENIG_MARK;
                }
                return Bescheid.UMBENANNT;
            });
        } catch (Zug.Ungewiss fehler) {
            return new Entscheid(Bescheid.UNGEWISS, neu, preis);
        } catch (Namenskonflikt vergeben) {
            return new Entscheid(Bescheid.NAME_VERGEBEN, neu, preis);
        } catch (RuntimeException fehler) {
            return new Entscheid(Bescheid.GESTOERT, neu, preis);
        }
        return new Entscheid(ergebnis, neu, preis);
    }

    private Entscheid vorpruefe(Ziel ziel, String roh, Predicate<String> reserviert) {
        Bescheid regel = namensregel(roh);
        if (regel != null) {
            return new Entscheid(regel, null, 0L);
        }
        String neu = Stadtname.genormt(roh);
        if (neu.equals(ziel.alt())) {
            return new Entscheid(Bescheid.SCHON_SO, neu, 0L);
        }
        if (reserviert.test(neu)) {
            return new Entscheid(Bescheid.NAME_RESERVIERT, neu, 0L);
        }
        return null;
    }
}
