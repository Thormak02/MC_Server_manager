package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Pferdestand;
import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Die Pferde gegen die echte Datenbank (_test-Schema) [C3] - ohne Zugang uebersprungen. */
class MariaPferdeTest {

    private static Datenbank datenbank;
    private static MariaPferde pferde;
    private static final Instant T0 = Instant.parse("2026-12-08T22:05:00.123456Z");

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url,
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
        datenbank.migriere();
        pferde = new MariaPferde(datenbank);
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
    @DisplayName("lege nur einmal; ersetze nur vom gelesenen Stand; Zeiten auf ms, NULL bleibt")
    void vertrag() {
        UUID anna = UUID.randomUUID();
        assertTrue(pferde.stand(anna).isEmpty());
        Pferdestand neu = Pferdestand.neu(anna, "black", "white_dots", T0);
        assertTrue(pferde.lege(neu));
        assertFalse(pferde.lege(Pferdestand.neu(anna, "white", "none", T0)));
        assertEquals(neu, pferde.stand(anna).orElseThrow());
        Pferdestand eins = neu.mitStufe(Pferdestand.Eigenschaft.SPRUNG, T0)
                .mitRuestung("iron_horse_armor", T0).mitName("blitz", T0);
        assertTrue(pferde.ersetze(neu, eins));
        assertFalse(pferde.ersetze(neu, neu.mitStufe(Pferdestand.Eigenschaft.TEMPO, T0)));
        Pferdestand gelesen = pferde.stand(anna).orElseThrow();
        assertEquals(eins, gelesen);
        assertEquals(1, gelesen.umbenannt());
        assertEquals(null, gelesen.verletztAm());
    }

    @Test
    @DisplayName("31qf - verletzt und zurueck: zustand und verletzt_am kommen genau so wieder [C9]")
    void verletztUndGeheilt() {
        UUID anna = UUID.randomUUID();
        Pferdestand neu = Pferdestand.neu(anna, "black", "none", T0);
        assertTrue(pferde.lege(neu));
        Pferdestand verletzt = neu.mitVerletzung(T0.plusSeconds(3));
        assertTrue(pferde.ersetze(neu, verletzt));
        Pferdestand gelesen = pferde.stand(anna).orElseThrow();
        assertEquals(verletzt, gelesen);
        assertEquals(Pferdestand.VERLETZT, gelesen.zustand());
        assertEquals(verletzt.verletztAm(), gelesen.verletztAm());
        Pferdestand geheilt = gelesen.geheilt(T0.plusSeconds(9));
        assertTrue(pferde.ersetze(gelesen, geheilt));
        assertFalse(pferde.ersetze(gelesen, geheilt), "zweimal heilen vom alten Stand: nein");
        assertEquals(geheilt, pferde.stand(anna).orElseThrow());
        assertEquals(null, pferde.stand(anna).orElseThrow().verletztAm());
    }
}
