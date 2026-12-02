package de.freimarken.kern;

import java.util.UUID;

/**
 * Wem sich gerade Kosmetik geaendert hat - die eine Meldung nach jedem Kauf, Anlegen und
 * Ablegen (Plan 15 Zeile 18a).
 *
 * <p><b>Gemeldet wird aus dem {@link Kosmetikhaus}</b>, und nur von dort: Jeder Kauf, jedes
 * Anlegen und jedes Ablegen laeuft durch das Haus. Wer zeigt, was jemand traegt - das
 * Namensbild eines Spielers, die Karte einer Stadt, spaeter ein Menue -, haengt sich hier
 * an und muss keinen dieser Wege kennen.
 *
 * <p><b>Eine Ausnahme, und sie meldet sich NICHT:</b> Das Ende einer Stadt - aufgeben,
 * raeumen, verfallen - laeuft ueber das {@link Freistadtbuch}, und das raeumt Besitz und
 * Auswahl ihrer Stadtarten ({@link Kosmetikablage#beendeStadt}) ohne eine Meldung hier.
 * Heute sieht es nur der Takt des Kartenlaufs, der die Staedte ohnehin neu liest. Wer
 * Stadtschmuck anders zeigt als ueber diesen Takt, muss das Ende einer Stadt selbst
 * mitbekommen - eine Meldung von hier allein reicht dafuer nicht.
 *
 * <p><b>Ein Wurf aus der Meldung aendert nichts mehr</b>: Gemeldet wird erst, wenn die
 * Ablage schon geschrieben ist. Das Haus faengt ihn, und der Bescheid bleibt der, der er
 * war; was dann nicht zu sehen ist, holt der naechste Beitritt oder Takt nach.
 */
public interface Kosmetikwandel {

    /** Eine Meldung, die niemanden erreicht - fuer Proben und fuer einen Start ohne Anzeige. */
    Kosmetikwandel NICHTS = (traeger, art) -> {
    };

    /**
     * Bei diesem Traeger hat sich Kosmetik dieser Art geaendert.
     *
     * @param traeger der Spieler oder, bei Stadtkosmetik, die Kasse der Freistadt
     * @param art     welche Art - an ihr {@link Kosmetikart#traeger() Traeger} sieht der
     *                Empfaenger, ob ein Namensbild oder die Karte neu zu zeichnen ist
     */
    void geaendert(UUID traeger, Kosmetikart art);
}
