package de.freimarken.daten;

import de.freimarken.kern.Heimatablage;
import de.freimarken.kern.Heimatwerte;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Heimatpunkte, eigene Warps und gekaufte Plaetze in MariaDB [07.12.2026, E1] (Tabellen
 * {@code heimat_punkte}, {@code heimat_plaetze}). KEIN Zwischenspeicher: Der Platzzaehler
 * ist ein Riegel und gehoert in denselben Zug wie die Abbuchung. Zeiten in UTC.
 */
public final class MariaHeimat implements Heimatablage {

    private static final String PUNKTE =
            "SELECT name, welt, x, y, z, yaw, pitch, gesetzt_am FROM heimat_punkte"
                    + " WHERE besitzer = ? AND art = ? ORDER BY gesetzt_am, name";
    // Ein gleichnamiger Punkt wird versetzt und BEHAELT seine Zeit - sonst rueckte er in
    // der Reihenfolge nach hinten und ruhte womoeglich.
    private static final String SETZEN =
            "INSERT INTO heimat_punkte (besitzer, art, name, welt, x, y, z, yaw, pitch,"
                    + " gesetzt_am) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                    + " ON DUPLICATE KEY UPDATE welt = VALUES(welt), x = VALUES(x),"
                    + " y = VALUES(y), z = VALUES(z), yaw = VALUES(yaw),"
                    + " pitch = VALUES(pitch)";
    private static final String ENTFERNEN =
            "DELETE FROM heimat_punkte WHERE besitzer = ? AND art = ? AND name = ?";
    private static final String GEKAUFT =
            "SELECT gekauft FROM heimat_plaetze WHERE besitzer = ? AND art = ?";
    private static final String ERSTER_KAUF =
            "INSERT IGNORE INTO heimat_plaetze (besitzer, art, gekauft) VALUES (?, ?, 1)";
    private static final String WEITERER_KAUF =
            "UPDATE heimat_plaetze SET gekauft = gekauft + 1"
                    + " WHERE besitzer = ? AND art = ? AND gekauft = ?";

    private final Datenbank datenbank;

    public MariaHeimat(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    private PreparedStatement anfrage(String sql) throws SQLException {
        return datenbank.verbindung().prepareStatement(sql);
    }

    private static void pruefe(UUID besitzer, Heimatwerte.Art art) {
        if (besitzer == null || art == null) {
            throw new IllegalArgumentException("Besitzer und Art sind Pflicht");
        }
    }

    @Override
    public List<Punkt> punkte(UUID besitzer, Heimatwerte.Art art) {
        pruefe(besitzer, art);
        try (PreparedStatement a = anfrage(PUNKTE)) {
            a.setString(1, besitzer.toString());
            a.setString(2, art.name());
            List<Punkt> liste = new ArrayList<>();
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    LocalDateTime zeit = e.getObject(8, LocalDateTime.class);
                    liste.add(new Punkt(besitzer, art, e.getString(1), e.getString(2),
                            e.getDouble(3), e.getDouble(4), e.getDouble(5), e.getFloat(6),
                            e.getFloat(7), zeit.toInstant(ZoneOffset.UTC)));
                }
            }
            return List.copyOf(liste);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Heimatpunkte nicht lesbar: " + besitzer, fehler);
        }
    }

    @Override
    public void setze(Punkt punkt) {
        if (punkt == null) {
            throw new IllegalArgumentException("Ohne Punkt nichts zu setzen");
        }
        try (PreparedStatement a = anfrage(SETZEN)) {
            a.setString(1, punkt.besitzer().toString());
            a.setString(2, punkt.art().name());
            a.setString(3, punkt.name());
            a.setString(4, punkt.welt());
            a.setDouble(5, punkt.x());
            a.setDouble(6, punkt.y());
            a.setDouble(7, punkt.z());
            a.setFloat(8, punkt.yaw());
            a.setFloat(9, punkt.pitch());
            a.setObject(10, LocalDateTime.ofInstant(punkt.gesetzt(), ZoneOffset.UTC));
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Heimatpunkt nicht schreibbar: "
                    + punkt.besitzer(), fehler);
        }
    }

    @Override
    public boolean entferne(UUID besitzer, Heimatwerte.Art art, String name) {
        pruefe(besitzer, art);
        try (PreparedStatement a = anfrage(ENTFERNEN)) {
            a.setString(1, besitzer.toString());
            a.setString(2, art.name());
            a.setString(3, name == null ? "" : name);
            return a.executeUpdate() > 0;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Heimatpunkt nicht entfernbar: " + besitzer,
                    fehler);
        }
    }

    @Override
    public int gekauft(UUID besitzer, Heimatwerte.Art art) {
        pruefe(besitzer, art);
        try (PreparedStatement a = anfrage(GEKAUFT)) {
            a.setString(1, besitzer.toString());
            a.setString(2, art.name());
            try (ResultSet e = a.executeQuery()) {
                return e.next() ? e.getInt(1) : 0;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Heimatplaetze nicht lesbar: " + besitzer, fehler);
        }
    }

    @Override
    public boolean erhoeheGekauft(UUID besitzer, Heimatwerte.Art art, int bisher) {
        pruefe(besitzer, art);
        if (bisher < 0) {
            throw new IllegalArgumentException("Ein Zaehler ist nie negativ: " + bisher);
        }
        // Beide Wege antworten mit der ZEILENZAHL: Stand der Zaehler nicht mehr auf
        // bisher (oder war die erste Zeile schon da), aendert sich nichts.
        try (PreparedStatement a = anfrage(bisher == 0 ? ERSTER_KAUF : WEITERER_KAUF)) {
            a.setString(1, besitzer.toString());
            a.setString(2, art.name());
            if (bisher != 0) {
                a.setInt(3, bisher);
            }
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Heimatplaetze nicht schreibbar: " + besitzer,
                    fehler);
        }
    }
}
