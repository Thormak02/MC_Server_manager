package de.freimarken.daten;

import de.freimarken.kern.Verzierungsablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Freigeschaltete Verzierungsmuster in MariaDB [07.12.2026, E4] (Tabelle
 * {@code verzierung_frei}). KEIN Zwischenspeicher: Die Zeile ist der Riegel gegen den
 * Doppelkauf und gehoert in denselben Zug wie die Abbuchung. Zeiten in UTC.
 */
public final class MariaVerzierungen implements Verzierungsablage {

    private static final String FREISCHALTEN =
            "INSERT IGNORE INTO verzierung_frei (spieler, muster, waehrung, preis, am)"
                    + " VALUES (?, ?, ?, ?, ?)";
    private static final String FREIE =
            "SELECT muster FROM verzierung_frei WHERE spieler = ?";

    private final Datenbank datenbank;

    public MariaVerzierungen(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public boolean schalteFrei(Freischaltung f) {
        if (f == null) {
            throw new IllegalArgumentException("Ohne Freischaltung nichts einzutragen");
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(FREISCHALTEN)) {
            a.setString(1, f.spieler().toString());
            a.setString(2, f.muster());
            a.setString(3, f.waehrung().wort());
            a.setLong(4, f.preis());
            a.setObject(5, LocalDateTime.ofInstant(f.am(), ZoneOffset.UTC));
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Freischaltung nicht schreibbar: " + f.spieler(),
                    fehler);
        }
    }

    @Override
    public Set<String> freie(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler keine Muster");
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(FREIE)) {
            a.setString(1, spieler.toString());
            Set<String> frei = new TreeSet<>();
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    frei.add(e.getString(1));
                }
            }
            return Set.copyOf(frei);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Freischaltungen nicht lesbar: " + spieler, fehler);
        }
    }
}
