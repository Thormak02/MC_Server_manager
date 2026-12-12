package de.freimarken.daten;

import de.freimarken.kern.Buendnisablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Buendnisse in MariaDB [11.12.2026, A39] - Tabelle {@code buendnis_mitglied} (Schema
 * 109). Zeiten UTC aus Java, wie {@code MariaDrossel}. Kein Fremdschluessel: Die Stadt steht
 * mit ihrer Kassenkennung darin, und das Stadtende nimmt sie im selben Zug heraus.
 */
public final class MariaBuendnisse implements Buendnisablage {

    private static final String SPALTEN =
            "stadt, buendnis, name, fuehrt, eingezahlt, seit";

    private static final String ALLE = "SELECT " + SPALTEN
            + " FROM buendnis_mitglied ORDER BY seit, stadt";

    private static final String VON_STADT = "SELECT " + SPALTEN
            + " FROM buendnis_mitglied WHERE stadt = ?";

    private static final String MITGLIEDER = "SELECT " + SPALTEN
            + " FROM buendnis_mitglied WHERE buendnis = ? ORDER BY seit, stadt";

    private static final String EINTRAGEN = "INSERT INTO buendnis_mitglied (" + SPALTEN
            + ") VALUES (?, ?, ?, ?, ?, ?)";

    private static final String AUSTRAGEN = "DELETE FROM buendnis_mitglied WHERE stadt = ?";

    private static final String BENENNEN =
            "UPDATE buendnis_mitglied SET name = ? WHERE buendnis = ?";

    private static final String FUEHRUNG =
            "UPDATE buendnis_mitglied SET fuehrt = (stadt = ?) WHERE buendnis = ?";

    private static final String EINZAHLEN =
            "UPDATE buendnis_mitglied SET eingezahlt = eingezahlt + ? WHERE stadt = ?";

    // Die Einladungen [J42], Tabelle buendnis_einladung. Ordnung wie SpeicherBuendnisse
    // (Ziel, dann Buendnis, als Text).
    private static final String E_SPALTEN = "ziel, buendnis, einladender, besitzer, bis";

    private static final String E_ALLE = "SELECT " + E_SPALTEN
            + " FROM buendnis_einladung ORDER BY ziel, buendnis";

    private static final String E_EINLADEN = "REPLACE INTO buendnis_einladung (" + E_SPALTEN
            + ") VALUES (?, ?, ?, ?, ?)";

    private static final String E_LOESCHEN =
            "DELETE FROM buendnis_einladung WHERE ziel = ? AND buendnis = ?";

    private static final String E_LOESCHEN_AN = "DELETE FROM buendnis_einladung WHERE ziel = ?";

    private static final String E_LOESCHEN_VON =
            "DELETE FROM buendnis_einladung WHERE buendnis = ?";

    private static final String E_ABGELAUFEN = "DELETE FROM buendnis_einladung WHERE bis <= ?";

    private final Datenbank datenbank;

