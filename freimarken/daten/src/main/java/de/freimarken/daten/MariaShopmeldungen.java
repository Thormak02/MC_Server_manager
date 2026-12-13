package de.freimarken.daten;

import de.freimarken.kern.Shopmeldeablage;
import de.freimarken.kern.Shopmeldeart;
import de.freimarken.kern.Shopumsatz;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Shopbesitzer-Meldung in {@code shop_meldung} [13.12.2026, K44 Nacharbeit, Schema 119].
 *
 * <p>Aufzaehlen nur mit {@code x = x + ?} (nie ersetzen), genommen durch Abziehen GENAU des
 * Gelesenen - was zwischen Lesen und Abziehen dazukommt, bleibt stehen. Jede Anweisung ist
 * fuer sich atomar; ein Zug ist nicht noetig. Geschrieben wird ueber die
 * {@link Datenbank#schreibverbindung() Schreibverbindung} (immer autoCommit, gebaut fuer
 * Nebenfaeden) - das Plugin schreibt im Takt ausserhalb des Hauptfadens.
 */
public final class MariaShopmeldungen implements Shopmeldeablage {

    private final Datenbank datenbank;

    public MariaShopmeldungen(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public Optional<Shopmeldeart> art(UUID spieler) {
        if (spieler == null) {
            return Optional.empty();
        }
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                "SELECT art FROM shop_meldung WHERE spieler = ?")) {
            anfrage.setString(1, spieler.toString());
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                return ergebnis.next()
                        ? Shopmeldeart.ausWort(ergebnis.getString("art"))
                        : Optional.empty();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Shopmeldung nicht lesbar: " + spieler, fehler);
        }
    }

    @Override
    public void setzeArt(UUID spieler, Shopmeldeart art) {
        if (spieler == null || art == null) {
            throw new IllegalArgumentException("Spieler und Art sind Pflicht");
        }
        try (PreparedStatement anfrage = datenbank.schreibverbindung().prepareStatement(
                "INSERT INTO shop_meldung (spieler, art) VALUES (?, ?)"
                        + " ON DUPLICATE KEY UPDATE art = VALUES(art)")) {
            anfrage.setString(1, spieler.toString());
            anfrage.setString(2, art.wort());
            anfrage.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Shopmeldung nicht schreibbar: " + spieler, fehler);
        }
    }

    @Override
    public void addiere(Map<UUID, Shopumsatz> umsaetze) {
        if (umsaetze == null) {
            throw new IllegalArgumentException("Ohne Umsaetze gibt es nichts zu addieren");
        }
        if (umsaetze.isEmpty()) {
            return;
        }
        try (PreparedStatement anfrage = datenbank.schreibverbindung().prepareStatement(
                "INSERT INTO shop_meldung (spieler, stueck_raus, einnahmen, stueck_rein,"
                        + " ausgaben) VALUES (?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE"
                        + " stueck_raus = stueck_raus + VALUES(stueck_raus),"
                        + " einnahmen = einnahmen + VALUES(einnahmen),"
                        + " stueck_rein = stueck_rein + VALUES(stueck_rein),"
                        + " ausgaben = ausgaben + VALUES(ausgaben)")) {
            for (Map.Entry<UUID, Shopumsatz> e : umsaetze.entrySet()) {
                Shopumsatz u = e.getValue();
                anfrage.setString(1, e.getKey().toString());
                anfrage.setLong(2, u.stueckRaus());
                anfrage.setLong(3, u.einnahmen());
                anfrage.setLong(4, u.stueckRein());
                anfrage.setLong(5, u.ausgaben());
                anfrage.addBatch();
            }
            anfrage.executeBatch();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Shopumsaetze nicht schreibbar ("
                    + umsaetze.size() + " Besitzer)", fehler);
        }
    }

    @Override
    public Shopumsatz nimm(UUID spieler) {
        if (spieler == null) {
            return Shopumsatz.LEER;
        }
        Shopumsatz gelesen;
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                "SELECT stueck_raus, einnahmen, stueck_rein, ausgaben FROM shop_meldung"
                        + " WHERE spieler = ?")) {
            anfrage.setString(1, spieler.toString());
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                if (!ergebnis.next()) {
                    return Shopumsatz.LEER;
                }
                gelesen = new Shopumsatz(ergebnis.getLong("stueck_raus"),
                        ergebnis.getLong("einnahmen"), ergebnis.getLong("stueck_rein"),
                        ergebnis.getLong("ausgaben"));
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Shopumsatz nicht lesbar: " + spieler, fehler);
        }
        if (gelesen.istLeer()) {
            return Shopumsatz.LEER;
        }
        try (PreparedStatement abzug = datenbank.schreibverbindung().prepareStatement(
                "UPDATE shop_meldung SET stueck_raus = stueck_raus - ?,"
                        + " einnahmen = einnahmen - ?, stueck_rein = stueck_rein - ?,"
                        + " ausgaben = ausgaben - ? WHERE spieler = ?"
                        // Nur wenn noch mindestens das Gelesene dasteht: Ein zweiter Leser
                        // (anderer Server-Faden) zieht nie unter 0 - er meldet dann nichts.
                        + " AND stueck_raus >= ? AND einnahmen >= ? AND stueck_rein >= ?"
                        + " AND ausgaben >= ?")) {
            abzug.setLong(1, gelesen.stueckRaus());
            abzug.setLong(2, gelesen.einnahmen());
            abzug.setLong(3, gelesen.stueckRein());
            abzug.setLong(4, gelesen.ausgaben());
            abzug.setString(5, spieler.toString());
            abzug.setLong(6, gelesen.stueckRaus());
            abzug.setLong(7, gelesen.einnahmen());
            abzug.setLong(8, gelesen.stueckRein());
            abzug.setLong(9, gelesen.ausgaben());
            if (abzug.executeUpdate() != 1) {
                return Shopumsatz.LEER;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Shopumsatz nicht abziehbar: " + spieler, fehler);
        }
        return gelesen;
    }
}
