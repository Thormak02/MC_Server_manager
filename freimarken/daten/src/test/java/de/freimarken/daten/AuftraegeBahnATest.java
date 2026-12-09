package de.freimarken.daten;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Auftrag;
import de.freimarken.kern.Treuhand;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Auftraege und Treuhand gegen die echte Datenbank (nur mit Zugangsdaten) [A8]. */
@DisplayName("Auftraege und Treuhand in MariaDB (Bahn A, A8)")
class AuftraegeBahnATest {

    private static final UUID GEBER = new UUID(0L, 21L);
    private static final UUID BERT = new UUID(0L, 22L);
    private static final Instant JETZT = Instant.parse("2026-12-09T10:00:00.123Z");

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

    @BeforeEach
    void leeren() throws SQLException {
        datenbank.leereAlles();
    }

    private Auftrag entwurf() {
        return new Auftrag(0L, GEBER, Auftrag.WARE, "wheat|Weizen", 3, 0, "Weizen", 1_000L,
                1_000L, 50L, Auftrag.Zustand.OFFEN, JETZT, JETZT.plusSeconds(3_600L));
    }

    @Test
    @DisplayName("31ka-78 - lege/hole geben dieselbe Zeile; liefern mit altem Stand schreibt"
            + " nichts")
    void zustandsriegel() {
        MariaAuftraege ablage = new MariaAuftraege(datenbank);
        Auftrag a = ablage.lege(entwurf());
        assertEquals(a, ablage.hole(a.id()).orElseThrow());
        assertEquals(List.of(a), ablage.offeneVon(GEBER));

        assertTrue(ablage.liefere(a.id(), 0, BERT, 1, 333L, false, JETZT));
        assertFalse(ablage.liefere(a.id(), 0, BERT, 1, 333L, false, JETZT), "Doppelklick");
        Auftrag nach = ablage.hole(a.id()).orElseThrow();
        assertEquals(1, nach.geliefert());
        assertEquals(667L, nach.rest());
        assertEquals(1L, (long) new Abfrage(datenbank, "Probe").lies(z -> z.getLong(1),
                "SELECT COUNT(*) FROM auftrag_lieferungen WHERE auftrag = ?", a.id()).getFirst());

        assertFalse(ablage.schliesse(a.id(), 0, Auftrag.Zustand.ZURUECK), "veraltet");
        assertTrue(ablage.schliesse(a.id(), 1, Auftrag.Zustand.ZURUECK));
        assertFalse(ablage.schliesse(a.id(), 1, Auftrag.Zustand.ZURUECK), "nicht mehr offen");
        assertEquals(0L, ablage.hole(a.id()).orElseThrow().rest());
        assertEquals(List.of(), ablage.offene());
    }

    @Test
    @DisplayName("31ka-79 - die Geldmenge in MariaDB kennt das Treuhandkonto nicht")
    void geldmengeOhneTreuhand() {
        Abfrage direkt = new Abfrage(datenbank, "Probe");
        direkt.schreibe("INSERT INTO kassen (spieler, mark) VALUES (?, 700), (?, 300)",
                GEBER, Treuhand.KONTO);
        direkt.schreibe("INSERT INTO buchungen (spieler, zeitpunkt, grund, betrag, stand_nachher)"
                + " VALUES (?, ?, 'eroeffnung', 1000, 1000)", GEBER, JETZT);
        long id = direkt.lies(z -> z.getLong(1), "SELECT MAX(id) FROM buchungen").getFirst();
        direkt.schreibe("INSERT INTO buchungen (spieler, zeitpunkt, grund, betrag, stand_nachher)"
                + " VALUES (?, ?, 'auftrag_hinterlegt', -300, 700), (?, ?, 'treuhand_eingang',"
                + " 300, 300)", GEBER, JETZT, Treuhand.KONTO, JETZT);

        MariaBericht bericht = new MariaBericht(datenbank, null);
        assertEquals(1_000L, bericht.geldmengeNach(id));
        assertEquals(700L, bericht.geldmengeNach(Long.MAX_VALUE));
    }

    private static final UUID FREMD = new UUID(0L, 23L);

