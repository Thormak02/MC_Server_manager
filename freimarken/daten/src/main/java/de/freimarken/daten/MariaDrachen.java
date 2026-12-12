package de.freimarken.daten;

import de.freimarken.kern.Drachenablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.UUID;

/**
 * Die Freischaltung der Drachenfluege in MariaDB [11.12.2026, E40] - Tabelle
 * {@code drachenflug_frei}, eine Zeile je Spieler. Genau einmal haelt der Hauptschluessel:
 * {@code INSERT IGNORE} meldet 0 Zeilen, wenn der Spieler schon frei war.
 */
public final class MariaDrachen implements Drachenablage {

    private static final String EINTRAGEN = "INSERT IGNORE INTO drachenflug_frei"
            + " (spieler, goldmark, am) VALUES (?, ?, ?)";
    private static final String LESEN = "SELECT 1 FROM drachenflug_frei WHERE spieler = ?";

    private final Datenbank datenbank;

    public MariaDrachen(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public boolean schalteFrei(Freischaltung f) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(EINTRAGEN)) {
            a.setString(1, f.spieler().toString());
            a.setLong(2, f.goldmark());
            a.setTimestamp(3, Timestamp.from(f.am()));
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Drachenflug-Freischaltung nicht geschrieben: "
                    + f.spieler(), fehler);
        }
    }

    @Override
    public boolean istFrei(UUID spieler) {
        if (spieler == null) {
            return false;
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LESEN)) {
            a.setString(1, spieler.toString());
            try (ResultSet e = a.executeQuery()) {
                return e.next();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Drachenflug-Freischaltung nicht lesbar: " + spieler,
                    fehler);
        }
    }
}
