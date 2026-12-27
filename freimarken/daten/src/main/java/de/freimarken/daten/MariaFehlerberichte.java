package de.freimarken.daten;

import de.freimarken.kern.Fehlerablage;
import de.freimarken.kern.Fehlerbericht;
import de.freimarken.kern.Fehlerstand;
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
 * Die Fehlerberichte in {@code fehlerberichte} [27.12.2026, Schema 129]. Schreiber ist allein
 * das Plugin; der Manager liest die Tabelle und schickt Stand und Antwort ueber die Konsole.
 * Nur im Hauptfaden, wie {@link MariaMeldungen}. Zeiten in UTC.
 */
public final class MariaFehlerberichte implements Fehlerablage {

    private static final String SPALTEN = "nummer, melder, text, welt, x, y, z, umgebung,"
            + " gemeldet_am, stand, antwort, gelesen";
    private static final String LEGEN = "INSERT INTO fehlerberichte (melder, text, welt, x, y,"
            + " z, umgebung, gemeldet_am, stand, antwort, gelesen)"
            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'OFFEN', '', 1)";
    private static final String OFFENE_VON = "SELECT COUNT(*) FROM fehlerberichte"
            + " WHERE melder = ? AND stand IN ('OFFEN', 'IN_ARBEIT')";
    private static final String LETZTER_VON = "SELECT MAX(gemeldet_am) FROM fehlerberichte"
            + " WHERE melder = ?";
    private static final String VON_SPIELER = "SELECT " + SPALTEN + " FROM fehlerberichte"
            + " WHERE melder = ? ORDER BY nummer DESC LIMIT ?";
    private static final String UNGELESEN = "SELECT " + SPALTEN + " FROM fehlerberichte"
            + " WHERE melder = ? AND gelesen = 0 ORDER BY nummer";
    private static final String SETZEN = "UPDATE fehlerberichte SET stand = ?, antwort = ?,"
            + " gelesen = ?, geaendert_am = ? WHERE nummer = ? AND melder = ?";
    private static final String GIBT_ES = "SELECT COUNT(*) FROM fehlerberichte WHERE nummer = ?"
            + " AND melder = ?";
    private static final String VERMERKEN = "UPDATE fehlerberichte SET gelesen = 1"
            + " WHERE nummer = ? AND melder = ? AND stand = ? AND antwort = ?";

    private final Datenbank datenbank;

    public MariaFehlerberichte(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    private static LocalDateTime utc(Instant zeit) {
        return LocalDateTime.ofInstant(zeit, ZoneOffset.UTC);
    }

    @Override
    public Fehlerbericht lege(UUID melder, String text, String welt, int x, int y, int z,
                              String umgebung, Instant jetzt) {
        // Der Datensatz prueft vor dem Schreiben; die 1 ersetzt gleich die Datenbank.
        Fehlerbericht neu = new Fehlerbericht(1L, melder, text, welt, x, y, z, umgebung, jetzt,
                Fehlerstand.OFFEN, "", true);
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LEGEN,
                Statement.RETURN_GENERATED_KEYS)) {
            a.setString(1, melder.toString());
            a.setString(2, neu.text());
            a.setString(3, neu.welt());
            a.setInt(4, x);
            a.setInt(5, y);
            a.setInt(6, z);
            a.setString(7, neu.umgebung());
            a.setObject(8, utc(jetzt));
            a.executeUpdate();
            try (ResultSet schluessel = a.getGeneratedKeys()) {
                if (!schluessel.next()) {
                    throw new IllegalStateException("Der Fehlerbericht hat keine Nummer");
                }
                return new Fehlerbericht(schluessel.getLong(1), melder, neu.text(), neu.welt(),
                        x, y, z, neu.umgebung(), jetzt, Fehlerstand.OFFEN, "", true);
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Fehlerbericht nicht schreibbar", fehler);
        }
    }

    @Override
    public int offeneVon(UUID melder) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(OFFENE_VON)) {
            a.setString(1, melder.toString());
            try (ResultSet e = a.executeQuery()) {
                e.next();
                return e.getInt(1);
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Fehlerberichte nicht zaehlbar", fehler);
        }
    }

    @Override
    public Optional<Instant> letzterVon(UUID melder) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LETZTER_VON)) {
            a.setString(1, melder.toString());
            try (ResultSet e = a.executeQuery()) {
                // MAX ueber nichts gibt eine Zeile mit NULL.
                e.next();
                return Optional.ofNullable(e.getObject(1, LocalDateTime.class))
                        .map(zeit -> zeit.toInstant(ZoneOffset.UTC));
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Letzter Fehlerbericht nicht lesbar", fehler);
        }
    }

    @Override
    public List<Fehlerbericht> vonSpieler(UUID melder, int hoechstens) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(VON_SPIELER)) {
            a.setString(1, melder.toString());
            a.setInt(2, hoechstens);
            return alle(a);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Fehlerberichte nicht lesbar", fehler);
        }
    }

    @Override
    public List<Fehlerbericht> ungelesen(UUID melder) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(UNGELESEN)) {
            a.setString(1, melder.toString());
            return alle(a);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Fehlerberichte nicht lesbar", fehler);
        }
    }

    @Override
    public boolean setze(long nummer, UUID melder, Fehlerstand stand, String antwort,
                         boolean gelesen, Instant jetzt) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(SETZEN)) {
            a.setString(1, stand.name());
            a.setString(2, antwort);
            a.setBoolean(3, gelesen);
            a.setObject(4, utc(jetzt));
            a.setLong(5, nummer);
            a.setString(6, melder.toString());
            if (a.executeUpdate() > 0) {
                return true;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Fehlerbericht nicht schreibbar", fehler);
        }
        // Je nach Einstellung des Treibers zaehlt eine unveraenderte Zeile nicht.
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(GIBT_ES)) {
            a.setLong(1, nummer);
            a.setString(2, melder.toString());
            try (ResultSet e = a.executeQuery()) {
                e.next();
                return e.getInt(1) > 0;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Fehlerbericht nicht lesbar", fehler);
        }
    }

    @Override
    public void vermerkeGelesen(Fehlerbericht gelesen) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(VERMERKEN)) {
            a.setLong(1, gelesen.nummer());
            a.setString(2, gelesen.melder().toString());
            a.setString(3, gelesen.stand().name());
            a.setString(4, gelesen.antwort());
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Fehlerbericht nicht vermerkbar", fehler);
        }
    }

    private static List<Fehlerbericht> alle(PreparedStatement anfrage) throws SQLException {
        List<Fehlerbericht> liste = new ArrayList<>();
        try (ResultSet e = anfrage.executeQuery()) {
            while (e.next()) {
                liste.add(new Fehlerbericht(e.getLong("nummer"),
                        UUID.fromString(e.getString("melder")), e.getString("text"),
                        e.getString("welt"), e.getInt("x"), e.getInt("y"), e.getInt("z"),
                        e.getString("umgebung"),
                        e.getObject("gemeldet_am", LocalDateTime.class)
                                .toInstant(ZoneOffset.UTC),
                        Fehlerstand.valueOf(e.getString("stand")), e.getString("antwort"),
                        e.getBoolean("gelesen")));
            }
        }
        return List.copyOf(liste);
    }
}
