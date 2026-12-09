package de.freimarken.daten;

import de.freimarken.kern.Werkzeugablage;
import de.freimarken.kern.Werkzeugart;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Spezialwerkzeuge in MariaDB [08.12.2026, E3, J5a]. Der Kauf ist ein INSERT IGNORE (der
 * eindeutige Schluessel Besitzer+Art ist der Riegel), danach wird die Nummer ueber Besitzer
 * und Art gelesen - auf DERSELBEN Verbindung, also im Zug. Jede Aenderung nennt den
 * Besitzer bzw. die Generation in der Bedingung.
 */
public final class MariaWerkzeuge implements Werkzeugablage {

    private static final String SPALTEN = "nummer, besitzer, art, generation, abnutzung";
    private static final String VON = "SELECT " + SPALTEN + " FROM werkzeuge WHERE besitzer = ?"
            + " ORDER BY nummer";
    private static final String NUMMER = "SELECT " + SPALTEN + " FROM werkzeuge"
            + " WHERE nummer = ?";
    private static final String LEGE = "INSERT IGNORE INTO werkzeuge (besitzer, art,"
            + " generation, abnutzung, gekauft_am, geaendert_am) VALUES (?, ?, 1, 0, ?, ?)";
    private static final String NUMMER_VON = "SELECT nummer FROM werkzeuge"
            + " WHERE besitzer = ? AND art = ?";
    private static final String ERSETZE = "UPDATE werkzeuge SET generation = generation + 1,"
            + " geaendert_am = ? WHERE nummer = ? AND besitzer = ? AND generation = ?";
    private static final String REPARIERE = "UPDATE werkzeuge SET abnutzung = 0,"
            + " geaendert_am = ? WHERE nummer = ? AND besitzer = ? AND abnutzung = ?";
    private static final String NUTZE = "UPDATE werkzeuge SET abnutzung = LEAST(?,"
            + " abnutzung + ?), geaendert_am = ? WHERE nummer = ? AND besitzer = ?"
            + " AND generation = ? AND abnutzung < ?";

    private final Datenbank datenbank;

    public MariaWerkzeuge(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public List<Stueck> von(UUID besitzer) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(VON)) {
            a.setString(1, besitzer.toString());
            List<Stueck> liste = new ArrayList<>();
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    Stueck s = zeile(e);
                    if (s != null) {
                        liste.add(s);
                    }
                }
            }
            return List.copyOf(liste);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Spezialwerkzeuge nicht lesbar: " + besitzer,
                    fehler);
        }
    }

    @Override
    public Optional<Stueck> nummer(long nummer) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(NUMMER)) {
            a.setLong(1, nummer);
            try (ResultSet e = a.executeQuery()) {
                return e.next() ? Optional.ofNullable(zeile(e)) : Optional.empty();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Spezialwerkzeug nicht lesbar: " + nummer, fehler);
        }
    }

    /** Eine Zeile - eine Art, die das Programm nicht (mehr) kennt, ist keine. */
    private static Stueck zeile(ResultSet e) throws SQLException {
        Optional<Werkzeugart> art = Werkzeugart.von(e.getString(3));
        if (art.isEmpty()) {
            return null;
        }
        return new Stueck(e.getLong(1), UUID.fromString(e.getString(2)), art.get(),
                e.getInt(4), e.getInt(5));
    }

    @Override
    public long lege(UUID besitzer, Werkzeugart art, Instant am) {
        LocalDateTime zeit = LocalDateTime.ofInstant(am, ZoneOffset.UTC);
        try {
            try (PreparedStatement a = datenbank.verbindung().prepareStatement(LEGE)) {
                a.setString(1, besitzer.toString());
                a.setString(2, art.schluessel());
                a.setObject(3, zeit);
                a.setObject(4, zeit);
                if (a.executeUpdate() != 1) {
                    return -1L;
                }
            }
            try (PreparedStatement a = datenbank.verbindung().prepareStatement(NUMMER_VON)) {
                a.setString(1, besitzer.toString());
                a.setString(2, art.schluessel());
                try (ResultSet e = a.executeQuery()) {
                    if (!e.next()) {
                        throw new IllegalStateException("Spezialwerkzeug angelegt und nicht"
                                + " wiedergefunden: " + besitzer + " " + art.schluessel());
                    }
                    return e.getLong(1);
                }
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Spezialwerkzeug nicht schreibbar: " + besitzer,
                    fehler);
        }
    }

    @Override
    public boolean ersetze(long nummer, UUID besitzer, int bisher, Instant am) {
        return aendere(ERSETZE, nummer, besitzer, bisher, am);
    }

    @Override
    public boolean repariere(long nummer, UUID besitzer, int bisher, Instant am) {
        return aendere(REPARIERE, nummer, besitzer, bisher, am);
    }

    private boolean aendere(String sql, long nummer, UUID besitzer, int bisher, Instant am) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(sql)) {
            a.setObject(1, LocalDateTime.ofInstant(am, ZoneOffset.UTC));
            a.setLong(2, nummer);
            a.setString(3, besitzer.toString());
            a.setInt(4, bisher);
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Spezialwerkzeug nicht schreibbar: " + nummer,
                    fehler);
        }
    }

    @Override
    public boolean nutze(long nummer, UUID besitzer, int generation, int punkte, int hoechst,
                         Instant am) {
        if (punkte <= 0) {
            return false;
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(NUTZE)) {
            a.setInt(1, hoechst);
            a.setInt(2, punkte);
            a.setObject(3, LocalDateTime.ofInstant(am, ZoneOffset.UTC));
            a.setLong(4, nummer);
            a.setString(5, besitzer.toString());
            a.setInt(6, generation);
            a.setInt(7, hoechst);
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Spezialwerkzeug nicht schreibbar: " + nummer,
                    fehler);
        }
    }
}
