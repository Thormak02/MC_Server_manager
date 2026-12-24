package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Wo die Nachrichten an die Empfaenger von Shop-Kaeufen liegen [24.12.2026] - Tabelle
 * {@code geschenk_gruesse}. Muster {@link Haushinweisablage}: anlegen, lesen beim Beitritt,
 * gelesen vermerken NACH dem Senden. Kein Verfall - die Nachricht gehoert zu einem bezahlten
 * Kauf und wartet, bis der Spieler kommt.
 *
 * <p>Wirft {@link IllegalArgumentException} bei fehlenden Angaben und
 * {@link IllegalStateException}, wenn nicht gelesen oder geschrieben werden konnte.
 */
public interface Geschenkgrussablage {

    /**
     * Legt eine ungelesene Nachricht an. Gibt es die Bestellung schon, bleibt ihre Zeile
     * samt Gelesen-Vermerk unveraendert.
     *
     * @return ob die Zeile neu ist
     */
    boolean lege(Geschenkgruss gruss);

    /** Die ungelesenen Nachrichten eines Spielers, die aelteste zuerst. */
    List<Geschenkgruss> ungelesen(UUID spieler);

    /**
     * Vermerkt eine Nachricht als gelesen - nur die EIGENE des Spielers, und nur einmal.
     *
     * @return ob sie bis dahin ungelesen war
     */
    boolean vermerkeGelesen(String bestellung, UUID spieler, Instant am);

    /**
     * Loescht Nachrichten, die VOR der Grenze gelesen wurden. Ungelesene bleiben immer.
     *
     * @param hoechstens so viele Zeilen je Aufruf
     * @return wie viele es waren
     */
    int raeumeAuf(Instant grenze, int hoechstens);
}
