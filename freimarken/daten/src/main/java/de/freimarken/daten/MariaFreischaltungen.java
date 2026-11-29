package de.freimarken.daten;

import de.freimarken.kern.Freischaltablage;
import de.freimarken.kern.Freischaltbeleg;
import de.freimarken.kern.Gutschein;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Freischaltungen und Gutscheine in MariaDB - die zweite Umsetzung desselben Vertrags
 * (Plan 12b.7, Tabellen {@code freischaltungen} und {@code gutscheine}).
 *
 * <p>Was sie halten muss, steht in {@link Freischaltablage} und wird von
 * {@code FreischaltVertrag} geprueft, denselben Proben wie
 * {@code SpeicherFreischaltungen}.
 *
 * <p><b>Das Belegen ist eine TRANSAKTION aus einer oder zwei Anweisungen</b>: erst der
 * Beleg, beim Gutschein danach die Gutscheinzeile. Stoesst der Beleg auf seinen
 * Primaerschluessel, ist die Bestellung schon freigeschaltet - {@code false}, und nichts
 * ist geschrieben. Stoesst die GUTSCHEINZEILE auf ihren, gehoert der Hash einem anderen
 * Gutschein, und das {@code rollback} im {@code catch} nimmt den schon geschriebenen
 * Beleg zurueck. Das {@code rollback} ist die tragende Zeile: Das {@code setAutoCommit}
 * im {@code finally} schriebe eine offene Transaktion sonst fest, und die Bestellung
 * gaelte als erledigt, ohne dass sich ihr Code einloesen laesst.
 *
 * <p>Welcher der zwei Schluessel zusammenstiess, entscheidet die Reihenfolge und keine
 * Auswertung der Fehlermeldung: Der Beleg steht in seiner eigenen Anweisung, und nur
 * deren Wurf heisst "schon freigeschaltet".
 *
 * <p><b>Das Einloesen ist EIN {@code UPDATE ... WHERE code_hash = ? AND eingeloest_am
 * IS NULL}</b>, und die Zeilenzahl 1 ist der atomare Griff. Ein Lesen davor und ein
 * Schreiben danach liessen zwei gleichzeitige Einloesungen beide durch.
 *
 * <p><b>Weder Code noch Hash in einer Meldung</b>, nur die Bestellnummer. Zeiten ueber
 * {@link Datenbank#utcKalender()}, NULL ueber {@code setNull}.
 */
public final class MariaFreischaltungen implements Freischaltablage {

    private static final String BELEG_EINFUEGEN = "INSERT INTO freischaltungen"
            + " (bestellung, art, spieler, code_hash, goldmark, am)"
            + " VALUES (?, ?, ?, ?, ?, ?)";

    private static final String GUTSCHEIN_EINFUEGEN = "INSERT INTO gutscheine"
            + " (code_hash, goldmark, bestellung, angelegt_am, eingeloest_von,"
            + " eingeloest_am) VALUES (?, ?, ?, ?, NULL, NULL)";

    /** Die Spalten namentlich und nie {@code SELECT *}. */
    private static final String BELEG_LESEN = "SELECT bestellung, art, spieler,"
            + " code_hash, goldmark, am FROM freischaltungen WHERE bestellung = ?";

    private static final String GUTSCHEIN_LESEN = "SELECT code_hash, goldmark,"
            + " bestellung, angelegt_am, eingeloest_von, eingeloest_am FROM gutscheine"
            + " WHERE code_hash = ?";

    /** Der atomare Griff - siehe den Klassenkopf. */
    private static final String EINLOESEN = "UPDATE gutscheine SET eingeloest_von = ?,"
            + " eingeloest_am = ? WHERE code_hash = ? AND eingeloest_am IS NULL";

    private final Datenbank datenbank;

    public MariaFreischaltungen(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public boolean belege(Freischaltbeleg beleg) {
        Freischaltablage.pruefePflichten(beleg);
        boolean[] neu = {false};
        try {
            inTransaktion(c -> {
                try (PreparedStatement zeile = c.prepareStatement(BELEG_EINFUEGEN)) {
                    zeile.setString(1, beleg.bestellung());
                    zeile.setString(2, beleg.art().schluessel());
                    if (beleg.spieler() != null) {
                        zeile.setString(3, beleg.spieler().toString());
                    } else {
                        zeile.setNull(3, Types.CHAR);
                    }
                    if (beleg.codeHash() != null) {
                        zeile.setString(4, beleg.codeHash());
                    } else {
                        zeile.setNull(4, Types.CHAR);
                    }
                    zeile.setLong(5, beleg.goldmark());
                    zeile.setTimestamp(6, Timestamp.from(beleg.am()),
                            Datenbank.utcKalender());
                    zeile.executeUpdate();
                } catch (SQLIntegrityConstraintViolationException schonDa) {
                    // Die Bestellung hat ihren Beleg schon - die erste Zusage. Nichts
                    // ist geschrieben; die Transaktion endet ohne Aenderung.
                    return;
                }
                if (beleg.art() == Freischaltbeleg.Art.GUTSCHEIN) {
                    try (PreparedStatement zeile = c.prepareStatement(
                            GUTSCHEIN_EINFUEGEN)) {
                        zeile.setString(1, beleg.codeHash());
                        zeile.setLong(2, beleg.goldmark());
                        zeile.setString(3, beleg.bestellung());
                        zeile.setTimestamp(4, Timestamp.from(beleg.am()),
                                Datenbank.utcKalender());
                        zeile.executeUpdate();
                    }
                }
                neu[0] = true;
            });
        } catch (SQLIntegrityConstraintViolationException zusammenstoss) {
            // Der Hash gehoert einem anderen Gutschein - die dritte Zusage. Das rollback
            // hat den Beleg schon zurueckgenommen. Der Hash steht NICHT in der Meldung.
            throw new IllegalStateException("Der Gutschein der Bestellung "
                    + beleg.bestellung() + " stoesst auf einen vorhandenen - es ist"
                    + " nichts geaendert.", zusammenstoss);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler beim Belegen der"
                    + " Bestellung " + beleg.bestellung(), fehler);
        }
        return neu[0];
    }

    @Override
    public Optional<Freischaltbeleg> beleg(String bestellung) {
        if (bestellung == null) {
            throw new IllegalArgumentException("Ohne Bestellung gibt es nichts zu lesen");
        }
        try (PreparedStatement anfrage = datenbank.verbindung()
                .prepareStatement(BELEG_LESEN)) {
            anfrage.setString(1, bestellung);
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                if (!ergebnis.next()) {
                    return Optional.empty();
                }
                String spieler = ergebnis.getString("spieler");
                return Optional.of(new Freischaltbeleg(
                        ergebnis.getString("bestellung"),
                        Freischaltbeleg.Art.ausSchluessel(ergebnis.getString("art")),
                        spieler != null ? UUID.fromString(spieler) : null,
                        ergebnis.getString("code_hash"),
                        ergebnis.getLong("goldmark"),
                        ergebnis.getTimestamp("am", Datenbank.utcKalender())
                                .toInstant()));
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler beim Lesen des Belegs der"
                    + " Bestellung " + bestellung, fehler);
        }
    }

    @Override
    public Optional<Gutschein> gutschein(String codeHash) {
        if (codeHash == null) {
            throw new IllegalArgumentException("Ohne Hash gibt es nichts zu lesen");
        }
        try (PreparedStatement anfrage = datenbank.verbindung()
                .prepareStatement(GUTSCHEIN_LESEN)) {
            anfrage.setString(1, codeHash);
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                if (!ergebnis.next()) {
                    return Optional.empty();
                }
                String von = ergebnis.getString("eingeloest_von");
                Timestamp am = ergebnis.getTimestamp("eingeloest_am",
                        Datenbank.utcKalender());
                return Optional.of(new Gutschein(
                        ergebnis.getString("code_hash"),
                        ergebnis.getLong("goldmark"),
                        ergebnis.getString("bestellung"),
                        ergebnis.getTimestamp("angelegt_am", Datenbank.utcKalender())
                                .toInstant(),
                        von != null ? UUID.fromString(von) : null,
                        am != null ? am.toInstant() : null));
            }
        } catch (SQLException fehler) {
            // Der Hash steht NICHT in der Meldung - siehe den Klassenkopf.
            throw new IllegalStateException("Datenbankfehler beim Lesen eines"
                    + " Gutscheins", fehler);
        }
    }

    @Override
    public boolean beanspruche(String codeHash, UUID spieler, Instant am) {
        Freischaltablage.pruefePflichten(codeHash, spieler, am);
        try (PreparedStatement anfrage = datenbank.verbindung()
                .prepareStatement(EINLOESEN)) {
            anfrage.setString(1, spieler.toString());
            anfrage.setTimestamp(2, Timestamp.from(am), Datenbank.utcKalender());
            anfrage.setString(3, codeHash);
            return anfrage.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler beim Einloesen eines"
                    + " Gutscheins fuer " + spieler, fehler);
        }
    }

    /** Was in einer Transaktion zu tun ist. */
    private interface Arbeit {
        void tue(Connection c) throws SQLException;
    }

    /**
     * Fuehrt die Arbeit in einer Transaktion aus - nach dem Muster aus
     * {@code MariaVerknuepfungen.inTransaktion}.
     *
     * <p>Das {@code rollback} im {@code catch} ist die tragende Zeile: Ohne es schriebe
     * das {@code setAutoCommit} im {@code finally} einen Beleg ohne Gutschein fest.
     */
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
