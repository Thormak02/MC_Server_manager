package de.freimarken.daten;

import de.freimarken.kern.Gedenkablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Die Gedenk-Antraege in MariaDB [09.12.2026, D11] (Tabelle {@code gedenken}). KEIN
 * Zwischenspeicher: Die Zeile gehoert in denselben Zug wie die Vorkasse. Jede Aenderung
 * nennt id UND Zustand in der Bedingung; der Platz nur mit {@code AND platz IS NULL}, und
 * {@code UNIQUE (art, platz)} haelt zwei Tafeln von einem Platz fern. Zeiten in UTC.
 */
public final class MariaGedenken implements Gedenkablage {

    private static final String SPALTEN = "id, art, stifter, vorlage, text, preis, platz,"
            + " zustand, stifter_ungelesen, beantragt, entschieden, entschieden_von";
    private static final String ANLEGEN = "INSERT INTO gedenken (art, stifter, vorlage, text,"
            + " preis, zustand, beantragt) VALUES (?, ?, ?, ?, ?, ?, ?)";
    private static final String LESEN = "SELECT " + SPALTEN + " FROM gedenken WHERE id = ?";
    private static final String OFFENE = "SELECT " + SPALTEN + " FROM gedenken"
            + " WHERE art = ? AND zustand = ? ORDER BY id";
    private static final String VOM_STIFTER = "SELECT " + SPALTEN + " FROM gedenken"
            + " WHERE stifter = ? ORDER BY id DESC";
    private static final String BELEGT = "SELECT platz FROM gedenken"
            + " WHERE art = ? AND platz IS NOT NULL";
    private static final String PLATZ = "UPDATE gedenken SET platz = ?, zustand = ?,"
            + " stifter_ungelesen = TRUE, entschieden = ?, entschieden_von = ?"
            + " WHERE id = ? AND zustand = ? AND platz IS NULL";
    private static final String ENTSCHEIDEN = "UPDATE gedenken SET platz = NULL, zustand = ?,"
            + " stifter_ungelesen = TRUE, entschieden = ?, entschieden_von = ?"
            + " WHERE id = ? AND zustand = ?";
    private static final String UNGELESEN = "SELECT " + SPALTEN + " FROM gedenken"
            + " WHERE stifter = ? AND stifter_ungelesen = TRUE ORDER BY id";
    private static final String GELESEN = "UPDATE gedenken SET stifter_ungelesen = FALSE"
            + " WHERE id = ? AND zustand = ? AND stifter_ungelesen = TRUE";

    private final Datenbank datenbank;

    public MariaGedenken(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    private static LocalDateTime utc(Instant zeit) {
        return LocalDateTime.ofInstant(zeit, ZoneOffset.UTC);
    }

    private static Instant zeit(ResultSet e, String spalte) throws SQLException {
        LocalDateTime wert = e.getObject(spalte, LocalDateTime.class);
        return wert == null ? null : wert.toInstant(ZoneOffset.UTC);
    }

    private static void setzeTeam(PreparedStatement a, int spalte, UUID team)
            throws SQLException {
        if (team == null) {
            a.setNull(spalte, Types.CHAR);
        } else {
            a.setString(spalte, team.toString());
        }
    }

    private static UUID uuid(String text) {
        return text == null ? null : UUID.fromString(text);
    }

    private static Eintrag eintrag(ResultSet e) throws SQLException {
        return new Eintrag(e.getLong("id"), e.getString("art"), uuid(e.getString("stifter")),
                e.getString("vorlage"), e.getString("text"), e.getLong("preis"),
                e.getString("platz"), e.getString("zustand"), e.getBoolean("stifter_ungelesen"),
                zeit(e, "beantragt"), zeit(e, "entschieden"),
                uuid(e.getString("entschieden_von")));
    }

    private List<Eintrag> liste(String sql, String... werte) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(sql)) {
            for (int i = 0; i < werte.length; i++) {
                a.setString(i + 1, werte[i]);
            }
            List<Eintrag> liste = new ArrayList<>();
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    liste.add(eintrag(e));
                }
            }
            return List.copyOf(liste);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gedenken nicht lesbar", fehler);
        }
    }

    @Override
    public long beantrage(String art, UUID stifter, String vorlage, String text, long preis,
                          Instant am) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ANLEGEN,
                Statement.RETURN_GENERATED_KEYS)) {
            a.setString(1, art);
            a.setString(2, stifter.toString());
            if (vorlage == null) {
                a.setNull(3, Types.VARCHAR);
            } else {
                a.setString(3, vorlage);
            }
            a.setString(4, text);
            a.setLong(5, preis);
            a.setString(6, BEANTRAGT);
            a.setObject(7, utc(am));
            a.executeUpdate();
            try (ResultSet schluessel = a.getGeneratedKeys()) {
                if (!schluessel.next()) {
                    throw new IllegalStateException("Gedenken ohne Nummer: " + stifter);
                }
                return schluessel.getLong(1);
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gedenken nicht anlegbar: " + stifter, fehler);
        }
    }

    @Override
    public Optional<Eintrag> lies(long id) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LESEN)) {
            a.setLong(1, id);
            try (ResultSet e = a.executeQuery()) {
                return e.next() ? Optional.of(eintrag(e)) : Optional.empty();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gedenken nicht lesbar: " + id, fehler);
        }
    }

    @Override
    public List<Eintrag> beantragte(String art) {
        return liste(OFFENE, art, BEANTRAGT);
    }

    @Override
    public List<Eintrag> stehende(String art) {
        return liste(OFFENE, art, STEHT);
    }

    @Override
    public List<Eintrag> vonStifter(UUID stifter) {
        return liste(VOM_STIFTER, stifter.toString());
    }

    @Override
    public Set<String> belegtePlaetze(String art) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(BELEGT)) {
            a.setString(1, art);
            Set<String> belegt = new TreeSet<>();
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    belegt.add(e.getString(1));
                }
            }
            return belegt;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gedenkplaetze nicht lesbar", fehler);
        }
    }

    @Override
    public boolean setzePlatz(long id, String platz, UUID team, Instant am) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(PLATZ)) {
            a.setString(1, platz);
            a.setString(2, STEHT);
            a.setObject(3, utc(am));
            setzeTeam(a, 4, team);
            a.setLong(5, id);
            a.setString(6, BEANTRAGT);
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            if (fehler.getSQLState() != null && fehler.getSQLState().startsWith("23")) {
                // Der Platz ist schon vergeben (UNIQUE) - nichts geschrieben.
                return false;
            }
            throw new IllegalStateException("Gedenkplatz nicht schreibbar: " + id, fehler);
        }
    }

    @Override
    public boolean entscheide(long id, String von, String nach, UUID team, Instant am) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ENTSCHEIDEN)) {
            a.setString(1, nach);
            a.setObject(2, utc(am));
            setzeTeam(a, 3, team);
            a.setLong(4, id);
            a.setString(5, von);
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gedenken nicht schreibbar: " + id, fehler);
        }
    }

    @Override
    public List<Eintrag> ungeleseneVon(UUID stifter) {
        return liste(UNGELESEN, stifter.toString());
    }

    @Override
    public boolean vermerkeGelesen(long id, String zustand) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(GELESEN)) {
            a.setLong(1, id);
            a.setString(2, zustand);
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gedenken nicht vermerkbar: " + id, fehler);
        }
    }
}
