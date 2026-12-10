package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Wo die Gedenk-Antraege liegen [09.12.2026, D11] - Tabelle {@code gedenken}. Jede
 * Aenderung nennt id UND den erwarteten Zustand in der Bedingung; ein Platz wird nur
 * gesetzt, solange er leer ist ({@code AND platz IS NULL}), und ist je Art eindeutig.
 */
public interface Gedenkablage {

    String BEANTRAGT = "beantragt";
    String STEHT = "steht";
    String ABGELEHNT = "abgelehnt";
    String ENTFERNT = "entfernt";

    /**
     * Eine Zeile der Tabelle. {@code grund} [D16]: der Grund des Teams beim Ablehnen oder
     * Entfernen, hoechstens {@link #GRUND_ZEICHEN} Zeichen; {@code null} ohne Grund.
     */
    record Eintrag(long id, String art, UUID stifter, String vorlage, String text, long preis,
                   String platz, String zustand, boolean stifterUngelesen, Instant beantragt,
                   Instant entschieden, UUID entschiedenVon, String grund) {

        /** Ohne Grund (vor D16 und fuer Zeilen ohne Entscheidung). */
        public Eintrag(long id, String art, UUID stifter, String vorlage, String text,
                       long preis, String platz, String zustand, boolean stifterUngelesen,
                       Instant beantragt, Instant entschieden, UUID entschiedenVon) {
            this(id, art, stifter, vorlage, text, preis, platz, zustand, stifterUngelesen,
                    beantragt, entschieden, entschiedenVon, null);
        }
    }

    /** Die Laenge des gespeicherten Grundes [D16] - die Spalte {@code grund VARCHAR(256)}. */
    int GRUND_ZEICHEN = 256;

    /**
     * Der Grund, wie er gespeichert wird [D16]: hoechstens {@link #GRUND_ZEICHEN} Zeichen
     * (Codepunkte wie {@code LEFT} in utf8mb4); {@code null} bleibt {@code null}.
     */
    static String gedeckelt(String grund) {
        if (grund == null || grund.codePointCount(0, grund.length()) <= GRUND_ZEICHEN) {
            return grund;
        }
        return grund.substring(0, grund.offsetByCodePoints(0, GRUND_ZEICHEN));
    }

    /** Legt einen Antrag im Zustand beantragt an und gibt seine Nummer zurueck. */
    default long beantrage(String art, UUID stifter, String text, long preis, Instant am) {
        return beantrage(art, stifter, null, text, preis, am);
    }

    /** Wie oben, mit der Vorlage einer Statue ({@code null} fuer eine Tafel) [D13]. */
    long beantrage(String art, UUID stifter, String vorlage, String text, long preis,
                   Instant am);

    Optional<Eintrag> lies(long id);

    /** Die offenen Antraege einer Art, aelteste zuerst. */
    List<Eintrag> beantragte(String art);

    /** Die Antraege eines Stifters, neueste zuerst. */
    List<Eintrag> vonStifter(UUID stifter);

    /** Die Plaetze, auf denen eine Tafel dieser Art steht. */
    Set<String> belegtePlaetze(String art);

    /** Die stehenden Eintraege einer Art (Zustand steht) - fuer Tafel und Team [D12]. */
    List<Eintrag> stehende(String art);

    /**
     * Setzt den Platz: beantragt -> steht, nur solange {@code platz} leer ist. {@code false},
     * wenn der Antrag nicht mehr beantragt ist oder der Platz schon vergeben. [D27] Bei einer
     * STATUE setzt DASSELBE Schreiben den Merker {@link #nieGebaut} - bis {@link #gebaut}.
     */
    boolean setzePlatz(long id, String platz, UUID team, Instant am);

    /**
     * Wechselt den Zustand {@code von} -> {@code nach} (abgelehnt oder entfernt; der Platz
     * wird dabei frei). {@code false}, wenn der Antrag nicht mehr im Zustand {@code von} ist.
     */
    default boolean entscheide(long id, String von, String nach, UUID team, Instant am) {
        return entscheide(id, von, nach, team, am, null);
    }

    /**
     * Wie oben, mit dem Grund des Teams [D16] - im SELBEN bedingten Schreiben wie Zustand und
     * Zeit, gedeckelt auf {@link #GRUND_ZEICHEN}; {@code null} heisst: kein Grund.
     */
    boolean entscheide(long id, String von, String nach, UUID team, Instant am, String grund);

    /** Die Antraege eines Stifters mit ungelesener Entscheidung, aelteste zuerst [D13]. */
    List<Eintrag> ungeleseneVon(UUID stifter);

    /**
     * Vermerkt die Entscheidung als gelesen - nur, solange der Antrag im Zustand
     * {@code zustand} ist (eine neuere Entscheidung bleibt ungelesen). {@code false}, wenn
     * nichts vermerkt wurde.
     */
    boolean vermerkeGelesen(long id, String zustand);

    /**
     * Vermerkt die Entscheidung STILL als gelesen [D22]: wie {@link #vermerkeGelesen}, merkt
     * aber, dass der Stifter "steht" nie gehoert hat (Freigabe gegeben, Statue nicht gesetzt)
     * - im selben bedingten Schreiben. Nur dann merkt {@link #merkeNeu} spaeter neu.
     * {@code false}, wenn nichts vermerkt wurde.
     */
    boolean vermerkeStill(long id, String zustand);

    /**
     * Merkt eine STEHENDE Statue wieder als ungelesen [D20]: nach einem gelungenen [neu
     * setzen] erfaehrt der Stifter, dass sie jetzt steht. Nur im Zustand {@link #STEHT} und
     * [D22] nur, wenn er es nie gehoert hat ({@link #vermerkeStill}); eine laengst gemeldete
     * Statue bleibt still. {@code false}, wenn nichts gemerkt wurde (unbekannt, nicht
     * stehend, schon ungelesen, schon gemeldet).
     */
    boolean merkeNeu(long id);

    /**
     * Die Statue ist gesetzt [D27, Pruefer 25]: loescht den Merker {@link #nieGebaut} - nur im
     * Zustand {@link #STEHT}. {@code false}, wenn nichts geloescht wurde (unbekannt, nicht
     * stehend, schon geloescht).
     */
    boolean gebaut(long id);

    /**
     * Ist die Statue seit ihrer Freigabe nie gesetzt worden [D27]? Gesetzt von {@link
     * #setzePlatz}, geloescht von {@link #gebaut}; {@code false} fuer unbekannte Nummern, Tafeln
     * und den Altbestand.
     */
    boolean nieGebaut(long id);
}
