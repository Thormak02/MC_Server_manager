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
        assertFalse(ablage.gelesen(a.id(), FREMD, Auftrag.Zustand.OFFEN),
                "fremder Geber liest nicht");
        assertEquals(1, ablage.ungeleseneFuer(GEBER).size());
        assertTrue(ablage.gelesen(a.id(), GEBER, Auftrag.Zustand.OFFEN));
        assertFalse(ablage.gelesen(a.id(), GEBER, Auftrag.Zustand.OFFEN), "schon gelesen");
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

    @Test
    @DisplayName("31kc-27 - Nehmer-Leser: ablehnen setzt die Marke, ungeleseneFuerNehmer aelteste"
            + " zuerst, fremder Nehmer leer; gelesen im Zustand STREIT, dann entscheide ->"
            + " nehmerGelesen(STREIT) false, Marke bleibt; streite mit 300 Zeichen speichert 256"
            + " [A15]")
    void nehmerLeser() {
        MariaAuftraege ablage = new MariaAuftraege(datenbank);
        Abfrage direkt = new Abfrage(datenbank, "Probe");
        List<Long> nr = new java.util.ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Auftrag a = ablage.lege(new Auftrag(0L, GEBER, Auftrag.DIENST, null, 0, 0, "Zaun",
                    1_000L, 1_000L, 50L, Auftrag.Zustand.OFFEN, JETZT,
                    JETZT.plusSeconds(3_600L)));
            assertTrue(ablage.nimmAn(a.id(), BERT));
            assertTrue(ablage.meldeFertig(a.id(), BERT, JETZT));
            assertTrue(ablage.streite(a.id(), GEBER, i == 0 ? "g".repeat(300) : "Zaun schief"));
            assertTrue(ablage.merkeNehmerUngelesen(a.id(), BERT));
            nr.add(a.id());
        }
        assertEquals(List.of(256), direkt.lies(z -> z.getInt(1),
                "SELECT CHAR_LENGTH(vermerk) FROM auftraege WHERE id = ?", nr.get(0)));
        assertEquals(nr, ablage.ungeleseneFuerNehmer(BERT).stream().map(Auftrag::id).toList());
        assertEquals(List.of(), ablage.ungeleseneFuerNehmer(FREMD));
        Auftrag gelesen = ablage.ungeleseneFuerNehmer(BERT).get(1);
        assertEquals(Auftrag.Zustand.STREIT, gelesen.zustand());
        assertTrue(ablage.entscheide(gelesen.id(), null, " | Team 50% an den Nehmer"));
        assertFalse(ablage.nehmerGelesen(gelesen.id(), BERT, gelesen.zustand()),
                "neuere Entscheidung - nichts vermerkt");
        String marke = "SELECT nehmer_ungelesen FROM auftraege WHERE id = ?";
        assertEquals(List.of(Boolean.TRUE), direkt.lies(z -> z.getBoolean(1), marke,
                gelesen.id()), "Marke bleibt");
        assertFalse(ablage.nehmerGelesen(gelesen.id(), FREMD, Auftrag.Zustand.ENTSCHIEDEN));
        assertTrue(ablage.nehmerGelesen(gelesen.id(), BERT, Auftrag.Zustand.ENTSCHIEDEN));
        assertFalse(ablage.nehmerGelesen(gelesen.id(), BERT, Auftrag.Zustand.ENTSCHIEDEN),
                "einmal");
        assertEquals(List.of(nr.get(0)),
                ablage.ungeleseneFuerNehmer(BERT).stream().map(Auftrag::id).toList());
    }

    @Test
    @DisplayName("31kc-31 - Geber-Leser: gelesen im Zustand FERTIG, dann abgenommen ->"
            + " gelesen(FERTIG) false, Marke bleibt TRUE; fremder Geber 0; im neuen Zustand"
            + " einmal [A16]")
    void geberLeser() {
        MariaAuftraege ablage = new MariaAuftraege(datenbank);
        Abfrage direkt = new Abfrage(datenbank, "Probe");
        Auftrag a = ablage.lege(new Auftrag(0L, GEBER, Auftrag.DIENST, null, 0, 0, "Zaun",
                1_000L, 1_000L, 50L, Auftrag.Zustand.OFFEN, JETZT, JETZT.plusSeconds(3_600L)));
        assertTrue(ablage.nimmAn(a.id(), BERT));
        assertTrue(ablage.meldeFertig(a.id(), BERT, JETZT));
        assertTrue(ablage.merkeUngelesen(a.id(), GEBER));
        Auftrag gelesen = ablage.ungeleseneFuer(GEBER).get(0);
        assertEquals(Auftrag.Zustand.FERTIG, gelesen.zustand());
        assertTrue(ablage.nimmAb(a.id(), GEBER));
        String marke = "SELECT geber_ungelesen FROM auftraege WHERE id = ?";
        assertEquals(List.of(Boolean.TRUE), direkt.lies(z -> z.getBoolean(1), marke, a.id()),
                "Marke steht vor dem Vermerken");
        assertFalse(ablage.gelesen(a.id(), GEBER, gelesen.zustand()),
                "neuerer Zustand - nichts vermerkt");
        assertEquals(List.of(Boolean.TRUE), direkt.lies(z -> z.getBoolean(1), marke, a.id()),
                "Marke bleibt");
        assertFalse(ablage.gelesen(a.id(), FREMD, Auftrag.Zustand.ABGENOMMEN), "fremd");
        assertTrue(ablage.gelesen(a.id(), GEBER, Auftrag.Zustand.ABGENOMMEN));
        assertFalse(ablage.gelesen(a.id(), GEBER, Auftrag.Zustand.ABGENOMMEN), "einmal");
        assertEquals(List.of(Boolean.FALSE), direkt.lies(z -> z.getBoolean(1), marke, a.id()));
    }

    @Test
    @DisplayName("31kc-47 - ablehnen rollt zurueck [A19, zu 31kc-18]: wirft die Ablage im Zug"
            + " beim Setzen der Nehmer-Marke, bleiben Zustand FERTIG, Vermerk, Marke, Rest und"
            + " die Kassen unveraendert; der Fehler kommt beim Aufrufer an")
    void ablehnenRolltZurueck() {
        MariaAuftraege echt = new MariaAuftraege(datenbank);
        Abfrage direkt = new Abfrage(datenbank, "Probe");
        // Startguthaben 0: die Treuhand verlangt eine Kasse ohne Startguthaben [Merge 19].
        de.freimarken.kern.Kasse kasse = new MariaKasse(datenbank, 0L);
        de.freimarken.kern.ZwischenspeicherGrundstuecke grund =
                new de.freimarken.kern.ZwischenspeicherGrundstuecke(
                        new MariaGrundstuecke(datenbank));
        grund.fuellen("freistaedte");
        Datenbankzug zug = new Datenbankzug(datenbank,
                new de.freimarken.kern.ZwischenspeicherLager(new MariaLager(datenbank)), grund);
        List<String> gerufen = new java.util.ArrayList<>();
        de.freimarken.kern.Auftragsablage wirft = (de.freimarken.kern.Auftragsablage)
                java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                        new Class<?>[] {de.freimarken.kern.Auftragsablage.class},
                        (selbst, m, args) -> {
                            gerufen.add(m.getName());
                            if (m.getName().equals("merkeNehmerUngelesen")) {
                                throw new IllegalStateException("Leitung weg");
                            }
                            try {
                                return m.invoke(echt, args);
                            } catch (java.lang.reflect.InvocationTargetException f) {
                                throw f.getCause();
                            }
                        });
        de.freimarken.kern.Auftragsbuch buch = new de.freimarken.kern.Auftragsbuch(wirft, kasse,
                new Treuhand(kasse), zug, () -> de.freimarken.kern.Auftragswerte.VORGABE,
                () -> 0, () -> JETZT);
        Auftrag a = echt.lege(new Auftrag(0L, GEBER, Auftrag.DIENST, null, 0, 0, "Zaun",
                1_000L, 1_000L, 50L, Auftrag.Zustand.OFFEN, JETZT, JETZT.plusSeconds(3_600L)));
        assertTrue(echt.nimmAn(a.id(), BERT));
        assertTrue(echt.meldeFertig(a.id(), BERT, JETZT));
        long geber = kasse.guthaben(GEBER);
        long nehmer = kasse.guthaben(BERT);
        long treu = kasse.guthaben(Treuhand.KONTO);
        IllegalStateException f = org.junit.jupiter.api.Assertions.assertThrows(
                IllegalStateException.class, () -> buch.ablehnen(GEBER, a.id(), "Zaun schief"));
        assertEquals("Leitung weg", f.getMessage());
        // Der Fehler kam IM Zug, nach streite: ohne Zurueckrollen stuende der Streit.
        assertEquals(List.of("hole", "streite", "merkeNehmerUngelesen"), gerufen);
        Auftrag nach = echt.hole(a.id()).orElseThrow();
        assertEquals(Auftrag.Zustand.FERTIG, nach.zustand(), "kein Streit");
        assertEquals(1_000L, nach.rest());
        assertEquals("", echt.vermerk(a.id()), "kein Vermerk");
        assertEquals(List.of(Boolean.FALSE), direkt.lies(z -> z.getBoolean(1),
                "SELECT nehmer_ungelesen FROM auftraege WHERE id = ?", a.id()));
        assertEquals(List.of(), echt.mitZustand(Auftrag.Zustand.STREIT));
        assertEquals(geber, kasse.guthaben(GEBER));
        assertEquals(nehmer, kasse.guthaben(BERT));
        assertEquals(treu, kasse.guthaben(Treuhand.KONTO));
    }

    @Test
    @DisplayName("31kc-58 - entferne [A21, A22]: aus offen mit dem bisherigen Stand oder als"
            + " angenommener Dienst DIESES Nehmers (fremder/kein Nehmer, veraltet und ein"
            + " zweites Mal schreiben nichts), Zustand zurueck, rest 0, Nehmer bleibt, Vermerk"
            + " auf 256, entschieden_von Team bzw. NULL fuer die Konsole")
    void entferne() {
        MariaAuftraege ablage = new MariaAuftraege(datenbank);
        Abfrage direkt = new Abfrage(datenbank, "Probe");
        Auftrag dienst = ablage.lege(new Auftrag(0L, GEBER, Auftrag.DIENST, null, 0, 0, "Zaun",
                1_000L, 1_000L, 50L, Auftrag.Zustand.OFFEN, JETZT, JETZT.plusSeconds(3_600L)));
        assertTrue(ablage.nimmAn(dienst.id(), BERT));
        assertFalse(ablage.entferne(dienst.id(), 0, FREMD, FREMD, "weg"), "fremder Nehmer");
        assertFalse(ablage.entferne(dienst.id(), 0, null, FREMD, "weg"), "kein Nehmer");
        assertEquals(Auftrag.Zustand.ANGENOMMEN, ablage.hole(dienst.id()).orElseThrow().zustand());
        assertEquals("", ablage.vermerk(dienst.id()));
        assertTrue(ablage.entferne(dienst.id(), 0, BERT, FREMD, "Dienst weg"), "angenommen");
        Auftrag dienstNach = ablage.hole(dienst.id()).orElseThrow();
        assertEquals(Auftrag.Zustand.ZURUECK, dienstNach.zustand());
        assertEquals(0L, dienstNach.rest());
        assertEquals(BERT, dienstNach.nehmer());
        assertEquals("Dienst weg", ablage.vermerk(dienst.id()));
        assertFalse(ablage.entferne(dienst.id(), 0, BERT, FREMD, "zweimal"), "Dienst zweimal");
        // Ein FERTIG gemeldeter Dienst (das gleichzeitige meldeFertig) verliert nicht.
        Auftrag fertig = ablage.lege(new Auftrag(0L, GEBER, Auftrag.DIENST, null, 0, 0, "Dach",
                500L, 500L, 50L, Auftrag.Zustand.OFFEN, JETZT, JETZT.plusSeconds(3_600L)));
        assertTrue(ablage.nimmAn(fertig.id(), BERT));
        assertTrue(ablage.meldeFertig(fertig.id(), BERT, JETZT));
        assertFalse(ablage.entferne(fertig.id(), 0, BERT, FREMD, "weg"), "fertig");
        assertEquals(Auftrag.Zustand.FERTIG, ablage.hole(fertig.id()).orElseThrow().zustand());

        Auftrag ware = ablage.lege(entwurf());
        assertTrue(ablage.liefere(ware.id(), 0, BERT, 1, 333L, false, JETZT));
        assertFalse(ablage.entferne(ware.id(), 0, null, FREMD, "veraltet"), "veraltet");
        String lang = "w".repeat(300);
        assertTrue(ablage.entferne(ware.id(), 1, null, FREMD, lang));
        assertFalse(ablage.entferne(ware.id(), 1, null, FREMD, "zweimal"), "zweimal");
        Auftrag nach = ablage.hole(ware.id()).orElseThrow();
        assertEquals(Auftrag.Zustand.ZURUECK, nach.zustand());
        assertEquals(0L, nach.rest());
        assertEquals(1, nach.geliefert());
        assertEquals(lang.substring(0, 256), ablage.vermerk(ware.id()));
        assertEquals(List.of(FREMD.toString()), direkt.lies(z -> z.getString(1),
                "SELECT entschieden_von FROM auftraege WHERE id = ?", ware.id()));

        Auftrag konsole = ablage.lege(entwurf());
        assertTrue(ablage.entferne(konsole.id(), 0, null, null, "Werbung"));
        assertEquals(1L, (long) direkt.lies(z -> z.getLong(1), "SELECT COUNT(*) FROM auftraege"
                + " WHERE id = ? AND entschieden_von IS NULL", konsole.id()).getFirst(),
                "Konsole");
        assertEquals("Werbung", ablage.vermerk(konsole.id()));
    }

    /** Dieselben Dienste in eine Ablage: zwei laufend je Spieler, dazu Gegenbeispiele [A25]. */
    private static void laufendeBestand(de.freimarken.kern.Auftragsablage ablage, UUID dora,
                                        UUID fremd) {
        java.util.function.Function<String, Auftrag> dienst = text -> ablage.lege(new Auftrag(
                0L, GEBER, Auftrag.DIENST, null, 0, 0, text, 500L, 500L, 50L,
                Auftrag.Zustand.OFFEN, JETZT, JETZT.plusSeconds(3_600L)));
        Auftrag angenommen = dienst.apply("angenommen");
        assertTrue(ablage.nimmAn(angenommen.id(), BERT));
        Auftrag eigen = ablage.lege(new Auftrag(0L, BERT, Auftrag.DIENST, null, 0, 0,
                "bert-fertig", 500L, 500L, 50L, Auftrag.Zustand.OFFEN, JETZT,
                JETZT.plusSeconds(3_600L)));
        assertTrue(ablage.nimmAn(eigen.id(), dora));
        assertTrue(ablage.meldeFertig(eigen.id(), dora, JETZT));
        Auftrag streit = dienst.apply("streit");
        assertTrue(ablage.nimmAn(streit.id(), dora));
        assertTrue(ablage.meldeFertig(streit.id(), dora, JETZT));
        assertTrue(ablage.streite(streit.id(), GEBER, "schief"));
        dienst.apply("offen");
        Auftrag ab = dienst.apply("abgenommen");
        assertTrue(ablage.nimmAn(ab.id(), BERT));
        assertTrue(ablage.meldeFertig(ab.id(), BERT, JETZT));
        assertTrue(ablage.nimmAb(ab.id(), GEBER));
        Auftrag anderer = ablage.lege(new Auftrag(0L, dora, Auftrag.DIENST, null, 0, 0,
                "fremd", 500L, 500L, 50L, Auftrag.Zustand.OFFEN, JETZT,
                JETZT.plusSeconds(3_600L)));
        assertTrue(ablage.nimmAn(anderer.id(), fremd));
        ablage.lege(new Auftrag(0L, BERT, Auftrag.WARE, "wheat|Weizen", 3, 0, "ware", 1_000L,
                1_000L, 50L, Auftrag.Zustand.OFFEN, JETZT, JETZT.plusSeconds(3_600L)));
    }

    private static List<String> laufende(de.freimarken.kern.Auftragsablage ablage, UUID wer) {
        return ablage.laufendeVon(wer).stream().map(a -> a.text() + "/" + a.zustand()).toList();
    }

    @Test
    @DisplayName("31kc-78 - laufendeVon [A25]: Geber ODER Nehmer, nur angenommen/fertig/streit,"
            + " nur Dienste, kleinste Nummer zuerst - MariaDB liefert dasselbe wie der Speicher")
    void laufendeVon() {
        UUID dora = new UUID(0L, 23L);
        UUID fremd = new UUID(0L, 24L);
        MariaAuftraege maria = new MariaAuftraege(datenbank);
        de.freimarken.kern.SpeicherAuftraege speicher = new de.freimarken.kern.SpeicherAuftraege();
        laufendeBestand(maria, dora, fremd);
        laufendeBestand(speicher, dora, fremd);
        assertEquals(List.of("angenommen/ANGENOMMEN", "bert-fertig/FERTIG"),
                laufende(maria, BERT));
        assertEquals(List.of("angenommen/ANGENOMMEN", "streit/STREIT"), laufende(maria, GEBER));
        // Merge 25: dora ist auch Geberin von "fremd" (angenommen) - Geber ODER Nehmer; die
        // Bahn sah diese DB-Probe nur uebersprungen.
        assertEquals(List.of("bert-fertig/FERTIG", "streit/STREIT", "fremd/ANGENOMMEN"),
                laufende(maria, dora));
        assertEquals(List.of(), laufende(maria, new UUID(0L, 99L)));
        for (UUID wer : List.of(BERT, GEBER, dora, fremd)) {
            assertEquals(laufende(speicher, wer), laufende(maria, wer), wer.toString());
        }
    }

    /** Drei Dienste annehmen: kuerzere Grenze, laengere Grenze, keine Grenze [A26]. */
    private static List<Instant> fertigFristen(de.freimarken.kern.Auftragsablage ablage) {
        List<Instant> fristen = new java.util.ArrayList<>();
        Instant[] grenzen = {JETZT.plusSeconds(600L), JETZT.plusSeconds(7_200L), null};
        for (Instant grenze : grenzen) {
            Auftrag a = ablage.lege(new Auftrag(0L, GEBER, Auftrag.DIENST, null, 0, 0, "d",
                    500L, 500L, 50L, Auftrag.Zustand.OFFEN, JETZT, JETZT.plusSeconds(3_600L)));
            assertTrue(ablage.nimmAn(a.id(), BERT, grenze));
            assertFalse(ablage.nimmAn(a.id(), BERT, grenze), "Doppelklick");
            Auftrag n = ablage.hole(a.id()).orElseThrow();
            assertEquals(Auftrag.Zustand.ANGENOMMEN, n.zustand());
            fristen.add(n.frist());
        }
        return fristen;
    }

    @Test
    @DisplayName("31kc-96 - nimmAn mit Fertig-Frist [A26]: frist = LEAST(frist, Grenze), eine"
            + " laengere Grenze und null lassen sie stehen - MariaDB schreibt dasselbe wie der"
            + " Speicher")
    void fertigFrist() {
        List<Instant> maria = fertigFristen(new MariaAuftraege(datenbank));
        List<Instant> speicher = fertigFristen(new de.freimarken.kern.SpeicherAuftraege());
        assertEquals(List.of(JETZT.plusSeconds(600L), JETZT.plusSeconds(3_600L),
                JETZT.plusSeconds(3_600L)), speicher);
        assertEquals(speicher, maria);
    }
}
