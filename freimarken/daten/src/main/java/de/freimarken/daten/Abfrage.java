package de.freimarken.daten;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Einzelne Saetze ohne eigene Transaktion: Werte hinein, Zeilen heraus.
 *
 * <p>Die Werte duerfen {@code null}, {@link Instant} und {@link UUID} sein; Zeiten gehen immer
 * ueber {@link Datenbank#utcKalender}.
 */
final class Abfrage {

    interface Leser<T> {
        T lies(ResultSet zeile) throws SQLException;
    }

    private final Datenbank datenbank;
    private final String was;

    /** @param was wie der Wurf beginnt, zum Beispiel "Die Termine gingen nicht" */
    Abfrage(Datenbank datenbank, String was) {
        this.datenbank = datenbank;
        this.was = was;
    }

    /** @return wie viele Zeilen getroffen sind */
    int schreibe(String sql, Object... werte) {
        try (PreparedStatement satz = datenbank.verbindung().prepareStatement(sql)) {
            setze(satz, werte);
            return satz.executeUpdate();
        } catch (SQLException fehler) {
            throw gestoert(sql, fehler);
        }
    }

    /** Mit der Lesewiederholung aus {@link Datenbank#mitLesewiederholung} [L44]. */
    <T> List<T> lies(Leser<T> leser, String sql, Object... werte) {
        try {
            return datenbank.mitLesewiederholung(c -> {
                try (PreparedStatement satz = c.prepareStatement(sql)) {
                    setze(satz, werte);
                    // Je Versuch eine frische Liste - ein halber erster Versuch liest nicht mit.
                    List<T> gelesen = new ArrayList<>();
                    try (ResultSet zeilen = satz.executeQuery()) {
                        while (zeilen.next()) {
                            gelesen.add(leser.lies(zeilen));
                        }
                    }
                    return List.copyOf(gelesen);
                }
            });
        } catch (SQLException fehler) {
            throw gestoert(sql, fehler);
        }
    }

    IllegalStateException gestoert(String sql, SQLException fehler) {
        return new IllegalStateException(was + ": " + sql, fehler);
    }

    static void setze(PreparedStatement satz, Object... werte) throws SQLException {
        for (int i = 0; i < werte.length; i++) {
            switch (werte[i]) {
                case null -> satz.setNull(i + 1, Types.NULL);
                case Instant zeit -> satz.setTimestamp(i + 1, Timestamp.from(zeit),
                        Datenbank.utcKalender());
                case UUID kennung -> satz.setString(i + 1, kennung.toString());
                default -> satz.setObject(i + 1, werte[i]);
            }
        }
    }

    static Instant zeit(ResultSet zeile, String spalte) throws SQLException {
        Timestamp zeit = zeile.getTimestamp(spalte, Datenbank.utcKalender());
        return zeit == null ? null : zeit.toInstant();
    }

    static UUID kennung(ResultSet zeile, String spalte) throws SQLException {
        String kennung = zeile.getString(spalte);
        return kennung == null ? null : UUID.fromString(kennung);
    }
}
