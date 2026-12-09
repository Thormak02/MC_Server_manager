package de.freimarken.daten;

import de.freimarken.kern.Pferdeablage;
import de.freimarken.kern.Pferdestand;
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
 * Die Pferde in MariaDB [08.12.2026, C3] (Tabelle {@code pferde}). KEIN Zwischenspeicher:
 * Die Zeile ist der Riegel gegen einen Doppelkauf und gehoert in denselben Zug wie die
 * Abbuchung. Zeiten in UTC.
 */
public final class MariaPferde implements Pferdeablage {

    private static final String SPALTEN = "name, umbenannt, fell, abzeichen, tempo, sprung,"
            + " leben, ruestung, zustand, verletzt_am, gekauft_am, geaendert_am";
    private static final String LESEN = "SELECT " + SPALTEN + " FROM pferde WHERE spieler = ?";
    private static final String ANLEGEN = "INSERT INTO pferde (" + SPALTEN + ", spieler)"
            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
    private static final String ERSETZEN = "UPDATE pferde SET name = ?, umbenannt = ?,"
            + " fell = ?, abzeichen = ?, tempo = ?, sprung = ?, leben = ?, ruestung = ?,"
            + " zustand = ?, verletzt_am = ?, gekauft_am = ?, geaendert_am = ?"
            + " WHERE spieler = ? AND geaendert_am = ?";

    private final Datenbank datenbank;

    public MariaPferde(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    private PreparedStatement anfrage(String sql) throws SQLException {
        return datenbank.verbindung().prepareStatement(sql);
    }

    private static LocalDateTime utc(Instant zeit) {
        return LocalDateTime.ofInstant(zeit, ZoneOffset.UTC);
    }

    private static Instant zeit(ResultSet e, int spalte) throws SQLException {
        LocalDateTime wert = e.getObject(spalte, LocalDateTime.class);
        return wert == null ? null : wert.toInstant(ZoneOffset.UTC);
    }

    @Override
    public Optional<Pferdestand> stand(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler kein Pferd");
        }
        try (PreparedStatement a = anfrage(LESEN)) {
            a.setString(1, spieler.toString());
            try (ResultSet e = a.executeQuery()) {
                if (!e.next()) {
                    return Optional.empty();
                }
                return Optional.of(new Pferdestand(spieler, e.getString(1), e.getInt(2),
                        e.getString(3), e.getString(4), e.getInt(5), e.getInt(6), e.getInt(7),
                        e.getString(8), e.getString(9), zeit(e, 10), zeit(e, 11),
                        zeit(e, 12)));
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Pferd nicht lesbar: " + spieler, fehler);
        }
    }

    /** Die zwoelf Spalten in der Reihenfolge von {@link #SPALTEN}. */
    private static void setzeSpalten(PreparedStatement a, Pferdestand p) throws SQLException {
        a.setString(1, p.name());
        a.setInt(2, p.umbenannt());
        a.setString(3, p.fell());
        a.setString(4, p.abzeichen());
        a.setInt(5, p.tempo());
        a.setInt(6, p.sprung());
        a.setInt(7, p.leben());
        a.setString(8, p.ruestung());
        a.setString(9, p.zustand());
        if (p.verletztAm() == null) {
            a.setNull(10, Types.TIMESTAMP);
        } else {
            a.setObject(10, utc(p.verletztAm()));
        }
        a.setObject(11, utc(p.gekauftAm()));
        a.setObject(12, utc(p.geaendertAm()));
    }

    @Override
    public boolean lege(Pferdestand neu) {
        try (PreparedStatement a = anfrage(ANLEGEN)) {
            setzeSpalten(a, neu);
            a.setString(13, neu.spieler().toString());
            return a.executeUpdate() == 1;
        } catch (SQLIntegrityConstraintViolationException schonDa) {
            return false;
        } catch (SQLException fehler) {
            if (fehler.getSQLState() != null && fehler.getSQLState().startsWith("23")) {
                return false;
            }
            throw new IllegalStateException("Pferd nicht anlegbar: " + neu.spieler(), fehler);
        }
    }

    @Override
    public boolean ersetze(Pferdestand alt, Pferdestand neu) {
        if (!alt.spieler().equals(neu.spieler())) {
            throw new IllegalArgumentException("Ersetzen nur fuer denselben Spieler");
        }
        try (PreparedStatement a = anfrage(ERSETZEN)) {
            setzeSpalten(a, neu);
            a.setString(13, neu.spieler().toString());
            a.setObject(14, utc(alt.geaendertAm()));
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Pferd nicht schreibbar: " + neu.spieler(), fehler);
        }
    }
}
