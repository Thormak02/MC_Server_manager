package de.freimarken.daten;

import de.freimarken.kern.Eheablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Ehen in MariaDB [11.12.2026, B39] - Tabelle {@code ehe} (Schritt 110), je Partner eine
 * Zeile mit dem Spieler als Schluessel.
 *
 * <p><b>Beide oder keine:</b> {@link #schliesse} schreibt beide Zeilen in EINER
 * {@code INSERT}-Anweisung. Steht einer schon in der Tabelle, weist die Datenbank die ganze
 * Anweisung ab (doppelter Schluessel) - keine halbe Ehe, auch nicht im Wettlauf. Zeiten in UTC
 * wie ueberall ({@link Datenbank#utcKalender}).
 *
 * <p><b>Der Scheidungsvermerk</b> [B39-Behebung] steht in derselben Tabelle mit
 * {@code vermerk = 1} (partner = wer vollzog, seit = wann); jede Ehe-Anweisung fragt
 * {@code vermerk = 0}. {@link #loese} loescht beide Ehezeilen und legt den Vermerk in
 * derselben Verbindung ab - im Zug des Ehebuchs also beides oder keins.
 */
public final class MariaEhe implements Eheablage {

    private static final String LESEN = "SELECT spieler, partner, seit, scheidung_von,"
            + " scheidung_ab FROM ehe WHERE spieler = ? AND vermerk = 0";

    private static final String SCHLIESSEN = "INSERT INTO ehe (spieler, partner, seit)"
            + " VALUES (?, ?, ?), (?, ?, ?)";

    private static final String SCHEIDUNG = "UPDATE ehe SET scheidung_von = ?,"
            + " scheidung_ab = ? WHERE spieler IN (?, ?) AND vermerk = 0";

    private static final String LOESEN = "DELETE FROM ehe WHERE spieler IN (?, ?)"
            + " AND vermerk = 0";

    private static final String VERMERK_SETZEN = "INSERT INTO ehe (spieler, vermerk, partner,"
            + " seit) VALUES (?, 1, ?, ?) ON DUPLICATE KEY UPDATE partner = VALUES(partner),"
            + " seit = VALUES(seit)";

    private static final String VERMERK_LESEN = "SELECT partner, seit FROM ehe WHERE spieler = ?"
            + " AND vermerk = 1";

    private static final String VERMERK_WEG = "DELETE FROM ehe WHERE spieler = ? AND vermerk = 1";

    private static final String HEIM_LESEN = "SELECT heim_setzer, heim_welt, heim_x, heim_y,"
            + " heim_z, heim_yaw, heim_pitch, heim_gesetzt FROM ehe WHERE spieler = ?"
            + " AND vermerk = 0";

    private static final String HEIM_SETZEN = "UPDATE ehe SET heim_setzer = ?, heim_welt = ?,"
            + " heim_x = ?, heim_y = ?, heim_z = ?, heim_yaw = ?, heim_pitch = ?,"
            + " heim_gesetzt = ? WHERE spieler IN (?, ?) AND vermerk = 0";

    private final Datenbank datenbank;

    public MariaEhe(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    private static Instant zeit(ResultSet e, String spalte) throws SQLException {
        LocalDateTime t = e.getObject(spalte, LocalDateTime.class);
        return t == null ? null : t.toInstant(ZoneOffset.UTC);
    }

    private static LocalDateTime utc(Instant zeit) {
        return LocalDateTime.ofInstant(zeit, ZoneOffset.UTC);
    }

    private static UUID kennung(ResultSet e, String spalte) throws SQLException {
        String s = e.getString(spalte);
        return s == null ? null : UUID.fromString(s);
    }

    @Override
    public Optional<Ehe> ehe(UUID spieler) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LESEN)) {
            a.setString(1, spieler.toString());
            try (ResultSet e = a.executeQuery()) {
                if (!e.next()) {
                    return Optional.empty();
                }
                return Optional.of(new Ehe(kennung(e, "spieler"), kennung(e, "partner"),
                        zeit(e, "seit"), kennung(e, "scheidung_von"),
                        zeit(e, "scheidung_ab")));
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Ehe nicht lesbar: " + spieler, fehler);
        }
    }

    @Override
    public boolean schliesse(UUID a, UUID b, Instant seit) {
        if (a == null || b == null || a.equals(b)) {
            return false;
        }
        try (PreparedStatement s = datenbank.verbindung().prepareStatement(SCHLIESSEN)) {
            s.setString(1, a.toString());
            s.setString(2, b.toString());
            s.setObject(3, utc(seit));
            s.setString(4, b.toString());
            s.setString(5, a.toString());
            s.setObject(6, utc(seit));
            return s.executeUpdate() == 2;
        } catch (SQLIntegrityConstraintViolationException schonVerheiratet) {
            return false;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Ehe nicht geschlossen: " + a + " " + b, fehler);
        }
    }

    @Override
    public boolean setzeScheidung(UUID spieler, UUID von, Instant ab) {
        Optional<Ehe> ehe = ehe(spieler);
        if (ehe.isEmpty()) {
            return false;
        }
        try (PreparedStatement s = datenbank.verbindung().prepareStatement(SCHEIDUNG)) {
            if (von == null) {
                s.setNull(1, Types.CHAR);
                s.setNull(2, Types.TIMESTAMP);
            } else {
                s.setString(1, von.toString());
                s.setObject(2, utc(ab));
            }
            s.setString(3, spieler.toString());
            s.setString(4, ehe.get().partner().toString());
            return s.executeUpdate() > 0;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Scheidungsantrag nicht geschrieben: " + spieler,
                    fehler);
        }
    }

    @Override
    public boolean loese(UUID spieler, Instant am) {
        Optional<Ehe> ehe = ehe(spieler);
        if (ehe.isEmpty()) {
            return false;
        }
        UUID partner = ehe.get().partner();
        try (PreparedStatement s = datenbank.verbindung().prepareStatement(LOESEN);
             PreparedStatement v = datenbank.verbindung().prepareStatement(VERMERK_SETZEN)) {
            s.setString(1, spieler.toString());
            s.setString(2, partner.toString());
            if (s.executeUpdate() == 0) {
                return false;
            }
            v.setString(1, partner.toString());
            v.setString(2, spieler.toString());
            v.setObject(3, utc(am));
            v.executeUpdate();
            return true;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Ehe nicht geloest: " + spieler, fehler);
        }
    }

    @Override
    public Optional<Vermerk> vermerk(UUID spieler) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(VERMERK_LESEN)) {
            a.setString(1, spieler.toString());
            try (ResultSet e = a.executeQuery()) {
                if (!e.next()) {
                    return Optional.empty();
                }
                return Optional.of(new Vermerk(spieler, kennung(e, "partner"), zeit(e, "seit")));
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Scheidungsvermerk nicht lesbar: " + spieler, fehler);
        }
    }

    @Override
    public boolean quittiere(UUID spieler) {
        try (PreparedStatement s = datenbank.verbindung().prepareStatement(VERMERK_WEG)) {
            s.setString(1, spieler.toString());
            return s.executeUpdate() > 0;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Scheidungsvermerk nicht weggenommen: " + spieler,
                    fehler);
        }
    }

    @Override
    public Optional<Heim> heim(UUID spieler) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(HEIM_LESEN)) {
            a.setString(1, spieler.toString());
            try (ResultSet e = a.executeQuery()) {
                if (!e.next() || e.getString("heim_welt") == null) {
                    return Optional.empty();
                }
                return Optional.of(new Heim(kennung(e, "heim_setzer"), e.getString("heim_welt"),
                        e.getDouble("heim_x"), e.getDouble("heim_y"), e.getDouble("heim_z"),
                        e.getFloat("heim_yaw"), e.getFloat("heim_pitch"),
                        zeit(e, "heim_gesetzt")));
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gemeinsamer Heimatpunkt nicht lesbar: " + spieler,
                    fehler);
        }
    }

    @Override
    public boolean setzeHeim(UUID spieler, Heim heim) {
        Optional<Ehe> ehe = ehe(spieler);
        if (ehe.isEmpty() || heim == null) {
            return false;
        }
        try (PreparedStatement s = datenbank.verbindung().prepareStatement(HEIM_SETZEN)) {
            s.setString(1, heim.setzer().toString());
            s.setString(2, heim.welt());
            s.setDouble(3, heim.x());
            s.setDouble(4, heim.y());
            s.setDouble(5, heim.z());
            s.setFloat(6, heim.yaw());
            s.setFloat(7, heim.pitch());
            s.setObject(8, utc(heim.gesetzt()));
            s.setString(9, spieler.toString());
            s.setString(10, ehe.get().partner().toString());
            return s.executeUpdate() > 0;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gemeinsamer Heimatpunkt nicht gesetzt: "
                    + spieler, fehler);
        }
    }
}