    @Test
    @DisplayName("31kc-01 - Marken: merkeUngelesen (auch wenn sie schon steht), ungeleseneFuer"
            + " und gelesen nur mit dem eigenen Geber [A10/A11 Offen]")
    void marken() {
        MariaAuftraege ablage = new MariaAuftraege(datenbank);
        Auftrag a = ablage.lege(entwurf());
        assertFalse(ablage.merkeUngelesen(a.id(), FREMD), "fremder Geber");
        assertEquals(List.of(), ablage.ungeleseneFuer(GEBER));
        assertTrue(ablage.merkeUngelesen(a.id(), GEBER));
        assertTrue(ablage.merkeUngelesen(a.id(), GEBER), "steht schon - trotzdem ein Treffer");
        assertEquals(List.of(a.id()), ablage.ungeleseneFuer(GEBER).stream().map(Auftrag::id)
                .toList());
        assertEquals(List.of(), ablage.ungeleseneFuer(FREMD));
        assertFalse(ablage.gelesen(a.id(), FREMD), "fremder Geber liest nicht");
        assertEquals(1, ablage.ungeleseneFuer(GEBER).size());
        assertTrue(ablage.gelesen(a.id(), GEBER));
        assertFalse(ablage.gelesen(a.id(), GEBER), "schon gelesen");
        assertEquals(List.of(), ablage.ungeleseneFuer(GEBER));
    }

    @Test
    @DisplayName("31kc-02 - Dienst-Wechsel: annehmen zweimal, Geber nimmt nicht an, fertig"
            + " fremd, abnehmen zweimal und fremd [A12]")
    void dienstWechsel() {
        MariaAuftraege ablage = new MariaAuftraege(datenbank);
        Auftrag a = ablage.lege(new Auftrag(0L, GEBER, Auftrag.DIENST, null, 0, 0, "Zaun",
                1_000L, 1_000L, 50L, Auftrag.Zustand.OFFEN, JETZT, JETZT.plusSeconds(3_600L)));
        assertEquals(a, ablage.hole(a.id()).orElseThrow());
        assertFalse(ablage.nimmAn(a.id(), GEBER), "der Geber nimmt nicht an");
        assertTrue(ablage.nimmAn(a.id(), BERT));
        assertFalse(ablage.nimmAn(a.id(), FREMD), "zweimal annehmen");
        assertFalse(ablage.meldeFertig(a.id(), FREMD, JETZT), "fertig fremd");
        assertFalse(ablage.nimmAb(a.id(), GEBER), "abnehmen vor fertig");
        assertTrue(ablage.meldeFertig(a.id(), BERT, JETZT));
        assertFalse(ablage.meldeFertig(a.id(), BERT, JETZT), "fertig zweimal");
        Auftrag fertig = ablage.hole(a.id()).orElseThrow();
        assertEquals(BERT, fertig.nehmer());
        assertEquals(JETZT, fertig.fertigAm());
        assertEquals(List.of(fertig), ablage.mitZustand(Auftrag.Zustand.FERTIG));
        assertFalse(ablage.nimmAb(a.id(), FREMD), "abnehmen fremd");
        assertTrue(ablage.nimmAb(a.id(), GEBER));
        assertFalse(ablage.nimmAb(a.id(), GEBER), "abnehmen zweimal");
        assertEquals(0L, ablage.hole(a.id()).orElseThrow().rest());
        assertFalse(ablage.merkeNehmerUngelesen(a.id(), FREMD));
        assertTrue(ablage.merkeNehmerUngelesen(a.id(), BERT));
        assertTrue(ablage.merkeNehmerUngelesen(a.id(), BERT), "steht schon");

        Auftrag b = ablage.lege(new Auftrag(0L, GEBER, Auftrag.DIENST, null, 0, 0, "Dach",
                500L, 500L, 50L, Auftrag.Zustand.OFFEN, JETZT, JETZT.plusSeconds(3_600L)));
        assertTrue(ablage.nimmAn(b.id(), BERT));
        assertFalse(ablage.laufeAb(b.id(), FREMD));
        assertTrue(ablage.laufeAb(b.id(), BERT));
        assertFalse(ablage.laufeAb(b.id(), BERT), "zweimal");
        assertEquals(Auftrag.Zustand.ABGELAUFEN, ablage.hole(b.id()).orElseThrow().zustand());
    }

