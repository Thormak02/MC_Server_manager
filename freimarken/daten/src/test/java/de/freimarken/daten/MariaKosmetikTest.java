package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.KosmetikVertrag;
import de.freimarken.kern.Kosmetikablage;
import de.freimarken.kern.Kosmetikart;
import de.freimarken.kern.Kosmetikstueck;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.sql.SQLException;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Derselbe Vertrag der Kosmetik wie im Arbeitsspeicher - diesmal gegen die echte
 * Datenbank.
 *
 * <p>Ohne Zugangsdaten werden die Tests uebersprungen; sind sie da und die Datenbank
 * antwortet nicht, scheitern sie. Gleiche Linie wie bei {@link MariaFreischaltungenTest}.
 *
 * <p>Die geerbten Faelle pruefen hier die TABELLEN: Den Doppelkauf faengt der
 * Primaerschluessel, das Anlegen ohne Besitz der Fremdschluessel, die mitgenommene
 * Auswahl sein {@code ON DELETE CASCADE}. Die Proben hier oben drauf pruefen, was nur die
 * Datenbank beweisen kann: dass diese Regeln in der Tabelle stehen und nicht im Java, dass
 * die Zeit ohne Zonenversatz in der Spalte steht, dass eine Zeile mit unbekannter Art
 * nichts kaputt macht, und dass jede Loeschung den Traeger in der Bedingung hat.
 */
@DisplayName("Kosmetik in MariaDB")
class MariaKosmetikTest extends KosmetikVertrag {

    private static Datenbank datenbank;
    private static MariaKosmetik ablage;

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
        ablage = new MariaKosmetik(datenbank);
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
    protected Kosmetikablage ablage() {
        return ablage;
    }

    @Test
    @DisplayName("Jede Loeschung nennt den Traeger in der Bedingung - am Wortlaut der Saetze")
    void jedeLoeschungNenntDenTraeger() throws Exception {
        // Die Wirkung allein haelt das nicht: Eine Bedingung ohne Traeger trifft nur
        // dann sichtbar fremde Zeilen, wenn die Probe zufaellig zwei Traeger mit
        // demselben Posten hat. Darum der Satz selbst, ueber Spiegelung - und die Zahl
        // der Saetze dazu, damit ein neuer Satz nicht an dieser Probe vorbeilaeuft.
        Map<String, String> geprueft = new TreeMap<>();
        for (Field feld : MariaKosmetik.class.getDeclaredFields()) {
            if (feld.getType() != String.class || !Modifier.isStatic(feld.getModifiers())) {
                continue;
            }
            feld.setAccessible(true);
            String satz = ((String) feld.get(null)).trim();
            if (satz.startsWith("DELETE") || satz.startsWith("UPDATE")) {
                geprueft.put(feld.getName(), satz);
                assertTrue(satz.contains(" WHERE traeger = ? AND "), feld.getName()
                        + " loescht ohne den Traeger vorn in der Bedingung: " + satz);
            }
        }
        assertEquals(List.of("ABLEGEN", "STADT_BEENDEN", "ZURUECKNEHMEN"),
                List.copyOf(geprueft.keySet()),
                "ein anderer Satz Loeschungen als erwartet - jede neue gehoert hierher");
    }

    @Test
    @DisplayName("Der Fremdschluessel steht in der TABELLE: ohne Besitz keine Zeile in kosmetik_auswahl")
    void fremdschluesselInDerTabelle() throws SQLException {
        // Roh geschrieben, an MariaKosmetik vorbei: Die Regel soll auch fuer einen
        // Schreiber gelten, der das Java nicht kennt.
        UUID anna = UUID.randomUUID();

        assertThrows(SQLException.class, () -> roh("INSERT INTO kosmetik_auswahl"
                + " (traeger, art, posten) VALUES (?, 'titel', 'titel-baumeister')", anna));
        assertEquals(0, zeilen("SELECT COUNT(*) FROM kosmetik_auswahl"));

        // Die Gegenrichtung: MIT Besitz nimmt die Tabelle dieselbe Zeile an.
        ablage.erwirb(stueck(anna, Kosmetikart.TITEL, BAUMEISTER, 3L));
        roh("INSERT INTO kosmetik_auswahl (traeger, art, posten)"
                + " VALUES (?, 'titel', 'titel-baumeister')", anna);
        assertEquals(1, zeilen("SELECT COUNT(*) FROM kosmetik_auswahl"));
    }

