package de.freimarken.daten;

import de.freimarken.kern.Bundesprojekt;
import de.freimarken.kern.Bundesprojektablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Bundesprojekte und ihre Spenden in MariaDB [07.12.2026, B2] (Tabellen
 * {@code bundesprojekte}, {@code bundesprojekt_spenden}). KEIN Zwischenspeicher: Jeder
 * Zustandswechsel ist ein Riegel (UPDATE ... WHERE zustand = bisher) und gehoert in denselben
 * Zug wie die Buchung. Zeiten in UTC.
 */
public final class MariaBundesprojekte implements Bundesprojektablage {

    private static final String SPALTEN = "id, schluessel, name, beschreibung, ziel, stand,"
            + " zustand, erstattet, eroeffnet_am, erreicht_am, beendet_am";
    private static final String ALLE = "SELECT " + SPALTEN + " FROM bundesprojekte"
            + " ORDER BY eroeffnet_am DESC, id DESC";
    private static final String EINES = "SELECT " + SPALTEN + " FROM bundesprojekte"
            + " WHERE schluessel = ?";
    private static final String LEGEN = "INSERT IGNORE INTO bundesprojekte (schluessel, name,"
            + " beschreibung, ziel, stand, zustand, erstattet, eroeffnet_am)"
            + " VALUES (?, ?, ?, ?, 0, 'offen', FALSE, ?)";
    private static final String BESCHREIBEN =
            "UPDATE bundesprojekte SET beschreibung = ? WHERE id = ?";
    private static final String ERHOEHEN = "UPDATE bundesprojekte SET stand = stand + ?"
            + " WHERE id = ? AND zustand IN ('offen', 'erreicht')";
    private static final String ERREICHT = "UPDATE bundesprojekte SET zustand = 'erreicht',"
            + " erreicht_am = ? WHERE id = ? AND zustand = 'offen' AND stand >= ziel";
    private static final String GEBAUT = "UPDATE bundesprojekte SET zustand = 'gebaut',"
            + " beendet_am = ? WHERE id = ? AND zustand = 'erreicht'";
    private static final String SCHLIESSEN = "UPDATE bundesprojekte SET zustand ="
            + " 'geschlossen', erstattet = TRUE, beendet_am = ? WHERE id = ?"
            + " AND zustand IN ('offen', 'erreicht')";
    private static final String SPENDE = "INSERT INTO bundesprojekt_spenden (projekt_id,"
            + " spieler, summe, anzahl, zuletzt_am, erstattung_offen)"
            + " VALUES (?, ?, ?, 1, ?, FALSE) ON DUPLICATE KEY UPDATE"
            + " summe = summe + VALUES(summe), anzahl = anzahl + 1,"
            + " zuletzt_am = VALUES(zuletzt_am)";
    private static final String SUMME = "SELECT summe FROM bundesprojekt_spenden"
            + " WHERE projekt_id = ? AND spieler = ?";
    private static final String SUMME_GESAMT = "SELECT COALESCE(SUM(s.summe), 0)"
            + " FROM bundesprojekt_spenden s JOIN bundesprojekte p ON p.id = s.projekt_id"
            + " WHERE s.spieler = ? AND p.erstattet = FALSE";
    private static final String SPENDER = "SELECT spieler, summe FROM bundesprojekt_spenden"
            + " WHERE projekt_id = ? ORDER BY summe DESC, zuletzt_am ASC, spieler LIMIT ?";
    private static final String SPENDERZAHL =
            "SELECT COUNT(*) FROM bundesprojekt_spenden WHERE projekt_id = ?";
    private static final String MERKEN = "UPDATE bundesprojekt_spenden"
            + " SET erstattung_offen = TRUE WHERE projekt_id = ?";
    private static final String OFFENE = "SELECT p.id, p.name, s.summe"
            + " FROM bundesprojekt_spenden s JOIN bundesprojekte p ON p.id = s.projekt_id"
            + " WHERE s.spieler = ? AND s.erstattung_offen = TRUE ORDER BY p.id";
    private static final String QUITTIEREN = "UPDATE bundesprojekt_spenden"
            + " SET erstattung_offen = FALSE WHERE projekt_id = ? AND spieler = ?"
            + " AND erstattung_offen = TRUE";

    private final Datenbank datenbank;

