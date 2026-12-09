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

    /** Eine Zeile der Tabelle. */
    record Eintrag(long id, String art, UUID stifter, String vorlage, String text, long preis,
                   String platz, String zustand, boolean stifterUngelesen, Instant beantragt,
                   Instant entschieden, UUID entschiedenVon) {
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
     * wenn der Antrag nicht mehr beantragt ist oder der Platz schon vergeben.
     */
    boolean setzePlatz(long id, String platz, UUID team, Instant am);

    /**
     * Wechselt den Zustand {@code von} -> {@code nach} (abgelehnt oder entfernt; der Platz
     * wird dabei frei). {@code false}, wenn der Antrag nicht mehr im Zustand {@code von} ist.
     */
    boolean entscheide(long id, String von, String nach, UUID team, Instant am);

    /** Die Antraege eines Stifters mit ungelesener Entscheidung, aelteste zuerst [D13]. */
    List<Eintrag> ungeleseneVon(UUID stifter);

    /**
     * Vermerkt die Entscheidung als gelesen - nur, solange der Antrag im Zustand
     * {@code zustand} ist (eine neuere Entscheidung bleibt ungelesen). {@code false}, wenn
     * nichts vermerkt wurde.
     */
    boolean vermerkeGelesen(long id, String zustand);
}
