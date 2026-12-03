package de.freimarken.daten;

import de.freimarken.kern.Termin;
import de.freimarken.kern.Terminablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Die Termine in MariaDB. Haelt denselben {@code TerminVertrag} wie die im Arbeitsspeicher. */
public final class MariaTermine implements Terminablage {

    /** Verborgene haben keinen Titel mehr, aus ihnen wird kein {@link Termin}. */
    private static final String SICHTBARE = "SELECT nummer, schluessel, titel, beschreibung,"
            + " beginn, ende, abgesagt_am, angelegt_von, angelegt_am FROM termine"
            + " WHERE verborgen = 0 AND ";

    private final Datenbank datenbank;
    private final Abfrage abfrage;

    public MariaTermine(Datenbank datenbank) {
        this.datenbank = datenbank;
        this.abfrage = new Abfrage(datenbank, "Die Termine gingen nicht");
    }

    @Override
    public Termin lege(String titel, String beschreibung, Instant beginn, Instant ende,
                       UUID angelegtVon, Instant jetzt) {
        Termin neu = new Termin(1L, null, titel, beschreibung, beginn, ende, null, angelegtVon,
                jetzt);
        String sql = "INSERT INTO termine (titel, beschreibung, beginn, ende, angelegt_von,"
                + " angelegt_am) VALUES (?, ?, ?, ?, ?, ?)";
        try (PreparedStatement satz = datenbank.verbindung()
                .prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            Abfrage.setze(satz, neu.titel(), neu.beschreibung(), beginn, ende, angelegtVon, jetzt);
            satz.executeUpdate();
            try (ResultSet nummer = satz.getGeneratedKeys()) {
                nummer.next();
                return new Termin(nummer.getLong(1), null, neu.titel(), neu.beschreibung(),
                        beginn, ende, null, angelegtVon, jetzt);
            }
        } catch (SQLException fehler) {
            throw abfrage.gestoert(sql, fehler);
        }
    }

    @Override
    public void aendere(Termin termin) {
        abfrage.schreibe("UPDATE termine SET beschreibung = ?, beginn = ?, ende = ?,"
                        + " abgesagt_am = ? WHERE nummer = ? AND verborgen = 0",
                termin.beschreibung(), termin.beginn(), termin.ende(), termin.abgesagtAm(),
                termin.nummer());
    }

    @Override
    public Optional<Termin> hole(long nummer) {
        return abfrage.lies(MariaTermine::termin, SICHTBARE + "nummer = ?", nummer).stream()
                .findFirst();
    }

    @Override
    public List<Termin> kommende(Instant jetzt) {
        return abfrage.lies(MariaTermine::termin,
                SICHTBARE + "ende > ? ORDER BY beginn, nummer", jetzt);
    }

    @Override
    public List<Termin> beendete(Instant jetzt) {
        return abfrage.lies(MariaTermine::termin, SICHTBARE + "ende <= ? AND schluessel IS NULL"
                + " AND abgesagt_am IS NULL ORDER BY ende, nummer", jetzt);
    }

    @Override
    public void setzeFest(String schluessel, String titel, String beschreibung, Instant beginn,
                          Instant ende, Instant jetzt) {
        Termin neu = new Termin(1L, schluessel, titel, beschreibung, beginn, ende, null, null,
                jetzt);
        // Kein ON DUPLICATE KEY: Das verbrauchte jeden Tag eine Nummer, und die tippen Spieler.
        if (abfrage.schreibe("UPDATE termine SET titel = ?, beschreibung = ?, beginn = ?, ende = ?"
                + " WHERE schluessel = ?", neu.titel(), neu.beschreibung(), beginn, ende,
                schluessel) == 0) {
            abfrage.schreibe("INSERT INTO termine (schluessel, titel, beschreibung, beginn, ende,"
                            + " angelegt_am) VALUES (?, ?, ?, ?, ?, ?)",
                    schluessel, neu.titel(), neu.beschreibung(), beginn, ende, jetzt);
        }
    }

    @Override
    public boolean meldeAn(long nummer, UUID spieler, Instant jetzt) {
        return abfrage.schreibe("INSERT IGNORE INTO termin_anmeldungen (termin, spieler, am)"
                + " VALUES (?, ?, ?)", nummer, spieler, jetzt) > 0;
    }

    @Override
    public void meldeAb(long nummer, UUID spieler) {
        abfrage.schreibe("DELETE FROM termin_anmeldungen WHERE termin = ? AND spieler = ?", nummer,
                spieler);
    }

    @Override
    public int anmeldungen(long nummer) {
        return abfrage.lies(zeile -> zeile.getInt(1),
                "SELECT COUNT(*) FROM termin_anmeldungen WHERE termin = ?", nummer).getFirst();
    }

    @Override
    public void raeumeAnmeldungen(Instant jetzt) {
        abfrage.schreibe("DELETE FROM termin_anmeldungen WHERE termin IN"
                + " (SELECT nummer FROM termine WHERE ende <= ?)", jetzt);
    }

    /**
     * Mit {@code FOR UPDATE}: Das Festschreiben eines ungewissen Preises kann noch unterwegs
     * sein. Ohne darauf zu warten, ginge der naechste ueber den Tagesdeckel.
     */
    @Override
    public long preisSumme(Instant ab) {
        return abfrage.lies(zeile -> zeile.getLong(1),
                "SELECT COALESCE(SUM(mark), 0) FROM termin_preise WHERE am >= ? FOR UPDATE", ab)
                .getFirst();
    }

    @Override
    public void merkePreis(long nummer, UUID spieler, long mark, UUID vergebenVon,
                           Instant jetzt) {
        abfrage.schreibe("INSERT INTO termin_preise (termin, spieler, mark, vergeben_von, am)"
                + " VALUES (?, ?, ?, ?, ?)", nummer, spieler, mark, vergebenVon, jetzt);
    }

    @Override
    public List<Preis> preise(long nummer) {
        return abfrage.lies(zeile -> new Preis(Abfrage.kennung(zeile, "spieler"),
                        zeile.getLong("mark")),
                "SELECT spieler, mark FROM termin_preise WHERE termin = ? AND spieler IS NOT NULL"
                        + " ORDER BY nummer", nummer);
    }

    @Override
    public boolean verbirg(long nummer) {
        boolean gibtEs = abfrage.schreibe("UPDATE termine SET titel = '', beschreibung = '',"
                + " verborgen = 1 WHERE nummer = ?", nummer) > 0;
        abfrage.schreibe("UPDATE termin_preise SET spieler = NULL WHERE termin = ?", nummer);
        abfrage.schreibe("DELETE FROM termin_anmeldungen WHERE termin = ?", nummer);
        return gibtEs;
    }

    private static Termin termin(ResultSet zeile) throws SQLException {
        return new Termin(zeile.getLong("nummer"), zeile.getString("schluessel"),
                zeile.getString("titel"), zeile.getString("beschreibung"),
                Abfrage.zeit(zeile, "beginn"), Abfrage.zeit(zeile, "ende"),
                Abfrage.zeit(zeile, "abgesagt_am"), Abfrage.kennung(zeile, "angelegt_von"),
                Abfrage.zeit(zeile, "angelegt_am"));
    }
}
