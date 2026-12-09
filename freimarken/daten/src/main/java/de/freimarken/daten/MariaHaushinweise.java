package de.freimarken.daten;

import de.freimarken.kern.Haushinweis;
import de.freimarken.kern.Haushinweisablage;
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
 * Die Beitrittshinweise der Hausmiete in MariaDB [09.12.2026, B8] (Tabelle
 * {@code haus_hinweise}). Zeiten in UTC (Muster {@link MariaPferde}); beim Vermerken steht
 * der Spieler in der Bedingung (AUTO_INCREMENT kann nach einem Neustart wiederkommen).
 */
public final class MariaHaushinweise implements Haushinweisablage {

    private static final String ANLEGEN = "INSERT INTO haus_hinweise (spieler, haus, art, am)"
            + " VALUES (?, ?, ?, ?)";
    private static final String UNGELESEN = "SELECT id, spieler, haus, art, am"
            + " FROM haus_hinweise WHERE spieler = ? AND gelesen = FALSE ORDER BY id";
    private static final String VERMERKEN = "UPDATE haus_hinweise SET gelesen = TRUE"
            + " WHERE id = ? AND spieler = ? AND gelesen = FALSE";

    private final Datenbank datenbank;

    public MariaHaushinweise(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    private PreparedStatement anfrage(String sql) throws SQLException {
        return datenbank.verbindung().prepareStatement(sql);
    }

    @Override
    public void lege(UUID spieler, String haus, Haushinweis.Art art, Instant am) {
        if (spieler == null || haus == null || haus.isBlank() || art == null || am == null) {
            throw new IllegalArgumentException("Ein Hinweis braucht Spieler, Haus, Art und"
                    + " Zeitpunkt");
        }
        try (PreparedStatement a = anfrage(ANLEGEN)) {
            a.setString(1, spieler.toString());
            a.setString(2, haus);
            a.setString(3, art.wort());
            a.setObject(4, LocalDateTime.ofInstant(am, ZoneOffset.UTC));
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Haushinweis nicht schreibbar: " + spieler, fehler);
        }
    }

    @Override
    public List<Haushinweis> ungelesen(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es nichts zu lesen");
        }
        List<Haushinweis> liste = new ArrayList<>();
        try (PreparedStatement a = anfrage(UNGELESEN)) {
            a.setString(1, spieler.toString());
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    liste.add(new Haushinweis(e.getLong(1), UUID.fromString(e.getString(2)),
                            e.getString(3), Haushinweis.Art.ausWort(e.getString(4)),
                            e.getObject(5, LocalDateTime.class).toInstant(ZoneOffset.UTC)));
                }
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Haushinweise nicht lesbar: " + spieler, fehler);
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
            throw new IllegalStateException("Haushinweise nicht vermerkbar: " + spieler,
                    fehler);
        }
        return anzahl;
    }
}
