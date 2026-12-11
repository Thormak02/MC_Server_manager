package de.freimarken.kern;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Die Einstellungen der Stadtfeste [09.12.2026, E17, J3] - gelesen aus {@code stadtfest:}.
 * Preise in Mark, aus der STADTKASSE.
 *
 * @param an                ob gebucht werden darf (Absage und Lauf gehen immer)
 * @param abstandMinuten    serverweit so viele Minuten zwischen zwei Festen (Spamschutz)
 * @param erstattungProzent so viel vom Preis kommt bei einer Absage zurueck
 * @param absageBisMinuten  bis so viele Minuten vor Beginn ist eine Absage moeglich
 * @param pakete            Paketname -> Preis und Dauer, in der Reihenfolge der Datei
 * @param vorlaufStunden    so viele Stunden darf der Beginn hoechstens in der Zukunft liegen
 *                          [E18, Pruefer 17]; 0 = keine Grenze. Ab Werk 48 [E23].
 * @param ansageAbstandStunden je Stadt hoechstens eine Fest-Ansage in so vielen Stunden
 *                          [E25, Pruefer 23]; 0 = keine Drossel. Ab Werk 6.
 * @param beginnStunden     die Beginn-Knoepfe im Stadtmenue in Stunden ab jetzt, aufsteigend
 *                          (0 = sofort) [E27]; Mindestvorlauf und Vorlauf filtern sie
 * @param nachholVersuche   so oft holt der Takt eine Ansage nach, deren Senden warf [E32];
 *                          danach ist sie aufgegeben (eine Zeile). 0 = kein Deckel. Ab Werk 12.
 * @param besitzerHinweis   ob der Stadtbesitzer einen Hinweis bekommt, wenn die Drossel die
 *                          Erinnerung an sein Fest anhielt [Abschluss 34]. Ab Werk an.
 */
