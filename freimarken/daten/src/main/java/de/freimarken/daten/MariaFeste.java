package de.freimarken.daten;

import de.freimarken.kern.Festablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Stadtfeste in MariaDB [09.12.2026, E17, S7] (Tabelle {@code stadtfeste}). KEIN
 * Zwischenspeicher: Die Zeile gehoert in denselben Zug wie die Abbuchung. Ein Wechsel des
 * Zustands nennt id UND alten Zustand. Zeiten in UTC.
 */
public final class MariaFeste implements Festablage {

    private static final String SPALTEN = "id, kasse, stadt, paket, preis, welt, x, y, z,"
            + " beginn, ende, zustand";
    private static final String ANLEGEN = "INSERT INTO stadtfeste (kasse, stadt, paket,"
            + " preis, welt, x, y, z, beginn, ende, zustand)"
            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
    private static final String LESEN = "SELECT " + SPALTEN + " FROM stadtfeste WHERE id = ?";
    private static final String FENSTER = "SELECT " + SPALTEN + " FROM stadtfeste"
            + " WHERE zustand <> ? AND ende > ? AND beginn < ? ORDER BY beginn, id";
    private static final String OFFENE = "SELECT " + SPALTEN + " FROM stadtfeste"
            + " WHERE zustand IN (?, ?) ORDER BY beginn, id";
    private static final String ZUSTAND = "UPDATE stadtfeste SET zustand = ?"
            + " WHERE id = ? AND zustand = ?";
    /** [Abschluss 34] Nur beim ersten Mal: 0 -> 1. */
    private static final String HINWEIS_MERKEN = "UPDATE stadtfeste SET besitzer_hinweis = 1"
            + " WHERE id = ? AND besitzer_hinweis = 0";
    private static final String HINWEISE = "SELECT " + SPALTEN + " FROM stadtfeste"
            + " WHERE besitzer_hinweis = 1 AND zustand <> ? ORDER BY beginn, id";
    /** Nur mit Nummer UND Kasse, nur von wartend: 1 -> 2. */
    private static final String HINWEIS_GELESEN = "UPDATE stadtfeste SET besitzer_hinweis = 2"
            + " WHERE id = ? AND kasse = ? AND besitzer_hinweis = 1";

    private final Datenbank datenbank;

    public MariaFeste(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    private static LocalDateTime utc(Instant zeit) {
        return LocalDateTime.ofInstant(zeit, ZoneOffset.UTC);
    }

    private static Instant zeit(ResultSet e, String spalte) throws SQLException {
        return e.getObject(spalte, LocalDateTime.class).toInstant(ZoneOffset.UTC);
    }

    private static Fest fest(ResultSet e) throws SQLException {
        return new Fest(e.getLong("id"), UUID.fromString(e.getString("kasse")),
                e.getString("stadt"), e.getString("paket"), e.getLong("preis"),
                e.getString("welt"), e.getInt("x"), e.getInt("y"), e.getInt("z"),
                zeit(e, "beginn"), zeit(e, "ende"), e.getString("zustand"));
    }

    private List<Fest> liste(PreparedStatement a) throws SQLException {
        List<Fest> liste = new ArrayList<>();
        try (ResultSet e = a.executeQuery()) {
            while (e.next()) {
                liste.add(fest(e));
            }
        }
        return List.copyOf(liste);
    }

    @Override
    public long lege(UUID kasse, String stadt, String paket, long preis, String welt, int x,
                     int y, int z, Instant beginn, Instant ende) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ANLEGEN,
                Statement.RETURN_GENERATED_KEYS)) {
            a.setString(1, kasse.toString());
            a.setString(2, stadt);
            a.setString(3, paket);
            a.setLong(4, preis);
            a.setString(5, welt);
            a.setInt(6, x);
            a.setInt(7, y);
            a.setInt(8, z);
            a.setObject(9, utc(beginn));
            a.setObject(10, utc(ende));
            a.setString(11, GEPLANT);
            a.executeUpdate();
            try (ResultSet schluessel = a.getGeneratedKeys()) {
                if (!schluessel.next()) {
                    throw new IllegalStateException("Stadtfest ohne Nummer: " + kasse);
                }
                return schluessel.getLong(1);
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Stadtfest nicht anlegbar: " + kasse, fehler);
        }
    }

    @Override
    public Optional<Fest> lies(long id) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LESEN)) {
            a.setLong(1, id);
            List<Fest> eins = liste(a);
            return eins.isEmpty() ? Optional.empty() : Optional.of(eins.get(0));
        } catch (SQLException fehler) {
            throw new IllegalStateException("Stadtfest nicht lesbar: " + id, fehler);
        }
    }

    @Override
    public List<Fest> imFenster(Instant von, Instant bis) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(FENSTER)) {
            a.setString(1, ABGESAGT);
            a.setObject(2, utc(von));
            a.setObject(3, utc(bis));
            return liste(a);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Stadtfeste nicht lesbar", fehler);
        }
    }

    @Override
    public List<Fest> offene() {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(OFFENE)) {
            a.setString(1, GEPLANT);
            a.setString(2, LAEUFT);
            return liste(a);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Stadtfeste nicht lesbar", fehler);
        }
    }

    @Override
    public boolean setzeZustand(long id, String vorher, String nachher) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ZUSTAND)) {
            a.setString(1, nachher);
            a.setLong(2, id);
            a.setString(3, vorher);
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Stadtfest nicht aenderbar: " + id, fehler);
        }
    }

    @Override
    public boolean merkeBesitzerhinweis(long id) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(HINWEIS_MERKEN)) {
            a.setLong(1, id);
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Besitzerhinweis nicht merkbar: " + id, fehler);
        }
    }

    @Override
    public List<Fest> besitzerhinweise() {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(HINWEISE)) {
            a.setString(1, ABGESAGT);
            return liste(a);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Besitzerhinweise nicht lesbar", fehler);
        }
    }

    @Override
    public boolean besitzerhinweisGelesen(long id, UUID kasse) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(HINWEIS_GELESEN)) {
            a.setLong(1, id);
            a.setString(2, kasse.toString());
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Besitzerhinweis nicht vermerkbar: " + id, fehler);
        }
    }
}
