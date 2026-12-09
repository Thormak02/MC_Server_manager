package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Bannerform;
import de.freimarken.kern.Gedenkablage;
import de.freimarken.kern.Gedenkwerte;
import de.freimarken.kern.Wappen;
import de.freimarken.kern.Wappenablage;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das SQL der Runden 12/13 gegen die ECHTE Datenbank (_test-Schema) [09.12.2026, Bahn F15,
 * Block 1b-d] - nur, was 31kc-12 (AuftraegeBahnATest), 31na-05/31na-34 (GedenkVertrag) und
 * MariaWappenTest noch nicht halten. Ohne Zugangsdaten sichtbar uebersprungen. Erwartungen aus
 * dem Code nach Merge 13.
 */
@DisplayName("Bahn F15: Auftraege, Gedenken und Wappen in MariaDB")
class SqlMariaBahnF15Test {

    private static final UUID GEBER = new UUID(0L, 1521L);
    private static final UUID BERT = new UUID(0L, 1522L);
    private static final UUID FREMD = new UUID(0L, 1523L);
    private static final UUID TEAM = new UUID(0L, 1524L);
    private static final Instant T0 = Instant.parse("2026-12-09T11:00:00.123Z");
    /** Ein Zeichen mit zwei Bytes in utf8mb4 - als Zahl, damit die Datei ASCII bleibt. */
    private static final String AE = String.valueOf((char) 0xE4);

    private static Datenbank datenbank;

