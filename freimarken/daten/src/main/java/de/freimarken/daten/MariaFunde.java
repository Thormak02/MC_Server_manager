package de.freimarken.daten;

import de.freimarken.kern.Fundablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Die Funde in MariaDB - die zweite Umsetzung desselben Vertrags (Tabelle
 * {@code fundstuecke}).
 *
 * <p>Was sie halten muss, steht in {@link Fundablage} und wird von {@code FundVertrag}
 * geprueft, denselben Proben wie {@code SpeicherFunde}. Die Bauart ist die von
 * {@link MariaRundgang}, Zeile fuer Zeile:
 *
 * <ul>
 *   <li><b>{@code INSERT IGNORE} und keine Abfrage davor.</b> Ein Lesen und dann Schreiben
 *       verloere bei zwei gleichzeitigen Klicks einen - und beide zahlten.</li>
 *   <li><b>Null geschriebene Zeilen werden nachgeprueft.</b> {@code IGNORE} verschluckt
 *       auch andere Fehler; steht die Zeile danach nicht da, ist es ein echter Fehler und
 *       kein "schon gefunden".</li>
 *   <li><b>Der Zeitpunkt kommt aus Java</b>, die Uhr steht an einer Stelle.</li>
 * </ul>
 *
 * <p>Gerufen wird {@link #merke} im Zug des {@code Fundbuch}; die Verbindung ist dann die
 * des Zuges, und ein Wurf danach nimmt die Zeile mit zurueck.
 */
public final class MariaFunde implements Fundablage {

    private static final String LESEN =
            "SELECT stelle FROM fundstuecke WHERE spieler = ?";

    private static final String MERKEN =
            "INSERT IGNORE INTO fundstuecke (spieler, stelle, gefunden_am) VALUES (?, ?, ?)";

    private static final String STEHT_SCHON =
            "SELECT 1 FROM fundstuecke WHERE spieler = ? AND stelle = ?";

    private static final String VERGESSEN =
            "DELETE FROM fundstuecke WHERE spieler = ?";

    private final Datenbank datenbank;

    public MariaFunde(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public Set<String> gefunden(UUID spieler) {
        Fundablage.pruefePflichten(spieler);
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(LESEN)) {
            anfrage.setString(1, spieler.toString());
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                Set<String> namen = new LinkedHashSet<>();
                while (ergebnis.next()) {
                    namen.add(ergebnis.getString("stelle"));
                }
                return Set.copyOf(namen);
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Funde nicht lesbar: " + spieler, fehler);
        }
    }

    @Override
    public boolean merke(UUID spieler, String stelle, Instant jetzt) {
        String name = Fundablage.pruefeUndNormalisiere(spieler, stelle, jetzt);
        try (PreparedStatement anfrage = datenbank.verbindung().prepareStatement(MERKEN)) {
            anfrage.setString(1, spieler.toString());
            anfrage.setString(2, name);
            anfrage.setObject(3, LocalDateTime.ofInstant(jetzt, ZoneOffset.UTC));
            if (anfrage.executeUpdate() == 1) {
                return true;
            }
            if (!stehtSchon(spieler, name)) {
                throw new IllegalStateException("Fund nicht schreibbar: " + spieler + "/"
                        + name + " - null Zeilen geschrieben, und die Zeile steht trotzdem"
                        + " nicht da. Dann hat IGNORE einen anderen Fehler verschluckt als"
                        + " den Hauptschluesselstoss.");
            }
            return false;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Fund nicht schreibbar: " + spieler + "/" + name,
                    fehler);
        }
    }

    @Override
    public int vergiss(UUID spieler) {
        Fundablage.pruefePflichten(spieler);
        try (PreparedStatement anfrage =
                datenbank.verbindung().prepareStatement(VERGESSEN)) {
            anfrage.setString(1, spieler.toString());
            return anfrage.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Funde nicht loeschbar: " + spieler, fehler);
        }
    }

    private boolean stehtSchon(UUID spieler, String stelle) throws SQLException {
        try (PreparedStatement anfrage =
                datenbank.verbindung().prepareStatement(STEHT_SCHON)) {
            anfrage.setString(1, spieler.toString());
            anfrage.setString(2, stelle);
            try (ResultSet ergebnis = anfrage.executeQuery()) {
                return ergebnis.next();
            }
        }
    }
}
