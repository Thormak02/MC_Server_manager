package de.freimarken.daten;

import de.freimarken.kern.Fertigkeitsablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Erfahrung je Spieler und Grundberuf in MariaDB [11.12.2026, C39] - Tabelle
 * {@code fertigkeiten}. Hinzuzaehlen ist EIN Upsert mit {@code erfahrung + VALUES(...)}.
 */
public final class MariaFertigkeiten implements Fertigkeitsablage {

    private static final String LESEN =
            "SELECT beruf, erfahrung FROM fertigkeiten WHERE spieler = ?";

    private static final String ADDIEREN =
            "INSERT INTO fertigkeiten (spieler, beruf, erfahrung) VALUES (?, ?, ?)"
                    + " ON DUPLICATE KEY UPDATE erfahrung = erfahrung + VALUES(erfahrung)";

    /** [J42] Die Kurve: EINE Zeile unter dem festen Schluessel 1. */
    private static final String KURVE_LESEN =
            "SELECT basis, zuwachs, hoechststufe FROM fertigkeit_kurve WHERE id = 1";

    private static final String KURVE_SCHREIBEN =
            "INSERT INTO fertigkeit_kurve (id, basis, zuwachs, hoechststufe) VALUES (1, ?, ?, ?)"
                    + " ON DUPLICATE KEY UPDATE basis = VALUES(basis), zuwachs = VALUES(zuwachs),"
                    + " hoechststufe = VALUES(hoechststufe)";

    private final Datenbank datenbank;

    public MariaFertigkeiten(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public Map<String, Long> lies(UUID wer) {
        if (wer == null) {
            throw new IllegalArgumentException("Ohne Spieler keine Erfahrung");
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LESEN)) {
            a.setString(1, wer.toString());
            Map<String, Long> stand = new HashMap<>();
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    stand.put(e.getString("beruf"), e.getLong("erfahrung"));
                }
            }
            return Map.copyOf(stand);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Erfahrung nicht lesbar: " + wer, fehler);
        }
    }

    @Override
    public void addiere(UUID wer, String beruf, long erfahrung) {
        Fertigkeitsablage.pruefe(wer, beruf, erfahrung);
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ADDIEREN)) {
            a.setString(1, wer.toString());
            a.setString(2, beruf);
            a.setLong(3, erfahrung);
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Erfahrung nicht geschrieben: " + wer + " "
                    + beruf, fehler);
        }
    }

    @Override
    public Optional<Kurve> liesKurve() {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(KURVE_LESEN);
             ResultSet e = a.executeQuery()) {
            if (!e.next()) {
                return Optional.empty();
            }
            return Optional.of(new Kurve(e.getInt("basis"), e.getInt("zuwachs"),
                    e.getInt("hoechststufe")));
        } catch (SQLException fehler) {
            throw new IllegalStateException("Fertigkeitskurve nicht lesbar", fehler);
        }
    }

    @Override
    public void schreibeKurve(Kurve kurve) {
        if (kurve == null) {
            throw new IllegalArgumentException("Ohne Kurve nichts zu schreiben");
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(KURVE_SCHREIBEN)) {
            a.setInt(1, kurve.basis());
            a.setInt(2, kurve.zuwachs());
            a.setInt(3, kurve.hoechststufe());
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Fertigkeitskurve nicht geschrieben", fehler);
        }
    }
}
