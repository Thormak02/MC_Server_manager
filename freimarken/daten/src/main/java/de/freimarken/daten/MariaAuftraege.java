package de.freimarken.daten;

import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Auftragsablage;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Die Auftraege in MariaDB [09.12.2026, A8] (Tabellen {@code auftraege} und
 * {@code auftrag_lieferungen}). KEIN Zwischenspeicher: Jeder Zustandswechsel ist ein
 * {@code UPDATE ... WHERE zustand = 'offen' AND geliefert = bisher} und gehoert in denselben
 * Zug wie die Buchung dahinter.
 */
public final class MariaAuftraege implements Auftragsablage {

    private static final String SPALTEN = "id, geber, art, muster, menge, geliefert, text,"
            + " belohnung, rest, gebuehr, zustand, eingestellt, frist, nehmer, fertig_am";

    private static final String LEGE = "INSERT INTO auftraege (geber, art, muster, menge,"
            + " geliefert, text, belohnung, rest, gebuehr, zustand, eingestellt, frist, nehmer,"
            + " fertig_am)"
            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    private final Datenbank datenbank;
    private final Abfrage abfrage;

    public MariaAuftraege(Datenbank datenbank) {
        if (datenbank == null) {
            throw new IllegalArgumentException("Ohne Datenbank gibt es keine Ablage");
        }
        this.datenbank = datenbank;
        this.abfrage = new Abfrage(datenbank, "Die Auftraege gingen nicht");
    }

    private static Auftrag lies(ResultSet z) throws SQLException {
        return new Auftrag(z.getLong("id"), Abfrage.kennung(z, "geber"), z.getString("art"),
                z.getString("muster"), z.getInt("menge"), z.getInt("geliefert"),
                z.getString("text"), z.getLong("belohnung"), z.getLong("rest"),
                z.getLong("gebuehr"), Auftrag.Zustand.ausSchluessel(z.getString("zustand")),
                Abfrage.zeit(z, "eingestellt"), Abfrage.zeit(z, "frist"),
                Abfrage.kennung(z, "nehmer"), Abfrage.zeit(z, "fertig_am"));
    }

