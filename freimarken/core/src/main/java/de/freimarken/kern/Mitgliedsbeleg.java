package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Der Beleg eines Konsolenbefehls {@code freimarken mitglied setze} [08.12.2026, Teil 8 M1]
 * - eine Zeile in {@code mitgliedsbelege}, Schluessel (beleg, knoten).
 *
 * <p><b>Der Manager liest NUR diese Tabelle</b>, um zu sehen, ob sein Befehl angekommen ist;
 * die Antwortzeile der Konsole ist fuer Menschen. Ein zweiter Befehl mit demselben Beleg und
 * Knoten aendert nichts: mit gleichem Spieler und Ende ist er erledigt, sonst eine Absage.
 *
 * @param beleg   die Bestellnummer, bei einer Ruecknahme {@code <nummer>-R}
 * @param knoten  der Rechteknoten
 * @param spieler wem
 * @param bis     das gesendete Ende
 * @param am      wann geschrieben - von aussen
 */
public record Mitgliedsbeleg(String beleg, String knoten, UUID spieler, Instant bis,
                             Instant am) {

    public Mitgliedsbeleg {
        if (beleg == null || knoten == null || spieler == null || bis == null
                || am == null) {
            throw new IllegalArgumentException("Ein Mitgliedsbeleg braucht Beleg, Knoten,"
                    + " Spieler, Ende und Zeitpunkt");
        }
    }
}
