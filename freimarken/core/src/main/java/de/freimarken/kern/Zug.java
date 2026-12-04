package de.freimarken.kern;

import java.util.function.Supplier;

/**
 * Mehrere Schreibschritte als EINER: ganz oder gar nicht.
 *
 * <p>Gebraucht, wo Geld und Besitz zusammen wechseln - eine Stadt endet und ihr Besitzer
 * bekommt die Erstattung. Einzeln festgeschrieben gab es dazwischen Zustaende, die ein
 * Betreiber von Hand ausgleichen musste.
 *
 * <p>Drei Ausgaenge, und jeder sagt etwas Sicheres:
 * <ul>
 *   <li><b>Die Tat kehrt zurueck:</b> Alles ist festgeschrieben.</li>
 *   <li><b>Es wirft {@link Ungewiss}:</b> Niemand weiss, ob das Festschreiben ankam - aber
 *       die Schritte gehen zusammen. EINE Frage an EINEN von ihnen beantwortet alle.</li>
 *   <li><b>Es wirft etwas anderes:</b> Nichts ist geschehen.</li>
 * </ul>
 *
 * <p>In die Tat gehoert nur, was in der Datenbank liegt. Ein Gegenstand im Inventar, eine
 * Chatzeile oder ein Eintrag in einem eigenen Verzeichnis lassen sich nicht zuruecknehmen -
 * sie kommen NACH dem Zug.
 *
 * <p>Eine Ausnahme: Was der Spieler im Zweifel behalten soll - ein gekaufter Gegenstand -, darf
 * der LETZTE Schritt der Tat sein. Kommt er nicht an, ist dann auch nichts bezahlt.
 */
public interface Zug {

    /**
     * Fuehrt die Tat als einen Zug aus.
     *
     * <p>Nicht geschachtelt: Ein Zug in einem Zug wirft.
     *
     * @throws Ungewiss wenn das Festschreiben selbst scheiterte
     */
    <T> T fuehreAus(Supplier<T> tat);

    /** Das Festschreiben scheiterte - es kann trotzdem angekommen sein. */
    final class Ungewiss extends IllegalStateException {

        private static final long serialVersionUID = 1L;

        public Ungewiss(Throwable ursache) {
            super("Ob das Festschreiben ankam, ist ungewiss", ursache);
        }
    }
}
