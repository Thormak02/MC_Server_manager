package de.freimarken.daten;

import de.freimarken.kern.Sicherung;
import de.freimarken.kern.Sicherungsablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Die Hochwald-Sicherungen in MariaDB [13.12.2026, V45] - Tabelle
 * {@code hochwald_sicherung} (Schema 123). Der eindeutige Schluessel (welt, zelle_x,
 * zelle_z) verhindert den Doppelkauf eines Feldes; geloescht wird nur mit dem
 * Eigentuemer in der Bedingung.
 */
public final class MariaSicherungen implements Sicherungsablage {

    private static final String ALLE = "SELECT id, welt, zelle_x, zelle_z, eigentuemer,"
            + " preis, erworben_am FROM hochwald_sicherung ORDER BY id";
    private static final String ANLEGEN = "INSERT INTO hochwald_sicherung"
            + " (welt, zelle_x, zelle_z, eigentuemer, preis, erworben_am)"
            + " VALUES (?, ?, ?, ?, ?, ?)";
    private static final String ENTFERNEN = "DELETE FROM hochwald_sicherung"
            + " WHERE id = ? AND eigentuemer = ?";

    private final Datenbank datenbank;

    public MariaSicherungen(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public List<Sicherung> alle() {
        List<Sicherung> zeilen = new ArrayList<>();
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ALLE);
             ResultSet e = a.executeQuery()) {
            while (e.next()) {
                zeilen.add(new Sicherung(e.getLong(1), e.getString(2), e.getInt(3),
                        e.getInt(4), UUID.fromString(e.getString(5)), e.getLong(6),
                        e.getTimestamp(7, Datenbank.utcKalender()).toInstant()));
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Hochwald-Sicherungen nicht lesbar", fehler);
        }
        return List.copyOf(zeilen);
    }

    @Override
    public Sicherung anlegen(String welt, int zelleX, int zelleZ, UUID eigentuemer,
                             long preis) {
        Instant jetzt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        try (PreparedStatement a = datenbank.verbindung()
                .prepareStatement(ANLEGEN, Statement.RETURN_GENERATED_KEYS)) {
            a.setString(1, welt);
            a.setInt(2, zelleX);
            a.setInt(3, zelleZ);
            a.setString(4, eigentuemer.toString());
            a.setLong(5, preis);
            a.setTimestamp(6, Timestamp.from(jetzt), Datenbank.utcKalender());
            a.executeUpdate();
            try (ResultSet schluessel = a.getGeneratedKeys()) {
                schluessel.next();
                return new Sicherung(schluessel.getLong(1), welt, zelleX, zelleZ,
                        eigentuemer, preis, jetzt);
            }
        } catch (SQLIntegrityConstraintViolationException schonDa) {
            throw new IllegalStateException("Feld " + zelleX + "/" + zelleZ + " in " + welt
                    + " ist schon gesichert", schonDa);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Hochwald-Sicherung nicht angelegt", fehler);
        }
    }

    @Override
    public boolean entfernen(long id, UUID eigentuemer) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ENTFERNEN)) {
            a.setLong(1, id);
            a.setString(2, eigentuemer.toString());
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Hochwald-Sicherung nicht entfernt: " + id,
                    fehler);
        }
    }
}
