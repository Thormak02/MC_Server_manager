package de.freimarken.kern;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Wo die Hausvertraege liegen [08.12.2026, D1] - Tabellen {@code hausmiete} und
 * {@code haus_schuld}.
 *
 * <p><b>Jede Aenderung ist bedingt</b> auf die Version, die der Aufrufer gelesen hat, und
 * sagt mit {@code false}, dass sich die Zeile inzwischen geaendert hat (Muster
 * {@link Bankfachablage}). Die Buchung steht im selben Zug DAHINTER.
 */
public interface Hausablage {

    /** Alle laufenden Vertraege, nach Haus. */
    List<Hausvertrag> alle();

    /** Der Vertrag eines Hauses - leer, wenn es frei ist. */
    Optional<Hausvertrag> vonHaus(String haus);

    /** Die Vertraege eines Mieters, nach Haus. */
    List<Hausvertrag> vonMieter(UUID mieter);

    /** Legt einen Vertrag an - {@code false}, wenn das Haus schon vermietet ist. */
    boolean lege(Hausvertrag neu);

    /** Setzt bezahlt-bis und Ausfaelle - nur bei unveraenderter Version. */
    boolean setzeMiete(Hausvertrag alt, LocalDate bezahltBis, int ausfaelle);

    /** Merkt die Kuendigung - nur bei unveraenderter Version. */
    boolean kuendige(Hausvertrag alt);

    /**
     * Setzt das Namensschild [B7] - nur bei unveraenderter Version (Haus, Mieter, Version).
     * Leer heisst keins (das Weltschild zeigt dann den Hausnamen).
     */
    boolean setzeSchildtext(Hausvertrag alt, String text);

    /** Loescht den Vertrag - nur bei unveraenderter Version. */
    boolean loesche(Hausvertrag alt);

    /** Die Hausschuld nach einer Raeumung - 0, wenn keine. */
    long hausschuld(UUID spieler);

    /** Legt {@code betrag} auf die Hausschuld - im Zug der Raeumung. */
    void mehreHausschuld(UUID spieler, long betrag, Instant seit);

    /** Tilgt die Hausschuld ganz - nur, wenn sie noch {@code gelesen} betraegt. */
    boolean tilgeHausschuld(UUID spieler, long gelesen);

    // --- Gaeste [08.12.2026, B2] - Tabelle hausmiete_gaeste ----------------------------

    /** Die Gaeste eines Hauses, sortiert - leer, wenn keine oder das Haus frei ist. */
    List<UUID> gaeste(String haus);

    /**
     * Nimmt einen Gast auf - nur, solange {@code vertrag} noch derselbe Mieter ist.
     * {@code false}, wenn er schon Gast ist oder der Vertrag nicht mehr steht. Endet der
     * Vertrag, gehen seine Gaeste mit (in MariaDB per ON DELETE CASCADE).
     */
    boolean fuegeGastHinzu(Hausvertrag vertrag, UUID gast);

    /** Nimmt einen Gast heraus - {@code false}, wenn er keiner war. */
    boolean entferneGast(String haus, UUID gast);
}