    public MariaBuendnisse(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    private static Mitglied zeile(ResultSet e) throws SQLException {
        return new Mitglied(UUID.fromString(e.getString("stadt")),
                UUID.fromString(e.getString("buendnis")), e.getString("name"),
                e.getBoolean("fuehrt"), e.getLong("eingezahlt"),
                e.getObject("seit", LocalDateTime.class).toInstant(ZoneOffset.UTC));
    }

    private List<Mitglied> liste(String sql, String wert) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(sql)) {
            if (wert != null) {
                a.setString(1, wert);
            }
            List<Mitglied> liste = new ArrayList<>();
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    liste.add(zeile(e));
                }
            }
            return List.copyOf(liste);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Buendnisse nicht lesbar", fehler);
        }
    }

    @Override
    public List<Mitglied> alle() {
        return liste(ALLE, null);
    }

    @Override
    public Optional<Mitglied> vonStadt(UUID stadt) {
        List<Mitglied> treffer = liste(VON_STADT, stadt.toString());
        return treffer.isEmpty() ? Optional.empty() : Optional.of(treffer.get(0));
    }

    @Override
    public List<Mitglied> mitglieder(UUID buendnis) {
        return liste(MITGLIEDER, buendnis.toString());
    }

    @Override
    public void trageEin(Mitglied m) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(EINTRAGEN)) {
            a.setString(1, m.stadt().toString());
            a.setString(2, m.buendnis().toString());
            a.setString(3, m.name());
            a.setBoolean(4, m.fuehrt());
            a.setLong(5, m.eingezahlt());
            a.setObject(6, LocalDateTime.ofInstant(m.seit(), ZoneOffset.UTC));
            a.executeUpdate();
        } catch (SQLIntegrityConstraintViolationException doppelt) {
            throw new IllegalStateException("Die Stadt ist schon in einem Buendnis: "
                    + m.stadt(), doppelt);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Buendnismitglied nicht eingetragen: "
                    + m.stadt(), fehler);
        }
    }

    @Override
    public boolean trageAus(UUID stadt) {
        return schreibe(AUSTRAGEN, "Buendnismitglied nicht ausgetragen", a -> {
            a.setString(1, stadt.toString());
        }) > 0;
    }

    @Override
    public void benenne(UUID buendnis, String name) {
        schreibe(BENENNEN, "Buendnis nicht umbenannt", a -> {
            a.setString(1, name);
            a.setString(2, buendnis.toString());
        });
    }

    @Override
    public void setzeFuehrung(UUID buendnis, UUID stadt) {
        schreibe(FUEHRUNG, "Buendnisfuehrung nicht gesetzt", a -> {
            a.setString(1, stadt.toString());
            a.setString(2, buendnis.toString());
        });
    }

    @Override
    public void zahleEin(UUID stadt, long betrag) {
        int zeilen = schreibe(EINZAHLEN, "Buendniseinzahlung nicht vermerkt", a -> {
            a.setLong(1, betrag);
            a.setString(2, stadt.toString());
        });
        if (zeilen == 0) {
            throw new IllegalStateException("Die Stadt ist in keinem Buendnis: " + stadt);
        }
    }

    @Override
    public List<Einladung> einladungen() {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(E_ALLE)) {
            List<Einladung> liste = new ArrayList<>();
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    liste.add(new Einladung(UUID.fromString(e.getString("ziel")),
                            UUID.fromString(e.getString("buendnis")),
                            UUID.fromString(e.getString("einladender")),
                            UUID.fromString(e.getString("besitzer")),
                            e.getObject("bis", LocalDateTime.class).toInstant(ZoneOffset.UTC)));
                }
            }
            return List.copyOf(liste);
        } catch (SQLException fehler) {
            throw new IllegalStateException("Buendniseinladungen nicht lesbar", fehler);
        }
    }

    @Override
    public void ladeEin(Einladung e) {
        schreibe(E_EINLADEN, "Buendniseinladung nicht geschrieben", a -> {
            a.setString(1, e.ziel().toString());
            a.setString(2, e.buendnis().toString());
            a.setString(3, e.einladender().toString());
            a.setString(4, e.besitzer().toString());
            a.setObject(5, LocalDateTime.ofInstant(e.bis(), ZoneOffset.UTC));
        });
    }

    @Override
    public boolean loescheEinladung(UUID ziel, UUID buendnis) {
        return schreibe(E_LOESCHEN, "Buendniseinladung nicht geloescht", a -> {
            a.setString(1, ziel.toString());
            a.setString(2, buendnis.toString());
        }) > 0;
    }

    @Override
    public void loescheEinladungenAn(UUID ziel) {
        schreibe(E_LOESCHEN_AN, "Buendniseinladungen nicht geloescht",
                a -> a.setString(1, ziel.toString()));
    }

    @Override
    public void loescheEinladungenVon(UUID buendnis) {
        schreibe(E_LOESCHEN_VON, "Buendniseinladungen nicht geloescht",
                a -> a.setString(1, buendnis.toString()));
    }

    @Override
    public int loescheAbgelaufene(java.time.Instant jetzt) {
        return schreibe(E_ABGELAUFEN, "Abgelaufene Buendniseinladungen nicht geloescht",
                a -> a.setObject(1, LocalDateTime.ofInstant(jetzt, ZoneOffset.UTC)));
    }

    private interface Belegung {
        void belege(PreparedStatement a) throws SQLException;
    }

    private int schreibe(String sql, String klage, Belegung belegung) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(sql)) {
            belegung.belege(a);
            return a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException(klage, fehler);
        }
    }
}
