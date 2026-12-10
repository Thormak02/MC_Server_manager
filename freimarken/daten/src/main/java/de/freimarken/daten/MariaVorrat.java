package de.freimarken.daten;

import de.freimarken.kern.Vorratsablage;
import de.freimarken.kern.Vorratsart;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Der Vorrat an Verbrauchsware in MariaDB [10.12.2026, A28] - Tabelle
 * {@code kosmetik_vorrat}, je Traeger und Posten eine Zeile. Verbraucht wird mit EINER
 * bedingten Anweisung ({@code AND ladungen > 0}): zwei gleichzeitige Verbraeuche der letzten
 * Ladung treffen die Zeile nur einmal, und der Bestand geht nie unter 0.
 */
public final class MariaVorrat implements Vorratsablage {

    private static final String LESEN =
            "SELECT ladungen FROM kosmetik_vorrat WHERE traeger = ? AND posten = ?";

    private static final String HINZU =
            "INSERT INTO kosmetik_vorrat (traeger, posten, ladungen, zuletzt) VALUES (?, ?, ?, ?)"
                    + " ON DUPLICATE KEY UPDATE ladungen = ladungen + VALUES(ladungen),"
                    + " zuletzt = VALUES(zuletzt)";

    private static final String VERBRAUCHEN =
            "UPDATE kosmetik_vorrat SET ladungen = ladungen - 1, zuletzt = ?"
                    + " WHERE traeger = ? AND posten = ? AND ladungen > 0";

    private final Datenbank datenbank;

    public MariaVorrat(Datenbank datenbank) {
        this.datenbank = datenbank;
    }

    @Override
    public int gib(UUID traeger, Vorratsart art) {
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(LESEN)) {
            anfrage.setString(1, Objects.requireNonNull(traeger, "traeger").toString());
            anfrage.setString(2, Objects.requireNonNull(art, "art").posten());
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                return ergebnis.next() ? ergebnis.getInt("ladungen") : 0;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Vorrat nicht lesbar: " + traeger + " "
                    + art.posten(), fehler);
        }
    }

    @Override
    public int fuegeHinzu(UUID traeger, Vorratsart art, int ladungen, Instant jetzt) {
        Vorratsablage.pruefeMenge(ladungen);
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(HINZU)) {
            anfrage.setString(1, Objects.requireNonNull(traeger, "traeger").toString());
            anfrage.setString(2, Objects.requireNonNull(art, "art").posten());
            anfrage.setInt(3, ladungen);
            anfrage.setTimestamp(4, Timestamp.from(Objects.requireNonNull(jetzt, "jetzt")),
                    Datenbank.utcKalender());
            anfrage.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Vorrat nicht erhoeht: " + traeger + " "
                    + art.posten(), fehler);
        }
        return gib(traeger, art);
    }

    @Override
    public boolean verbrauche(UUID traeger, Vorratsart art, Instant jetzt) {
        try (PreparedStatement anfrage =
                     datenbank.verbindung().prepareStatement(VERBRAUCHEN)) {
            anfrage.setTimestamp(1, Timestamp.from(Objects.requireNonNull(jetzt, "jetzt")),
                    Datenbank.utcKalender());
            anfrage.setString(2, Objects.requireNonNull(traeger, "traeger").toString());
            anfrage.setString(3, Objects.requireNonNull(art, "art").posten());
            return anfrage.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Vorrat nicht verbraucht: " + traeger + " "
                    + art.posten(), fehler);
        }
    }
}
