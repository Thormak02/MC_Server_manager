package de.freimarken.daten;

import de.freimarken.kern.Ratsherrablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

/**
 * Die Ratsherren-Orte in MariaDB [09.12.2026, E15] - Spalten {@code ratsherr_*} der Tabelle
 * {@code freistadt_ausbau}. Ohne Zeile entsteht eine auf Stufe 1 (Muster der Gebuehr); der
 * Ausbau hebt eine solche Zeile mit seinem UPDATE ... WHERE stufe = 1, und der
 * Fremdschluessel nimmt sie mit der Stadt mit.
 */
public final class MariaRatsherr implements Ratsherrablage {

    private static final String ALLE = "SELECT parzelle_id, ratsherr_x, ratsherr_y,"
            + " ratsherr_z, ratsherr_aus FROM freistadt_ausbau"
            + " WHERE ratsherr_x IS NOT NULL OR ratsherr_aus";
    private static final String ORT_SETZEN = "INSERT INTO freistadt_ausbau"
            + " (parzelle_id, stufe, ratsherr_x, ratsherr_y, ratsherr_z) VALUES (?, 1, ?, ?, ?)"
            + " ON DUPLICATE KEY UPDATE ratsherr_x = VALUES(ratsherr_x),"
            + " ratsherr_y = VALUES(ratsherr_y), ratsherr_z = VALUES(ratsherr_z)";
    private static final String AUS_SETZEN = "INSERT INTO freistadt_ausbau"
            + " (parzelle_id, stufe, ratsherr_aus) VALUES (?, 1, ?)"
            + " ON DUPLICATE KEY UPDATE ratsherr_aus = VALUES(ratsherr_aus)";

    private final Datenbank datenbank;

    public MariaRatsherr(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public Map<Long, Ratsherrort> alle() {
        Map<Long, Ratsherrort> alle = new HashMap<>();
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ALLE);
             ResultSet e = a.executeQuery()) {
            while (e.next()) {
                long id = e.getLong(1);
                int x = e.getInt(2);
                boolean eigen = !e.wasNull();
                int y = e.getInt(3);
                eigen = eigen && !e.wasNull();
                int z = e.getInt(4);
                eigen = eigen && !e.wasNull();
                boolean aus = e.getBoolean(5);
                alle.put(id, new Ratsherrort(eigen, eigen ? x : 0, eigen ? y : 0,
                        eigen ? z : 0, aus));
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Ratsherren-Orte nicht lesbar", fehler);
        }
        return alle;
    }

    @Override
    public void setzeOrt(long stadtId, int x, int y, int z) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ORT_SETZEN)) {
            a.setLong(1, stadtId);
            a.setInt(2, x);
            a.setInt(3, y);
            a.setInt(4, z);
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Ratsherren-Ort nicht gesetzt: " + stadtId, fehler);
        }
    }

    @Override
    public void setzeAus(long stadtId, boolean aus) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(AUS_SETZEN)) {
            a.setLong(1, stadtId);
            a.setBoolean(2, aus);
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Ratsherr nicht geschaltet: " + stadtId, fehler);
        }
    }
}
