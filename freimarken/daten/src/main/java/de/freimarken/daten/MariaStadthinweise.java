package de.freimarken.daten;

import de.freimarken.kern.Stadthinweis;
import de.freimarken.kern.Stadthinweisablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Die Beitrittshinweise an Stadtbesitzer in MariaDB [13.12.2026, N48] (Tabelle
 * {@code stadt_hinweise}). Zeiten in UTC (Muster {@link MariaHaushinweise}); beim Vermerken
 * steht der Spieler in der Bedingung (AUTO_INCREMENT kann nach einem Neustart wiederkommen).
 */
public final class MariaStadthinweise implements Stadthinweisablage {

    private static final String ANLEGEN = "INSERT INTO stadt_hinweise (spieler, stadt, name,"
            + " art, am) VALUES (?, ?, ?, ?, ?)";
    private static final String UNGELESEN = "SELECT id, spieler, stadt, name, art, am"
            + " FROM stadt_hinweise WHERE spieler = ? AND gelesen = FALSE ORDER BY id";
    private static final String VERMERKEN = "UPDATE stadt_hinweise SET gelesen = TRUE"
            + " WHERE id = ? AND spieler = ? AND gelesen = FALSE";

    private final Datenbank datenbank;

    public MariaStadthinweise(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    private PreparedStatement anfrage(String sql) throws SQLException {
        return datenbank.verbindung().prepareStatement(sql);
    }

    @Override
    public void lege(UUID spieler, long stadt, String name, Stadthinweis.Art art,
            Instant am) {
        if (spieler == null || stadt < 1L || art == null || am == null) {
            throw new IllegalArgumentException("Ein Stadthinweis braucht Spieler, Stadt, Art"
                    + " und Zeitpunkt");
        }
        Stadthinweis.pruefeName(name);
        try (PreparedStatement a = anfrage(ANLEGEN)) {
            a.setString(1, spieler.toString());
            a.setLong(2, stadt);
            a.setString(3, name);
            a.setString(4, art.wort());
            a.setObject(5, LocalDateTime.ofInstant(am, ZoneOffset.UTC));
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Stadthinweis nicht schreibbar: " + spieler,
                    fehler);
        }
    }

    @Override
    public List<Stadthinweis> ungelesen(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es nichts zu lesen");
        }
        List<Stadthinweis> liste = new ArrayList<>();
        try (PreparedStatement a = anfrage(UNGELESEN)) {
            a.setString(1, spieler.toString());
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    liste.add(new Stadthinweis(e.getLong(1), UUID.fromString(e.getString(2)),
                            e.getLong(3), e.getString(4),
                            Stadthinweis.Art.ausWort(e.getString(5)),
                            e.getObject(6, LocalDateTime.class).toInstant(ZoneOffset.UTC)));
                }
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Stadthinweise nicht lesbar: " + spieler, fehler);
        }
        return List.copyOf(liste);
    }

    @Override
    public int vermerkeGelesen(UUID spieler, List<Long> ids) {
        if (spieler == null || ids == null) {
            throw new IllegalArgumentException("Ohne Spieler und Nummern nichts zu vermerken");
        }
        int anzahl = 0;
        try (PreparedStatement a = anfrage(VERMERKEN)) {
            for (Long id : ids) {
                if (id == null) {
                    continue;
                }
                a.setLong(1, id);
                a.setString(2, spieler.toString());
                anzahl += a.executeUpdate();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Stadthinweise nicht vermerkbar: " + spieler,
                    fehler);
        }
        return anzahl;
    }
}