public record Festwerte(boolean an, int abstandMinuten, int erstattungProzent,
                        int absageBisMinuten, Map<String, Paket> pakete, int vorlaufStunden,
                        int ansageAbstandStunden, List<Integer> beginnStunden,
                        int nachholVersuche, boolean besitzerHinweis) {

    /** Der Abstand der Fest-Ansagen je Stadt ab Werk, in Stunden [E25]. */
    public static final int ANSAGE_ABSTAND_VORGABE = 6;

    /** Der Deckel der Nachholversuche ab Werk [E32] - bei 5 s Takt eine Minute. */
    public static final int NACHHOL_VERSUCHE_VORGABE = 12;

    /** Die Beginn-Knoepfe ab Werk, in Stunden [E27; bis dahin fest im Stadtmenue, E23]. */
    public static final List<Integer> BEGINN_STUNDEN_VORGABE =
            List.of(0, 1, 2, 3, 6, 12, 24, 36, 48);

    /**
     * Ein Paket: Preis in Mark, Dauer in Minuten und der Mindestvorlauf in Stunden [E23] - so
     * weit muss der Beginn mindestens voraus liegen (0 = auch sofort); dann hoeren alle die
     * Buchung. Dazu [E25] die Erinnerung an alle so viele Stunden vor Beginn (0 = keine).
     */
    public record Paket(long preis, int minuten, int mindestVorlaufStunden,
                        int erinnerungStunden) {
        public Paket {
            if (preis < 0L || minuten < 1 || mindestVorlaufStunden < 0
                    || erinnerungStunden < 0) {
                throw new IllegalArgumentException("Paket: Preis >= 0, Dauer >= 1 Minute,"
                        + " Mindestvorlauf >= 0, Erinnerung >= 0: " + preis + " / " + minuten
                        + " / " + mindestVorlaufStunden + " / " + erinnerungStunden);
            }
        }

        /** Ein Paket ohne Erinnerung [E25]. */
        public Paket(long preis, int minuten, int mindestVorlaufStunden) {
            this(preis, minuten, mindestVorlaufStunden, 0);
        }

        /** Ein Paket ohne Mindestvorlauf - auch sofort buchbar, keine Ansage. */
        public Paket(long preis, int minuten) {
            this(preis, minuten, 0, 0);
        }
    }

    /**
     * Die ausgelieferten Werte (teil56 3: klein 25.000 / 5 Min, gross 100.000 / 15 Min); gross
     * mindestens 24 Std. voraus, Vorlauf hoechstens 48 Std. [E23]; gross erinnert 24 Std. vor
     * Beginn [E25].
     */
    public static final Festwerte VORGABE = new Festwerte(true, 30, 90, 60,
            geordnet(Map.entry("klein", new Paket(25_000L, 5, 0)),
                    Map.entry("gross", new Paket(100_000L, 15, 24, 24))), 48,
            ANSAGE_ABSTAND_VORGABE);

    public Festwerte {
        if (abstandMinuten < 0 || erstattungProzent < 0 || erstattungProzent > 100
                || absageBisMinuten < 0 || vorlaufStunden < 0 || ansageAbstandStunden < 0
                || nachholVersuche < 0) {
            throw new IllegalArgumentException("Festwerte ausserhalb der Grenzen: abstand "
                    + abstandMinuten + ", erstattung " + erstattungProzent + ", absage-bis "
                    + absageBisMinuten + ", vorlauf " + vorlaufStunden + ", ansage-abstand "
                    + ansageAbstandStunden + ", nachhol-versuche " + nachholVersuche);
        }
        // Geordnet kopiert: Map.copyOf verliert die Reihenfolge der Datei.
        pakete = pakete == null ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(pakete));
        beginnStunden = beginnStunden == null || beginnStunden.isEmpty()
                ? BEGINN_STUNDEN_VORGABE : List.copyOf(beginnStunden);
        if (beginnStunden.stream().anyMatch(h -> h < 0)) {
            throw new IllegalArgumentException("Beginn-Knoepfe unter 0: " + beginnStunden);
        }
    }

    /** Ohne eigenen Schalter fuer den Besitzerhinweis: an [Abschluss 34]. */
    public Festwerte(boolean an, int abstandMinuten, int erstattungProzent,
                     int absageBisMinuten, Map<String, Paket> pakete, int vorlaufStunden,
                     int ansageAbstandStunden, List<Integer> beginnStunden,
                     int nachholVersuche) {
        this(an, abstandMinuten, erstattungProzent, absageBisMinuten, pakete, vorlaufStunden,
                ansageAbstandStunden, beginnStunden, nachholVersuche, true);
    }

    /** Ohne eigenen Nachhol-Deckel: es gilt die Vorgabe (12) [E32]. */
    public Festwerte(boolean an, int abstandMinuten, int erstattungProzent,
                     int absageBisMinuten, Map<String, Paket> pakete, int vorlaufStunden,
                     int ansageAbstandStunden, List<Integer> beginnStunden) {
        this(an, abstandMinuten, erstattungProzent, absageBisMinuten, pakete, vorlaufStunden,
                ansageAbstandStunden, beginnStunden, NACHHOL_VERSUCHE_VORGABE);
    }

    /** Ohne eigene Beginn-Knoepfe: es gilt die Vorgabe [E27]. */
    public Festwerte(boolean an, int abstandMinuten, int erstattungProzent,
                     int absageBisMinuten, Map<String, Paket> pakete, int vorlaufStunden,
                     int ansageAbstandStunden) {
        this(an, abstandMinuten, erstattungProzent, absageBisMinuten, pakete, vorlaufStunden,
                ansageAbstandStunden, BEGINN_STUNDEN_VORGABE);
    }

    /** Ohne eigenen Ansage-Abstand: es gilt die Vorgabe (6 Std.) [E25]. */
    public Festwerte(boolean an, int abstandMinuten, int erstattungProzent,
                     int absageBisMinuten, Map<String, Paket> pakete, int vorlaufStunden) {
        this(an, abstandMinuten, erstattungProzent, absageBisMinuten, pakete, vorlaufStunden,
                ANSAGE_ABSTAND_VORGABE);
    }

    @SafeVarargs
    private static Map<String, Paket> geordnet(Map.Entry<String, Paket>... eintraege) {
        Map<String, Paket> karte = new LinkedHashMap<>();
        for (Map.Entry<String, Paket> e : eintraege) {
            karte.put(e.getKey(), e.getValue());
        }
        return karte;
    }

    /** Was bei einer rechtzeitigen Absage zurueckkommt - abgerundet. */
    public long erstattung(long preis) {
        return preis * erstattungProzent / 100L;
    }
}
