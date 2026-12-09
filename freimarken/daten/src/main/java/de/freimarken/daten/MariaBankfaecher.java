package de.freimarken.daten;

import de.freimarken.kern.Bankfach;
import de.freimarken.kern.Bankfachablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Bankfaecher in MariaDB [07.12.2026, C3] (Tabelle {@code bankfaecher}). KEIN
 * Zwischenspeicher: Jede Aenderung ist bedingt auf den gelesenen Stand und gehoert in
 * denselben Zug wie die Buchung dahinter. Zeiten in UTC, {@code bezahlt_bis} ist ein Tag.
 * Loeschen immer mit dem Besitzer in der Bedingung (die AUTO_INCREMENT-Nummer kommt nach
 * einem Neustart wieder).
 */
public final class MariaBankfaecher implements Bankfachablage {

    private static final String SPALTEN = "id, spieler, nr, groesse, plaetze, miete,"
            + " bezahlt_bis, ausfaelle, inhalt, version, gemietet_am, geraeumt_am";
    private static final String AKTIVE = "SELECT " + SPALTEN
            + " FROM bankfaecher WHERE geraeumt_am IS NULL ORDER BY id";
    private static final String VON = "SELECT " + SPALTEN
            + " FROM bankfaecher WHERE spieler = ? ORDER BY nr";
    private static final String LEGE = "INSERT INTO bankfaecher (spieler, nr, groesse,"
            + " plaetze, miete, bezahlt_bis, ausfaelle, inhalt, version, gemietet_am)"
            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, ?)";
    private static final String MIETE = "UPDATE bankfaecher SET bezahlt_bis = ?, ausfaelle = ?"
            + " WHERE id = ? AND spieler = ? AND bezahlt_bis = ? AND ausfaelle = ?"
            + " AND geraeumt_am IS NULL";
    private static final String RAEUME = "UPDATE bankfaecher SET inhalt = '',"
            + " version = version + 1, geraeumt_am = ? WHERE id = ? AND spieler = ?"
            + " AND version = ? AND geraeumt_am IS NULL";
    private static final String LOESCHE = "DELETE FROM bankfaecher WHERE id = ? AND spieler = ?"
            + " AND version = ? AND geraeumt_am IS NULL";
    private static final String VERGISS = "DELETE FROM bankfaecher WHERE id = ? AND spieler = ?"
            + " AND geraeumt_am IS NOT NULL";
    private static final String INHALT = "UPDATE bankfaecher SET inhalt = ?,"
            + " version = version + 1 WHERE id = ? AND spieler = ? AND version = ?"
            + " AND geraeumt_am IS NULL";
    private static final String RESTSCHULD = "SELECT betrag FROM bankfach_schuld"
            + " WHERE spieler = ?";
    private static final String MEHRE = "INSERT INTO bankfach_schuld (spieler, betrag)"
            + " VALUES (?, ?) ON DUPLICATE KEY UPDATE betrag = betrag + VALUES(betrag)";
    private static final String TILGE = "DELETE FROM bankfach_schuld WHERE spieler = ?"
            + " AND betrag = ?";

    private final Datenbank datenbank;

    public MariaBankfaecher(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public List<Bankfach> aktive() {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(AKTIVE)) {
            return lies(a);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Bankfaecher nicht lesbar", fehler);
        }
    }

    @Override
    public List<Bankfach> vonSpieler(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler keine Faecher");
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(VON)) {
            a.setString(1, spieler.toString());
            return lies(a);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Bankfaecher nicht lesbar: " + spieler, fehler);
        }
    }

    @Override
    public Optional<Bankfach> lege(Bankfach neu) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LEGE,
                Statement.RETURN_GENERATED_KEYS)) {
            a.setString(1, neu.spieler().toString());
            a.setInt(2, neu.nr());
            a.setString(3, neu.groesse());
            a.setInt(4, neu.plaetze());
            a.setLong(5, neu.miete());
            a.setObject(6, neu.bezahltBis());
            a.setInt(7, neu.ausfaelle());
            a.setString(8, neu.inhalt());
            a.setObject(9, utc(neu.gemietetAm()));
            a.executeUpdate();
            try (ResultSet k = a.getGeneratedKeys()) {
                if (!k.next()) {
                    throw new IllegalStateException("Bankfach ohne id angelegt");
                }
                return Optional.of(new Bankfach(k.getLong(1), neu.spieler(), neu.nr(),
                        neu.groesse(), neu.plaetze(), neu.miete(), neu.bezahltBis(),
                        neu.ausfaelle(), neu.inhalt(), 0L, neu.gemietetAm(), null));
            }
        } catch (SQLIntegrityConstraintViolationException belegt) {
            return Optional.empty();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Bankfach nicht anlegbar: " + neu.spieler(),
                    fehler);
        }
    }

    @Override
    public boolean setzeMiete(Bankfach alt, LocalDate bezahltBis, int ausfaelle) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(MIETE)) {
            a.setObject(1, bezahltBis);
            a.setInt(2, ausfaelle);
            a.setLong(3, alt.id());
            a.setString(4, alt.spieler().toString());
            a.setObject(5, alt.bezahltBis());
            a.setInt(6, alt.ausfaelle());
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Bankfachmiete nicht schreibbar: " + alt.id(),
                    fehler);
        }
    }

    @Override
    public boolean raeume(Bankfach alt, Instant am) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(RAEUME)) {
            a.setObject(1, utc(am));
            a.setLong(2, alt.id());
            a.setString(3, alt.spieler().toString());
            a.setLong(4, alt.version());
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Bankfach nicht raeumbar: " + alt.id(), fehler);
        }
    }

    @Override
    public boolean loesche(Bankfach alt) {
        return loesche(LOESCHE, alt, true);
    }

    @Override
    public boolean vergiss(Bankfach geraeumt) {
        return loesche(VERGISS, geraeumt, false);
    }

    /**
     * Die Antwort traegt nur Inhalt und Version neu - die uebrigen Spalten sind die von
     * {@code alt}. Das Fenster liest daraus nur id, Besitzer, Version und Inhalt.
     */
    @Override
    public Optional<Bankfach> schreibeInhalt(Bankfach alt, String inhalt) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(INHALT)) {
            a.setString(1, inhalt == null ? "" : inhalt);
            a.setLong(2, alt.id());
            a.setString(3, alt.spieler().toString());
            a.setLong(4, alt.version());
            if (a.executeUpdate() != 1) {
                return Optional.empty();
            }
            return Optional.of(new Bankfach(alt.id(), alt.spieler(), alt.nr(), alt.groesse(),
                    alt.plaetze(), alt.miete(), alt.bezahltBis(), alt.ausfaelle(), inhalt,
                    alt.version() + 1L, alt.gemietetAm(), null));
        } catch (SQLException fehler) {
            throw new IllegalStateException("Bankfachinhalt nicht schreibbar: " + alt.id(),
                    fehler);
        }
    }

    @Override
    public long restschuld(UUID spieler) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(RESTSCHULD)) {
            a.setString(1, spieler.toString());
            try (ResultSet e = a.executeQuery()) {
                return e.next() ? e.getLong(1) : 0L;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Bankfach-Restschuld nicht lesbar: " + spieler,
                    fehler);
        }
    }

    @Override
    public void mehreRestschuld(UUID spieler, long betrag) {
        if (betrag < 0L) {
            throw new IllegalArgumentException("Restschuld nie negativ: " + betrag);
        }
        if (betrag == 0L) {
            return;
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(MEHRE)) {
            a.setString(1, spieler.toString());
            a.setLong(2, betrag);
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Bankfach-Restschuld nicht schreibbar: " + spieler,
                    fehler);
        }
    }

    @Override
    public boolean tilgeRestschuld(UUID spieler, long gelesen) {
        if (gelesen <= 0L) {
            return false;
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(TILGE)) {
            a.setString(1, spieler.toString());
            a.setLong(2, gelesen);
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Bankfach-Restschuld nicht tilgbar: " + spieler,
                    fehler);
        }
    }

    private boolean loesche(String sql, Bankfach f, boolean mitVersion) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(sql)) {
            a.setLong(1, f.id());
            a.setString(2, f.spieler().toString());
            if (mitVersion) {
                a.setLong(3, f.version());
            }
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Bankfach nicht loeschbar: " + f.id(), fehler);
        }
    }

    private static LocalDateTime utc(Instant t) {
        return LocalDateTime.ofInstant(t, ZoneOffset.UTC);
    }

    private static List<Bankfach> lies(PreparedStatement a) throws SQLException {
        List<Bankfach> l = new ArrayList<>();
        try (ResultSet e = a.executeQuery()) {
            while (e.next()) {
                LocalDateTime geraeumt = e.getObject(12, LocalDateTime.class);
                l.add(new Bankfach(e.getLong(1), UUID.fromString(e.getString(2)), e.getInt(3),
                        e.getString(4), e.getInt(5), e.getLong(6),
                        e.getObject(7, LocalDate.class), e.getInt(8), e.getString(9),
                        e.getLong(10), e.getObject(11, LocalDateTime.class)
                                .toInstant(ZoneOffset.UTC),
                        geraeumt == null ? null : geraeumt.toInstant(ZoneOffset.UTC)));
            }
        }
        return List.copyOf(l);
    }
}
