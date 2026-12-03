package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Termin;
import de.freimarken.kern.Terminablage;
import de.freimarken.kern.Terminbuch;
import de.freimarken.kern.TerminVertrag;
import de.freimarken.kern.Terminwerte;
import de.freimarken.kern.Zugattrappe;
import de.freimarken.kern.ZwischenspeicherGrundstuecke;
import de.freimarken.kern.ZwischenspeicherLager;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Termine in MariaDB")
class MariaTermineTest extends TerminVertrag {

    private static Datenbank datenbank;

    @BeforeAll
    static void verbinden() throws SQLException {
        Assumptions.assumeFalse(System.getProperty("freimarken.db.url", "").isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = oeffne();
        datenbank.migriere();
    }

    private static Datenbank oeffne() {
        return new Datenbank(System.getProperty("freimarken.db.url"),
                System.getProperty("freimarken.db.benutzer"),
                System.getProperty("freimarken.db.passwort"));
    }

    @AfterAll
    static void trennen() {
        if (datenbank != null) {
            datenbank.close();
        }
    }

    @Override
    protected Terminablage ablage() {
        try {
            datenbank.leereAlles();
        } catch (SQLException fehler) {
            throw new IllegalStateException(fehler);
        }
        return new MariaTermine(datenbank);
    }

    /** Alle Werte dieser Spalten, Zeile fuer Zeile. */
    private static List<String> spalten(String was, String tabelle) throws SQLException {
        try (Statement frage = datenbank.verbindung().createStatement();
             var antwort = frage.executeQuery("SELECT CONCAT_WS('|', " + was + ") FROM " + tabelle
                     + " ORDER BY nummer")) {
            List<String> zeilen = new ArrayList<>();
            while (antwort.next()) {
                zeilen.add(antwort.getString(1));
            }
            return zeilen;
        }
    }

    @Test
    @DisplayName("Verbergen leert die Spalten wirklich, auch fuer ein spaetes Aendern - Betrag und Zeit bleiben")
    void geleert() throws SQLException {
        Terminablage ablage = ablage();
        Termin termin = ablage.lege("Klarname", "Beleidigung", JETZT, JETZT.plusSeconds(60L),
                LEITER, JETZT);
        ablage.merkePreis(termin.nummer(), ANNA, 500L, LEITER, JETZT);

        assertTrue(ablage.verbirg(termin.nummer()));
        ablage.aendere(termin);

        assertEquals(List.of("||1"), spalten("titel, beschreibung, verborgen", "termine"));
        assertEquals(List.of("weg|500|2026-12-03 18:00:00.000"),
                spalten("COALESCE(spieler, 'weg'), mark, am", "termin_preise"));
    }

    @Test
    @DisplayName("Aendern laesst stehen, was es nicht schreibt")
    void nurDieVier() {
        Terminablage ablage = ablage();
        // Der Rand zaehlt nicht mit, also darf er auch die Spalte nicht sprengen.
        String titel = "x".repeat(Termin.LAENGSTER_TITEL);
        Termin alt = ablage.lege(" " + titel, "", JETZT, JETZT.plusSeconds(60L), LEITER, JETZT);

        ablage.aendere(new Termin(alt.nummer(), "fremd", "anders", "Text", JETZT,
                JETZT.plusSeconds(90L), JETZT, ANNA, JETZT.plusSeconds(5L)));

        assertEquals(new Termin(alt.nummer(), null, titel, "Text", JETZT,
                        JETZT.plusSeconds(90L), JETZT, LEITER, JETZT),
                ablage.hole(alt.nummer()).orElseThrow());
    }

    @Test
    @DisplayName("Die Zeile des Wettbewerbs verbraucht keine Nummern, auch unveraendert nicht")
    void nummernBleibenKlein() {
        Terminablage ablage = ablage();
        for (int tag = 0; tag < 3; tag++) {
            ablage.setzeFest("angeln", "Angeln", "", JETZT, JETZT.plusSeconds(60L), JETZT);
        }

        assertEquals(ablage.kommende(JETZT).getFirst().nummer() + 1L, ablage.lege("Fest", "",
                JETZT, JETZT.plusSeconds(60L), null, JETZT).nummer());
    }

    @Test
    @DisplayName("Wirft es nach der Preiszeile oder nach der Gutschrift, bleibt beides aus")
    void preisGanzOderGarNicht() {
        Terminablage ablage = ablage();
        Kasse kasse = new MariaKasse(datenbank, 0L);
        Zugattrappe zug = new Zugattrappe(new Datenbankzug(datenbank,
                new ZwischenspeicherLager(new MariaLager(datenbank)),
                new ZwischenspeicherGrundstuecke(new MariaGrundstuecke(datenbank))));
        Terminbuch buch = new Terminbuch(zug.um(Terminablage.class, "termine", ablage),
                new MariaChronik(datenbank), zug.um(Kasse.class, "kasse", kasse), zug,
                () -> new Terminwerte(List.of(), 60, 50, 10, 1_000L), () -> ZoneOffset.UTC);
        long nummer = ablage.lege("Fest", "", JETZT, JETZT.plusSeconds(60L), null, JETZT)
                .nummer();

        // hole, preisSumme, merkePreis, gutschreiben
        for (int schritt = 3; schritt <= 4; schritt++) {
            zug.neu();
            zug.wirftNach(schritt, new IllegalStateException("Probe"));
            assertEquals(Terminbuch.Bescheid.GESTOERT,
                    buch.preis(LEITER, nummer, ANNA, 700L, JETZT).bescheid());
            assertEquals(List.of(), ablage.preise(nummer), "Schritt " + schritt);
            assertEquals(0L, kasse.guthaben(ANNA), "Schritt " + schritt);
        }
        zug.neu();
        assertEquals(Terminbuch.Bescheid.BEZAHLT,
                buch.preis(LEITER, nummer, ANNA, 700L, JETZT).bescheid());
        assertEquals(700L, kasse.guthaben(ANNA));
        assertEquals(700L, kasse.summeSeit(ANNA, Instant.EPOCH, Buchungsgrund.TERMIN_PREIS));
    }

    @Test
    @DisplayName("Ist ein anderer Preis noch unterwegs, wartet der Deckel auf ihn")
    void deckelWartet() throws Exception {
        Terminablage ablage = ablage();
        Kasse kasse = new MariaKasse(datenbank, 0L);
        Terminbuch buch = new Terminbuch(ablage, new MariaChronik(datenbank), kasse,
                new Datenbankzug(datenbank,
                        new ZwischenspeicherLager(new MariaLager(datenbank)),
                        new ZwischenspeicherGrundstuecke(new MariaGrundstuecke(datenbank))),
                () -> new Terminwerte(List.of(), 60, 50, 10, 1_000L), () -> ZoneOffset.UTC);
        long nummer = ablage.lege("Fest", "", JETZT, JETZT.plusSeconds(60L), null, JETZT)
                .nummer();
        try (Datenbank andere = oeffne()) {
            Connection unterwegs = andere.verbindung();
            unterwegs.setAutoCommit(false);
            new MariaTermine(andere).merkePreis(nummer, UUID.randomUUID(), 900L, LEITER, JETZT);
            Thread server = new Thread(() -> {
                try {
                    Thread.sleep(700L);
                    unterwegs.commit();
                } catch (InterruptedException | SQLException fehler) {
                    throw new IllegalStateException(fehler);
                }
            });
            server.start();

            buch.preis(LEITER, nummer, ANNA, 700L, JETZT);

            server.join();
        }
        assertEquals(900L, ablage.preisSumme(JETZT), "mehr als 1.000 gehen heute nicht hinaus");
        assertEquals(0L, kasse.guthaben(ANNA));
        assertEquals(100L, buch.preis(LEITER, nummer, ANNA, 700L, JETZT).rest());
    }
}
