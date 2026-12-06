package de.freimarken.daten;

import de.freimarken.kern.Jagdablage;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Die Schnitzeljagd in MariaDB - die zweite Umsetzung desselben Vertrags [06.12.2026]
 * (Tabellen {@code jagd_woche}, {@code jagd_lauf}, {@code jagd_zahlung}).
 *
 * <p>Dieselbe Bauart wie {@link MariaFunde}: Jeder Riegel ist ein Schreiben, dessen
 * Zeilenzahl die Antwort ist - {@code INSERT IGNORE} fuer Ziehung, Start und Zahlung, ein
 * {@code UPDATE ... WHERE stempel = ?} fuer den Stempel. Keine Abfrage davor. Zeiten in UTC,
 * die Uhr steht in Java.
 */
public final class MariaJagd implements Jagdablage {

    private static final String ZIEHUNG =
            "SELECT stationen FROM jagd_woche WHERE woche = ?";
    private static final String ZIEHUNG_MERKEN =
            "INSERT IGNORE INTO jagd_woche (woche, stationen, gezogen_am) VALUES (?, ?, ?)";
    private static final String WOCHE_WEG = "DELETE FROM jagd_woche WHERE woche = ?";
    private static final String ZWEITLAEUFE_WEG =
            "DELETE FROM jagd_zahlung WHERE woche = ? AND marke LIKE '" + Jagdablage.ZWEITLAUF
                    + "%'";
    private static final String LAEUFE_WEG = "DELETE FROM jagd_lauf WHERE woche = ?";
    private static final String LAUF =
            "SELECT stempel, begonnen_am, gestempelt_am, zeit_ms FROM jagd_lauf"
                    + " WHERE woche = ? AND spieler = ?";
    private static final String BEGINNEN =
            "INSERT IGNORE INTO jagd_lauf (woche, spieler, stempel, begonnen_am,"
                    + " gestempelt_am) VALUES (?, ?, 0, ?, ?)";
    private static final String NEU_BEGINNEN =
            "UPDATE jagd_lauf SET stempel = 0, begonnen_am = ?, gestempelt_am = ?"
                    + " WHERE woche = ? AND spieler = ? AND zeit_ms IS NULL";
    private static final String STEMPELN =
            "UPDATE jagd_lauf SET stempel = stempel + 1, gestempelt_am = ?"
                    + " WHERE woche = ? AND spieler = ? AND stempel = ? AND zeit_ms IS NULL";
    private static final String BEENDEN =
            "UPDATE jagd_lauf SET zeit_ms = ?, fertig_am = ?"
                    + " WHERE woche = ? AND spieler = ? AND zeit_ms IS NULL";
    private static final String ZAHLUNG_MERKEN =
            "INSERT IGNORE INTO jagd_zahlung (woche, marke, spieler, mark, zeit_ms,"
                    + " gezahlt_am) VALUES (?, ?, ?, ?, ?, ?)";
    private static final String ZAHLUNG_DA =
            "SELECT 1 FROM jagd_zahlung WHERE woche = ? AND marke = ?";
    // Ohne Zweitlaeufe: Wer eine Marke zweitlauf:<spieler> traegt, kannte die Stationen.
    private static final String BESTE =
            "SELECT l.spieler, l.zeit_ms FROM jagd_lauf l WHERE l.woche = ?"
                    + " AND l.zeit_ms IS NOT NULL AND NOT EXISTS (SELECT 1 FROM jagd_zahlung z"
                    + " WHERE z.woche = l.woche AND z.marke = CONCAT('" + Jagdablage.ZWEITLAUF
                    + "', l.spieler)) ORDER BY l.zeit_ms, l.fertig_am, l.spieler LIMIT ?";
    private static final String FERTIGE =
            "SELECT COUNT(*) FROM jagd_lauf WHERE woche = ? AND zeit_ms IS NOT NULL";
    private static final String VERGESSEN =
            "DELETE FROM jagd_lauf WHERE woche = ? AND spieler = ?";
    private static final String ALTE_LAEUFE = "DELETE FROM jagd_lauf WHERE woche < ?";
    private static final String ALTE_WOCHEN = "DELETE FROM jagd_woche WHERE woche < ?";

