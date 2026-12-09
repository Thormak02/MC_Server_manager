package de.freimarken.daten;

import de.freimarken.kern.Ausbauablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

/** Die Ausbaustufen der Freistaedte in MariaDB [07.12.2026, C1]. */
public final class MariaAusbau implements Ausbauablage {

    private static final String STUFE =
            "SELECT stufe FROM freistadt_ausbau WHERE parzelle_id = ?";
    private static final String ALLE = "SELECT parzelle_id, stufe FROM freistadt_ausbau";
    private static final String ERSTER_AUSBAU =
            "INSERT IGNORE INTO freistadt_ausbau (parzelle_id, stufe) VALUES (?, 2)";
    // Steht schon eine Zeile auf Stufe 1 (der Besitzer hat eine Gebuehr gesetzt), nimmt
    // INSERT IGNORE sie nicht - dann hebt dieses UPDATE, und zwar zuerst.
    private static final String ERSTER_AUSBAU_MIT_ZEILE =
            "UPDATE freistadt_ausbau SET stufe = 2 WHERE parzelle_id = ? AND stufe = 1";
    private static final String GEBUEHREN = "SELECT parzelle_id, gebuehr_prozent"
            + " FROM freistadt_ausbau WHERE gebuehr_prozent IS NOT NULL";
    private static final String GEBUEHR_SETZEN = "INSERT INTO freistadt_ausbau"
            + " (parzelle_id, stufe, gebuehr_prozent) VALUES (?, 1, ?)"
            + " ON DUPLICATE KEY UPDATE gebuehr_prozent = VALUES(gebuehr_prozent)";
    private static final String WEITERER_AUSBAU =
            "UPDATE freistadt_ausbau SET stufe = stufe + 1"
                    + " WHERE parzelle_id = ? AND stufe = ?";

    private final Datenbank datenbank;

    public MariaAusbau(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    private PreparedStatement anfrage(String sql) throws SQLException {
        return datenbank.verbindung().prepareStatement(sql);
    }

    @Override
    public int stufe(long stadtId) {
        try (PreparedStatement a = anfrage(STUFE)) {
            a.setLong(1, stadtId);
            try (ResultSet e = a.executeQuery()) {
                return e.next() ? e.getInt(1) : 1;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Ausbaustufe nicht lesbar: " + stadtId, fehler);
        }
    }

    @Override
    public Map<Long, Integer> alle() {
        Map<Long, Integer> alle = new HashMap<>();
        try (PreparedStatement a = anfrage(ALLE); ResultSet e = a.executeQuery()) {
            while (e.next()) {
                alle.put(e.getLong(1), e.getInt(2));
            }
            return alle;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Ausbaustufen nicht lesbar", fehler);
        }
    }

    @Override
    public boolean erhoehe(long stadtId, int bisher) {
        if (bisher < 1) {
            throw new IllegalArgumentException("Eine Stufe ist mindestens 1: " + bisher);
        }
        // Alle Wege antworten mit der ZEILENZAHL: Stand die Stufe nicht mehr auf bisher
        // (oder war die erste Zeile schon da), aendert sich nichts. Von Stufe 1 erst das
        // UPDATE (Zeile mit Gebuehr), dann das INSERT IGNORE (keine Zeile) - ein zweiter
        // Server wartet auf die Zeilensperre und bekommt beide Male 0.
        if (bisher == 1) {
            try (PreparedStatement a = anfrage(ERSTER_AUSBAU_MIT_ZEILE)) {
                a.setLong(1, stadtId);
                if (a.executeUpdate() == 1) {
                    return true;
                }
            } catch (SQLException fehler) {
                throw new IllegalStateException("Ausbaustufe nicht schreibbar: " + stadtId,
                        fehler);
            }
        }
        try (PreparedStatement a = anfrage(bisher == 1 ? ERSTER_AUSBAU : WEITERER_AUSBAU)) {
            a.setLong(1, stadtId);
            if (bisher != 1) {
                a.setInt(2, bisher);
            }
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Ausbaustufe nicht schreibbar: " + stadtId,
                    fehler);
        }
    }

    @Override
    public Map<Long, Integer> gebuehren() {
        Map<Long, Integer> alle = new HashMap<>();
        try (PreparedStatement a = anfrage(GEBUEHREN); ResultSet e = a.executeQuery()) {
            while (e.next()) {
                alle.put(e.getLong(1), e.getInt(2));
            }
            return alle;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Stadtgebuehren nicht lesbar", fehler);
        }
    }

    @Override
    public void setzeGebuehr(long stadtId, int prozent) {
        try (PreparedStatement a = anfrage(GEBUEHR_SETZEN)) {
            a.setLong(1, stadtId);
            a.setInt(2, prozent);
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Stadtgebuehr nicht schreibbar: " + stadtId,
                    fehler);
        }
    }
}
