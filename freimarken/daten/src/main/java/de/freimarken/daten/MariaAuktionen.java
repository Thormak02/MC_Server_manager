package de.freimarken.daten;

import de.freimarken.kern.Abholgut;
import de.freimarken.kern.Auktion;
import de.freimarken.kern.Auktionsablage;
import de.freimarken.kern.Auktionskopf;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Auktionen in MariaDB [12.12.2026, H44] - Tabelle {@code auktionen}, eine Zeile je laufender
 * Auktion. Gebot setzen und Loeschen sind BEDINGT auf Bieter und Gebot ({@code <=>} vergleicht
 * auch NULL), und die Zahl der getroffenen Zeilen ist die Antwort. Alle Zeitspalten in UTC
 * ({@link Datenbank#utcKalender()}).
 */
public final class MariaAuktionen implements Auktionsablage {

    private static final String SPALTEN = "kennung, einsteller, beschriftung, ware, art,"
            + " startgebot, sofortkauf, eingestellt, ende, bieter, gebot";
    private static final String REIHE = " ORDER BY ende, kennung";
    private static final String EINTRAGEN = "INSERT IGNORE INTO auktionen (" + SPALTEN
            + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, 0)";
    private static final String LESEN = "SELECT " + SPALTEN + " FROM auktionen";
    private static final String GEBOT = "UPDATE auktionen SET bieter = ?, gebot = ?"
            + " WHERE kennung = ? AND bieter <=> ? AND gebot = ?";
    private static final String LOESCHEN = "DELETE FROM auktionen"
            + " WHERE kennung = ? AND bieter <=> ? AND gebot = ?";

    /** Die Kopfspalten [H44b] - alles ausser {@code ware}. */
    private static final String KOPF = "SELECT kennung, einsteller, beschriftung, art,"
            + " startgebot, sofortkauf, ende, bieter, gebot FROM auktionen WHERE ende > ?";

    private final Datenbank datenbank;

    public MariaAuktionen(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    @Override
    public boolean lege(Auktion a) {
        if (a == null) {
            throw new IllegalArgumentException("Nichts ist keine Auktion");
        }
        try (PreparedStatement s = datenbank.verbindung().prepareStatement(EINTRAGEN)) {
            s.setString(1, a.kennung().toString());
            s.setString(2, a.einsteller().toString());
            s.setString(3, a.ware().beschriftung());
            s.setString(4, a.ware().inhalt());
            s.setString(5, a.art());
            s.setLong(6, a.startgebot());
            s.setLong(7, a.sofortkauf());
            s.setTimestamp(8, Timestamp.from(a.eingestellt()), Datenbank.utcKalender());
            s.setTimestamp(9, Timestamp.from(a.ende()), Datenbank.utcKalender());
            return s.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Auktion nicht geschrieben: " + a.kennung(), fehler);
        }
    }

    @Override
    public Optional<Auktion> lies(UUID kennung) {
        if (kennung == null) {
            return Optional.empty();
        }
        List<Auktion> treffer = frage(" WHERE kennung = ?", kennung.toString(), null, 1);
        return treffer.isEmpty() ? Optional.empty() : Optional.of(treffer.getFirst());
    }

    @Override
    public Optional<Auktion> liesGesperrt(UUID kennung) {
        if (kennung == null) {
            return Optional.empty();
        }
        List<Auktion> treffer = frage(" WHERE kennung = ?", kennung.toString(), null, 1,
                " FOR UPDATE");
        return treffer.isEmpty() ? Optional.empty() : Optional.of(treffer.getFirst());
    }

    @Override
    public List<Auktion> alle() {
        return frage("", null, null, 0);
    }

    @Override
    public List<Auktion> vonEinsteller(UUID einsteller) {
        return einsteller == null ? List.of()
                : frage(" WHERE einsteller = ?", einsteller.toString(), null, 0);
    }

    @Override
    public List<Auktion> mitGebotVon(UUID bieter) {
        return bieter == null ? List.of()
                : frage(" WHERE bieter = ?", bieter.toString(), null, 0);
    }

    @Override
    public List<Auktion> faellig(Instant jetzt, int hoechstens) {
        if (jetzt == null || hoechstens < 1) {
            return List.of();
        }
        return frage(" WHERE ende <= ?", null, jetzt, hoechstens);
    }

    @Override
    public boolean setzeGebot(UUID kennung, UUID alterBieter, long altesGebot,
                              UUID neuerBieter, long neuesGebot) {
        Auktionsablage.pruefe(kennung, alterBieter, altesGebot);
        Auktionsablage.pruefe(kennung, neuerBieter, neuesGebot);
        try (PreparedStatement s = datenbank.verbindung().prepareStatement(GEBOT)) {
            setzeKonto(s, 1, neuerBieter);
            s.setLong(2, neuesGebot);
            s.setString(3, kennung.toString());
            setzeKonto(s, 4, alterBieter);
            s.setLong(5, altesGebot);
            return s.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Gebot nicht geschrieben: " + kennung, fehler);
        }
    }

    @Override
    public boolean entferne(UUID kennung, UUID bieter, long gebot) {
        Auktionsablage.pruefe(kennung, bieter, gebot);
        try (PreparedStatement s = datenbank.verbindung().prepareStatement(LOESCHEN)) {
            s.setString(1, kennung.toString());
            setzeKonto(s, 2, bieter);
            s.setLong(3, gebot);
            return s.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Auktion nicht geloescht: " + kennung, fehler);
        }
    }

    /**
     * Die Koepfe ohne {@code ware}, mit LIMIT und OFFSET [H44b, Prueferbefund]: Eine lange
     * Liste laedt nie die Buchtexte der Waren.
     */
    @Override
    public List<Auktionskopf> koepfe(Instant jetzt, UUID einsteller, UUID bieter, int ab,
                                     int anzahl) {
        if (jetzt == null || anzahl < 1) {
            return List.of();
        }
        String sql = KOPF + (einsteller != null ? " AND einsteller = ?" : "")
                + (bieter != null ? " AND bieter = ?" : "") + REIHE + " LIMIT ? OFFSET ?";
        try (PreparedStatement s = datenbank.verbindung().prepareStatement(sql)) {
            int stelle = 1;
            s.setTimestamp(stelle++, Timestamp.from(jetzt), Datenbank.utcKalender());
            if (einsteller != null) {
                s.setString(stelle++, einsteller.toString());
            }
            if (bieter != null) {
                s.setString(stelle++, bieter.toString());
            }
            s.setInt(stelle++, anzahl);
            s.setInt(stelle, Math.max(0, ab));
            List<Auktionskopf> treffer = new ArrayList<>();
            try (ResultSet e = s.executeQuery()) {
                while (e.next()) {
                    String b = e.getString("bieter");
                    treffer.add(new Auktionskopf(UUID.fromString(e.getString("kennung")),
                            UUID.fromString(e.getString("einsteller")),
                            e.getString("beschriftung"), e.getString("art"),
                            e.getLong("startgebot"), e.getLong("sofortkauf"),
                            e.getTimestamp("ende", Datenbank.utcKalender()).toInstant(),
                            b == null ? null : UUID.fromString(b), e.getLong("gebot")));
                }
            }
            return treffer;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Auktionskoepfe nicht lesbar", fehler);
        }
    }

    private static void setzeKonto(PreparedStatement s, int stelle, UUID konto)
            throws SQLException {
        if (konto == null) {
            s.setNull(stelle, Types.CHAR);
        } else {
            s.setString(stelle, konto.toString());
        }
    }

    private List<Auktion> frage(String bedingung, String text, Instant zeit, int grenze) {
        return frage(bedingung, text, zeit, grenze, "");
    }

    private List<Auktion> frage(String bedingung, String text, Instant zeit, int grenze,
                                String sperre) {
        String sql = LESEN + bedingung + REIHE + (grenze > 0 ? " LIMIT " + grenze : "") + sperre;
        try (PreparedStatement s = datenbank.verbindung().prepareStatement(sql)) {
            if (text != null) {
                s.setString(1, text);
            } else if (zeit != null) {
                s.setTimestamp(1, Timestamp.from(zeit), Datenbank.utcKalender());
            }
            List<Auktion> treffer = new ArrayList<>();
            try (ResultSet e = s.executeQuery()) {
                while (e.next()) {
                    String bieter = e.getString("bieter");
                    treffer.add(new Auktion(UUID.fromString(e.getString("kennung")),
                            UUID.fromString(e.getString("einsteller")),
                            new Abholgut(e.getString("beschriftung"), e.getString("ware")),
                            e.getString("art"), e.getLong("startgebot"),
                            e.getLong("sofortkauf"),
                            e.getTimestamp("eingestellt", Datenbank.utcKalender()).toInstant(),
                            e.getTimestamp("ende", Datenbank.utcKalender()).toInstant(),
                            bieter == null ? null : UUID.fromString(bieter),
                            e.getLong("gebot")));
                }
            }
            return treffer;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Auktionen nicht lesbar", fehler);
        }
    }
}
