package de.freimarken.daten;

import de.freimarken.kern.Blockort;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Truhenbuchablage;
import de.freimarken.kern.Truhenzeile;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Das Truhenbuch in MariaDB, Tabelle {@code truhenbuch} (Schritt 114) [12.12.2026, G42].
 *
 * <p>Zeitspalten ueber {@link Datenbank#utcKalender()} wie im Blockbuch. Das Merken
 * laeuft je Nummer mit {@code WHERE zurueckgenommen = 0}: Nur eine Anweisung, die
 * wirklich eine Zeile umgestellt hat, gibt ihre Nummer zurueck - darauf ruht die
 * Dupe-Sicherheit des Rueckwegs.
 */
public final class MariaTruhenbuch implements Truhenbuchablage {

    private static final String SPALTEN =
            "id, zeitpunkt, spieler, welt, x, y, z, ware, gestalt, menge";
    private static final String EINFUEGEN = "INSERT INTO truhenbuch (zeitpunkt, spieler,"
            + " welt, x, y, z, ware, gestalt, menge) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
    private static final String LESEN_ORT = "SELECT " + SPALTEN + " FROM truhenbuch"
            + " WHERE welt = ? AND x = ? AND y = ? AND z = ?"
            + " ORDER BY zeitpunkt DESC, id DESC LIMIT ?";
    private static final String LESEN_SPIELER = "SELECT " + SPALTEN + " FROM truhenbuch"
            + " WHERE spieler = ? ORDER BY zeitpunkt DESC, id DESC LIMIT ?";
    private static final String AUFRAEUMEN = "DELETE FROM truhenbuch WHERE zeitpunkt < ?"
            + " ORDER BY zeitpunkt LIMIT ?";
    private static final String LESEN_BEREICH = "SELECT " + SPALTEN + " FROM truhenbuch"
            + " WHERE welt = ? AND x BETWEEN ? AND ? AND y BETWEEN ? AND ?"
            + " AND z BETWEEN ? AND ? AND zeitpunkt BETWEEN ? AND ?"
            + " AND zurueckgenommen = 0 AND (? IS NULL OR spieler = ?)"
            + " ORDER BY zeitpunkt ASC, id ASC LIMIT ?";
    private static final String MERKEN = "UPDATE truhenbuch SET zurueckgenommen = 1"
            + " WHERE id = ? AND zurueckgenommen = 0";
    private static final String FREIGEBEN = "UPDATE truhenbuch SET zurueckgenommen = 0"
            + " WHERE id = ?";

    private final Datenbank datenbank;

    public MariaTruhenbuch(Datenbank datenbank) {
        this.datenbank = datenbank;
    }

    @Override
    public int schreibe(List<Truhenzeile> zeilen) {
        if (zeilen == null) {
            throw new IllegalArgumentException("Nichts ist keine Liste von Zeilen");
        }
        for (Truhenzeile zeile : zeilen) {
            if (zeile == null) {
                throw new IllegalArgumentException("Eine Zeile, die nichts ist");
            }
        }
        if (zeilen.isEmpty()) {
            return 0;
        }
        try (PreparedStatement anfrage =
                     datenbank.verbindung().prepareStatement(EINFUEGEN)) {
            for (Truhenzeile zeile : zeilen) {
                anfrage.setTimestamp(1, Timestamp.from(zeile.zeitpunkt()),
                        Datenbank.utcKalender());
                anfrage.setString(2, zeile.spieler().toString());
                anfrage.setString(3, zeile.ort().welt());
                anfrage.setInt(4, zeile.ort().x());
                anfrage.setInt(5, zeile.ort().y());
                anfrage.setInt(6, zeile.ort().z());
                anfrage.setString(7, zeile.ware());
                anfrage.setString(8, zeile.gestalt());
                anfrage.setInt(9, zeile.menge());
                anfrage.addBatch();
            }
            int geschrieben = 0;
            for (int je : anfrage.executeBatch()) {
                if (je > 0 || je == java.sql.Statement.SUCCESS_NO_INFO) {
                    geschrieben++;
                }
            }
            return geschrieben;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Truhenbuch nicht schreibbar ("
                    + zeilen.size() + " Zeilen)", fehler);
        }
    }

    @Override
    public List<Truhenzeile> amOrt(Blockort ort, int hoechstens) {
        if (ort == null) {
            throw new IllegalArgumentException("Ohne Ort keine Frage an das Truhenbuch");
        }
        pruefeGrenze(hoechstens);
        try (PreparedStatement anfrage =
                     datenbank.verbindung().prepareStatement(LESEN_ORT)) {
            anfrage.setString(1, ort.welt());
            anfrage.setInt(2, ort.x());
            anfrage.setInt(3, ort.y());
            anfrage.setInt(4, ort.z());
            anfrage.setInt(5, hoechstens);
            return gelesen(anfrage);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Truhenbuch nicht lesbar am Ort " + ort, fehler);
        }
    }

    @Override
    public List<Truhenzeile> vonSpieler(UUID spieler, int hoechstens) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler keine Frage an das"
                    + " Truhenbuch");
        }
        pruefeGrenze(hoechstens);
        try (PreparedStatement anfrage =
                     datenbank.verbindung().prepareStatement(LESEN_SPIELER)) {
            anfrage.setString(1, spieler.toString());
            anfrage.setInt(2, hoechstens);
            return gelesen(anfrage);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Truhenbuch nicht lesbar fuer Spieler "
                    + spieler, fehler);
        }
    }

    @Override
    public int raeumeAuf(Instant aelterAls, int hoechstens) {
        if (aelterAls == null) {
            throw new IllegalArgumentException("Ohne Grenze wuerde alles geloescht");
        }
        pruefeGrenze(hoechstens);
        try (PreparedStatement anfrage =
                     datenbank.verbindung().prepareStatement(AUFRAEUMEN)) {
            anfrage.setTimestamp(1, Timestamp.from(aelterAls), Datenbank.utcKalender());
            anfrage.setInt(2, hoechstens);
            return anfrage.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Truhenbuch nicht aufraeumbar", fehler);
        }
    }

    @Override
    public List<Truhenzeile> offene(String welt, Quader kasten, Instant von, Instant bis,
                                    UUID spieler, int hoechstens) {
        if (welt == null || welt.isBlank() || kasten == null) {
            throw new IllegalArgumentException("Ohne Welt und Kasten kein Bereich");
        }
        if (von == null || bis == null || bis.isBefore(von)) {
            throw new IllegalArgumentException("Das Fenster fehlt oder liegt verkehrt");
        }
        pruefeGrenze(hoechstens);
        try (PreparedStatement anfrage =
                     datenbank.verbindung().prepareStatement(LESEN_BEREICH)) {
            anfrage.setString(1, welt);
            anfrage.setInt(2, kasten.vonX());
            anfrage.setInt(3, kasten.bisX());
            anfrage.setInt(4, kasten.vonY());
            anfrage.setInt(5, kasten.bisY());
            anfrage.setInt(6, kasten.vonZ());
            anfrage.setInt(7, kasten.bisZ());
            anfrage.setTimestamp(8, Timestamp.from(von), Datenbank.utcKalender());
            anfrage.setTimestamp(9, Timestamp.from(bis), Datenbank.utcKalender());
            String wer = spieler == null ? null : spieler.toString();
            anfrage.setString(10, wer);
            anfrage.setString(11, wer);
            anfrage.setInt(12, hoechstens);
            return gelesen(anfrage);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Truhenbuch nicht lesbar im Bereich", fehler);
        }
    }

    @Override
    public List<Long> merkeZurueckgenommen(List<Long> nummern) {
        if (nummern == null) {
            throw new IllegalArgumentException("Nichts ist keine Liste von Nummern");
        }
        List<Long> umgestellt = new ArrayList<>();
        if (nummern.isEmpty()) {
            return umgestellt;
        }
        try (PreparedStatement anfrage =
                     datenbank.verbindung().prepareStatement(MERKEN)) {
            for (Long nummer : nummern) {
                if (nummer == null) {
                    continue;
                }
                anfrage.setLong(1, nummer);
                if (anfrage.executeUpdate() == 1) {
                    umgestellt.add(nummer);
                }
            }
            return List.copyOf(umgestellt);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Truhenbuch: Zurueckgenommen nicht merkbar - "
                    + umgestellt.size() + " schon umgestellt", fehler);
        }
    }

    @Override
    public void gibFrei(List<Long> nummern) {
        if (nummern == null) {
            throw new IllegalArgumentException("Nichts ist keine Liste von Nummern");
        }
        if (nummern.isEmpty()) {
            return;
        }
        try (PreparedStatement anfrage =
                     datenbank.verbindung().prepareStatement(FREIGEBEN)) {
            for (Long nummer : nummern) {
                if (nummer == null) {
                    continue;
                }
                anfrage.setLong(1, nummer);
                anfrage.addBatch();
            }
            anfrage.executeBatch();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Truhenbuch: " + nummern.size()
                    + " Zeilen nicht freigebbar", fehler);
        }
    }

    private static List<Truhenzeile> gelesen(PreparedStatement anfrage)
            throws SQLException {
        List<Truhenzeile> zeilen = new ArrayList<>();
        try (ResultSet ergebnis = anfrage.executeQuery()) {
            while (ergebnis.next()) {
                zeilen.add(new Truhenzeile(ergebnis.getLong("id"),
                        ergebnis.getTimestamp("zeitpunkt", Datenbank.utcKalender())
                                .toInstant(),
                        UUID.fromString(ergebnis.getString("spieler")),
                        new Blockort(ergebnis.getString("welt"), ergebnis.getInt("x"),
                                ergebnis.getInt("y"), ergebnis.getInt("z")),
                        ergebnis.getString("ware"), ergebnis.getString("gestalt"),
                        ergebnis.getInt("menge")));
            }
        }
        return List.copyOf(zeilen);
    }

    private static void pruefeGrenze(int hoechstens) {
        if (hoechstens < 1) {
            throw new IllegalArgumentException("Die Grenze ist Pflicht und mindestens 1: "
                    + hoechstens);
        }
    }
}