    @Test
    @DisplayName("31kc-12 - Streit und Entscheid: streite nur Geber aus fertig, entscheide"
            + " nur aus streit, Konsole laesst entschieden_von leer, Vermerk auf 256 [A13, Merge 13]")
    void streitUndEntscheid() {
        MariaAuftraege ablage = new MariaAuftraege(datenbank);
        Abfrage direkt = new Abfrage(datenbank, "Probe");
        Auftrag a = ablage.lege(new Auftrag(0L, GEBER, Auftrag.DIENST, null, 0, 0, "Zaun",
                1_000L, 1_000L, 50L, Auftrag.Zustand.OFFEN, JETZT, JETZT.plusSeconds(3_600L)));
        assertTrue(ablage.nimmAn(a.id(), BERT));
        assertFalse(ablage.streite(a.id(), GEBER, "zu frueh"), "noch nicht fertig");
        assertTrue(ablage.meldeFertig(a.id(), BERT, JETZT));
        assertFalse(ablage.streite(a.id(), FREMD, "fremd"), "nur der Geber");
        assertFalse(ablage.entscheide(a.id(), null, "x"), "kein Streit");
        assertTrue(ablage.streite(a.id(), GEBER, "Zaun schief"));
        assertFalse(ablage.streite(a.id(), GEBER, "Zaun schief"), "zweimal");
        assertEquals("Zaun schief", ablage.vermerk(a.id()));
        assertEquals(List.of(a.id()), ablage.mitZustand(Auftrag.Zustand.STREIT).stream()
                .map(Auftrag::id).toList());
        assertEquals(1_000L, ablage.hole(a.id()).orElseThrow().rest(), "Streit laesst den Rest");

        String lang = " | " + "v".repeat(300);
        assertTrue(ablage.entscheide(a.id(), null, lang));
        assertFalse(ablage.entscheide(a.id(), null, lang), "zweimal");
        Auftrag nach = ablage.hole(a.id()).orElseThrow();
        assertEquals(Auftrag.Zustand.ENTSCHIEDEN, nach.zustand());
        assertEquals(0L, nach.rest());
        assertEquals(BERT, nach.nehmer());
        assertEquals(JETZT, nach.fertigAm());
        String vermerk = ablage.vermerk(a.id());
        assertEquals(256, vermerk.length());
        assertEquals(("Zaun schief" + lang).substring(0, 256), vermerk);
        assertEquals(1L, (long) direkt.lies(z -> z.getLong(1), "SELECT COUNT(*) FROM auftraege"
                + " WHERE id = ? AND entschieden_von IS NULL", a.id()).getFirst(), "Konsole");

        Auftrag b = ablage.lege(new Auftrag(0L, GEBER, Auftrag.DIENST, null, 0, 0, "Dach",
                500L, 500L, 50L, Auftrag.Zustand.OFFEN, JETZT, JETZT.plusSeconds(3_600L)));
        assertTrue(ablage.nimmAn(b.id(), BERT));
        assertTrue(ablage.meldeFertig(b.id(), BERT, JETZT));
        assertTrue(ablage.streite(b.id(), GEBER, "Dach undicht"));
        assertTrue(ablage.entscheide(b.id(), FREMD, " | geteilt"));
        assertEquals("Dach undicht | geteilt", ablage.vermerk(b.id()));
        assertEquals(List.of(FREMD.toString()), direkt.lies(z -> z.getString(1),
                "SELECT entschieden_von FROM auftraege WHERE id = ?", b.id()));
        assertEquals("", ablage.vermerk(999_999L), "unbekannt");
        assertEquals(List.of(), ablage.mitZustand(Auftrag.Zustand.STREIT));
    }

    @Test
    @DisplayName("31kc-18 - ablehnen: nach streite setzt merkeNehmerUngelesen die Marke des"
            + " Nehmers in der Zeile, nur fuer den eigenen Nehmer, ein zweites Mal ist ein"
            + " Treffer [A14, Merge 14]")
    void ablehnenMarktNehmer() {
        MariaAuftraege ablage = new MariaAuftraege(datenbank);
        Abfrage direkt = new Abfrage(datenbank, "Probe");
        Auftrag a = ablage.lege(new Auftrag(0L, GEBER, Auftrag.DIENST, null, 0, 0, "Zaun",
                1_000L, 1_000L, 50L, Auftrag.Zustand.OFFEN, JETZT, JETZT.plusSeconds(3_600L)));
        assertTrue(ablage.nimmAn(a.id(), BERT));
        assertTrue(ablage.meldeFertig(a.id(), BERT, JETZT));
        String marke = "SELECT nehmer_ungelesen FROM auftraege WHERE id = ?";
        assertEquals(List.of(Boolean.FALSE), direkt.lies(z -> z.getBoolean(1), marke, a.id()),
                "vor dem Streit");
        assertTrue(ablage.streite(a.id(), GEBER, "Zaun schief"));
        assertFalse(ablage.merkeNehmerUngelesen(a.id(), FREMD), "fremder Nehmer");
        assertEquals(List.of(Boolean.FALSE), direkt.lies(z -> z.getBoolean(1), marke, a.id()),
                "fremd setzt nichts");
        assertTrue(ablage.merkeNehmerUngelesen(a.id(), BERT));
        assertTrue(ablage.merkeNehmerUngelesen(a.id(), BERT), "steht schon - Treffer");
        assertEquals(List.of(Boolean.TRUE), direkt.lies(z -> z.getBoolean(1), marke, a.id()));
        assertEquals(Auftrag.Zustand.STREIT, ablage.hole(a.id()).orElseThrow().zustand());
        assertEquals(1_000L, ablage.hole(a.id()).orElseThrow().rest(), "Marke laesst den Rest");
    }
}
