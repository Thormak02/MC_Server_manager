package de.freimarken.daten;

import de.freimarken.kern.Vorratsablage;
import de.freimarken.kern.Vorratsart;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * Der Vorrat an Verbrauchsware in MariaDB [10.12.2026, A28] - Tabelle
 * {@code kosmetik_vorrat}, je Traeger und Posten eine Zeile. Verbraucht wird mit EINER
 * bedingten Anweisung ({@code AND ladungen > 0}): zwei gleichzeitige Verbraeuche der letzten
 * Ladung treffen die Zeile nur einmal, und der Bestand geht nie unter 0. Der Schalter je
 * Art [A33] liegt in {@code vorrat_schalter}; geschrieben wird er nur beim Schalten.
 */
public final class MariaVorrat implements Vorratsablage {

    private static final String LESEN =
            "SELECT ladungen FROM kosmetik_vorrat WHERE traeger = ? AND posten = ?";

    private static final String HINZU =
            "INSERT INTO kosmetik_vorrat (traeger, posten, ladungen, zuletzt) VALUES (?, ?, ?, ?)"
                    + " ON DUPLICATE KEY UPDATE ladungen = ladungen + VALUES(ladungen),"
                    + " zuletzt = VALUES(zuletzt)";

    /**
     * Dazu nur bis zum Deckel [35j-2] - die Bedingung steht IN der Anweisung, damit zwei
     * gleichzeitige Kaeufe nicht beide unter dem Deckel lesen und beide schreiben.
     */
    private static final String HINZU_BIS_DECKEL =
            "UPDATE kosmetik_vorrat SET ladungen = ladungen + ?, zuletzt = ?"
                    + " WHERE traeger = ? AND posten = ? AND (? = 0 OR ladungen + ? <= ?)";

    /** Die erste Zeile eines Traegers [35j-2]; eine gleichzeitige zweite scheitert am Schluessel. */
    private static final String NEU =
            "INSERT INTO kosmetik_vorrat (traeger, posten, ladungen, zuletzt) VALUES (?, ?, ?, ?)";

    private static final String GIBT_ES =
            "SELECT 1 FROM kosmetik_vorrat WHERE traeger = ? AND posten = ?";

    private static final String VERBRAUCHEN =
            "UPDATE kosmetik_vorrat SET ladungen = ladungen - 1, zuletzt = ?"
                    + " WHERE traeger = ? AND posten = ? AND ladungen > 0";

    /** Der Schalter [A33] - eine fehlende Zeile heisst an. */
    private static final String SCHALTER_LESEN =
            "SELECT an FROM vorrat_schalter WHERE traeger = ? AND posten = ?";

    private static final String SCHALTEN =
            "INSERT INTO vorrat_schalter (traeger, posten, an) VALUES (?, ?, ?)"
                    + " ON DUPLICATE KEY UPDATE an = VALUES(an)";

    private final Datenbank datenbank;

    public MariaVorrat(Datenbank datenbank) {
        this.datenbank = datenbank;
    }

