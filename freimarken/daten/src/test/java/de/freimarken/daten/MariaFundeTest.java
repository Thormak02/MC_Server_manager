package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.FundVertrag;
import de.freimarken.kern.Fundablage;
import de.freimarken.kern.Fundbuch;
import de.freimarken.kern.Fundstelle;
import de.freimarken.kern.Fundverzeichnis;
import de.freimarken.kern.Fundwerte;
import de.freimarken.kern.Kasse;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Quader;
import de.freimarken.kern.ZwischenspeicherGrundstuecke;
import de.freimarken.kern.ZwischenspeicherLager;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Derselbe Fundvertrag wie im Arbeitsspeicher - diesmal gegen die echte Datenbank.
 *
 * <p>Ohne Zugangsdaten werden die Proben uebersprungen. Oben drauf, was nur die Datenbank
 * beweisen kann: eine Zeile je Spieler UND Stelle, und dass ein Fund im Zug ganz oder gar
 * nicht geschrieben wird - wirft die Kasse, steht auch der Eintrag nicht da.
 */
@DisplayName("Fundstuecke in MariaDB")
class MariaFundeTest extends FundVertrag {

    private static Datenbank datenbank;
    private static MariaFunde funde;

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
        funde = new MariaFunde(datenbank);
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

    @Override
    protected Fundablage ablage() {
        return funde;
    }

    @Test
    @DisplayName("Zwei Stellen sind ZWEI Zeilen, dieselbe zweimal ist EINE")
    void eineZeileJeStelle() throws SQLException {
        UUID anna = UUID.randomUUID();

        funde.merke(anna, BRUNNENEI, MITTAGS);
        funde.merke(anna, KIRCHTURM, SPAETER);
        funde.merke(anna, BRUNNENEI, SPAETER);

        assertEquals(2, zeilen(anna));
    }

    @Test
    @DisplayName("leereAlles raeumt die Funde mit weg")
    void leereAllesRaeumtMitWeg() throws SQLException {
        UUID anna = UUID.randomUUID();
        funde.merke(anna, BRUNNENEI, MITTAGS);

        datenbank.leereAlles();

        assertEquals(0, zeilen(anna));
    }

    @Test
    @DisplayName("Ein Fund im Zug: wirft die Kasse, steht weder Eintrag noch Buchung da")
    void ganzOderGarNicht() throws SQLException {
        UUID anna = UUID.randomUUID();
        MariaKasse echteKasse = new MariaKasse(datenbank, 0L);
        Datenbankzug zug = new Datenbankzug(datenbank,
                new ZwischenspeicherLager(new MariaLager(datenbank)),
                new ZwischenspeicherGrundstuecke(new MariaGrundstuecke(datenbank)));
        Fundverzeichnis verzeichnis = Fundverzeichnis.ausStellen(List.of(new Fundstelle(
                BRUNNENEI, Fundstelle.Art.KLICK, Fundstelle.Stufe.SCHWER,
                Fundstelle.Bereich.STADT, new Quader(23, -57, 0, 23, -57, 0), "Ein Ei")));
        Fundwerte werte = new Fundwerte(Map.of(
                Fundstelle.Stufe.LEICHT, new Fundwerte.Belohnung(1L),
                Fundstelle.Stufe.MITTEL, new Fundwerte.Belohnung(2L),
                Fundstelle.Stufe.SCHWER, new Fundwerte.Belohnung(250L,
                        Optional.of("titel-wanderer"))),
                new Fundwerte.Belohnung(0L));
        Clock uhr = Clock.fixed(MITTAGS, ZoneOffset.UTC);
        Kasse kaputt = new KaputteKasse(echteKasse);
        Fundbuch gestoert = new Fundbuch(funde, verzeichnis, werte, kaputt,
                new MariaKosmetik(datenbank), () -> Kosmetikwerte.VORGABE, zug, uhr);

        assertEquals(Fundbuch.Bescheid.GESTOERT, gestoert.finde(anna, BRUNNENEI).bescheid());

        assertEquals(0, zeilen(anna), "der Eintrag ist mit der Buchung zurueckgenommen");
        assertEquals(0L, echteKasse.summeSeit(anna, Instant.EPOCH, Buchungsgrund.FUNDSTUECK));

        Fundbuch heil = new Fundbuch(funde, verzeichnis, werte, echteKasse,
                new MariaKosmetik(datenbank), () -> Kosmetikwerte.VORGABE, zug, uhr);
        Fundbuch.Fund fund = heil.finde(anna, BRUNNENEI);

        assertEquals(Fundbuch.Bescheid.NEU, fund.bescheid());
        assertEquals(Optional.of("titel-wanderer"), fund.kosmetik());
        assertTrue(fund.alleBelohnt());
        assertEquals(2, zeilen(anna), "die Stelle und die Marke fuer alle gefunden");
        assertEquals(250L, echteKasse.summeSeit(anna, Instant.EPOCH,
                Buchungsgrund.FUNDSTUECK));
        assertEquals(Fundbuch.Bescheid.SCHON_GEFUNDEN,
                heil.finde(anna, BRUNNENEI).bescheid());
        assertEquals(250L, echteKasse.summeSeit(anna, Instant.EPOCH,
                Buchungsgrund.FUNDSTUECK), "der zweite Klick zahlt nichts");
    }