    public MariaBundesprojekte(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    private PreparedStatement anfrage(String sql) throws SQLException {
        return datenbank.verbindung().prepareStatement(sql);
    }

    private static LocalDateTime zeit(Instant wann) {
        return LocalDateTime.ofInstant(wann, ZoneOffset.UTC);
    }

    private static Instant zeit(ResultSet e, int spalte) throws SQLException {
        LocalDateTime wert = e.getObject(spalte, LocalDateTime.class);
        return wert == null ? null : wert.toInstant(ZoneOffset.UTC);
    }

    private static Bundesprojekt lies(ResultSet e) throws SQLException {
        return new Bundesprojekt(e.getLong(1), e.getString(2), e.getString(3), e.getString(4),
                e.getLong(5), e.getLong(6), Bundesprojekt.Zustand.ausWort(e.getString(7)),
                e.getBoolean(8), zeit(e, 9), zeit(e, 10), zeit(e, 11));
    }

    @Override
    public List<Bundesprojekt> alle() {
        try (PreparedStatement a = anfrage(ALLE); ResultSet e = a.executeQuery()) {
            List<Bundesprojekt> liste = new ArrayList<>();
            while (e.next()) {
                liste.add(lies(e));
            }
            return List.copyOf(liste);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Bundesprojekte nicht lesbar", fehler);
        }
    }

    @Override
    public Optional<Bundesprojekt> projekt(String schluessel) {
        try (PreparedStatement a = anfrage(EINES)) {
            a.setString(1, schluessel == null ? "" : schluessel);
            try (ResultSet e = a.executeQuery()) {
                return e.next() ? Optional.of(lies(e)) : Optional.empty();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Bundesprojekt nicht lesbar: " + schluessel,
                    fehler);
        }
    }

    @Override
    public long lege(String schluessel, String name, String beschreibung, long ziel,
                     Instant jetzt) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LEGEN,
                Statement.RETURN_GENERATED_KEYS)) {
            a.setString(1, schluessel);
            a.setString(2, name);
            a.setString(3, beschreibung);
            a.setLong(4, ziel);
            a.setObject(5, zeit(jetzt));
            if (a.executeUpdate() != 1) {
                return -1L;
            }
            try (ResultSet e = a.getGeneratedKeys()) {
                if (!e.next()) {
                    throw new IllegalStateException("Keine Nummer fuer " + schluessel);
                }
                return e.getLong(1);
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Bundesprojekt nicht anlegbar: " + schluessel,
                    fehler);
        }
    }

    private boolean aendere(String sql, String was, Object... werte) {
        try (PreparedStatement a = anfrage(sql)) {
            for (int i = 0; i < werte.length; i++) {
                a.setObject(i + 1, werte[i]);
            }
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Bundesprojekt nicht schreibbar (" + was + ")",
                    fehler);
        }
    }

    @Override
    public boolean beschreibe(long projekt, String beschreibung) {
        // MariaDB zaehlt eine unveraenderte Zeile nicht als getroffen - darum vorher fragen.
        if (alle().stream().noneMatch(p -> p.id() == projekt)) {
            return false;
        }
        aendere(BESCHREIBEN, "beschreibung", beschreibung, projekt);
        return true;
    }

    @Override
    public boolean erhoehe(long projekt, long betrag) {
        if (betrag <= 0L) {
            throw new IllegalArgumentException("Eine Spende ist positiv: " + betrag);
        }
        return aendere(ERHOEHEN, "stand", betrag, projekt);
    }

    @Override
    public boolean markiereErreicht(long projekt, Instant jetzt) {
        return aendere(ERREICHT, "erreicht", zeit(jetzt), projekt);
    }

    @Override
    public boolean markiereGebaut(long projekt, Instant jetzt) {
        return aendere(GEBAUT, "gebaut", zeit(jetzt), projekt);
    }

    @Override
    public boolean schliesse(long projekt, Instant jetzt) {
        return aendere(SCHLIESSEN, "geschlossen", zeit(jetzt), projekt);
    }

    @Override
    public void bucheSpende(long projekt, UUID spieler, long betrag, Instant jetzt) {
        try (PreparedStatement a = anfrage(SPENDE)) {
            a.setLong(1, projekt);
            a.setString(2, spieler.toString());
            a.setLong(3, betrag);
            a.setObject(4, zeit(jetzt));
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Spende nicht schreibbar: " + spieler, fehler);
        }
    }

    @Override
    public long summe(long projekt, UUID spieler) {
        try (PreparedStatement a = anfrage(SUMME)) {
            a.setLong(1, projekt);
            a.setString(2, spieler.toString());
            try (ResultSet e = a.executeQuery()) {
                return e.next() ? e.getLong(1) : 0L;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Spendensumme nicht lesbar: " + spieler, fehler);
        }
    }

    @Override
    public long summeGesamt(UUID spieler) {
        try (PreparedStatement a = anfrage(SUMME_GESAMT)) {
            a.setString(1, spieler.toString());
            try (ResultSet e = a.executeQuery()) {
                return e.next() ? e.getLong(1) : 0L;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Spendensumme nicht lesbar: " + spieler, fehler);
        }
    }

    @Override
    public List<Spender> spender(long projekt, int hoechstens) {
        try (PreparedStatement a = anfrage(SPENDER)) {
            a.setLong(1, projekt);
            a.setInt(2, Math.max(0, hoechstens));
            List<Spender> liste = new ArrayList<>();
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    liste.add(new Spender(UUID.fromString(e.getString(1)), e.getLong(2)));
                }
            }
            return List.copyOf(liste);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Spender nicht lesbar: " + projekt, fehler);
        }
    }

    @Override
    public int spenderzahl(long projekt) {
        try (PreparedStatement a = anfrage(SPENDERZAHL)) {
            a.setLong(1, projekt);
            try (ResultSet e = a.executeQuery()) {
                return e.next() ? e.getInt(1) : 0;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Spender nicht zaehlbar: " + projekt, fehler);
        }
    }

    @Override
    public void merkeErstattung(long projekt) {
        try (PreparedStatement a = anfrage(MERKEN)) {
            a.setLong(1, projekt);
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Erstattung nicht vermerkbar: " + projekt, fehler);
        }
    }

    @Override
    public List<Erstattung> offeneErstattungen(UUID spieler) {
        try (PreparedStatement a = anfrage(OFFENE)) {
            a.setString(1, spieler.toString());
            List<Erstattung> liste = new ArrayList<>();
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    liste.add(new Erstattung(e.getLong(1), e.getString(2), e.getLong(3)));
                }
            }
            return List.copyOf(liste);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Erstattungen nicht lesbar: " + spieler, fehler);
        }
    }

    @Override
    public boolean quittiere(long projekt, UUID spieler) {
        return aendere(QUITTIEREN, "quittiert", projekt, spieler.toString());
    }
}
