package de.freimarken.daten;

import de.freimarken.kern.Haus;
import de.freimarken.kern.Rueckbauablage;
import de.freimarken.kern.Rueckbaueintrag;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

/**
 * Das Rueckbau-Journal in MariaDB [09.12.2026, B8] (Tabelle {@code haus_rueckbau}). Der
 * Primaerschluessel (haus, x, y, z) ist der Riegel "nur beim ersten Mal": ein zweites
 * Merken scheitert am Schluessel und aendert nichts. Ein schlichtes INSERT und kein
 * INSERT IGNORE - das schluckte auch ein Abschneiden. Zeiten in UTC (Muster
 * {@link MariaPferde}).
 */
public final class MariaRueckbau implements Rueckbauablage {

    private static final String SPALTEN = "haus, x, y, z, ursprung, gemerkt_am, mieter";
    private static final String MERKEN = "INSERT INTO haus_rueckbau (" + SPALTEN + ")"
            + " VALUES (?, ?, ?, ?, ?, ?, ?)";
    private static final String VON_HAUS = "SELECT " + SPALTEN + " FROM haus_rueckbau"
            + " WHERE haus = ? ORDER BY y, x, z";
    private static final String ALLE = "SELECT " + SPALTEN + " FROM haus_rueckbau"
            + " ORDER BY haus, y, x, z";
    private static final String VERGESSEN = "DELETE FROM haus_rueckbau"
            + " WHERE haus = ? AND x = ? AND y = ? AND z = ?";

    /**
     * Woher merke und vergiss ihre Verbindung holen [09.12.2026, F12, last-0]. Sie laufen im
     * Schreibfaden des Journals und duerfen nie die gemeinsame Verbindung nehmen, die der
     * Hauptfaden zeitweise auf autoCommit=false stellt.
     */
    @FunctionalInterface
    public interface Schreibquelle {
        Connection verbindung() throws SQLException;
    }

    private final Datenbank datenbank;
    private final Schreibquelle schreibquelle;

    /** Der Betrieb: geschrieben wird ueber {@link Datenbank#schreibverbindung()}. */
    public MariaRueckbau(Datenbank datenbank) {
        this(datenbank, datenbank == null ? null : datenbank::schreibverbindung);
    }

    /**
     * Mit eigener Schreibquelle; {@link #alle()} und {@link #vonHaus} lesen weiter ueber die
     * gemeinsame Verbindung (beim Start im Hauptfaden).
     */
    public MariaRueckbau(Datenbank datenbank, Schreibquelle schreibquelle) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        if (schreibquelle == null) {
            throw new IllegalArgumentException("Ohne Schreibquelle gibt es keine Ablage");
        }
        this.datenbank = datenbank;
        this.schreibquelle = schreibquelle;
    }

    private PreparedStatement anfrage(String sql) throws SQLException {
        return datenbank.verbindung().prepareStatement(sql);
    }

    private PreparedStatement schreibanfrage(String sql) throws SQLException {
        return schreibquelle.verbindung().prepareStatement(sql);
    }

    @Override
    public boolean merke(Rueckbaueintrag eintrag) {
        if (eintrag == null) {
            throw new IllegalArgumentException("Ohne Eintrag gibt es nichts zu merken");
        }
        try (PreparedStatement a = schreibanfrage(MERKEN)) {
            a.setString(1, eintrag.haus());
            a.setInt(2, eintrag.ort().x());
            a.setInt(3, eintrag.ort().y());
            a.setInt(4, eintrag.ort().z());
            a.setString(5, eintrag.ursprung());
            a.setObject(6, LocalDateTime.ofInstant(eintrag.gemerktAm(), ZoneOffset.UTC));
            // Der Mieter [B9]: als Text wie in haus_hinweise; null bleibt NULL.
            a.setString(7, eintrag.mieter() == null ? null : eintrag.mieter().toString());
            return a.executeUpdate() == 1;
        } catch (SQLIntegrityConstraintViolationException schonDa) {
            return false;
        } catch (SQLException fehler) {
            if (fehler.getSQLState() != null && fehler.getSQLState().startsWith("23")) {
                return false;
            }
            throw new IllegalStateException("Rueckbau-Journal nicht schreibbar: "
                    + eintrag.haus(), fehler);
        }
    }

    @Override
    public List<Rueckbaueintrag> vonHaus(String haus) {
        if (haus == null || haus.isBlank()
                || haus.length() > Rueckbaueintrag.HOECHSTE_HAUSLAENGE) {
            throw new IllegalArgumentException("Hausschluessel fehlt oder ist zu lang");
        }
        try (PreparedStatement a = anfrage(VON_HAUS)) {
            a.setString(1, haus);
            return lies(a);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Rueckbau-Journal nicht lesbar: " + haus, fehler);
        }
    }

    @Override
    public List<Rueckbaueintrag> alle() {
        try (PreparedStatement a = anfrage(ALLE)) {
            return lies(a);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Rueckbau-Journal nicht lesbar", fehler);
        }
    }

    @Override
    public boolean vergiss(String haus, Haus.Punkt ort) {
        if (haus == null || haus.isBlank()
                || haus.length() > Rueckbaueintrag.HOECHSTE_HAUSLAENGE) {
            throw new IllegalArgumentException("Hausschluessel fehlt oder ist zu lang");
        }
        if (ort == null) {
            throw new IllegalArgumentException("Ohne Ort gibt es nichts zu vergessen");
        }
        try (PreparedStatement a = schreibanfrage(VERGESSEN)) {
            a.setString(1, haus);
            a.setInt(2, ort.x());
            a.setInt(3, ort.y());
            a.setInt(4, ort.z());
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Rueckbau-Journal nicht schreibbar: " + haus,
                    fehler);
        }
    }

    private static List<Rueckbaueintrag> lies(PreparedStatement a) throws SQLException {
        List<Rueckbaueintrag> liste = new ArrayList<>();
        try (ResultSet e = a.executeQuery()) {
            while (e.next()) {
                liste.add(new Rueckbaueintrag(e.getString(1),
                        new Haus.Punkt(e.getInt(2), e.getInt(3), e.getInt(4)),
                        e.getString(5),
                        e.getObject(6, LocalDateTime.class).toInstant(ZoneOffset.UTC),
                        e.getString(7) == null ? null
                                : java.util.UUID.fromString(e.getString(7))));
            }
        }
        return List.copyOf(liste);
    }
}
