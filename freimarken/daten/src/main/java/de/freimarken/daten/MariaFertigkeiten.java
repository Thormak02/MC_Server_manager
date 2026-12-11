package de.freimarken.daten;

import de.freimarken.kern.Fertigkeitsablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Die Erfahrung je Spieler und Grundberuf in MariaDB [11.12.2026, C39] - Tabelle
 * {@code fertigkeiten}. Hinzuzaehlen ist EIN Upsert mit {@code erfahrung + VALUES(...)}.
 */
public final class MariaFertigkeiten implements Fertigkeitsablage {

    private static final String LESEN =
            "SELECT beruf, erfahrung FROM fertigkeiten WHERE spieler = ?";

    private static final String ADDIEREN =
            "INSERT INTO fertigkeiten (spieler, beruf, erfahrung) VALUES (?, ?, ?)"
                    + " ON DUPLICATE KEY UPDATE erfahrung = erfahrung + VALUES(erfahrung)";

    private final Datenbank datenbank;

    public MariaFertigkeiten(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public Map<String, Long> lies(UUID wer) {
        if (wer == null) {
            throw new IllegalArgumentException("Ohne Spieler keine Erfahrung");
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LESEN)) {
            a.setString(1, wer.toString());
            Map<String, Long> stand = new HashMap<>();
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    stand.put(e.getString("beruf"), e.getLong("erfahrung"));
                }
            }
            return Map.copyOf(stand);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Erfahrung nicht lesbar: " + wer, fehler);
        }
    }

    @Override
    public void addiere(UUID wer, String beruf, long erfahrung) {
        Fertigkeitsablage.pruefe(wer, beruf, erfahrung);
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ADDIEREN)) {
            a.setString(1, wer.toString());
            a.setString(2, beruf);
            a.setLong(3, erfahrung);
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Erfahrung nicht geschrieben: " + wer + " "
                    + beruf, fehler);
        }
    }
}
