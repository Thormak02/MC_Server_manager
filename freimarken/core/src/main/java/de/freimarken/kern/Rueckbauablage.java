package de.freimarken.kern;

import java.util.List;

/**
 * Wo das Rueckbau-Journal der Miethaeuser liegt [09.12.2026, B8] - Tabelle
 * {@code haus_rueckbau}.
 *
 * <p>Vier Versprechen, die der {@code RueckbauVertrag} fuer JEDE Umsetzung prueft:
 * <ul>
 *   <li><b>Der erste Ursprung bleibt.</b> {@link #merke} schreibt einen Ort nur, wenn er
 *       fuer dieses Haus noch nicht gemerkt ist; sonst {@code false} und nichts geaendert.
 *       Der zweite Ursprung ist schon ein Block des Mieters - wer ihn merkte, setzte beim
 *       Auszug den Mieterblock statt des Hauses zurueck.</li>
 *   <li><b>Jedes Haus sieht nur sich.</b> {@link #vonHaus} liefert nie einen Ort eines
 *       anderen Hauses.</li>
 *   <li><b>Feste Reihenfolge:</b> nach y, dann x, dann z - von unten nach oben, damit ein
 *       Rueckbau Stuetzbloecke vor dem setzt, was an ihnen haengt.</li>
 *   <li><b>Kein Fremdschluessel auf den Vertrag.</b> Der Vertrag wird VOR dem Rueckbau
 *       geloescht; das Journal muss ihn ueberleben (Absturz mitten im Rueckbau).</li>
 * </ul>
 *
 * <p>Jede Methode wirft {@link IllegalArgumentException} bei fehlenden oder zu langen
 * Angaben und {@link IllegalStateException}, wenn nicht gelesen oder geschrieben werden
 * konnte - derselbe Typ fuer jede Umsetzung.
 */
public interface Rueckbauablage {

    /**
     * Merkt den Ursprung eines Orts - nur beim ERSTEN Mal je Haus und Ort.
     *
     * @return {@code true}, wenn die Zeile neu ist; {@code false}, wenn der Ort schon
     *         gemerkt war (der alte Ursprung bleibt unveraendert)
     */
    boolean merke(Rueckbaueintrag eintrag);

    /** Die gemerkten Orte eines Hauses, nach y, x, z - leer, wenn keine. */
    List<Rueckbaueintrag> vonHaus(String haus);

    /** Alle Zeilen, nach Haus, dann y, x, z - zum Laden beim Start. */
    List<Rueckbaueintrag> alle();

    /** Vergisst einen Ort nach seinem Rueckbau - {@code false}, wenn er nicht gemerkt war. */
    boolean vergiss(String haus, Haus.Punkt ort);
}
