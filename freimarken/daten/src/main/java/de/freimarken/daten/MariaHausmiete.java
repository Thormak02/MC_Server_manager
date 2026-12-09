package de.freimarken.daten;

import de.freimarken.kern.Hausablage;
import de.freimarken.kern.Hausvertrag;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Hausvertraege in MariaDB [08.12.2026, D1] (Tabellen {@code hausmiete} und
 * {@code haus_schuld}). KEIN Zwischenspeicher: jede Aenderung ist bedingt auf Mieter und
 * Version und gehoert in denselben Zug wie die Buchung dahinter. Zeiten in UTC.
 */
public final class MariaHausmiete implements Hausablage {

    private static final String SPALTEN = "haus, mieter, miete, kaution, bezahlt_bis,"
            + " ausfaelle, gekuendigt, schildtext, gemietet_am, version";
    private static final String ALLE = "SELECT " + SPALTEN + " FROM hausmiete ORDER BY haus";
    private static final String HAUS = "SELECT " + SPALTEN + " FROM hausmiete WHERE haus = ?";
    private static final String MIETER = "SELECT " + SPALTEN
            + " FROM hausmiete WHERE mieter = ? ORDER BY haus";
    private static final String LEGE = "INSERT INTO hausmiete (haus, mieter, miete, kaution,"
            + " bezahlt_bis, ausfaelle, gesperrt, gekuendigt, schildtext, gemietet_am, version)"
            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)";
    private static final String MIETE = "UPDATE hausmiete SET bezahlt_bis = ?, ausfaelle = ?,"
            + " gesperrt = ?, version = version + 1"
            + " WHERE haus = ? AND mieter = ? AND version = ?";
    private static final String KUENDIGE = "UPDATE hausmiete SET gekuendigt = TRUE,"
            + " version = version + 1 WHERE haus = ? AND mieter = ? AND version = ?";
    private static final String SCHILDTEXT = "UPDATE hausmiete SET schildtext = ?,"
            + " version = version + 1 WHERE haus = ? AND mieter = ? AND version = ?";
    private static final String LOESCHE = "DELETE FROM hausmiete"
            + " WHERE haus = ? AND mieter = ? AND version = ?";
    private static final String SCHULD = "SELECT betrag FROM haus_schuld WHERE spieler = ?";
    private static final String MEHRE = "INSERT INTO haus_schuld (spieler, betrag, seit)"
            + " VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE betrag = betrag + VALUES(betrag)";
    private static final String TILGE = "DELETE FROM haus_schuld WHERE spieler = ?"
            + " AND betrag = ?";
    private static final String GAESTE = "SELECT gast FROM hausmiete_gaeste WHERE haus = ?"
            + " ORDER BY gast";
    /** Nur solange derselbe Mieter das Haus hat - sonst fuegt die Auswahl nichts ein. */
    private static final String GAST_DAZU = "INSERT INTO hausmiete_gaeste (haus, gast)"
            + " SELECT haus, ? FROM hausmiete WHERE haus = ? AND mieter = ?";
    private static final String GAST_WEG = "DELETE FROM hausmiete_gaeste"
            + " WHERE haus = ? AND gast = ?";

    private final Datenbank datenbank;

    public MariaHausmiete(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public List<Hausvertrag> alle() {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(ALLE)) {
            return lies(a);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Hausmiete nicht lesbar", fehler);
        }
    }

    @Override
    public Optional<Hausvertrag> vonHaus(String haus) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(HAUS)) {
            a.setString(1, haus);
            return lies(a).stream().findFirst();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Hausmiete nicht lesbar: " + haus, fehler);
        }
    }

    @Override
    public List<Hausvertrag> vonMieter(UUID mieter) {
        if (mieter == null) {
            throw new IllegalArgumentException("Ohne Mieter keine Vertraege");
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(MIETER)) {
            a.setString(1, mieter.toString());
            return lies(a);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Hausmiete nicht lesbar: " + mieter, fehler);
        }
    }

    @Override
    public boolean lege(Hausvertrag neu) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LEGE)) {
            a.setString(1, neu.haus());
            a.setString(2, neu.mieter().toString());
            a.setLong(3, neu.miete());
            a.setLong(4, neu.kaution());
            a.setObject(5, neu.bezahltBis());
            a.setInt(6, neu.ausfaelle());
            a.setBoolean(7, neu.gesperrt());
            a.setBoolean(8, neu.gekuendigt());
            a.setString(9, neu.schildtext().isEmpty() ? null : neu.schildtext());
            a.setObject(10, utc(neu.gemietetAm()));
            return a.executeUpdate() == 1;
        } catch (SQLIntegrityConstraintViolationException belegt) {
            return false;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Hausvertrag nicht anlegbar: " + neu.haus(),
                    fehler);
        }
    }

    @Override
    public boolean setzeMiete(Hausvertrag alt, LocalDate bezahltBis, int ausfaelle) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(MIETE)) {
            a.setObject(1, bezahltBis);
            a.setInt(2, ausfaelle);
            a.setBoolean(3, ausfaelle > 0);
            a.setString(4, alt.haus());
            a.setString(5, alt.mieter().toString());
            a.setLong(6, alt.version());
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Hausmiete nicht schreibbar: " + alt.haus(),
                    fehler);
        }
    }

    @Override
    public boolean kuendige(Hausvertrag alt) {
        return bedingt(KUENDIGE, alt);
    }

    @Override
    public boolean setzeSchildtext(Hausvertrag alt, String text) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(SCHILDTEXT)) {
            a.setString(1, text == null || text.isEmpty() ? null : text);
            a.setString(2, alt.haus());
            a.setString(3, alt.mieter().toString());
            a.setLong(4, alt.version());
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Namensschild nicht schreibbar: " + alt.haus(),
                    fehler);
        }
    }

    @Override
    public boolean loesche(Hausvertrag alt) {
        return bedingt(LOESCHE, alt);
    }

    private boolean bedingt(String sql, Hausvertrag alt) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(sql)) {
            a.setString(1, alt.haus());
            a.setString(2, alt.mieter().toString());
            a.setLong(3, alt.version());
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Hausvertrag nicht aenderbar: " + alt.haus(),
                    fehler);
        }
    }

    @Override
    public long hausschuld(UUID spieler) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(SCHULD)) {
            a.setString(1, spieler.toString());
            try (ResultSet e = a.executeQuery()) {
                return e.next() ? e.getLong(1) : 0L;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Hausschuld nicht lesbar: " + spieler, fehler);
        }
    }

    @Override
    public void mehreHausschuld(UUID spieler, long betrag, Instant seit) {
        if (betrag <= 0L) {
            return;
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(MEHRE)) {
            a.setString(1, spieler.toString());
            a.setLong(2, betrag);
            a.setObject(3, utc(seit));
            a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Hausschuld nicht schreibbar: " + spieler, fehler);
        }
    }

    @Override
    public boolean tilgeHausschuld(UUID spieler, long gelesen) {
        if (gelesen <= 0L) {
            return false;
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(TILGE)) {
            a.setString(1, spieler.toString());
            a.setLong(2, gelesen);
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Hausschuld nicht tilgbar: " + spieler, fehler);
        }
    }

    @Override
    public List<UUID> gaeste(String haus) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(GAESTE)) {
            a.setString(1, haus);
            List<UUID> l = new ArrayList<>();
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    l.add(UUID.fromString(e.getString(1)));
                }
            }
            return List.copyOf(l);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gaeste nicht lesbar: " + haus, fehler);
        }
    }

    @Override
    public boolean fuegeGastHinzu(Hausvertrag vertrag, UUID gast) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(GAST_DAZU)) {
            a.setString(1, gast.toString());
            a.setString(2, vertrag.haus());
            a.setString(3, vertrag.mieter().toString());
            return a.executeUpdate() == 1;
        } catch (SQLIntegrityConstraintViolationException schonDa) {
            return false;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gast nicht schreibbar: " + vertrag.haus(), fehler);
        }
    }

    @Override
    public boolean entferneGast(String haus, UUID gast) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(GAST_WEG)) {
            a.setString(1, haus);
            a.setString(2, gast.toString());
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gast nicht loeschbar: " + haus, fehler);
        }
    }

    private static LocalDateTime utc(Instant t) {
        return LocalDateTime.ofInstant(t, ZoneOffset.UTC);
    }

    private static List<Hausvertrag> lies(PreparedStatement a) throws SQLException {
        List<Hausvertrag> l = new ArrayList<>();
        try (ResultSet e = a.executeQuery()) {
            while (e.next()) {
                l.add(new Hausvertrag(e.getString(1), UUID.fromString(e.getString(2)),
                        e.getLong(3), e.getLong(4), e.getObject(5, LocalDate.class),
                        e.getInt(6), e.getBoolean(7), e.getString(8),
                        e.getObject(9, LocalDateTime.class).toInstant(ZoneOffset.UTC),
                        e.getLong(10)));
            }
        }
        return List.copyOf(l);
    }
}