    @Test
    @DisplayName("Das CASCADE steht in der TABELLE: ein rohes DELETE auf den Besitz nimmt die Auswahl mit")
    void cascadeInDerTabelle() throws SQLException {
        UUID anna = UUID.randomUUID();
        ablage.erwirb(stueck(anna, Kosmetikart.TITEL, BAUMEISTER, 3L));
        ablage.waehle(anna, Kosmetikart.TITEL, BAUMEISTER);
        assertEquals(1, zeilen("SELECT COUNT(*) FROM kosmetik_auswahl"),
                "die Vorbereitung");

        roh("DELETE FROM kosmetik_besitz WHERE traeger = ?", anna);

        assertEquals(0, zeilen("SELECT COUNT(*) FROM kosmetik_auswahl"));
    }

    @Test
    @DisplayName("Der Zeitpunkt steht OHNE Zonenversatz in der Spalte, auf die Millisekunde")
    void zeitOhneZonenversatz() throws SQLException {
        // Eine Zeit kurz vor Mitternacht UTC: Wer ueber die Zone der JVM rechnet,
        // landet in Berlin schon am naechsten Tag.
        UUID anna = UUID.randomUUID();
        Instant spaet = Instant.parse("2026-12-01T23:30:00.123Z");
        Kosmetikstueck stueck = new Kosmetikstueck(anna, Kosmetikart.TITEL, BAUMEISTER,
                anna, 3L, spaet);

        ablage.erwirb(stueck);

        assertEquals("2026-12-01 23:30:00.123",
                text("SELECT CAST(am AS CHAR) FROM kosmetik_besitz WHERE traeger = ?",
                        anna));
        assertEquals(List.of(stueck), ablage.besitz(anna),
                "und zurueck kommt derselbe Zeitpunkt");
    }

    @Test
    @DisplayName("Roh gelesen: Art als Wort, Zahler und Preis wie gekauft")
    void zeileRoh() throws SQLException {
        UUID kasse = UUID.randomUUID();
        UUID anna = UUID.randomUUID();

        ablage.erwirb(new Kosmetikstueck(kasse, Kosmetikart.KARTENFARBE, FORST, anna, 4L,
                MITTAGS));

        assertEquals("kartenfarbe",
                text("SELECT art FROM kosmetik_besitz WHERE traeger = ?", kasse));
        assertEquals(anna.toString(),
                text("SELECT bezahlt_von FROM kosmetik_besitz WHERE traeger = ?", kasse));
        assertEquals("4", text("SELECT CAST(preis AS CHAR) FROM kosmetik_besitz"
                + " WHERE traeger = ?", kasse));
    }

    @Test
    @DisplayName("Eine Zeile mit einer Art, die das Jar nicht kennt, wird uebergangen - und nichts wirft")
    void unbekannteArtWirdUebergangen() throws SQLException {
        // Geschrieben von einem neueren Jar auf derselben Datenbank. Ein Wurf naehme
        // dem Spieler auch den Titel, den dieses Jar sehr wohl kennt.
        UUID anna = UUID.randomUUID();
        Kosmetikstueck titel = stueck(anna, Kosmetikart.TITEL, BAUMEISTER, 3L);
        ablage.erwirb(titel);
        ablage.waehle(anna, Kosmetikart.TITEL, BAUMEISTER);
        roh("INSERT INTO kosmetik_besitz (traeger, art, posten, bezahlt_von, preis, am)"
                + " VALUES (?, 'zauberstab', 'stab-funken',"
                + " '00000000-0000-0000-0000-000000000001', 2, '2026-12-01 12:00:00.000')",
                anna);
        roh("INSERT INTO kosmetik_auswahl (traeger, art, posten)"
                + " VALUES (?, 'zauberstab', 'stab-funken')", anna);

        assertEquals(List.of(titel), ablage.besitz(anna));
        assertEquals(Map.of(Kosmetikart.TITEL, BAUMEISTER), ablage.auswahl(anna));
        assertEquals(Map.of(anna, Map.of(Kosmetikart.TITEL, BAUMEISTER)),
                ablage.auswahlAller(EnumSet.allOf(Kosmetikart.class)));
        assertEquals(Map.of(Kosmetikart.TITEL, Map.of(BAUMEISTER, 1)),
                ablage.angelegtJePosten(), "auch die Zaehlung uebergeht die fremde Art");
    }

