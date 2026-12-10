package de.freimarken.daten;

import de.freimarken.kern.Gedenkablage;
import de.freimarken.kern.Gedenkwerte;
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
            + " zustand, stifter_ungelesen, beantragt, entschieden, entschieden_von, grund";
    private static final String ANLEGEN = "INSERT INTO gedenken (art, stifter, vorlage, text,"
            + " preis, zustand, beantragt) VALUES (?, ?, ?, ?, ?, ?, ?)";
    private static final String LESEN = "SELECT " + SPALTEN + " FROM gedenken WHERE id = ?";
    private static final String OFFENE = "SELECT " + SPALTEN + " FROM gedenken"
            + " WHERE art = ? AND zustand = ? ORDER BY id";
    private static final String VOM_STIFTER = "SELECT " + SPALTEN + " FROM gedenken"
            + " WHERE stifter = ? ORDER BY id DESC";
    private static final String BELEGT = "SELECT platz FROM gedenken"
            + " WHERE art = ? AND platz IS NOT NULL";
    // [D27] nie_gebaut im SELBEN bedingten Schreiben wie steht - nur bei einer Statue.
    private static final String PLATZ = "UPDATE gedenken SET platz = ?, zustand = ?,"
            + " stifter_ungelesen = TRUE, entschieden = ?, entschieden_von = ?,"
            + " nie_gebaut = (art = '" + Gedenkwerte.STATUE + "')"
            + " WHERE id = ? AND zustand = ? AND platz IS NULL";
    /** [D27] Gesetzt: der Merker faellt - nur im Zustand steht. */
    private static final String GEBAUT = "UPDATE gedenken SET nie_gebaut = FALSE"
            + " WHERE id = ? AND zustand = ? AND nie_gebaut = TRUE";
    private static final String NIE_GEBAUT = "SELECT nie_gebaut FROM gedenken WHERE id = ?";
    // [D16] Der Grund im SELBEN bedingten Schreiben; LEFT deckelt (strict mode wuerfe sonst).
    private static final String ENTSCHEIDEN = "UPDATE gedenken SET platz = NULL, zustand = ?,"
            + " stifter_ungelesen = TRUE, entschieden = ?, entschieden_von = ?,"
            + " grund = LEFT(?, " + GRUND_ZEICHEN + ") WHERE id = ? AND zustand = ?";
    private static final String UNGELESEN = "SELECT " + SPALTEN + " FROM gedenken"
            + " WHERE stifter = ? AND stifter_ungelesen = TRUE ORDER BY id";
    /** [D22] Gelesen heisst gemeldet - im selben Schreiben. */
    private static final String GELESEN = "UPDATE gedenken SET stifter_ungelesen = FALSE,"
            + " stifter_gemeldet = TRUE WHERE id = ? AND zustand = ? AND stifter_ungelesen = TRUE";
    /** [D22] Still gelesen: der Stifter hat "steht" nie gehoert - im selben Schreiben. */
    private static final String STILL = "UPDATE gedenken SET stifter_ungelesen = FALSE,"
            + " stifter_gemeldet = FALSE WHERE id = ? AND zustand = ? AND stifter_ungelesen = TRUE";
    /**
     * [D20] Nur eine stehende Statue, nur wenn gelesen: die Zahl der Zeilen ist eindeutig.
     * [D22] Und nur, wenn der Stifter es nie gehoert hat.
     */
    private static final String NEU = "UPDATE gedenken SET stifter_ungelesen = TRUE"
            + " WHERE id = ? AND zustand = ? AND stifter_ungelesen = FALSE"
            + " AND stifter_gemeldet = FALSE";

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
                uuid(e.getString("entschieden_von")), e.getString("grund"));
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
    public boolean entscheide(long id, String von, String nach, UUID team, Instant am,
                              String grund) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ENTSCHEIDEN)) {
            a.setString(1, nach);
            a.setObject(2, utc(am));
            setzeTeam(a, 3, team);
            if (grund == null) {
                a.setNull(4, Types.VARCHAR);
            } else {
                a.setString(4, grund);
            }
            a.setLong(5, id);
            a.setString(6, von);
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
        return vermerke(GELESEN, id, zustand);
    }

    @Override
    public boolean vermerkeStill(long id, String zustand) {
        return vermerke(STILL, id, zustand);
    }

    private boolean vermerke(String sql, long id, String zustand) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(sql)) {
            a.setLong(1, id);
            a.setString(2, zustand);
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gedenken nicht vermerkbar: " + id, fehler);
        }
    }

    @Override
    public boolean merkeNeu(long id) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(NEU)) {
            a.setLong(1, id);
            a.setString(2, STEHT);
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gedenken nicht merkbar: " + id, fehler);
        }
    }

    @Override
    public boolean gebaut(long id) {
        return vermerke(GEBAUT, id, STEHT);
    }

    @Override
    public boolean nieGebaut(long id) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(NIE_GEBAUT)) {
            a.setLong(1, id);
            try (ResultSet r = a.executeQuery()) {
                return r.next() && r.getBoolean(1);
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gedenken nicht lesbar: " + id, fehler);
        }
    }
}
