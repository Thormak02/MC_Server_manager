package de.freimarken.daten;

import de.freimarken.kern.Adressablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Die Adressablage in MariaDB (Tabelle {@code adresskonten}, Schritt 113) [D40]. */
public final class MariaAdressen implements Adressablage {

    private static final String MERKEN =
            "INSERT INTO adresskonten (adresse, spieler, zuletzt) VALUES (?, ?, ?)"
                    + " ON DUPLICATE KEY UPDATE zuletzt = VALUES(zuletzt)";

    // Nur ein vorhandener Eintrag [D41]: kein INSERT.
    private static final String FRISCHEN =
            "UPDATE adresskonten SET zuletzt = ? WHERE adresse = ? AND spieler = ?";

    // Je anderem Konto der juengste Zeitpunkt; die juengsten zuerst, gleiche nach Kennung.
    private static final String TEILEN =
            "SELECT b.spieler, MAX(b.zuletzt) AS zuletzt FROM adresskonten a"
                    + " JOIN adresskonten b ON b.adresse = a.adresse AND b.spieler <> a.spieler"
                    + " WHERE a.spieler = ? GROUP BY b.spieler"
                    + " ORDER BY zuletzt DESC, b.spieler";

    private static final String AUFRAEUMEN =
            "DELETE FROM adresskonten WHERE zuletzt < ? LIMIT ?";

    private final Datenbank datenbank;

    public MariaAdressen(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public void merke(String hash, UUID spieler, Instant jetzt) {
        Adressablage.pruefe(hash, spieler);
        Objects.requireNonNull(jetzt, "jetzt");
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(MERKEN)) {
            a.setString(1, hash);
            a.setString(2, spieler.toString());
            a.setObject(3, LocalDateTime.ofInstant(jetzt, ZoneOffset.UTC));
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Adresse nicht gemerkt fuer " + spieler, fehler);
        }
    }

    @Override
    public boolean frische(String hash, UUID spieler, Instant jetzt) {
        Adressablage.pruefe(hash, spieler);
        Objects.requireNonNull(jetzt, "jetzt");
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(FRISCHEN)) {
            a.setObject(1, LocalDateTime.ofInstant(jetzt, ZoneOffset.UTC));
            a.setString(2, hash);
            a.setString(3, spieler.toString());
            return a.executeUpdate() > 0;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Adresse nicht aufgefrischt fuer " + spieler,
                    fehler);
        }
    }

    @Override
    public List<Eintrag> teilen(UUID spieler) {
        Objects.requireNonNull(spieler, "spieler");
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(TEILEN)) {
            a.setString(1, spieler.toString());
            List<Eintrag> liste = new ArrayList<>();
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    liste.add(new Eintrag(UUID.fromString(e.getString("spieler")),
                            e.getObject("zuletzt", LocalDateTime.class)
                                    .toInstant(ZoneOffset.UTC)));
                }
            }
            return List.copyOf(liste);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Geteilte Adressen nicht lesbar fuer " + spieler,
                    fehler);
        }
    }

    @Override
    public int raeumeAuf(Instant aelterAls, int hoechstens) {
        Objects.requireNonNull(aelterAls, "aelterAls");
        if (hoechstens < 1) {
            return 0;
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(AUFRAEUMEN)) {
            a.setObject(1, LocalDateTime.ofInstant(aelterAls, ZoneOffset.UTC));
            a.setInt(2, hoechstens);
            return a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Adressen nicht aufgeraeumt", fehler);
        }
    }
}
