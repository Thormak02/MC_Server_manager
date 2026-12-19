package de.freimarken.daten;

import de.freimarken.kern.KiNutzlast;
import de.freimarken.kern.KiZustand;
import de.freimarken.kern.Kifrage;
import de.freimarken.kern.Kifrageablage;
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
 * Die Fragen an die Auskunft in MariaDB [19.12.2026, R56 Bahn J56, Schema 127] - Tabellen
 * {@code ki_fragen} und {@code ki_hinweis}.
 *
 * <p>Gearbeitet wird im HINTERGRUND (Befehl, Beitritt, Konsolenantwort, Aufraeumlauf), darum
 * nach dem Muster {@link MariaShopmeldungen}: gelesen ueber {@link Datenbank#verbindung()}
 * (auf einem Nebenfaden die lesende Verbindung), geschrieben ueber die
 * {@link Datenbank#schreibverbindung() Schreibverbindung} - beide immer autoCommit. Jede
 * Anweisung ist fuer sich atomar; einen Zug braucht keine.
 *
 * <p><b>Nur eine offene Frage nimmt eine Antwort an</b>: Die Bedingung {@code zustand =
 * 'offen'} steht im UPDATE selbst, und die Zahl der geaenderten Zeilen entscheidet. Ein
 * Lesen vorher und Schreiben danach waere ein Fenster, in dem ein doppelt gesendeter Befehl
 * zweimal zugestellt wird.
 *
 * <p>Zeiten in UTC ({@link Datenbank#utcKalender()}, hier ueber {@code LocalDateTime} in UTC
 * wie {@link MariaStadthinweise}).
 */
public final class MariaKiFragen implements Kifrageablage {

    private static final String HAT_HINWEIS =
            "SELECT 1 FROM ki_hinweis WHERE spieler = ?";
    private static final String HINWEIS = "INSERT IGNORE INTO ki_hinweis (spieler,"
            + " bestaetigt_am) VALUES (?, ?)";
    private static final String ANLEGEN = "INSERT INTO ki_fragen (spieler, text,"
            + " gestellt_am, zustand) VALUES (?, ?, ?, 'offen')";
    private static final String BEANTWORTEN = "UPDATE ki_fragen SET zustand = ?,"
            + " antwort = ?, seite = ?, beantwortet_am = ? WHERE nummer = ?"
            + " AND zustand = 'offen'";
    private static final String SPIELER = "SELECT spieler FROM ki_fragen WHERE nummer = ?";
    private static final String VERMERKEN = "UPDATE ki_fragen SET zugestellt_am = ?"
            + " WHERE nummer = ? AND zugestellt_am IS NULL"
            + " AND zustand NOT IN ('offen', 'verfallen')";
    private static final String VERFALLE_OFFENE = "UPDATE ki_fragen SET zustand ="
            + " 'verfallen' WHERE zustand = 'offen'";
    private static final String VERFALLE_UNZUGESTELLT = "UPDATE ki_fragen SET zustand ="
            + " 'verfallen' WHERE zugestellt_am IS NULL AND zustand NOT IN ('offen',"
            + " 'verfallen') AND beantwortet_am < ?";
    private static final String UNZUGESTELLT = "SELECT nummer, spieler, zustand, antwort,"
            + " seite, beantwortet_am FROM ki_fragen WHERE spieler = ?"
            + " AND zugestellt_am IS NULL AND zustand NOT IN ('offen', 'verfallen')"
            + " AND beantwortet_am >= ? ORDER BY nummer";
    private static final String AUFRAEUMEN = "DELETE FROM ki_fragen WHERE gestellt_am < ?"
            + " ORDER BY nummer LIMIT ?";

    private final Datenbank datenbank;

    public MariaKiFragen(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
    }

    private static LocalDateTime utc(Instant zeit) {
        return LocalDateTime.ofInstant(zeit, ZoneOffset.UTC);
    }

    /** Die Abfrage der Zaehlung - die zaehlenden Woerter kommen aus {@link KiZustand}. */
    static String zaehlAbfrage() {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM ki_fragen WHERE"
                + " spieler = ? AND gestellt_am >= ? AND gestellt_am < ? AND zustand IN (");
        List<String> woerter = KiZustand.zaehlendeWoerter();
        for (int i = 0; i < woerter.size(); i++) {
            sql.append(i == 0 ? "'" : ", '").append(woerter.get(i)).append('\'');
        }
        return sql.append(')').toString();
    }

    @Override
    public boolean hatHinweis(UUID spieler) {
        if (spieler == null) {
            throw new IllegalArgumentException("Ohne Spieler kein Hinweis");
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(HAT_HINWEIS)) {
            a.setString(1, spieler.toString());
            try (ResultSet e = a.executeQuery()) {
                return e.next();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Hinweisvermerk nicht lesbar", fehler);
        }
    }

    @Override
    public boolean vermerkeHinweis(UUID spieler, Instant am) {
        if (spieler == null || am == null) {
            throw new IllegalArgumentException("Ein Hinweisvermerk braucht Spieler und Zeit");
        }
        try (PreparedStatement a = datenbank.schreibverbindung().prepareStatement(HINWEIS)) {
            a.setString(1, spieler.toString());
            a.setObject(2, utc(am));
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Hinweisvermerk nicht schreibbar", fehler);
        }
    }

    @Override
    public int zaehle(UUID spieler, Instant von, Instant bis) {
        if (spieler == null || von == null || bis == null) {
            throw new IllegalArgumentException("Zaehlen braucht Spieler und Zeitraum");
        }
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(zaehlAbfrage())) {
            a.setString(1, spieler.toString());
            a.setObject(2, utc(von));
            a.setObject(3, utc(bis));
            try (ResultSet e = a.executeQuery()) {
                return e.next() ? e.getInt(1) : 0;
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Fragen nicht zaehlbar", fehler);
        }
    }

    @Override
    public long lege(UUID spieler, String text, Instant am) {
        if (spieler == null || text == null || text.isBlank() || am == null) {
            throw new IllegalArgumentException("Eine Frage braucht Spieler, Text und Zeit");
        }
        try (PreparedStatement a = datenbank.schreibverbindung().prepareStatement(ANLEGEN,
                Statement.RETURN_GENERATED_KEYS)) {
            a.setString(1, spieler.toString());
            a.setString(2, text);
            a.setObject(3, utc(am));
            a.executeUpdate();
            try (ResultSet schluessel = a.getGeneratedKeys()) {
                if (!schluessel.next()) {
                    throw new IllegalStateException("Frage angelegt, aber ohne Nummer");
                }
                return schluessel.getLong(1);
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Frage nicht schreibbar", fehler);
        }
    }

    @Override
    public Optional<Kifrage> beantworte(long nummer, KiNutzlast antwort, Instant am) {
        if (antwort == null || am == null) {
            throw new IllegalArgumentException("Eine Antwort braucht Inhalt und Zeit");
        }
        boolean mitText = antwort.zustand() == KiZustand.BEANTWORTET;
        try (PreparedStatement a = datenbank.schreibverbindung()
                .prepareStatement(BEANTWORTEN)) {
            a.setString(1, antwort.zustand().wort());
            a.setString(2, mitText ? antwort.antwort() : null);
            a.setString(3, antwort.seite().isEmpty() ? null : antwort.seite());
            a.setObject(4, utc(am));
            a.setLong(5, nummer);
            if (a.executeUpdate() != 1) {
                return Optional.empty();
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Antwort nicht schreibbar: #" + nummer, fehler);
        }
        // Den Spieler ueber DIESELBE Verbindung lesen, die geschrieben hat: Die lesende
        // Verbindung saehe die Zeile auch (autoCommit), aber so haengt nichts daran.
        try (PreparedStatement a = datenbank.schreibverbindung().prepareStatement(SPIELER)) {
            a.setLong(1, nummer);
            try (ResultSet e = a.executeQuery()) {
                if (!e.next()) {
                    return Optional.empty();
                }
                return Optional.of(new Kifrage(nummer, UUID.fromString(e.getString(1)),
                        antwort.zustand(), mitText ? antwort.antwort() : "", antwort.seite(),
                        am));
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Fragender nicht lesbar: #" + nummer, fehler);
        }
    }

    @Override
    public List<Kifrage> unzugestellt(UUID spieler, Instant seit) {
        if (spieler == null || seit == null) {
            throw new IllegalArgumentException("Ohne Spieler und Frist nichts zu lesen");
        }
        List<Kifrage> liste = new ArrayList<>();
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(UNZUGESTELLT)) {
            a.setString(1, spieler.toString());
            a.setObject(2, utc(seit));
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    KiZustand zustand = KiZustand.ausWort(e.getString(3));
                    if (zustand == null || !zustand.zustellbar()) {
                        // Ein Wort, das dieses Jar nicht kennt, wird nicht geraten.
                        continue;
                    }
                    liste.add(new Kifrage(e.getLong(1), UUID.fromString(e.getString(2)),
                            zustand, e.getString(4), e.getString(5),
                            e.getObject(6, LocalDateTime.class).toInstant(ZoneOffset.UTC)));
                }
            }
        } catch (SQLException fehler) {
            throw new IllegalStateException("Antworten nicht lesbar", fehler);
        }
        return List.copyOf(liste);
    }

    @Override
    public boolean vermerkeZugestellt(long nummer, Instant am) {
        if (am == null) {
            throw new IllegalArgumentException("Ohne Zeit kein Vermerk");
        }
        try (PreparedStatement a = datenbank.schreibverbindung().prepareStatement(VERMERKEN)) {
            a.setObject(1, utc(am));
            a.setLong(2, nummer);
            return a.executeUpdate() == 1;
        } catch (SQLException fehler) {
            throw new IllegalStateException("Zustellung nicht vermerkbar: #" + nummer, fehler);
        }
    }

    @Override
    public int verfalleOffene() {
        try (PreparedStatement a = datenbank.schreibverbindung()
                .prepareStatement(VERFALLE_OFFENE)) {
            return a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Offene Fragen nicht verfallen", fehler);
        }
    }

    @Override
    public int verfalleUnzugestellt(Instant grenze) {
        if (grenze == null) {
            throw new IllegalArgumentException("Ohne Grenze kein Verfall");
        }
        try (PreparedStatement a = datenbank.schreibverbindung()
                .prepareStatement(VERFALLE_UNZUGESTELLT)) {
            a.setObject(1, utc(grenze));
            return a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Antworten nicht verfallen", fehler);
        }
    }

    @Override
    public int raeumeAuf(Instant grenze, int hoechstens) {
        if (grenze == null) {
            throw new IllegalArgumentException("Ohne Grenze nichts aufzuraeumen");
        }
        if (hoechstens < 1) {
            return 0;
        }
        try (PreparedStatement a = datenbank.schreibverbindung().prepareStatement(AUFRAEUMEN)) {
            a.setObject(1, utc(grenze));
            a.setInt(2, hoechstens);
            return a.executeUpdate();
        } catch (SQLException fehler) {
            throw new IllegalStateException("Fragen nicht aufgeraeumt", fehler);
        }
    }
}