    @Override
    public int gib(UUID traeger, Vorratsart art) {
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(LESEN)) {
            anfrage.setString(1, Objects.requireNonNull(traeger, "traeger").toString());
            anfrage.setString(2, Objects.requireNonNull(art, "art").posten());
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                return ergebnis.next() ? ergebnis.getInt("ladungen") : 0;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Vorrat nicht lesbar: " + traeger + " "
                    + art.posten(), fehler);
        }
    }

    @Override
    public int fuegeHinzu(UUID traeger, Vorratsart art, int ladungen, Instant jetzt) {
        Vorratsablage.pruefeMenge(ladungen);
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(HINZU)) {
            anfrage.setString(1, Objects.requireNonNull(traeger, "traeger").toString());
            anfrage.setString(2, Objects.requireNonNull(art, "art").posten());
            anfrage.setInt(3, ladungen);
            anfrage.setTimestamp(4, Timestamp.from(Objects.requireNonNull(jetzt, "jetzt")),
                    Datenbank.utcKalender());
            anfrage.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Vorrat nicht erhoeht: " + traeger + " "
                    + art.posten(), fehler);
        }
        return gib(traeger, art);
    }

    /**
     * Erst das bedingte UPDATE; trifft es nichts, fehlt die Zeile oder der Deckel ist
     * erreicht. Fehlt sie, wird sie eingefuegt - legt ein gleichzeitiger Kauf sie zuerst an,
     * scheitert das am Schluessel, und das bedingte UPDATE kommt noch einmal [35j-2].
     */
    @Override
    public OptionalInt fuegeHinzuHoechstens(UUID traeger, Vorratsart art, int mehr, int hoechst,
                                            Instant jetzt) {
        Vorratsablage.pruefeMenge(mehr);
        Vorratsablage.pruefeDeckel(hoechst);
        String wer = Objects.requireNonNull(traeger, "traeger").toString();
        String posten = Objects.requireNonNull(art, "art").posten();
        Timestamp zeit = Timestamp.from(Objects.requireNonNull(jetzt, "jetzt"));
        if (Vorratsablage.ueberDeckel(0, mehr, hoechst)) {
            return OptionalInt.empty();
        }
        try {
            for (int versuch = 0; versuch < 2; versuch++) {
                try (PreparedStatement anfrage =
                             datenbank.verbindung().prepareStatement(HINZU_BIS_DECKEL)) {
                    anfrage.setInt(1, mehr);
                    anfrage.setTimestamp(2, zeit, Datenbank.utcKalender());
                    anfrage.setString(3, wer);
                    anfrage.setString(4, posten);
                    anfrage.setInt(5, hoechst);
                    anfrage.setInt(6, mehr);
                    anfrage.setInt(7, hoechst);
                    if (anfrage.executeUpdate() == 1) {
                        return OptionalInt.of(gib(traeger, art));
                    }
                }
                try (PreparedStatement anfrage =
                             datenbank.verbindung().prepareStatement(GIBT_ES)) {
                    anfrage.setString(1, wer);
                    anfrage.setString(2, posten);
                    try (ResultSet ergebnis = anfrage.executeQuery()) {
                        if (ergebnis.next()) {
                            return OptionalInt.empty();
                        }
                    }
                }
                try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(NEU)) {
                    anfrage.setString(1, wer);
                    anfrage.setString(2, posten);
                    anfrage.setInt(3, mehr);
                    anfrage.setTimestamp(4, zeit, Datenbank.utcKalender());
                    anfrage.executeUpdate();
                    return OptionalInt.of(gib(traeger, art));
                } catch (SQLIntegrityConstraintViolationException zuerst) {
                    // Ein gleichzeitiger Kauf hat die Zeile angelegt - noch einmal bedingt.
                }
            }
            return OptionalInt.empty();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Vorrat nicht erhoeht: " + traeger + " "
                    + art.posten(), fehler);
        }
    }

    @Override
    public boolean verbrauche(UUID traeger, Vorratsart art, Instant jetzt) {
        try (PreparedStatement anfrage =
                     datenbank.verbindung().prepareStatement(VERBRAUCHEN)) {
            anfrage.setTimestamp(1, Timestamp.from(Objects.requireNonNull(jetzt, "jetzt")),
                    Datenbank.utcKalender());
            anfrage.setString(2, Objects.requireNonNull(traeger, "traeger").toString());
            anfrage.setString(3, Objects.requireNonNull(art, "art").posten());
            return anfrage.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Vorrat nicht verbraucht: " + traeger + " "
                    + art.posten(), fehler);
        }
    }

    @Override
    public boolean schalterAn(UUID traeger, Vorratsart art) {
        try (PreparedStatement anfrage =
                     datenbank.verbindung().prepareStatement(SCHALTER_LESEN)) {
            anfrage.setString(1, Objects.requireNonNull(traeger, "traeger").toString());
            anfrage.setString(2, Objects.requireNonNull(art, "art").posten());
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                return !ergebnis.next() || ergebnis.getBoolean("an");
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Vorratsschalter nicht lesbar: " + traeger + " "
                    + art.posten(), fehler);
        }
    }

    @Override
    public void schalte(UUID traeger, Vorratsart art, boolean an) {
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(SCHALTEN)) {
            anfrage.setString(1, Objects.requireNonNull(traeger, "traeger").toString());
            anfrage.setString(2, Objects.requireNonNull(art, "art").posten());
            anfrage.setBoolean(3, an);
            anfrage.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Vorratsschalter nicht gesetzt: " + traeger + " "
                    + art.posten(), fehler);
        }
    }
}