    @Override
    public Auftrag lege(Auftrag neu) {
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(LEGE,
                Statement.RETURN_GENERATED_KEYS)) {
            Abfrage.setze(a, neu.geber(), neu.art(), neu.muster(), neu.menge(), neu.geliefert(),
                    neu.text(), neu.belohnung(), neu.rest(), neu.gebuehr(),
                    neu.zustand().schluessel(), neu.eingestellt(), neu.frist(), neu.nehmer(),
                    neu.fertigAm());
            a.executeUpdate();
            try (ResultSet k = a.getGeneratedKeys()) {
                if (!k.next()) {
                    throw new IllegalStateException("Auftrag ohne id angelegt");
                }
                return new Auftrag(k.getLong(1), neu.geber(), neu.art(), neu.muster(),
                        neu.menge(), neu.geliefert(), neu.text(), neu.belohnung(), neu.rest(),
                        neu.gebuehr(), neu.zustand(), neu.eingestellt(), neu.frist(),
                        neu.nehmer(), neu.fertigAm());
            }
        } catch (SQLException fehler) {
            throw abfrage.gestoert(LEGE, fehler);
        }
    }

    @Override
    public Optional<Auftrag> hole(long id) {
        return abfrage.lies(MariaAuftraege::lies,
                "SELECT " + SPALTEN + " FROM auftraege WHERE id = ?", id).stream().findFirst();
    }

    @Override
    public List<Auftrag> offene() {
        return abfrage.lies(MariaAuftraege::lies, "SELECT " + SPALTEN + " FROM auftraege"
                + " WHERE zustand = 'offen' ORDER BY eingestellt, id");
    }

    @Override
    public List<Auftrag> offeneVon(UUID geber) {
        return abfrage.lies(MariaAuftraege::lies, "SELECT " + SPALTEN + " FROM auftraege"
                + " WHERE zustand = 'offen' AND geber = ? ORDER BY eingestellt, id", geber);
    }

    @Override
    public boolean liefere(long id, int bisherGeliefert, UUID lieferer, int menge, long betrag,
                           boolean erledigt, Instant am) {
        String zustand = erledigt ? Auftrag.Zustand.ERLEDIGT.schluessel()
                : Auftrag.Zustand.OFFEN.schluessel();
        int getroffen = abfrage.schreibe("UPDATE auftraege SET geliefert = geliefert + ?,"
                + " rest = rest - ?, zustand = ?, fertig_am = IF(? , ?, fertig_am)"
                + " WHERE id = ? AND zustand = 'offen' AND geliefert = ? AND rest >= ?",
                menge, betrag, zustand, erledigt, am, id, bisherGeliefert, betrag);
        if (getroffen != 1) {
            return false;
        }
        abfrage.schreibe("INSERT INTO auftrag_lieferungen (auftrag, lieferer, menge, betrag, am)"
                + " VALUES (?, ?, ?, ?, ?)", id, lieferer, menge, betrag, am);
        return true;
    }

    @Override
    public boolean schliesse(long id, int bisherGeliefert, Auftrag.Zustand neu) {
        return abfrage.schreibe("UPDATE auftraege SET zustand = ?, rest = 0"
                + " WHERE id = ? AND zustand = 'offen' AND geliefert = ?",
                neu.schluessel(), id, bisherGeliefert) == 1;
    }

    @Override
    public boolean entferne(long id, int bisherGeliefert, UUID nehmer, UUID team,
                            String grund) {
        // Riegel [A21, A22]: offen mit dem gelesenen Stand ODER ein angenommener Dienst
        // dieses Nehmers - ein gleichzeitiges Fertigmelden verliert. nehmer = NULL trifft nie.
        return abfrage.schreibe("UPDATE auftraege SET zustand = ?, rest = 0,"
                + " entschieden_von = ?, vermerk = LEFT(?, 256)"
                + " WHERE id = ? AND ((zustand = 'offen' AND geliefert = ?)"
                + " OR (zustand = 'angenommen' AND art = ? AND nehmer = ?))",
                Auftrag.Zustand.ZURUECK.schluessel(), team, grund, id, bisherGeliefert,
                Auftrag.DIENST, nehmer) == 1;
    }

    @Override
    public boolean merkeUngelesen(long id, UUID geber) {
        // Kein "== 1": stand die Marke schon, meldet MariaDB 0 geaenderte Zeilen - darum
        // zaehlt der Vergleich mit TRUE mit, und jede getroffene Zeile ist ein Treffer.
        return abfrage.schreibe("UPDATE auftraege SET geber_ungelesen = TRUE"
                + " WHERE id = ? AND geber = ? AND geber_ungelesen = FALSE", id, geber) == 1
                || ungelesen(id, geber);
    }

    private boolean ungelesen(long id, UUID geber) {
        return !abfrage.lies(MariaAuftraege::lies, "SELECT " + SPALTEN + " FROM auftraege"
                + " WHERE id = ? AND geber = ? AND geber_ungelesen = TRUE", id, geber).isEmpty();
    }

    @Override
    public List<Auftrag> ungeleseneFuer(UUID geber) {
        return abfrage.lies(MariaAuftraege::lies, "SELECT " + SPALTEN + " FROM auftraege"
                + " WHERE geber = ? AND geber_ungelesen = TRUE ORDER BY id", geber);
    }

    @Override
    public boolean gelesen(long id, UUID geber, Auftrag.Zustand zustand) {
        // Wie nehmerGelesen [A16]: nur im GELESENEN Zustand.
        return abfrage.schreibe("UPDATE auftraege SET geber_ungelesen = FALSE"
                + " WHERE id = ? AND geber = ? AND zustand = ? AND geber_ungelesen = TRUE",
                id, geber, zustand.schluessel()) == 1;
    }

    @Override
    public List<Auftrag> mitZustand(Auftrag.Zustand zustand) {
        return abfrage.lies(MariaAuftraege::lies, "SELECT " + SPALTEN + " FROM auftraege"
                + " WHERE zustand = ? ORDER BY eingestellt, id", zustand.schluessel());
    }

    @Override
    public List<Auftrag> laufendeVon(UUID wer) {
        if (wer == null) {
            return List.of();
        }
        return abfrage.lies(MariaAuftraege::lies, "SELECT " + SPALTEN + " FROM auftraege"
                + " WHERE art = 'dienst' AND zustand IN (?, ?, ?) AND (geber = ? OR nehmer = ?)"
                + " ORDER BY id", LAUFEND.get(0).schluessel(), LAUFEND.get(1).schluessel(),
                LAUFEND.get(2).schluessel(), wer, wer);
    }

    // Die Dienst-Wechsel [A12]: je id UND bisheriger Zustand UND Spieler in der Bedingung.

    @Override
    public boolean nimmAn(long id, UUID nehmer) {
        return abfrage.schreibe("UPDATE auftraege SET zustand = 'angenommen', nehmer = ?"
                + " WHERE id = ? AND art = 'dienst' AND zustand = 'offen' AND nehmer IS NULL"
                + " AND geber <> ?", nehmer, id, nehmer) == 1;
    }

    /** Mit Fertig-Frist [A26]: LEAST laesst eine kuerzere Frist stehen; null = nur annehmen. */
    @Override
    public boolean nimmAn(long id, UUID nehmer, Instant spaetestens) {
        if (spaetestens == null) {
            return nimmAn(id, nehmer);
        }
        return abfrage.schreibe("UPDATE auftraege SET zustand = 'angenommen', nehmer = ?,"
                + " frist = LEAST(frist, ?)"
                + " WHERE id = ? AND art = 'dienst' AND zustand = 'offen' AND nehmer IS NULL"
                + " AND geber <> ?", nehmer, spaetestens, id, nehmer) == 1;
    }

    @Override
    public boolean meldeFertig(long id, UUID nehmer, Instant am) {
        return abfrage.schreibe("UPDATE auftraege SET zustand = 'fertig', fertig_am = ?"
                + " WHERE id = ? AND zustand = 'angenommen' AND nehmer = ?", am, id,
                nehmer) == 1;
    }

    @Override
    public boolean nimmAb(long id, UUID geber) {
        return abfrage.schreibe("UPDATE auftraege SET zustand = 'abgenommen', rest = 0"
                + " WHERE id = ? AND zustand = 'fertig' AND geber = ?", id, geber) == 1;
    }

    @Override
    public boolean laufeAb(long id, UUID nehmer) {
        return abfrage.schreibe("UPDATE auftraege SET zustand = 'abgelaufen', rest = 0"
                + " WHERE id = ? AND zustand = 'angenommen' AND nehmer = ?", id, nehmer) == 1;
    }

    @Override
    public boolean merkeNehmerUngelesen(long id, UUID nehmer) {
        // Wie merkeUngelesen: eine schon stehende Marke ist ein Treffer.
        return abfrage.schreibe("UPDATE auftraege SET nehmer_ungelesen = TRUE"
                + " WHERE id = ? AND nehmer = ? AND nehmer_ungelesen = FALSE", id, nehmer) == 1
                || !abfrage.lies(MariaAuftraege::lies, "SELECT " + SPALTEN + " FROM auftraege"
                + " WHERE id = ? AND nehmer = ? AND nehmer_ungelesen = TRUE", id,
                nehmer).isEmpty();
    }

    // Streit und Entscheid [A13]: je id UND bisheriger Zustand in der Bedingung.

    @Override
    public boolean streite(long id, UUID geber, String grund) {
        return abfrage.schreibe("UPDATE auftraege SET zustand = 'streit', vermerk = LEFT(?, 256)"
                + " WHERE id = ? AND zustand = 'fertig' AND geber = ?", grund, id, geber) == 1;
    }

    @Override
    public boolean entscheide(long id, UUID team, String vermerk) {
        return abfrage.schreibe("UPDATE auftraege SET zustand = 'entschieden', rest = 0,"
                + " entschieden_von = ?, vermerk = LEFT(CONCAT(vermerk, ?), 256)"
                + " WHERE id = ? AND zustand = 'streit'", team, vermerk, id) == 1;
    }

    @Override
    public String vermerk(long id) {
        return abfrage.lies(z -> z.getString("vermerk"),
                "SELECT vermerk FROM auftraege WHERE id = ?", id).stream().findFirst()
                .orElse("");
    }

    // Der Nehmer-Leser [A15]: gelesen wird nur im GELESENEN Zustand (Muster
    // MariaGedenken.GELESEN) - eine neuere Entscheidung nach dem Lesen bleibt ungelesen.

    @Override
    public List<Auftrag> ungeleseneFuerNehmer(UUID nehmer) {
        return abfrage.lies(MariaAuftraege::lies, "SELECT " + SPALTEN + " FROM auftraege"
                + " WHERE nehmer = ? AND nehmer_ungelesen = TRUE ORDER BY id", nehmer);
    }

    @Override
    public boolean nehmerGelesen(long id, UUID nehmer, Auftrag.Zustand zustand) {
        return abfrage.schreibe("UPDATE auftraege SET nehmer_ungelesen = FALSE"
                + " WHERE id = ? AND nehmer = ? AND zustand = ? AND nehmer_ungelesen = TRUE",
                id, nehmer, zustand.schluessel()) == 1;
    }
}
