package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Meldestand;
import de.freimarken.kern.Meldung;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Bahn F17: die Vorschlagsnummern gegen die echte Datenbank - {@code LIMIT ?}, nach der
 * Nummer absteigend, nur unerledigte.
 *
 * <p>Ohne Zugangsdaten uebersprungen (in der Bahnkopie immer); im Merge gegen
 * {@code freimarken_test}. Die Zeitpunkte laufen GEGEN die Nummern, damit eine Sortierung
 * nach {@code gemeldet_am} sichtbar falsch waere.
 */
@DisplayName("Bahn F17: Meldungsnummern in MariaDB")
class MeldungenMariaBahnF17Test {

    private static final Instant MITTAGS = Instant.parse("2026-12-09T12:00:00Z");

    private static Datenbank datenbank;
    private static MariaMeldungen meldungen;

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt. "
                        + "Erst skripte/mariadb_einrichten.bat ausfuehren.");

        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
        meldungen = new MariaMeldungen(datenbank);
    }

    @AfterAll
    static void trennen() {
        if (datenbank != null) {
            datenbank.close();
        }
    }

    @BeforeEach
    void leeren() throws SQLException {
        datenbank.leereAlles();
    }

    @Test
    @DisplayName("F17-9 - LIMIT 20, die hoechsten Nummern zuerst, eine erledigte fehlt")
    void limitUndReihenfolge() {
        List<Long> angelegt = new ArrayList<>();
        UUID anna = UUID.randomUUID();
        UUID moderator = UUID.randomUUID();
        for (int i = 1; i <= 50; i++) {
            angelegt.add(meldungen.lege(anna, UUID.randomUUID(), "Vorfall " + i, "altfurt",
                    0, -60, 0, MITTAGS.minusSeconds(60L * i)).nummer());
        }
        // AUTO_INCREMENT beginnt nach leereAlles nicht unbedingt bei 1 - die Erwartung
        // kommt aus den gelieferten Nummern, nicht aus einer getippten Zahl.
        List<Long> absteigend = new ArrayList<>(angelegt);
        absteigend.sort(Comparator.reverseOrder());

        List<Long> zwanzig = meldungen.offeneNummern(20);

        assertEquals(absteigend.subList(0, 20), zwanzig);

        Meldung neueste = meldungen.lies(absteigend.get(0)).orElseThrow();
        Meldung genommen = neueste.inArbeitVon(moderator, MITTAGS);
        assertTrue(meldungen.schreibe(genommen, Meldestand.OFFEN));
        assertTrue(meldungen.schreibe(genommen.erledigt(Meldestand.ABGEWIESEN, moderator, "",
                MITTAGS), Meldestand.IN_ARBEIT));

        List<Long> danach = meldungen.offeneNummern(20);
        assertFalse(danach.contains(absteigend.get(0)), danach.toString());
        assertEquals(absteigend.subList(1, 21), danach);
        assertEquals(3, meldungen.offeneNummern(3).size());
        assertEquals(49, meldungen.offeneNummern(100).size());
        assertThrows(IllegalArgumentException.class, () -> meldungen.offeneNummern(0));
    }
}
