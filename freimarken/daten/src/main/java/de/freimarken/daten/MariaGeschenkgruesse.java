package de.freimarken.daten;

import de.freimarken.kern.GeschenkNutzlast;
import de.freimarken.kern.Geschenkgruss;
import de.freimarken.kern.Geschenkgrussablage;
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
 * Die Nachrichten an die Empfaenger von Shop-Kaeufen in MariaDB [24.12.2026, Schema 128] -
 * Tabelle {@code geschenk_gruesse}.
 *
 * <p>Gearbeitet wird im HINTERGRUND, darum wie {@link MariaKiFragen}: gelesen ueber
 * {@link Datenbank#verbindung()} (auf einem Nebenfaden die lesende), geschrieben ueber die
 * {@link Datenbank#schreibverbindung() Schreibverbindung}, beide autoCommit. Jede Anweisung
 * ist fuer sich atomar. Zeiten in UTC.
 */
public final class MariaGeschenkgruesse implements Geschenkgrussablage {

    /** MariaDB: ER_DUP_ENTRY - die Bestellung hat ihre Zeile schon. */
    private static final int SCHON_DA = 1062;

    private static final String ANLEGEN = "INSERT INTO geschenk_gruesse (bestellung, spieler,"
            + " geschenk, was, von, gast, gruss, am) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
    private static final String UNGELESEN = "SELECT bestellung, geschenk, was, von, gast,"
            + " gruss, am FROM geschenk_gruesse WHERE spieler = ? AND gelesen IS NULL"
            + " ORDER BY am, bestellung";
    private static final String VERMERKEN = "UPDATE geschenk_gruesse SET gelesen = ?"
            + " WHERE bestellung = ? AND spieler = ? AND gelesen IS NULL";
    private static final String AUFRAEUMEN = "DELETE FROM geschenk_gruesse WHERE gelesen < ?"
            + " ORDER BY gelesen LIMIT ?";

    private final Datenbank datenbank;

    public MariaGeschenkgruesse(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    private static LocalDateTime utc(Instant zeit) {
        return LocalDateTime.ofInstant(zeit, ZoneOffset.UTC);
    }

    @Override
    public boolean lege(Geschenkgruss gruss) {
        if (gruss == null) {
            throw new IllegalArgumentException("Ohne Nachricht nichts anzulegen");
        }
        GeschenkNutzlast inhalt = gruss.inhalt();
        try (PreparedStatement a = datenbank.schreibverbindung().prepareStatement(ANLEGEN)) {
            a.setString(1, gruss.bestellung());
            a.setString(2, gruss.spieler().toString());
            a.setBoolean(3, inhalt.geschenk());
            a.setString(4, inhalt.was());
            a.setString(5, inhalt.von());
            a.setBoolean(6, inhalt.gast());
            a.setString(7, inhalt.gruss());
            a.setObject(8, utc(gruss.am()));
            a.executeUpdate();
            return true;
        } catch (SQLException fehler) {
            // Kein INSERT IGNORE: Das schluckte auch jeden anderen Fehler der Zeile.
            if (fehler.getErrorCode() == SCHON_DA) {
                return false;
            }
            throw new IllegalStateException("Geschenknachricht nicht schreibbar", fehler);
        }
    }

    @Override
    public List<Geschenkgruss> ungelesen(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es nichts zu lesen");
        }
        List<Geschenkgruss> liste = new ArrayList<>();
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(UNGELESEN)) {
            a.setString(1, spieler.toString());
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    liste.add(new Geschenkgruss(e.getString(1), spieler,
                            new GeschenkNutzlast(e.getBoolean(2), e.getString(3),
                                    e.getString(4), e.getBoolean(5), e.getString(6)),
                            e.getObject(7, LocalDateTime.class).toInstant(ZoneOffset.UTC)));
                }
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Geschenknachrichten nicht lesbar", fehler);
        }
        return List.copyOf(liste);
    }

    @Override
    public boolean vermerkeGelesen(String bestellung, UUID spieler, Instant am) {
        if (bestellung == null || spieler == null || am == null) {
            throw new IllegalArgumentException("Ein Vermerk braucht Bestellung, Spieler und"
                    + " Zeit");
        }
        try (PreparedStatement a = datenbank.schreibverbindung().prepareStatement(VERMERKEN)) {
            a.setObject(1, utc(am));
            a.setString(2, bestellung);
            a.setString(3, spieler.toString());
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Geschenknachricht nicht vermerkbar", fehler);
        }
    }

    @Override
    public int raeumeAuf(Instant grenze, int hoechstens) {
        if (grenze == null) {
            throw new IllegalArgumentException("Ohne Grenze nichts aufzuraeumen");
        }
        if (hoechstens < 1) {
            return 0;
        }
        try (PreparedStatement a = datenbank.schreibverbindung().prepareStatement(AUFRAEUMEN)) {
            a.setObject(1, utc(grenze));
            a.setInt(2, hoechstens);
            return a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Geschenknachrichten nicht aufgeraeumt", fehler);
        }
    }
}
