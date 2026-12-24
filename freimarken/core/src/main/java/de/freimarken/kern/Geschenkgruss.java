package de.freimarken.kern;

import java.time.Instant;
import java.util.UUID;

/**
 * Eine Nachricht an den Empfaenger eines Shop-Kaufs [24.12.2026] - eine Zeile von
 * {@code geschenk_gruesse}.
 *
 * <p><b>Die Bestellnummer geht nie an den Spieler</b>: Mit ihr liesse sich die Bestellung
 * auf der Spielerseite widerrufen.
 *
 * @param bestellung die Bestellnummer, Form wie {@link Freischaltbeleg#istBestellnummer}
 * @param spieler    der Empfaenger
 * @param inhalt     was der Manager gesendet hat, ungesaeubert
 * @param am         wann es ankam
 */
public record Geschenkgruss(String bestellung, UUID spieler, GeschenkNutzlast inhalt,
                            Instant am) {

    public Geschenkgruss {
        if (!Freischaltbeleg.istBestellnummer(bestellung) || spieler == null
                || inhalt == null || am == null) {
            throw new IllegalArgumentException("Eine Geschenknachricht braucht Bestellnummer,"
                    + " Spieler, Inhalt und Zeitpunkt");
        }
    }
}