    @Test
    @DisplayName("Eine Besitzzeile, die die Regeln dieses Jars nicht erfuellt, wird uebergangen - und nichts wirft")
    void unbrauchbareZeileWirdUebergangen() throws SQLException {
        // Ein neueres Jar hat die Schluesselregel gelockert, oder jemand hat von Hand in
        // die Tabelle geschrieben. Je Zeile ein anderer Riegel des Kosmetikstuecks: ein
        // Name mit Grossbuchstaben und Leerzeichen, ein negativer Preis, ein Zahler, der
        // keine Kennung ist. Ein Wurf naehme dem Spieler auch den Titel daneben.
        UUID anna = UUID.randomUUID();
        Kosmetikstueck titel = stueck(anna, Kosmetikart.TITEL, BAUMEISTER, 3L);
        ablage.erwirb(titel);
        roh("INSERT INTO kosmetik_besitz (traeger, art, posten, bezahlt_von, preis, am)"
                + " VALUES (?, 'titel', 'Titel Ritter',"
                + " '00000000-0000-0000-0000-000000000001', 2, '2026-12-01 12:00:00.000')",
                anna);
        roh("INSERT INTO kosmetik_besitz (traeger, art, posten, bezahlt_von, preis, am)"
                + " VALUES (?, 'titel', 'titel-schuld',"
                + " '00000000-0000-0000-0000-000000000001', -1, '2026-12-01 12:00:00.000')",
                anna);
        roh("INSERT INTO kosmetik_besitz (traeger, art, posten, bezahlt_von, preis, am)"
                + " VALUES (?, 'titel', 'titel-zahler',"
                + " 'keine-kennung-keine-kennung-keine-ke', 2, '2026-12-01 12:00:00.000')",
                anna);
        assertEquals(4, zeilen("SELECT COUNT(*) FROM kosmetik_besitz"), "die Vorbereitung");

        assertEquals(List.of(titel), ablage.besitz(anna));
        assertEquals(4, zeilen("SELECT COUNT(*) FROM kosmetik_besitz"),
                "uebergangen heisst nicht geloescht - die Zeilen bleiben stehen");
    }

    @Test
    @DisplayName("leereAlles raeumt Besitz und Auswahl mit weg")
    void leereAllesRaeumtMitWeg() throws SQLException {
        UUID anna = UUID.randomUUID();
        ablage.erwirb(stueck(anna, Kosmetikart.TITEL, BAUMEISTER, 3L));
        ablage.waehle(anna, Kosmetikart.TITEL, BAUMEISTER);

        datenbank.leereAlles();

        assertEquals(0, zeilen("SELECT COUNT(*) FROM kosmetik_auswahl"));
        assertEquals(0, zeilen("SELECT COUNT(*) FROM kosmetik_besitz"));
    }

    /** Eine Anweisung mit dem Traeger als einzigem Platzhalter, an der Ablage vorbei. */
    private static void roh(String sql, UUID traeger) throws SQLException {
        try (var anfrage = datenbank.verbindung().prepareStatement(sql)) {
            anfrage.setString(1, traeger.toString());
            anfrage.executeUpdate();
        }
    }

    /** Eine Zahl, mit rohem SQL gezaehlt. */
    private static int zeilen(String sql) throws SQLException {
        try (var anfrage = datenbank.verbindung().prepareStatement(sql);
             var ergebnis = anfrage.executeQuery()) {
            ergebnis.next();
            return ergebnis.getInt(1);
        }
    }

    /** Ein Wert als TEXT, ohne jede Umrechnung. */
    private static String text(String sql, UUID traeger) throws SQLException {
        try (var anfrage = datenbank.verbindung().prepareStatement(sql)) {
            anfrage.setString(1, traeger.toString());
            try (var ergebnis = anfrage.executeQuery()) {
                assertTrue(ergebnis.next(), "die Zeile muss da sein");
                return ergebnis.getString(1);
            }
        }
    }
}