    private final Datenbank datenbank;

    public MariaJagd(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    private PreparedStatement anfrage(String sql) throws SQLException {
        return datenbank.verbindung().prepareStatement(sql);
    }

    private static LocalDateTime utc(Instant zeit) {
        return LocalDateTime.ofInstant(zeit, ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet ergebnis, String spalte) throws SQLException {
        return ergebnis.getObject(spalte, LocalDateTime.class).toInstant(ZoneOffset.UTC);
    }

    @Override
    public Optional<List<String>> ziehung(LocalDate woche) {
        try (PreparedStatement a = anfrage(ZIEHUNG)) {
            a.setDate(1, Date.valueOf(woche));
            try (ResultSet e = a.executeQuery()) {
                return e.next() ? Optional.of(Jagdablage.ausZeile(e.getString(1)))
                        : Optional.empty();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Ziehung nicht lesbar: " + woche, fehler);
        }
    }

    @Override
    public boolean merkeZiehung(LocalDate woche, List<String> stationen, Instant jetzt) {
        if (woche == null || jetzt == null) {
            throw new IllegalArgumentException("Woche und Zeitpunkt sind Pflicht");
        }
        String zeile = Jagdablage.alsZeile(stationen);
        try (PreparedStatement a = anfrage(ZIEHUNG_MERKEN)) {
            a.setDate(1, Date.valueOf(woche));
            a.setString(2, zeile);
            a.setObject(3, utc(jetzt));
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Ziehung nicht schreibbar: " + woche, fehler);
        }
    }

    @Override
    public int verwirfWoche(LocalDate woche) {
        try (PreparedStatement laeufe = anfrage(LAEUFE_WEG);
             PreparedStatement ziehung = anfrage(WOCHE_WEG);
             PreparedStatement zweitlaeufe = anfrage(ZWEITLAEUFE_WEG)) {
            laeufe.setDate(1, Date.valueOf(woche));
            int weg = laeufe.executeUpdate();
            ziehung.setDate(1, Date.valueOf(woche));
            ziehung.executeUpdate();
            zweitlaeufe.setDate(1, Date.valueOf(woche));
            zweitlaeufe.executeUpdate();
            return weg;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Woche nicht verwerfbar: " + woche, fehler);
        }
    }

    @Override
    public Optional<Lauf> lauf(LocalDate woche, UUID spieler) {
        Jagdablage.pruefe(woche, spieler);
        try (PreparedStatement a = anfrage(LAUF)) {
            a.setDate(1, Date.valueOf(woche));
            a.setString(2, spieler.toString());
            try (ResultSet e = a.executeQuery()) {
                if (!e.next()) {
                    return Optional.empty();
                }
                long zeit = e.getLong("zeit_ms");
                OptionalLong zeitMs = e.wasNull() ? OptionalLong.empty() : OptionalLong.of(zeit);
                return Optional.of(new Lauf(e.getInt("stempel"), instant(e, "begonnen_am"),
                        instant(e, "gestempelt_am"), zeitMs));
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Lauf nicht lesbar: " + spieler, fehler);
        }
    }

    @Override
    public boolean beginne(LocalDate woche, UUID spieler, Instant jetzt) {
        Jagdablage.pruefe(woche, spieler);
        try (PreparedStatement a = anfrage(BEGINNEN)) {
            a.setDate(1, Date.valueOf(woche));
            a.setString(2, spieler.toString());
            a.setObject(3, utc(jetzt));
            a.setObject(4, utc(jetzt));
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Lauf nicht beginnbar: " + spieler, fehler);
        }
    }

    @Override
    public boolean beginneNeu(LocalDate woche, UUID spieler, Instant jetzt) {
        Jagdablage.pruefe(woche, spieler);
        try (PreparedStatement a = anfrage(NEU_BEGINNEN)) {
            a.setObject(1, utc(jetzt));
            a.setObject(2, utc(jetzt));
            a.setDate(3, Date.valueOf(woche));
            a.setString(4, spieler.toString());
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Lauf nicht neu beginnbar: " + spieler, fehler);
        }
    }

    @Override
    public boolean stemple(LocalDate woche, UUID spieler, int bisher, Instant jetzt) {
        Jagdablage.pruefe(woche, spieler);
        try (PreparedStatement a = anfrage(STEMPELN)) {
            a.setObject(1, utc(jetzt));
            a.setDate(2, Date.valueOf(woche));
            a.setString(3, spieler.toString());
            a.setInt(4, bisher);
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Stempel nicht schreibbar: " + spieler, fehler);
        }
    }

    @Override
    public boolean beende(LocalDate woche, UUID spieler, long zeitMs, Instant jetzt) {
        Jagdablage.pruefe(woche, spieler);
        try (PreparedStatement a = anfrage(BEENDEN)) {
            a.setLong(1, zeitMs);
            a.setObject(2, utc(jetzt));
            a.setDate(3, Date.valueOf(woche));
            a.setString(4, spieler.toString());
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Zeit nicht schreibbar: " + spieler, fehler);
        }
    }

    @Override
    public boolean merkeZahlung(LocalDate woche, String marke, UUID spieler, long mark,
                                long zeitMs, Instant jetzt) {
        Jagdablage.pruefe(woche, spieler);
        Jagdablage.pruefeMarke(marke);
        try (PreparedStatement a = anfrage(ZAHLUNG_MERKEN)) {
            a.setDate(1, Date.valueOf(woche));
            a.setString(2, marke);
            a.setString(3, spieler.toString());
            a.setLong(4, mark);
            a.setLong(5, zeitMs);
            a.setObject(6, utc(jetzt));
            if (a.executeUpdate() == 1) {
                return true;
            }
            if (!zahlungVergeben(woche, marke)) {
                throw new IllegalStateException("Zahlung nicht schreibbar: " + marke + " - null"
                        + " Zeilen, und die Zeile steht trotzdem nicht da.");
            }
            return false;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Zahlung nicht schreibbar: " + marke, fehler);
        }
    }

    @Override
    public boolean zahlungVergeben(LocalDate woche, String marke) {
        try (PreparedStatement a = anfrage(ZAHLUNG_DA)) {
            a.setDate(1, Date.valueOf(woche));
            a.setString(2, marke);
            try (ResultSet e = a.executeQuery()) {
                return e.next();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Zahlung nicht lesbar: " + marke, fehler);
        }
    }

    @Override
    public List<Zeitzeile> wochenbeste(LocalDate woche, int hoechstens) {
        try (PreparedStatement a = anfrage(BESTE)) {
            a.setDate(1, Date.valueOf(woche));
            a.setInt(2, Math.max(0, hoechstens));
            try (ResultSet e = a.executeQuery()) {
                List<Zeitzeile> zeilen = new ArrayList<>();
                while (e.next()) {
                    zeilen.add(new Zeitzeile(UUID.fromString(e.getString(1)), e.getLong(2)));
                }
                return List.copyOf(zeilen);
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Wochenbeste nicht lesbar: " + woche, fehler);
        }
    }

    @Override
    public int fertige(LocalDate woche) {
        try (PreparedStatement a = anfrage(FERTIGE)) {
            a.setDate(1, Date.valueOf(woche));
            try (ResultSet e = a.executeQuery()) {
                return e.next() ? e.getInt(1) : 0;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Fertige nicht lesbar: " + woche, fehler);
        }
    }

    @Override
    public int vergiss(LocalDate woche, UUID spieler) {
        Jagdablage.pruefe(woche, spieler);
        try (PreparedStatement a = anfrage(VERGESSEN)) {
            a.setDate(1, Date.valueOf(woche));
            a.setString(2, spieler.toString());
            return a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Lauf nicht loeschbar: " + spieler, fehler);
        }
    }

    @Override
    public void raeumeWochen(LocalDate vor) {
        try (PreparedStatement laeufe = anfrage(ALTE_LAEUFE);
             PreparedStatement wochen = anfrage(ALTE_WOCHEN)) {
            laeufe.setDate(1, Date.valueOf(vor));
            laeufe.executeUpdate();
            wochen.setDate(1, Date.valueOf(vor));
            wochen.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Alte Wochen nicht raeumbar: " + vor, fehler);
        }
    }
}
