package de.freimarken.daten;

import de.freimarken.kern.Mitgliedsablage;
import de.freimarken.kern.Mitgliedsbeleg;
import de.freimarken.kern.Mitgliedsrecht;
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
 * Mitgliedsrechte und ihre Belege in MariaDB [08.12.2026, Teil 8 M1] - die zweite
 * Umsetzung von {@link Mitgliedsablage}, geprueft von {@code MitgliedsVertrag}.
 *
 * <p><b>{@link #setze} ist EINE Transaktion</b>: erst den Beleg (beleg, knoten) mit
 * {@code FOR UPDATE} lesen - steht er da, wird verglichen und nichts geschrieben; sonst
 * Beleg einfuegen und das Recht per Upsert auf das gesendete Ende setzen (kein Maximum).
 * Ein Wurf dazwischen nimmt das {@code rollback} im {@code catch} zurueck - es ist die
 * tragende Zeile, denn das {@code setAutoCommit} im {@code finally} schriebe sonst einen
 * Beleg ohne Recht fest, und der Manager hielte den Befehl fuer angekommen.
 *
 * <p>Laufen zwei gleiche Befehle gleichzeitig, stoesst der zweite beim Einfuegen auf den
 * Primaerschluessel; er wirft dann und meldet GESTOERT, und der Manager liest den Beleg
 * des ersten. Zeiten ueber {@link Datenbank#utcKalender()}.
 */
public final class MariaMitglieder implements Mitgliedsablage {

    private static final String BELEG_LESEN = "SELECT spieler, bis FROM mitgliedsbelege"
            + " WHERE beleg = ? AND knoten = ? FOR UPDATE";

    private static final String BELEG_EINFUEGEN = "INSERT INTO mitgliedsbelege"
            + " (beleg, knoten, spieler, bis, am) VALUES (?, ?, ?, ?, ?)";

    private static final String RECHT_SETZEN = "INSERT INTO mitgliedsrechte"
            + " (spieler, knoten, bis, beleg, geaendert_am) VALUES (?, ?, ?, ?, ?)"
            + " ON DUPLICATE KEY UPDATE bis = VALUES(bis), beleg = VALUES(beleg),"
            + " geaendert_am = VALUES(geaendert_am)";

    /** Die Spalten namentlich und nie {@code SELECT *}. */
    private static final String RECHTE_LESEN = "SELECT spieler, knoten, bis, beleg,"
            + " geaendert_am FROM mitgliedsrechte WHERE spieler = ? ORDER BY knoten";

    private final Datenbank datenbank;

    public MariaMitglieder(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public Ergebnis setze(Mitgliedsbeleg beleg) {
        Mitgliedsablage.pruefePflichten(beleg);
        return setze(beleg, true);
    }

    /**
     * Ein Versuch. {@code nochmal}: Zwei gleiche Befehle zur selben Zeit sehen beide
     * keinen Beleg, und der zweite scheitert beim INSERT [08.12.2026, C2] - unter
     * READ COMMITTED am Schluessel (SQLState 23), unter dem InnoDB-Standard REPEATABLE
     * READ an der Lueckensperre beider FOR UPDATE als Verklemmung (SQLState 40001). Das
     * ist kein Stoerfall: EINMAL neu lesen, dann GLEICH oder ABWEICHEND wie beim
     * gewoehnlichen zweiten Befehl. Im Plugin selbst kann es nicht vorkommen (eine
     * gemeinsame Verbindung, Konsolenbefehle nacheinander im Hauptfaden) - der Riegel
     * gilt einem zweiten Schreiber an derselben Datenbank.
     */
    private Ergebnis setze(Mitgliedsbeleg beleg, boolean nochmal) {
        Ergebnis[] ergebnis = {null};
        try {
            inTransaktion(c -> {
                try (PreparedStatement lies = c.prepareStatement(BELEG_LESEN)) {
                    lies.setString(1, beleg.beleg());
                    lies.setString(2, beleg.knoten());
                    try (ResultSet da = lies.executeQuery()) {
                        if (da.next()) {
                            Instant bis = da.getTimestamp("bis", Datenbank.utcKalender())
                                    .toInstant();
                            ergebnis[0] = beleg.spieler().toString()
                                    .equals(da.getString("spieler"))
                                    && beleg.bis().equals(bis)
                                    ? Ergebnis.GLEICH : Ergebnis.ABWEICHEND;
                            return;
                        }
                    }
                }
                try (PreparedStatement zeile = c.prepareStatement(BELEG_EINFUEGEN)) {
                    zeile.setString(1, beleg.beleg());
                    zeile.setString(2, beleg.knoten());
                    zeile.setString(3, beleg.spieler().toString());
                    zeile.setTimestamp(4, Timestamp.from(beleg.bis()),
                            Datenbank.utcKalender());
                    zeile.setTimestamp(5, Timestamp.from(beleg.am()),
                            Datenbank.utcKalender());
                    zeile.executeUpdate();
                }
                try (PreparedStatement zeile = c.prepareStatement(RECHT_SETZEN)) {
                    zeile.setString(1, beleg.spieler().toString());
                    zeile.setString(2, beleg.knoten());
                    zeile.setTimestamp(3, Timestamp.from(beleg.bis()),
                            Datenbank.utcKalender());
                    zeile.setString(4, beleg.beleg());
                    zeile.setTimestamp(5, Timestamp.from(beleg.am()),
                            Datenbank.utcKalender());
                    zeile.executeUpdate();
                }
                ergebnis[0] = Ergebnis.NEU;
            });
        } catch (SQLException fehler) {
            if (nochmal && istZeitgleicherZweiter(fehler)) {
                return setze(beleg, false);
            }
            throw new IllegalStateException("Datenbankfehler beim Setzen des Belegs "
                    + beleg.beleg() + " (" + beleg.knoten() + ") - nichts geaendert",
                    fehler);
        }
        return ergebnis[0];
    }

    @Override
    public List<Mitgliedsrecht> gueltige(UUID spieler, Instant jetzt) {
        if (jetzt == null) {
            throw new IllegalArgumentException("Ohne Zeitpunkt gilt nichts");
        }
        List<Mitgliedsrecht> gilt = new ArrayList<>();
        for (Mitgliedsrecht recht : alle(spieler)) {
            if (recht.giltAm(jetzt)) {
                gilt.add(recht);
            }
        }
        return List.copyOf(gilt);
    }

    @Override
    public List<Mitgliedsrecht> alle(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es nichts zu lesen");
        }
        try (PreparedStatement anfrage = datenbank.verbindung()
                .prepareStatement(RECHTE_LESEN)) {
            anfrage.setString(1, spieler.toString());
            List<Mitgliedsrecht> rechte = new ArrayList<>();
            try (ResultSet zeile = anfrage.executeQuery()) {
                while (zeile.next()) {
                    rechte.add(new Mitgliedsrecht(
                            UUID.fromString(zeile.getString("spieler")),
                            zeile.getString("knoten"),
                            zeile.getTimestamp("bis", Datenbank.utcKalender()).toInstant(),
                            zeile.getString("beleg"),
                            zeile.getTimestamp("geaendert_am", Datenbank.utcKalender())
                                    .toInstant()));
                }
            }
            return List.copyOf(rechte);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler beim Lesen der"
                    + " Mitgliedsrechte von " + spieler, fehler);
        }
    }

    /**
     * Der Beleg kam zeitgleich ein zweites Mal: Integritaetsfehler (SQLState 23...) oder
     * Verklemmung (40001) - beides heisst "neu lesen", nichts ist geschrieben.
     */
    static boolean istZeitgleicherZweiter(SQLException fehler) {
        String zustand = fehler.getSQLState();
        return fehler instanceof java.sql.SQLIntegrityConstraintViolationException
                || (zustand != null && (zustand.startsWith("23") || zustand.equals("40001")));
    }

    /** Was in einer Transaktion zu tun ist. */
    private interface Arbeit {
        void tue(Connection c) throws SQLException;
    }

    /** Nach dem Muster aus {@code MariaFreischaltungen.inTransaktion}. */
    private void inTransaktion(Arbeit arbeit) throws SQLException {
        Connection c = datenbank.verbindung();
        boolean vorherAutomatisch = c.getAutoCommit();
        c.setAutoCommit(false);
        try {
            arbeit.tue(c);
            c.commit();
        } catch (SQLException | RuntimeException fehler) {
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
    }
}
