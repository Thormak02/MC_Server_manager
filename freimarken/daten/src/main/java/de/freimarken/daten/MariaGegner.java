package de.freimarken.daten;

import de.freimarken.kern.Gegnerablage;
import de.freimarken.kern.Gegnertopf;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Die Gegnerablage in MariaDB [12.12.2026, Q45] - Tabellen {@code gegner_abklingzeit},
 * {@code gegner_kampf}, {@code gegner_anteil}. Zeitspalten ueber
 * {@link Datenbank#utcKalender()}. Der Wechsel eines Kampfes von OFFEN ist bedingt: genau
 * eine getroffene Zeile ist die Erlaubnis, Geld zu bewegen.
 */
public final class MariaGegner implements Gegnerablage {

    private static final String ABKLING_LESEN = "SELECT welt, art, bis FROM gegner_abklingzeit";
    private static final String ABKLING_SETZEN = "INSERT INTO gegner_abklingzeit (welt, art, bis)"
            + " VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE bis = VALUES(bis)";
    private static final String ABKLING_LEEREN = "DELETE FROM gegner_abklingzeit WHERE welt = ?";
    private static final String KAMPF_ANLEGEN = "INSERT INTO gegner_kampf (id, welt, art, weg,"
            + " beschwoerer, preis, begonnen, stand) VALUES (?, ?, ?, ?, ?, ?, ?, 'OFFEN')";
    private static final String KAMPF_SCHLIESSEN = "UPDATE gegner_kampf SET stand = ?"
            + " WHERE id = ? AND stand = 'OFFEN'";
    private static final String KAMPF_SPALTEN = "SELECT id, welt, art, weg, beschwoerer, preis,"
            + " begonnen, stand FROM gegner_kampf";
    private static final String ANTEIL_LEGEN = "INSERT INTO gegner_anteil (kampf, spieler,"
            + " punkte, promille, mark) VALUES (?, ?, ?, ?, ?)";
    private static final String ANTEIL_LESEN = "SELECT spieler, punkte, promille, mark"
            + " FROM gegner_anteil WHERE kampf = ? ORDER BY spieler";

    private final Datenbank datenbank;

    public MariaGegner(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public Map<String, Instant> abklingzeiten() {
        Map<String, Instant> aus = new LinkedHashMap<>();
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ABKLING_LESEN);
             ResultSet e = a.executeQuery()) {
            while (e.next()) {
                aus.put(Gegnerablage.schluessel(e.getString(1), e.getString(2)),
                        e.getTimestamp(3, Datenbank.utcKalender()).toInstant());
            }
            return aus;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gegner-Abklingzeiten nicht lesbar", fehler);
        }
    }

    @Override
    public void setzeAbklingzeit(String welt, String art, Instant bis) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ABKLING_SETZEN)) {
            a.setString(1, welt);
            a.setString(2, art);
            a.setTimestamp(3, Timestamp.from(bis), Datenbank.utcKalender());
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gegner-Abklingzeit nicht geschrieben: " + welt
                    + "/" + art, fehler);
        }
    }

    @Override
    public int leereAbklingzeiten(String welt) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ABKLING_LEEREN)) {
            a.setString(1, welt);
            return a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gegner-Abklingzeiten nicht geleert: " + welt,
                    fehler);
        }
    }

    @Override
    public void beginne(Kampf k) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(KAMPF_ANLEGEN)) {
            a.setString(1, k.id().toString());
            a.setString(2, k.welt());
            a.setString(3, k.art());
            a.setString(4, k.weg().name());
            if (k.beschwoerer() == null) {
                a.setNull(5, Types.CHAR);
            } else {
                a.setString(5, k.beschwoerer().toString());
            }
            a.setLong(6, k.preis());
            a.setTimestamp(7, Timestamp.from(k.begonnen()), Datenbank.utcKalender());
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gegner-Kampf nicht angelegt: " + k.id(), fehler);
        }
    }

    @Override
    public boolean schliesse(UUID kampf, Stand neu) {
        if (neu == Stand.OFFEN) {
            return false;
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(KAMPF_SCHLIESSEN)) {
            a.setString(1, neu.name());
            a.setString(2, kampf.toString());
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gegner-Kampf nicht geschlossen: " + kampf, fehler);
        }
    }

    @Override
    public List<Kampf> offene() {
        return kaempfe(KAMPF_SPALTEN + " WHERE stand = 'OFFEN' ORDER BY begonnen", null);
    }

    @Override
    public Kampf kampf(UUID kampf) {
        List<Kampf> l = kaempfe(KAMPF_SPALTEN + " WHERE id = ?", kampf.toString());
        return l.isEmpty() ? null : l.get(0);
    }

    @Override
    public List<Kampf> siegeSeit(Instant seit) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(KAMPF_SPALTEN
                + " WHERE stand = 'SIEG' AND begonnen >= ? ORDER BY begonnen, id")) {
            a.setTimestamp(1, Timestamp.from(seit), Datenbank.utcKalender());
            return kaempfe(a);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gegner-Siege nicht lesbar", fehler);
        }
    }

    private List<Kampf> kaempfe(String sql, String id) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(sql)) {
            if (id != null) {
                a.setString(1, id);
            }
            return kaempfe(a);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gegner-Kaempfe nicht lesbar", fehler);
        }
    }

    private static List<Kampf> kaempfe(PreparedStatement a) throws SQLException {
        List<Kampf> aus = new ArrayList<>();
        try (ResultSet e = a.executeQuery()) {
            while (e.next()) {
                String b = e.getString(5);
                aus.add(new Kampf(UUID.fromString(e.getString(1)), e.getString(2),
                        e.getString(3), Weg.valueOf(e.getString(4)),
                        b == null ? null : UUID.fromString(b), e.getLong(6),
                        e.getTimestamp(7, Datenbank.utcKalender()).toInstant(),
                        Stand.valueOf(e.getString(8))));
            }
        }
        return aus;
    }

    @Override
    public void legeAnteil(UUID kampf, Gegnertopf.Anteil anteil) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ANTEIL_LEGEN)) {
            a.setString(1, kampf.toString());
            a.setString(2, anteil.spieler().toString());
            a.setLong(3, anteil.punkte());
            a.setInt(4, anteil.promille());
            a.setLong(5, anteil.mark());
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gegner-Anteil nicht abgelegt: " + kampf, fehler);
        }
    }

    @Override
    public int siege(UUID spieler, java.util.Set<String> welten) {
        if (welten.isEmpty()) {
            return 0;
        }
        String fragen = String.join(", ", java.util.Collections.nCopies(welten.size(), "?"));
        String sql = "SELECT COUNT(*) FROM gegner_anteil a JOIN gegner_kampf k ON k.id ="
                + " a.kampf WHERE a.spieler = ? AND k.stand = 'SIEG' AND k.welt IN (" + fragen
                + ")";
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(sql)) {
            a.setString(1, spieler.toString());
            int i = 2;
            for (String welt : welten) {
                a.setString(i++, welt);
            }
            try (ResultSet e = a.executeQuery()) {
                return e.next() ? e.getInt(1) : 0;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gegner-Siege nicht lesbar: " + spieler, fehler);
        }
    }

    @Override
    public List<Gegnertopf.Anteil> anteile(UUID kampf) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ANTEIL_LESEN)) {
            a.setString(1, kampf.toString());
            List<Gegnertopf.Anteil> aus = new ArrayList<>();
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    aus.add(new Gegnertopf.Anteil(UUID.fromString(e.getString(1)),
                            e.getLong(2), e.getInt(3), e.getLong(4)));
                }
            }
            return aus;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gegner-Anteile nicht lesbar: " + kampf, fehler);
        }
    }
}