    @BeforeAll
    static void verbinden() throws SQLException {
        String url = System.getProperty("freimarken.db.url", "");
        Assumptions.assumeFalse(url.isBlank(),
                "Keine Zugangsdaten - data/freimarken/datenbank.properties fehlt.");
        datenbank = new Datenbank(url, System.getProperty("freimarken.db.benutzer"),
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
    }

    private static Abfrage direkt() {
        return new Abfrage(datenbank, "Probe F15");
    }

    private static long zahl(String sql, Object... werte) {
        return direkt().lies(z -> z.getLong(1), sql, werte).getFirst();
    }

    // ---- b) MariaAuftraege [A13] -------------------------------------------------------

    /** Ein Dienst bis "streit" mit diesem Grund. */
    private static long imStreit(MariaAuftraege ablage, String grund) {
        Auftrag a = ablage.lege(new Auftrag(0L, GEBER, Auftrag.DIENST, null, 0, 0, "Zaun",
                1_000L, 1_000L, 50L, Auftrag.Zustand.OFFEN, T0, T0.plusSeconds(3_600L)));
        assertTrue(ablage.nimmAn(a.id(), BERT));
        assertTrue(ablage.meldeFertig(a.id(), BERT, T0));
        assertTrue(ablage.streite(a.id(), GEBER, grund));
        assertEquals(grund, ablage.vermerk(a.id()), "der Grund steht ungekuerzt");
        return a.id();
    }

    @Test
    @DisplayName("F15-5 - Vermerk-Grenze genau: 255 und 256 bleiben ganz, 257 wird auf 256"
            + " gekuerzt, ein voller bleibt; Zeichen, nicht Bytes")
    void vermerkGrenze() {
        MariaAuftraege ablage = new MariaAuftraege(datenbank);
        String modus = direkt().lies(z -> z.getString(1), "SELECT @@SESSION.sql_mode")
                .getFirst();
        String grund = "g".repeat(250);
        String[][] faelle = {
            {grund, " | xx", "255"},
            {grund, " | xxx", "256"},
            {grund, " | xxxx", "257"},
            {"v".repeat(256), " | neu", "voll"},
            {AE.repeat(250), " | " + AE.repeat(4), "257 mit Mehrbyte"},
        };
        for (String[] fall : faelle) {
            long id = imStreit(ablage, fall[0]);
            assertTrue(ablage.entscheide(id, null, fall[1]), fall[2]);
            String ganz = fall[0] + fall[1];
            String erwartet = ganz.length() > 256 ? ganz.substring(0, 256) : ganz;
            assertEquals(erwartet, ablage.vermerk(id), fall[2] + " (sql_mode=" + modus + ")");
            Auftrag nach = ablage.hole(id).orElseThrow();
            assertEquals(Auftrag.Zustand.ENTSCHIEDEN, nach.zustand(), fall[2]);
            assertEquals(0L, nach.rest(), fall[2]);
            assertEquals(1L, zahl("SELECT COUNT(*) FROM auftraege WHERE id = ?"
                    + " AND entschieden_von IS NULL", id), "Konsole: " + fall[2]);
        }
        assertEquals(256, ablage.vermerk(imStreitUndEntschieden(ablage)).length());
    }

    private static long imStreitUndEntschieden(MariaAuftraege ablage) {
        long id = imStreit(ablage, "w".repeat(256));
        assertTrue(ablage.entscheide(id, TEAM, "x".repeat(300)));
        return id;
    }

    @Test
    @DisplayName("F15-6 - entscheide nur aus streit (nicht aus fertig), streite nicht fremd und"
            + " nicht zweimal; der Rest bleibt bis zum Entscheid")
    void zustandsRiegel() {
        MariaAuftraege ablage = new MariaAuftraege(datenbank);
        Auftrag a = ablage.lege(new Auftrag(0L, GEBER, Auftrag.DIENST, null, 0, 0, "Dach",
                700L, 700L, 50L, Auftrag.Zustand.OFFEN, T0, T0.plusSeconds(3_600L)));
        assertTrue(ablage.nimmAn(a.id(), BERT));
        assertTrue(ablage.meldeFertig(a.id(), BERT, T0));
        assertFalse(ablage.entscheide(a.id(), TEAM, " | zu frueh"), "aus fertig");
        Auftrag fertig = ablage.hole(a.id()).orElseThrow();
        assertEquals(Auftrag.Zustand.FERTIG, fertig.zustand());
        assertEquals(700L, fertig.rest());
        assertEquals("", ablage.vermerk(a.id()), "nichts angehaengt");
        assertEquals(1L, zahl("SELECT COUNT(*) FROM auftraege WHERE id = ?"
                + " AND entschieden_von IS NULL", a.id()));

        assertTrue(ablage.streite(a.id(), GEBER, "undicht"));
        assertFalse(ablage.streite(a.id(), FREMD, "fremd"), "fremd im Streit");
        assertFalse(ablage.streite(a.id(), GEBER, "nochmal"), "zweimal");
        assertEquals("undicht", ablage.vermerk(a.id()), "der erste Grund bleibt");
        assertEquals(700L, ablage.hole(a.id()).orElseThrow().rest());
        assertTrue(ablage.entscheide(a.id(), TEAM, " | geteilt"));
        assertEquals(0L, ablage.hole(a.id()).orElseThrow().rest());
        assertEquals(List.of(TEAM.toString()), direkt().lies(z -> z.getString(1),
                "SELECT entschieden_von FROM auftraege WHERE id = ?", a.id()));
    }

    // ---- c) MariaGedenken [D13] ---------------------------------------------------------

    @Test
    @DisplayName("F15-7 - ungeleseneVon: aelteste (kleinste Nummer) zuerst, auch wenn in"
            + " umgekehrter Reihenfolge entschieden und umgekehrt beschriftet")
    void ungeleseneAeltesteZuerst() {
        MariaGedenken a = new MariaGedenken(datenbank);
        long eins = a.beantrage(Gedenkwerte.TAFEL, GEBER, "C erste", 10L, T0);
        long zwei = a.beantrage(Gedenkwerte.TAFEL, GEBER, "B zweite", 10L, T0);
        long drei = a.beantrage(Gedenkwerte.TAFEL, GEBER, "A dritte", 10L, T0);
        assertTrue(eins < zwei && zwei < drei);
        // Entschieden rueckwaerts: drei zuerst, eins zuletzt.
        assertTrue(a.entscheide(drei, Gedenkablage.BEANTRAGT, Gedenkablage.ABGELEHNT, TEAM,
                T0.plusSeconds(1L)));
        assertTrue(a.entscheide(zwei, Gedenkablage.BEANTRAGT, Gedenkablage.ABGELEHNT, TEAM,
                T0.plusSeconds(2L)));
        assertTrue(a.setzePlatz(eins, "t1", TEAM, T0.plusSeconds(3L)));
        assertEquals(List.of(eins, zwei, drei), a.ungeleseneVon(GEBER).stream()
                .map(Gedenkablage.Eintrag::id).toList());
        assertEquals(List.of(), a.ungeleseneVon(BERT));
    }

    @Test
    @DisplayName("F15-8 - vermerkeGelesen nur im gelesenen Zustand: entfernt das Team zwischen"
            + " Lesen und Vermerk, bleibt die neuere Entscheidung ungelesen")
    void neuereEntscheidungBleibtUngelesen() {
        MariaGedenken a = new MariaGedenken(datenbank);
        long id = a.beantrage(Gedenkwerte.TAFEL, GEBER, "Zum Gedenken", 10L, T0);
        assertTrue(a.setzePlatz(id, "t2", TEAM, T0));
        Gedenkablage.Eintrag gelesen = a.ungeleseneVon(GEBER).getFirst();
        assertEquals(Gedenkablage.STEHT, gelesen.zustand());
        // Zwischen Lesen und Vermerk: das Team entfernt die Tafel.
        assertTrue(a.entscheide(id, Gedenkablage.STEHT, Gedenkablage.ENTFERNT, TEAM,
                T0.plusSeconds(5L)));
        assertFalse(a.vermerkeGelesen(id, gelesen.zustand()), "veralteter Zustand");
        assertEquals(1L, zahl("SELECT COUNT(*) FROM gedenken WHERE id = ?"
                + " AND stifter_ungelesen = TRUE", id), "die Marke steht noch");
        List<Gedenkablage.Eintrag> offen = a.ungeleseneVon(GEBER);
        assertEquals(1, offen.size());
        assertEquals(Gedenkablage.ENTFERNT, offen.getFirst().zustand());
        // Gegenrichtung: mit dem gelesenen Zustand geht es, genau einmal.
        assertTrue(a.vermerkeGelesen(id, Gedenkablage.ENTFERNT));
        assertFalse(a.vermerkeGelesen(id, Gedenkablage.ENTFERNT), "zweimal");
        assertEquals(List.of(), a.ungeleseneVon(GEBER));
    }

    @Test
    @DisplayName("F15-9 - INSERT: Tafel schreibt vorlage als SQL-NULL (nicht leer), Statue ihre"
            + " Vorlage")
    void vorlageNull() {
        MariaGedenken a = new MariaGedenken(datenbank);
        long tafel = a.beantrage(Gedenkwerte.TAFEL, GEBER, "Tafeltext", 10L, T0);
        long tafelAusdruecklich = a.beantrage(Gedenkwerte.TAFEL, GEBER, null, "Zweite", 10L, T0);
        long statue = a.beantrage(Gedenkwerte.STATUE, GEBER, "wilhelm", "", 10L, T0);
        assertEquals(1L, zahl("SELECT COUNT(*) FROM gedenken WHERE id = ? AND vorlage IS NULL",
                tafel));
        assertEquals(1L, zahl("SELECT COUNT(*) FROM gedenken WHERE id = ? AND vorlage IS NULL",
                tafelAusdruecklich));
        assertEquals(List.of("wilhelm"), direkt().lies(z -> z.getString(1),
                "SELECT vorlage FROM gedenken WHERE id = ?", statue));
        assertEquals(2L, zahl("SELECT COUNT(*) FROM gedenken WHERE vorlage IS NULL"));
    }

    // ---- d) MariaWappen [E13-Hinweis, Stadtwappen-Ende] ----------------------------------

    @Test
    @DisplayName("F15-10 - nimmZurueck(traeger, leer) loescht NUR die eigene Zeile; danach ist"
            + " derselbe Fingerabdruck fuer einen anderen Traeger frei")
    void stadtwappenEnde() {
        MariaWappen wappen = new MariaWappen(datenbank);
        UUID stadtA = new UUID(0L, 1531L);
        UUID stadtB = new UUID(0L, 1532L);
        UUID stadtC = new UUID(0L, 1533L);
        Wappen bild = Wappen.nurGrund("red").mitZeichen(Bannerform.KREUZ, "yellow");
        assertEquals(Wappenablage.Lage.GELEGT,
                wappen.lege(stadtA, "stadt", bild, Optional.empty(), T0));
        // Der Riegel greift: solange A es traegt, bekommt B das Bild nicht.
        assertEquals(Wappenablage.Lage.BELEGT,
                wappen.lege(stadtB, "stadt", bild, Optional.empty(), T0));
        assertFalse(wappen.nimmZurueck(stadtC, Optional.empty()), "fremder Traeger");
        assertTrue(wappen.lies(stadtA).isPresent(), "A steht noch");

        assertTrue(wappen.nimmZurueck(stadtA, Optional.empty()));
        assertEquals(0L, zahl("SELECT COUNT(*) FROM wappen WHERE traeger = ?", stadtA),
                "die Zeile ist geloescht, nicht nur geleert");
        assertEquals(Optional.empty(), wappen.traegerVon(bild.fingerabdruck()));
        assertFalse(wappen.nimmZurueck(stadtA, Optional.empty()), "zweimal");

        assertEquals(Wappenablage.Lage.GELEGT,
                wappen.lege(stadtB, "stadt", bild, Optional.empty(), T0.plusSeconds(1L)));
        assertEquals(Optional.of(stadtB), wappen.traegerVon(bild.fingerabdruck()));
        assertEquals(1L, zahl("SELECT COUNT(*) FROM wappen"));
    }
}
