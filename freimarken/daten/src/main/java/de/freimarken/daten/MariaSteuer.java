package de.freimarken.daten;

import de.freimarken.kern.Steuerablage;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Grundsteuer in MariaDB [06.12.2026] (Tabellen {@code steuer_woche},
 * {@code steuer_schuld}). Der Riegel ist ein {@code INSERT IGNORE}, dessen Zeilenzahl die
 * Antwort ist. Zeiten in UTC, die Uhr steht in Java.
 */
public final class MariaSteuer implements Steuerablage {

    private static final String SCHULD = "SELECT betrag FROM steuer_schuld WHERE konto = ?";
    private static final String SCHULD_SETZEN =
            "INSERT INTO steuer_schuld (konto, betrag, geaendert_am) VALUES (?, ?, ?)"
                    + " ON DUPLICATE KEY UPDATE betrag = VALUES(betrag),"
                    + " geaendert_am = VALUES(geaendert_am)";
    private static final String SCHULD_WEG = "DELETE FROM steuer_schuld WHERE konto = ?";
    private static final String WOCHE_MERKEN =
            "INSERT IGNORE INTO steuer_woche (woche, konto, betrag, erhoben_am)"
                    + " VALUES (?, ?, ?, ?)";
    private static final String WOCHE_DA =
            "SELECT 1 FROM steuer_woche WHERE woche = ? AND konto = ?";
    private static final String ERSTE =
            "SELECT MIN(woche) FROM steuer_woche WHERE konto = ?";
    private static final String ALTE_WOCHEN =
            "DELETE FROM steuer_woche WHERE woche < ? AND konto <> ?";

    private final Datenbank datenbank;

    public MariaSteuer(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    private PreparedStatement anfrage(String sql) throws SQLException {
        return datenbank.verbindung().prepareStatement(sql);
    }

    @Override
    public long schuld(UUID konto) {
        if (konto == null) {
            throw new IllegalArgumentException("Ohne Konto keine Schuld");
        }
        try (PreparedStatement a = anfrage(SCHULD)) {
            a.setString(1, konto.toString());
            try (ResultSet e = a.executeQuery()) {
                return e.next() ? e.getLong(1) : 0L;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Steuerschuld nicht lesbar: " + konto, fehler);
        }
    }

    @Override
    public void setzeSchuld(UUID konto, long betrag, Instant jetzt) {
        if (konto == null || betrag < 0L || jetzt == null) {
            throw new IllegalArgumentException("Konto und Zeit sind Pflicht, die Schuld nie"
                    + " negativ");
        }
        try (PreparedStatement a = anfrage(betrag == 0L ? SCHULD_WEG : SCHULD_SETZEN)) {
            a.setString(1, konto.toString());
            if (betrag != 0L) {
                a.setLong(2, betrag);
                a.setObject(3, LocalDateTime.ofInstant(jetzt, ZoneOffset.UTC));
            }
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Steuerschuld nicht schreibbar: " + konto, fehler);
        }
    }

    @Override
    public boolean merkeWoche(LocalDate woche, UUID konto, long betrag, Instant jetzt) {
        Steuerablage.pruefe(woche, konto);
        if (jetzt == null) {
            throw new IllegalArgumentException("Ohne Zeitpunkt keine Erhebung");
        }
        try (PreparedStatement a = anfrage(WOCHE_MERKEN)) {
            a.setDate(1, Date.valueOf(woche));
            a.setString(2, konto.toString());
            a.setLong(3, betrag);
            a.setObject(4, LocalDateTime.ofInstant(jetzt, ZoneOffset.UTC));
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Steuerwoche nicht schreibbar: " + woche, fehler);
        }
    }

    @Override
    public boolean wocheErhoben(LocalDate woche, UUID konto) {
        Steuerablage.pruefe(woche, konto);
        try (PreparedStatement a = anfrage(WOCHE_DA)) {
            a.setDate(1, Date.valueOf(woche));
            a.setString(2, konto.toString());
            try (ResultSet e = a.executeQuery()) {
                return e.next();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Steuerwoche nicht lesbar: " + woche, fehler);
        }
    }

    @Override
    public Optional<LocalDate> ersteLaufwoche() {
        try (PreparedStatement a = anfrage(ERSTE)) {
            a.setString(1, LAUF.toString());
            try (ResultSet e = a.executeQuery()) {
                Date tag = e.next() ? e.getDate(1) : null;
                return tag == null ? Optional.empty() : Optional.of(tag.toLocalDate());
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Erste Steuerwoche nicht lesbar", fehler);
        }
    }

    @Override
    public int raeumeWochen(LocalDate vor) {
        if (vor == null) {
            throw new IllegalArgumentException("Ohne Woche wird nichts geraeumt");
        }
        try (PreparedStatement a = anfrage(ALTE_WOCHEN)) {
            a.setDate(1, Date.valueOf(vor));
            a.setString(2, LAUF.toString());
            return a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Alte Steuerwochen nicht raeumbar: " + vor, fehler);
        }
    }
}
