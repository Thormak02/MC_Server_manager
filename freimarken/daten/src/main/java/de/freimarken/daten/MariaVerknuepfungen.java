package de.freimarken.daten;

import de.freimarken.kern.Verknuepfablage;
import de.freimarken.kern.Verknuepfeintrag;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Verknuepfungscodes in MariaDB - die zweite Umsetzung desselben Vertrags
 * (Schritt 17, Tabelle {@code verknuepfcodes}).
 *
 * <p>Was sie halten muss, steht in {@link Verknuepfablage} und wird von
 * {@code VerknuepfVertrag} geprueft, denselben Proben wie {@code SpeicherVerknuepfungen}.
 *
 * <p><b>Das Ersetzen ist eine TRANSAKTION aus zwei Anweisungen</b> - erst den alten Code
 * des Spielers loeschen, dann den neuen einfuegen - und das ist die begruendete Wahl
 * gegen die zwei Einzelanweisungen, die naheliegen:
 *
 * <ul>
 *   <li>{@code REPLACE INTO} loescht JEDE Zeile, die mit der neuen auf IRGENDEINEM
 *       eindeutigen Schluessel zusammenstoesst. Die Tabelle hat zwei (den Hash und den
 *       Spieler). Traefe ein neuer Code den Hash eines ANDEREN Spielers, waere dessen
 *       Code stumm weg.</li>
 *   <li>{@code INSERT ... ON DUPLICATE KEY UPDATE} schreibt bei zwei eindeutigen
 *       Schluesseln die ERSTE zusammenstossende Zeile fort - bei demselben Fall also
 *       die Zeile des anderen, die damit dem Ausstellenden gehoerte.</li>
 * </ul>
 *
 * <p>Mit Loeschen und Einfuegen scheitert dieser Fall am Primaerschluessel, und das
 * {@code rollback} im {@code catch} stellt den geloeschten alten Code wieder her. Das
 * {@code rollback} ist die tragende Zeile, nicht das {@code commit}: Das
 * {@code setAutoCommit} im {@code finally} schriebe eine offene Transaktion sonst fest,
 * und der Spieler staende ohne Code da. {@code VerknuepfVertrag} prueft genau diesen
 * Fall - er ist der einzige, in dem das Ersetzen mitten in seiner Arbeit scheitert.
 *
 * <p><b>Weder Code noch Hash in einer Meldung.</b> Der Hash eines Codes aus 2^40
 * Moeglichkeiten laesst sich durchprobieren; in einer Protokollzeile waere er waehrend
 * der Frist so gut wie der Code. Die Meldungen nennen darum nur den Spieler.
 *
 * <p><b>Der Hash in der Tabelle schuetzt nur gegen beilaeufiges Lesen.</b> Wer die Zeile
 * waehrend der Frist liest, probiert sie aus demselben Grund zurueck wie eine
 * Protokollzeile. Die harte Grenze sind die kurze Frist ({@code Verknuepfwerte}), das
 * einmalige Einloesen auf der Seite und dass die Sicherung des Managers die Zeilen dieser
 * Tabelle nicht enthaelt - nur ihr Geruest, damit sie nach einer Wiederherstellung da ist.
 *
 * <p><b>Zeiten ueber {@link Datenbank#utcKalender()}</b>, wie ueberall in diesem Schema.
 */
public final class MariaVerknuepfungen implements Verknuepfablage {

    private static final String LOESCHEN_JE_SPIELER =
            "DELETE FROM verknuepfcodes WHERE spieler = ?";

    private static final String EINFUEGEN = "INSERT INTO verknuepfcodes"
            + " (code_hash, spieler, ausgestellt_am, gilt_bis) VALUES (?, ?, ?, ?)";

    /** Die Spalten namentlich und nie {@code SELECT *}. */
    private static final String SPALTEN =
            "SELECT code_hash, spieler, ausgestellt_am, gilt_bis FROM verknuepfcodes";

    private static final String JE_SPIELER = SPALTEN + " WHERE spieler = ?";

    private static final String JE_HASH = SPALTEN + " WHERE code_hash = ?";

    /**
     * Was abgelaufen ist - mit derselben Grenze wie {@code Verknuepfeintrag.giltNoch}.
     *
     * <p>{@code <=} und nicht {@code <}: Ein Code gilt bis AUSSCHLIESSLICH
     * {@code gilt_bis}, und die Seite fragt {@code gilt_bis > jetzt}. Was sie nicht mehr
     * annimmt, darf hier weg.
     */
    private static final String RAEUMEN = "DELETE FROM verknuepfcodes WHERE gilt_bis <= ?";

    private final Datenbank datenbank;

    public MariaVerknuepfungen(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public void ersetze(Verknuepfeintrag eintrag) {
        Verknuepfablage.pruefePflichten(eintrag);
        try {
            inTransaktion(c -> {
                try (PreparedStatement weg = c.prepareStatement(LOESCHEN_JE_SPIELER)) {
                    weg.setString(1, eintrag.spieler().toString());
                    weg.executeUpdate();
                }
                try (PreparedStatement neu = c.prepareStatement(EINFUEGEN)) {
                    neu.setString(1, eintrag.codeHash());
                    neu.setString(2, eintrag.spieler().toString());
                    neu.setTimestamp(3, Timestamp.from(eintrag.ausgestelltAm()),
                            Datenbank.utcKalender());
                    neu.setTimestamp(4, Timestamp.from(eintrag.giltBis()),
                            Datenbank.utcKalender());
                    neu.executeUpdate();
                }
            });
        } catch (SQLIntegrityConstraintViolationException zusammenstoss) {
            // Der Hash gehoert einem anderen - die dritte Zusage des Vertrags. Das
            // rollback hat den alten Code dieses Spielers schon wiederhergestellt.
            throw new IllegalStateException("Der neue Verknuepfungscode fuer "
                    + eintrag.spieler() + " stoesst auf einen vorhandenen - es ist nichts"
                    + " geaendert.", zusammenstoss);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler beim Ablegen des"
                    + " Verknuepfungscodes fuer " + eintrag.spieler(), fehler);
        }
    }

    @Override
    public Optional<Verknuepfeintrag> vonSpieler(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es nichts zu lesen");
        }
        return eine(JE_SPIELER, spieler.toString(), "fuer " + spieler);
    }

    @Override
    public Optional<Verknuepfeintrag> zuHash(String codeHash) {
        if (codeHash == null) {
            throw new IllegalArgumentException("Ohne Hash gibt es nichts zu lesen");
        }
        // Der Hash steht NICHT in der Meldung - siehe den Klassenkopf.
        return eine(JE_HASH, codeHash, "zu einem Hash");
    }

    @Override
    public int raeumeAb(Instant jetzt) {
        if (jetzt == null) {
            throw new IllegalArgumentException("Ohne Zeitpunkt ist nichts abgelaufen");
        }
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(RAEUMEN)) {
            anfrage.setTimestamp(1, Timestamp.from(jetzt), Datenbank.utcKalender());
            return anfrage.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler beim Raeumen der"
                    + " abgelaufenen Verknuepfungscodes", fehler);
        }
    }

    /** Hoechstens eine Zeile - beide Suchspalten sind eindeutig. */
    private Optional<Verknuepfeintrag> eine(String sql, String wert, String wofuer) {
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(sql)) {
            anfrage.setString(1, wert);
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                if (!ergebnis.next()) {
                    return Optional.empty();
                }
                return Optional.of(new Verknuepfeintrag(
                        ergebnis.getString("code_hash"),
                        UUID.fromString(ergebnis.getString("spieler")),
                        ergebnis.getTimestamp("ausgestellt_am", Datenbank.utcKalender())
                                .toInstant(),
                        ergebnis.getTimestamp("gilt_bis", Datenbank.utcKalender())
                                .toInstant()));
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler beim Lesen des"
                    + " Verknuepfungscodes " + wofuer, fehler);
        }
    }

    /** Was in einer Transaktion zu tun ist. */
    private interface Arbeit {
        void tue(Connection c) throws SQLException;
    }

    /**
     * Fuehrt die Arbeit in einer Transaktion aus - nach dem Muster aus
     * {@code MariaAnmeldungen.inTransaktion}.
     *
     * <p>Das {@code rollback} im {@code catch} ist die tragende Zeile: Ohne es schriebe das
     * {@code setAutoCommit} im {@code finally} das halbe Ersetzen fest.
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
                // Darf die eigentliche Ausnahme nicht ersetzen - sonst steht im Protokoll
                // nur noch, dass das Zuruecknehmen nicht ging, und nicht warum.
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
