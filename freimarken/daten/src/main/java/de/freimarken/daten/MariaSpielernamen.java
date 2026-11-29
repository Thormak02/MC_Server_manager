package de.freimarken.daten;

import de.freimarken.kern.Namensablage;
import de.freimarken.kern.Namenseintrag;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;

/**
 * Die zuletzt gesehenen Namen in MariaDB - die zweite Umsetzung desselben Vertrags
 * (Schritt 17, Tabelle {@code spielernamen}).
 *
 * <p>Was sie halten muss, steht in {@link Namensablage} und wird von
 * {@code NamensVertrag} geprueft, denselben Proben wie {@code SpeicherSpielernamen}.
 *
 * <p><b>Geschrieben wird in EINER Anweisung</b> ({@code INSERT ... ON DUPLICATE KEY
 * UPDATE}) und ohne Transaktion. Das reicht hier, weil die Tabelle genau EINEN
 * eindeutigen Schluessel hat, den Spieler: Ein Zusammenstoss kann nur die eigene Zeile
 * treffen. {@code ix_spielername} ist absichtlich nicht eindeutig - mit einem zweiten
 * eindeutigen Schluessel schriebe dieselbe Anweisung unter Umstaenden die Zeile eines
 * ANDEREN fort. Anders als bei der Anmeldung gibt es auch keine Antwort aus dem
 * Vergleich mit dem Vorherigen, also nichts, was eine Sperre schuetzen muesste.
 *
 * <p><b>Zeiten ueber {@link Datenbank#utcKalender()}</b>, wie ueberall in diesem Schema.
 * Der Zeitpunkt kommt aus Java und nie aus {@code UTC_TIMESTAMP(3)} - die Uhr steht an
 * einer Stelle.
 */
public final class MariaSpielernamen implements Namensablage {

    /** Die Spalten namentlich und nie {@code SELECT *}. */
    private static final String LESEN =
            "SELECT name, zuletzt FROM spielernamen WHERE spieler = ?";

    /**
     * Einfuegen oder die vorhandene Zeile fortschreiben.
     *
     * <p>Name und Zeitpunkt werden zweimal gebunden statt mit {@code VALUES(...)} gelesen -
     * dialektfrei, dieselbe Entscheidung wie in {@code MariaAnmeldungen}.
     */
    private static final String SCHREIBEN =
            "INSERT INTO spielernamen (spieler, name, zuletzt) VALUES (?, ?, ?)"
                    + " ON DUPLICATE KEY UPDATE name = ?, zuletzt = ?";

    /**
     * Einfuegen NUR ohne vorhandene Zeile - fuer das Nachtragen beim Start.
     *
     * <p>{@code INSERT IGNORE} macht aus jedem Fehler eine Warnung, nicht nur aus dem
     * Zusammenstoss. Hier ist das vertretbar, weil der {@link Namenseintrag} Laenge,
     * Leere und Steuerzeichen schon vorher prueft und die Tabelle keinen
     * Fremdschluessel hat: Der einzige Fehler, der noch kommen kann, ist der
     * Primaerschluessel - und genau der soll still bleiben. Eine Antwort von 0 Zeilen
     * heisst darum "stand schon da".
     */
    private static final String NACHTRAGEN =
            "INSERT IGNORE INTO spielernamen (spieler, name, zuletzt) VALUES (?, ?, ?)";

    private final Datenbank datenbank;

    public MariaSpielernamen(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public Optional<Namenseintrag> lies(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler gibt es nichts zu lesen");
        }
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(LESEN)) {
            anfrage.setString(1, spieler.toString());
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                if (!ergebnis.next()) {
                    return Optional.empty();
                }
                return Optional.of(new Namenseintrag(spieler, ergebnis.getString("name"),
                        ergebnis.getTimestamp("zuletzt", Datenbank.utcKalender())
                                .toInstant()));
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler beim Lesen des Namens von "
                    + spieler, fehler);
        }
    }

    @Override
    public void schreibe(Namenseintrag eintrag) {
        Namensablage.pruefePflichten(eintrag);
        try (PreparedStatement anfrage =
                     datenbank.verbindung().prepareStatement(SCHREIBEN)) {
            Timestamp zuletzt = Timestamp.from(eintrag.zuletzt());
            anfrage.setString(1, eintrag.spieler().toString());
            anfrage.setString(2, eintrag.name());
            anfrage.setTimestamp(3, zuletzt, Datenbank.utcKalender());
            anfrage.setString(4, eintrag.name());
            anfrage.setTimestamp(5, zuletzt, Datenbank.utcKalender());
            anfrage.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler beim Eintragen des Namens von "
                    + eintrag.spieler(), fehler);
        }
    }

    @Override
    public boolean schreibeWennNeu(Namenseintrag eintrag) {
        Namensablage.pruefePflichten(eintrag);
        try (PreparedStatement anfrage =
                     datenbank.verbindung().prepareStatement(NACHTRAGEN)) {
            anfrage.setString(1, eintrag.spieler().toString());
            anfrage.setString(2, eintrag.name());
            anfrage.setTimestamp(3, Timestamp.from(eintrag.zuletzt()),
                    Datenbank.utcKalender());
            return anfrage.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Datenbankfehler beim Nachtragen des Namens"
                    + " von " + eintrag.spieler(), fehler);
        }
    }
}