    @Test
    @DisplayName("Der zweite schwere Fund mit DERSELBEN Kosmetik zahlt im Zug - der Titel ist"
            + " schon da, und das stoert nichts")
    void zweiterSchwererFund() throws SQLException {
        // DER NORMALFALL und nicht der Rand: Fuenf schwere Stellen teilen sich einen Titel.
        // Ab dem zweiten Fund stoesst das Freischalten auf eine vorhandene Zeile in
        // kosmetik_besitz - INNERHALB der Transaktion des Zuges. Wuerfe das, waere jeder
        // weitere schwere Fund fuer immer GESTOERT: Niemand bekaeme doppelt, aber auch
        // niemand etwas.
        UUID anna = UUID.randomUUID();
        MariaKasse kasse = new MariaKasse(datenbank, 0L);
        MariaKosmetik kosmetik = new MariaKosmetik(datenbank);
        Datenbankzug zug = new Datenbankzug(datenbank,
                new ZwischenspeicherLager(new MariaLager(datenbank)),
                new ZwischenspeicherGrundstuecke(new MariaGrundstuecke(datenbank)));
        Fundverzeichnis verzeichnis = Fundverzeichnis.ausStellen(List.of(
                new Fundstelle(BRUNNENEI, Fundstelle.Art.KLICK, Fundstelle.Stufe.SCHWER,
                        Fundstelle.Bereich.STADT, new Quader(23, -57, 0, 23, -57, 0), "Ein Ei"),
                new Fundstelle(KIRCHTURM, Fundstelle.Art.ORT, Fundstelle.Stufe.SCHWER,
                        Fundstelle.Bereich.STADT, new Quader(55, 60, -60, 61, 66, -54),
                        "Oben"),
                new Fundstelle("glocke", Fundstelle.Art.KLICK, Fundstelle.Stufe.LEICHT,
                        Fundstelle.Bereich.UMLAND, new Quader(1, -60, 1, 1, -60, 1),
                        "Glocke")));
        Fundwerte werte = new Fundwerte(Map.of(
                Fundstelle.Stufe.LEICHT, new Fundwerte.Belohnung(1L),
                Fundstelle.Stufe.MITTEL, new Fundwerte.Belohnung(2L),
                Fundstelle.Stufe.SCHWER, new Fundwerte.Belohnung(250L,
                        Optional.of("titel-wanderer"))),
                new Fundwerte.Belohnung(0L));
        Fundbuch buch = new Fundbuch(funde, verzeichnis, werte, kasse, kosmetik,
                () -> Kosmetikwerte.VORGABE, zug, Clock.fixed(MITTAGS, ZoneOffset.UTC));

        Fundbuch.Fund erster = buch.finde(anna, BRUNNENEI);
        Fundbuch.Fund zweiter = buch.finde(anna, KIRCHTURM);

        assertEquals(Fundbuch.Bescheid.NEU, erster.bescheid());
        assertEquals(Optional.of("titel-wanderer"), erster.kosmetik());
        assertEquals(Fundbuch.Bescheid.NEU, zweiter.bescheid(),
                "der vorhandene Titel darf den Zug nicht werfen lassen: " + zweiter.stoerung());
        assertEquals(Optional.empty(), zweiter.kosmetik(), "nichts NEU freigeschaltet");
        assertEquals(List.of(), zweiter.nichtVergeben());
        assertEquals(500L, kasse.summeSeit(anna, Instant.EPOCH, Buchungsgrund.FUNDSTUECK));
        assertEquals(2, zeilen(anna));
        assertEquals(1, kosmetik.besitz(anna).size());
    }

    /** Eine Kasse, die beim Gutschreiben wirft - sonst die echte. */
    private record KaputteKasse(Kasse echte) implements Kasse {

        @Override
        public long guthaben(UUID spieler) {
            return echte.guthaben(spieler);
        }

        @Override
        public boolean eroeffne(UUID spieler) {
            return echte.eroeffne(spieler);
        }

        @Override
        public boolean abbuchen(UUID spieler, long betrag, Buchungsgrund grund) {
            return echte.abbuchen(spieler, betrag, grund);
        }

        @Override
        public void gutschreiben(UUID spieler, long betrag, Buchungsgrund grund) {
            throw new IllegalStateException("Probe: die Kasse antwortet nicht");
        }

        @Override
        public List<de.freimarken.kern.Buchung> verlauf(UUID spieler, int hoechstens) {
            return echte.verlauf(spieler, hoechstens);
        }

        @Override
        public long summeSeit(UUID spieler, Instant ab, Buchungsgrund grund) {
            return echte.summeSeit(spieler, ab, grund);
        }
    }

    private static int zeilen(UUID spieler) throws SQLException {
        try (var anfrage = datenbank.verbindung().prepareStatement(
                "SELECT COUNT(*) FROM fundstuecke WHERE spieler = ?")) {
            anfrage.setString(1, spieler.toString());
            try (var ergebnis = anfrage.executeQuery()) {
                ergebnis.next();
                return ergebnis.getInt(1);
            }
        }
    }
}
