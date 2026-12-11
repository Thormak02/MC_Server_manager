package de.freimarken.daten;

import de.freimarken.kern.Drosselablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Die Drosselzeiten in MariaDB [11.12.2026, A37] - Tabelle {@code drossel_zeit}, je Art und
 * Schluessel eine Zeile. Zeiten in UTC (wie MariaFeste), aus Java, nie aus der Datenbank.
 */
public final class MariaDrossel implements Drosselablage {

    private static final String LESEN =
            "SELECT zeit FROM drossel_zeit WHERE art = ? AND schluessel = ?";

    private static final String ALLE =
            "SELECT schluessel, zeit FROM drossel_zeit WHERE art = ?";

    private static final String MERKEN =
            "INSERT INTO drossel_zeit (art, schluessel, zeit) VALUES (?, ?, ?)"
                    + " ON DUPLICATE KEY UPDATE zeit = VALUES(zeit)";

    private static final String VERGESSEN =
            "DELETE FROM drossel_zeit WHERE art = ? AND schluessel = ?";

    private final Datenbank datenbank;

    public MariaDrossel(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    private static Instant zeit(ResultSet e) throws SQLException {
        return e.getObject("zeit", LocalDateTime.class).toInstant(ZoneOffset.UTC);
    }

    @Override
    public Optional<Instant> lies(String art, String schluessel) {
        Drosselablage.pruefe(art, schluessel);
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LESEN)) {
            a.setString(1, art);
            a.setString(2, schluessel);
            try (ResultSet e = a.executeQuery()) {
                return e.next() ? Optional.of(zeit(e)) : Optional.empty();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Drosselzeit nicht lesbar: " + art + " "
                    + schluessel, fehler);
        }
    }

    @Override
    public Map<String, Instant> alle(String art) {
        Drosselablage.pruefe(art, Drosselablage.SERVER);
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ALLE)) {
            a.setString(1, art);
            Map<String, Instant> alle = new HashMap<>();
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    alle.put(e.getString("schluessel"), zeit(e));
                }
            }
            return Map.copyOf(alle);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Drosselzeiten nicht lesbar: " + art, fehler);
        }
    }

    @Override
    public void merke(String art, String schluessel, Instant zeit) {
        Drosselablage.pruefe(art, schluessel);
        Objects.requireNonNull(zeit, "zeit");
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(MERKEN)) {
            a.setString(1, art);
            a.setString(2, schluessel);
            a.setObject(3, LocalDateTime.ofInstant(zeit, ZoneOffset.UTC));
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Drosselzeit nicht gemerkt: " + art + " "
                    + schluessel, fehler);
        }
    }

    @Override
    public void vergiss(String art, String schluessel) {
        Drosselablage.pruefe(art, schluessel);
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(VERGESSEN)) {
            a.setString(1, art);
            a.setString(2, schluessel);
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Drosselzeit nicht vergessen: " + art + " "
                    + schluessel, fehler);
        }
    }
}
