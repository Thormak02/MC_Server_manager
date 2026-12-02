package de.freimarken.kern;

import java.util.Set;

/**
 * Wo ein Spieler steht und ob ihn jemand sieht - das, wonach Laufspur und
 * Beitrittsfeuerwerk fragen (Plan 15 Zeile 18a).
 *
 * <p><b>Hereingegeben und nicht selbst gefragt:</b> Die Antworten kommen aus Bukkit - die
 * Welt, der Spielmodus, die Unsichtbarkeit und das Metadatum eines Sichtbarkeits-Plugins.
 * Die Regel dahinter soll ohne Server pruefbar sein, und eine Lage ist vier Werte.
 *
 * <p><b>Eine Frage fuer beide Effekte</b> ({@link #erlaubtIn}): Ob eine Spur gezeichnet
 * und ob ein Feuerwerk gezuendet wird, haengt an denselben vier Dingen. Zwei Abschriften
 * liefen beim naechsten Ausschluss auseinander - ein Versteckter zeigte dann eine Spur,
 * aber kein Feuerwerk.
 *
 * @param welt       der SCHLUESSEL der Welt, etwa {@code freimarken:altfurt} - nicht der
 *                   Name aus der {@code config.yml}
 * @param zuschauer  ob er im Zuschauermodus ist
 * @param unsichtbar ob er unsichtbar ist, durch einen Trank oder einen Befehl
 * @param versteckt  ob ein Sichtbarkeits-Plugin ihn versteckt
 */
public record Effektlage(String welt, boolean zuschauer, boolean unsichtbar,
                         boolean versteckt) {

    public Effektlage {
        if (welt == null || welt.isBlank()) {
            throw new IllegalArgumentException("Eine Lage ohne Welt gibt es nicht - jeder"
                    + " Spieler steht in einer");
        }
    }

    /**
     * Ob hier ein Effekt erscheinen darf: in einer der Welten, und nur bei einem, den
     * andere sehen.
     *
     * <p>Wer zusieht, unsichtbar oder versteckt ist, zeigt nichts - eine Spur verriete
     * sonst, wo er geht, und ein Feuerwerk, dass er gerade gekommen ist.
     *
     * @param welten die SCHLUESSEL der Welten, in denen der Effekt erscheint - leer heisst
     *               in keiner
     */
    public boolean erlaubtIn(Set<String> welten) {
        return welten.contains(welt) && !zuschauer && !unsichtbar && !versteckt;
    }
}
