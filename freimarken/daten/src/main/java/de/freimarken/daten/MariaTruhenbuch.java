package de.freimarken.daten;

import de.freimarken.kern.Blockort;
import de.freimarken.kern.Blockzeile;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Truhenbuchablage;
import de.freimarken.kern.Truhenzeile;
import java.sql.Connection;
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
 * laeuft in EINER Transaktion je Happen von {@link #HAPPEN} Nummern [A43]: erst
 * {@code SELECT ... AND zurueckgenommen = 0 ... FOR UPDATE} (sperrt genau die offenen
 * Zeilen; ein zweiter Lauf wartet und liest danach den neuen Stand), dann EIN
 * {@code UPDATE ... IN (...)} ueber genau diese Nummern. Zurueck kommen nur die
 * gesperrten und umgestellten Nummern - darauf ruht die Dupe-Sicherheit des Rueckwegs.
 * Frueher lief je Nummer ein eigenes UPDATE; bei tausenden Zeilen stand der Hauptfaden.
 */
public final class MariaTruhenbuch implements Truhenbuchablage {

    private static final String SPALTEN =
            "id, zeitpunkt, spieler, welt, x, y, z, ware, gestalt, menge";
    private static final String EINFUEGEN = "INSERT INTO truhenbuch (zeitpunkt, spieler,"
            + " welt, x, y, z, ware, gestalt, menge) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
    private static final String LESEN_ORT = "SELECT " + SPALTEN + " FROM truhenbuch"
            + " WHERE welt = ? AND x = ? AND y = ? AND z = ?"
            + " ORDER BY zeitpunkt DESC, id DESC LIMIT ?";
    // Getrennt nach Taeter [A43n-Behebung]: NIEMAND sind die Trichterzeilen.
    private static final String LESEN_ORT_SPIELER = "SELECT " + SPALTEN + " FROM truhenbuch"
            + " WHERE welt = ? AND x = ? AND y = ? AND z = ? AND spieler <> ?"
            + " ORDER BY zeitpunkt DESC, id DESC LIMIT ?";
    private static final String LESEN_ORT_NIEMAND = "SELECT " + SPALTEN + " FROM truhenbuch"
            + " WHERE welt = ? AND x = ? AND y = ? AND z = ? AND spieler = ?"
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
    /** Je Happen: erst die offenen Nummern sperren, dann genau sie umstellen [A43]. */
    private static final String SPERREN_OFFEN = "SELECT id FROM truhenbuch WHERE"
            + " zurueckgenommen = 0 AND id IN (%s) FOR UPDATE";
    private static final String MERKEN_HAPPEN = "UPDATE truhenbuch SET zurueckgenommen = 1"
            + " WHERE zurueckgenommen = 0 AND id IN (%s)";
    /** So viele Nummern stehen hoechstens in EINER IN-Liste. */
    static final int HAPPEN = 500;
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
    public List<Truhenzeile> amOrt(Blockort ort, int hoechstens, boolean ohneTaeter) {
        if (ort == null) {
            throw new IllegalArgumentException("Ohne Ort keine Frage an das Truhenbuch");
        }
        pruefeGrenze(hoechstens);
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(
                ohneTaeter ? LESEN_ORT_NIEMAND : LESEN_ORT_SPIELER)) {
            anfrage.setString(1, ort.welt());
            anfrage.setInt(2, ort.x());
            anfrage.setInt(3, ort.y());
            anfrage.setInt(4, ort.z());
            anfrage.setString(5, Blockzeile.NIEMAND.toString());
            anfrage.setInt(6, hoechstens);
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
        List<Long> gesucht = new ArrayList<>();
        java.util.Set<Long> gesehen = new java.util.HashSet<>();
        for (Long nummer : nummern) {
            if (nummer != null && gesehen.add(nummer)) {
                gesucht.add(nummer);
            }
        }
        try {
            Connection c = datenbank.verbindung();
            boolean vorherAutomatisch = c.getAutoCommit();
            if (!vorherAutomatisch) {
                // Schon in einer Transaktion (Datenbankzug): deren Rahmen gilt, hier
                // weder commit noch rollback - sonst schriebe der Zug halb fest.
                return List.copyOf(merkeIn(c, gesucht));
            }
            c.setAutoCommit(false);
            try {
                umgestellt.addAll(merkeIn(c, gesucht));
                c.commit();
            } catch (SQLException | RuntimeException fehler) {
                // Tragend: Ohne rollback stuenden halb gemerkte Happen als
                // zurueckgenommen, ohne dass der Rueckweg sie je bearbeitet.
                try {
                    c.rollback();
                } catch (SQLException beimZuruecknehmen) {
                    fehler.addSuppressed(beimZuruecknehmen);
                }
                throw fehler;
            } finally {
                try {
                    c.setAutoCommit(vorherAutomatisch);
                } catch (SQLException beimZuruecksetzen) {
                    datenbank.verwerfen();
                }
            }
            return List.copyOf(umgestellt);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Truhenbuch: Zurueckgenommen nicht merkbar ("
                    + fehler.getClass().getSimpleName() + ")", fehler);
        }
    }

    /**
     * Je Happen sperren und umstellen; Antwort in der Reihenfolge der Anfrage, nur die
     * gesperrten (= von DIESEM Lauf umgestellten) Nummern.
     */
    private static List<Long> merkeIn(Connection c, List<Long> gesucht)
            throws SQLException {
        List<Long> umgestellt = new ArrayList<>();
        for (int ab = 0; ab < gesucht.size(); ab += HAPPEN) {
            List<Long> happen = gesucht.subList(ab, Math.min(gesucht.size(), ab + HAPPEN));
            java.util.Set<Long> gesperrt = new java.util.HashSet<>(sperreOffene(c, happen));
            if (gesperrt.isEmpty()) {
                continue;
            }
            List<Long> treffer = new ArrayList<>();
            for (Long nummer : happen) {
                if (gesperrt.contains(nummer)) {
                    treffer.add(nummer);
                }
            }
            try (PreparedStatement anfrage = c.prepareStatement(
                    String.format(MERKEN_HAPPEN, platzhalter(treffer.size())))) {
                for (int i = 0; i < treffer.size(); i++) {
                    anfrage.setLong(i + 1, treffer.get(i));
                }
                int gestellt = anfrage.executeUpdate();
                if (gestellt != treffer.size()) {
                    // Die Sperre haelt die Zeilen - stimmt die Zahl nicht, ist etwas
                    // faul; lieber nichts zusagen als zu viel (der Aufrufer rollt zurueck).
                    throw new SQLException("Truhenbuch: " + treffer.size()
                            + " gesperrt, aber " + gestellt + " umgestellt");
                }
            }
            umgestellt.addAll(treffer);
        }
        return umgestellt;
    }

    /** Sperrt die noch offenen Nummern dieses Happens und gibt sie zurueck. */
    private static List<Long> sperreOffene(Connection c, List<Long> happen)
            throws SQLException {
        List<Long> gesperrt = new ArrayList<>();
        try (PreparedStatement anfrage = c.prepareStatement(
                String.format(SPERREN_OFFEN, platzhalter(happen.size())))) {
            for (int i = 0; i < happen.size(); i++) {
                anfrage.setLong(i + 1, happen.get(i));
            }
            try (ResultSet treffer = anfrage.executeQuery()) {
                while (treffer.next()) {
                    gesperrt.add(treffer.getLong(1));
                }
            }
        }
        return gesperrt;
    }

    private static String platzhalter(int anzahl) {
        return String.join(", ", java.util.Collections.nCopies(anzahl, "?"));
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
