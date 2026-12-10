package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Hausbuch;
import de.freimarken.kern.Haushinweis;
import de.freimarken.kern.SpeicherHausmiete;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.Speicherzug;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der Rueckbau-Hinweis gegen die echte Datenbank (_test) [09.12.2026, Bahn F16]: der Weg
 * des Plugins (Hausbuch.merkeRueckbau, hinweise, vermerkeHinweis) mit MariaHaushinweise
 * darunter. Ohne Zugangsdaten sichtbar uebersprungen; im Merge laeuft sie gegen _test.
 */
@DisplayName("Bahn F16: Haushinweis RUECKBAU in MariaDB")
class HaushinweisMariaBahnF16Test {

    private static final Instant T0 = Instant.parse("2026-12-09T23:55:00.123Z");
    private static final UUID ANNA = UUID.fromString("00000000-0000-0000-0000-0000000f160a");
    private static final UUID BERT = UUID.fromString("00000000-0000-0000-0000-0000000f160b");
    private static Datenbank datenbank;

    private final List<String> warnungen = new ArrayList<>();
    private Hausbuch buch;

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url,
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

    @BeforeEach
    void leeren() throws SQLException {
        datenbank.leereAlles();
        // merkeRueckbau braucht nur Hinweisablage, Uhr und Warnung; der Rest ist Geruest.
        buch = new Hausbuch(new SpeicherHausmiete(), new SpeicherKasse(0L), new Speicherzug(),
                () -> null, () -> null, () -> T0, () -> ZoneId.of("Europe/Berlin"));
        buch.gibHinweise(new MariaHaushinweise(datenbank));
        // merkeHinweis schluckt einen Wurf in die Warnung - ohne diese Liste saehe ein
        // gescheitertes INSERT aus wie "es gibt keinen Hinweis".
        buch.gibWarnung(warnungen::add);
    }

    /** Die Rohzeilen (art, gelesen) eines Spielers, nach id. */
    private static List<String> rohzeilen(UUID spieler) throws SQLException {
        List<String> zeilen = new ArrayList<>();
        try (PreparedStatement a = datenbank.verbindung().prepareStatement(
                "SELECT haus, art, gelesen FROM haus_hinweise WHERE spieler = ? ORDER BY id")) {
            a.setString(1, spieler.toString());
            try (ResultSet e = a.executeQuery()) {
                while (e.next()) {
                    zeilen.add(e.getString(1) + "/" + e.getString(2) + "/" + e.getBoolean(3));
                }
            }
        }
        return zeilen;
    }

    @Test
    @DisplayName("F16-1 - RUECKBAU wird geschrieben ('rueckbau' passt in art VARCHAR(12))"
            + " und beim Lesen mit Haus, Art und Zeit geliefert")
    void geschriebenUndGeliefert() throws SQLException {
        buch.merkeRueckbau(ANNA, "anker");
        assertEquals(List.of(), warnungen);
        assertEquals(List.of("anker/rueckbau/false"), rohzeilen(ANNA));
        List<Haushinweis> annas = buch.hinweise(ANNA);
        assertEquals(1, annas.size());
        assertEquals(Haushinweis.Art.RUECKBAU, annas.get(0).art());
        assertEquals("anker", annas.get(0).haus());
        assertEquals(ANNA, annas.get(0).spieler());
        assertEquals(T0, annas.get(0).am(), "Millisekunden ohne Zonenreise");
    }

    @Test
    @DisplayName("F16-2 - gelesen wird einmal vermerkt, das zweite Mal nicht mehr")
    void einmalVermerkt() throws SQLException {
        buch.merkeRueckbau(ANNA, "anker");
        assertEquals(1, buch.vermerkeHinweis(ANNA, "anker", Haushinweis.Art.RUECKBAU));
        assertEquals(List.of("anker/rueckbau/true"), rohzeilen(ANNA));
        assertEquals(List.of(), buch.hinweise(ANNA));
        assertEquals(0, buch.vermerkeHinweis(ANNA, "anker", Haushinweis.Art.RUECKBAU));
        assertEquals(List.of(), warnungen);
    }

    @Test
    @DisplayName("F16-3 - fremder Mieter und fremdes Haus bekommen nichts und vermerken nichts")
    void fremdeBekommenNichts() throws SQLException {
        buch.merkeRueckbau(ANNA, "anker");
        buch.merkeRueckbau(BERT, "kate");
        assertEquals(List.of(), warnungen);
        // Bert hat seine eigene Zeile - sonst waere "bekommt nichts Fremdes" leer erfuellt.
        List<Haushinweis> berts = buch.hinweise(BERT);
        assertEquals(1, berts.size());
        assertEquals("kate", berts.get(0).haus());
        assertTrue(buch.hinweise(ANNA).stream().allMatch(h -> h.spieler().equals(ANNA)
                && h.haus().equals("anker")), buch.hinweise(ANNA).toString());
        // Fremdes Haus: Anna vermerkt fuer "kate" nichts, ihr "anker" bleibt ungelesen.
        assertEquals(0, buch.vermerkeHinweis(ANNA, "kate", Haushinweis.Art.RUECKBAU));
        // Fremder Mieter: Bert vermerkt fuer Annas Haus nichts.
        assertEquals(0, buch.vermerkeHinweis(BERT, "anker", Haushinweis.Art.RUECKBAU));
        long annasNummer = buch.hinweise(ANNA).get(0).id();
        assertEquals(0, buch.vermerkeHinweise(BERT, List.of(annasNummer)),
                "Annas Nummer mit Bert in der Bedingung");
        assertEquals(List.of("anker/rueckbau/false"), rohzeilen(ANNA));
        assertEquals(List.of("kate/rueckbau/false"), rohzeilen(BERT));
        // Gegenrichtung: der Richtige vermerkt.
        assertEquals(1, buch.vermerkeHinweis(BERT, "kate", Haushinweis.Art.RUECKBAU));
        assertEquals(List.of("anker/rueckbau/false"), rohzeilen(ANNA));
    }
}
