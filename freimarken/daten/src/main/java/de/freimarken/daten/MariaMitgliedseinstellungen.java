package de.freimarken.daten;

import de.freimarken.kern.Mitgliedseinstellung;
import de.freimarken.kern.Mitgliedseinstellungsablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Mitgliedseinstellungen in {@code mitglied_einstellung} [09.12.2026, C11, Schema 98].
 * Zeiten ueber {@link Datenbank#utcKalender()}; eine fehlende Zeit ueber {@code setNull}
 * (die Drei-Argument-Form von setTimestamp wirft bei null).
 */
public final class MariaMitgliedseinstellungen implements Mitgliedseinstellungsablage {

    private final Datenbank datenbank;

    public MariaMitgliedseinstellungen(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public Optional<Mitgliedseinstellung> lies(UUID spieler) {
        if (spieler == null) {
            return Optional.empty();
        }
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                "SELECT abzeichen, tafel, erinnert_am FROM mitglied_einstellung"
                        + " WHERE spieler = ?")) {
            anfrage.setString(1, spieler.toString());
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                if (!ergebnis.next()) {
                    return Optional.empty();
                }
                Timestamp erinnert = ergebnis.getTimestamp("erinnert_am",
                        Datenbank.utcKalender());
                return Optional.of(new Mitgliedseinstellung(spieler,
                        ergebnis.getBoolean("abzeichen"), ergebnis.getBoolean("tafel"),
                        Optional.ofNullable(erinnert).map(Timestamp::toInstant)));
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Mitgliedseinstellung nicht lesbar: " + spieler,
                    fehler);
        }
    }

    @Override
    public void setze(Mitgliedseinstellung einstellung) {
        if (einstellung == null) {
            throw new IllegalArgumentException("Ohne Einstellung gibt es nichts zu setzen");
        }
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                "INSERT INTO mitglied_einstellung (spieler, abzeichen, tafel, erinnert_am)"
                        + " VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE"
                        + " abzeichen = VALUES(abzeichen), tafel = VALUES(tafel),"
                        + " erinnert_am = VALUES(erinnert_am)")) {
            anfrage.setString(1, einstellung.spieler().toString());
            anfrage.setBoolean(2, einstellung.abzeichen());
            anfrage.setBoolean(3, einstellung.tafel());
            if (einstellung.erinnertAm().isPresent()) {
                anfrage.setTimestamp(4, Timestamp.from(einstellung.erinnertAm().get()),
                        Datenbank.utcKalender());
            } else {
                anfrage.setNull(4, Types.TIMESTAMP);
            }
            anfrage.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Mitgliedseinstellung nicht schreibbar: "
                    + einstellung.spieler(), fehler);
        }
    }

    @Override
    public java.util.List<UUID> mitTafel() {
        java.util.List<UUID> spieler = new java.util.ArrayList<>();
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                "SELECT spieler FROM mitglied_einstellung WHERE tafel = TRUE"
                        + " ORDER BY spieler")) {
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                while (ergebnis.next()) {
                    spieler.add(UUID.fromString(ergebnis.getString("spieler")));
                }
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Stiftertafel nicht lesbar", fehler);
        }
        return java.util.List.copyOf(spieler);
    }
}
