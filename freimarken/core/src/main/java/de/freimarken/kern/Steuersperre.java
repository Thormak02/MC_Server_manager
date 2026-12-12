package de.freimarken.kern;

import java.util.UUID;

/**
 * Die Neukaufsperre der Grundsteuer, wie die Buecher sie sehen [06.12.2026, Nutzer B1].
 *
 * <p>Jedes Buch mit einem Kaufweg haelt eine Sperre, ab Werk {@link #NIE}. Das Plugin gibt
 * ihm beim Start die echte ({@link Steuerbuch}) ueber {@code gibSteuersperre} - nach dem
 * Muster von {@code Freistadtbuch.gibGrundstuecke}. Dass es das fuer JEDES Buch tut, haelt
 * eine Quelltext-Tafel.
 */
public interface Steuersperre {

    /** Ob dieser Spieler wegen Steuerschuld nichts Neues kaufen darf. */
    boolean gesperrt(UUID spieler);

    /**
     * DIE Regel fuer Kaeufe beim Bund [08.12.2026, Gesamtgutachten E3]: Steuerschuld sperrt
     * jeden Kauf beim Bund - Bankfach mieten, Berufsstufe, Heimat- und Warpplatz,
     * Spezialwerkzeug, Werbung, Umbenennen, Ausbau, Schmied, Kosmetik, und seit dem
     * 08.12.2026 (F3, Nutzer) auch Bundshop-Schilder (nur der Kauf, nicht der Verkauf an den
     * Bund), Lose, Muenzhaus-Posten, Wolken-Biom, Ladenmiete und Lizenz beim Mieten. Die
     * Heirat fragt hier je Zahler der Trauung und seit dem 12.12.2026 (41f, Nutzer) auch beim
     * Vollzug der Scheidung.
     * Seit dem 08.12.2026 (F4, Nutzer) sperrt sie auch das WEITERZAHLEN laufender Mieten:
     * Bankfach-Wochenlauf, Ladenmiete im taeglichen Lauf und Laden verlaengern, seit Merge 3 auch
     * der Hausmiete-Wochenlauf. Der Lauf zaehlt die faellige Miete dann wie einen
     * Zahlungsausfall - Sperre bzw. Ausfall, Raeumung nach der Frist - und sagt es dem
     * Spieler. Spenden, Reisen, Renn- und Wettbewerbs-Startgeld fragen hier NICHT, ebenso
     * wenig das Tilgen einer Schuld (aufgelaufene Bankfachmiete und Restschuld nachzahlen).
     * Wirft wie {@link #gesperrt}.
     */
    default boolean bundkaufGesperrt(UUID spieler) {
        return gesperrt(spieler);
    }

    /**
     * Die Sperre, die erst spaeter steht [08.12.2026]: fragt bei jedem Aufruf die Quelle.
     * Fuer Buecher, die vor dem Steuerbuch entstehen; liefert die Quelle {@code null},
     * ist nie gesperrt (dasselbe wie {@link #NIE} bis zum Start der Steuer).
     */
    static Steuersperre ueber(java.util.function.Supplier<? extends Steuersperre> quelle) {
        if (quelle == null) {
            throw new IllegalArgumentException("Ohne Quelle geht es nicht");
        }
        return new Steuersperre() {
            @Override
            public boolean gesperrt(UUID spieler) {
                Steuersperre s = quelle.get();
                return s != null && s.gesperrt(spieler);
            }

            @Override
            public boolean stadtGesperrt(Parzelle stadt) {
                Steuersperre s = quelle.get();
                return s != null && s.stadtGesperrt(stadt);
            }

            @Override
            public boolean bundkaufGesperrt(UUID spieler) {
                Steuersperre s = quelle.get();
                return s != null && s.bundkaufGesperrt(spieler);
            }

            @Override
            public Uebertrag uebertrageStadtschuld(Parzelle stadt) {
                Steuersperre s = quelle.get();
                return s == null ? Uebertrag.NICHTS : s.uebertrageStadtschuld(stadt);
            }
        };
    }

    /** Ob diese Stadt wegen Steuerschuld gesperrt ist (Stadtrecht, Verkauf, Abheben). */
    boolean stadtGesperrt(Parzelle stadt);

    /**
     * Was mit der Schuld einer Stadt geschah, die geraeumt wird oder verfaellt.
     *
     * @param getilgt     aus der Stadtkasse bezahlt (STADTKASSE_GRUNDSTEUER)
     * @param uebertragen der Rest, jetzt Schuld des Besitzers
     */
    record Uebertrag(long getilgt, long uebertragen) {
        public static final Uebertrag NICHTS = new Uebertrag(0L, 0L);
    }

    /**
     * Die Stadtschuld beim Raeumen (Team) oder Verfall [07.12.2026, Nutzer]: ZUERST aus der
     * Stadtkasse tilgen, den Rest auf das Steuerkonto des BESITZERS. Laeuft IM Zug des
     * Aufrufers - selbst kein {@link Zug}, ein Zug im Zug wirft.
     */
    default Uebertrag uebertrageStadtschuld(Parzelle stadt) {
        return Uebertrag.NICHTS;
    }

    /** Die Vorgabe: nie gesperrt. */
    Steuersperre NIE = new Steuersperre() {
        @Override
        public boolean gesperrt(UUID spieler) {
            return false;
        }

        @Override
        public boolean stadtGesperrt(Parzelle stadt) {
            return false;
        }
    };

    /** Prueft, dass keine {@code null} hereinkommt. */
    static Steuersperre pruefe(Steuersperre sperre) {
        if (sperre == null) {
            throw new IllegalArgumentException("Ohne Sperre geht es nicht - Steuersperre.NIE"
                    + " heisst nie gesperrt");
        }
        return sperre;
    }
}
