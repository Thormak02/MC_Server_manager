package de.freimarken.kern;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Das Truhenbuch - der Teil des Blockbuchs, der Behaelterinhalte festhaelt
 * [12.12.2026, G42, Entscheidung 12.12.: kein Prism, eigenes Blockbuch erweitern].
 *
 * <p>Dieselben Versprechen wie {@link Blockbuchablage}: jede Lesemethode hat eine
 * Pflichtgrenze, gelesen wird neueste zuerst (ausser {@link #offene}), Schreiben ist
 * NICHT alles oder nichts, das Aufraeumen loescht hoechstens den Happen, und "jetzt"
 * kommt immer herein. Der {@code TruhenbuchVertrag} prueft sie.
 *
 * <p><b>Dupe-Sicherheit haengt an {@link #merkeZurueckgenommen}</b>: Sie gibt nur die
 * Nummern zurueck, die SIE von offen auf zurueckgenommen gestellt hat. Der Rueckweg
 * legt nur fuer diese Nummern Ware zurueck oder nimmt sie heraus - eine Zeile wirkt
 * also hoechstens einmal, auch wenn zwei Laeufe sie gleichzeitig gelesen haben.
 */
public interface Truhenbuchablage {

    /** Schreibt die Zeilen, so viele wie moeglich; leer tut nichts. */
    int schreibe(List<Truhenzeile> zeilen);

    /** Was an diesem Behaelter geschah, neueste zuerst. */
    List<Truhenzeile> amOrt(Blockort ort, int hoechstens);

    /**
     * Wie {@link #amOrt(Blockort, int)}, aber getrennt nach Taeter [A43n-Behebung]:
     * {@code ohneTaeter} liest nur die Zeilen ohne Spieler ({@link Blockzeile#NIEMAND},
     * die gebuendelten Trichterzeilen), sonst nur die Zeilen von Spielern. So verdraengen
     * laufende Trichterzeilen keine Diebstahlzeile aus der Anzeige am Ort.
     *
     * <p>Der Rueckfall hier ist nur fuer Proben-Ablagen da (er siebt aus den neuesten
     * {@code hoechstens} Zeilen, kann also zu wenige liefern); Speicher und MariaDB
     * lesen genau.
     */
    default List<Truhenzeile> amOrt(Blockort ort, int hoechstens, boolean ohneTaeter) {
        return amOrt(ort, hoechstens).stream()
                .filter(zeile -> zeile.spieler().equals(Blockzeile.NIEMAND) == ohneTaeter)
                .toList();
    }

    /** Was dieser Spieler an Behaeltern getan hat, neueste zuerst. */
    List<Truhenzeile> vonSpieler(UUID spieler, int hoechstens);

    /** Loescht Zeilen vor dem Zeitpunkt, hoechstens so viele wie erlaubt. */
    int raeumeAuf(Instant aelterAls, int hoechstens);

    /**
     * Jede noch nicht zurueckgenommene Zeile im Kasten und Fenster - AELTESTE zuerst,
     * wie {@link Blockbuchablage#imBereich}. {@code spieler} {@code null} heisst: alle.
     */
    List<Truhenzeile> offene(String welt, Quader kasten, Instant von, Instant bis,
                             UUID spieler, int hoechstens);

    /**
     * Stellt die Zeilen auf zurueckgenommen und gibt GENAU die Nummern zurueck, die
     * dabei von offen umgestellt wurden. Unbekannte oder schon zurueckgenommene Nummern
     * fehlen in der Antwort.
     */
    List<Long> merkeZurueckgenommen(List<Long> nummern);

    /**
     * Gibt Zeilen wieder frei, deren Rueckweg in der Welt nicht ging (Behaelter weg,
     * kein Platz). So bleiben sie fuer einen spaeteren Lauf offen. Gebuendelt in EINEM
     * Aufruf, weil der Rueckweg im Hauptfaden laeuft; leere Liste: nichts geschieht.
     */
    void gibFrei(List<Long> nummern);
}
