package de.freimarken.daten;

import de.freimarken.kern.Berufsstufenablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Die Berufsstufen in MariaDB [08.12.2026, E2, J1]. Die erste Stufe ist ein INSERT IGNORE
 * (der Primaerschluessel ist der Riegel), jede weitere ein UPDATE bedingt auf die gelesene
 * Stufe - beides im Zug der Abbuchung.
 */
public final class MariaBerufsstufen implements Berufsstufenablage {

    private static final String LIES =
            "SELECT beruf, stufe FROM berufsstufen WHERE spieler = ? AND stufe > 0";
    private static final String ERSTE =
            "INSERT IGNORE INTO berufsstufen (spieler, beruf, stufe, gekauft_am)"
                    + " VALUES (?, ?, 1, ?)";
    private static final String HEBE =
            "UPDATE berufsstufen SET stufe = stufe + 1, gekauft_am = ?"
                    + " WHERE spieler = ? AND beruf = ? AND stufe = ?";

    private final Datenbank datenbank;

    public MariaBerufsstufen(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public Map<String, Integer> stufen(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler keine Stufen");
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LIES)) {
            a.setString(1, spieler.toString());
            Map<String, Integer> stufen = new HashMap<>();
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    stufen.put(e.getString(1), e.getInt(2));
                }
            }
            return Map.copyOf(stufen);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Berufsstufen nicht lesbar: " + spieler, fehler);
        }
    }

    @Override
    public boolean hebe(UUID spieler, String beruf, int bisher, Instant am) {
        if (spieler == null || beruf == null || am == null || bisher < 0) {
            throw new IllegalArgumentException("Spieler, Beruf, Stufe und Zeit sind Pflicht");
        }
        LocalDateTime zeit = LocalDateTime.ofInstant(am, ZoneOffset.UTC);
        try {
            if (bisher == 0) {
                try (PreparedStatement a = datenbank.verbindung().prepareStatement(ERSTE)) {
                    a.setString(1, spieler.toString());
                    a.setString(2, beruf);
                    a.setObject(3, zeit);
                    return a.executeUpdate() == 1;
                }
            }
            try (PreparedStatement a = datenbank.verbindung().prepareStatement(HEBE)) {
                a.setObject(1, zeit);
                a.setString(2, spieler.toString());
                a.setString(3, beruf);
                a.setInt(4, bisher);
                return a.executeUpdate() == 1;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Berufsstufe nicht schreibbar: " + spieler,
                    fehler);
        }
    }
}
