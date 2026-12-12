package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.freimarken.kern.Berichtsablage;
import de.freimarken.kern.BerichtVertrag;
import de.freimarken.kern.Warenpreis;
import de.freimarken.kern.Wirtschaftsgruppe;
import de.freimarken.kern.Wirtschaftswoche;
import de.freimarken.kern.Zug;
import de.freimarken.kern.ZwischenspeicherGrundstuecke;
import de.freimarken.kern.ZwischenspeicherLager;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Der Wirtschaftsbericht in MariaDB")
class MariaBerichtTest extends BerichtVertrag {

    private static Datenbank datenbank;

    @BeforeAll
    static void verbinden() throws SQLException {
        Assumptions.assumeFalse(System.getProperty("freimarken.db.url", "").isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(System.getProperty("freimarken.db.url"),
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
    }

    @AfterAll
    static void trennen() {
        if (datenbank != null) {
            datenbank.close();
        }
    }

    private final Abfrage direkt = new Abfrage(datenbank, "Probe");

    @BeforeEach
    void leeren() throws SQLException {
        datenbank.leereAlles();
    }

    private static Zug zug() {
        return new Datenbankzug(datenbank, new ZwischenspeicherLager(new MariaLager(datenbank)),
                new ZwischenspeicherGrundstuecke(new MariaGrundstuecke(datenbank)));
    }

    @Override
    protected Berichtsablage ablage() {
        return new MariaBericht(datenbank, zug());
    }

    @Override
    protected long buche(UUID konto, Instant zeitpunkt, String grund, long betrag) {
        direkt.schreibe("INSERT INTO kassen (spieler, mark) VALUES (?, 0)"
                + " ON DUPLICATE KEY UPDATE mark = mark", konto);
        aendereOhneBuchung(konto, betrag);
        direkt.schreibe("INSERT INTO buchungen (spieler, zeitpunkt, grund, betrag, stand_nachher)"
                + " VALUES (?, ?, ?, ?, 0)", konto, zeitpunkt, grund, betrag);
        return direkt.lies(zeile -> zeile.getLong(1), "SELECT MAX(id) FROM buchungen").getFirst();
    }

    @Override
    protected void aendereOhneBuchung(UUID konto, long betrag) {
        assertEquals(1, direkt.schreibe("UPDATE kassen SET mark = mark + ? WHERE spieler = ?",
                betrag, konto));
    }

    @Override
    protected void gruendeStadt(UUID kasse) {
        long stadt = new MariaLager(datenbank).freistadtAnlegen("freimarken:freistaedte", 1, 1,
                kasse, 5L, "lindau").id();
        assertEquals(1, direkt.schreibe("UPDATE parzellen SET kasse = ? WHERE id = ?", kasse,
                stadt));
    }

    @Override
    protected void loeseStadtAuf(UUID kasse) {
        assertEquals(1, direkt.schreibe("DELETE FROM parzellen WHERE kasse = ?", kasse));
    }

    @Override
    protected void gruendeBuendnis(UUID buendnis, UUID stadtkasse) {
        assertEquals(1, direkt.schreibe("INSERT INTO buendnis_mitglied (stadt, buendnis, name,"
                + " fuehrt, eingezahlt, seit) VALUES (?, ?, 'hanse', TRUE, 0, ?)", stadtkasse,
                buendnis, MITTAGS));
    }

    @Override
    protected void spielt(UUID spieler, LocalDate tag, boolean taetig) {
        direkt.schreibe("INSERT INTO spielzeit (spieler, tag, sekunden, taetig_sekunden)"
                + " VALUES (?, ?, 60, ?)", spieler, tag, taetig ? 60 : 0);
    }

    @Override
    protected Map<String, Long> gruppen(LocalDate bis) {
        Map<String, Long> gruppen = new TreeMap<>();
        direkt.lies(zeile -> {
            gruppen.put(zeile.getString("gruppe"), zeile.getLong("netto"));
            return true;
        }, "SELECT gruppe, netto FROM wirtschaft_gruppe WHERE bis = ?", bis);
        return gruppen;
    }

    @Override
    protected Set<Warenpreis> preise(LocalDate tag) {
        return Set.copyOf(direkt.lies(zeile -> new Warenpreis(zeile.getString("ware"),
                zeile.getLong("hundertstel"), zeile.getInt("haendler")),
                "SELECT ware, hundertstel, haendler FROM wirtschaft_preis WHERE tag = ?", tag));
    }

    @Test
    @DisplayName("Gewoehnliches Land hat keine Kasse und nimmt der Geldmenge nichts weg")
    void landOhneKasse() {
        new MariaLager(datenbank).anlegen("freimarken:marktstadt", 1, 1, new UUID(0L, 1L), 5L);
        long id = buche(new UUID(0L, 1L), MITTAGS, "eroeffnung", 1_000L);

        assertEquals(1_000L, ablage().geldmengeNach(id));
    }

    @Test
    @DisplayName("Scheitert eine Gruppe, steht auch die Woche nicht da")
    void ganzOderGarNicht() {
        direkt.schreibe("INSERT INTO wirtschaft_gruppe (bis, gruppe, netto) VALUES (?, 'boden', 1)",
                SONNTAG);

        assertThrows(IllegalStateException.class, () -> ablage().schliesseAb(
                new Wirtschaftswoche(SONNTAG, SONNTAG, 1L, 1, 1L),
                Map.of(Wirtschaftsgruppe.BODEN, 2L)));

        assertEquals(List.of(), ablage().letzteWoche().stream().toList());
        assertEquals(Map.of("boden", 1L), gruppen(SONNTAG));
    }
}
