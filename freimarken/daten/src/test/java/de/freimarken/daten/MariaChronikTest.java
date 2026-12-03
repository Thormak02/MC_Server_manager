package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Art;
import de.freimarken.kern.Chronikablage;
import de.freimarken.kern.Chronikart;
import de.freimarken.kern.Chronikbuch;
import de.freimarken.kern.ChronikVertrag;
import de.freimarken.kern.Chronikzeile;
import de.freimarken.kern.Termin;
import de.freimarken.kern.Terminablage;
import de.freimarken.kern.Terminbuch;
import de.freimarken.kern.Terminwerte;
import de.freimarken.kern.Zugattrappe;
import de.freimarken.kern.ZwischenspeicherGrundstuecke;
import de.freimarken.kern.ZwischenspeicherLager;
import java.sql.SQLException;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Die Chronik in MariaDB")
class MariaChronikTest extends ChronikVertrag {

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

    @Override
    protected Chronikablage ablage() {
        try {
            datenbank.leereAlles();
        } catch (SQLException fehler) {
            throw new IllegalStateException(fehler);
        }
        return new MariaChronik(datenbank);
    }

    @Test
    @DisplayName("Die Zeit steht in UTC in der Spalte, und eine fremde Art stoert niemanden")
    void spalten() {
        Chronikablage ablage = ablage();
        ablage.merke(new Chronikzeile(Chronikzeile.KEINE_NUMMER, Chronikart.TERMIN, "7", MITTAGS,
                "Fest", null, null, null, false));
        Abfrage direkt = new Abfrage(datenbank, "Probe");
        direkt.schreibe("INSERT INTO chronik (art, bezug, am, name) VALUES ('buendnis', '7', ?, '')",
                MITTAGS);

        assertEquals(List.of("7"), ablage.alle().stream().map(Chronikzeile::bezug).toList());
        assertEquals(List.of("2026-12-03 12:00:00.123", "2026-12-03 12:00:00.123"),
                direkt.lies(zeile -> zeile.getString(1),
                        "SELECT CAST(am AS CHAR) FROM chronik ORDER BY nummer"));
    }

    @Test
    @DisplayName("Eine Stadt aus dem Lager kommt mit ihrem Weltschluessel hinein, und nur einmal")
    void stadtAusDemLager() {
        Chronikablage ablage = ablage();
        MariaLager lager = new MariaLager(datenbank);
        String welt = "freimarken:freistaedte";
        lager.freistadtAnlegen(welt, 1, 1, ANNA, 5L, "lindau");

        for (int lauf = 0; lauf < 2; lauf++) {
            new Chronikbuch(ablage.alle()).staedte(welt, lager.besitzIn(welt, Art.FREISTADT),
                    MITTAGS).forEach(neue -> assertTrue(ablage.merke(neue)));
        }

        assertEquals(List.of("STADT_GEGRUENDET lindau " + welt), ablage.alle().stream()
                .map(zeile -> zeile.art() + " " + zeile.name() + " " + zeile.welt()).toList());
    }

    @Test
    @DisplayName("Einen Termin zu entfernen leert auch seine Chronikzeile - oder keines von beiden")
    void entfernenGanzOderGarNicht() {
        Chronikablage ablage = ablage();
        Zugattrappe zug = new Zugattrappe(new Datenbankzug(datenbank,
                new ZwischenspeicherLager(new MariaLager(datenbank)),
                new ZwischenspeicherGrundstuecke(new MariaGrundstuecke(datenbank))));
        Terminablage termine = new MariaTermine(datenbank);
        Terminbuch buch = new Terminbuch(zug.um(Terminablage.class, "termine", termine),
                zug.um(Chronikablage.class, "chronik", ablage), new MariaKasse(datenbank, 0L), zug,
                () -> Terminwerte.VORGABE, () -> ZoneOffset.UTC);
        Termin termin = termine.lege("Klarname", "", MITTAGS, MITTAGS, null, MITTAGS);
        new Chronikbuch(ablage.alle()).termine(List.of(termin)).forEach(ablage::merke);

        // hole, chronik.verbirg, termine.verbirg
        for (int schritt = 2; schritt <= 3; schritt++) {
            zug.neu();
            zug.wirftNach(schritt, new IllegalStateException("Probe"));
            assertEquals(Terminbuch.Bescheid.GESTOERT, buch.entferne(termin.nummer()).bescheid());
            assertEquals("Klarname", ablage.alle().getFirst().name(), "Schritt " + schritt);
            assertEquals(List.of(termin), termine.beendete(MITTAGS), "Schritt " + schritt);
        }
        zug.neu();
        assertEquals(Terminbuch.Bescheid.ENTFERNT, buch.entferne(termin.nummer()).bescheid());
        assertEquals("", ablage.alle().getFirst().name());
        assertTrue(ablage.alle().getFirst().verborgen());
    }
}
