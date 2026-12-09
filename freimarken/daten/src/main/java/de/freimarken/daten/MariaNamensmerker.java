package de.freimarken.daten;

import de.freimarken.kern.Namensmerker;
import de.freimarken.kern.Umbenennung;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.UUID;

/**
 * Der Namensmerker in MariaDB [08.12.2026, J7-Rest] - Tabelle {@code namensmerker}, je
 * Spieler und Art eine Zeile. Geschrieben auf derselben Verbindung wie der Name, also im
 * selben Zug.
 */
public final class MariaNamensmerker implements Namensmerker {

    private static final String LIES =
            "SELECT 1 FROM namensmerker WHERE spieler = ? AND art = ?";
    private static final String MERKE =
            "INSERT IGNORE INTO namensmerker (spieler, art) VALUES (?, ?)";

    private final Datenbank datenbank;

    public MariaNamensmerker(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keinen Merker");
        }
        this.datenbank = datenbank;
    }

    private static String art(Umbenennung.Was was) {
        return was.name().toLowerCase(Locale.ROOT);
    }

    @Override
    public boolean hatSchon(UUID spieler, Umbenennung.Was was) {
        if (spieler == null || was == null) {
            throw new IllegalArgumentException("Spieler und Art sind Pflicht");
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LIES)) {
            a.setString(1, spieler.toString());
            a.setString(2, art(was));
            try (ResultSet e = a.executeQuery()) {
                return e.next();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Namensmerker nicht lesbar: " + spieler, fehler);
        }
    }

    @Override
    public void merke(UUID spieler, Umbenennung.Was was) {
        if (spieler == null || was == null) {
            throw new IllegalArgumentException("Spieler und Art sind Pflicht");
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(MERKE)) {
            a.setString(1, spieler.toString());
            a.setString(2, art(was));
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Namensmerker nicht schreibbar: " + spieler,
                    fehler);
        }
    }
}
