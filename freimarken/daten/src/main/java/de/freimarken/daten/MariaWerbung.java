package de.freimarken.daten;

import de.freimarken.kern.Werbeablage;
import de.freimarken.kern.Werbung;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Die Marktwerbung in MariaDB [07.12.2026, C4] (Tabelle {@code werbung}). KEIN
 * Zwischenspeicher: Jede Aenderung ist bedingt auf den gelesenen Stand und gehoert in
 * denselben Zug wie die Buchung dahinter. Zeiten in UTC, auf Millisekunden gekappt - so,
 * wie die Spalte sie haelt, denn {@link #verlaengere} vergleicht das gelesene {@code bis}.
 */
public final class MariaWerbung implements Werbeablage {

    private static final String SPALTEN = "id, art, spieler, welt, x, y, z, text, von, bis,"
            + " bezahlt, entfernt";
    private static final String LAUFENDE = "SELECT " + SPALTEN + " FROM werbung"
            + " WHERE art = ? AND entfernt IS NULL AND bis > ? ORDER BY id";
    private static final String LEGE = "INSERT INTO werbung (art, spieler, welt, x, y, z,"
            + " text, von, bis, bezahlt) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
    private static final String VERLAENGERE = "UPDATE werbung SET bis = ?, bezahlt = ?"
            + " WHERE id = ? AND spieler = ? AND bis = ? AND entfernt IS NULL";
    private static final String ENTFERNE = "UPDATE werbung SET entfernt = ? WHERE id = ?"
            + " AND art = ? AND entfernt IS NULL";
    private static final String RAEUME_AB = "DELETE FROM werbung WHERE bis < ?";

    private final Datenbank datenbank;

    public MariaWerbung(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public List<Werbung> laufende(String art, Instant jetzt) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LAUFENDE)) {
            a.setString(1, art);
            a.setObject(2, utc(jetzt));
            List<Werbung> l = new ArrayList<>();
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    String entfernt = e.getString(12);
                    l.add(new Werbung(e.getLong(1), e.getString(2),
                            UUID.fromString(e.getString(3)), e.getString(4), e.getInt(5),
                            e.getInt(6), e.getInt(7), e.getString(8), zeit(e, 9), zeit(e, 10),
                            e.getLong(11), entfernt == null ? null : UUID.fromString(entfernt)));
                }
            }
            return List.copyOf(l);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Werbung nicht lesbar: " + art, fehler);
        }
    }

    @Override
    public Werbung lege(Werbung neu) {
        Instant von = milli(neu.von());
        Instant bis = milli(neu.bis());
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LEGE,
                Statement.RETURN_GENERATED_KEYS)) {
            a.setString(1, neu.art());
            a.setString(2, neu.spieler().toString());
            if (neu.welt() == null) {
                a.setNull(3, Types.VARCHAR);
            } else {
                a.setString(3, neu.welt());
            }
            a.setInt(4, neu.x());
            a.setInt(5, neu.y());
            a.setInt(6, neu.z());
            if (neu.text() == null) {
                a.setNull(7, Types.VARCHAR);
            } else {
                a.setString(7, neu.text());
            }
            a.setObject(8, utc(von));
            a.setObject(9, utc(bis));
            a.setLong(10, neu.bezahlt());
            a.executeUpdate();
            try (ResultSet k = a.getGeneratedKeys()) {
                if (!k.next()) {
                    throw new IllegalStateException("Werbung ohne id angelegt");
                }
                return new Werbung(k.getLong(1), neu.art(), neu.spieler(), neu.welt(), neu.x(),
                        neu.y(), neu.z(), neu.text(), von, bis, neu.bezahlt(), null);
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Werbung nicht anlegbar: " + neu.spieler(),
                    fehler);
        }
    }

    @Override
    public boolean verlaengere(Werbung alt, Instant neuBis, long neuBezahlt) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(VERLAENGERE)) {
            a.setObject(1, utc(milli(neuBis)));
            a.setLong(2, neuBezahlt);
            a.setLong(3, alt.id());
            a.setString(4, alt.spieler().toString());
            a.setObject(5, utc(milli(alt.bis())));
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Werbung nicht verlaengerbar: " + alt.id(),
                    fehler);
        }
    }

    @Override
    public boolean entferne(long id, String art, UUID team) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ENTFERNE)) {
            a.setString(1, team.toString());
            a.setLong(2, id);
            a.setString(3, art);
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Werbung nicht entfernbar: " + id, fehler);
        }
    }

    @Override
    public int raeumeAb(Instant vor) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(RAEUME_AB)) {
            a.setObject(1, utc(vor));
            return a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Werbung nicht abraeumbar", fehler);
        }
    }

    private static Instant milli(Instant t) {
        return t.truncatedTo(ChronoUnit.MILLIS);
    }

    private static LocalDateTime utc(Instant t) {
        return LocalDateTime.ofInstant(t, ZoneOffset.UTC);
    }

    private static Instant zeit(ResultSet e, int spalte) throws SQLException {
        return e.getObject(spalte, LocalDateTime.class).toInstant(ZoneOffset.UTC);
    }
}
